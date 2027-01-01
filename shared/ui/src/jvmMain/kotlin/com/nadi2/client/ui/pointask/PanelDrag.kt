package com.nadi2.client.ui.pointask

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Has a window follow the pointer from [begin] until the button is up, by the pointer's place on the screens, as the one in
 * the window moves along with it. Only the beginning is a gesture of Compose, which drops a gesture without a word as soon as
 * the window comes to a screen of another scale. For the thread of [scope].
 */
internal class PanelDrag(
    private val scope: CoroutineScope,
    private val pointer: () -> ScreenPlace?,
    /** Whether the main mouse button is down. */
    private val held: () -> Boolean,
    private val place: () -> ScreenBox,
    private val move: (ScreenBox) -> Unit,
    /** It was let go there, with the pointer at the second. */
    private val drop: (ScreenBox, ScreenPlace) -> Unit,
) {
    private class Drag(val from: ScreenPlace, val box: ScreenBox) {
        var at = from
        val place get() = box.copy(x = box.x + (at.x - from.x).roundToInt(), y = box.y + (at.y - from.y).roundToInt())
    }

    private var drag: Drag? = null
    private var following: Job? = null

    /** The person has hold of it. */
    val active: Boolean get() = drag != null

    fun begin() {
        end()
        val now = Drag(pointer() ?: return, place()).also { drag = it }
        following = scope.launch {
            while (held()) {
                follow(now)
                delay(FOLLOW_MILLIS)
            }
            end()
        }
    }

    /** Let go, as far as it is not known yet. */
    fun end() {
        val last = drag ?: return
        following?.cancel()
        follow(last)
        drag = null
        drop(last.place, last.at)
    }

    private fun follow(drag: Drag) {
        val now = pointer() ?: return
        if (now == drag.at) return
        drag.at = now
        move(drag.place)
    }

    private companion object {
        /** A little more often than most screens draw. */
        const val FOLLOW_MILLIS = 8L
    }
}

/** What the person takes hold of to move the window of [drag]. */
internal fun Modifier.drags(drag: PanelDrag) = pointerInput(drag) {
    detectDragGestures(onDragStart = { drag.begin() }, onDragEnd = drag::end, onDragCancel = drag::end) { change, _ -> change.consume() }
}
