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
enum class ComputerAction { START, STOP, TAKE_CONTROL, HAND_BACK, KEEP_AWAKE, RESTART, RESTORE }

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
) {
    data class Failed(val action: ComputerAction, val error: Nadi2Error)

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
        mutableState.update { BotComputerState(status = it.status) }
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
        mutableState.update { it.copy(status = status, unreachable = false) }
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
        if (watch?.isActive != true || !withScreen) return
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
        if (watch?.isActive != true || !withScreen || s.status?.showsScreen != true || s.screen != null || reading?.isActive == true || s.connection == ScreenConnection.LOST) return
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
        val START_LIMIT = 2.minutes
        val BEAT = 60.seconds
        val BEAT_CONTROL = 15.seconds
        val BEAT_RETRY = 2.seconds
        val SCREEN_WAITS = listOf(1.seconds, 2.seconds, 4.seconds, 8.seconds)
        val SCREEN_RENEW = 50.minutes
        val OUTAGE_LIMIT = 15.seconds
        val OUTAGE_POLL = 1_000.milliseconds
    }
}
