package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.awt.ComposeWindow
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.ui.files.MacSharePicker
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import java.awt.AWTEvent
import java.awt.Canvas
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.event.AWTEventListener
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.time.LocalTime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** Presses that a program makes, within this process. Those of the mouse are on a small window of its own. */
class PressGuardTest {
    @BeforeTest
    fun onAMacWithADesktop() {
        assumeTrue(MacSharePicker.available)
        assumeTrue(System.getenv("CI") != null || !GraphicsEnvironment.isHeadless())
        // Starts AppKit.
        SwingUtilities.invokeAndWait { Canvas().toolkit.screenSize }
    }

    @AfterTest
    fun leave() = MacPressGuard.guard(false)

    private fun <T> onMain(work: () -> T): T = CompletableFuture<T>().also { made -> MacSharePicker.runOnMain { runCatching(work).fold(made::complete, made::completeExceptionally) } }.get(20, TimeUnit.SECONDS)

    /** Has AppKit handle an event of F19 made here, with this in place of the note of who made it. */
    private fun post(maker: Long?) = handle(maker) { events.CGEventCreateKeyboardEvent(null, F19, true) }

    /**
     * The same with a press of the mouse on this [window] of the test. It goes into this process's own queue and never
     * to macOS, so no other program can get it.
     */
    private fun click(maker: Long, window: Long) = handle(maker) {
        val at = Place(WINDOW_SIZE / 2.0, WINDOW_SIZE / 2.0)
        val event = clicks.objc_msgSend(cls("NSEvent"), clicks.sel_registerName("mouseEventWithType:location:modifierFlags:timestamp:windowNumber:context:eventNumber:clickCount:pressure:"), LEFT_DOWN.toLong(), at, 0, 0.0, window, null, 0, 1, 1f)
        checkNotNull(send(event, "CGEvent"))
    }

    private fun handle(maker: Long?, make: () -> Pointer) = onMain {
        val made = make()
        maker?.let { events.CGEventSetIntegerValueField(made, SOURCE_PROCESS, it) }
        val event = send(cls("NSEvent"), "eventWithCGEvent:", made)
        log += "${LocalTime.now()} posted: type ${number(send(event, "type"))} of maker ${maker ?: "this test"} while in ${busyWith()}"
        send(send(cls("NSApplication"), "sharedApplication"), "postEvent:atStart:", event, null)
    }

    /** Whether [check] comes true within [seconds]. */
    private fun soon(seconds: Long, check: () -> Boolean): Boolean {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
        while (!check()) if (System.nanoTime() < end) Thread.sleep(20) else return false
        return true
    }

    /** Has [work] done with the number that macOS gave to a small window on the screen, of the kind that Point and Ask uses. */
    private fun withWindow(work: (window: Long) -> Unit) {
        lateinit var window: ComposeWindow
        SwingUtilities.invokeAndWait {
            val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
            window = pointWindow(screen, Dimension(WINDOW_SIZE, WINDOW_SIZE)) {}
            window.focusableWindowState = false
            window.setLocation(screen.bounds.x + 200, screen.bounds.y + 200)
            window.isVisible = true
        }
        try {
            assertTrue(soon(10) { onMain { number(send(window.native, "isVisible")) and 0xFF != 0L } }, "macOS shows no window of the test on this machine, so this says nothing about the guard")
            work(onMain { number(send(window.native, "windowNumber")) })
        } finally {
            SwingUtilities.invokeAndWait { window.dispose() }
        }
    }

    /** In the order in which it happened: each press that a test posted, and each that [recorder] saw. For the message of a failure. */
    private val log = CopyOnWriteArrayList<String>()

    /**
     * A second look at each press, apart from [PressWatch]. Watching before the guard does, it also sees what the guard
     * drops. It asks [isPersonsPress] and not the guard itself, which would note a press of the person.
     */
    private val recorder = EventMonitor(EventMonitor.PRESSES) { event ->
        event.also {
            log += runCatching {
                val maker = send(event, "CGEvent")?.let { events.CGEventGetIntegerValueField(it, SOURCE_PROCESS) }
                "${LocalTime.now()} seen: type ${number(send(event, "type"))} of maker $maker, which the guard should ${if (maker != null && isPersonsPress(maker)) "let through" else "drop"}"
            }.getOrElse { "${LocalTime.now()} seen, but not read: $it" }
        }
    }

    /**
     * What AppKit's thread is in the middle of. At rest that is `nextEventMatchingMask:` of `run` in the default mode.
     * Anything else that waits for events there, such as a loop that follows the mouse, takes them before `sendEvent:`.
     */
    private fun busyWith(): String {
        fun text(of: Pointer?) = send(of, "UTF8String")?.getString(0, "UTF-8")
        val mode = text(send(send(cls("NSRunLoop"), "currentRunLoop"), "currentMode"))
        val calls = send(cls("NSThread"), "callStackSymbols")
        val frames = (0 until number(send(calls, "count"))).mapNotNull { FRAME.find(text(send(calls, "objectAtIndex:", Pointer(it))).orEmpty())?.destructured }
        return "$mode, in ${frames.filter { (library) -> library in FRAMES_OF }.joinToString(" < ") { (_, call) -> call }}"
    }

    @Test
    fun aPressThatAProgramMadeNeverReachesTheApp() {
        // Its own look at each event that AppKit hands out. It asks the guard, as monitors have no fixed order.
        val passed = CopyOnWriteArrayList<Boolean>()
        val beside = EventMonitor(EventMonitor.PRESSES) { event -> MacPressGuard.onPress(event).also { passed += it != null } }
        fun after(maker: Long?): List<Boolean> {
            passed.clear()
            post(maker)
            Thread.sleep(300)
            return passed.toList()
        }
        onMain { beside.watch(true) }
        try {
            assertEquals(listOf(false), after(null), "one made by this process")
            assertEquals(listOf(false), after(4_242), "one made by another")
            assertEquals(listOf(true), after(0), "one that nothing made, as from the keyboard")
            screenSharing()?.let { assertEquals(listOf(true), after(it), "one of Apple's Screen Sharing") }
        } finally {
            onMain { beside.watch(false) }
        }
        fun heard(maker: Long?): Boolean {
            MacPressGuard.guard(false)
            MacPressGuard.guard(true)
            post(maker)
            Thread.sleep(300)
            return MacPressGuard.hasHeard
        }
        assertEquals(listOf(false, false, true), listOf(heard(null), heard(4_242), heard(0)), "and by its own monitor")
        MacPressGuard.guard(false)
        post(0)
        Thread.sleep(300)
        assertFalse(MacPressGuard.hasHeard, "which is gone once it is off")
    }

    @Test
    fun theByHandCheckSeesAlsoWhatTheGuardDrops() = withWindow { window ->
        val own = ProcessHandle.current().pid()
        val expected = listOf(Triple("key", own, false), Triple("key", 4_242L, false), Triple("key", 0L, true), Triple("mouse down", 4_242L, false), Triple("mouse down", 0L, true))
        fun posted() = PressWatch.arrivals.filter { it.source in listOf(own, 4_242L, 0L) }.map { Triple(it.type, it.source, it.through) }
        val heard = CopyOnWriteArrayList<AWTEvent>()
        val listener = AWTEventListener { if (it.id == MouseEvent.MOUSE_PRESSED) heard += it }
        for (first in listOf(true, false)) {
            heard.clear()
            log.clear()
            onMain { recorder.watch(true) }
            Toolkit.getDefaultToolkit().addAWTEventListener(listener, AWTEvent.MOUSE_EVENT_MASK)
            // Whichever began first.
            if (first) onMain { PressWatch.watch(true) }
            MacPressGuard.guard(true)
            if (!first) onMain { PressWatch.watch(true) }
            val began = LocalTime.now()
            val looked: LocalTime
            val letThrough: Boolean
            val posted = try {
                listOf(null, 4_242L, 0L).forEach(::post)
                click(4_242, window)
                // The same one from the mouse itself. Without it, a click that never came would look like one that was dropped.
                click(0, window)
                soon(10) { posted() == expected && heard.isNotEmpty() }
                // Java hears of a click on its own thread, a moment after AppKit.
                EventQueue.invokeAndWait { }
                looked = LocalTime.now()
                letThrough = MacPressGuard.hasHeard
                posted()
            } finally {
                onMain { PressWatch.watch(false) }
                MacPressGuard.guard(false)
                onMain { recorder.watch(false) }
                Toolkit.getDefaultToolkit().removeAWTEventListener(listener)
            }
            val all = "This test is process $own, the watch began ${if (first) "before" else "after"} the guard, posting began at $began, looked at $looked. All that came, also later: ${PressWatch.arrivals}. " +
                "Went wrong while looking: ${PressWatch.faults}. The guard let a press through: $letThrough. Java heard: $heard. In order, by the second look:\n${log.joinToString("\n")}\n"
            assertTrue(posted.any { (type, source) -> type == "mouse down" && source == 0L }, "Clicks are not delivered on this machine: not even one as from the mouse itself came to the test's window $window. This does not say that the guard failed. $all")
            assertEquals(expected, posted, all)
            assertEquals(1, heard.size, "Java hears only the click as from the mouse itself, but heard ${heard.size}. $all")
        }
        val before = PressWatch.arrivals.size
        post(0)
        Thread.sleep(300)
        assertEquals(before, PressWatch.arrivals.size, "nothing once it is off")
    }

    @Test
    fun aPressByWayOfAccessibilityIsNotThePersons() {
        MacPressGuard.guard(true)
        onMain { }
        fun person(): Boolean = CompletableFuture<Boolean>().also { SwingUtilities.invokeLater { it.complete(MacPressGuard.isPerson()) } }.get(20, TimeUnit.SECONDS)
        assertFalse(person())
        post(0)
        Thread.sleep(300)
        assertFalse(person(), "also right after a real press")
    }

    @Test
    fun aClickInALayerIsHeardWhileItsOwnEventIsHandled() {
        val heard = CopyOnWriteArrayList<Any?>()
        val view = LiveView(PointBot("a", "Rexi", "s"), "Google Gemini", { null }, isPerson = { heard.add(EventQueue.getCurrentEvent()) }, onClick = { place: ScreenPlace -> heard += place }, onAllow = {}, onClose = {})
        val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        lateinit var window: ComposeWindow
        SwingUtilities.invokeAndWait {
            window = pointWindow(screen) { Box(androidx.compose.ui.Modifier.fillMaxSize().onPick(PointMouse({ at, _ -> view.click(ScreenPlace(at.x.toDouble(), at.y.toDouble())) }, { _, _ -> }, { _, _ -> }, {}))) }
        }
        try {
            Thread.sleep(500)
            val target = SwingUtilities.getDeepestComponentAt(window.contentPane, 200, 200)
            for ((kind, held) in listOf(MouseEvent.MOUSE_PRESSED to InputEvent.BUTTON1_DOWN_MASK, MouseEvent.MOUSE_RELEASED to 0)) {
                EventQueue.invokeAndWait { }
                Toolkit.getDefaultToolkit().systemEventQueue.postEvent(MouseEvent(target, kind, System.currentTimeMillis(), held, 200, 200, 1, false, MouseEvent.BUTTON1))
            }
            Thread.sleep(500)
            assertEquals(2, heard.size, "$heard")
            assertTrue((heard.first() as? MouseEvent)?.id == MouseEvent.MOUSE_RELEASED, "$heard")
        } finally {
            SwingUtilities.invokeAndWait { window.dispose() }
        }
    }

    /** `CGPoint`. */
    @Structure.FieldOrder("x", "y")
    class Place(@JvmField var x: Double, @JvmField var y: Double) : Structure(), Structure.ByValue

    @Suppress("FunctionName")
    private interface Events : Library {
        fun CGEventCreateKeyboardEvent(source: Pointer?, key: Short, down: Boolean): Pointer
        fun CGEventSetIntegerValueField(event: Pointer, field: Int, value: Long)
        fun CGEventGetIntegerValueField(event: Pointer, field: Int): Long
    }

    @Suppress("FunctionName")
    private interface Clicks : Library {
        fun sel_registerName(name: String): Pointer
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, type: Long, at: Place, modifiers: Long, time: Double, window: Long, context: Pointer?, number: Long, clicks: Long, pressure: Float): Pointer?
    }

    private companion object {
        val events by lazy { Native.load("CoreGraphics", Events::class.java) }
        val clicks by lazy { Native.load("objc", Clicks::class.java) }
        const val WINDOW_SIZE = 60
        const val LEFT_DOWN = 1
        const val F19: Short = 80
        const val SOURCE_PROCESS = 41

        /** The library and the call in a line of `callStackSymbols`. */
        val FRAME = Regex("""^\d+\s+(\S+)\s+0x\S+ (.+) \+ \d+$""")
        val FRAMES_OF = setOf("AppKit", "HIToolbox", "libosxapp.dylib")
    }

    @Test
    fun onlyThePersonsPressesKeepASessionOpen() {
        assertTrue(isPersonsPress(0))
        for (maker in listOf(ProcessHandle.current().pid(), 1L, -1L, 4_242_424L)) assertFalse(isPersonsPress(maker), "$maker")
        screenSharing()?.let { assertTrue(isPersonsPress(it)) }
    }
}
