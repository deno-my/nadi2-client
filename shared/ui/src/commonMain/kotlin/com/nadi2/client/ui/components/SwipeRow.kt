package com.nadi2.client.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.inkOn
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlin.math.roundToInt

/** What a swipe uncovers: an icon over a word on its colour. */
class SwipeAction(val label: String, val icon: ImageVector, val color: Color, val onClick: () -> Unit)

/** Which row of a list is swiped open. Opening another, or scrolling, closes it. */
class OpenSwipe {
    var key: Any? by mutableStateOf(null)
}

private val LEADING_WIDTH = 92.dp
private val TRAILING_WIDTH = 78.dp

/** How far the leading action has to show for it to happen on the release. */
private const val LEADING_AT = 0.6f

/** A fling faster than this, in points a second, opens or closes whatever the distance. */
private val FLING = 400.dp

/**
 * A phone's list row with actions under it. A swipe to the right does [leading] and the row springs
 * back, as in Mail. A swipe to the left keeps the row open on [trailing], whose last one is at the
 * edge, until one is tapped or the row is closed. With Reduce Motion the row jumps to its place.
 */
@Composable
fun SwipeRow(
    key: Any,
    openSwipe: OpenSwipe,
    leading: SwipeAction,
    trailing: List<SwipeAction>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val still = LocalReduceMotion.current
    val density = LocalDensity.current
    val most = with(density) { LEADING_WIDTH.toPx() }
    val least = with(density) { -(TRAILING_WIDTH * trailing.size).toPx() }
    val fling = with(density) { FLING.toPx() }
    val act by rememberUpdatedState(leading.onClick)
    val haptics = LocalHaptics.current
    var x by remember(key) { mutableFloatStateOf(0f) }
    var startedOpen by remember(key) { mutableStateOf(false) }
    val moving = remember(key) { arrayOfNulls<Job>(1) }
    suspend fun settle(to: Float) = coroutineScope {
        moving[0]?.cancel()
        moving[0] = launch { if (still) x = to else animate(x, to) { value, _ -> x = value } }
    }
    LaunchedEffect(openSwipe.key) { if (openSwipe.key != key && x < 0f) settle(0f) }
    val side by remember(key) { derivedStateOf { if (x > 0f) 1 else if (x < 0f) -1 else 0 } }
    Box(
        modifier.draggable(
            rememberDraggableState { delta ->
                val far = x >= most * LEADING_AT
                x = (x + delta).coerceIn(least, if (startedOpen) 0f else most)
                if (!far && x >= most * LEADING_AT) haptics.perform(HapticMoment.SELECTION)
            },
            Orientation.Horizontal,
            onDragStarted = {
                moving[0]?.cancel()
                startedOpen = x < 0f
                openSwipe.key = key
            },
            onDragStopped = { velocity ->
                val opens = x < 0f && (velocity < -fling || (velocity < fling && x < least * 0.4f))
                if (!opens) openSwipe.key = null
                if (x >= most * LEADING_AT) act()
                settle(if (opens) least else 0f)
            },
        ),
    ) {
        if (side != 0) {
            Row(Modifier.matchParentSize(), horizontalArrangement = if (side > 0) Arrangement.Start else Arrangement.End) {
                if (side > 0) Tile(leading, LEADING_WIDTH) else trailing.forEach { action ->
                    Tile(action, TRAILING_WIDTH) {
                        openSwipe.key = null
                        action.onClick()
                    }
                }
            }
        }
        Box(Modifier.offset { IntOffset(x.roundToInt(), 0) }.background(Nadi2Theme.colors.background)) {
            content()
            // A tap on an open row closes it; it does not open the chat.
            if (side < 0) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { openSwipe.key = null } })
        }
    }
}

@Composable
private fun Tile(action: SwipeAction, width: Dp, onClick: (() -> Unit)? = null) {
    Column(
        Modifier
            .width(width)
            .fillMaxHeight()
            .background(action.color)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val ink = inkOn(action.color)
        Nadi2Icon(action.icon, 20.dp, ink)
        Text(action.label, color = ink, style = Nadi2Theme.type.caption, maxLines = 1)
    }
}
