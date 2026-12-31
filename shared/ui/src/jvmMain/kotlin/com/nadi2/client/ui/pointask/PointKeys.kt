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

/** What a key does on the layer. */
internal sealed interface PointKey {
    data object Close : PointKey

    data class ChangeBot(val step: Int) : PointKey

    /** Goes on to the question. */
    data object Finish : PointKey

    data object Send : PointKey

    /** Taken, or it would write into the question. */
    data object Nothing : PointKey

    companion object {
        /** Null for a key that is for the question's field, which has the keyboard from the start. In the [box] Enter sends, and with Shift it starts a new line. */
        fun of(event: KeyEvent, box: Boolean): PointKey? = when {
            event.id != KeyEvent.KEY_PRESSED || event.isControlDown || event.isMetaDown || event.isAltDown -> null
            event.keyCode == KeyEvent.VK_ESCAPE -> Close
            event.keyCode == KeyEvent.VK_TAB -> if (box) Nothing else ChangeBot(if (event.isShiftDown) -1 else 1)
            event.keyCode == KeyEvent.VK_ENTER -> if (!box) Finish else if (event.isShiftDown) null else Send
            else -> null
        }
    }
}

/** What the Mac's keys A, Z, X, C and V, the arrows and the two that delete are called and numbered. */
private val EDITING_LETTERS = setOf("A", "Z", "X", "C", "V")
private val EDITING_CODES = setOf(0, 6, 7, 8, 9)
private val MOVING_CODES = setOf(123, 124, 125, 126, 51, 117)

/**
 * Whether the layer keeps these keys from the app. The question's field uses some with Command; any other would find
 * the app's own menus, and Command Q would quit it behind the app the person looks at.
 */
internal val KeyChord.keptFromApp: Boolean
    get() {
        val latin = name.singleOrNull() in 'A'..'Z'
        return command && code !in MOVING_CODES && if (latin) name !in EDITING_LETTERS else code !in EDITING_CODES
    }

/** Command W, which closes the panel it is pressed in. The app's own menu would close its window. */
internal val KeyChord.closesPanel: Boolean get() = command && !control && !option && !shift && name == "W"

/** A press that moves this far marks an area. */
private val DRAG = 6.dp

/** What the mouse does on the layer. Places are in pixels, and `more` is whether Shift was down at the press. */
internal class PointMouse(
    val click: (at: Offset, more: Boolean) -> Unit,
    /** The button is still down. */
    val drag: (from: Offset, to: Offset) -> Unit,
    /** The button was let go at the end of a drag. */
    val drop: (at: Offset, more: Boolean) -> Unit,
    /** A drag that ended in any other way, such as with a button that Compose let go of by itself. */
    val stop: () -> Unit,
)

/** Tells [mouse] what the main button does here. What something in front took, such as a button, is not for it. */
internal fun Modifier.onPick(mouse: PointMouse): Modifier = pointerInput(mouse) {
    awaitEachGesture {
        val down = awaitPointerEvent().takeIf { it.type == PointerEventType.Press && it.buttons.isPrimaryPressed && !it.changes.first().isConsumed } ?: return@awaitEachGesture
        val from = down.changes.first().position
        val more = down.keyboardModifiers.isShiftPressed
        var at = from
        var drags = false
        try {
            do {
                val event = awaitPointerEvent()
                // Compose lets go of the button itself when the layer goes away under it, and takes that at once.
                if (event.changes.first().isConsumed) return@awaitEachGesture
                at = event.changes.first().position
                drags = drags || (at - from).getDistance() >= DRAG.toPx()
                val held = event.changes.any { it.pressed }
                if (drags && held) mouse.drag(from, at)
            } while (held)
            if (drags) mouse.drop(at, more) else mouse.click(from, more)
            drags = false
        } finally {
            if (drags) mouse.stop()
        }
    }
}
