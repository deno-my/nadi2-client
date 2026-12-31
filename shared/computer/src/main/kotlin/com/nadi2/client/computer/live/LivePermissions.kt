package com.nadi2.client.computer.live

import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.host.BotHold
import com.nadi2.client.computer.host.ScreenAction
import com.nadi2.client.data.live.LiveAnswer
import com.nadi2.client.data.live.LiveEnd
import com.nadi2.client.data.live.LiveGrant
import com.nadi2.client.data.live.LiveLook
import com.nadi2.client.data.live.LiveNow
import com.nadi2.client.data.live.LiveOnce
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveScreen
import com.nadi2.client.data.live.LiveSession
import com.nadi2.client.data.live.LiveStart
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.live.LiveYes
import com.nadi2.client.data.point.OwnPanels
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Who signed in here, and what the server calls this computer. */
internal data class LiveHome(val userId: String, val deviceId: String)

/** Whose request of a live call it is, as the server says it. What the server leaves out is null, and then nothing matches. */
internal class LiveCaller(val secret: String?, val callId: String?, val botId: String, val spaceId: String?)

/** What a live session gives the server. Every answer is empty without the permission it is for. */
internal interface LiveDevice {
    /** Starts the session: once for each permission. Null when it does not start. */
    suspend fun session(caller: LiveCaller, home: LiveHome?): JsonObject?

    /** Goes on in the window of another app, when the person allowed that. Null when it did not. */
    suspend fun switch(caller: LiveCaller, home: LiveHome?, to: String?): JsonObject?

    /** One action, chosen in the view [snapshot]. With [ask] the person is asked first. Throws [LiveRefused]; null without a permission. */
    suspend fun act(caller: LiveCaller, home: LiveHome?, app: String, snapshot: String?, action: ScreenAction, ask: String?): JsonObject?

    /** Whether the person said yes to the question [needsYes], once they answered or it went away. */
    suspend fun answer(caller: LiveCaller, home: LiveHome?, needsYes: String): Boolean

    /** Whether the permission still holds. It does not wait for the window. The bar tells of [cannotSwitchTo] when this session stays in its window. */
    fun check(caller: LiveCaller, home: LiveHome?, app: String?, cannotSwitchTo: String?): Boolean

    /** What is in the window. Throws [LiveRefused]; null without a permission. */
    suspend fun observe(caller: LiveCaller, home: LiveHome?, app: String, query: String?): JsonObject?

    /** Pictures of the window for as long as the server watches one view, and of nothing after [observe] gave another. */
    suspend fun watch(caller: LiveCaller, home: LiveHome?, app: String?, snapshot: String?, give: suspend (JsonPrimitive) -> Unit)
}

/**
 * The permission for one live session at a time, in memory only. [allow] is the one place that makes one. It is for one
 * call, person, Space, bot, computer and window, and starts one session. Whatever ends it takes it away first and lets
 * go of the window after that, so nothing that comes later finds it.
 */
internal class LivePermissions(
    private val scope: CoroutineScope,
    private val start: suspend () -> LiveWindows,
    private val locked: () -> Boolean,
    private val hold: BotHold,
    private val time: TimeSource = TimeSource.Monotonic,
    private val watchMillis: Long = 500,
    private val times: LiveTimes = LiveTimes(),
    private val isPersons: (maker: Long) -> Boolean = { it == 0L },
    private val panels: () -> OwnPanels = { OwnPanels.None },
) : LiveStart,
    LiveSession,
    LiveDevice {
    private class Grant(val windows: LiveWindows, val window: ChosenWindow, val yes: LiveYes, val home: LiveHome, val secret: String, val callId: String, val since: TimeMark) {
        /** The server was let start with it, whatever came of that. */
        @Volatile var used = false

        /** Its session, once that began. */
        @Volatile var work: LiveWork? = null
    }

    private val lock = Any()
    private var picking: LiveWindows? = null
    private var grant: Grant? = null
    private val mutableEnded = MutableSharedFlow<LiveEnd>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val ended: Flow<LiveEnd> = mutableEnded
    private val mutableNow = MutableStateFlow<LiveNow?>(null)
    override val now: StateFlow<LiveNow?> = mutableNow

    @Volatile override var screen: LiveScreen? = null

    /** Null while bots cannot use this computer, or without a line to the server. Any change of it ends what was allowed. */
    internal var home: LiveHome? = null
        get() = synchronized(lock) { field }
        set(value) {
            val changed = synchronized(lock) { (field != value).also { field = value } }
            if (changed) over(LiveRefusal.NotConnected) { true }
        }

    override suspend fun begin(): LiveRefusal? {
        leave()
        if (home == null) return LiveRefusal.NotConnected
        if (locked()) return LiveRefusal.Locked
        val windows = try {
            start()
        } catch (_: ComputerUseException) {
            return LiveRefusal.Failed
        }
        val refusal = refusalOf { windows.ready() }
        if (refusal != null) windows.close() else synchronized(lock) { picking.also { picking = windows } }?.let(::letGo)
        return refusal
    }

    override suspend fun at(place: ScreenPlace, layers: List<Long>): LiveLook = look { it.at(ScreenPoint(place.x, place.y), layers).toTarget() }

    override suspend fun inFront(): LiveLook = look { it.inFront().toTarget() }

    override suspend fun again(target: LiveTarget): LiveLook = look { windows -> windows.again(target.toWindow()).let { it.window.toTarget(it.hidden) } }

    private suspend fun look(at: suspend (LiveWindows) -> LiveTarget): LiveLook {
        val windows = synchronized(lock) { picking } ?: return LiveLook.Refused(LiveRefusal.Stopped)
        if (locked()) return LiveLook.Refused(LiveRefusal.Locked)
        return try {
            LiveLook.Seen(at(windows))
        } catch (refused: LiveRefused) {
            LiveLook.Refused(refused.why)
        } catch (_: ComputerUseException) {
            LiveLook.Refused(LiveRefusal.Failed)
        }
    }

    override suspend fun allow(yes: LiveYes): LiveAnswer {
        val windows = synchronized(lock) { picking }
        val home = home ?: return LiveAnswer.Refused(LiveRefusal.NotConnected)
        val seen = when (val look = again(yes.target)) {
            is LiveLook.Refused -> return LiveAnswer.Refused(look.why)
            is LiveLook.Seen -> look.target
        }
        if (seen.title != yes.target.title) return LiveAnswer.Changed(seen)
        val secret = ByteArray(SECRET_BYTES).also(SecureRandom()::nextBytes).let(Base64.getUrlEncoder().withoutPadding()::encodeToString)
        val callId = UUID.randomUUID().toString()
        var before: Grant? = null
        val made = synchronized(lock) {
            // Closed, or signed out, while the window was looked at.
            if (windows == null || picking !== windows || this.home != home) return LiveAnswer.Refused(LiveRefusal.Stopped)
            before = grant
            grant = Grant(windows, seen.toWindow(), yes, home, secret, callId, time.markNow())
            picking = null
            checkNotNull(grant)
        }
        before?.let(::finish)
        scope.launch { follow(made) }
        return LiveAnswer.Given(LiveGrant(secret, sha256(secret), callId))
    }

    override fun leave() {
        synchronized(lock) { picking.also { picking = null } }?.let(::letGo)
    }

    override fun end() {
        take { true }
    }

    override fun stop() = end()

    override fun resume() {
        current()?.run {
            alive()
            resume()
        }
    }

    override fun allow(yes: LiveOnce) {
        current()?.run {
            alive()
            allow(yes)
        }
    }

    override fun deny() = current()?.deny() ?: Unit

    override fun spoke() = current()?.alive() ?: Unit

    override suspend fun letThrough(layers: List<Long>) {
        val work = current() ?: return
        refusalOf { work.letThrough(layers) }
    }

    private fun current(): LiveWork? = synchronized(lock) { grant?.work }

    /** Ends it with the screen's lock, with its window, and when no session came of it in time. */
    private suspend fun follow(made: Grant) {
        while (synchronized(lock) { grant === made }) {
            if (locked()) return over(LiveRefusal.Locked) { it === made }
            if (!made.used && made.since.elapsedNow() >= WAIT_MILLIS.milliseconds) return over(LiveRefusal.Failed) { it === made }
            val work = made.work
            val window = work?.window ?: made.window
            val refusal = refusalOf { made.windows.again(window).let { work?.seen(it.window) } }
            if (refusal in GONE) if (work != null && made.yes.switching) work.windowClosed(window) else return over(checkNotNull(refusal)) { it === made }
            delay(watchMillis.milliseconds)
        }
    }

    /** Ends it when the person was silent for too long. Apart from [follow], which may wait for the helper. */
    private suspend fun watchSilence(made: Grant, work: LiveWork) {
        while (synchronized(lock) { grant === made }) {
            if (work.isForgotten()) return over(LiveRefusal.Silent) { it === made }
            delay(watchMillis.milliseconds)
        }
    }

    /** Takes the permission away for good, when it is the one meant, and then lets go of its window. */
    private fun take(which: (Grant) -> Boolean): Grant? {
        val old = synchronized(lock) { grant?.takeIf(which)?.also { grant = null } } ?: return null
        finish(old)
        return old
    }

    private fun finish(old: Grant) {
        old.work?.end()
        synchronized(lock) { if (grant?.work == null) mutableNow.value = null }
        letGo(old.windows)
    }

    private fun over(why: LiveRefusal, which: (Grant) -> Boolean) {
        take(which)?.let { mutableEnded.tryEmit(LiveEnd(why, began = it.work != null)) }
    }

    /** Its helper ends by itself, which nobody waits for. */
    private fun letGo(windows: LiveWindows) {
        scope.launch { windows.close() }
    }

    private fun Grant.isFor(caller: LiveCaller, from: LiveHome?): Boolean =
        caller.secret != null && MessageDigest.isEqual(secret.toByteArray(), caller.secret.toByteArray()) &&
            caller.callId == callId && caller.botId == yes.botId && caller.spaceId == yes.spaceId && from == home

    /** The session [caller] has the permission for, once it began. */
    private fun running(caller: LiveCaller, home: LiveHome?): LiveWork? = synchronized(lock) { grant?.takeIf { it.isFor(caller, home) }?.work }

    private fun running(caller: LiveCaller, home: LiveHome?, app: String?): LiveWork? = running(caller, home)?.takeIf { it.app == app }

    override suspend fun session(caller: LiveCaller, home: LiveHome?): JsonObject? {
        val grant = synchronized(lock) {
            // Used before the window is even opened, so of two attempts at one moment only one is the first.
            grant?.takeIf { it.isFor(caller, home) && !it.used }?.also { it.used = true }
        } ?: return null
        try {
            if (locked()) throw LiveRefused(LiveRefusal.Locked, "The screen is locked")
            val live = grant.windows.open(grant.window, grant.yes.switching)
            synchronized(lock) { if (this.grant === grant) begin(grant, live) }
        } catch (refused: LiveRefused) {
            over(refused.why) { it === grant }
        } catch (_: ComputerUseException) {
            over(LiveRefusal.Failed) { it === grant }
        } catch (gone: CancellationException) {
            // The server does not wait for the answer any more.
            over(LiveRefusal.Failed) { it === grant }
            throw gone
        }
        return running(caller, home)?.let { answer(it, grant.yes) }
    }

    private fun begin(grant: Grant, live: LiveWindow) {
        val work = LiveWork(live, grant.yes, scope, time, times, hold, ::screen, isPersons, panels, grant.since) { now -> synchronized(lock) { if (this.grant === grant) mutableNow.value = now } }
        grant.work = work
        scope.launch { work.listen() }
        scope.launch { watchSilence(grant, work) }
    }

    private fun answer(work: LiveWork, yes: LiveYes) = buildJsonObject {
        put("app", work.app)
        put("name", work.app)
        put("permission", "session")
        put("switching", yes.switching)
    }

    override suspend fun switch(caller: LiveCaller, home: LiveHome?, to: String?): JsonObject? {
        val (work, yes) = synchronized(lock) { grant?.takeIf { it.isFor(caller, home) }?.let { it.work to it.yes } } ?: return null
        val went = work?.switchTo(to) == true
        return if (went && running(caller, home) === work) answer(work, yes) else null
    }

    override suspend fun act(caller: LiveCaller, home: LiveHome?, app: String, snapshot: String?, action: ScreenAction, ask: String?): JsonObject? {
        val work = running(caller, home, app) ?: return null
        val done = try {
            work.act(snapshot, action, ask)
        } catch (refused: LiveRefused) {
            if (running(caller, home) !== work) return null
            throw refused
        }
        return done.takeIf { running(caller, home) === work }
    }

    override suspend fun answer(caller: LiveCaller, home: LiveHome?, needsYes: String): Boolean = running(caller, home)?.let { work ->
        // Ended while it was open.
        work.answer(needsYes) && running(caller, home) === work
    } == true

    override fun check(caller: LiveCaller, home: LiveHome?, app: String?, cannotSwitchTo: String?): Boolean {
        val work = running(caller, home, app) ?: return false
        if (cannotSwitchTo != null) work.cannotSwitch(cannotSwitchTo)
        return true
    }

    override suspend fun observe(caller: LiveCaller, home: LiveHome?, app: String, query: String?): JsonObject? {
        val work = running(caller, home, app) ?: return null
        val (snapshot, rows) = work.observe()
        // Ended while it was read.
        if (running(caller, home, app) == null) return null
        return buildJsonObject {
            put("app", app)
            put("tree", if (query == null) rows.text else rows.text.lines().filter { it.contains(query, ignoreCase = true) }.joinToString("\n"))
            put("treeComplete", rows.complete && query == null)
            put("snapshot", snapshot)
            put("canWatch", true)
        }
    }

    override suspend fun watch(caller: LiveCaller, home: LiveHome?, app: String?, snapshot: String?, give: suspend (JsonPrimitive) -> Unit) {
        var last = ""
        withTimeoutOrNull(WATCHED_MILLIS) {
            while (true) {
                val work = running(caller, home, app) ?: return@withTimeoutOrNull
                if (snapshot == null || work.snapshot != snapshot) return@withTimeoutOrNull
                val picture = picture(work)
                // Ended, or in another window, since it was taken.
                if (picture != null && picture != last && running(caller, home, app)?.snapshot == snapshot) {
                    last = picture
                    give(JsonPrimitive(picture))
                }
                delay(FRAME_MILLIS.milliseconds)
            }
        }
    }

    /** Null where none may be taken now, such as while the window shows a password field. */
    private suspend fun picture(work: LiveWork): String? = try {
        QUALITIES.firstNotNullOfOrNull { quality -> Base64.getEncoder().encodeToString(work.picture(quality)).takeIf { it.length <= MOST_PICTURE } }
    } catch (_: LiveRefused) {
        null
    }

    private suspend fun refusalOf(step: suspend () -> Unit): LiveRefusal? = try {
        step()
        null
    } catch (refused: LiveRefused) {
        refused.why
    } catch (_: ComputerUseException) {
        LiveRefusal.Failed
    }

    private companion object {
        const val SECRET_BYTES = 32

        /** As long as the server's ticket lasts. */
        const val WAIT_MILLIS = 60_000

        /** As long as the server watches one view. */
        const val WATCHED_MILLIS = 10_000L
        const val FRAME_MILLIS = 500

        /** The largest picture the server takes, in letters. */
        const val MOST_PICTURE = 700_000
        val QUALITIES = listOf(75, 50, 25)

        /** After these the window never comes back. */
        val GONE = setOf(LiveRefusal.Closed, LiveRefusal.Restarted)

        fun sha256(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

internal fun ChosenWindow.toTarget(hidden: Boolean = false) = LiveTarget(id, processId, processStartedMillis, app, title, bounds.run { ScreenBox(x, y, width, height) }, spot?.let { ScreenPlace(it.x, it.y) }, hidden)

private fun LiveTarget.toWindow() = ChosenWindow(window, processId, processStartedMillis, app, title, box.run { ControlBounds(x, y, width, height) }, spot?.let { ScreenPoint(it.x, it.y) })
