package com.nadi2.client.computer.live

import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.DesktopWindow
import com.nadi2.client.computer.MouseButton
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import com.nadi2.client.computer.helper.HelperBackend
import com.nadi2.client.computer.helper.HelperError
import com.nadi2.client.computer.helper.SharedHelper
import com.nadi2.client.computer.helper.WireActed
import com.nadi2.client.computer.helper.WireAgain
import com.nadi2.client.computer.helper.WireChosen
import com.nadi2.client.computer.helper.WireControls
import com.nadi2.client.computer.helper.WireScreenshot
import com.nadi2.client.computer.helper.WireWindows
import com.nadi2.client.computer.helper.toBounds
import com.nadi2.client.data.live.LiveRefusal
import java.util.Base64
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** The window a person chose for Live Assist. The three numbers together name it for good, and nothing else is used to find it. */
data class ChosenWindow(
    val id: Long,
    val processId: Long,
    val processStartedMillis: Long,
    val app: String,
    val title: String,
    val bounds: ControlBounds,
    /** The clicked place, from the window's corner. Null when the window was chosen by the shortcut. */
    val spot: ScreenPoint?,
)

/** A chosen window as it is now. [hidden] is also minimized or on another desktop: it still comes to the front. */
data class SeenAgain(val window: ChosenWindow, val hidden: Boolean)

/** Where an action really happened, from the helper and never from what a model said. Both are null when the app does not say. */
data class ActedAt(
    /** The place of the click, or the middle of the thing that was used. */
    val at: ScreenPoint?,
    /** The thing that was pressed, the field that was typed into, or the window that was scrolled. */
    val bounds: ControlBounds?,
)

/** What a person did at their own mouse or keyboard. Which key it was is never known here. */
enum class PersonInput { Move, Click, Scroll, Key }

/** A refusal of Live Assist. Its message says nothing of what is on the screen. */
class LiveRefused internal constructor(val why: LiveRefusal, message: String) : Exception(message) {
    internal constructor(error: HelperError) : this(
        when (error.code) {
            "window_gone" -> LiveRefusal.Closed
            "window_changed" -> LiveRefusal.Restarted
            "not_in_front", "covered" -> LiveRefusal.NotInFront
            "outside_window", "wrong_target" -> LiveRefusal.Outside
            "stale", "not_found" -> LiveRefusal.Changed
            "ambiguous" -> LiveRefusal.Unclear
            "private" -> LiveRefusal.Private
            "protected" -> LiveRefusal.Password
            "own_window" -> LiveRefusal.OwnWindow
            "locked" -> LiveRefusal.Locked
            "blocked" -> LiveRefusal.Command
            "not_allowed" -> LiveRefusal.NotAllowed
            "no_permission" -> LiveRefusal.NoPermission
            "user_took_over" -> LiveRefusal.Person
            "cancelled", "dropped" -> LiveRefusal.Stopped
            else -> LiveRefusal.Failed
        },
        error.message,
    )
}

/**
 * Finds the window for a live session and opens it, with a session of its own of the helper. Each call throws [LiveRefused], or `ComputerUseException` when the helper itself fails.
 */
class LiveWindows internal constructor(
    private val backend: HelperBackend,
    private val ownProcess: Long = ProcessHandle.current().pid(),
) {
    /** Refuses when the system does not let the helper look at windows. */
    internal suspend fun ready() {
        if (!backend.permissions().accessibility) throw LiveRefused(LiveRefusal.NoPermission, "The system does not let this app read windows")
    }

    /** The window at a place on the screen, below the app's own [layers]. Nothing of it is read but its title, and no picture is taken. */
    suspend fun at(place: ScreenPoint, layers: List<Long>): ChosenWindow = choose("window_at") {
        put("x", place.x)
        put("y", place.y)
        putJsonArray("layers") { layers.forEach { add(JsonPrimitive(it)) } }
    }

    /** The window the person works in. [LiveRefusal.Unclear] when that is not certain. */
    suspend fun inFront(): ChosenWindow = choose("front_window") {}

    /** [window] once more, found by its three numbers and with its title now. Works while it is hidden, and shows nothing. */
    suspend fun again(window: ChosenWindow): SeenAgain {
        refuseOwn(window)
        val now = backend.live<WireAgain>("window_again", ofTarget = false) {
            put("window", window.id)
            put("pid", window.processId)
            put("started_ms", window.processStartedMillis)
        }
        val bounds = now.bounds.toBounds()
        // The place moves with the window. It says nothing any more once the window is too small for it.
        val spot = window.spot?.takeIf { it.x < bounds.width && it.y < bounds.height }
        return SeenAgain(window.copy(title = now.title, bounds = bounds, spot = spot), now.hidden)
    }

    private suspend fun choose(method: String, params: JsonObjectBuilder.() -> Unit): ChosenWindow =
        backend.live<WireChosen>(method, ofTarget = false, params).let {
            ChosenWindow(it.window, it.pid, it.startedMillis, it.app, it.title, it.bounds.toBounds(), it.spot?.toPoint()).also(::refuseOwn)
        }

    /** Holds the helper to [window] until [close], and brings it to the front. [switching] is what the person allowed, and stays so. */
    suspend fun open(window: ChosenWindow, switching: Boolean = false): LiveWindow {
        refuseOwn(window)
        backend.openLive(window.id, window.processId, window.processStartedMillis, switching)
        val opened = LiveWindow(backend, window, switching, ownProcess)
        try {
            opened.toFront()
        } catch (failed: Exception) {
            // Or the helper would refuse to look at any other window.
            withContext(NonCancellable) { backend.live<JsonObject>("close", ofTarget = false) }
            throw failed
        }
        return opened
    }

    private fun refuseOwn(window: ChosenWindow) {
        if (window.processId == ownProcess) throw LiveRefused(LiveRefusal.OwnWindow, "It is a window of this app")
    }

    /** Ends the session, and the helper when nobody else uses it. Does not wait for a running action. */
    suspend fun close() = backend.close()

    companion object {
        /** Joins [helper], or starts it. Asks the person for nothing. */
        suspend fun start(helper: SharedHelper): LiveWindows = LiveWindows(HelperBackend.start(helper))
    }
}

/**
 * The one window of a live session, with its own menus, sheets and dialogs. The helper checks each step right before
 * it. This checks the same window by its own list first, so that neither alone can act outside of it.
 *
 * Only [goTo] leaves it, and not without [switching]. A click, a scroll and keys bring the window to the front first.
 */
class LiveWindow internal constructor(private val backend: HelperBackend, window: ChosenWindow, private val switching: Boolean, private val ownProcess: Long) {
    /** What was read, and the control of each number in [rows]. [dialogs] are the numbers of those windows that are one. */
    class Reading internal constructor(val rows: LiveRows, val controls: List<UiControl>, internal val dialogs: Set<Long>)

    /** A picture of the window, or of its dialog when one is open. */
    class Picture internal constructor(internal val of: Long, internal val frame: Long, val width: Int, val height: Int, val jpeg: ByteArray)

    /** One step at a time, with its checks. */
    private val using = Mutex()

    /** The window it is in now. */
    @Volatile var window: ChosenWindow = window
        private set

    /** Takes the title and place of [now], when that is still the window. */
    @Synchronized internal fun keep(now: ChosenWindow) {
        if (now.id == window.id && now.processId == window.processId && now.processStartedMillis == window.processStartedMillis) window = now
    }

    /** What the person does at the mouse and keyboard, from the start of the session. For one listener. */
    val person: Flow<PersonInput> = backend.noticed.receiveAsFlow().mapNotNull { what -> PersonInput.entries.firstOrNull { it.name.equals(what, ignoreCase = true) } }

    /** The process that made each click and key anywhere on the computer, other than the bot's own. For one listener. */
    val presses: Flow<Long> = backend.presses.receiveAsFlow()

    suspend fun toFront() = using.withLock { bringForward() }

    /** The windows it may go to, front to back. */
    suspend fun others(): List<ChosenWindow> = using.withLock {
        mayLeave()
        backend.live<WireWindows>("others").windows.filter { it.pid != ownProcess }
            .map { ChosenWindow(it.window, it.pid, it.startedMillis, it.app, it.title, it.bounds.toBounds(), spot = null) }
    }

    /** Goes on in [other], also after its window closed. When that is refused it stays where it was. */
    suspend fun goTo(other: ChosenWindow) = using.withLock {
        mayLeave()
        if (other.processId == ownProcess) throw LiveRefused(LiveRefusal.OwnWindow, "It is a window of this app")
        backend.switchLive(other.id, other.processId, other.processStartedMillis)
        synchronized(this) { window = other }
    }

    private fun mayLeave() {
        if (!switching) throw LiveRefused(LiveRefusal.NotAllowed, "This session stays in its window")
    }

    /** Clicks and scrolls go past these windows of this app, which have to let them through themselves. */
    suspend fun lookThrough(layers: List<Long>) = using.withLock {
        backend.live<JsonObject>("layers", ofTarget = false) { putJsonArray("layers") { layers.forEach { add(JsonPrimitive(it)) } } }
        Unit
    }

    suspend fun read(): Reading = using.withLock {
        val ours = ours()
        val tree = backend.live<WireControls>("controls").toTree() as? UiTree.Full ?: throw LiveRefused(LiveRefusal.Failed, "The controls were not all given")
        tree.controls.forEach { inside(it, ours) }
        Reading(LiveRows.of(tree), tree.controls, ours.filter { it.dialog }.map { it.id }.toSet())
    }

    suspend fun picture(quality: Int = 75): Picture = using.withLock {
        val ours = ours()
        val shown = ours.firstOrNull { it.dialog } ?: ours.first { it.id == window.id }
        val widest = (LONGEST_SIDE * minOf(1.0, shown.bounds.width.toDouble() / maxOf(1, shown.bounds.height))).toInt().coerceAtLeast(1)
        val picture = backend.live<WireScreenshot>("screenshot") {
            put("max_width", widest)
            put("quality", quality)
            put("window", shown.id)
        }
        Picture(shown.id, picture.frame, picture.width, picture.height, Base64.getDecoder().decode(picture.jpeg))
    }

    suspend fun press(control: UiControl): ActedAt = onControl("press", control) {}

    suspend fun fill(control: UiControl, text: String): ActedAt = onControl("fill", control) { put("text", text) }

    /** Opens [menu] and presses the item with exactly this name. */
    suspend fun pick(menu: UiControl, item: String): ActedAt = onControl("pick", menu) { put("item", item) }

    /** Clicks a pixel of [picture]. */
    suspend fun click(picture: Picture, x: Double, y: Double, button: MouseButton = MouseButton.Left, double: Boolean = false): ActedAt = inFront { ours ->
        val isInside = x >= 0 && y >= 0 && x < picture.width && y < picture.height
        if (!isInside || ours.none { it.id == picture.of }) throw outside()
        act("click") {
            put("frame", picture.frame)
            put("x", x)
            put("y", y)
            putJsonArray("image") {
                add(JsonPrimitive(picture.width))
                add(JsonPrimitive(picture.height))
            }
            put("button", button.name.lowercase())
            put("double", double)
        }
    }

    /** Turns the wheel at a place on the screen; above zero is up. */
    suspend fun scroll(at: ScreenPoint, clicks: Int): ActedAt = inFront { ours ->
        if (ours.none { at in it.bounds }) throw outside()
        act("scroll") {
            put("x", at.x)
            put("y", at.y)
            put("clicks", clicks)
        }
    }

    suspend fun type(text: String): ActedAt = inFront { act("type") { put("text", text) } }

    /** Presses keys together, for example `cmd` and `c`. */
    suspend fun keys(keys: List<String>): ActedAt = inFront {
        act("hotkey") { putJsonArray("keys") { keys.forEach { add(JsonPrimitive(it)) } } }
    }

    private suspend fun onControl(method: String, control: UiControl, more: JsonObjectBuilder.() -> Unit): ActedAt = using.withLock {
        inside(control, ours())
        act(method) {
            with(backend) { control(control) }
            more()
        }
    }

    private suspend fun inFront(step: suspend (List<DesktopWindow>) -> ActedAt): ActedAt = using.withLock {
        bringForward()
        step(ours())
    }

    private suspend fun bringForward() {
        backend.live<JsonObject>("forward")
    }

    /** The window and what belongs to it, front to back, or a refusal when it is not the same window any more. */
    private suspend fun ours(): List<DesktopWindow> {
        val listed = backend.live<WireWindows>("windows", ofTarget = false).windows.map { it.toWindow() }
        val same = listed.firstOrNull { it.id == window.id } ?: throw LiveRefused(LiveRefusal.Closed, "The window is not on the screen any more")
        if (same.processId != window.processId || same.processStartedMillis != window.processStartedMillis) {
            throw LiveRefused(LiveRefusal.Restarted, "The window now belongs to another process")
        }
        return listed.filter { it.id == window.id || it.belongsToTarget && it.processId == window.processId }
    }

    /** The helper begins the id of a control with the number of its window. */
    private fun inside(control: UiControl, ours: List<DesktopWindow>) {
        val number = control.id.substringBefore('/').toLongOrNull()
        if (ours.none { it.id == number }) throw outside()
    }

    private suspend fun act(method: String, params: JsonObjectBuilder.() -> Unit): ActedAt =
        backend.live<WireActed>(method, params = params).let { ActedAt(it.at?.toPoint(), it.bounds?.toBounds()) }

    private fun outside() = LiveRefused(LiveRefusal.Outside, "That is not in the chosen window")

    private companion object {
        /** The largest picture the server takes. */
        const val LONGEST_SIDE = 1568
    }
}

private fun List<Int>.toPoint(): ScreenPoint {
    require(size == 2) { "there are $size numbers, not 2" }
    return ScreenPoint(this[0].toDouble(), this[1].toDouble())
}
