package com.nadi2.client.ui.pages

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.nadi2.client.ui.appWindow
import com.nadi2.client.ui.artifacts.htmlPreviewAllows
import com.nadi2.client.ui.computers.SCREEN_BRIDGE
import com.nadi2.client.ui.computers.SCREEN_HELD_MS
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
import java.io.File
import java.net.URI
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A WKWebView over the app's window, called through the Objective-C runtime with JNA. AppKit runs
 * on the process's main thread, so each call is queued there, in order. Call it from one thread.
 * A [preview] is only for its picture: it opens no links and screen readers pass it by. A [locked]
 * view opens no links either and loads only its own document. A [screen] is a live page of the
 * server's, which it does not leave. One that [talks] hears what its document says; the calls to
 * [onHeard] and [onLoaded] come on the app's own thread. It lies in the native view of [holder],
 * which is asked on the main thread. One [inList] shows only where the list around it does, plays
 * nothing before it is clicked, and says when its page has [onEnded].
 */
internal class MacWebView(
    private val preview: Boolean = false,
    private val locked: Boolean = false,
    private val screen: Screen? = null,
    private val talks: Boolean = false,
    private val inList: Boolean = false,
    private val holder: () -> Pointer? = { send(window(), "contentView") },
    private val screenHeldMs: Long = SCREEN_HELD_MS,
) {
    /**
     * A live page, which may load what it [holds]. [script] runs before its own; what it posts to the app comes to [onMessage], on the event thread like [onFailed].
     * The person's Paste and Copy reach it only while it is [controlled], which is asked on the main thread.
     */
    class Screen(val holds: (url: String) -> Boolean, val script: String, val controlled: () -> Boolean, val onMessage: (String) -> Unit, val onFailed: () -> Unit)

    @Volatile
    var onHeard: (String) -> Unit = {}

    @Volatile
    var onLoaded: () -> Unit = {}

    @Volatile
    var onEnded: () -> Unit = {}

    // Main thread only.
    private var view: Pointer? = null
    private var parent: Pointer? = null
    private var frame: Rect? = null

    /** Where the list shows the view [inList], and the box that cuts it there. */
    private var seen: Rect? = null
    private var box: Pointer? = null

    fun load(html: String) = onMain {
        val web = view ?: create() ?: return@onMain
        if (!preview && !locked) shown += web
        if (locked) lockedViews += web
        send(web, "loadHTMLString:baseURL:", nsString(html), null)
    }

    /** Loads the page at [address], which is not to be logged. */
    fun open(address: String) = onMain {
        val web = view ?: create() ?: return@onMain
        val url = send(cls("NSURL"), "URLWithString:", nsString(address)) ?: return@onMain
        send(web, "loadRequest:", send(cls("NSURLRequest"), "requestWithURL:", url))
    }

    /** Runs [script] in the document's own frame. */
    fun run(script: String) = onMain {
        val web = view ?: return@onMain
        send(web, "evaluateJavaScript:completionHandler:", nsString(script), null)
    }

    /** Puts the view at [bounds], in points from the top left of the window's content. One in a list shows only [seen] of it. */
    fun place(bounds: Rect, seen: Rect = bounds) = onMain {
        frame = bounds
        this.seen = seen
        layOut()
    }

    /** Draws the page [scale] times its size, as the app around it is. */
    fun zoom(scale: Double) = onMain {
        val web = view ?: create() ?: return@onMain
        o.objc_msgSend(web, sel("setPageZoom:"), scale)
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

    /** What it shows as a PDF in sheets of the Mac's own paper size; null when it could not be made. */
    suspend fun pdf(): ByteArray? {
        val file = withContext(Dispatchers.IO) { File.createTempFile("page", ".pdf") }
        try {
            val made = answer(PRINT_MS) { done ->
                val web = view ?: return@answer done(false)
                val info = printInfo()
                send(info, "setJobDisposition:", appKit("NSPrintSaveJob"))
                send(send(info, "dictionary"), "setObject:forKey:", send(cls("NSURL"), "fileURLWithPath:", nsString(file.path)), appKit("NSPrintJobSavingURL"))
                printed(web, info, panels = false, name = null, done)
            }
            return if (made == true) withContext(Dispatchers.IO) { file.readBytes() }.takeIf { it.isNotEmpty() } else null
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
        }
    }

    /** Opens the Mac's print panel for what it shows. */
    fun print(name: String) = onMain {
        val web = view ?: return@onMain
        printed(web, printInfo(), panels = true, name) {}
    }

    /** Takes the view away and ends its page at once. A [screen]'s view itself goes [screenHeldMs] later. */
    fun close() = onMain {
        val web = view ?: return@onMain
        view = null
        shown -= web
        lockedViews -= web
        if (screens.remove(web) != null) {
            send(send(send(web, "configuration"), "userContentController"), "removeScriptMessageHandlerForName:", nsString(SCREEN_BRIDGE))
        }
        if (talking.remove(web) != null) send(send(send(web, "configuration"), "userContentController"), "removeScriptMessageHandlerForName:", nsString(WebTalk.NAME))
        send(web, "stopLoading")
        send(web, "removeFromSuperview")
        box?.let {
            send(it, "removeFromSuperview")
            send(it, "release")
        }
        box = null
        if (screen == null) letGo(web) else holdEmpty(web)
    }

    /**
     * For a page with an http address, WebKit asks Screen Time about it and hears back on another
     * thread. A view that goes in that very moment ends the app with an exception nothing here can
     * catch. Outside a window it asks no more, so once the answer is surely there it is safe to let go.
     * Until then an empty document stands in for the page, which ends its connections. Its scripts stop
     * first, as a page that keeps trying to leave would keep the empty one from coming. The delegate
     * stays, and as the view is no known screen any more it refuses any other page.
     */
    private fun holdEmpty(web: Pointer) {
        val preferences = send(send(web, "configuration"), "preferences")
        if (answers(preferences, "setJavaScriptEnabled:")) o.objc_msgSend(preferences, sel("setJavaScriptEnabled:"), 0)
        send(web, "loadHTMLString:baseURL:", nsString(""), null)
        releases.launch {
            delay(screenHeldMs)
            onMain { letGo(web) }
        }
    }

    private fun letGo(web: Pointer) {
        send(web, "setNavigationDelegate:", null)
        send(web, "release")
    }

    private fun create(): Pointer? {
        val content = holder() ?: return null
        // Nothing the page stores outlives it.
        val configuration = send(send(cls("WKWebViewConfiguration"), "alloc"), "init") ?: return null
        send(configuration, "setWebsiteDataStore:", send(cls("WKWebsiteDataStore"), "nonPersistentDataStore"))
        if (screen != null) {
            val controller = send(configuration, "userContentController")
            val script = o.objc_msgSend(send(cls("WKUserScript"), "alloc"), sel("initWithSource:injectionTime:forMainFrameOnly:"), nsString(screen.script), AT_DOCUMENT_START, 1)
            send(controller, "addUserScript:", script)
            send(script, "release")
            send(controller, "addScriptMessageHandler:name:", links, nsString(SCREEN_BRIDGE))
        }
        if (talks) send(send(configuration, "userContentController"), "addScriptMessageHandler:name:", links, nsString(WebTalk.NAME))
        if (inList) o.objc_msgSend(configuration, sel("setMediaTypesRequiringUserActionForPlayback:"), ANY_MEDIA, null)
        val web = o.objc_msgSend(send(if (screen != null) screenView else cls("WKWebView"), "alloc"), sel("initWithFrame:configuration:"), NSRect.ByValue(), configuration)
        send(configuration, "release")
        web ?: return null
        if (screen != null) {
            screens[web] = screen
            watchKeys
        }
        if (talks) talking[web] = this
        send(web, "setNavigationDelegate:", links)
        if (preview) o.objc_msgSend(web, sel("setAccessibilityHidden:"), 1)
        // On paper the page keeps its colours.
        val preferences = send(send(web, "configuration"), "preferences")
        if (answers(preferences, "setShouldPrintBackgrounds:")) o.objc_msgSend(preferences, sel("setShouldPrintBackgrounds:"), 1)
        if (inList) {
            // A forced click would load a link to preview it.
            o.objc_msgSend(web, sel("setAllowsLinkPreview:"), 0)
            box = o.objc_msgSend(send(cls("NSView"), "alloc"), sel("initWithFrame:"), NSRect.ByValue())?.also {
                // From macOS 14 on a view is cut at its edge only when asked. Before, it always is.
                if (answers(it, "setClipsToBounds:")) o.objc_msgSend(it, sel("setClipsToBounds:"), 1)
                send(content, "addSubview:", it)
            }
        }
        send(box ?: content, "addSubview:", web)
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
        fun frameOf(at: Rect) = NSRect.ByValue(at.left.toDouble(), if (flipped) at.top.toDouble() else height - at.bottom, at.width.toDouble(), at.height.toDouble())
        val box = box ?: return Unit.also { o.objc_msgSend(web, sel("setFrame:"), frameOf(b)) }
        // Out of sight it is hidden, so that nothing of it can be clicked or read out.
        val part = seen?.intersect(b)?.takeIf { it.width > 0 && it.height > 0 }
        o.objc_msgSend(box, sel("setHidden:"), if (part == null) 1 else 0)
        if (part == null) return
        o.objc_msgSend(box, sel("setFrame:"), frameOf(part))
        // The box counts from its own bottom.
        o.objc_msgSend(web, sel("setFrame:"), NSRect.ByValue((b.left - part.left).toDouble(), (part.bottom - b.bottom).toDouble(), b.width.toDouble(), b.height.toDouble()))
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

        /** The live screens, and what hears them. */
        private val screens = HashMap<Pointer, Screen>()

        /** `WKUserScriptInjectionTimeAtDocumentStart`. */
        private const val AT_DOCUMENT_START = 0L

        /** Waits to let go of closed screens. It does not keep the app from quitting, and then they go with it. */
        private val releases = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** The views whose document may speak. Main thread only. */
        private val talking = HashMap<Pointer, MacWebView>()

        private fun onMain(work: () -> Unit) {
            if (available) MacSharePicker.runOnMain(work)
        }

        /** The app's window; main thread only. */
        internal fun window(): Pointer? =
            appWindow()?.windowHandle?.takeIf { it != 0L }?.let(::Pointer)

        /** What [work] answers from the main thread; null when it fails or WebKit stays silent. */
        private suspend fun <T> answer(wait: Long = ANSWER_MS, work: (done: (T?) -> Unit) -> Unit): T? = withTimeoutOrNull(wait) {
            val answer = CompletableDeferred<T?>()
            onMain { runCatching { work { answer.complete(it) } }.onFailure { answer.complete(null) } }
            answer.await()
        }

        private fun text(string: Pointer?): String? = string?.let { send(it, "UTF8String") }?.getString(0, "UTF-8")

        private const val ANSWER_MS = 5_000L

        /** `WKAudiovisualMediaTypeAll`. */
        private const val ANY_MEDIA = -1L

        /** A long page takes a while to lay out on paper. */
        private const val PRINT_MS = 60_000L

        /** The margin on each side of a printed sheet, in points. */
        private const val SHEET_MARGIN = 28.0

        private fun answers(receiver: Pointer?, selector: String): Boolean =
            (Pointer.nativeValue(send(receiver, "respondsToSelector:", sel(selector))) and 0xff) != 0L

        /** A string AppKit names, such as `NSPrintSaveJob`. */
        private fun appKit(name: String): Pointer? = NativeLibrary.getInstance("AppKit").getGlobalVariableAddress(name).getPointer(0)

        /** A copy of the Mac's print settings, for one job. */
        private fun printInfo(): Pointer? = send(send(send(cls("NSPrintInfo"), "sharedPrintInfo"), "copy"), "autorelease").also { info ->
            for (side in listOf("Top", "Left", "Bottom", "Right")) o.objc_msgSend(info, sel("set${side}Margin:"), SHEET_MARGIN)
        }

        /** Prints [web], and says whether it did. WebKit lays the paper out in another process, so only the way over a window works. */
        private fun printed(web: Pointer, info: Pointer?, panels: Boolean, name: String?, done: (Boolean?) -> Unit) {
            val operation = send(web, "printOperationWithPrintInfo:", info) ?: return done(null)
            for (panel in listOf("setShowsPrintPanel:", "setShowsProgressPanel:")) o.objc_msgSend(operation, sel(panel), if (panels) 1 else 0)
            if (name != null) send(operation, "setJobTitle:", nsString(name))
            // The view that prints starts without a size, and then prints nothing.
            o.objc_msgSend(send(operation, "view"), sel("setFrame:"), o.bounds(web, sel("bounds")).let { NSRect.ByValue(0.0, 0.0, it.width, it.height) })
            val job = ++lastJob
            jobs[job] = done
            o.objc_msgSend(operation, sel("runOperationModalForWindow:delegate:didRunSelector:contextInfo:"), window(), printer, sel(DID_PRINT), Pointer(job))
        }

        private const val DID_PRINT = "printOperationDidRun:success:contextInfo:"

        // Main thread only.
        private val jobs = HashMap<Long, (Boolean?) -> Unit>()
        private var lastJob = 0L

        private val didPrint = object : DidPrint {
            override fun invoke(self: Pointer?, selector: Pointer?, operation: Pointer?, success: Byte, job: Pointer?) {
                jobs.remove(Pointer.nativeValue(job))?.invoke(success != 0.toByte())
            }
        }

        /** The one delegate of every print job, an object of a class made here. */
        private val printer: Pointer? by lazy {
            val type = o.objc_allocateClassPair(cls("NSObject"), "Nadi2PagePrinter", 0) ?: return@lazy null
            o.class_addMethod(type, sel(DID_PRINT), didPrint, "v@:@B^v")
            o.objc_registerClassPair(type)
            send(send(type, "alloc"), "init")
        }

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
                    val live = screens[web]
                    if (live != null) {
                        if (inFrame || live.holds(url)) policy = ALLOW
                    } else if (web in talking) {
                        if (pageShellAllows(url, mainFrame = !inFrame)) policy = ALLOW
                    } else if (web in lockedViews) {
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

        /** Takes a message from a live page, or from the document of a view that talks and not from a frame inside it. */
        private val hear = object : TwoGiven {
            override fun invoke(self: Pointer?, selector: Pointer?, controller: Pointer?, message: Pointer?) {
                runCatching {
                    val web = send(message, "webView") ?: return
                    val live = screens[web]
                    val from = talking[web]
                    if (live == null && (from == null || (Pointer.nativeValue(send(send(message, "frameInfo"), "isMainFrame")) and 0xff) == 0L)) return
                    val body = send(message, "body") ?: return
                    if ((Pointer.nativeValue(send(body, "isKindOfClass:", cls("NSString"))) and 0xff) == 0L) return
                    val said = text(body) ?: return
                    java.awt.EventQueue.invokeLater { if (live != null) live.onMessage(said) else from?.onHeard?.invoke(said) }
                }
            }
        }

        /** A live page did not load, or its process ended. */
        private val failed = object : LoadFailed {
            override fun invoke(self: Pointer?, selector: Pointer?, web: Pointer?, navigation: Pointer?, error: Pointer?) = failed(web)
        }

        private val ended = object : ProcessEnded {
            override fun invoke(self: Pointer?, selector: Pointer?, web: Pointer?) {
                failed(web)
                val from = talking[web ?: return] ?: return
                java.awt.EventQueue.invokeLater { from.onEnded() }
            }
        }

        private fun failed(web: Pointer?) {
            val live = screens[web ?: return] ?: return
            java.awt.EventQueue.invokeLater { live.onFailed() }
        }

        private val finished = object : TwoGiven {
            override fun invoke(self: Pointer?, selector: Pointer?, web: Pointer?, navigation: Pointer?) {
                val from = talking[web ?: return] ?: return
                java.awt.EventQueue.invokeLater { from.onLoaded() }
            }
        }

        /**
         * Command-V and Command-C on a live screen. Java's view offers a Command key to no view inside
         * it, and its menus leave a pressed key to Java, which has no field here. So the press is taken
         * before Java sees it. For Paste, WebKit reads the clipboard for the page, this once. Copy is
         * the page's own work: it gets the key, and asks the computer for the text.
         */
        private val keyPressed = object : KeyPressed {
            override fun invoke(block: Pointer?, event: Pointer?): Pointer? {
                val taken = runCatching {
                    val web = send(send(event, "window"), "firstResponder")
                    val letter = if (web in screens && controlled(web)) commandLetter(event) else null
                    val again = (Pointer.nativeValue(send(event, "isARepeat")) and 0xff) != 0L
                    when (letter) {
                        "v" -> if (!again) send(web, "paste:", null)
                        "c" -> if (!again) send(web, "keyDown:", event)
                        else -> return event
                    }
                    true
                }.getOrDefault(false)
                return if (taken) null else event
            }
        }

        /** Has [keyPressed] see every key of this app first, from the first live screen on. */
        private val watchKeys: Unit by lazy {
            o.objc_msgSend(cls("NSEvent"), sel("addLocalMonitorForEventsMatchingMask:handler:"), KEY_DOWN_MASK, keyBlock)
            Unit
        }

        private val keyBlock: Pointer by lazy { globalBlock(keyPressed) }

        /** `NSEventMaskKeyDown`. */
        private const val KEY_DOWN_MASK = 1L shl 10

        private val pasted = object : Pasted {
            override fun invoke(self: Pointer?, selector: Pointer?, sender: Pointer?) {
                if (runCatching { controlled(self) }.getOrDefault(false)) asWebKitDoes(self, selector, sender)
            }
        }

        private fun controlled(web: Pointer?): Boolean = screens[web]?.controlled?.invoke() == true

        /** The letter pressed with Command and no other modifier. */
        private fun commandLetter(event: Pointer?): String? =
            if (Pointer.nativeValue(send(event, "modifierFlags")) and MODIFIERS == COMMAND) text(send(event, "characters"))?.lowercase() else null

        /** Shift, Control, Option and Command of `NSEventModifierFlags`. */
        private const val MODIFIERS = 0xFL shl 17
        private const val COMMAND = 1L shl 20

        private fun asWebKitDoes(self: Pointer?, selector: Pointer?, argument: Pointer?): Pointer? =
            com.sun.jna.Function.getFunction(o.class_getMethodImplementation(cls("WKWebView"), selector)).invokePointer(arrayOf(self, selector, argument))

        /** The class of a live screen's view: a WKWebView that pastes only while the person controls its screen. */
        private val screenView: Pointer? by lazy {
            val type = o.objc_allocateClassPair(cls("WKWebView"), "NadiScreenView", 0) ?: return@lazy null
            for (name in listOf("paste:", "pasteAsPlainText:")) o.class_addMethod(type, sel(name), pasted, "v@:@")
            o.objc_registerClassPair(type)
            type
        }

        /** The one delegate of every view, an object of a class made here. */
        private val links: Pointer? by lazy {
            val type = o.objc_allocateClassPair(cls("NSObject"), "Nadi2PageLinks", 0) ?: return@lazy null
            o.class_addMethod(type, sel("webView:decidePolicyForNavigationAction:decisionHandler:"), decide, "v@:@@@?")
            o.class_addMethod(type, sel("webView:didFinishNavigation:"), finished, "v@:@@")
            o.class_addMethod(type, sel("userContentController:didReceiveScriptMessage:"), hear, "v@:@@")
            for (name in listOf("webView:didFailNavigation:withError:", "webView:didFailProvisionalNavigation:withError:")) o.class_addMethod(type, sel(name), failed, "v@:@@@")
            o.class_addMethod(type, sel("webViewWebContentProcessDidTerminate:"), ended, "v@:@")
            o.objc_registerClassPair(type)
            send(send(type, "alloc"), "init")
        }
    }

    /** The block of a snapshot, which takes an NSImage and an NSError. It holds its memory until it has been called. */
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
        val pointer = globalBlock(function)

        init {
            waiting += this
        }

        private companion object {
            // Main thread only.
            val waiting = HashSet<PictureBlock>()
        }
    }

    internal interface PictureTaken : Callback {
        fun invoke(block: Pointer?, image: Pointer?, error: Pointer?)
    }

    internal interface DidPrint : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, operation: Pointer?, success: Byte, job: Pointer?)
    }

    internal interface TwoGiven : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, first: Pointer?, second: Pointer?)
    }

    internal interface DecidePolicy : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, web: Pointer?, action: Pointer?, handler: Pointer?)
    }

    internal interface KeyPressed : Callback {
        fun invoke(block: Pointer?, event: Pointer?): Pointer?
    }

    internal interface Pasted : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, sender: Pointer?)
    }

    internal interface LoadFailed : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, web: Pointer?, navigation: Pointer?, error: Pointer?)
    }

    internal interface ProcessEnded : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, web: Pointer?)
    }

    /** objc_msgSend, declared once per shape used here, and the calls that make a class. */
    @Suppress("FunctionName")
    internal interface WebObjC : Library {
        fun objc_getClass(name: String): Pointer?

        fun sel_registerName(name: String): Pointer

        fun objc_allocateClassPair(superclass: Pointer?, name: String, extraBytes: Long): Pointer?

        fun class_addMethod(type: Pointer, selector: Pointer, implementation: Callback, types: String): Byte

        fun objc_registerClassPair(type: Pointer)

        fun class_getMethodImplementation(type: Pointer?, selector: Pointer?): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, argument: Pointer?): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, a: Pointer?, b: Pointer?): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, a: Pointer?, b: Pointer?, c: Pointer?): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, a: Pointer?, b: Pointer?, c: Pointer?, d: Pointer?): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, a: Pointer?, b: Long, c: Int): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, number: Long, block: Pointer?): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, number: Double): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, flag: Int): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, frame: NSRect.ByValue): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, frame: NSRect.ByValue, argument: Pointer?): Pointer?
    }
}

/** A message that answers a rectangle. JNA overloads cannot differ by what they return alone. */
internal fun MacWebView.WebObjC.bounds(receiver: Pointer?, selector: Pointer): NSRect =
    NativeLibrary.getInstance("objc").getFunction("objc_msgSend").invoke(NSRect.ByValue::class.java, arrayOf(receiver, selector)) as NSRect

/**
 * An Objective-C block that runs [function]. A block is a struct: its class, its flags, its function
 * and its description, which follows it here. A global block is never copied or let go of, so
 * whoever makes one holds it, and [function], for as long as it may be called.
 */
private fun globalBlock(function: Callback): Memory = Memory(BLOCK_BYTES + 16).apply {
    setPointer(0, NativeLibrary.getInstance("System").getGlobalVariableAddress("_NSConcreteGlobalBlock"))
    setInt(8, GLOBAL_BLOCK)
    setInt(12, 0)
    setPointer(16, CallbackReference.getFunctionPointer(function))
    setPointer(24, share(BLOCK_BYTES))
    setLong(BLOCK_BYTES, 0)
    setLong(BLOCK_BYTES + 8, BLOCK_BYTES)
}

private const val BLOCK_BYTES = 32L

/** `BLOCK_IS_GLOBAL`. */
private const val GLOBAL_BLOCK = 1 shl 28
