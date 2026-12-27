package com.nadi2.client.ui.files

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Letting go of a picture this far from its place closes the viewer. */
internal val CloseDistance = 120.dp

/** A flick faster than this, in points a second, decides by its direction whatever the distance. */
internal val CloseFlick = 800.dp

/** The controls are gone once the picture is this far from its place. */
private val ControlsFade = 240.dp

/** The black is gone once the picture has moved over this part of the window's height. */
private const val BLACK_FADE = 0.6f

private const val LEAVE_MILLIS = 200

/** How far a mouse may move between press and release and still click. */
private val ClickWobble = 4.dp

/** Whether the viewer closes as the finger lifts, the picture being [moved] from its place, down or, below zero, up. */
internal fun closesOnRelease(moved: Dp, velocity: Dp): Boolean {
    val outwards = velocity * sign(moved.value)
    return when {
        outwards > CloseFlick -> true
        outwards < -CloseFlick -> false
        else -> abs(moved.value) >= CloseDistance.value
    }
}

/** A phone's swipe up or down that closes the viewer: how far the picture is from its place, and what has faded for it. */
@Stable
internal class ViewerSwipe(private val scope: CoroutineScope) {
    /** In pixels, down or, below zero, up. */
    var offset by mutableFloatStateOf(0f)
        private set

    /** With Reduce Motion the picture follows the finger, and is back or gone at once when it lifts. */
    var still = false

    /** The picture is on its way out, and nothing stops it. */
    var leaving = false
        private set
    private var motion: Job? = null

    /** How much of the black shows in a window [height] pixels high. */
    fun black(height: Float): Float = if (height <= 0f) 1f else (1f - abs(offset) / (height * BLACK_FADE)).coerceIn(0f, 1f)

    /** How much of the controls shows. */
    fun controls(density: Density): Float = (1f - abs(offset) / with(density) { ControlsFade.toPx() }).coerceIn(0f, 1f)

    /** The finger takes the picture, also on its way back. */
    fun take() {
        motion?.cancel()
    }

    fun move(by: Float) {
        offset += by
    }

    fun back(velocity: Float) {
        motion?.cancel()
        if (still) {
            offset = 0f
            return
        }
        motion = scope.launch {
            animate(offset, 0f, velocity, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, visibilityThreshold = 0.5f)) { value, _ -> offset = value }
        }
    }

    /** Moves the picture out of a window [height] pixels high, then calls [onClose]. */
    fun leave(height: Float, onClose: () -> Unit) {
        motion?.cancel()
        leaving = true
        if (still) return onClose()
        motion = scope.launch {
            animate(offset, sign(offset) * height, animationSpec = tween(LEAVE_MILLIS)) { value, _ -> offset = value }
            onClose()
        }
    }
}

/**
 * Closes the viewer with a swipe up or down that starts while [ready]. The way a finger goes is
 * settled once, as it passes the touch slop: mostly up or down is this swipe, and then nothing else
 * moves until every finger is lifted; anything else is left alone. A second finger ends the swipe,
 * and the picture goes back. It goes over the picture's own gestures, which see each touch first,
 * and under the pager, which then does not see a touch taken here.
 */
internal fun Modifier.swipesClosed(swipe: ViewerSwipe, ready: () -> Boolean, onClose: () -> Unit): Modifier = pointerInput(swipe) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!swipe.leaving) {
            if (!ready()) return@awaitEachGesture
            val velocity = VelocityTracker()
            velocity.addPointerInputChange(down)
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (event.changes.size > 1 || !change.pressed || change.isConsumed) return@awaitEachGesture
                velocity.addPointerInputChange(change)
                val moved = change.position - down.position
                if (moved.getDistance() <= viewConfiguration.touchSlop) continue
                if (abs(moved.y) <= abs(moved.x)) return@awaitEachGesture
                change.consume()
                break
            }
            swipe.take()
            var speed = 0f
            var closes = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id }
                    // A touch the system takes away comes as a release that is used up already.
                    if (change == null || event.changes.size > 1 || !change.pressed && change.isConsumed) break
                    velocity.addPointerInputChange(change)
                    swipe.move(change.positionChange().y)
                    change.consume()
                    if (!change.pressed) {
                        speed = velocity.calculateVelocity().y
                        closes = closesOnRelease(swipe.offset.toDp(), speed.toDp())
                        break
                    }
                }
            } finally {
                // Also when the picture goes away under the finger.
                if (closes) swipe.leave(size.height.toFloat(), onClose) else swipe.back(speed)
            }
        }
        // What is left of the touch moves nothing else, such as the pager.
        while (currentEvent.changes.any { it.pressed }) {
            currentEvent.changes.forEach { it.consume() }
            awaitPointerEvent()
        }
    }
}

/**
 * Closes the viewer at once with a click of the main button on a place that is [empty]. A press that
 * moves away is a drag and closes nothing. What is drawn on top, such as a button, takes its own presses.
 */
internal fun Modifier.clicksClosed(empty: (Offset) -> Boolean, onClose: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        val main = currentEvent.buttons.isPrimaryPressed || currentEvent.changes.none { it.type == PointerType.Mouse }
        if (!main || !empty(down.position)) return@awaitEachGesture
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.singleOrNull() ?: return@awaitEachGesture
            if (change.isConsumed || (change.position - down.position).getDistance() > ClickWobble.toPx()) return@awaitEachGesture
            if (change.pressed) continue
            change.consume()
            if (empty(change.position)) onClose()
            return@awaitEachGesture
        }
    }
}

/** Keeps presses between and around the controls in here from reaching the empty space under them. */
internal fun Modifier.keepsPresses(): Modifier = pointerInput(Unit) {}
