package com.nadi2.client.ui.files

import androidx.compose.ui.geometry.Rect
import com.sun.jna.Callback
import com.sun.jna.CallbackThreadInitializer
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.Structure
import java.awt.KeyboardFocusManager
import java.awt.Window
import java.io.File
import javax.swing.RootPaneContainer
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The standard macOS share menu (NSSharingServicePicker) for one file, called through the
 * Objective-C runtime with JNA. AppKit runs on the process's main thread, which is not the AWT
 * event thread, so the menu is shown from the main dispatch queue.
 */
internal object MacSharePicker {
    /** Whether the share menu can open here: on a Mac, with the Objective-C runtime loaded. */
    val available: Boolean by lazy {
        isMac && runCatching { runtime.objc_getClass("NSSharingServicePicker") != null }.getOrDefault(false)
    }

    /**
     * Opens the share menu for [file] below [anchor], in points from the top left of the content
     * of the app's active window. Call it on the AWT event thread. False when it could not start.
     */
    fun show(file: File, anchor: Rect?): Boolean {
        if (!available) return false
        val window = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
            ?: Window.getWindows().firstOrNull { it.isShowing }
            ?: return false
        // The button in the window's frame, top left origin, as AWT measures it (points).
        val content = (window as? RootPaneContainer)?.contentPane
        val offset = content?.let { SwingUtilities.convertPoint(it, 0, 0, window) } ?: java.awt.Point(0, 0)
        // Without an anchor: a point near the top middle of the content.
        val button = anchor ?: Rect(content?.width?.div(2f) ?: (window.width / 2f), 0f, content?.width?.div(2f) ?: (window.width / 2f), 0f)
        val frameHeight = window.height.toDouble()
        val path = file.absolutePath
        return runOnMain {
            showOnMain(
                path,
                left = (button.left + offset.x).toDouble(),
                top = (button.top + offset.y).toDouble(),
                right = (button.right + offset.x).toDouble(),
                bottom = (button.bottom + offset.y).toDouble(),
                frameHeight = frameHeight,
            )
        }
    }

    private fun showOnMain(path: String, left: Double, top: Double, right: Double, bottom: Double, frameHeight: Double) {
        val o = runtime
        val app = o.objc_msgSend(o.objc_getClass("NSApplication"), sel("sharedApplication")) ?: return
        val nsWindow = o.objc_msgSend(app, sel("keyWindow")) ?: o.objc_msgSend(app, sel("mainWindow")) ?: return
        val view = o.objc_msgSend(nsWindow, sel("contentView")) ?: return

        // From the frame's top left origin to the window's base coordinates (bottom left origin),
        // then into the content view, which handles a flipped view too.
        val topLeft = o.objc_msgSend(view, sel("convertPoint:fromView:"), NSPoint.ByValue(left, frameHeight - top), null)
        val bottomRight = o.objc_msgSend(view, sel("convertPoint:fromView:"), NSPoint.ByValue(right, frameHeight - bottom), null)
        val rect = NSRect.ByValue(
            min(topLeft.x, bottomRight.x),
            min(topLeft.y, bottomRight.y),
            max(1.0, abs(bottomRight.x - topLeft.x)),
            max(1.0, abs(bottomRight.y - topLeft.y)),
        )
        // In a flipped view y grows downwards, so the button's top has the smaller y.
        val flipped = topLeft.y < bottomRight.y

        val utf8 = path.encodeToByteArray()
        val chars = Memory(utf8.size + 1L).apply {
            write(0, utf8, 0, utf8.size)
            setByte(utf8.size.toLong(), 0)
        }
        val string = o.objc_msgSend(o.objc_getClass("NSString"), sel("stringWithUTF8String:"), chars) ?: return
        val url = o.objc_msgSend(o.objc_getClass("NSURL"), sel("fileURLWithPath:"), string) ?: return
        val items = o.objc_msgSend(o.objc_getClass("NSArray"), sel("arrayWithObject:"), url) ?: return
        val allocated = o.objc_msgSend(o.objc_getClass("NSSharingServicePicker"), sel("alloc")) ?: return
        val picker = o.objc_msgSend(allocated, sel("initWithItems:"), items) ?: return

        // The menu holds no strong reference to its picker: keep the newest, release the one before.
        shown?.let { o.objc_msgSend(it, sel("release")) }
        shown = picker
        // Below the button: the low edge of the rect, which is the top one in a flipped view.
        val edge = if (flipped) NS_MAX_Y_EDGE else NS_MIN_Y_EDGE
        o.objc_msgSend(picker, sel("showRelativeToRect:ofView:preferredEdge:"), rect, view, edge)
    }

    /** Runs [work] on the main thread (AppKit's), soon; false when it could not be queued. */
    internal fun runOnMain(work: () -> Unit): Boolean = runCatching {
        val queue = NativeLibrary.getInstance("System").getGlobalVariableAddress("_dispatch_main_q")
        val task = object : DispatchFunction {
            override fun invoke(context: Pointer?) {
                try {
                    runCatching(work)
                } finally {
                    pending.remove(this)
                }
            }
        }
        // JNA would let go of the main thread again after a call that comes before AWT has started, and
        // AWT, which keeps what it was given for that thread, would then end the process.
        Native.setCallbackThreadInitializer(task, mainThread)
        // JNA frees a callback once it is unreachable, so it is held until it has run.
        pending += task
        dispatch.dispatch_async_f(queue, null, task)
    }.isSuccess

    /** The main thread stays with the JVM, without keeping it from ending. */
    private val mainThread = CallbackThreadInitializer(true, false)

    private fun sel(name: String): Pointer = runtime.sel_registerName(name)

    private val isMac: Boolean = System.getProperty("os.name").orEmpty().lowercase().startsWith("mac")

    /** The picker on screen now, or last shown, released when the next one opens. Main thread only. */
    private var shown: Pointer? = null

    private val pending: MutableSet<DispatchFunction> = java.util.Collections.synchronizedSet(HashSet())

    private val runtime: ObjC by lazy { Native.load("objc", ObjC::class.java) }
    private val dispatch: Dispatch by lazy { Native.load("System", Dispatch::class.java) }

    private const val NS_MIN_Y_EDGE = 1L
    private const val NS_MAX_Y_EDGE = 3L

    /**
     * objc_msgSend, declared once per shape used here. Each is a fixed (not variadic) call, as
     * Apple's arm64 calling convention needs.
     */
    @Suppress("FunctionName")
    internal interface ObjC : Library {
        fun objc_getClass(name: String): Pointer?

        fun sel_registerName(name: String): Pointer

        fun objc_msgSend(receiver: Pointer?, selector: Pointer): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, argument: Pointer?): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, point: NSPoint.ByValue, view: Pointer?): NSPoint.ByValue

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, rect: NSRect.ByValue, view: Pointer?, edge: Long)
    }

    @Suppress("FunctionName")
    internal interface Dispatch : Library {
        fun dispatch_async_f(queue: Pointer, context: Pointer?, work: DispatchFunction)
    }

    internal interface DispatchFunction : Callback {
        fun invoke(context: Pointer?)
    }
}

/** NSPoint (CGPoint): two doubles. */
@Structure.FieldOrder("x", "y")
internal open class NSPoint(@JvmField var x: Double = 0.0, @JvmField var y: Double = 0.0) : Structure() {
    class ByValue(x: Double = 0.0, y: Double = 0.0) : NSPoint(x, y), Structure.ByValue
}

/** NSRect (CGRect): origin and size, four doubles in a row. */
@Structure.FieldOrder("x", "y", "width", "height")
internal open class NSRect(
    @JvmField var x: Double = 0.0,
    @JvmField var y: Double = 0.0,
    @JvmField var width: Double = 0.0,
    @JvmField var height: Double = 0.0,
) : Structure() {
    class ByValue(x: Double = 0.0, y: Double = 0.0, width: Double = 0.0, height: Double = 0.0) : NSRect(x, y, width, height), Structure.ByValue
}
