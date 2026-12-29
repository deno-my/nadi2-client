package com.nadi2.client.ui.pointask

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.CallbackThreadInitializer
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer

/**
 * Sees the events of the kinds in [mask] that come to this app, before Java and the menus do. [handler] answers the
 * event to pass it on, or null to have nothing in the app hear of it. All of it runs on AppKit's thread.
 */
internal class EventMonitor(private val mask: Long, private val handler: (event: Pointer?) -> Pointer?) {
    private var monitor: Pointer? = null

    /** Whether it sees them now. */
    val watches: Boolean get() = monitor != null

    fun watch(on: Boolean) {
        if (on && monitor == null) {
            monitor = send(send(cls("NSEvent"), "addLocalMonitorForEventsMatchingMask:handler:", Pointer(mask), block), "retain")
        } else if (!on) monitor?.let {
            send(cls("NSEvent"), "removeMonitor:", it)
            send(it, "release")
            monitor = null
        }
    }

    internal interface OnEvent : Callback {
        fun invoke(block: Pointer?, event: Pointer?): Pointer?
    }

    private val onEvent = object : OnEvent {
        override fun invoke(block: Pointer?, event: Pointer?): Pointer? = handler(event)
    }

    /** An Objective-C block (see `MacWebView.PictureBlock`) that lives as long as this. */
    private val block: Pointer by lazy {
        Native.setCallbackThreadInitializer(onEvent, CallbackThreadInitializer(true, false))
        Memory(BLOCK_BYTES).apply {
            setPointer(0, NativeLibrary.getInstance("System").getGlobalVariableAddress("_NSConcreteGlobalBlock"))
            setInt(8, GLOBAL_BLOCK)
            setInt(12, 0)
            setPointer(16, CallbackReference.getFunctionPointer(onEvent))
            setPointer(24, description)
        }
    }

    private val description = Memory(16).apply {
        setLong(0, 0)
        setLong(8, BLOCK_BYTES)
    }

    companion object {
        /** `NSEventMask`. */
        const val KEY_DOWN = 1L shl 10

        /** Every button of the mouse, pressed, moved while pressed and let go, and both ways of a key. */
        const val PRESSES = 1L shl 1 or (1L shl 2) or (1L shl 3) or (1L shl 4) or (1L shl 6) or (1L shl 7) or KEY_DOWN or (1L shl 11) or (1L shl 25) or (1L shl 26) or (1L shl 27)
        private const val BLOCK_BYTES = 32L

        /** `BLOCK_IS_GLOBAL`. */
        private const val GLOBAL_BLOCK = 1 shl 28
    }
}
