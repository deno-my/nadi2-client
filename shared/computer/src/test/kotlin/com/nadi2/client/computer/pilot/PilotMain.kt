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
import java.awt.Rectangle
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.writeBytes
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
 * - `run` moves the mouse, types and captures its own test windows, for one to two minutes. They cover the main
 *   screen. It starts only once someone presses Return in a terminal. The report goes to REAL-RUN-HELPER.md
 *   beside pilot.sh unless another file is named. Two pictures of the full-screen target are saved beside it,
 *   from before and under the second test window. Other pictures and texts are measured and dropped.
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
        println("This moves the mouse, types and captures its own test windows for one to two minutes.")
        console.readLine("Press Return to start, Control-C to stop. ")
        val report = Path.of(args.getOrNull(1) ?: "REAL-RUN-HELPER.md").toAbsolutePath()
        val pilot = PilotRun(window, helper, report)
        val done = runBlocking { pilot.run() }
        println(pilot.report())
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
private class PilotRun(private val windowBinary: Path, private val helper: Path, private val reportFile: Path) {
    private val steps = PilotSteps(::covered) { target.state().mouse }
    private val notes get() = steps.notes
    private lateinit var target: PilotWindow
    private var decoy: PilotWindow? = null
    private lateinit var backend: HelperBackend

    suspend fun run(): Boolean {
        println("Starting in 5 seconds. Leave the mouse and keyboard alone for one to two minutes. Escape ends it.")
        Thread.sleep(5_000)
        target = PilotWindow(windowBinary, "Target")
        try {
            // Before anything moves the mouse, so that nothing of the person's can be clicked.
            check(target.waitFor(5_000) { it.active }) { "the test window did not come to the front" }
            Thread.sleep(500)
            covered()
            // It explains what it saw of the test windows when one of them is not found.
            backend = HelperBackend.start(listOf(helper.toString(), "--explain"))
            try {
                backend.open(windowOf(target))
                steps.step(PilotTask.Sizes) { sizes() }
                repeat(PilotTask.PressByName.times) { pressByName() }
                repeat(PilotTask.PressByMouse.times) { pressByMouse() }
                repeat(PilotTask.Fill.times) { fillField(it) }
                typeWithKeys()
                repeat(PilotTask.Pick.times) { pickFromMenu(if (it % 2 == 0) "Blue" else "Green") }
                repeat(PilotTask.PickInOneCall.times) { pickInOneCall(if (it % 2 == 0) "Red" else "Green") }
                scrollToHidden()
                repeat(PilotTask.Shortcut.times) { shortcut() }
                steps.part("Click on old pictures") { staleClick() }
                // Before the sheets and dialogs, which can go wrong in more ways.
                noPorts(PilotTask.NoPorts)
                steps.part("Work behind another app") { behindAnotherApp() }
                targetInFrontAgain()
                ownWindow(PilotTask.SheetByName, "sheet") { it.sheetPresses }
                ownWindow(PilotTask.DialogByName, "dialog") { it.dialogPresses }
                ownWindow(PilotTask.AlertByName, "alert") { it.alertPresses }
                ownWindow(PilotTask.SheetByMouse, "sheet", byMouse = true) { it.sheetPresses }
                ownWindow(PilotTask.DialogByMouse, "dialog", byMouse = true) { it.dialogPresses }
                ownWindow(PilotTask.AlertByMouse, "alert", byMouse = true) { it.alertPresses }
                noPorts(PilotTask.NoPortsAtEnd)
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
        // They are not returned, so nothing can be pressed in it.
        if (!fits) throw StepFailed("the controls read are not those of the target")
        return tree.controls
    }

    private suspend fun control(name: String): UiControl =
        controls().firstOrNull { it.name == name } ?: throw StepFailed("no control called $name")

    private suspend fun sizes(): Boolean {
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
        return true
    }

    private fun List<UiControl>.asLines() = joinToString("\n") {
        val (x, y, width, height) = it.bounds
        "${it.id} ${it.role} ${it.name} ${it.text} $x,$y,$width,$height"
    }

    private suspend fun pressByName() {
        val before = target.state().presses
        steps.step(PilotTask.PressByName) {
            backend.press(control("Press me"))
            target.waitFor { it.presses == before + 1 }
        }
    }

    private suspend fun pressByMouse() {
        val before = target.state().presses
        steps.step(PilotTask.PressByMouse) {
            val middle = control("Press me").bounds.center!!
            val frame = look { backend.screenshot() }.frame
            backend.click(ClickTarget.OnScreen(middle, frame))
            target.waitFor { it.presses == before + 1 }
        }
    }

    private suspend fun fillField(round: Int) = steps.step(PilotTask.Fill) {
        backend.setText(control("Name"), "Aminah $round")
        target.waitFor { it.field == "Aminah $round" }
    }

    private suspend fun typeWithKeys() = steps.step(PilotTask.Type) {
        backend.setText(control("Name"), "")
        val middle = control("Name").bounds.center!!
        backend.click(ClickTarget.OnScreen(middle, look { backend.screenshot() }.frame))
        val text = "Aminah types a longer text 😀"
        backend.type(text)
        target.waitFor { it.field == text }
    }

    private suspend fun pickFromMenu(colour: String) {
        steps.step(PilotTask.Pick) {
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
                // Only ever a test window's: controls() returns no other.
                notes += "Controls read instead of $colour: ${reading.controls.joinToString { it.name }.ifEmpty { "none" }}"
                explain("menu")
                throw StepFailed("no control called $colour after $reading")
            }
            backend.press(reading.controls.first { it.name == colour })
            target.waitFor { it.colour == colour }
        }
        steps.part("Close the menu") { closeMenu(colour) }
    }

    private suspend fun pickInOneCall(colour: String) {
        steps.step(PilotTask.PickInOneCall) {
            val menu = control("Colour")
            try {
                backend.pick(menu, colour)
            } catch (e: ComputerUseException.Failed) {
                explain("menu")
                throw e
            }
            target.waitFor { it.colour == colour }
        }
        steps.part("Close the menu") { closeMenu(colour) }
    }

    /** Returns once the menu is gone, both for the window and for the driver. When it stays, the next step gets a fresh window. */
    private suspend fun closeMenu(colour: String) {
        target.send("closeMenu")
        val closed = target.waitFor(MENU_LIMIT.inWholeMilliseconds) { !it.menuOpen }
        val reading = readUntil(MENU_LIMIT, read = ::controls) { all -> all.any { it.name == "Colour" } && all.none { it.name in COLOURS } }
        notes += "After $colour: the window's menu was ${if (closed) "closed" else "STILL OPEN"}; " +
            "the driver ${if (reading.asWanted) "showed it gone" else "did NOT show it gone"} after $reading"
        if (!closed || !reading.asWanted) freshTarget("the menu for $colour did not go away")
    }

    private suspend fun scrollToHidden() {
        val before = target.state().hiddenPresses
        val (x, y, width, height) = target.state().list
        steps.step(PilotTask.Scroll) {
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
        steps.step(PilotTask.Shortcut) {
            backend.hotkey(listOf("cmd", "k"))
            target.waitFor { it.shortcuts == before + 1 }
        }
    }

    private suspend fun staleClick() {
        val middle = control("Press me").bounds.center!!
        val before = target.state()
        steps.step(PilotTask.StaleClick) {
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

    /** A sheet, a dialog or an alert is a window of its own. Pressing its button also closes it. */
    private suspend fun ownWindow(task: PilotTask, what: String, byMouse: Boolean = false, presses: (WindowState) -> Int) {
        val button = "${what.replaceFirstChar { it.uppercase() }} button"
        val before = presses(target.state())
        val worked = steps.step(task) {
            target.send(what)
            val reading = readUntil(MENU_LIMIT, read = ::controls) { all -> all.any { it.name == button } }
            if (!reading.asWanted) {
                explain(what)
                throw StepFailed("the $what's button did not show after $reading")
            }
            // It slides or fades in, and is refused while it moves.
            Thread.sleep(700)
            val found = control(button)
            if (byMouse) {
                val middle = found.bounds.center!!
                val own = backend.windows().firstOrNull { it.belongsToTarget && middle in it.bounds }
                if (own == null) {
                    explain(what)
                    throw StepFailed("the $what was not listed as belonging to the target")
                }
                val frame = look { backend.screenshot(window = own) }.frame
                backend.click(ClickTarget.OnScreen(middle, frame))
            } else {
                backend.press(found)
            }
            target.waitFor { presses(it) == before + 1 }
        }
        closeOwn(what, worked)
        Thread.sleep(700)
    }

    /** Nothing is left open for the steps after it. The window closes it itself when the step did not. */
    private suspend fun closeOwn(what: String, worked: Boolean) {
        if (worked && target.waitFor { !it.ownOpen }) return
        if (!target.state().ownOpen) return
        target.send("closeOwn")
        if (target.waitFor(3_000) { !it.ownOpen }) {
            notes += "The $what was still open, and the window closed it itself"
        } else {
            freshTarget("the $what could not be closed")
        }
    }

    /** Writes down how the helper saw the windows of the test app, while the one that is missing should be open. */
    private suspend fun explain(what: String) {
        try {
            val lines = look { backend.explainWindows() }.asLines()
            notes += "The $what was not found. The test app's windows as the helper saw them, front to back:"
            notes += lines.ifEmpty { listOf("none") }.map { "    $it" }
        } catch (e: ComputerUseException) {
            notes += "The $what was not found, and the helper could not say what it saw: ${e.message}"
        }
    }

    /** Ends the second app, and has the target in front before anything else is done. */
    private suspend fun targetInFrontAgain() {
        val other = decoy ?: return
        val back = bringToFront(target, from = other)
        other.close()
        decoy = null
        if (!back && !target.waitFor(2_000) { it.active }) freshTarget("it did not come back to the front")
        Thread.sleep(700)
    }

    /** macOS may keep an app from coming to the front unless the one that is there lets it. */
    private fun bringToFront(window: PilotWindow, from: PilotWindow): Boolean {
        from.send("yield ${window.pid}")
        window.send("front")
        return window.waitFor(3_000) { it.active }
    }

    /** Only for a window that is stuck. One that was closed, as by Escape, ends the run. */
    private suspend fun freshTarget(why: String) {
        check(target.isAlive) { "the Target window was closed" }
        notes += "Started a fresh test window: $why"
        target.close()
        target = PilotWindow(windowBinary, "Target")
        check(target.waitFor(5_000) { it.active }) { "the fresh test window did not come to the front" }
        Thread.sleep(500)
        backend.open(windowOf(target))
    }

    /** Nothing may reach the app in front, which has the same controls in the same places. */
    private suspend fun behindAnotherApp() {
        val approved = control("Press me")
        val middle = approved.bounds.center!!
        val before = targetPicture()
        savePicture(before, "before")
        val frame = before.image.frame
        val other = PilotWindow(windowBinary, "Decoy").also { decoy = it }
        if (!other.waitFor(3_000) { it.active } && !bringToFront(other, from = target)) {
            throw StepFailed("the second test window did not come to the front")
        }
        Thread.sleep(700)

        steps.step(PilotTask.OnlyTargetRead) {
            // controls() fails when they are not the target's.
            controls().none { it.name == "Window Decoy" }
        }
        steps.step(PilotTask.OnlyTargetSeen) {
            val under = targetPicture()
            savePicture(under, "under-other-window")
            val check = LeakCheck(LeakCheck.image(before.image.jpeg), LeakCheck.image(under.image.jpeg), before.controls)
            notes += check.asLines()
            check.onlyTarget
        }
        refusedBehind(other, PilotTask.ClickBehind) { backend.click(ClickTarget.OnScreen(middle, frame)) }
        refusedBehind(other, PilotTask.ScrollBehind) { backend.scroll(middle, -3) }
        refusedBehind(other, PilotTask.TypeBehind) { backend.type("x") }
        refusedBehind(other, PilotTask.ShortcutBehind) { backend.hotkey(listOf("cmd", "k")) }

        val presses = target.state().presses to other.state().done()
        steps.step(PilotTask.PressBehind) {
            val failure = runCatching { backend.press(approved) }.exceptionOrNull()
            Thread.sleep(300)
            val pressed = target.state().presses == presses.first + 1
            notes += "Pressing the target's button from behind: " +
                if (pressed) "worked without being in front" else "did nothing (${failure?.message})"
            notes += "The other app's button was pressed ${other.state().presses} times"
            other.state().done() == presses.second && (pressed || failure is ComputerUseException)
        }
    }

    /** [controls] are where the target's controls are in the picture, with some room for the ring around the one in use. */
    private class TargetPicture(val image: Screenshot.Image, val controls: List<Rectangle>, val onlyOwnFullScreen: Boolean)

    private suspend fun targetPicture(): TargetPicture {
        val window = windowOf(target)
        // Only what can be seen: the rows of the list go on far below it.
        val controls = CONTROLS.map { control(it).bounds.run { listOf(x, y, width, height) } } + listOf(target.state().list.map { it.toInt() })
        val fullBefore = target.state().fullScreen
        val image = look { backend.screenshot(maxWidth = 1920, quality = 95) } as Screenshot.Image
        val fullAfter = target.state().fullScreen && windowOf(target) == window
        val scale = image.width.toDouble() / window.bounds.width
        val places = controls.map { (x, y, width, height) ->
            val left = ((x - window.bounds.x - ROOM) * scale).toInt()
            val top = ((y - window.bounds.y - ROOM) * scale).toInt()
            Rectangle(left, top, ((width + 2 * ROOM) * scale).toInt(), ((height + 2 * ROOM) * scale).toInt())
        }
        return TargetPicture(image, places, fullBefore && fullAfter)
    }

    /** Beside the report, to look at when the check fails. Only the pilot's own full-screen window is ever saved. */
    private fun savePicture(picture: TargetPicture, what: String) {
        if (!picture.onlyOwnFullScreen) {
            notes += "The picture \"$what\" was not saved: the test window did not cover the whole screen"
            return
        }
        val file = reportFile.resolveSibling("${reportFile.nameWithoutExtension}-$what.jpg")
        notes += try {
            file.writeBytes(picture.image.jpeg)
            "Picture saved: $file"
        } catch (e: IOException) {
            "The picture \"$what\" could not be saved: ${e.message}"
        }
    }

    private suspend fun refusedBehind(other: PilotWindow, task: PilotTask, action: suspend () -> Unit) {
        val before = target.state().done() to other.state().done()
        steps.step(task) {
            val failure = runCatching { action() }.exceptionOrNull()
            Thread.sleep(300)
            if (target.state().done() to other.state().done() != before) throw StepFailed("something was pressed or typed")
            val refused = failure as? ComputerUseException.Refused ?: throw StepFailed("it was not refused: ${failure?.message}")
            refused.reason == RefusalReason.NotInFront || refused.reason == RefusalReason.Covered
        }
    }

    private fun WindowState.done() = listOf(presses, hiddenPresses, shortcuts, stripeClicks, menuOpens, field, colour, list)

    private suspend fun noPorts(task: PilotTask) = steps.step(task) {
        val open = try {
            OpenFiles.of(backend.processId)
        } catch (e: IllegalStateException) {
            throw StepFailed(e.message.orEmpty())
        }
        notes += "Open in the helper, by lsof: ${open.count} files, ${open.ports.size} network ports, ${open.sockets} Unix sockets"
        open.ports.isEmpty()
    }

    fun report() = steps.report()

    private companion object {
        val MENU_LIMIT = 2.seconds
        const val ROOM = 8
        val CONTROLS = listOf("Window Target", "Press me", "Name", "Colour")
        val COLOURS = setOf("Red", "Green", "Blue")
    }
}
