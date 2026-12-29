package com.nadi2.client.ui.pointask

import androidx.compose.ui.awt.ComposeWindow
import com.nadi2.client.ui.files.MacSharePicker
import com.sun.jna.Pointer
import java.awt.GraphicsEnvironment
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/**
 * Pointing depends on how Java makes a window of the type `POPUP`. The window is made here and never shown. When
 * this fails after a Java update, the layer would take the front from the app one points at.
 */
class PointWindowTest {
    @Test
    fun theLayerIsAPanelThatDoesNotActivateTheApp() {
        assumeTrue(MacSharePicker.available)
        // A shell outside the desktop, such as over SSH, has no windows. The build server has them, and must not skip this.
        assumeTrue(System.getenv("CI") != null || !GraphicsEnvironment.isHeadless())
        val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        val made = CompletableFuture<Pointer>()
        lateinit var window: ComposeWindow
        SwingUtilities.invokeAndWait {
            window = pointWindow(screen, onKey = { false }) {}
            made.complete(window.native)
        }
        try {
            val told = CompletableFuture<Pair<Boolean, Long>>()
            MacSharePicker.runOnMain {
                val panel = number(send(made.get(), "isKindOfClass:", cls("NSPanel"))) and 0xFF != 0L
                told.complete(panel to number(send(made.get(), "styleMask")))
            }
            val (panel, style) = told.get(20, TimeUnit.SECONDS)
            assertTrue(panel, "it is an NSPanel")
            assertEquals(NON_ACTIVATING, style and NON_ACTIVATING, "with NSWindowStyleMaskNonactivatingPanel")
            assertEquals(0L, style and TITLED, "and without a title bar")
        } finally {
            SwingUtilities.invokeAndWait { window.dispose() }
        }
    }

    @Test
    fun aWindowForTheBotsPointerLetsClicksThroughAndIsNotAskedForTheKeyboard() {
        assumeTrue(MacSharePicker.available)
        assumeTrue(System.getenv("CI") != null || !GraphicsEnvironment.isHeadless())
        val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        val made = CompletableFuture<Pointer>()
        lateinit var window: ComposeWindow
        SwingUtilities.invokeAndWait {
            window = pointWindow(screen) {}.apply { focusableWindowState = false }
            made.complete(window.native)
        }
        try {
            fun canHaveKeys() = CompletableFuture<Boolean>().also { told -> MacSharePicker.runOnMain { told.complete(number(send(made.get(), "canBecomeKeyWindow")) and 0xFF != 0L) } }.get(20, TimeUnit.SECONDS)
            // Java has AppKit set it a moment after the window is made.
            var tries = 0
            while (canHaveKeys() && tries++ < 100) Thread.sleep(50)
            val told = CompletableFuture<List<Boolean>>()
            MacSharePicker.runOnMain {
                val before = made.get().letsClicksThrough()
                send(made.get(), "setIgnoresMouseEvents:", true)
                told.complete(listOf(before, made.get().letsClicksThrough(), number(send(made.get(), "canBecomeKeyWindow")) and 0xFF != 0L))
            }
            assertEquals(listOf(false, true, false), told.get(20, TimeUnit.SECONDS), "before, after, and the keyboard")
        } finally {
            SwingUtilities.invokeAndWait { window.dispose() }
        }
    }

    /** So the question before buying is answered with the mouse alone. */
    @Test
    fun theWindowOfTheBarNeverHasTheKeyboard() {
        assumeTrue(MacSharePicker.available)
        assumeTrue(System.getenv("CI") != null || !GraphicsEnvironment.isHeadless())
        val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        val made = CompletableFuture<Pointer>()
        lateinit var window: ComposeWindow
        SwingUtilities.invokeAndWait {
            window = barWindow(screen) {}
            made.complete(window.native)
        }
        try {
            fun canHaveKeys() = CompletableFuture<Boolean>().also { told -> MacSharePicker.runOnMain { told.complete(number(send(made.get(), "canBecomeKeyWindow")) and 0xFF != 0L) } }.get(20, TimeUnit.SECONDS)
            // Java has AppKit set it a moment after the window is made.
            var tries = 0
            while (canHaveKeys() && tries++ < 100) Thread.sleep(50)
            assertEquals(false, canHaveKeys())
            assertEquals(false, window.isFocusableWindow)
        } finally {
            SwingUtilities.invokeAndWait { window.dispose() }
        }
    }

    private companion object {
        const val NON_ACTIVATING = 1L shl 7
        const val TITLED = 1L
    }
}
