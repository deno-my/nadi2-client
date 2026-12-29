package com.nadi2.client.ui.pointask

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference

/**
 * One of the programs that Apple signs as a part of macOS, known by its signing [identifier]. A name or a path says
 * nothing about who made a program, so neither is looked at.
 */
internal class AppleProgram(private val identifier: String) {
    /**
     * Whether [processId] runs it now, by the signature that macOS holds for that running process. False also when that
     * cannot be told. Nothing is remembered, as the number may be another process's by the next time. It takes about 2 ms.
     */
    fun isRunningAs(processId: Long): Boolean = processId in 1..Int.MAX_VALUE && runCatching {
        val wanted = requirement ?: return false
        val code = codeOf(processId.toInt()) ?: return false
        try {
            security.SecCodeCheckValidity(code, NO_NETWORK, wanted) == 0
        } finally {
            foundation.CFRelease(code)
        }
    }.getOrDefault(false)

    /** Kept for as long as the app runs. `anchor apple` is only met by macOS's own programs, not by those of developers. */
    private val requirement: Pointer? by lazy {
        val text = foundation.CFStringCreateWithCString(null, "anchor apple and identifier \"$identifier\"", UTF_8) ?: return@lazy null
        val made = PointerByReference()
        val status = security.SecRequirementCreateWithString(text, 0, made)
        foundation.CFRelease(text)
        made.value.takeIf { status == 0 }
    }

    private fun codeOf(processId: Int): Pointer? {
        val number = foundation.CFNumberCreate(null, INT_32, IntByReference(processId)) ?: return null
        val which = foundation.CFDictionaryCreate(null, arrayOf(byProcess), arrayOf(number), 1, keyCalls, valueCalls)
        foundation.CFRelease(number)
        if (which == null) return null
        val code = PointerByReference()
        val status = security.SecCodeCopyGuestWithAttributes(null, which, 0, code)
        foundation.CFRelease(which)
        return code.value.takeIf { status == 0 }
    }

    @Suppress("FunctionName")
    private interface Security : Library {
        fun SecRequirementCreateWithString(text: Pointer, flags: Int, requirement: PointerByReference): Int
        fun SecCodeCopyGuestWithAttributes(host: Pointer?, attributes: Pointer, flags: Int, guest: PointerByReference): Int
        fun SecCodeCheckValidity(code: Pointer, flags: Int, requirement: Pointer): Int
    }

    @Suppress("FunctionName")
    private interface Foundation : Library {
        fun CFStringCreateWithCString(allocator: Pointer?, text: String, encoding: Int): Pointer?
        fun CFNumberCreate(allocator: Pointer?, type: Long, value: IntByReference): Pointer?
        fun CFDictionaryCreate(allocator: Pointer?, keys: Array<Pointer>, values: Array<Pointer>, count: Long, keyCalls: Pointer, valueCalls: Pointer): Pointer?
        fun CFRelease(of: Pointer)
    }

    private companion object {
        val security: Security by lazy { Native.load("Security", Security::class.java) }
        val foundation: Foundation by lazy { Native.load("CoreFoundation", Foundation::class.java) }
        val byProcess: Pointer by lazy { NativeLibrary.getInstance("Security").getGlobalVariableAddress("kSecGuestAttributePid").getPointer(0) }
        val keyCalls: Pointer by lazy { NativeLibrary.getInstance("CoreFoundation").getGlobalVariableAddress("kCFTypeDictionaryKeyCallBacks") }
        val valueCalls: Pointer by lazy { NativeLibrary.getInstance("CoreFoundation").getGlobalVariableAddress("kCFTypeDictionaryValueCallBacks") }

        /** `kSecCSNoNetworkAccess`. */
        const val NO_NETWORK = 1 shl 29

        /** `kCFStringEncodingUTF8`. */
        const val UTF_8 = 0x08000100

        /** `kCFNumberSInt32Type`. */
        const val INT_32 = 3L
    }
}
