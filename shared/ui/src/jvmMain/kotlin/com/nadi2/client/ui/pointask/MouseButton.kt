package com.nadi2.client.ui.pointask

import com.sun.jna.Library
import com.sun.jna.Native

/** The main mouse button as macOS has it now, whichever window heard of it. Java asks the same for its own events. */
internal object MouseButton {
    private val graphics by lazy { Native.load("CoreGraphics", Graphics::class.java) }

    /** Also when it cannot be known, so that nothing ends by mistake. */
    fun isDown(): Boolean = runCatching { graphics.CGEventSourceButtonState(ANY_SOURCE, MAIN).toInt() != 0 }.getOrDefault(true)

    @Suppress("FunctionName")
    private interface Graphics : Library {
        fun CGEventSourceButtonState(source: Int, button: Int): Byte
    }

    /** `kCGEventSourceStateCombinedSessionState`: Screen Sharing counts too. */
    private const val ANY_SOURCE = 0
    private const val MAIN = 0
}
