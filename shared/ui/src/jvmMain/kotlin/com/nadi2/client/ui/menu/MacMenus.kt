package com.nadi2.client.ui.menu

import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.files.NSPoint
import com.nadi2.client.ui.onMac
import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.swing.SwingUtilities

/** A line of a native Mac menu. */
sealed interface MacMenuLine {
    data object Separator : MacMenuLine

    /** Words over the lines below them. */
    data class Heading(val title: String) : MacMenuLine

    class Item(
        val title: String,
        /** The key that runs it with Command. */
        val key: String = "",
        val enabled: Boolean = true,
        /** A PNG drawn [PICTURE_POINTS] wide before the title. */
        val picture: ByteArray? = null,
        /** Marked with a dot at its end. */
        val marked: Boolean = false,
        /** What a screen reader says in place of the title. */
        val spoken: String? = null,
        val run: () -> Unit,
    ) : MacMenuLine
}

/** The app menu's own items, which macOS and Java name in English. */
data class MacAppMenuWords(val about: String, val settings: String, val services: String, val hide: String, val hideOthers: String, val showAll: String, val quit: String)

/**
 * What Java's menus leave out on a Mac: the words of the app menu and an item of ours in it, and an
 * icon in the menu bar with a count and pictures in its menu. Called through the Objective-C runtime
 * with JNA, on AppKit's thread; what an item runs comes back on the AWT event thread.
 */
object MacMenus {
    /** Names the app menu's items, and puts [update] after Settings; null leaves it out. */
    fun appMenu(words: MacAppMenuWords, update: MacMenuLine.Item?) = onMain {
        val menu = send(item(send(app(), "mainMenu"), 0), "submenu") ?: return@onMain
        updateItem?.let {
            if (send(it, "menu") != null) send(menu, "removeItem:", it)
            forget(it)
            send(it, "release")
        }
        updateItem = null
        for (index in 0 until count(menu)) {
            val entry = item(menu, index)
            val title = when (action(entry)) {
                "_aboutMenuHandler" -> words.about
                "_preferencesMenuHandler" -> words.settings
                "hide:" -> words.hide
                "hideOtherApplications:" -> words.hideOthers
                "unhideAllApplications:" -> words.showAll
                "terminate:" -> words.quit
                else -> if (send(entry, "submenu").let { it != null && it == send(app(), "servicesMenu") }) words.services else null
            }
            if (title != null) send(entry, "setTitle:", string(title))
        }
        if (update != null) {
            val settings = (0 until count(menu)).firstOrNull { action(item(menu, it)) == "_preferencesMenuHandler" } ?: 0
            val made = make(update)
            updateItem = made
            o.objc_msgSend(menu, sel("insertItem:atIndex:"), made, settings + 1L)
        }
    }

    /** The icon in the menu bar: [icon] is a PNG for each scale of screen, of which only the shape counts; [title] stands beside it. */
    fun statusItem(icon: List<ByteArray>, title: String, lines: List<MacMenuLine>) = onMain {
        val status = status ?: send(o.objc_msgSend(send(cls("NSStatusBar"), "systemStatusBar"), sel("statusItemWithLength:"), VARIABLE_LENGTH), "retain")?.also {
            status = it
            val button = send(it, "button")
            val image = image(icon)
            o.objc_msgSend(image, sel("setTemplate:"), 1)
            send(button, "setImage:", image)
            send(button, "setImagePosition:", Pointer(IMAGE_LEFT))
        } ?: return@onMain
        send(send(status, "button"), "setTitle:", string(title))
        val menu = send(send(cls("NSMenu"), "alloc"), "init")
        // An item without anything to run is off by what we say, not by what AppKit finds.
        o.objc_msgSend(menu, sel("setAutoenablesItems:"), 0)
        send(status, "menu")?.let { old -> for (index in 0 until count(old)) forget(item(old, index)) }
        for (line in lines) {
            val entry = when (line) {
                MacMenuLine.Separator -> send(send(cls("NSMenuItem"), "separatorItem"), "retain")
                is MacMenuLine.Heading -> make(MacMenuLine.Item(line.title, enabled = false) {})
                is MacMenuLine.Item -> make(line)
            }
            send(menu, "addItem:", entry)
            send(entry, "release")
        }
        send(status, "setMenu:", menu)
        send(menu, "release")
    }

    /**
     * Runs an Edit command such as `copy:` where a native view, a page's, has the cursor; elsewhere
     * [otherwise], on the AWT event thread.
     */
    fun edit(selector: String, otherwise: () -> Unit) {
        val queued = onMac && MacSharePicker.runOnMain {
            val responder = send(send(app(), "keyWindow"), "firstResponder")
            val web = cls("WKWebView")
            var view = responder?.takeIf { flag(it, "isKindOfClass:", cls("NSView")) }
            while (view != null && !flag(view, "isKindOfClass:", web)) view = send(view, "superview")
            if (view != null) o.objc_msgSend(app(), sel("sendAction:to:from:"), sel(selector), null, null) else SwingUtilities.invokeLater(otherwise)
        }
        if (!queued) otherwise()
    }

    // Main thread only.
    private var status: Pointer? = null
    private var updateItem: Pointer? = null

    private val actions = ConcurrentHashMap<Long, () -> Unit>()
    private val nextTag = AtomicLong(FIRST_TAG)

    private fun make(line: MacMenuLine.Item): Pointer? {
        val entry = o.objc_msgSend(send(cls("NSMenuItem"), "alloc"), sel("initWithTitle:action:keyEquivalent:"), string(line.title), sel("choose:"), string(line.key))
        val tag = nextTag.getAndIncrement()
        actions[tag] = line.run
        send(entry, "setTag:", Pointer(tag))
        send(entry, "setTarget:", target)
        o.objc_msgSend(entry, sel("setEnabled:"), if (line.enabled) 1 else 0)
        line.picture?.let { send(entry, "setImage:", image(listOf(it))) }
        line.spoken?.let { send(entry, "setAccessibilityLabel:", string(it)) }
        if (line.marked) {
            // Badges came with macOS 14.
            val badge = cls("NSMenuItemBadge")
            if (badge != null) send(entry, "setBadge:", send(send(send(badge, "alloc"), "initWithString:", string("\u25CF")), "autorelease"))
            else send(entry, "setTitle:", string("\u25CF ${line.title}"))
        }
        return entry
    }

    private fun forget(entry: Pointer?) {
        actions.remove(Pointer.nativeValue(send(entry, "tag")))
    }

    /** One picture, [PICTURE_POINTS] a side, from [pngs] of it in different pixel sizes. AppKit draws the one that suits the screen. */
    internal fun image(pngs: List<ByteArray>): Pointer? {
        val image = send(send(send(cls("NSImage"), "alloc"), "init"), "autorelease")
        for (png in pngs) {
            val data = o.objc_msgSend(cls("NSData"), sel("dataWithBytes:length:"), Memory(png.size.toLong()).apply { write(0, png, 0, png.size) }, png.size.toLong())
            val drawn = send(cls("NSBitmapImageRep"), "imageRepWithData:", data) ?: continue
            o.objc_msgSend(drawn, sel("setSize:"), NSPoint.ByValue(PICTURE_POINTS, PICTURE_POINTS))
            send(image, "addRepresentation:", drawn)
        }
        o.objc_msgSend(image, sel("setSize:"), NSPoint.ByValue(PICTURE_POINTS, PICTURE_POINTS))
        return image
    }

    private val target: Pointer? by lazy {
        val type = o.objc_allocateClassPair(cls("NSObject"), "NadiMenuTarget", 0) ?: return@lazy null
        o.class_addMethod(type, sel("choose:"), chosen, "v@:@")
        o.objc_registerClassPair(type)
        send(send(type, "alloc"), "init")
    }

    private val chosen = object : Chosen {
        override fun invoke(self: Pointer?, selector: Pointer?, sender: Pointer?) {
            runCatching { actions[Pointer.nativeValue(send(sender, "tag"))]?.let { SwingUtilities.invokeLater(it) } }
        }
    }

    private interface Chosen : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, sender: Pointer?)
    }

    /** `objc_msgSend`, declared once per shape used here (see `MacSharePicker.ObjC`). */
    @Suppress("FunctionName")
    private interface ObjC : Library {
        fun objc_getClass(name: String): Pointer?
        fun sel_registerName(name: String): Pointer
        fun sel_getName(selector: Pointer): String?
        fun objc_allocateClassPair(superclass: Pointer?, name: String, extraBytes: Long): Pointer?
        fun class_addMethod(type: Pointer, selector: Pointer, implementation: Callback, types: String): Byte
        fun objc_registerClassPair(type: Pointer)
        fun objc_msgSend(receiver: Pointer?, selector: Pointer): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, argument: Pointer?): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, a: Pointer?, b: Pointer?, c: Pointer?): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, argument: Pointer?, number: Long): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, number: Double): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, flag: Int): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, size: NSPoint.ByValue): Pointer?
    }

    private val o: ObjC by lazy { Native.load("objc", ObjC::class.java) }

    private fun onMain(work: () -> Unit) {
        if (onMac) MacSharePicker.runOnMain(work)
    }

    private fun sel(name: String): Pointer = o.sel_registerName(name)
    private fun cls(name: String): Pointer? = o.objc_getClass(name)
    private fun send(receiver: Pointer?, selector: String): Pointer? = o.objc_msgSend(receiver, sel(selector))
    private fun send(receiver: Pointer?, selector: String, argument: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), argument)
    private fun app(): Pointer? = send(cls("NSApplication"), "sharedApplication")
    private fun count(menu: Pointer?): Int = Pointer.nativeValue(send(menu, "numberOfItems")).toInt()
    private fun item(menu: Pointer?, index: Int): Pointer? = send(menu, "itemAtIndex:", Pointer(index.toLong()))
    private fun action(entry: Pointer?): String? = send(entry, "action")?.let { o.sel_getName(it) }

    /** A `BOOL` answer is only the low byte of what comes back. */
    private fun flag(receiver: Pointer?, selector: String, argument: Pointer? = null): Boolean =
        Pointer.nativeValue(if (argument == null) send(receiver, selector) else send(receiver, selector, argument)) and 0xFF != 0L

    private fun text(string: Pointer?): String? = string?.let { send(it, "UTF8String") }?.getString(0, "UTF-8")

    private fun string(value: String): Pointer? {
        val bytes = value.encodeToByteArray()
        return send(cls("NSString"), "stringWithUTF8String:", Memory(bytes.size + 1L).apply { write(0, bytes, 0, bytes.size); setByte(bytes.size.toLong(), 0) })
    }

    /** The side of a picture in a menu, and of the menu bar icon, in points. */
    const val PICTURE_POINTS: Double = 18.0
    private const val VARIABLE_LENGTH = -1.0
    private const val IMAGE_LEFT = 2L

    /** Java's own items have tags below this. */
    private const val FIRST_TAG = 1_000_000L
}
