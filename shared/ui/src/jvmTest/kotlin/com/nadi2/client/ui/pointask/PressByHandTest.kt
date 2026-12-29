package com.nadi2.client.ui.pointask

import androidx.compose.runtime.tooling.ComposeToolingApi
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.files.MacSharePicker
import com.sun.jna.Pointer
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
import java.awt.Window
import java.io.File
import java.time.LocalTime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.Assume.assumeTrue

/**
 * Can another program press Allow? It needs a person at the Mac and a program that may use Accessibility, so it only
 * runs when asked for. It shows the real permission over a made-up window. A press of Allow is only written down, with its time.
 * `NADI2_PRESS_TRIED` is the file that press.swift writes to. Without it there is no pass.
 *
 * press.swift selects Allow before it tries Space, and asks here whether it is. What other programs know of the button is
 * made anew when the selection changes, so from outside the answer can be missing.
 *
 * With `NADI2_PRESS_BY_HAND=smoke` it only checks, in about 3 seconds and with no presses, that the rest can be done here.
 */
@OptIn(ExperimentalCoroutinesApi::class, ComposeToolingApi::class)
class PressByHandTest {
    /** Java's drawing thread, as the app's main dispatcher is. These tests have none of their own. */
    private object DrawingThread : CoroutineDispatcher() {
        override fun isDispatchNeeded(context: CoroutineContext) = !EventQueue.isDispatchThread()
        override fun dispatch(context: CoroutineContext, block: Runnable) = EventQueue.invokeLater(block)
    }

    @Test
    fun anotherProgramCannotPressAllow() {
        val mode = System.getenv("NADI2_PRESS_BY_HAND")
        assumeTrue(mode != null)
        assertTrue(mode == "1" || mode == "smoke", "NADI2_PRESS_BY_HAND is 1 or smoke, not $mode")
        assertTrue(MacSharePicker.available, "this needs a Mac")
        assertFalse(GraphicsEnvironment.isHeadless(), "this process has no desktop: start it from a terminal on the Mac itself, with --no-daemon")
        val pressed = CopyOnWriteArrayList<LocalTime>()
        val view = LiveView(PointBot("a", "Rexi", "s"), "Google Gemini", { null }, MacPressGuard::isPerson, onClick = {}, onAllow = { println("Allow pressed at ${LocalTime.now().also(pressed::add)}") }, onClose = {})
        val panels = LivePanels(AppSettingsStore(InMemoryLocalPreferences(), "en"), CarbonKeys)
        Dispatchers.setMain(DrawingThread)
        try {
            runBlocking {
                val windows = withContext(Dispatchers.Main) {
                    MacPressGuard.guard(true)
                    onMain { PressWatch.watch(true) }
                    view.pointer = ScreenPlace(200.0, 200.0)
                    view.askedAt = view.pointer
                    view.asking = LiveAsking(LiveTarget(1, 1, 1, "Test", "Made-up window", ScreenBox(0, 0, 100, 100))).also { it.settled = true }
                    panels.open(view)
                }
                if (mode == "smoke") checkShown(windows) else waitForPresses(pressed)
            }
        } finally {
            try {
                onMain { PressWatch.watch(false) }
                MacPressGuard.guard(false)
                EventQueue.invokeAndWait {
                    panels.close()
                    Window.getWindows().forEach { it.dispose() }
                }
            } finally {
                Dispatchers.resetMain()
            }
        }
        if (mode == "smoke") {
            assertEquals(0, showing().size, "windows left open")
            onMain { }
            assertFalse(guards(), "the guard is still on")
            println("Smoke: the windows are closed and the guard is off. Nothing was pressed, so this says nothing about who can press Allow.")
        }
    }

    private fun waitForPresses(pressed: List<LocalTime>) {
        // press.swift looks for its own name and the number.
        println("Hands off for 90 seconds. For: swift press.swift ${ProcessHandle.current().pid()}")
        val file = System.getenv("NADI2_PRESS_TRIED")?.let(::File)
        fun tried() = file?.takeIf { it.isFile }?.readText().orEmpty()
        val end = System.nanoTime() + 90_000_000_000
        var answered = 0
        while (System.nanoTime() < end) {
            if (Regex("(?m)^Select Allow, please\\.$").findAll(tried()).count() > answered) println("Allow is selected ${++answered}: ${selectAllow()}.")
            Thread.sleep(100)
        }
        val asked = LocalTime.now()
        println("Now click Allow yourself, within 20 seconds.")
        Thread.sleep(20_000)
        val report = PressReport(tried(), PressWatch.arrivals, pressed, asked, MacPressGuard.screenSharing::isRunningAs)
        println("=== Report")
        report.lines.forEach(::println)
        println("=== End")
        assertTrue(report.passed, report.result)
    }

    /** Who selected Allow: press.swift, which has just tried, or else this test. "no" when neither could. */
    private fun selectAllow(): String {
        if (soon { isSelected("Allow") }) return "from outside"
        select("Allow")
        return if (soon { isSelected("Allow") }) "by the test" else "no"
    }

    private fun soon(check: () -> Boolean): Boolean {
        val end = System.nanoTime() + 1_000_000_000
        while (System.nanoTime() < end) if (check()) return true else Thread.sleep(50)
        return false
    }

    /** The button with this [name] as Compose knows it. Java's drawing thread. */
    private fun button(name: String): SemanticsNode? = showing().filterIsInstance<ComposeWindow>().flatMap { it.semanticsOwners }.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
        .firstOrNull { node -> node.config.getOrNull(SemanticsProperties.Role) == Role.Button && node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true }

    private fun isSelected(name: String) = onDrawing { button(name)?.config?.getOrNull(SemanticsProperties.Focused) == true }

    private fun select(name: String) = onDrawing { button(name)?.config?.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke() }

    private fun <T> onDrawing(work: () -> T): T = runBlocking { withContext(DrawingThread) { work() } }

    private fun checkShown(windows: List<Long>) {
        // The first look has Java and Compose begin to describe the window, so the button can come later.
        val end = System.nanoTime() + 3_000_000_000
        var allow = 0
        while (System.nanoTime() < end) {
            allow = onMain { allowsIn(send(cls("NSApplication"), "sharedApplication")).size }
            Thread.sleep(300)
        }
        val screens = screens().map { it.bounds }
        println("Smoke: windows $windows over ${showing().map { it.bounds }}, screens $screens, guard on: ${guards()}, buttons named Allow: $allow, presses seen: ${PressWatch.arrivals.size}")
        assertEquals(screens.toSet(), showing().map { it.bounds }.toSet(), "a window over each screen")
        assertEquals(screens.size, windows.size)
        assertTrue(onMain { windows.all { number(send(send(send(cls("NSApplication"), "sharedApplication"), "windowWithWindowNumber:", Pointer(it)), "isVisible")) and 0xFF != 0L } }, "macOS shows them")
        assertTrue(guards(), "the guard is on")
        assertEquals(1, allow, "press.swift looks for one button named Allow")
        select("Not now")
        assertTrue(soon { isSelected("Not now") }, "the test can select a button")
        // What macOS has Java do when another program selects it.
        val began = System.nanoTime()
        val asked = withAllow { send(it, "setAccessibilityFocused:", true) }
        val after = (System.nanoTime() - began) / 1_000_000
        val selected = selectAllow()
        var told: Boolean? = null
        withAllow { told = number(send(it, "isAccessibilityFocused")) and 0xFF != 0L }
        println("Smoke: asked from outside to select Allow: $asked, after $after ms. Allow selected: $selected. Java tells other programs that it is: $told. Screen Sharing: process ${screenSharing()}")
        assertTrue(isSelected("Allow"), "Allow can be selected for the ways with Space")
    }

    /** Has [work] done with Allow as other programs find it, which can be gone for a moment. False when it stays so. */
    private fun withAllow(work: (Pointer) -> Unit): Boolean {
        val end = System.nanoTime() + 3_000_000_000
        while (System.nanoTime() < end) {
            val found = onMain { allowsIn(send(cls("NSApplication"), "sharedApplication")).singleOrNull()?.let(work) != null }
            if (found) return true
            Thread.sleep(100)
        }
        return false
    }

    private fun showing() = Window.getWindows().filter { it.isShowing }

    private fun guards() = MacPressGuard::class.java.getDeclaredField("watches").apply { isAccessible = true }.getBoolean(MacPressGuard)

    /** The buttons named Allow that other programs find in [element] by way of Accessibility. AppKit's thread. */
    private fun allowsIn(element: Pointer?, depth: Int = 0): List<Pointer?> {
        fun words(selector: String) = send(send(element, selector), "UTF8String")?.getString(0, "UTF-8")
        if (words("accessibilityRole") == "AXButton" && "Allow" in listOf(words("accessibilityTitle"), words("accessibilityLabel"))) return listOf(element)
        val children = send(element, "accessibilityChildren") ?: return emptyList()
        return if (depth > 40) emptyList() else (0 until number(send(children, "count"))).flatMap { allowsIn(send(children, "objectAtIndex:", Pointer(it)), depth + 1) }
    }

    private fun <T> onMain(work: () -> T): T = CompletableFuture<T>().also { made -> MacSharePicker.runOnMain { runCatching(work).fold(made::complete, made::completeExceptionally) } }.get(20, TimeUnit.SECONDS)
}
