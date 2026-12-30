package com.nadi2.client.ui.components

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.toOffset
import androidx.lifecycle.Lifecycle
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.time.Clock

/**
 * The clock every working avatar reads, in milliseconds. It is the wall clock, so each copy of a
 * bot is at the same point of its motion. The screenshots stop it at a fixed moment.
 */
val LocalAvatarClock = staticCompositionLocalOf<() -> Long> { { Clock.System.now().toEpochMilliseconds() } }

/**
 * The mouse or pen over a row, for the avatars inside it. Set by [followedByAvatars] on the row
 * and handed to its avatars by [HoverFollow].
 */
@Stable
class HoverPointer {
    internal var row: LayoutCoordinates? = null

    /** Where the pointer is in [row], or null when it is not over it. */
    internal var position: Offset? by mutableStateOf(null)

    /** How far the pointer is from the middle of [avatar], in pixels. */
    internal fun from(avatar: LayoutCoordinates?): Offset? {
        val at = position ?: return null
        val row = row?.takeIf { it.isAttached } ?: return null
        if (avatar == null || !avatar.isAttached) return null
        return avatar.localPositionOf(row, at) - avatar.size.center.toOffset()
    }
}

internal val LocalHoverPointer = compositionLocalOf<HoverPointer?> { null }

/** Tells [pointer] where the mouse or pen is while it is over this element. Touch has no hover. */
fun Modifier.followedByAvatars(pointer: HoverPointer): Modifier =
    onPlaced { pointer.row = it }.pointerInput(pointer) {
        try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.first()
                    pointer.position = change.position.takeIf { event.type != PointerEventType.Exit && change.type != PointerType.Touch }
                }
            }
        } finally {
            pointer.position = null
        }
    }

/** Resting bots in [content] turn toward [pointer] on a computer. */
@Composable
fun HoverFollow(pointer: HoverPointer, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalHoverPointer provides pointer.takeIf { Nadi2Theme.isDesktop }, content = content)
}

/** How many frames a second a bot at work is drawn. */
internal const val AVATAR_FRAMES_PER_SECOND = 30

/**
 * How long after [nowMs] the next frame of the bots at work is due. The frames are at fixed points
 * of the clock, so all the bots change in the same one and the window is drawn once for them.
 */
internal fun untilAvatarFrame(nowMs: Long): Long {
    val next = (nowMs * AVATAR_FRAMES_PER_SECOND).floorDiv(1000L) + 1
    return (next * 1000 + AVATAR_FRAMES_PER_SECOND - 1).floorDiv(AVATAR_FRAMES_PER_SECOND.toLong()) - nowMs
}

/** An avatar smaller than this (in points) is too small to read as a face and does not turn. */
internal const val GAZE_MIN_SIZE: Float = 24f

/**
 * Calls [onFrame] with the time for each frame of what moves while a bot works, at
 * [AVATAR_FRAMES_PER_SECOND]. On a computer Compose draws the whole window for any frame that is
 * asked for, even one that changes nothing, so this waits between frames and does not skip some.
 */
internal suspend fun workingFrames(clock: () -> Long, onFrame: (Long) -> Unit): Nothing {
    while (true) {
        withInfiniteAnimationFrameMillis { onFrame(clock()) }
        delay(untilAvatarFrame(clock()))
    }
}

/** Runs [block] each time the window comes into view, and stops it when the window is hidden. */
internal suspend fun whileSeen(lifecycle: Lifecycle, block: suspend CoroutineScope.() -> Unit) {
    lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }.distinctUntilChanged().collectLatest { seen ->
        if (seen) coroutineScope(block)
    }
}
