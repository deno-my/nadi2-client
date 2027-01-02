package com.nadi2.client.ui

import androidx.compose.ui.awt.ComposeWindow
import com.nadi2.client.ui.files.MacSharePicker.runOnMain
import com.nadi2.client.ui.files.NSRect
import com.nadi2.client.ui.pages.MacWebView
import com.nadi2.client.ui.pages.bounds
import com.nadi2.client.ui.pointask.cls
import com.nadi2.client.ui.pointask.native
import com.nadi2.client.ui.pointask.number
import com.nadi2.client.ui.pointask.send
import com.sun.jna.Callback
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import kotlin.math.abs
import kotlin.math.round

/**
 * Holds the Mac's own close, minimise and zoom buttons in the middle of the strip on top of [window]. AppKit puts them
 * in the middle of its title bar, which is lower than the strip, and no public setting gives the title bar the strip's
 * height: a toolbar has heights of its own and moves the buttons to the right as well. So the title bar around the
 * buttons is made as tall as the strip. AppKit sets both back when it lays the window out again, and says so at once.
 *
 * A window whose title bar is not built as expected is left as macOS has it, and so is one with the whole screen.
 */
class MacWindowButtons(private val window: ComposeWindow) {
    private var native: Pointer? = null
    private var height = 0.0

    private val opened = object : WindowAdapter() {
        override fun windowOpened(e: WindowEvent?) = place()
    }

    init {
        window.addWindowListener(opened)
    }

    /** The strip is [points] tall on the screen. Call it on the AWT event thread, as [stop]. */
    fun center(points: Float) {
        height = points.toDouble()
        place()
    }

    fun stop() {
        window.removeWindowListener(opened)
        val of = native ?: return
        runOnMain { TitleBars.leave(of) }
    }

    private fun place() {
        if (!window.isDisplayable) return
        val of = runCatching { window.native }.getOrNull()?.takeIf { number(it) != 0L } ?: return
        native = of
        val tall = height
        runOnMain { TitleBars.hold(of, tall) }
    }
}

/** What [MacWindowButtons] does to an `NSWindow`. AppKit's main thread only. */
internal object TitleBars {
    private interface Changed : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, notification: Pointer?)
    }

    /** How tall the strip of each window is. */
    private val strips = HashMap<Pointer, Double>()

    /** What is heard already, as an observer that is added twice is told twice. */
    private val heard = HashSet<Pair<Pointer, String>>()

    private val o by lazy { Native.load("objc", MacWebView.WebObjC::class.java) }

    /** Whether [changed] is to look once more. */
    private var again = false

    /**
     * AppKit tells of each frame as it sets it. What it tells of cannot be moved until it is done, so the one it moves
     * last is moved right after.
     */
    private val changed = object : Changed {
        override fun invoke(self: Pointer?, selector: Pointer?, notification: Pointer?) {
            // AppKit may have made a button anew, which is then watched as the one before.
            runCatching {
                if (!strips.toMap().map { (window, tall) -> hold(window, tall) }.any { it } || again) return
                again = runOnMain {
                    again = false
                    for ((window, tall) in strips) settle(window, tall)
                }
            }
        }
    }

    private val observer: Pointer? by lazy {
        val type = o.objc_allocateClassPair(cls("NSObject"), "NadiWindowButtons", 0) ?: return@lazy null
        o.class_addMethod(type, o.sel_registerName("changed:"), changed, "v@:@")
        o.objc_registerClassPair(type)
        send(send(type, "alloc"), "init")
    }

    /** Keeps the buttons of [window] in the middle of a strip [tall] points high. True when anything had to move for it. */
    fun hold(window: Pointer, tall: Double): Boolean {
        strips[window] = tall
        watch(window)
        return settle(window, tall)
    }

    fun leave(window: Pointer) {
        strips.remove(window)
    }

    private fun hear(name: String, of: Pointer) {
        if (!heard.add(of to name)) return
        val words = o.objc_msgSend(cls("NSString"), o.sel_registerName("stringWithUTF8String:"), name.cString())
        o.objc_msgSend(send(cls("NSNotificationCenter"), "defaultCenter"), o.sel_registerName("addObserver:selector:name:object:"), observer, o.sel_registerName("changed:"), words, of)
    }

    private fun watch(window: Pointer) {
        for (name in listOf("DidResize", "DidExitFullScreen", "DidDeminiaturize", "DidBecomeKey", "DidResignKey")) hear("NSWindow${name}Notification", window)
        val bar = titleBar(window) ?: return
        for (view in listOf(bar.container, bar.view) + bar.buttons) {
            send(view, "setPostsFrameChangedNotifications:", true)
            hear("NSViewFrameDidChangeNotification", view)
        }
    }

    private class TitleBar(val buttons: List<Pointer>, val view: Pointer, val container: Pointer, val frame: NSRect, val window: NSRect)

    /** The title bar of [window], or null when it is not what [settle] knows: a view with the three buttons, in one that lies along the window's top edge. */
    private fun titleBar(window: Pointer): TitleBar? {
        val buttons = (0L..2L).map { send(window, "standardWindowButton:", Pointer(it)) ?: return null }
        val view = send(buttons[0], "superview") ?: return null
        if (buttons.any { send(it, "superview") != view }) return null
        val container = send(view, "superview") ?: return null
        val around = send(container, "superview") ?: return null
        val (frame, all) = frameOf(container) to frameOf(around)
        if (abs(frame.y + frame.height - all.height) > 1 || abs(frame.width - all.width) > 1 || frame.height > TALLEST) return null
        return TitleBar(buttons, view, container, frame, all)
    }

    private fun settle(window: Pointer, tall: Double): Boolean {
        if (number(send(window, "styleMask")) and FULL_SCREEN != 0L) return false
        val bar = titleBar(window) ?: return false
        var moved = false
        val top = bar.window.height - tall
        if (abs(bar.frame.y - top) > NEAR || abs(bar.frame.height - tall) > NEAR) {
            setFrame(bar.container, NSRect.ByValue(bar.frame.x, top, bar.frame.width, tall))
            moved = true
        }
        for (button in bar.buttons) {
            val frame = frameOf(button)
            val y = round((tall - frame.height) / 2)
            if (abs(frame.y - y) > NEAR) {
                setFrame(button, NSRect.ByValue(frame.x, y, frame.width, frame.height))
                moved = true
            }
        }
        return moved
    }

    private fun frameOf(view: Pointer): NSRect = o.bounds(view, o.sel_registerName("frame"))

    private fun setFrame(view: Pointer, frame: NSRect.ByValue) {
        o.objc_msgSend(view, o.sel_registerName("setFrame:"), frame)
    }

    private fun String.cString() = Memory(length + 1L).also { it.setString(0, this) }

    /** `NSWindowStyleMaskFullScreen`. */
    private const val FULL_SCREEN = 1L shl 14

    /** No title bar is taller, with the app drawn twice as large. */
    private const val TALLEST = 120.0
    private const val NEAR = 0.1
}
