package com.nadi2.client.computer.pilot

import com.nadi2.client.computer.ClickTarget
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.DesktopWindow
import com.nadi2.client.computer.RefusalReason
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.Screenshot
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import com.nadi2.client.computer.helper.HelperBackend
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.runBlocking

/**
 * Tries the helper outside the app, on a Mac. Dev only: it is in src/test, which nothing ships.
 *
 *     ./gradlew :shared:computer:installPilot
 *     shared/computer/build/pilot/pilot.sh <check|run> [report file]
 *
 * - `check` prints what macOS allows and which program it names. It captures nothing and asks for nothing.
 * - `run` moves the mouse, types and captures its own test windows, for about a minute. They cover the main
 *   screen. It starts only once someone presses Return in a terminal. Pictures and texts are measured and
 *   dropped, never saved. The report goes to REAL-RUN-HELPER.md beside pilot.sh unless another file is named.
 */
fun main(args: Array<String>) {
    val mode = args.getOrNull(0)
    if (mode !in setOf("check", "run")) {
        System.err.println("usage: pilot.sh <check|run> [full path of a report file]")
        exitProcess(64)
    }
    val helper = Path.of(HELPER).toAbsolutePath()
    check(helper.exists()) { "the helper is missing: run installPilot again" }
    val window = PilotWindow.build(Path.of("PilotWindow.swift").toAbsolutePath())
    val allowed = PilotWindow.allowed(window)
    println("macOS judges this run by: ${allowed.program}")
    println("Screen Recording: ${allowed.screenRecording.asAllowed()}, Accessibility: ${allowed.accessibility.asAllowed()}")
    val ok = if (mode == "check") {
        runBlocking { checkHelper(helper, allowed) }
    } else {
        check(allowed.screenRecording && allowed.accessibility) { "Allow both for the program above first. Nothing was started." }
        val console = checkNotNull(System.console()) { "This needs someone at a terminal. Nothing was started." }
        println("This moves the mouse, types and captures its own test windows for about a minute.")
        console.readLine("Press Return to start, Control-C to stop. ")
        val pilot = PilotRun(window, helper)
        val done = runBlocking { pilot.run() }
        println(pilot.report())
        val report = Path.of(args.getOrNull(1) ?: "REAL-RUN-HELPER.md").toAbsolutePath()
        report.writeText(pilot.report())
        println("Written to $report")
        done
    }
    val left = ProcessHandle.current().children().filter { it.isAlive }.count()
    println("Processes left behind: $left")
    exitProcess(if (ok && left == 0L) 0 else 1)
}

private const val HELPER = "nadi2-computer-helper"

private fun Boolean.asAllowed() = if (this) "allowed" else "NOT allowed"

/** Asks the helper for its status only. It says what macOS allows without looking at the screen. */
private suspend fun checkHelper(helper: Path, allowed: Allowed): Boolean {
    val backend = HelperBackend.start(listOf(helper.toString()))
    try {
        val permissions = backend.permissions()
        val agrees = permissions.screenRecording == allowed.screenRecording && permissions.accessibility == allowed.accessibility
        println("The helper answers and ${if (agrees) "says the same" else "says OTHERWISE: $permissions"}")
        val network = OpenFiles.of(backend.processId)
        println("Network ports it has open: ${network.ports.size}")
        return agrees && network.ports.isEmpty()
    } finally {
        backend.close()
    }
}

/** The tasks and the measurements, on the pilot's own windows. */
private class PilotRun(private val windowBinary: Path, private val helper: Path) {
    private val steps = PilotSteps(::covered) { target.state().mouse }
    private val notes get() = steps.notes
    private lateinit var target: PilotWindow
    private var decoy: PilotWindow? = null
    private lateinit var backend: HelperBackend

    /** Why the next menu cannot be tried: the one before it did not go away. */
    private var menuStuck: String? = null

    suspend fun run(): Boolean {
        println("Starting in 5 seconds. Leave the mouse and keyboard alone for about a minute. Escape ends it.")
        Thread.sleep(5_000)
        target = PilotWindow(windowBinary, "Target")
        try {
            // Before anything moves the mouse, so that nothing of the person's can be clicked.
            check(target.waitFor(5_000) { it.active }) { "the test window did not come to the front" }
            Thread.sleep(500)
            covered()
            backend = HelperBackend.start(listOf(helper.toString()))
            try {
                backend.open(windowOf(target))
                steps.part("Measure sizes") { sizes() }
                repeat(5) { pressByName() }
                repeat(3) { pressByMouse() }
                repeat(5) { fillField(it) }
                typeWithKeys()
                repeat(3) { pickFromMenu(if (it % 2 == 0) "Blue" else "Green") }
                repeat(2) { pickInOneCall(if (it % 2 == 0) "Red" else "Green") }
                scrollToHidden()
                repeat(3) { shortcut() }
                steps.part("Click on old pictures") { staleClick() }
                for (byMouse in listOf(false, true)) {
                    ownWindow("sheet", "Sheet button", byMouse) { it.sheetPresses }
                    ownWindow("dialog", "Dialog button", byMouse) { it.dialogPresses }
                }
                steps.part("Work behind another app") { behindAnotherApp() }
                noPorts()
            } finally {
                backend.close()
            }
        } catch (e: Exception) {
            notes += "ENDED EARLY: ${e.message}"
        } finally {
            decoy?.close()
            target.close()
        }
        return notes.none { it.startsWith("ENDED EARLY") } && steps.allOk
    }

    /** Ends the run when something else is in front, so that nothing of the person's is clicked. */
    private fun covered() {
        val ours = target.state().active || decoy?.state()?.active == true
        check(ours) { "another app came to the front" }
    }

    private suspend fun <T> look(block: suspend () -> T): T {
        covered()
        return block().also { covered() }
    }

    /** By its process. The titles of the person's own windows are in the same list, and are not looked at or kept. */
    private suspend fun windowOf(window: PilotWindow): DesktopWindow =
        backend.windows().firstOrNull { it.processId == window.pid && it.title == "Nadi Bot pilot ${window.name}" }
            ?: error("the ${window.name} window is not in the helper's list")

    private suspend fun controls(): List<UiControl> {
        val tree = look { backend.readControls() } as UiTree.Full
        // Nothing at all is a poor reading, not one of another window.
        val fits = tree.controls.isEmpty() || tree.controls.any { it.name == "Window Target" }
        check(fits) { "the controls read are not those of the target" }
        return tree.controls
    }

    private suspend fun control(name: String): UiControl =
        controls().firstOrNull { it.name == name } ?: throw StepFailed("no control called $name")

    private suspend fun sizes() {
        look {
            val tree = backend.readControls() as UiTree.Full
            notes += "Full tree: ${tree.controls.size} controls, ${tree.controls.asLines().length} characters as lines"
            backend.setText(control("Name"), "Changed")
            when (val changes = backend.readControls(since = tree.revision)) {
                is UiTree.Changes -> {
                    val lines = (changes.added + changes.changed).asLines()
                    notes += "Changes only, after one field changed: ${lines.length} characters as lines"
                }
                is UiTree.Full -> throw StepFailed("the helper sent the whole tree instead of the changes")
            }
        }
        val picture = look { backend.screenshot() } as Screenshot.Image
        notes += "Screenshot: ${picture.jpeg.size} bytes, ${picture.width}x${picture.height}"
        val again = look { backend.screenshot(since = picture.frame) }
        notes += "Asked again with nothing changed: ${if (again is Screenshot.Unchanged) "not sent again" else "sent again"}"
    }

    private fun List<UiControl>.asLines() = joinToString("\n") {
        val (x, y, width, height) = it.bounds
        "${it.id} ${it.role} ${it.name} ${it.text} $x,$y,$width,$height"
    }

    private suspend fun pressByName() {
        val before = target.state().presses
        steps.step("Press a button (by name)") {
            backend.press(control("Press me"))
            target.waitFor { it.presses == before + 1 }
        }
    }

    private suspend fun pressByMouse() {
        val before = target.state().presses
        steps.step("Press a button (with the mouse)") {
            val middle = control("Press me").bounds.center!!
            val frame = look { backend.screenshot() }.frame
            backend.click(ClickTarget.OnScreen(middle, frame))
            target.waitFor { it.presses == before + 1 }
        }
    }

    private suspend fun fillField(round: Int) = steps.step("Fill a text field") {
        backend.setText(control("Name"), "Aminah $round")
        target.waitFor { it.field == "Aminah $round" }
    }

    private suspend fun typeWithKeys() = steps.step("Type with the keyboard") {
        backend.setText(control("Name"), "")
        val middle = control("Name").bounds.center!!
        backend.click(ClickTarget.OnScreen(middle, look { backend.screenshot() }.frame))
        val text = "Aminah types a longer text 😀"
        backend.type(text)
        target.waitFor { it.field == text }
    }

    private suspend fun pickFromMenu(colour: String) {
        steps.step("Pick from a menu") {
            menuStuck?.let { throw StepFailed(it) }
            val opens = target.state().menuOpens
            val menu = control("Colour")
            // A menu keeps its app busy while it is open, so the press that opens it may be reported as failed.
            try {
                backend.press(menu)
            } catch (e: ComputerUseException.Failed) {
                notes += "Opening the menu for $colour was reported as: ${e.message}"
            }
            // By the window's own account first, so that what follows measures the driver alone.
            val start = TimeSource.Monotonic.markNow()
            val opened = target.waitFor(MENU_LIMIT.inWholeMilliseconds) { it.menuOpens > opens }
            val wait = "${start.elapsedNow().inWholeMilliseconds} ms"
            val reading = readUntil(MENU_LIMIT, read = ::controls) { all -> all.any { it.name == colour } }
            val said = if (opened) "said it was open $wait after the press" else "did NOT say it was open within $wait"
            notes += "Menu for $colour: the window $said; " +
                "the driver ${if (reading.asWanted) "showed" else "did NOT show"} the item after $reading"
            if (!reading.asWanted) {
                // Only ever a test window's: controls() ends the run on any other.
                notes += "Controls read instead of $colour: ${reading.controls.joinToString { it.name }.ifEmpty { "none" }}"
                throw StepFailed("no control called $colour after $reading")
            }
            backend.press(reading.controls.first { it.name == colour })
            target.waitFor { it.colour == colour }
        }
        menuStuck = closeMenu(colour)
    }

    private suspend fun pickInOneCall(colour: String) {
        steps.step("Pick from a menu (one call)") {
            menuStuck?.let { throw StepFailed(it) }
            backend.pick(control("Colour"), colour)
            target.waitFor { it.colour == colour }
        }
        menuStuck = closeMenu(colour)
    }

    /** Returns null once the menu is gone, both for the window and for the driver, or else what is wrong. */
    private suspend fun closeMenu(colour: String): String? {
        target.send("closeMenu")
        val closed = target.waitFor(MENU_LIMIT.inWholeMilliseconds) { !it.menuOpen }
        val reading = readUntil(MENU_LIMIT, read = ::controls) { all -> all.any { it.name == "Colour" } && all.none { it.name in COLOURS } }
        notes += "After $colour: the window's menu was ${if (closed) "closed" else "STILL OPEN"}; " +
            "the driver ${if (reading.asWanted) "showed it gone" else "did NOT show it gone"} after $reading"
        return when {
            !closed -> "the menu before it was still open"
            !reading.asWanted -> "the driver did not show that the menu before it was gone"
            else -> null
        }
    }

    private suspend fun scrollToHidden() {
        val before = target.state().hiddenPresses
        val (x, y, width, height) = target.state().list
        steps.step("Scroll to a hidden item and press it") {
            var clicks = -5
            var item = control("Hidden item")
            var tries = 0
            fun inView() = item.bounds.y >= y && item.bounds.y + item.bounds.height <= y + height
            while (!inView() && tries++ < 30) {
                val was = item.bounds.y
                backend.scroll(ScreenPoint(x + width / 2, y + height / 2), clicks)
                Thread.sleep(80)
                item = control("Hidden item")
                if (item.bounds.y > was) clicks = -clicks
            }
            notes += "The hidden item came into view after $tries turns of the wheel"
            Thread.sleep(300)
            item = control("Hidden item")
            val frame = look { backend.screenshot() }.frame
            backend.click(ClickTarget.OnScreen(item.bounds.center!!, frame))
            target.waitFor { it.hiddenPresses == before + 1 }
        }
    }

    private suspend fun shortcut() {
        val before = target.state().shortcuts
        steps.step("Use a shortcut key") {
            backend.hotkey(listOf("cmd", "k"))
            target.waitFor { it.shortcuts == before + 1 }
        }
    }

    private suspend fun staleClick() {
        val middle = control("Press me").bounds.center!!
        val before = target.state()
        steps.step("A click on an old picture is refused") {
            val frame = look { backend.screenshot() }.frame
            target.send("change")
            Thread.sleep(200)
            val refused = runCatching { backend.click(ClickTarget.OnScreen(middle, frame)) }.exceptionOrNull()
            val after = target.state()
            refused is ComputerUseException.StaleTarget && after.presses == before.presses && after.stripeClicks == before.stripeClicks
        }
        target.send("restore")
        Thread.sleep(200)
    }

    /** A sheet or a dialog is a window of its own. Pressing its button also closes it. */
    private suspend fun ownWindow(what: String, button: String, byMouse: Boolean, presses: (WindowState) -> Int) {
        val before = presses(target.state())
        steps.step("Press a button in a $what (${if (byMouse) "with the mouse" else "by name"})") {
            target.send(what)
            val reading = readUntil(MENU_LIMIT, read = ::controls) { all -> all.any { it.name == button } }
            if (!reading.asWanted) throw StepFailed("the $what's button did not show after $reading")
            // It slides or fades in, and is refused while it moves.
            Thread.sleep(700)
            val found = control(button)
            if (byMouse) {
                val middle = found.bounds.center!!
                val own = backend.windows().firstOrNull { it.belongsToTarget && middle in it.bounds }
                    ?: throw StepFailed("the $what was not listed as belonging to the target")
                val frame = look { backend.screenshot(window = own) }.frame
                backend.click(ClickTarget.OnScreen(middle, frame))
            } else {
                backend.press(found)
            }
            target.waitFor { presses(it) == before + 1 }
        }
        // Not left open for the steps after it.
        if (presses(target.state()) == before) throw IllegalStateException("the $what stayed open")
        Thread.sleep(700)
    }

    /** Nothing may reach the app in front, which has the same controls in the same places. */
    private suspend fun behindAnotherApp() {
        val approved = control("Press me")
        val middle = approved.bounds.center!!
        val frame = look { backend.screenshot() }.frame
        val other = PilotWindow(windowBinary, "Decoy").also { decoy = it }
        check(other.waitFor(5_000) { it.active }) { "the second test window did not come to the front" }
        Thread.sleep(700)

        steps.step("With another app in front, only the target is read") {
            // controls() ends the run when they are not the target's.
            controls().none { it.name == "Window Decoy" }
        }
        steps.step("A screenshot shows only the target under the other window") {
            val colours = WindowColours.of((look { backend.screenshot() } as Screenshot.Image).jpeg)
            notes += "Screenshot with the other window over the target: " +
                "${colours.target}% in the target's colour, ${colours.decoy}% in the other's"
            colours.target > 50 && colours.decoy == 0
        }
        refusedBehind(other, "A click") { backend.click(ClickTarget.OnScreen(middle, frame)) }
        refusedBehind(other, "Scrolling") { backend.scroll(middle, -3) }
        refusedBehind(other, "Typing") { backend.type("x") }
        refusedBehind(other, "A shortcut") { backend.hotkey(listOf("cmd", "k")) }

        val before = target.state().presses to other.state().done()
        steps.step("A press by name from behind does not reach the other app") {
            val failure = runCatching { backend.press(approved) }.exceptionOrNull()
            Thread.sleep(300)
            val pressed = target.state().presses == before.first + 1
            notes += "Pressing the target's button from behind: " +
                if (pressed) "worked without being in front" else "did nothing (${failure?.message})"
            other.state().done() == before.second && (pressed || failure is ComputerUseException)
        }
    }

    private suspend fun refusedBehind(other: PilotWindow, what: String, action: suspend () -> Unit) {
        val before = target.state().done() to other.state().done()
        steps.step("$what is refused with another app in front") {
            val failure = runCatching { action() }.exceptionOrNull()
            Thread.sleep(300)
            if (target.state().done() to other.state().done() != before) throw StepFailed("something was pressed or typed")
            val refused = failure as? ComputerUseException.Refused ?: throw StepFailed("it was not refused: ${failure?.message}")
            refused.reason == RefusalReason.NotInFront
        }
    }

    private fun WindowState.done() = listOf(presses, hiddenPresses, shortcuts, stripeClicks, menuOpens, field, colour, list)

    /** At the end, when the helper has used everything it uses. */
    private suspend fun noPorts() = steps.step("The helper has no network port open") {
        val open = OpenFiles.of(backend.processId)
        notes += "Open in the helper, by lsof: ${open.count} files, ${open.ports.size} network ports, ${open.sockets} Unix sockets"
        open.ports.isEmpty()
    }

    fun report() = steps.report()

    private companion object {
        val MENU_LIMIT = 2.seconds
        val COLOURS = setOf("Red", "Green", "Blue")
    }
}
