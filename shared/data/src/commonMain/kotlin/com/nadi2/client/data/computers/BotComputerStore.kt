package com.nadi2.client.data.computers

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the person asked of a computer. */
enum class ComputerAction { START, STOP, TAKE_CONTROL, HAND_BACK, KEEP_AWAKE, RESTART, RESTORE, ERASE }

/** How the live screen is coming along. */
enum class ScreenConnection {
    /** On its way for the first time. */
    LOADING,
    SHOWN,

    /** It went away and is being loaded again. */
    AGAIN,

    /** It did not come back by itself. */
    LOST,
}

data class BotComputerState(
    /** Null until the server answers. */
    val status: ComputerStatus? = null,
    /** The computer could not be read, and there is nothing older to show. */
    val unreachable: Boolean = false,
    /** What is on its way to the server. */
    val doing: ComputerAction? = null,
    val failed: Failed? = null,
    /** This app's control of the computer; null while it has none. */
    val lease: ControlLease? = null,
    val screen: ScreenAddress? = null,
    /** Goes up each time [screen] is to be loaded afresh. */
    val load: Int = 0,
    val connection: ScreenConnection = ScreenConnection.LOADING,
    /** An erase stopped part way: some of the computer or its saves may be gone. */
    val halfErased: Boolean = false,
) {
    /** [inUse] says that an erase was refused as something or someone else is on the computer. */
    data class Failed(val action: ComputerAction, val error: Nadi2Error, val inUse: Boolean = false)

    val controls: Boolean get() = lease != null
}

/**
 * The computer of the bot [botId] while someone looks at it: how it stands, its live screen, and control
 * of it. Nothing runs while it is not looked at. All of it runs in [scope], on one thread.
 */
class BotComputerStore(
    private val api: ComputersApi,
    val botId: String,
    private val scope: CoroutineScope,
    private val elapsed: () -> Long = TimeSource.Monotonic.markNow().let { start -> { start.elapsedNow().inWholeMilliseconds } },
    private val now: () -> Instant = Clock.System::now,
) {
    private val mutableState = MutableStateFlow(BotComputerState())
    val state: StateFlow<BotComputerState> = mutableState.asStateFlow()

    private var watch: Job? = null
    private var beats: Job? = null
    private var reading: Job? = null
    private var loading: Job? = null
    private var reconnect = ScreenReconnect(control = false)
    private var touched = false
    private var withScreen = false

    /** The computer the person had erased, until its state says that this is over. */
    private var erasing: String? = null

    /** Goes up when the person changes something, so that an answer from before it is not believed. */
    private var turn = 0

    /** How often the screen was closed, so that control which comes after that goes straight back. */
    private var closings = 0

    /** Someone looks at the computer, with its [screen] or at how it stands alone. */
    fun look(screen: Boolean = true) {
        if (watch?.isActive == true && withScreen == screen) return
        if (!screen) dropScreen()
        withScreen = screen
        watch?.cancel()
        watch = scope.launch {
            while (true) {
                refresh()
                if (screen) showScreen()
                delay(if (state.value.status?.state == ComputerState.STARTING) POLL_STARTING else POLL)
            }
        }
        if (screen) beat() else beats?.cancel()
    }

    /** Nobody looks now, such as with the app in the background. Control stays for as long as the server allows. */
    fun lookAway() {
        watch?.cancel()
        beats?.cancel()
        dropScreen()
    }

    /** The screen was closed: control goes back. */
    fun close() {
        lookAway()
        val lease = state.value.lease
        turn++
        closings++
        // An erase goes on at the server, whether it is looked at or not.
        mutableState.update { BotComputerState(status = it.status, doing = it.doing.takeIf { doing -> doing == ComputerAction.ERASE }, halfErased = it.halfErased) }
        if (lease != null) scope.launch { api.handBack(botId, lease) }
    }

    suspend fun refresh() {
        val asked = turn
        val read = api.status(botId)
        if (asked != turn) return
        when (read) {
            is Nadi2Result.Success -> take(read.value)
            is Nadi2Result.Failure -> mutableState.update { it.copy(unreachable = it.status == null) }
        }
    }

    fun start() = act(ComputerAction.START) { api.start(botId).map(::take) }

    /** Saves the files and stops the computer. */
    fun stop() = act(ComputerAction.STOP) { api.stop(botId).map(::take) }

    /** Lets the person use the computer, which is started first when it is stopped. */
    fun takeControl() = act(ComputerAction.TAKE_CONTROL) {
        val opened = closings
        if (state.value.status?.state != ComputerState.RUNNING) {
            when (val started = api.start(botId)) {
                is Nadi2Result.Failure -> return@act started
                is Nadi2Result.Success -> take(started.value)
            }
            if (!awaitRunning()) return@act Nadi2Result.Failure(Nadi2Error.Unexpected("The computer did not start."))
        }
        if (opened != closings) return@act Nadi2Result.Success(Unit)
        api.takeControl(botId).map { lease ->
            if (opened != closings) {
                api.handBack(botId, lease)
                return@map
            }
            mutableState.update { it.copy(lease = lease) }
            changeScreen()
            beat()
        }
    }

    /** Gives control back. [skipped] says whether the person did what the bot asked for; null when it asked nothing. [then] runs once it went back. */
    fun handBack(skipped: Boolean? = null, then: () -> Unit = {}) = act(ComputerAction.HAND_BACK) {
        val opened = closings
        api.handBack(botId, state.value.lease, skipped).map {
            controlEnded()
            if (opened == closings) then()
        }
    }

    fun keepAwake(hours: Int) {
        val computer = state.value.status?.computerId ?: return
        act(ComputerAction.KEEP_AWAKE) { api.keepAwake(botId, computer, hours).map(::take) }
    }

    /** Restarts [computerId], the one the person was asked about. What is not saved is lost. */
    fun restart(computerId: String) = act(ComputerAction.RESTART) {
        dropScreen()
        api.restart(botId, computerId).map(::take)
    }

    /** Puts [computerId] back to its last save. What is not saved is lost. */
    fun restore(computerId: String) = act(ComputerAction.RESTORE) {
        dropScreen()
        if (state.value.status?.canRebuild == true) api.rebuild(botId, computerId) else api.restore(botId, computerId).map(::take)
    }

    /**
     * Deletes [computerId], the one the person was asked about, with its files and saves; an empty one takes
     * its place. It is asked of the server once. Without a clear answer the computer's own state tells how it went.
     */
    fun erase(computerId: String) {
        val before = state.value.status ?: return
        if (state.value.doing != null || before.computerId != computerId || !before.canErase) return
        turn++
        val halfErased = state.value.halfErased
        erasing = computerId
        mutableState.update { it.copy(doing = ComputerAction.ERASE, failed = null) }
        dropScreen()
        beats?.cancel()
        scope.launch {
            val failed = when (val answer = api.erase(botId, computerId)) {
                is Nadi2Result.Success -> {
                    take(answer.value)
                    null
                }
                is Nadi2Result.Failure -> howItWent(before, halfErased, answer.error)
            }
            turn++
            mutableState.update { it.copy(doing = null, failed = failed, halfErased = erasing != null && it.status?.state == ComputerState.FAILED) }
            refresh()
            showScreen()
            beat()
        }
    }

    /**
     * Reads after an erase of [before] that ended with [error] until the computer's state tells what is true. The
     * answer is null when there is nothing to say but that state itself.
     */
    private suspend fun howItWent(before: ComputerStatus, halfErased: Boolean, error: Nadi2Error): BotComputerState.Failed? {
        val failed = BotComputerState.Failed(ComputerAction.ERASE, error)
        val code = (error as? Nadi2Error.Http)?.code
        // Nobody said how it went: the server may still be at it.
        val lost = error !is Nadi2Error.Unauthorized && code == null
        val refused = error is Nadi2Error.Unauthorized || code in REFUSALS
        val busy = code == "COMPUTER_BUSY"
        val until = elapsed() + ERASE_LIMIT.inWholeMilliseconds
        var started = false
        var same = 0
        var unread = 0
        while (elapsed() < until) {
            val now = when (val read = api.status(botId)) {
                is Nadi2Result.Success -> read.value
                is Nadi2Result.Failure -> {
                    if (++unread == UNREAD_LIMIT) {
                        mutableState.update { it.copy(status = null, unreachable = true) }
                        return null
                    }
                    delay(POLL_ERASING)
                    continue
                }
            }
            unread = 0
            take(now)
            // What became of the one before is known only where the server refused, for this very reason or another.
            if (now.computerId != before.computerId) return failed.takeIf { refused || code == "CONFLICT" }
            if (now.state == ComputerState.FAILED) {
                // It stood so before, and the server says it did not begin.
                if (refused && before.state == ComputerState.FAILED) {
                    if (!halfErased) erasing = null
                    return failed
                }
                return null
            }
            if (refused) return failed
            val underWay = now.state == ComputerState.STARTING || now.state == ComputerState.RUNNING && now.restoreBlocked && now.busyBot == null
            // "In use" can, rarely, also come after the server began. Then its files are gone.
            val inUse = busy || code == "CONFLICT" && now.controlledByOther
            if (inUse && (underWay || !now.empty || before.empty)) return failed.copy(inUse = true)
            if (underWay) {
                started = started || now.state == ComputerState.STARTING && before.state != ComputerState.STARTING
                same = 0
            } else {
                val erased = now.empty && (!before.empty || started || now.state == ComputerState.STOPPED && before.state != ComputerState.STOPPED)
                if (erased) return null
                // Once is not enough without an answer: the server may not have begun yet.
                if (!lost || ++same == 2) return failed
            }
            delay(POLL_ERASING)
        }
        return null
    }

    fun dismissDiskWarning() {
        turn++
        mutableState.update { it.copy(status = it.status?.copy(diskFullPercent = null)) }
        scope.launch { api.dismissDiskWarning(botId) }
    }

    fun dismissFailed() = mutableState.update { it.copy(failed = null) }

    /** What the screen shows now, as a picture. */
    suspend fun picture(): Nadi2Result<ScreenPicture?> = api.picture(botId)

    /** The page of load [load] said how it is doing. */
    fun pageSays(load: Int, said: ScreenPageState) {
        if (load != state.value.load || state.value.screen == null) return
        when (val again = reconnect.report(said, elapsed())) {
            null -> {
                if (said != ScreenPageState.LOADING) loading?.cancel()
                if (said == ScreenPageState.CONNECTED) mutableState.update { it.copy(connection = ScreenConnection.SHOWN) }
            }
            else -> cameApart(again)
        }
    }

    /** The person typed or pressed on the screen they control. */
    fun touched() {
        touched = true
    }

    /** Loads the screen again, after the person was told that it is gone. */
    fun reconnect() {
        reconnect = ScreenReconnect(state.value.controls)
        changeScreen()
    }

    private fun act(action: ComputerAction, work: suspend () -> Nadi2Result<Unit>) {
        if (state.value.doing != null) return
        turn++
        val opened = closings
        mutableState.update { it.copy(doing = action, failed = null) }
        scope.launch {
            val done = work()
            // What was asked before the screen closed says nothing to one opened since.
            if (opened != closings) return@launch
            turn++
            mutableState.update { it.copy(doing = null, failed = (done as? Nadi2Result.Failure)?.let { refused -> BotComputerState.Failed(action, refused.error) }) }
            refresh()
            showScreen()
        }
    }

    private fun take(status: ComputerStatus) {
        val had = state.value
        // It runs or rests again, so an erase that was asked for before has nothing more to say.
        val settled = status.computerId != erasing || status.state != ComputerState.FAILED && status.state != ComputerState.STARTING && !status.restoreBlocked
        if (settled && had.doing != ComputerAction.ERASE) erasing = null
        val halfErased = erasing != null && status.state == ComputerState.FAILED
        // "In use, so it was not erased" is not true of one that the server had begun with after all.
        val untrue = had.doing == null && had.failed?.inUse == true && (halfErased || status.empty && had.status?.empty == false)
        mutableState.update { it.copy(status = status, unreachable = false, halfErased = halfErased, failed = it.failed.takeUnless { untrue }) }
        // Control ended elsewhere: it ran out, the bot has it again, or another screen took it.
        if (had.lease != null && had.doing == null && (status.state != ComputerState.RUNNING || !status.personInControl || status.controlledByOther)) controlEnded()
        if (!status.showsScreen) dropScreen()
    }

    private suspend fun awaitRunning(): Boolean = withTimeoutOrNull(START_LIMIT) {
        while (state.value.status?.state == ComputerState.STARTING) {
            delay(POLL_STARTING)
            (api.status(botId) as? Nadi2Result.Success)?.let { take(it.value) }
        }
        state.value.status?.state == ComputerState.RUNNING
    } == true

    private fun controlEnded() {
        if (state.value.lease == null) return
        mutableState.update { it.copy(lease = null) }
        changeScreen()
        beat()
    }

    /** Says while the screen is looked at that someone is there: often while they control it. */
    private fun beat() {
        beats?.cancel()
        if (watch?.isActive != true || !withScreen || state.value.doing == ComputerAction.ERASE) return
        beats = scope.launch {
            state.first { it.status?.state == ComputerState.RUNNING }
            var failures = 0
            while (true) {
                val lease = state.value.lease
                val input = touched && lease != null
                touched = false
                val every = if (lease != null) BEAT_CONTROL else BEAT
                val said = if (state.value.status?.state == ComputerState.RUNNING) api.stillHere(botId, lease, input) else null
                val error = (said as? Nadi2Result.Failure)?.error
                if (error != null && error !is Nadi2Error.Network) {
                    // The control or the computer is gone. The next read says which.
                    refresh()
                    if (lease != null && state.value.lease == lease) controlEnded()
                    return@launch
                }
                failures = if (error == null) 0 else failures + 1
                delay(if (failures == 0) every else minOf(BEAT_RETRY * (1 shl (failures - 1).coerceAtMost(5)), every))
            }
        }
    }

    // The live screen

    private fun showScreen() {
        val s = state.value
        if (watch?.isActive != true || !withScreen || s.doing == ComputerAction.ERASE || s.status?.showsScreen != true || s.screen != null || reading?.isActive == true || s.connection == ScreenConnection.LOST) return
        readScreen()
    }

    private fun changeScreen() {
        dropScreen()
        reconnect = ScreenReconnect(state.value.controls)
        showScreen()
    }

    private fun dropScreen() {
        reading?.cancel()
        loading?.cancel()
        mutableState.update { it.copy(screen = null, connection = ScreenConnection.LOADING) }
    }

    /** Asks where the screen is and has it loaded, then asks again before the address ends. */
    private fun readScreen(wait: Duration = Duration.ZERO) {
        reading?.cancel()
        loading?.cancel()
        reading = scope.launch {
            delay(wait)
            var tries = 0
            while (true) {
                val address = (api.screen(botId, state.value.lease) as? Nadi2Result.Success)?.value
                if (address == null) {
                    if (tries == SCREEN_WAITS.size) {
                        mutableState.update { it.copy(connection = ScreenConnection.LOST) }
                        return@launch
                    }
                    delay(SCREEN_WAITS[tries++])
                    continue
                }
                tries = 0
                val held = state.value.screen
                val kept = held?.keptOver(address, now()) ?: address
                if (kept != held) loadPage(kept)
                delay(SCREEN_RENEW)
            }
        }
    }

    private fun loadPage(address: ScreenAddress) {
        reconnect.loaded()
        mutableState.update { it.copy(screen = address, load = it.load + 1) }
        loading?.cancel()
        loading = scope.launch {
            delay(reconnect.watchdogMillis)
            cameApart(reconnect.stalled(elapsed()))
        }
    }

    private fun cameApart(again: Boolean) {
        val gone = state.value.screen
        reading?.cancel()
        loading?.cancel()
        mutableState.update { it.copy(screen = null, connection = if (again) ScreenConnection.AGAIN else ScreenConnection.LOST) }
        if (!again) return
        reading = scope.launch {
            delay(reconnect.delayMillis)
            // An outage does not use up the tries: the screen is asked for once it can be reached.
            if (gone != null) withTimeoutOrNull(OUTAGE_LIMIT) {
                while (api.check(gone).let { it == null || it == 502 || it == 503 }) delay(OUTAGE_POLL)
            }
            readScreen()
        }
    }

    private companion object {
        val POLL = 8.seconds
        val POLL_STARTING = 2.seconds
        val POLL_ERASING = 3.seconds
        val START_LIMIT = 2.minutes

        /** After this the state is shown as it is, whatever it says. */
        val ERASE_LIMIT = 10.minutes

        /** So many reads in a row that fail, and the computer counts as out of reach. */
        const val UNREAD_LIMIT = 10

        /** What the server says before it begins to erase. "In use" is not here, as it can also come later. */
        val REFUSALS = setOf("FORBIDDEN", "SPACE_PAUSED", "NOT_FOUND", "BAD_REQUEST", "UNAUTHORIZED", "SUBSCRIPTION_REQUIRED")
        val BEAT = 60.seconds
        val BEAT_CONTROL = 15.seconds
        val BEAT_RETRY = 2.seconds
        val SCREEN_WAITS = listOf(1.seconds, 2.seconds, 4.seconds, 8.seconds)
        val SCREEN_RENEW = 50.minutes
        val OUTAGE_LIMIT = 15.seconds
        val OUTAGE_POLL = 1_000.milliseconds
    }
}
