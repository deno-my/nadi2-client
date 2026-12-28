package com.nadi2.client.ui

import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.input.pointer.PointerEvent
import java.awt.event.MouseWheelEvent
import kotlin.math.sign

internal actual fun PointerEvent.scrollDevice(): ScrollDevice {
    val event = awtEventOrNull as? MouseWheelEvent
    return when {
        !onMac || event == null -> ScrollDevice.OTHER
        isTrackpad(event.wheelRotation, event.preciseWheelRotation) -> ScrollDevice.TRACKPAD
        else -> ScrollDevice.MAC
    }
}

/**
 * Whether only a trackpad's event has these: how far it turned in whole notches, and exactly. Java
 * rounds each turn of a mouse wheel by itself, and to one notch at least. The small ones of a
 * trackpad it adds up, so that most are none and some are of more than their own.
 */
internal fun isTrackpad(notches: Int, exact: Double): Boolean {
    if (exact == 0.0) return false
    // Java rounds before it turns the direction around.
    val rounded = -Math.round(-exact).toInt()
    val wheel = if (rounded == 0) sign(exact).toInt() else rounded
    return notches != wheel
}
