package com.nadi2.client.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/*
 * The two sideways swipes of a phone's chat. To the right, one message follows the finger and a
 * reply arrow shows beside it; let go past the threshold, it is quoted. To the left, all messages
 * move together and show their times. The web app has the first, with the same distances, and a
 * Mac has it for two fingers on the trackpad, see [TrackpadSwipe].
 */

/** How far a finger goes before letting go replies. Near the right edge it takes less. */
internal val REPLY_DISTANCE = 56.dp
private val REPLY_DISTANCE_MIN = 24.dp

/** How far the message can be pulled, slower and slower past the threshold. */
internal val REPLY_MAX = 84.dp

/** The left edge belongs to going back, see [PhonePages]. */
private val EDGE = 32.dp

/** The room the times take. */
private val TIMES_WIDTH = 76.dp

private val ARROW_SIZE = 20.dp
private val ARROW_GAP = 12.dp

internal const val REPLY_ARROW_TAG = "reply-arrow"
internal const val MESSAGE_TIME_TAG = "message-time"

/** How far the chat's messages are swiped, in pixels. */
@Stable
internal class ChatSwipe(private val scope: CoroutineScope) {
    /** The row being pulled to the right. */
    var row by mutableStateOf<String?>(null)
        private set
    var reply by mutableFloatStateOf(0f)
        private set

    /** From 0 to 1, where letting go replies. */
    var progress by mutableFloatStateOf(0f)
        private set
    var times by mutableFloatStateOf(0f)
        private set
    val showsTimes by derivedStateOf { times > 0f }
    var still = false
    private var back: Job? = null

    /** Moves [key] by [moved] of the [threshold], both in pixels. */
    fun pull(key: String, moved: Float, threshold: Float, max: Float) {
        back?.cancel()
        times = 0f
        row = key
        progress = (moved / threshold).coerceIn(0f, 1f)
        reply = if (moved <= threshold) moved.coerceAtLeast(0f) else (threshold + (moved - threshold) * 0.25f).coerceAtMost(max)
    }

    fun showTimes(moved: Float, width: Float) {
        back?.cancel()
        row = null
        reply = 0f
        times = moved.coerceIn(0f, width)
    }

    /** Everything springs back to its place. */
    fun release() {
        back?.cancel()
        back = scope.launch {
            val fromReply = reply
            val fromTimes = times
            val fromProgress = progress
            if (!still) {
                animate(1f, 0f, animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, visibilityThreshold = 0.002f)) { left, _ ->
                    reply = fromReply * left
                    times = fromTimes * left
                    progress = fromProgress * left
                }
            }
            reply = 0f
            times = 0f
            progress = 0f
            row = null
        }
    }
}

@Composable
internal fun rememberChatSwipe(): ChatSwipe {
    val scope = rememberCoroutineScope()
    return remember { ChatSwipe(scope) }.also { it.still = LocalReduceMotion.current }
}

/** What a finger that moved by ([dx], [dy]) from its place [x] is doing. */
internal enum class SwipeIntent { UNDECIDED, REPLY, TIMES, NONE }

/** A drag that is not clearly sideways is a scroll, and stays one. */
internal fun swipeIntent(dx: Float, dy: Float, x: Float, slop: Float, edge: Float): SwipeIntent = when {
    abs(dy) > slop && abs(dy) * 1.5f > abs(dx) -> SwipeIntent.NONE
    abs(dx) <= slop -> SwipeIntent.UNDECIDED
    abs(dy) * 1.5f > abs(dx) -> SwipeIntent.UNDECIDED
    dx < 0 -> SwipeIntent.TIMES
    x <= edge -> SwipeIntent.NONE
    else -> SwipeIntent.REPLY
}

/** The key of the row at [y] of the list, which is laid out from the bottom. */
private fun LazyListState.rowAt(y: Float): String? {
    val info = layoutInfo
    val fromBottom = info.viewportSize.height - y + info.viewportStartOffset
    return info.visibleItemsInfo.firstOrNull { fromBottom >= it.offset && fromBottom < it.offset + it.size }?.key as? String
}

/**
 * Takes the sideways swipes on the list [state] shows. A scroll, a code block or a table that
 * moves sideways and the swipe back from the left edge all come first; once a swipe has begun,
 * nothing under the finger acts on it. [replyTo] gives what replying to a row does, or null.
 */
@Composable
internal fun Modifier.chatSwipes(swipe: ChatSwipe, state: LazyListState, replyTo: (key: String) -> (() -> Unit)?): Modifier {
    val haptics = LocalHaptics.current
    val latest by rememberUpdatedState(replyTo)
    return pointerInput(swipe, state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val slop = viewConfiguration.touchSlop
            var intent = SwipeIntent.UNDECIDED
            while (intent == SwipeIntent.UNDECIDED) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (event.changes.size > 1 || !change.pressed || change.isConsumed) return@awaitEachGesture
                val moved = change.position - down.position
                intent = swipeIntent(moved.x, moved.y, down.position.x, slop, EDGE.toPx())
                if (intent == SwipeIntent.REPLY || intent == SwipeIntent.TIMES) change.consume()
            }
            if (intent == SwipeIntent.NONE) return@awaitEachGesture
            val key = if (intent == SwipeIntent.REPLY) state.rowAt(down.position.y) else null
            val reply = key?.let(latest)
            if (intent == SwipeIntent.REPLY && reply == null) return@awaitEachGesture
            val threshold = replyThreshold(down.position.x, size.width.toFloat())
            var past = false
            var let = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val dx = change.position.x - down.position.x
                    if (key != null) {
                        val now = dx >= threshold
                        if (now && !past) haptics.perform(HapticMoment.SELECTION)
                        past = now
                        swipe.pull(key, dx - slop, threshold - slop, REPLY_MAX.toPx())
                    } else {
                        swipe.showTimes(-dx - slop, TIMES_WIDTH.toPx())
                    }
                    event.changes.forEach { it.consume() }
                    if (!change.pressed) {
                        let = true
                        break
                    }
                }
            } finally {
                swipe.release()
            }
            if (let && past) reply?.invoke()
        }
    }
}

/** A short message of yours sits near the right edge, with less room to drag it. */
private fun Density.replyThreshold(x: Float, width: Float): Float =
    (width - x - 8.dp.toPx()).coerceIn(REPLY_DISTANCE_MIN.toPx(), REPLY_DISTANCE.toPx())

/** A row's own part in a [ChatSwipe], for the arrow beside its bubble. */
@Stable
internal class RowSwipe(private val swipe: ChatSwipe, private val key: String) {
    val pulled by derivedStateOf { swipe.row == key && swipe.reply > 0f }
    val shift: Float get() = (if (swipe.row == key) swipe.reply else 0f) - swipe.times
    val progress: Float get() = swipe.progress
}

/** The swipe of the message being drawn; null where it has no arrow. */
internal val LocalRowSwipe = compositionLocalOf<RowSwipe?> { null }

/** A message that moves with [swipe], with its [time] coming in from the right. */
@Composable
internal fun SwipedRow(swipe: ChatSwipe?, key: String, time: () -> String?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (swipe == null) return content()
    val row = remember(swipe, key) { RowSwipe(swipe, key) }
    Box(modifier.fillMaxWidth()) {
        Box(Modifier.graphicsLayer { translationX = row.shift }) {
            CompositionLocalProvider(LocalRowSwipe provides row, content = content)
        }
        val shown = if (swipe.showsTimes) time() else null
        if (shown != null) {
            Text(
                shown,
                Modifier.align(Alignment.CenterEnd).graphicsLayer { translationX = TIMES_WIDTH.toPx() - swipe.times }.testTag(MESSAGE_TIME_TAG),
                color = Nadi2Theme.colors.faintForeground,
                style = Nadi2Theme.type.caption,
                maxLines = 1,
            )
        }
    }
}

/** The arrow in the gap left of what this box holds, while its message is pulled to the right. */
@Composable
internal fun BoxScope.ReplyArrow() {
    val row = LocalRowSwipe.current ?: return
    if (!row.pulled) return
    Nadi2Icon(
        Nadi2Icons.Undo2, ARROW_SIZE, Nadi2Theme.colors.faintForeground,
        Modifier.align(Alignment.CenterStart).offset(x = -(ARROW_SIZE + ARROW_GAP)).graphicsLayer { alpha = row.progress }.testTag(REPLY_ARROW_TAG),
    )
}
