package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Two fingers to the right over a message on a Mac's trackpad answer it, with the phone's distance
 * and look. Java hands a trackpad's movement over as turns of a mouse wheel: each is of one axis,
 * and none says that the fingers went down, let go, or that the movement now only runs on by
 * itself. So a swipe is what comes without a pause, and it answers as it passes the distance
 * instead of when the fingers let go; what comes after belongs to it until there is a pause.
 */

/** What a scroll event tells of the device it is from. */
internal enum class ScrollDevice {
    /** Not a Mac's: no swipes. */
    OTHER,

    /** A Mac's trackpad or its mouse wheel. */
    MAC,

    /** A Mac's trackpad for sure. */
    TRACKPAD,
}

/** Which device this scroll event is from, as far as it tells. */
internal expect fun PointerEvent.scrollDevice(): ScrollDevice

internal val LocalScrollDevice = staticCompositionLocalOf<(PointerEvent) -> ScrollDevice> { { it.scrollDevice() } }

/** Without an event for this long a swipe is over. A trackpad in use sends one for every frame it moves in. */
private const val PAUSE_MS = 150L

/** A turn of 1 moves by this much, as it does in what scrolls. */
private val TURN = 10.dp

/** One movement of two fingers after another, in pixels: [slop] until it has a direction, [threshold] to answer. */
internal class TrackpadSwipe(private val slop: Float, private val threshold: Float) {
    enum class Phase { UNDECIDED, REPLYING, REPLIED, SCROLL }

    var phase = Phase.UNDECIDED
        private set
    private var trackpad = false
    private var x = 0f
    private var y = 0f
    private var last: Long? = null

    /** How far the message is pulled. */
    val pulled: Float get() = x

    /** Takes what is under the fingers for itself. */
    val holds: Boolean get() = phase == Phase.REPLYING || phase == Phase.REPLIED

    /** Starts anew when there was a pause before [at], in milliseconds. */
    fun begin(at: Long) {
        val since = last?.let { at - it }
        last = at
        if (since == null || since > PAUSE_MS || since < 0) {
            phase = Phase.UNDECIDED
            trackpad = false
            x = 0f
            y = 0f
        }
    }

    /** The fingers moved by ([dx], [dy]). [taken]: something under them scrolled sideways with it. */
    fun move(dx: Float, dy: Float, device: ScrollDevice, taken: Boolean) {
        if (device == ScrollDevice.TRACKPAD) trackpad = true
        when (phase) {
            Phase.UNDECIDED -> {
                x += dx
                y += dy
                if (device == ScrollDevice.OTHER || (taken && dx != 0f)) {
                    phase = Phase.SCROLL
                    return
                }
                when (swipeIntent(x, y, x = 1f, slop, edge = 0f)) {
                    SwipeIntent.UNDECIDED -> Unit
                    // A wheel turned sideways never shows itself to be a trackpad.
                    SwipeIntent.REPLY -> if (trackpad) {
                        phase = Phase.REPLYING
                        y = 0f
                        reach()
                    }
                    SwipeIntent.TIMES, SwipeIntent.NONE -> phase = Phase.SCROLL
                }
            }
            Phase.REPLYING, Phase.REPLIED -> {
                // Up or down alone is another movement, which came without a pause.
                y = if (dx != 0f) 0f else y + dy
                if (abs(y) > slop) phase = Phase.SCROLL
                if (phase == Phase.REPLYING) {
                    x = (x + dx).coerceAtLeast(0f)
                    reach()
                }
            }
            Phase.SCROLL -> Unit
        }
    }

    private fun reach() {
        if (x >= threshold) phase = Phase.REPLIED
    }
}

/** The one swipe of a chat, whichever of its messages the pointer is over. */
internal class TrackpadReplies(private val swipe: ChatSwipe, private val scope: CoroutineScope, private val slop: Float, private val threshold: Float, private val max: Float) {
    private val fingers = TrackpadSwipe(slop, threshold)
    private var key: String? = null
    private var reply: (() -> Unit)? = null
    private var pause: Job? = null
    val holds: Boolean get() = fingers.holds

    fun begin(at: Long) = fingers.begin(at)

    /** Two fingers moved over the message [key], which [replyTo] answers, or null when nothing can. Tells [onReach] when it does. */
    fun move(key: String, by: Offset, device: ScrollDevice, taken: Boolean, replyTo: () -> (() -> Unit)?, onReach: () -> Unit) {
        val before = fingers.phase
        fingers.move(by.x, by.y, device, taken)
        if (before == TrackpadSwipe.Phase.UNDECIDED && fingers.holds) {
            this.key = key
            reply = replyTo()
        }
        val pulling = this.key
        val answer = reply
        if (pulling == null || answer == null) return
        pause?.cancel()
        when (fingers.phase) {
            TrackpadSwipe.Phase.REPLYING -> {
                swipe.pull(pulling, fingers.pulled - slop, threshold - slop, max)
                pause = scope.launch {
                    delay(PAUSE_MS)
                    end()
                }
            }
            TrackpadSwipe.Phase.REPLIED -> {
                swipe.pull(pulling, threshold - slop, threshold - slop, max)
                end()
                onReach()
                answer()
            }
            else -> end()
        }
    }

    private fun end() {
        key = null
        reply = null
        swipe.release()
    }
}

@Composable
internal fun rememberTrackpadReplies(swipe: ChatSwipe): TrackpadReplies {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val slop = LocalViewConfiguration.current.touchSlop
    return remember(swipe, density, slop) { with(density) { TrackpadReplies(swipe, scope, slop, REPLY_DISTANCE.toPx(), REPLY_MAX.toPx()) } }
}

/**
 * Two fingers to the right over this message do what [replyTo] gives, if anything. A scroll up or
 * down, a mouse and whatever in the message scrolls sideways itself come first. Once a swipe has
 * begun, nothing else moves with it.
 */
@Composable
internal fun Modifier.trackpadReply(replies: TrackpadReplies, key: String, replyTo: () -> (() -> Unit)?): Modifier {
    val haptics = LocalHaptics.current
    val device by rememberUpdatedState(LocalScrollDevice.current)
    val latest by rememberUpdatedState(replyTo)
    return pointerInput(replies, key) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                val change = event.changes.first()
                replies.begin(change.uptimeMillis)
                // The list around this takes events first while it scrolls; that is not something in the message.
                val before = change.isConsumed
                if (replies.holds) event.changes.forEach { it.consume() }
                awaitPointerEvent(PointerEventPass.Main)
                val taken = !before && !replies.holds && change.isConsumed
                // The way the content goes: with natural scrolling that is the way of the fingers, else the other.
                replies.move(key, -change.scrollDelta * TURN.toPx(), device(event), taken, latest) { haptics.perform(HapticMoment.SELECTION) }
                if (replies.holds) event.changes.forEach { it.consume() }
            }
        }
    }
}
