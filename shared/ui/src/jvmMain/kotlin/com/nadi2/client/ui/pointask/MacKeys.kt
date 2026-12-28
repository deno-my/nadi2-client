package com.nadi2.client.ui.pointask

import com.nadi2.client.ui.files.MacSharePicker
import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.CallbackThreadInitializer
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.PointerByReference

/** What the shortcut needs of macOS. What it is given is called on another thread. */
internal interface MacKeys {
    /** Has [chord] call [pressed] from every app, in place of the one before. [taken] hears whether macOS took it, which it also does when another app has the same one. */
    fun register(chord: KeyChord, pressed: () -> Unit, taken: (Boolean) -> Unit)

    fun unregister()

    /** Gives the keys pressed in this app to [key] and to nothing else, until it is null. */
    fun listen(key: ((KeyChord) -> Unit)?)
}

/** Keeps keys from the app while something of it, over other apps, has the keyboard. */
internal interface KeyGuard {
    /** The keys [kept] says yes to do nothing in this app, until it is null. */
    fun keep(kept: ((KeyChord) -> Boolean)?)
}

/** Shortcuts through Carbon's `RegisterEventHotKey`, which needs no permission. All of it runs on AppKit's thread. */
internal object CarbonKeys : MacKeys, KeyGuard {
    // Main thread only.
    private var registered: Pointer? = null
    private var monitor: Pointer? = null

    @Volatile
    private var pressed: () -> Unit = {}

    @Volatile
    private var heard: ((KeyChord) -> Unit)? = null

    @Volatile
    private var kept: ((KeyChord) -> Boolean)? = null

    override fun register(chord: KeyChord, pressed: () -> Unit, taken: (Boolean) -> Unit) {
        val queued = MacSharePicker.runOnMain {
            letGo()
            this.pressed = pressed
            taken(runCatching { handling && registerOnMain(chord) }.getOrDefault(false))
        }
        if (!queued) taken(false)
    }

    override fun unregister() {
        MacSharePicker.runOnMain(::letGo)
    }

    override fun listen(key: ((KeyChord) -> Unit)?) {
        heard = key
        watch()
    }

    override fun keep(kept: ((KeyChord) -> Boolean)?) {
        this.kept = kept
        watch()
    }

    /** Sees the keys pressed in this app, before its menus, while somebody wants them. */
    private fun watch() {
        MacSharePicker.runOnMain {
            val wanted = heard != null || kept != null
            if (wanted && monitor == null) {
                monitor = send(send(cls("NSEvent"), "addLocalMonitorForEventsMatchingMask:handler:", Pointer(KEY_DOWN_MASK), block), "retain")
            } else if (!wanted) monitor?.let {
                send(cls("NSEvent"), "removeMonitor:", it)
                send(it, "release")
                monitor = null
            }
        }
    }

    private fun registerOnMain(chord: KeyChord): Boolean {
        val held = (if (chord.command) 0x100 else 0) or (if (chord.shift) 0x200 else 0) or (if (chord.option) 0x800 else 0) or (if (chord.control) 0x1000 else 0)
        val made = PointerByReference()
        val status = carbon.RegisterEventHotKey(chord.code, held, HotKeyId.ByValue(SIGNATURE, 1), carbon.GetEventDispatcherTarget(), 0, made)
        registered = made.value.takeIf { status == 0 }
        return registered != null
    }

    private fun letGo() {
        registered?.let(carbon::UnregisterEventHotKey)
        registered = null
    }

    /** Whether macOS tells [onHotKey] of the shortcut, which it is asked once. */
    private val handling: Boolean by lazy {
        Native.setCallbackThreadInitializer(onHotKey, mainThread)
        val kind = Memory(8).apply {
            setInt(0, KEYBOARD_CLASS)
            setInt(4, HOT_KEY_PRESSED)
        }
        carbon.InstallEventHandler(carbon.GetEventDispatcherTarget(), onHotKey, 1, kind, null, null) == 0
    }

    private val mainThread = CallbackThreadInitializer(true, false)

    private val onHotKey = object : HotKeyHandler {
        override fun invoke(next: Pointer?, event: Pointer?, data: Pointer?): Int {
            // One that was let go of may still have been on its way.
            if (registered != null) runCatching { pressed() }
            return 0
        }
    }

    private val onKeyDown = object : KeyDown {
        override fun invoke(block: Pointer?, event: Pointer?): Pointer? {
            val chord = runCatching { chord(event) }.getOrNull() ?: return event
            val key = heard ?: return event.takeUnless { kept?.invoke(chord) == true }
            runCatching { key(chord) }
            return null
        }
    }

    private fun chord(event: Pointer?): KeyChord {
        val held = Pointer.nativeValue(send(event, "modifierFlags"))
        val code = (Pointer.nativeValue(send(event, "keyCode")) and 0xFFFF).toInt()
        val typed = send(send(event, "charactersByApplyingModifiers:", null), "UTF8String")?.getString(0, "UTF-8").orEmpty()
        return KeyChord(
            code, NAMES[code] ?: typed.trim().uppercase().ifEmpty { "#$code" },
            control = held and (1L shl 18) != 0L, option = held and (1L shl 19) != 0L, shift = held and (1L shl 17) != 0L, command = held and (1L shl 20) != 0L,
        )
    }

    /** The keys that type nothing one can see. */
    private val NAMES = mapOf(
        36 to "Return", 48 to "Tab", 49 to "Space", 51 to "Delete", 53 to "Esc", 76 to "Enter", 117 to "Forward Delete",
        115 to "Home", 119 to "End", 116 to "Page Up", 121 to "Page Down", 123 to "\u2190", 124 to "\u2192", 125 to "\u2193", 126 to "\u2191",
        122 to "F1", 120 to "F2", 99 to "F3", 118 to "F4", 96 to "F5", 97 to "F6", 98 to "F7", 100 to "F8", 101 to "F9", 109 to "F10",
        103 to "F11", 111 to "F12", 105 to "F13", 107 to "F14", 113 to "F15", 106 to "F16", 64 to "F17", 79 to "F18", 80 to "F19", 90 to "F20",
    )

    /** An Objective-C block (see `MacWebView.PictureBlock`) that lives as long as the app. */
    private val block: Pointer by lazy {
        Native.setCallbackThreadInitializer(onKeyDown, mainThread)
        Memory(BLOCK_BYTES).apply {
            setPointer(0, NativeLibrary.getInstance("System").getGlobalVariableAddress("_NSConcreteGlobalBlock"))
            setInt(8, GLOBAL_BLOCK)
            setInt(12, 0)
            setPointer(16, CallbackReference.getFunctionPointer(onKeyDown))
            setPointer(24, description)
        }
    }

    private val description = Memory(16).apply {
        setLong(0, 0)
        setLong(8, BLOCK_BYTES)
    }

    private val carbon by lazy { Native.load("Carbon", Carbon::class.java) }

    @Suppress("FunctionName")
    private interface Carbon : Library {
        fun GetEventDispatcherTarget(): Pointer
        fun InstallEventHandler(target: Pointer, handler: HotKeyHandler, count: Long, kinds: Pointer, data: Pointer?, installed: Pointer?): Int
        fun RegisterEventHotKey(code: Int, modifiers: Int, id: HotKeyId.ByValue, target: Pointer, options: Int, made: PointerByReference): Int
        fun UnregisterEventHotKey(hotKey: Pointer): Int
    }

    internal interface HotKeyHandler : Callback {
        fun invoke(next: Pointer?, event: Pointer?, data: Pointer?): Int
    }

    internal interface KeyDown : Callback {
        fun invoke(block: Pointer?, event: Pointer?): Pointer?
    }

    /** `EventHotKeyID`. */
    @Structure.FieldOrder("signature", "id")
    internal open class HotKeyId(@JvmField var signature: Int = 0, @JvmField var id: Int = 0) : Structure() {
        class ByValue(signature: Int = 0, id: Int = 0) : HotKeyId(signature, id), Structure.ByValue
    }

    /** `keyb` and `nadi`. */
    private const val KEYBOARD_CLASS = 0x6b657962
    private const val SIGNATURE = 0x6e616469
    private const val HOT_KEY_PRESSED = 5
    private const val KEY_DOWN_MASK = 1L shl 10
    private const val BLOCK_BYTES = 32L

    /** `BLOCK_IS_GLOBAL`. */
    private const val GLOBAL_BLOCK = 1 shl 28
}
