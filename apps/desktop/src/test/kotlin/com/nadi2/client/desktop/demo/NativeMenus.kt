package com.nadi2.client.desktop.demo

import com.sun.jna.Callback
import com.sun.jna.CallbackThreadInitializer
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.Structure

/** Reads and works the demo's native menus from inside, as nothing outside may without the person's permission. */
internal object NativeMenus {
    /** Every menu as text: a line for each item, indented under its menu, then the menu bar icon's. */
    fun describe(done: (String) -> Unit) = onMain {
        val text = StringBuilder()
        fun add(menu: Pointer?, depth: Int) {
            for (index in 0 until count(menu)) {
                val entry = item(menu, index)
                val key = text(send(entry, "keyEquivalent")).orEmpty()
                text.append("  ".repeat(depth)).append(if (flag(entry, "isSeparatorItem")) "---" else text(send(entry, "title")))
                if (key.isNotEmpty()) text.append("  [").append(Pointer.nativeValue(send(entry, "keyEquivalentModifierMask")) shr 17).append(' ').append(key).append(']')
                if (!flag(entry, "isEnabled")) text.append("  (off)")
                if (send(entry, "image") != null) text.append("  (picture)")
                send(entry, "badge")?.let { text.append("  ").append(text(send(it, "stringValue"))) }
                text.append('\n')
                add(send(entry, "submenu"), depth + 1)
            }
        }
        add(send(app(), "mainMenu"), 0)
        text.append("Menu bar icon: \"").append(text(send(send(statusItem(), "button"), "title"))).append("\"\n")
        add(send(statusItem(), "menu"), 1)
        done(text.toString())
    }

    /** Chooses the item at [path], the titles from the menu bar down; one title alone is of the menu bar icon's menu. */
    fun choose(path: List<String>, done: (Boolean) -> Unit) = onMain {
        var menu = if (path.size == 1) send(statusItem(), "menu") else send(app(), "mainMenu")
        fun find(title: String) = (0 until count(menu)).firstOrNull { text(send(item(menu, it), "title")) == title }
        for (title in path.dropLast(1)) menu = find(title)?.let { send(item(menu, it), "submenu") }
        val index = find(path.last())
        if (index != null) send(menu, "performActionForItemAtIndex:", index.toLong())
        done(index != null)
    }

    /** Presses a key of the keyboard as macOS hands it to the app: its letter, its key code and the modifiers' flags. */
    fun press(letter: String, code: Int, modifiers: Long) = onMain {
        for (kind in listOf(KEY_DOWN, KEY_UP)) {
            val event = send(
                cls("NSEvent"), "keyEventWithType:location:modifierFlags:timestamp:windowNumber:context:characters:charactersIgnoringModifiers:isARepeat:keyCode:",
                kind, Point(), modifiers, 0.0, Pointer.nativeValue(send(send(app(), "keyWindow"), "windowNumber")), null, string(letter), string(letter), 0, code,
            )
            // Through the queue, so that it is the current event while the app looks at it, as a real one is.
            send(app(), "postEvent:atStart:", event, 0)
        }
    }

    @Structure.FieldOrder("x", "y")
    class Point : Structure(), Structure.ByValue {
        @JvmField var x = 0.0
        @JvmField var y = 0.0
    }

    private val objc by lazy { NativeLibrary.getInstance("objc") }
    private val waiting = java.util.Collections.synchronizedSet(HashSet<Work>())
    private val mainThread = CallbackThreadInitializer(true, false)

    private interface Work : Callback {
        fun invoke(context: Pointer?)
    }

    private fun onMain(work: () -> Unit) {
        val system = NativeLibrary.getInstance("System")
        val task = object : Work {
            override fun invoke(context: Pointer?) {
                runCatching(work).onFailure { println("Menus: $it") }
                waiting -= this
            }
        }
        Native.setCallbackThreadInitializer(task, mainThread)
        waiting += task
        system.getFunction("dispatch_async_f").invokeVoid(arrayOf(system.getGlobalVariableAddress("_dispatch_main_q"), null, task))
    }

    private fun send(receiver: Pointer?, selector: String, vararg arguments: Any?): Pointer? =
        objc.getFunction("objc_msgSend").invokePointer(arrayOf(receiver, objc.getFunction("sel_registerName").invokePointer(arrayOf(selector)), *arguments))

    private fun cls(name: String) = objc.getFunction("objc_getClass").invokePointer(arrayOf(name))
    private fun app() = send(cls("NSApplication"), "sharedApplication")
    private fun count(menu: Pointer?) = Pointer.nativeValue(send(menu, "numberOfItems")).toInt()
    private fun item(menu: Pointer?, index: Int) = send(menu, "itemAtIndex:", index.toLong())
    private fun flag(receiver: Pointer?, selector: String) = Pointer.nativeValue(send(receiver, selector)) and 0xFF != 0L
    private fun text(string: Pointer?) = string?.let { send(it, "UTF8String") }?.getString(0, "UTF-8")
    private fun string(value: String) = send(cls("NSString"), "stringWithUTF8String:", Memory(value.length * 4L + 1).apply { setString(0, value, "UTF-8") })

    /** Kept by the app under test, where only its own code can reach it. */
    private fun statusItem(): Pointer? = Class.forName("com.nadi2.client.ui.menu.MacMenus").let { type ->
        type.getDeclaredField("status").apply { isAccessible = true }.get(type.getField("INSTANCE").get(null)) as Pointer?
    }

    private const val KEY_DOWN = 10L
    private const val KEY_UP = 11L
}
