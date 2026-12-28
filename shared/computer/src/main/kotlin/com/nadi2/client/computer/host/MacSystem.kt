package com.nadi2.client.computer.host

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer

/**
 * What macOS lets this app do with the screen. The person decides it in System Settings, and macOS counts the
 * helper this app starts as the app itself.
 */
interface MacPermissions {
    fun screenRecording(): Boolean
    fun accessibility(): Boolean

    /** Has macOS ask the person, where it still does, and lists the app in System Settings. */
    fun askScreenRecording()
    fun askAccessibility()

    /** Whether the screen is locked, so that nothing on it can be seen or used. */
    fun screenLocked(): Boolean
}

/** The system's own answers. Looking at one shows nothing and captures nothing. */
object MacSystem : MacPermissions {
    @Suppress("FunctionName", "ktlint:standard:function-naming")
    private interface CoreGraphics : Library {
        fun CGPreflightScreenCaptureAccess(): Boolean
        fun CGRequestScreenCaptureAccess(): Boolean
        fun CGSessionCopyCurrentDictionary(): Pointer?
    }

    @Suppress("FunctionName", "ktlint:standard:function-naming")
    private interface ApplicationServices : Library {
        fun AXIsProcessTrusted(): Boolean
        fun AXIsProcessTrustedWithOptions(options: Pointer?): Boolean
    }

    @Suppress("FunctionName", "ktlint:standard:function-naming")
    private interface CoreFoundation : Library {
        fun CFStringCreateWithCString(allocator: Pointer?, text: String, encoding: Int): Pointer
        fun CFDictionaryCreate(allocator: Pointer?, keys: Array<Pointer>, values: Array<Pointer>, count: Long, keyCalls: Pointer?, valueCalls: Pointer?): Pointer
        fun CFDictionaryGetValue(dictionary: Pointer, key: Pointer): Pointer?
        fun CFBooleanGetValue(value: Pointer): Boolean
        fun CFRelease(thing: Pointer)
    }

    private val graphics by lazy { Native.load("CoreGraphics", CoreGraphics::class.java) }
    private val services by lazy { Native.load("ApplicationServices", ApplicationServices::class.java) }
    private val foundation by lazy { Native.load("CoreFoundation", CoreFoundation::class.java) }

    override fun screenRecording() = graphics.CGPreflightScreenCaptureAccess()

    override fun accessibility() = services.AXIsProcessTrusted()

    override fun askScreenRecording() {
        graphics.CGRequestScreenCaptureAccess()
    }

    override fun askAccessibility() {
        val library = NativeLibrary.getInstance("CoreFoundation")
        val yes = library.getGlobalVariableAddress("kCFBooleanTrue").getPointer(0)
        withText("AXTrustedCheckOptionPrompt") { prompt ->
            val options = foundation.CFDictionaryCreate(
                null,
                arrayOf(prompt),
                arrayOf(yes),
                1,
                library.getGlobalVariableAddress("kCFTypeDictionaryKeyCallBacks"),
                library.getGlobalVariableAddress("kCFTypeDictionaryValueCallBacks"),
            )
            services.AXIsProcessTrustedWithOptions(options)
            foundation.CFRelease(options)
        }
    }

    override fun screenLocked(): Boolean {
        val session = graphics.CGSessionCopyCurrentDictionary() ?: return false
        return try {
            withText("CGSSessionScreenIsLocked") { foundation.CFDictionaryGetValue(session, it) }?.let(foundation::CFBooleanGetValue) ?: false
        } finally {
            foundation.CFRelease(session)
        }
    }

    private const val UTF8 = 0x08000100

    private fun <T> withText(text: String, use: (Pointer) -> T): T {
        val made = foundation.CFStringCreateWithCString(null, text, UTF8)
        return try {
            use(made)
        } finally {
            foundation.CFRelease(made)
        }
    }
}
