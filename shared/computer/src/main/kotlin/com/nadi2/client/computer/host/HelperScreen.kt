package com.nadi2.client.computer.host

import com.nadi2.client.computer.ClickTarget
import com.nadi2.client.computer.ComputerUseBackend
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.DesktopWindow
import com.nadi2.client.computer.LeftOut
import com.nadi2.client.computer.MouseButton
import com.nadi2.client.computer.RefusalReason
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.Screenshot
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import com.nadi2.client.data.point.OwnPanels
import com.nadi2.client.data.point.PanelAsks
import com.nadi2.client.data.point.PanelInUse
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import java.util.Base64
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The screen by way of our helper, which sees and uses one window at a time. The helper is started when a bot
 * first needs the screen, and ended when none did for a while.
 *
 * A control is pressed and filled in also behind other windows. A place is clicked, and keys are typed, only while the
 * window is in front, so it is brought there first. The app's own [panels] make way for that, once for all actions of a
 * call. The helper then checks the place as if nothing had moved, so what another app has there still stops the bot.
 *
 * A picture that could not be taken leaves the elements, which can be used by number. A place needs a new picture.
 */
internal class HelperScreen(
    private val scope: CoroutineScope,
    private val apps: Apps,
    private val permissions: MacPermissions,
    private val start: suspend () -> ComputerUseBackend,
    private val ownProcess: Long = ProcessHandle.current().pid(),
    private val launchMillis: Long = 4_000,
    private val idleMillis: Long = 5 * 60_000,
    private val hold: BotHold = BotHold(),
    private val panels: () -> OwnPanels = { OwnPanels.None },
) : HostScreen {
    /** What a bot was last shown of a window. The numbers it answers with are places in [controls]. */
    private class Seen(val controls: List<UiControl>, val picture: Picture?)

    private class Picture(val frame: Long, val width: Int, val height: Int, val bounds: ControlBounds) {
        fun onScreen(x: Double, y: Double) = ScreenPoint(bounds.x + x * bounds.width / width, bounds.y + y * bounds.height / height)
    }

    private class Found(val name: String, val app: MacApp?, val window: DesktopWindow, val pictured: DesktopWindow)

    /** One bot at a time: the helper has one window open. */
    private val using = Mutex()
    private var backend: ComputerUseBackend? = null
    private var target: DesktopWindow? = null
    private val seen = mutableMapOf<Long, Seen>()
    private var idle: Job? = null

    @Volatile
    private var closed = false

    override suspend fun observe(app: String, query: String?): JsonElement = withHelper { look(it, app, query) }

    override suspend fun act(app: String, actions: List<ScreenAction>): JsonElement = withHelper { helper ->
        var completed = 0
        var error: String? = null
        panels().aside { room ->
            for (action in actions) {
                if (hold.held) {
                    // They may be asked in what made way.
                    room.back()
                    hold.free()
                }
                try {
                    perform(helper, app, action, room)
                } catch (e: HostRefusal) {
                    error = e.message
                    break
                } catch (e: ComputerUseException) {
                    error = words(e, app, action = completed + 1)
                    break
                }
                completed++
            }
        }
        hold.free()
        // Gives the window a moment to show what the last action did.
        delay(SETTLE_MILLIS.milliseconds)
        // What was done stays counted when the look after it fails, so that a bot does not do it twice.
        val observation = try {
            // Another one, when the last action ended it.
            look(helper(), app, null)
        } catch (e: HostRefusal) {
            null.also { error = error ?: e.message }
        } catch (e: ComputerUseException) {
            null.also { error = error ?: words(e, app) }
        }
        buildJsonObject {
            put("completed", completed)
            error?.let { put("error", it) }
            observation?.let { put("observation", it) }
        }
    }

    /** Ends the helper, which lets go of keys and mouse first. A call that runs is stopped by it. */
    override suspend fun close() {
        closed = true
        idle?.cancel()
        backend?.close()
    }

    private suspend fun <T> withHelper(use: suspend (ComputerUseBackend) -> T): T = using.withLock {
        idle?.cancel()
        hold.free()
        if (closed) throw HostRefusal(STOPPED)
        if (permissions.screenLocked()) throw HostRefusal("The user's screen is locked, so their apps can't be seen or used. Ask them to unlock it, then try again.")
        try {
            if (!allowed()) {
                permissions.askAccessibility()
                permissions.askScreenRecording()
                // It was told no when it started, so it would only be in the way of one that knows more.
                forget()
                throw HostRefusal(NEEDS_PERMISSION)
            }
            use(helper())
        } catch (e: ComputerUseException) {
            throw HostRefusal(words(e, null))
        } finally {
            if (!closed) idle = scope.launch { delay(idleMillis.milliseconds).also { using.withLock { forget() } } }
        }
    }

    /** macOS tells a program that already runs the answer from when it started, so a new helper can know more than the app. */
    private suspend fun allowed(): Boolean {
        if (permissions.screenRecording() && permissions.accessibility()) return true
        forget()
        return helper().permissions().let { it.screenRecording && it.accessibility }
    }

    private suspend fun helper(): ComputerUseBackend {
        if (closed) throw HostRefusal(STOPPED)
        // It is ended when it does not stop a call that took too long.
        if (backend?.running == false) forget()
        return backend ?: start().also {
            backend = it
            // Turned off while it was starting.
            if (closed) {
                it.close()
                throw HostRefusal(STOPPED)
            }
        }
    }

    private suspend fun forget() = withContext(NonCancellable) {
        backend?.close()
        backend = null
        target = null
        seen.clear()
    }

    /**
     * What a bot is told. The next call starts the helper again when it stopped by itself. [action] is the number of
     * the action that failed: one that got no answer may have been done, so a bot is never told to just try it again.
     */
    private suspend fun words(error: ComputerUseException, app: String?, action: Int? = null): String {
        val window = app?.let { "$it's window" } ?: "The window"
        return when (error) {
            is ComputerUseException.NotRunning -> {
                forget()
                when {
                    closed -> STOPPED
                    action != null -> "Screen control stopped responding, so it is not known whether action $action was done. $CHECK_FIRST"
                    else -> "Screen control stopped responding. Try again."
                }
            }
            is ComputerUseException.StaleTarget -> "$window changed since you last looked at it. Nothing was done. Observe it again."
            is ComputerUseException.Refused -> when (error.reason) {
                RefusalReason.NotInFront -> "$window did not come to the front, so that would go to another app. Ask the user to bring it to the front, or press and set its elements by number."
                RefusalReason.Covered -> "Something else is over that place in $window, so nothing was done. Ask the user to move it away, or press and set the elements by number."
                RefusalReason.WindowGone -> "$window closed or changed. Observe it again."
                RefusalReason.UserTookOver -> "The user is using the mouse or keyboard, so nothing was done. Try again once they are finished."
                RefusalReason.NoPermission -> {
                    forget()
                    NEEDS_PERMISSION
                }
                RefusalReason.Cancelled -> STOPPED
                RefusalReason.OutsideWindow, RefusalReason.Other -> error.message.orEmpty()
            }
            is ComputerUseException.TimedOut if action != null -> "Action $action took too long and was stopped, so it is not known whether it was done. $CHECK_FIRST"
            is ComputerUseException.Failed -> error.message.orEmpty()
        }.take(MAX_WORDS)
    }

    private suspend fun look(helper: ComputerUseBackend, app: String, query: String?): JsonObject {
        val found = find(helper, app)
        val tree = helper.readControls() as? UiTree.Full ?: throw ComputerUseException.Failed("The window's elements could not be read")
        val pictured = found.pictured
        // The longer side counts, and the helper takes a width.
        val widest = (LONGEST_SIDE * minOf(1.0, pictured.bounds.width.toDouble() / maxOf(1, pictured.bounds.height))).toInt().coerceAtLeast(1)
        val image = pictureOrNull(helper) { screenshot(maxWidth = widest, window = pictured.takeIf { it.id != found.window.id }) } as? Screenshot.Image
        seen[found.window.id] = Seen(tree.controls, image?.let { Picture(it.frame, it.width, it.height, pictured.bounds) })
        val bundleId = found.app?.let { apps.bundleId(it) }
        return buildJsonObject {
            put("app", found.name)
            bundleId?.let { put("bundleId", it) }
            found.window.title.takeIf { it.isNotEmpty() }?.let { put("title", it) }
            put("tree", ScreenText.of(tree, query, note = NO_PICTURE.takeIf { image == null }))
            image?.let {
                putJsonObject("image") {
                    put("mimeType", "image/jpeg")
                    put("data", Base64.getEncoder().encodeToString(it.jpeg))
                    put("width", it.width)
                    put("height", it.height)
                }
            }
        }
    }

    /**
     * Null when there is no picture because it failed or took too long. A refusal is none of these and stays one. The
     * helper that did not survive it is forgotten here, before what was seen is kept for the next.
     */
    private suspend fun pictureOrNull(helper: ComputerUseBackend, take: suspend ComputerUseBackend.() -> Screenshot): Screenshot? = try {
        helper.take()
    } catch (e: ComputerUseException) {
        if (closed || e !is ComputerUseException.Failed && e !is ComputerUseException.NotRunning) throw e
        if (e is ComputerUseException.NotRunning || !helper.running) forget()
        null
    }

    private suspend fun perform(helper: ComputerUseBackend, app: String, action: ScreenAction, room: OwnPanels.Room) {
        if (action is ScreenAction.Wait) return delay(action.ms.milliseconds)
        // Looked up each time: the action before may have closed the window, or opened another one.
        val found = find(helper, app)
        when (action) {
            is ScreenAction.Click -> {
                val button = if (action.button == "right") MouseButton.Right else MouseButton.Left
                val control = control(found, action.element)
                when {
                    control == null -> {
                        val picture = picture(found)
                        val place = ClickTarget.InImage(checkNotNull(action.x), checkNotNull(action.y), picture.width, picture.height, picture.frame)
                        inReach(helper, found, picture.onScreen(place.x, place.y), room) { helper.click(place, button, action.double) }
                    }
                    button == MouseButton.Left && !action.double -> helper.press(control)
                    else -> inReach(helper, found, control.bounds.center, room) { clickOn(helper, found, control, button, action.double) }
                }
            }
            is ScreenAction.SetValue -> helper.setText(checkNotNull(control(found, action.element)), action.value)
            is ScreenAction.Type -> {
                val control = control(found, action.element)
                // The same as typing into it, and works without the keyboard.
                if (control != null && control.editable && control.text.isEmpty()) return helper.setText(control, action.text)
                withKeyboard(helper, found, control, room) { helper.type(action.text) }
            }
            is ScreenAction.Key -> {
                val control = control(found, action.element)
                // The key that says Delete on a Mac takes away what is before the cursor.
                val key = if (action.key.equals("delete", ignoreCase = true)) "backspace" else action.key
                withKeyboard(helper, found, control, room) { helper.hotkey(action.modifiers + key) }
            }
            is ScreenAction.Scroll -> {
                if (action.direction != "up" && action.direction != "down") throw HostRefusal("Only scrolling up and down works on this computer.")
                val amount = action.amount ?: 3
                val place = scrollPlace(found, action)
                inReach(helper, found, place, room) { helper.scroll(place, if (action.direction == "up") amount else -amount) }
            }
            is ScreenAction.Menu -> {
                val menu = seen[found.window.id]?.controls?.singleOrNull { it.name == action.path.first() && "Menu" in it.role || it.name == action.path.first() && "PopUp" in it.role }
                if (menu == null || action.path.size != 2) throw HostRefusal("The menu bar can't be used on this computer. Use the window's own controls, or a keyboard shortcut.")
                helper.pick(menu, action.path[1])
            }
            is ScreenAction.Wait -> Unit
            is ScreenAction.Fill -> throw HostRefusal("The field is no longer empty or available.")
        }
    }

    /** Does [act] with the window in front and nothing of our own over [at], which is null for keys. */
    private suspend fun inReach(helper: ComputerUseBackend, found: Found, at: ScreenPoint?, room: OwnPanels.Room, act: suspend () -> Unit) {
        try {
            room.clear(at?.let { ScreenPlace(it.x, it.y) })
            // It can take a while until a panel is free, and the person may have been asked something since.
            if (hold.held) throw HostRefusal(ANSWERING)
            val above = oursAbove(helper, found).filter { it.overlaps(found.window.bounds) }
            if (above.isNotEmpty()) room.goBehind(found.window.processId, above.map { ScreenBox(it.x, it.y, it.width, it.height) })
        } catch (_: PanelInUse) {
            throw HostRefusal(PANEL_IN_USE)
        } catch (_: PanelAsks) {
            throw HostRefusal(PANEL_ASKS)
        }
        helper.bringForward()
        if (at != null) untilOursLeft(helper, found, at)
        if (hold.held) throw HostRefusal(ANSWERING)
        act()
    }

    /** The app's own windows in front of the one that is used. */
    private suspend fun oursAbove(helper: ComputerUseBackend, found: Found): List<ControlBounds> =
        helper.windows().takeWhile { it.id != found.window.id }.filter { it.processId == ownProcess }.map { it.bounds }

    /** macOS takes a window off the screen a moment after it was told to. One that stays is never clicked past. */
    private suspend fun untilOursLeft(helper: ComputerUseBackend, found: Found, at: ScreenPoint) {
        val gone = withTimeoutOrNull(LEAVE_MILLIS.milliseconds) {
            while (oursAbove(helper, found).any { at in it }) delay(LEAVE_LOOK_MILLIS.milliseconds)
        }
        if (gone == null) throw ComputerUseException.Refused("A window of this app is over that place", RefusalReason.Covered)
    }

    /** Does [act] with the keyboard in [control], or where it is in the window when that is null. */
    private suspend fun withKeyboard(helper: ComputerUseBackend, found: Found, control: UiControl?, room: OwnPanels.Room, act: suspend () -> Unit) {
        val elsewhere = control?.takeIf { !it.focused }
        inReach(helper, found, elsewhere?.bounds?.center, room) {
            if (elsewhere != null) clickOn(helper, found, elsewhere, MouseButton.Left, double = false)
            act()
        }
    }

    private suspend fun clickOn(helper: ComputerUseBackend, found: Found, control: UiControl, button: MouseButton, double: Boolean) {
        val place = control.bounds.center ?: throw HostRefusal("That element has no place in the window to click.")
        // The helper wants a picture to check the place against, and the bot's own may be of a dialog.
        val picture = pictureOrNull(helper) { screenshot() } ?: throw HostRefusal("No picture of ${found.name} could be taken, and that needs one. Nothing was done.")
        helper.click(ClickTarget.OnScreen(place, picture.frame), button, double)
    }

    private fun scrollPlace(found: Found, action: ScreenAction.Scroll): ScreenPoint {
        control(found, action.element)?.let { return it.bounds.center ?: throw HostRefusal("That element has no place in the window to scroll.") }
        val (x, y) = (action.x ?: return found.pictured.bounds.center ?: ScreenPoint(0.0, 0.0)) to checkNotNull(action.y)
        return picture(found).onScreen(x, y)
    }

    private fun control(found: Found, element: Int?): UiControl? {
        if (element == null) return null
        val controls = seen[found.window.id]?.controls ?: throw HostRefusal("Observe ${found.name} before using element numbers.")
        return controls.getOrNull(element) ?: throw HostRefusal("There is no element $element. Observe ${found.name} again.")
    }

    private fun picture(found: Found): Picture = seen[found.window.id]?.picture ?: throw HostRefusal("Observe ${found.name} before using a place in its picture.")

    /** The window of [app] in front of its others, opened in the helper. Starts the app when it is not running. */
    private suspend fun find(helper: ComputerUseBackend, app: String): Found {
        val windows = helper.windows()
        val running = matching(windows, app)
        if (running.isNotEmpty()) return opened(helper, running)
        val installed = apps.installed()
        val wanted = installed.firstOrNull { it.name.equals(app, ignoreCase = true) } ?: byBundleId(installed, app) ?: throw HostRefusal(notInstalled(app, installed, windows))
        if (isOurs(wanted.name)) throw HostRefusal(OURS)
        apps.open(wanted)
        val until = System.nanoTime() + launchMillis * 1_000_000
        while (System.nanoTime() - until < 0) {
            val own = usable(helper.windows()).filter { apps.running(it.processId) == wanted }
            if (own.isNotEmpty()) return opened(helper, own)
            delay(LAUNCH_LOOK_MILLIS.milliseconds)
        }
        throw HostRefusal(if (apps.isRunning(wanted)) "${wanted.name} is open but shows no window. Ask the user to open one, then try again." else "${wanted.name} did not open.")
    }

    /** Only by the exact name or bundle id that was approved. One like it could be another app. */
    private suspend fun matching(all: List<DesktopWindow>, app: String): List<DesktopWindow> {
        val windows = usable(all)
        val named = windows.firstOrNull { it.app.equals(app, ignoreCase = true) } ?: windows.distinctBy { it.processId }.firstOrNull { window ->
            val running = apps.running(window.processId) ?: return@firstOrNull false
            running.name.equals(app, ignoreCase = true) || '.' in app && apps.bundleId(running).equals(app, ignoreCase = true)
        }
        return windows.filter { it.processId == named?.processId }
    }

    private suspend fun byBundleId(installed: List<MacApp>, app: String): MacApp? = if ('.' in app) installed.firstOrNull { apps.bundleId(it).equals(app, ignoreCase = true) } else null

    private suspend fun opened(helper: ComputerUseBackend, windows: List<DesktopWindow>): Found {
        val process = windows.first().processId
        val app = apps.running(process)
        val name = windows.first().app
        // Its approval cards are in there, and a bot must not answer its own.
        if (process == ownProcess || isOurs(name) || app != null && isOurs(app.name)) throw HostRefusal(OURS)
        val before = windows.takeWhile { it.id != target?.id }
        val current = windows.getOrNull(before.size)?.takeIf { it.processId == target?.processId && it.processStartedMillis == target?.processStartedMillis }
        if (current != null && before.all { it.belongsToTarget }) return Found(name, app, current, before.firstOrNull { it.dialog } ?: current)
        val window = windows.first()
        helper.open(window)
        target = window
        // The helper counts its pictures from one again, so an older number would name another picture.
        seen.entries.forEach { it.setValue(Seen(it.value.controls, picture = null)) }
        return Found(name, app, window, window)
    }

    private fun notInstalled(app: String, installed: List<MacApp>, windows: List<DesktopWindow>): String {
        val near = (windows.map { it.app } + installed.map { it.name }).filter { it.contains(app, ignoreCase = true) }.distinct().take(3)
        if (near.isEmpty()) return "No app named \"$app\" is installed. Ask the user for the app's exact name."
        return "No app is named exactly \"$app\". Installed apps with similar names: ${near.joinToString(", ")}."
    }

    private companion object {
        const val SETTLE_MILLIS = 300L
        const val LAUNCH_LOOK_MILLIS = 400L
        const val LONGEST_SIDE = 1568

        /** How long our own window may take to leave the screen, and how often that is looked at. */
        const val LEAVE_MILLIS = 1_000L
        const val LEAVE_LOOK_MILLIS = 30L
        const val MAX_WORDS = 500

        /** An app's icon in the menu bar is a window too, and never the one a bot means. */
        const val LOWEST_WINDOW = 60
        const val CHECK_FIRST = "Check the window before you do it again."
        const val PANEL_IN_USE = "The user is typing or pointing in Nadi Bot's panel over the screen, so nothing was done. Try again once they are finished."
        const val PANEL_ASKS = "A Nadi Bot window in the way has a question for the user, so nothing was done. Ask them to answer it or to move that window, then try again."
        const val ANSWERING = "The user is answering a question in Nadi Bot, so nothing was done. Try again once they are finished."
        const val OURS = "Nadi Bot can't use its own window."
        const val NEEDS_PERMISSION =
            "Nadi Bot needs Accessibility and Screen Recording access on this Mac. Ask the user to open Settings > Computers in Nadi Bot, allow both, then try again."

        fun isOurs(name: String) = name.equals("Nadi Bot", ignoreCase = true)

        fun ControlBounds.overlaps(other: ControlBounds) = x < other.x + other.width && other.x < x + width && y < other.y + other.height && other.y < y + height

        fun usable(windows: List<DesktopWindow>) = windows.filter { it.bounds.height >= LOWEST_WINDOW || it.belongsToTarget }
    }
}

/** Above the elements when there is no picture. In their text, as that is what a bot is sure to read. */
internal const val NO_PICTURE = "(No picture of the window could be taken this time. Use the elements by number; a place in the window can't be clicked without a picture.)"

/**
 * A window's elements as text for a bot, one on a row, with the number to name it by. The text of a web page comes
 * after them. The server reads these rows too, to say what a number is: a row with a number is always an element, and
 * the others have no number, no bullet and no indent, so that they are never taken for one or for a part of the one above.
 */
internal object ScreenText {
    private const val MAX_ROWS = 400
    private const val MAX_CHARS = 40_000
    private const val TEXTS = "Text on the page, which can only be read:"
    private const val CUT = "\nSome rows were cut off. Observe again with a query to find the rest."

    /** [note] stands above the rows, whatever the [query]. */
    fun of(tree: UiTree.Full, query: String?, note: String? = null): String {
        val above = listOfNotNull(note, missing(tree.leftOut)).joinToString("") { "$it\n" }
        val most = MAX_CHARS - above.length
        val rows = tree.controls.mapIndexed { number, control -> "[$number] ${row(control)}" }.filter { query == null || it.contains(query, ignoreCase = true) }
        val text = rows.take(MAX_ROWS).joinToString("\n")
        // Without a word of what is missing, a cut reading is one of these too.
        val isWhole = !tree.truncated || tree.leftOut.isNotEmpty()
        if (!isWhole || rows.size > MAX_ROWS || text.length > most) return above + text.take(most - CUT.length) + CUT
        return above + text + texts(tree, query, most - text.length, first = text.isEmpty())
    }

    /** As many whole texts as there is [room] for below the elements. */
    private fun texts(tree: UiTree.Full, query: String?, room: Int, first: Boolean): String {
        val lines = tree.texts.map { "${if (it.isRow) "Row" else "Text"} \"${it.text.oneLine()}\"" }.filter { query == null || it.contains(query, ignoreCase = true) }
        if (lines.isEmpty()) return ""
        val all = StringBuilder(if (first) TEXTS else "\n$TEXTS")
        if (all.length + CUT.length > room) return ""
        for (line in lines) {
            if (all.length + 1 + line.length + CUT.length > room) return "$all$CUT"
            all.append('\n').append(line)
        }
        return all.toString()
    }

    private fun missing(leftOut: Set<LeftOut>): String? {
        val parts = leftOut.sorted().map {
            when (it) {
                LeftOut.Depth -> "some elements are too deep inside the window"
                LeftOut.Children -> "a list has too many elements"
                LeftOut.Total -> "there are too many elements"
                LeftOut.Time -> "the app was too slow to give all"
                LeftOut.Text -> "there is too much text"
                LeftOut.Unnamed -> "some buttons or fields have no name and can only be seen in the picture"
                LeftOut.Page -> "the browser gave no web page that can be read, which may still be loading"
            }
        }
        if (parts.isEmpty()) return null
        val more = if (leftOut.any { it != LeftOut.Unnamed }) " Scroll or wait, then observe again for the rest." else ""
        return "(Not everything in the window is listed: ${parts.joinToString("; ")}.$more)"
    }

    private fun row(control: UiControl): String = buildList {
        add(control.role.removePrefix("AX"))
        if (control.name.isNotEmpty()) add("\"${control.name.oneLine()}\"")
        if (control.text.isNotEmpty() && control.text != control.name) add("= \"${control.text.oneLine()}\"")
        if (control.editable) add("(editable)")
        if (control.focused) add("(focused)")
    }.joinToString(" ")

    private fun String.oneLine() = replace(Regex("\\s+"), " ").trim()
}
