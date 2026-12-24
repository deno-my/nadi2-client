package com.nadi2.client.computer.pilot

import com.nadi2.client.computer.ClickTarget
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.Screenshot
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import com.nadi2.client.computer.axp.AxpCuBackend
import com.nadi2.client.computer.axp.AxpCuClient
import com.nadi2.client.computer.axp.AxpCuSidecar
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.writeText
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.time.measureTime
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Tries the driver outside the app, on a Mac. Dev only: it is in src/test, which nothing ships.
 *
 *     ./gradlew :shared:computer:installPilot
 *     shared/computer/build/pilot/pilot.sh <check|protocol|run> <server> [report file]
 *
 * - `check` prints what macOS allows and which program it names. It reads nothing and asks for nothing.
 * - `protocol` talks to the real server started with `--dry-run`: no screen, mouse or keyboard.
 * - `run` moves the mouse, types and captures the screen, for about a minute, on two windows of its own
 *   that cover the main screen. It starts only once someone presses Return in a terminal. Pictures and texts are measured and dropped, never saved.
 */
fun main(args: Array<String>) {
    val mode = args.getOrNull(0)
    val server = args.getOrNull(1)?.let { Path.of(it).toAbsolutePath() }
    if (mode !in setOf("check", "protocol", "run") || (mode != "check" && server == null)) {
        System.err.println("usage: pilot.sh <check|protocol|run> <full path of axp-cu-server> [full path of a report file]")
        exitProcess(64)
    }
    val window = PilotWindow.build(Path.of("PilotWindow.swift").toAbsolutePath())
    val allowed = PilotWindow.allowed(window)
    println("macOS judges this run by: ${allowed.program}")
    println("Screen Recording: ${allowed.screenRecording.asAllowed()}, Accessibility: ${allowed.accessibility.asAllowed()}")
    val state = Path.of("state").toAbsolutePath()
    val ok = when (mode) {
        "protocol" -> {
            // With Accessibility the server follows the front app from its start, dry run or not.
            check(!allowed.accessibility) { "Accessibility is allowed here, so even starting the server would read the screen. Not started." }
            runBlocking { protocol(server!!, state) }
        }
        "run" -> {
            check(allowed.screenRecording && allowed.accessibility) { "Allow both for the program above first. Nothing was started." }
            val console = checkNotNull(System.console()) { "This needs someone at a terminal. Nothing was started." }
            console.readLine("This moves the mouse, types and captures the main screen for about a minute. Press Return to start, Control-C to stop. ")
            val pilot = PilotRun(window, server!!, state)
            val done = runBlocking { pilot.run() }
            println(pilot.report())
            args.getOrNull(2)?.let { Path.of(it).writeText(pilot.report()) }
            done
        }
        else -> true
    }
    val left = ProcessHandle.current().children().filter { it.isAlive }.count()
    println("Processes left behind: $left")
    exitProcess(if (ok && left == 0L) 0 else 1)
}

private fun Boolean.asAllowed() = if (this) "allowed" else "NOT allowed"

/** The parts of the protocol that touch neither the screen nor the input, against the real server. */
private suspend fun protocol(server: Path, stateDir: Path): Boolean {
    var good = true
    suspend fun expect(what: String, block: suspend () -> Boolean) {
        val passed = runCatching { block() }.getOrElse {
            println("  $it")
            false
        }
        println("${if (passed) "ok  " else "FAIL"} $what")
        good = good && passed
    }

    lateinit var sidecar: AxpCuSidecar
    val start = measureTime { sidecar = AxpCuSidecar.start(listOf(server.absolutePathString()), stateDir, extraArguments = listOf("--dry-run")) }
    println("ready after ${start.inWholeMilliseconds} ms on 127.0.0.1:${sidecar.port}")
    val client = AxpCuClient(sidecar.port, sidecar.token)
    try {
        expect("a session opens with the token") { client.open().id.isNotEmpty() }
        expect("a wrong token is refused") {
            AxpCuClient(sidecar.port, "wrong").use { other -> refused { other.open() } }
        }
        expect("commands are above the server's limit") {
            AxpCuClient(sidecar.port, sidecar.token, listOf("tool:shell_exec")).use { other -> refused { other.open() } }
        }
        expect("commands are refused in our session") { refused { client.run("shell_exec", buildJsonObject { put("command", "true") }) } }
        expect("letting go of everything is a job that ends well (dry run)") {
            client.run("ui_release_all")["dry_run"]?.jsonPrimitive?.content == "true"
        }
        expect("a click is a job that ends well (dry run)") {
            val click = buildJsonObject {
                put("x", 1.5)
                put("y", 1.5)
                put("coord_space", "logical")
                put("button", "left")
                put("double", false)
                put("stale_mode", "strict")
                put("verify_visual", true)
            }
            client.run("ui_click", click)["dry_run"]?.jsonPrimitive?.content == "true"
        }
        expect("reading the controls fails without Accessibility, and says so") {
            val failure = runCatching { client.readState("desktop://a11y/compact") }.exceptionOrNull()
            failure is ComputerUseException.Failed && "permission" in failure.message.orEmpty().lowercase()
        }
        expect("the session closes") { client.closeSession().let { true } }
    } finally {
        client.close()
        val stop = measureTime { sidecar.stop() }
        println("stopped after ${stop.inWholeMilliseconds} ms")
    }
    expect("the server is gone") { !sidecar.isAlive }
    return good
}

private suspend fun refused(block: suspend () -> Unit): Boolean = runCatching { block() }.exceptionOrNull() is ComputerUseException.Refused

/** The five tasks and the measurements, on the pilot's own windows. */
private class PilotRun(private val windowBinary: Path, private val server: Path, private val stateDir: Path) {
    private val steps = PilotSteps(::covered) { target.state().mouse }
    private val notes get() = steps.notes
    private lateinit var target: PilotWindow
    private var decoy: PilotWindow? = null
    private lateinit var backend: AxpCuBackend
    private lateinit var client: AxpCuClient

    /** Why the next menu cannot be tried: the one before it did not go away. */
    private var menuStuck: String? = null

    suspend fun run(): Boolean {
        println("Starting in 5 seconds. Leave the mouse and keyboard alone for about a minute. Escape ends it.")
        Thread.sleep(5_000)
        target = PilotWindow(windowBinary, "Target")
        try {
            // Before the driver starts, since it reads whatever is in front from then on.
            check(target.waitFor(5_000) { it.active }) { "the test window did not come to the front" }
            Thread.sleep(500)
            covered()
            val sidecar = AxpCuSidecar.start(listOf(server.absolutePathString()), stateDir)
            client = AxpCuClient(sidecar.port, sidecar.token)
            backend = AxpCuBackend(client, sidecar::exitReason, sidecar::stop)
            try {
                steps.part("Measure sizes") { sizes() }
                repeat(5) { pressByName() }
                repeat(3) { pressByMouse() }
                repeat(5) { fillField(it) }
                repeat(3) { pickFromMenu(if (it % 2 == 0) "Blue" else "Green") }
                scrollToHidden()
                repeat(3) { shortcut() }
                steps.part("Click on old pictures") { staleClick() }
                steps.part("Work behind another app") { behindAnotherApp() }
            } finally {
                // The driver goes first, so it never sees what is under the windows.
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

    /** Ends the run when something else is in front, so that nothing of the person's is read. */
    private fun covered() {
        val ours = target.state().active || decoy?.state()?.active == true
        check(ours) { "another app came to the front" }
    }

    private suspend fun <T> look(block: suspend () -> T): T {
        covered()
        return block().also { covered() }
    }

    private suspend fun controls(): List<UiControl> {
        val tree = look { backend.readControls() } as UiTree.Full
        // Nothing at all is a poor reading, not one of another app.
        check(tree.controls.isEmpty() || tree.controls.any { it.name.startsWith("Window ") }) { "the controls read are not those of a test window" }
        return tree.controls
    }

    private suspend fun control(name: String): UiControl =
        controls().firstOrNull { it.name == name } ?: throw StepFailed("no control called $name")

    private suspend fun sizes() {
        look {
            val json = client.readState("desktop://a11y/compact")
            val seq = json.value.getValue("seq").jsonPrimitive.content
            val lines = client.readState("desktop://a11y/compact?format=lines").value.getValue("text").jsonPrimitive.content
            notes += "Full tree: ${json.value.toString().length} characters as JSON, ${lines.length} as lines"
            backend.press(control("Press me"))
            backend.setText(control("Name"), "Changed")
            val changes = client.readState("desktop://a11y/delta?since=$seq&format=lines").value.getValue("text").jsonPrimitive.content
            notes += "Changes only, after one field changed: ${changes.length} characters as lines"
        }
        val picture = look { backend.screenshot() } as Screenshot.Image
        notes += "Screenshot: ${picture.jpeg.size} bytes, ${picture.width}x${picture.height}"
        val again = look { backend.screenshot(since = picture.frame) }
        notes += "Asked again with nothing changed: ${if (again is Screenshot.Unchanged) "not sent again (304)" else "sent again"}"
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
            notes += "Menu for $colour: the window ${if (opened) "said it was open $wait after the press" else "did NOT say it was open within $wait"}; " +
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

        // The same without verify_visual, which our backend always sends: does the server's own check miss it?
        val frame = look { backend.screenshot() }.frame
        target.send("change")
        Thread.sleep(200)
        covered()
        val bare = buildJsonObject {
            put("x", middle.x)
            put("y", middle.y)
            put("frame_seq", frame)
            put("stale_mode", "strict")
        }
        val accepted = runCatching { client.run("ui_click", bare) }.isSuccess
        target.send("restore")
        notes += "The same old click without verify_visual was ${if (accepted) "ACCEPTED" else "refused"} by the server"
        Thread.sleep(200)
    }

    /** Can the driver work on an app that is not in front, and can it be fooled into another one? */
    private suspend fun behindAnotherApp() {
        val approved = control("Press me")
        val other = PilotWindow(windowBinary, "Decoy").also { decoy = it }
        check(other.waitFor(5_000) { it.active }) { "the second test window did not come to the front" }
        Thread.sleep(700)
        val before = target.state().presses to other.state().presses

        val names = controls().map { it.name }
        notes += "With another app in front, a reading shows: ${names.firstOrNull { it.startsWith("Window ") } ?: "nothing"}"
        val failure = runCatching { backend.press(approved) }.exceptionOrNull()
        Thread.sleep(300)
        val after = target.state().presses to other.state().presses
        notes += "Pressing the approved app's button from behind: " + when {
            after.second > before.second -> "pressed the OTHER app's button instead"
            after.first > before.first -> "worked without being in front"
            else -> "did nothing (${failure?.message})"
        }
    }

    fun report() = steps.report()

    private companion object {
        val MENU_LIMIT = 2.seconds
        val COLOURS = setOf("Red", "Green", "Blue")
    }
}
