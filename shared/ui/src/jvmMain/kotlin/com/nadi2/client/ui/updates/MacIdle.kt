package com.nadi2.client.ui.updates

import com.sun.jna.Library
import com.sun.jna.Native
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** How long nobody has used the keyboard, the mouse or the trackpad of this Mac. */
object MacIdle {
    @Suppress("FunctionName")
    private interface CoreGraphics : Library {
        fun CGEventSourceSecondsSinceLastEventType(source: Int, type: Int): Double
    }

    private val graphics by lazy { runCatching { Native.load("CoreGraphics", CoreGraphics::class.java) }.getOrNull() }

    /** `kCGEventSourceStateCombinedSessionState` and `kCGAnyInputEventType`. Zero, so in use, when macOS does not say. */
    fun time(): Duration = runCatching { graphics?.CGEventSourceSecondsSinceLastEventType(0, -1)?.takeIf { it.isFinite() && it > 0 }?.seconds }.getOrNull() ?: Duration.ZERO
}
