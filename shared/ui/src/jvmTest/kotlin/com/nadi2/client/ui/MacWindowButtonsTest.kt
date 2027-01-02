package com.nadi2.client.ui

import com.nadi2.client.ui.files.MacSharePicker.runOnMain
import com.nadi2.client.ui.files.NSPoint
import com.nadi2.client.ui.files.NSRect
import com.nadi2.client.ui.pages.MacWebView
import com.nadi2.client.ui.pages.bounds
import com.nadi2.client.ui.pointask.cls
import com.nadi2.client.ui.pointask.number
import com.nadi2.client.ui.pointask.send
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import org.junit.Assume.assumeTrue

/** The real title bar and buttons of an `NSWindow` like the app's, which is never shown. On a Mac only. */
class MacWindowButtonsTest {
    private val o by lazy { Native.load("objc", MacWebView.WebObjC::class.java) }
    private val message by lazy { NativeLibrary.getInstance("objc").getFunction("objc_msgSend") }

    private fun sel(name: String) = o.sel_registerName(name)

    private fun words(text: String) = Memory(text.length + 1L).let { it.setString(0, text); o.objc_msgSend(cls("NSString"), sel("stringWithUTF8String:"), it) }

    private fun <T> onMain(work: () -> T): T {
        val done = CompletableFuture<Result<T>>()
        check(runOnMain { done.complete(runCatching(work)) })
        return done.get(20, TimeUnit.SECONDS).getOrThrow()
    }

    private fun window(): Pointer {
        send(cls("NSApplication"), "sharedApplication")
        val style = TITLED_WITH_BUTTONS or FULL_SIZE_CONTENT
        val window = checkNotNull(message.invokePointer(arrayOf(send(cls("NSWindow"), "alloc"), sel("initWithContentRect:styleMask:backing:defer:"), NSRect.ByValue(0.0, 0.0, 1000.0, 700.0), style, 2L, 0)))
        send(window, "setTitlebarAppearsTransparent:", true)
        send(window, "setTitleVisibility:", Pointer(1))
        send(window, "layoutIfNeeded")
        return window
    }

    private fun button(window: Pointer, which: Long) = checkNotNull(send(window, "standardWindowButton:", Pointer(which)))

    private fun height(window: Pointer) = o.bounds(window, sel("frame")).height

    /** How far under the window's top edge the middle of each button is. */
    private fun middles(window: Pointer) = (0L..2L).map {
        val button = button(window, it)
        val inBar = o.bounds(button, sel("frame"))
        val bar = o.bounds(send(send(button, "superview"), "superview"), sel("frame"))
        height(window) - bar.y - inBar.y - inBar.height / 2
    }

    private fun resize(window: Pointer, width: Double, height: Double) =
        message.invokePointer(arrayOf(window, sel("setFrame:display:"), NSRect.ByValue(0.0, 0.0, width, height), 0))

    private fun test(check: (Pointer) -> Unit) {
        assumeTrue("Not a Mac", System.getProperty("os.name").startsWith("Mac"))
        onMain { check(window()) }
    }

    private val center = listOf(22.0, 22.0, 22.0)

    @Test
    fun theButtonsStandInTheMiddleOfTheStripAndComeBackThere() = test { window ->
        val before = middles(window)
        val lefts = (0L..2L).map { o.bounds(button(window, it), sel("frame")).x }
        assertNotEquals(center, before)
        TitleBars.hold(window, 44.0)
        assertEquals(center, middles(window))
        assertEquals(lefts, (0L..2L).map { o.bounds(button(window, it), sel("frame")).x })
        for (step in 1..30) {
            resize(window, 1000.0 + step * 7, 700.0 - step * 3)
            assertEquals(center, middles(window), "at step $step of a resize")
        }
        for (name in listOf("NSAppearanceNameDarkAqua", "NSAppearanceNameAqua")) {
            send(window, "setAppearance:", send(cls("NSAppearance"), "appearanceNamed:", words(name)))
            send(window, "layoutIfNeeded")
            assertEquals(center, middles(window), name)
        }
    }

    /** A toolbar has AppKit place all three anew, the last of them after everything else. */
    @Test
    fun theyComeBackWhenAppKitPlacesThemAnew() {
        var window: Pointer? = null
        test {
            window = it
            TitleBars.hold(it, 44.0)
            for (toolbar in listOf(send(send(cls("NSToolbar"), "alloc"), "init"), null)) {
                send(it, "setToolbar:", toolbar)
                send(it, "layoutIfNeeded")
            }
        }
        onMain { assertEquals(center, middles(window!!)) }
    }

    @Test
    fun theyComeBackAfterFullScreenAndWhatSaysNothingOfAFrame() = test { window ->
        TitleBars.hold(window, 44.0)
        for (name in listOf("DidExitFullScreen", "DidDeminiaturize", "DidBecomeKey", "DidResignKey", "DidResize")) {
            val close = button(window, 0)
            send(close, "setPostsFrameChangedNotifications:", false)
            o.objc_msgSend(close, sel("setFrame:"), o.bounds(close, sel("frame")).let { NSRect.ByValue(it.x, it.y + 5, it.width, it.height) })
            assertNotEquals(center, middles(window))
            send(send(cls("NSNotificationCenter"), "defaultCenter"), "postNotificationName:object:", words("NSWindow${name}Notification"), window)
            assertEquals(center, middles(window), name)
        }
    }

    @Test
    fun aLargerAppHasATallerStrip() = test { window ->
        for (tall in listOf(88.0, 35.2, 44.0)) {
            TitleBars.hold(window, tall)
            for (middle in middles(window)) assertEquals(tall / 2, middle, 0.5)
        }
    }

    /** The app's own view has the rest of the strip, to drag the window by and for its buttons. */
    @Test
    fun onlyTheButtonsTakeAClick() = test { window ->
        fun hit(x: Double, y: Double): Pointer? {
            val frame = send(send(send(button(window, 0), "superview"), "superview"), "superview")
            return message.invokePointer(arrayOf(frame, sel("hitTest:"), NSPoint.ByValue(x, height(window) - y)))
        }
        TitleBars.hold(window, 44.0)
        val content = send(window, "contentView")
        for (which in 0L..2L) {
            val frame = o.bounds(button(window, which), sel("frame"))
            for (y in listOf(16.5, 22.0, 27.5)) assertEquals(button(window, which), hit(frame.x + frame.width / 2, y), "button $which at $y")
        }
        for (x in listOf(76.0, 89.0, 300.0, 900.0)) for (y in listOf(4.0, 22.0, 30.0, 40.0)) assertEquals(content, hit(x, y), "$x $y")
    }

    @Test
    fun aWindowWithoutATitleBarIsLeftAlone() = test {
        val bare = message.invokePointer(arrayOf(send(cls("NSWindow"), "alloc"), sel("initWithContentRect:styleMask:backing:defer:"), NSRect.ByValue(0.0, 0.0, 300.0, 200.0), 0L, 2L, 0))
        TitleBars.hold(bare, 44.0)
        assertEquals(0L, number(send(bare, "standardWindowButton:", Pointer(0))))
        TitleBars.leave(bare)
    }

    private companion object {
        const val TITLED_WITH_BUTTONS = 0xFL
        const val FULL_SIZE_CONTENT = 1L shl 15
    }
}
