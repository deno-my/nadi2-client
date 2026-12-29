package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.ui.files.MacSharePicker
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import java.awt.Canvas
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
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

/** Presses that a program makes, within this process and with a window of its own that is never shown. */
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

    /** The same with a press of the mouse, far from any screen. */
    private fun click(maker: Long) = handle(maker) { events.CGEventCreateMouseEvent(null, LEFT_DOWN, Place(-90_000.0, -90_000.0), 0) }

    private fun handle(maker: Long?, make: () -> Pointer) = onMain {
        val made = make()
        maker?.let { events.CGEventSetIntegerValueField(made, SOURCE_PROCESS, it) }
        val event = send(cls("NSEvent"), "eventWithCGEvent:", made)
        send(send(cls("NSApplication"), "sharedApplication"), "postEvent:atStart:", event, null)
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
    fun theByHandCheckSeesAlsoWhatTheGuardDrops() {
        val own = ProcessHandle.current().pid()
        val expected = listOf(Triple("key", own, false), Triple("key", 4_242L, false), Triple("key", 0L, true), Triple("mouse down", 4_242L, false))
        fun posted() = PressWatch.arrivals.filter { it.source in listOf(own, 4_242L, 0L) }.map { Triple(it.type, it.source, it.through) }
        for (first in listOf(true, false)) {
            // Whichever began first.
            if (first) onMain { PressWatch.watch(true) }
            MacPressGuard.guard(true)
            if (!first) onMain { PressWatch.watch(true) }
            val began = LocalTime.now()
            val looked: LocalTime
            val posted = try {
                listOf(null, 4_242L, 0L).forEach(::post)
                click(4_242)
                Thread.sleep(500)
                onMain { }
                looked = LocalTime.now()
                // One that comes later still fails, but the message then tells late from never.
                posted().also { if (it != expected) Thread.sleep(3_000) }
            } finally {
                onMain { PressWatch.watch(false) }
                MacPressGuard.guard(false)
            }
            assertEquals(expected, posted, "This test is process $own, the watch began ${if (first) "before" else "after"} the guard, posting began at $began, looked at $looked. All that came, also later: ${PressWatch.arrivals}.")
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
        lateinit var window: androidx.compose.ui.awt.ComposeWindow
        SwingUtilities.invokeAndWait {
            window = pointWindow(screen) { Box(androidx.compose.ui.Modifier.fillMaxSize().onPick(PointMouse({ at, _ -> view.click(ScreenPlace(at.x.toDouble(), at.y.toDouble())) }, { _, _ -> }, { _, _ -> }, {}))) }
        }
        try {
            Thread.sleep(500)
            val target = SwingUtilities.getDeepestComponentAt(window.contentPane, 200, 200)
            for ((kind, held) in listOf(MouseEvent.MOUSE_PRESSED to InputEvent.BUTTON1_DOWN_MASK, MouseEvent.MOUSE_RELEASED to 0)) {
                EventQueue.invokeAndWait { }
                java.awt.Toolkit.getDefaultToolkit().systemEventQueue.postEvent(MouseEvent(target, kind, System.currentTimeMillis(), held, 200, 200, 1, false, MouseEvent.BUTTON1))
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
        fun CGEventCreateMouseEvent(source: Pointer?, type: Int, at: Place, button: Int): Pointer
        fun CGEventSetIntegerValueField(event: Pointer, field: Int, value: Long)
    }

    private companion object {
        val events by lazy { Native.load("CoreGraphics", Events::class.java) }
        const val LEFT_DOWN = 1
        const val F19: Short = 80
        const val SOURCE_PROCESS = 41
    }

    @Test
    fun onlyThePersonsPressesKeepASessionOpen() {
        assertTrue(isPersonsPress(0))
        for (maker in listOf(ProcessHandle.current().pid(), 1L, -1L, 4_242_424L)) assertFalse(isPersonsPress(maker), "$maker")
        screenSharing()?.let { assertTrue(isPersonsPress(it)) }
    }
}
