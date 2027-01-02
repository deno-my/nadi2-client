package com.nadi2.client.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.isAwayFromNewest
import com.nadi2.client.ui.components.workingRowHeight
import com.nadi2.client.ui.theme.Nadi2Theme

/** The message box with the files, quotes and skills on it. */
internal const val MESSAGE_BOX_TAG = "message-box"

/** What a page opened over a phone's chat shows. */
internal const val OPEN_PAGE_TAG = "open-page"

/** Between the message box and the keyboard, or the end of the screen where nothing else is there. */
internal val BoxGap = 10.dp

/** How far over the message box, and what stands on it, the messages start to fade. */
private val FadeHeight = 34.dp

/**
 * How much of an open chat's bottom the message box covers. The messages run on behind it to the
 * end of the screen, so whatever has to stay in sight keeps this much clear.
 */
@Stable
internal class ChatBottomRoom(private val list: LazyListState, private val density: () -> Density, private val workingRoom: () -> Dp, private val under: Density.() -> Int) {
    /** The message box and what stands on it, in pixels. */
    var box by mutableIntStateOf(0)
        private set

    /** What is under the box: the home indicator, or a gap over the keyboard. In pixels. */
    val gap: Int get() = density().under()

    val covered: Int get() = box + gap

    /**
     * The box is now [height] high. Whoever is at the newest message stays there, as the list ends
     * over the box; for anyone further up the list moves by as much, so that nothing they read does.
     */
    fun boxResized(height: Int) {
        val grown = height - box
        val first = box == 0
        box = height
        if (first || grown == 0 || list.isScrollInProgress) return
        if (list.isAwayFromNewest(density(), workingRoom())) list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset + grown)
    }
}

/** How much of the end of the list around it the message box covers, in pixels, for what has to be brought into view over the box. */
internal val LocalCoveredBelow = staticCompositionLocalOf<() -> Int> { { 0 } }

/** Over the row for the bots at work, which is nearer to the newest message than two messages are to each other. */
internal val WorkingGap = 6.dp

/** Under that row, over the message box's own 6 points of space. */
internal val UnderWorkingRow = 6.dp

/**
 * What an open chat keeps free under its newest message for the bots at work, with the gap over each
 * of their [lines]. The first line's room is there also while no bot works.
 */
@Composable
internal fun workingRoom(lines: Int = 1): Dp = (workingRowHeight() + WorkingGap) * maxOf(1, lines)

/**
 * On a phone the chat reaches under the home indicator and stands on the keyboard. A computer's box is [wideGap] over the panel's end.
 *
 * It is one room for as long as the chat is open, as it holds the measured box: a new one knows no box, and the messages
 * would be behind it for a frame. The insets in particular can be other objects each time they are read here.
 */
@Composable
internal fun rememberChatBottomRoom(list: LazyListState, wideGap: Dp?, workingRoom: Dp = workingRoom()): ChatBottomRoom {
    val density by rememberUpdatedState(LocalDensity.current)
    val working by rememberUpdatedState(workingRoom)
    val wide by rememberUpdatedState(wideGap)
    val keyboard by rememberUpdatedState(WindowInsets.ime)
    val bars by rememberUpdatedState(WindowInsets.navigationBars)
    val buttons by rememberUpdatedState(WindowInsets.tappableElement)
    return remember(list) {
        ChatBottomRoom(list, { density }, { working }) {
            wide?.let { return@ChatBottomRoom it.roundToPx() }
            val stands = keyboard.getBottom(this)
            maxOf(maxOf(stands, buttons.getBottom(this)) + BoxGap.roundToPx(), bars.getBottom(this)) - stands
        }
    }
}

/** Leaves [pixels] free under this element. */
internal fun Modifier.roomBelow(pixels: () -> Int): Modifier = layout { measurable, constraints ->
    val room = pixels().coerceIn(0, constraints.maxHeight)
    val placeable = measurable.measure(constraints.copy(minHeight = (constraints.minHeight - room).coerceAtLeast(0), maxHeight = constraints.maxHeight - room))
    layout(placeable.width, placeable.height + room) { placeable.place(0, 0) }
}

/** A list's padding, [top] over it and [bottom] under it, whose bottom also has what [room] says is covered. Read while the list is measured, so a change draws nothing again. */
@Stable
internal class RoomPadding(private val side: Dp, private val top: Dp, private val bottom: Dp, private val density: Density, private val room: ChatBottomRoom) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = side
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = side
    override fun calculateTopPadding(): Dp = top
    override fun calculateBottomPadding(): Dp = bottom + with(density) { room.covered.toDp() }
}

/**
 * Fades what this draws into [background] behind the message box, and a little above it. With words
 * or files standing on the box ([crowded]) next to nothing shows through, so they can be read.
 */
internal fun Modifier.fadesBehindBox(room: ChatBottomRoom, background: Color, crowded: Boolean): Modifier = drawWithContent {
    drawContent()
    val top = size.height - room.covered - FadeHeight.toPx()
    val height = size.height - top
    drawRect(
        Brush.verticalGradient(
            0f to background.copy(alpha = 0f),
            FadeHeight.toPx() / height to background.copy(alpha = if (crowded) 0.94f else 0.55f),
            1f to background.copy(alpha = if (crowded) 0.97f else 0.9f),
            startY = top, endY = size.height,
        ),
        topLeft = Offset(0f, top), size = Size(size.width, height),
    )
}

/** What lies under this gets none of its touches. */
internal fun Modifier.keepsTouches(): Modifier = pointerInput(Unit) {}

/** What the messages have to show in, in pixels: the list without what is covered. */
internal val LazyListState.shownHeight: Int get() = layoutInfo.viewportSize.height - layoutInfo.beforeContentPadding
