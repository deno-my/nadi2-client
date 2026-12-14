package com.nadi2.client.ui.files

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Pinches on a computer's trackpad, which Compose does not report: the window tells them here and
 * the picture viewer zooms by them.
 */
class TrackpadPinch {
    internal val factors = MutableSharedFlow<Float>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** One step of a pinch: the picture becomes [factor] times as large. */
    fun zoomBy(factor: Float) {
        factors.tryEmit(factor)
    }
}

/** The window's [TrackpadPinch]; null where fingers on the screen do the pinching. */
val LocalTrackpadPinch = staticCompositionLocalOf<TrackpadPinch?> { null }
