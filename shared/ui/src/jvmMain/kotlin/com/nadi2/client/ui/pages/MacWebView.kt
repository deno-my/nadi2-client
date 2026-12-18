package com.nadi2.client.ui.pages

import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.nadi2.client.ui.artifacts.htmlPreviewAllows
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.files.NSRect
import com.nadi2.client.ui.video.MacVideo
import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.awt.Desktop
import java.awt.Window
import java.net.URI
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A WKWebView over the app's window, called through the Objective-C runtime with JNA. AppKit runs
 * on the process's main thread, so each call is queued there, in order. Call it from one thread.
 * A [preview] is only for its picture: it opens no links and screen readers pass it by. A [locked]
 * view opens no links either and loads only its own document.
 */
internal class MacWebView(private val preview: Boolean = false, private val locked: Boolean = false) {
    // Main thread only.
    private var view: Pointer? = null
    private var parent: Pointer? = null
    private var frame: Rect? = null

    fun load(html: String) = onMain {
        val web = view ?: create() ?: return@onMain
        if (!preview && !locked) shown += web
        if (locked) lockedViews += web
        send(web, "loadHTMLString:baseURL:", nsString(html), null)
    }

    /** Puts the view at [bounds], in points from the top left of the window's content. */
    fun place(bounds: Rect) = onMain {
        frame = bounds
        layOut()
    }

    fun setHidden(hidden: Boolean) = onMain {
        val web = view ?: create() ?: return@onMain
        o.objc_msgSend(web, sel("setHidden:"), if (hidden) 1 else 0)
    }

    /** Whether any of the app's window can be seen, without which WebKit draws nothing. */
    suspend fun windowShows(): Boolean = answer<Boolean> { done ->
        val window = window()
        done(window != null && Pointer.nativeValue(send(window, "occlusionState")) and WINDOW_VISIBLE != 0L)
    } ?: false

    /** The title of the document it shows. */
    suspend fun title(): String? = answer { done -> done(view?.let { text(send(it, "title")) }) }

    /** A picture of all it shows, [width] points wide at the screen's density; null when there is none. */
    suspend fun picture(width: Double): ImageBitmap? = answer { done ->
        val web = view ?: return@answer done(null)
        val configuration = send(send(cls("WKSnapshotConfiguration"), "alloc"), "init")
        send(configuration, "setSnapshotWidth:", o.objc_msgSend(cls("NSNumber"), sel("numberWithDouble:"), width))
        val block = PictureBlock { image ->
            done(
                runCatching {
                    image?.let { o.objc_msgSend(it, sel("CGImageForProposedRect:context:hints:"), null, null, null) }?.let { MacVideo.picture(it).toComposeImageBitmap() }
                }.getOrNull(),
            )
        }
        send(web, "takeSnapshotWithConfiguration:completionHandler:", configuration, block.pointer)
        send(configuration, "release")
    }

    fun close() = onMain {
        val web = view ?: return@onMain
        shown -= web
        lockedViews -= web
        send(web, "setNavigationDelegate:", null)
        send(web, "stopLoading")
        send(web, "removeFromSuperview")
        send(web, "release")
        view = null
    }

    private fun create(): Pointer? {
        val content = send(window(), "contentView") ?: return null
        // Nothing the page stores outlives it.
        val configuration = send(send(cls("WKWebViewConfiguration"), "alloc"), "init") ?: return null
        send(configuration, "setWebsiteDataStore:", send(cls("WKWebsiteDataStore"), "nonPersistentDataStore"))
        val web = o.objc_msgSend(send(cls("WKWebView"), "alloc"), sel("initWithFrame:configuration:"), NSRect.ByValue(), configuration)
        send(configuration, "release")
        web ?: return null
        send(web, "setNavigationDelegate:", links)
        if (preview) o.objc_msgSend(web, sel("setAccessibilityHidden:"), 1)
        send(content, "addSubview:", web)
        view = web
        parent = content
        layOut()
        return web
    }

    private fun layOut() {
        val web = view ?: return
        val b = frame ?: return
        val height = o.bounds(parent, sel("bounds")).height
        val flipped = (Pointer.nativeValue(send(parent, "isFlipped")) and 0xff) != 0L
        val y = if (flipped) b.top.toDouble() else height - b.bottom
        o.objc_msgSend(web, sel("setFrame:"), NSRect.ByValue(b.left.toDouble(), y, b.width.toDouble(), b.height.toDouble()))
    }

    companion object {
        /** Whether WebKit can be used here: on a Mac with Apple silicon, whose calling convention these calls follow. */
        val available: Boolean by lazy {
            MacSharePicker.available && System.getProperty("os.arch") == "aarch64" &&
                runCatching { NativeLibrary.getInstance("WebKit"); o.objc_getClass("WKWebView") != null }.getOrDefault(false)
        }

        private val o: WebObjC by lazy { Native.load("objc", WebObjC::class.java) }

        /** The views that are open, for [links] to know its own. */
        private val shown = HashSet<Pointer>()

        /** The locked views, which may not leave their document at all. */
        private val lockedViews = HashSet<Pointer>()

        private fun onMain(work: () -> Unit) {
            if (available) MacSharePicker.runOnMain(work)
        }

        /** The app's window; main thread only. */
        internal fun window(): Pointer? =
            Window.getWindows().filterIsInstance<ComposeWindow>().firstOrNull { it.isShowing }?.windowHandle?.takeIf { it != 0L }?.let(::Pointer)

        /** What [work] answers from the main thread; null when it fails or WebKit stays silent. */
        private suspend fun <T> answer(work: (done: (T?) -> Unit) -> Unit): T? = withTimeoutOrNull(ANSWER_MS) {
            val answer = CompletableDeferred<T?>()
            onMain { runCatching { work { answer.complete(it) } }.onFailure { answer.complete(null) } }
            answer.await()
        }

        private fun text(string: Pointer?): String? = string?.let { send(it, "UTF8String") }?.getString(0, "UTF-8")

        private const val ANSWER_MS = 5_000L

        /** `NSWindowOcclusionStateVisible`. */
        private const val WINDOW_VISIBLE = 2L

        private fun sel(name: String): Pointer = o.sel_registerName(name)

        private fun cls(name: String): Pointer? = o.objc_getClass(name)

        private fun send(receiver: Pointer?, selector: String): Pointer? = o.objc_msgSend(receiver, sel(selector))

        private fun send(receiver: Pointer?, selector: String, argument: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), argument)

        private fun send(receiver: Pointer?, selector: String, a: Pointer?, b: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), a, b)

        private fun nsString(value: String): Pointer? {
            val utf8 = value.encodeToByteArray()
            val chars = Memory(utf8.size + 1L).apply {
                write(0, utf8, 0, utf8.size)
                setByte(utf8.size.toLong(), 0)
            }
            return send(cls("NSString"), "stringWithUTF8String:", chars)
        }

        private const val CANCEL = 0L
        private const val ALLOW = 1L
        private const val LINK_ACTIVATED = 0L
        private val OUTSIDE = setOf("http", "https", "mailto")

        /** Keeps a view on its page: a clicked link opens in the browser, any other way off it is refused. */
        private val decide = object : DecidePolicy {
            override fun invoke(self: Pointer?, selector: Pointer?, web: Pointer?, action: Pointer?, handler: Pointer?) {
                var policy = CANCEL
                runCatching {
                    val url = send(send(send(action, "request"), "URL"), "absoluteString")?.let { send(it, "UTF8String") }?.getString(0, "UTF-8").orEmpty()
                    val scheme = url.substringBefore(':').lowercase()
                    val target = send(action, "targetFrame")
                    val inFrame = target != null && (Pointer.nativeValue(send(target, "isMainFrame")) and 0xff) == 0L
                    if (web in lockedViews) {
                        if (htmlPreviewAllows(url, mainFrame = !inFrame)) policy = ALLOW
                    } else if (scheme == "about" || inFrame) {
                        policy = ALLOW
                    } else if (Pointer.nativeValue(send(action, "navigationType")) == LINK_ACTIVATED && scheme in OUTSIDE && web in shown) {
                        java.awt.EventQueue.invokeLater { runCatching { Desktop.getDesktop().browse(URI(url)) } }
                    }
                }
                // A block: its function is the fourth field, and takes the block itself first.
                handler ?: return
                com.sun.jna.Function.getFunction(handler.getPointer(16)).invokeVoid(arrayOf(handler, policy))
            }
        }

        /** The one delegate of every view, an object of a class made here. */
        private val links: Pointer? by lazy {
            val type = o.objc_allocateClassPair(cls("NSObject"), "Nadi2PageLinks", 0) ?: return@lazy null
            o.class_addMethod(type, sel("webView:decidePolicyForNavigationAction:decisionHandler:"), decide, "v@:@@@?")
            o.objc_registerClassPair(type)
            send(send(type, "alloc"), "init")
        }
    }

    /**
     * An Objective-C block that takes an NSImage and an NSError, for a snapshot. A block is a struct:
     * its class, its flags, its function and its description. A global block is never copied or let
     * go of, so this holds its memory until it has been called.
     */
    private class PictureBlock(private val work: (Pointer?) -> Unit) {
        private val function = object : PictureTaken {
            override fun invoke(block: Pointer?, image: Pointer?, error: Pointer?) {
                try {
                    work(image)
                } finally {
                    waiting -= this@PictureBlock
                }
            }
        }
        private val description = Memory(16).apply {
            setLong(0, 0)
            setLong(8, BLOCK_BYTES)
        }
        val pointer = Memory(BLOCK_BYTES).apply {
            setPointer(0, NativeLibrary.getInstance("System").getGlobalVariableAddress("_NSConcreteGlobalBlock"))
            setInt(8, GLOBAL_BLOCK)
            setInt(12, 0)
            setPointer(16, CallbackReference.getFunctionPointer(function))
            setPointer(24, description)
        }

        init {
            waiting += this
        }

        private companion object {
            const val BLOCK_BYTES = 32L

            /** `BLOCK_IS_GLOBAL`. */
            const val GLOBAL_BLOCK = 1 shl 28

            // Main thread only.
            val waiting = HashSet<PictureBlock>()
        }
    }

    internal interface PictureTaken : Callback {
        fun invoke(block: Pointer?, image: Pointer?, error: Pointer?)
    }

    internal interface DecidePolicy : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, web: Pointer?, action: Pointer?, handler: Pointer?)
    }

    /** objc_msgSend, declared once per shape used here, and the calls that make a class. */
    @Suppress("FunctionName")
    internal interface WebObjC : Library {
        fun objc_getClass(name: String): Pointer?

        fun sel_registerName(name: String): Pointer

        fun objc_allocateClassPair(superclass: Pointer?, name: String, extraBytes: Long): Pointer?

        fun class_addMethod(type: Pointer, selector: Pointer, implementation: Callback, types: String): Byte

        fun objc_registerClassPair(type: Pointer)

        fun objc_msgSend(receiver: Pointer?, selector: Pointer): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, argument: Pointer?): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, a: Pointer?, b: Pointer?): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, a: Pointer?, b: Pointer?, c: Pointer?): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, number: Double): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, flag: Int): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, frame: NSRect.ByValue): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, frame: NSRect.ByValue, argument: Pointer?): Pointer?
    }
}

/** A message that answers a rectangle. JNA overloads cannot differ by what they return alone. */
private fun MacWebView.WebObjC.bounds(receiver: Pointer?, selector: Pointer): NSRect =
    NativeLibrary.getInstance("objc").getFunction("objc_msgSend").invoke(NSRect.ByValue::class.java, arrayOf(receiver, selector)) as NSRect
