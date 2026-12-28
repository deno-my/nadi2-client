package com.nadi2.client.ui.pointask

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import java.awt.event.KeyEvent

/** What a key does while pointing. */
internal sealed interface PointKey {
    data object Close : PointKey

    data class ChangeBot(val step: Int) : PointKey

    /** Goes on to the question, which begins with [typed]. */
    data class Finish(val typed: String = "") : PointKey

    companion object {
        /** Null for a key that does nothing here. */
        fun of(event: KeyEvent): PointKey? = when {
            event.isControlDown || event.isMetaDown || event.isAltDown -> null
            event.id == KeyEvent.KEY_TYPED -> event.keyChar.takeUnless { it.isISOControl() || it == KeyEvent.CHAR_UNDEFINED }?.let { Finish(it.toString()) }
            event.id != KeyEvent.KEY_PRESSED -> null
            event.keyCode == KeyEvent.VK_ESCAPE -> Close
            event.keyCode == KeyEvent.VK_TAB -> ChangeBot(if (event.isShiftDown) -1 else 1)
            event.keyCode == KeyEvent.VK_ENTER -> Finish()
            else -> null
        }
    }
}

/** A press that moves this far is a drag, which picks nothing. */
private val DRAG = 6.dp

/** Tells [onClick] where the main button was clicked, and whether Shift was down. */
internal fun Modifier.onPick(onClick: (Offset, more: Boolean) -> Unit): Modifier = pointerInput(onClick) {
    awaitEachGesture {
        val down = awaitPointerEvent().takeIf { it.type == PointerEventType.Press && it.buttons.isPrimaryPressed } ?: return@awaitEachGesture
        val from = down.changes.first().position
        val more = down.keyboardModifiers.isShiftPressed
        var moved = false
        do {
            val event = awaitPointerEvent()
            moved = moved || (event.changes.first().position - from).getDistance() >= DRAG.toPx()
        } while (event.changes.any { it.pressed })
        if (!moved) onClick(from, more)
    }
}
