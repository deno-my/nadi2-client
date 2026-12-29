package com.nadi2.client.computer.live

import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.data.live.LiveAnswer
import com.nadi2.client.data.live.LiveEnd
import com.nadi2.client.data.live.LiveGrant
import com.nadi2.client.data.live.LiveLook
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveStart
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.live.LiveYes
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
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

    /** Whether the permission still holds. It does not wait for the window. */
    fun check(caller: LiveCaller, home: LiveHome?, app: String?): Boolean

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
    private val time: TimeSource = TimeSource.Monotonic,
    private val watchMillis: Long = 500,
) : LiveStart,
    LiveDevice {
    private class Grant(val windows: LiveWindows, val window: ChosenWindow, val yes: LiveYes, val home: LiveHome, val secret: String, val callId: String) {
        /** The server was let start with it, whatever came of that. */
        @Volatile var used = false

        @Volatile var live: LiveWindow? = null

        /** Names the last reading. */
        @Volatile var snapshot: String? = null

        /** The window's app, as both sides name it. */
        val app = window.app.take(MOST_APP).ifBlank { "App" }
    }

    private val lock = Any()
    private var picking: LiveWindows? = null
    private var grant: Grant? = null
    private val mutableEnded = MutableSharedFlow<LiveEnd>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val ended: Flow<LiveEnd> = mutableEnded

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
        val made = synchronized(lock) {
            // Closed, or signed out, while the window was looked at.
            if (windows == null || picking !== windows || this.home != home) return LiveAnswer.Refused(LiveRefusal.Stopped)
            val before = grant
            grant = Grant(windows, seen.toWindow(), yes, home, secret, callId)
            picking = null
            before?.windows?.let(::letGo)
            checkNotNull(grant)
        }
        scope.launch { follow(made) }
        return LiveAnswer.Given(LiveGrant(secret, sha256(secret), callId))
    }

    override fun leave() {
        synchronized(lock) { picking.also { picking = null } }?.let(::letGo)
    }

    override fun end() {
        take { true }
    }

    /** Ends it with the screen's lock, with its window, and when no session came of it in time. */
    private suspend fun follow(made: Grant) {
        val since = time.markNow()
        while (synchronized(lock) { grant === made }) {
            if (locked()) return over(LiveRefusal.Locked) { it === made }
            if (!made.used && since.elapsedNow() >= WAIT_MILLIS.milliseconds) return over(LiveRefusal.Failed) { it === made }
            val refusal = refusalOf { made.windows.again(made.window) }
            if (refusal in GONE) return over(checkNotNull(refusal)) { it === made }
            delay(watchMillis.milliseconds)
        }
    }

    /** Takes the permission away for good, when it is the one meant, and then lets go of its window. */
    private fun take(which: (Grant) -> Boolean): Grant? {
        val old = synchronized(lock) { grant?.takeIf(which)?.also { grant = null } } ?: return null
        letGo(old.windows)
        return old
    }

    private fun over(why: LiveRefusal, which: (Grant) -> Boolean) {
        take(which)?.let { mutableEnded.tryEmit(LiveEnd(why, began = it.live != null)) }
    }

    /** Its helper ends by itself, which nobody waits for. */
    private fun letGo(windows: LiveWindows) {
        scope.launch { windows.close() }
    }

    private fun Grant.isFor(caller: LiveCaller, from: LiveHome?): Boolean =
        caller.secret != null && MessageDigest.isEqual(secret.toByteArray(), caller.secret.toByteArray()) &&
            caller.callId == callId && caller.botId == yes.botId && caller.spaceId == yes.spaceId && from == home

    /** The session [caller] has the permission for, once it began. */
    private fun running(caller: LiveCaller, home: LiveHome?, app: String?): Pair<Grant, LiveWindow>? = synchronized(lock) {
        val grant = grant?.takeIf { it.isFor(caller, home) && it.app == app } ?: return null
        grant.live?.let { grant to it }
    }

    override suspend fun session(caller: LiveCaller, home: LiveHome?): JsonObject? {
        val grant = synchronized(lock) {
            // Used before the window is even opened, so of two attempts at one moment only one is the first.
            grant?.takeIf { it.isFor(caller, home) && !it.used }?.also { it.used = true }
        } ?: return null
        try {
            if (locked()) throw LiveRefused(LiveRefusal.Locked, "The screen is locked")
            val live = grant.windows.open(grant.window)
            synchronized(lock) { if (this.grant === grant) grant.live = live }
        } catch (refused: LiveRefused) {
            over(refused.why) { it === grant }
        } catch (_: ComputerUseException) {
            over(LiveRefusal.Failed) { it === grant }
        } catch (gone: CancellationException) {
            // The server does not wait for the answer any more.
            over(LiveRefusal.Failed) { it === grant }
            throw gone
        }
        if (running(caller, home, grant.app) == null) return null
        return buildJsonObject {
            put("app", grant.app)
            put("name", grant.app)
            put("permission", "session")
            put("switching", grant.yes.switching)
        }
    }

    override fun check(caller: LiveCaller, home: LiveHome?, app: String?): Boolean = running(caller, home, app) != null

    override suspend fun observe(caller: LiveCaller, home: LiveHome?, app: String, query: String?): JsonObject? {
        val (grant, live) = running(caller, home, app) ?: return null
        val rows = live.read().rows
        val snapshot = UUID.randomUUID().toString()
        grant.snapshot = snapshot
        // Ended while it was read.
        if (running(caller, home, app) == null) return null
        return buildJsonObject {
            put("app", grant.app)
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
                val (grant, live) = running(caller, home, app) ?: return@withTimeoutOrNull
                if (grant.snapshot != snapshot) return@withTimeoutOrNull
                val picture = picture(live)
                // Ended while it was taken.
                if (picture != null && picture != last && running(caller, home, app) != null) {
                    last = picture
                    give(JsonPrimitive(picture))
                }
                delay(FRAME_MILLIS.milliseconds)
            }
        }
    }

    /** Null where none may be taken now, such as while the window shows a password field. */
    private suspend fun picture(live: LiveWindow): String? = try {
        QUALITIES.firstNotNullOfOrNull { quality -> Base64.getEncoder().encodeToString(live.picture(quality).jpeg).takeIf { it.length <= MOST_PICTURE } }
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
        const val MOST_APP = 200

        /** The largest picture the server takes, in letters. */
        const val MOST_PICTURE = 700_000
        val QUALITIES = listOf(75, 50, 25)

        /** After these the window never comes back. */
        val GONE = setOf(LiveRefusal.Closed, LiveRefusal.Restarted)

        fun sha256(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

        fun ChosenWindow.toTarget(hidden: Boolean = false) = LiveTarget(id, processId, processStartedMillis, app, title, bounds.run { ScreenBox(x, y, width, height) }, spot?.let { ScreenPlace(it.x, it.y) }, hidden)

        fun LiveTarget.toWindow() = ChosenWindow(window, processId, processStartedMillis, app, title, box.run { ControlBounds(x, y, width, height) }, spot?.let { ScreenPoint(it.x, it.y) })
    }
}
