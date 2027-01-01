package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.split_resize
import com.nadi2.client.ui.resources.split_resize_profile
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.horizontalResizePointerIcon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The screens of the computer's window that are a split panel; each remembers its own left pane
 * width, and [endPreferenceKey] the width of a pane at its right, for a screen that has one.
 */
enum class SplitScreen(val preferenceKey: String, val defaultWidth: Dp, val endPreferenceKey: String? = null, val defaultEndWidth: Dp = SplitEndPaneWidth.Default) {
    /** The chat list beside the chat, and the bot profile at the right. */
    BOTS("split.bots.leftWidth", SidebarWidth, "split.bots.profileWidth"),

    /** Every board beside the open one, and its open item at the right. */
    BOARDS("split.boards.leftWidth", BoardsSidebarWidth, "split.boards.itemWidth", 360.dp),

    /** The list of pages beside the open one: the Space's own, or those shared with the person. */
    PAGES("split.pages.leftWidth", SidebarWidth),

    /** The Settings sections beside the section's page. */
    SETTINGS("split.settings.leftWidth", SectionsSidebarWidth),

    /** Usage's pages beside the shown one. */
    USAGE("split.usage.leftWidth", SectionsSidebarWidth),
}

/** How wide a split panel's left pane may be dragged. */
object SplitPaneWidth {
    val Min: Dp = 220.dp
    val Max: Dp = 420.dp

    /** The left pane never takes more than this share of the window. */
    const val MAX_WINDOW_FRACTION: Float = 0.45f

    /** The widest the left pane may be in a window [windowWidth] wide; never less than [Min]. */
    fun maxFor(windowWidth: Dp): Dp = minOf(Max, windowWidth * MAX_WINDOW_FRACTION).coerceAtLeast(Min)

    /** [width] kept between [Min] and the widest the window allows. */
    fun clamp(width: Dp, windowWidth: Dp): Dp = width.coerceIn(Min, maxFor(windowWidth))

    /** [width] kept between [Min] and [Max], whatever the window: what is saved. */
    fun clamp(width: Dp): Dp = width.coerceIn(Min, Max)
}

/**
 * How wide the pane at a split panel's right (the bot profile) may be dragged. It never leaves the
 * middle pane (the chat) less than [MiddleMin]; where even [Min] would, it does not fit beside
 * it and covers the middle pane's end instead.
 */
object SplitEndPaneWidth {
    val Default: Dp = 340.dp
    val Min: Dp = 280.dp
    val Max: Dp = 480.dp

    /** The narrowest the middle pane gets beside the end pane. */
    val MiddleMin: Dp = 420.dp

    /** Whether the end pane fits beside the middle pane in [room]: the panel's width less the left pane and both lines. */
    fun fits(room: Dp): Boolean = room - MiddleMin >= Min

    /** The widest the end pane may be in [room]; never less than [Min]. */
    fun maxFor(room: Dp): Dp = minOf(Max, room - MiddleMin).coerceAtLeast(Min)

    /** [width] kept between [Min] and the widest [room] allows. */
    fun clamp(width: Dp, room: Dp): Dp = width.coerceIn(Min, maxFor(room))

    /** [width] kept between [Min] and [Max], whatever the window: what is saved. */
    fun clamp(width: Dp): Dp = width.coerceIn(Min, Max)
}

/**
 * The left pane width each split screen asked for, and the end pane width of those with one. A
 * narrow window may show them narrower.
 */
@Immutable
data class SplitWidthsState(val widths: Map<SplitScreen, Dp> = emptyMap(), val endWidths: Map<SplitScreen, Dp> = emptyMap()) {
    fun widthOf(screen: SplitScreen): Dp = widths[screen] ?: screen.defaultWidth

    fun endWidthOf(screen: SplitScreen): Dp = endWidths[screen] ?: screen.defaultEndWidth
}

/**
 * Holds the left pane width of each split screen, and keeps it in [preferences] so the app opens
 * the same way next time. A drag changes the width at once ([drag]) and is saved when it ends
 * ([commit]), not on every step. The phone layout does not use it.
 */
class SplitWidthsViewModel(private val preferences: LocalPreferences) : ViewModel() {
    private val mutableState = MutableStateFlow(
        SplitWidthsState(
            widths = SplitScreen.entries.associateWith { saved(it) ?: it.defaultWidth },
            endWidths = SplitScreen.entries.filter { it.endPreferenceKey != null }.associateWith { savedEnd(it) ?: it.defaultEndWidth },
        ),
    )

    val state: StateFlow<SplitWidthsState> = mutableState.asStateFlow()

    /** Shows [width] (kept in range) as [screen]'s left pane width, without saving it. */
    fun drag(screen: SplitScreen, width: Dp) {
        val kept = SplitPaneWidth.clamp(width)
        mutableState.update { it.copy(widths = it.widths + (screen to kept)) }
    }

    /** Saves [screen]'s width, as the end of a drag. Writes nothing when it is already saved. */
    fun commit(screen: SplitScreen) {
        val width = mutableState.value.widthOf(screen)
        if (saved(screen) == width) return
        preferences.setString(screen.preferenceKey, width.value.toString())
    }

    /** Puts [screen]'s left pane back to its default width. Saves an empty value, not the number, so it follows a default that changes. */
    fun reset(screen: SplitScreen) {
        mutableState.update { it.copy(widths = it.widths - screen) }
        if (saved(screen) != null) preferences.setString(screen.preferenceKey, "")
    }

    /** Shows [width] (kept in range) as [screen]'s end pane width, without saving it. */
    fun dragEnd(screen: SplitScreen, width: Dp) {
        val kept = SplitEndPaneWidth.clamp(width)
        mutableState.update { it.copy(endWidths = it.endWidths + (screen to kept)) }
    }

    /** Saves [screen]'s end pane width, as the end of a drag. Writes nothing when it is already saved. */
    fun commitEnd(screen: SplitScreen) {
        val key = screen.endPreferenceKey ?: return
        val width = mutableState.value.endWidthOf(screen)
        if (savedEnd(screen) == width) return
        preferences.setString(key, width.value.toString())
    }

    /** Puts [screen]'s end pane back to its default width, and saves that. */
    fun resetEnd(screen: SplitScreen) {
        dragEnd(screen, screen.defaultEndWidth)
        commitEnd(screen)
    }

    private fun saved(screen: SplitScreen): Dp? = savedWidth(screen.preferenceKey)?.let { SplitPaneWidth.clamp(it) }

    private fun savedEnd(screen: SplitScreen): Dp? = screen.endPreferenceKey?.let(::savedWidth)?.let { SplitEndPaneWidth.clamp(it) }

    private fun savedWidth(key: String): Dp? = preferences.string(key)?.toFloatOrNull()?.takeIf { it.isFinite() }?.dp
}

/**
 * A pane at a split panel's right, after the middle pane and a 1 point line: the bot profile, or an item of a board.
 * [width] is the width asked for; [onDrag] gets the new one while its line is dragged,
 * [onDragEnd] is called when the drag ends and [onReset] on a double-click. [shown] runs from 1
 * (it shows) to 0 (it is closed and the middle pane fills to the panel's edge). [label] says
 * what its line is for.
 */
class SplitEnd(
    val width: Dp,
    val shown: Float,
    val onDrag: (Dp) -> Unit,
    val onDragEnd: () -> Unit,
    val onReset: () -> Unit,
    val label: StringResource = Res.string.split_resize_profile,
    val content: @Composable () -> Unit,
)

/** The invisible strip around a split panel's divider that the pointer drags. */
internal val DividerHitWidth = 8.dp

/**
 * One rounded panel of the computer's window holding two panes: [left], a 1 point line, and
 * [right]. The line can be dragged to resize [left] between [SplitPaneWidth.Min] and the widest
 * the window allows ([windowWidth]), and a double-click on it puts back the default width.
 *
 * [leftWidth] is the width asked for; [onDrag] gets the new one while dragging, [onDragEnd] is
 * called when the drag ends and [onReset] on a double-click. [leftShown] runs from 1 (the left
 * pane shows) to 0 (it is collapsed and [right] fills the panel): in between, as it collapses
 * or expands, the left pane is cut, not squeezed, and the line fades with it.
 *
 * An [end] pane joins the panel at the right, after its own line, which resizes it the same way
 * within [SplitEndPaneWidth]. Where the panel leaves [right] too little room beside it, it covers
 * the end of [right] instead, at its default width, and cannot be resized.
 */
@Composable
fun SplitPanel(
    leftWidth: Dp,
    windowWidth: Dp,
    onDrag: (Dp) -> Unit,
    onDragEnd: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    leftShown: Float = 1f,
    end: SplitEnd? = null,
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    val colors = Nadi2Theme.colors
    val hairline = Nadi2Layout.hairline
    val width = SplitPaneWidth.clamp(leftWidth, windowWidth)
    BoxWithConstraints(modifier.panel()) {
        val panelWidth = maxWidth
        val endShown = end?.shown ?: 0f
        // The room the middle and end panes share: the panel less the left pane and both lines.
        val room = panelWidth - (width + hairline) * leftShown - hairline
        val endBeside = end != null && SplitEndPaneWidth.fits(room)
        val endWidth = if (end == null) 0.dp else if (endBeside) SplitEndPaneWidth.clamp(end.width, room) else SplitEndPaneWidth.Default
        Row(Modifier.matchParentSize()) {
            if (leftShown > 0f) {
                Box(Modifier.width(width * leftShown).fillMaxHeight().clipToBounds()) {
                    Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(width).fillMaxHeight()) { left() }
                }
                Box(Modifier.width(hairline * leftShown).fillMaxHeight().alpha(leftShown).background(colors.paneDivider))
            }
            Box(Modifier.weight(1f).fillMaxHeight()) { right() }
            if (end != null && endBeside && endShown > 0f) {
                Box(Modifier.width(hairline * endShown).fillMaxHeight().alpha(endShown).background(colors.paneDivider))
                EndPane(endWidth, endShown, end.content)
            }
        }
        if (end != null && !endBeside && endShown > 0f) {
            // Over the middle pane's end, a line parts the two.
            Row(Modifier.align(Alignment.CenterEnd).fillMaxHeight()) {
                Box(Modifier.width(hairline).fillMaxHeight().alpha(endShown).background(colors.paneDivider))
                EndPane(endWidth, endShown, end.content)
            }
        }
        if (leftShown >= 1f) {
            DividerHandle(
                width = width,
                fromEnd = false,
                clamp = { SplitPaneWidth.clamp(it, windowWidth) },
                label = Res.string.split_resize,
                onDrag = onDrag,
                onDragEnd = onDragEnd,
                onReset = onReset,
                modifier = Modifier.offset(x = width + hairline / 2 - DividerHitWidth / 2),
            )
        }
        if (end != null && endBeside && endShown >= 1f) {
            DividerHandle(
                width = endWidth,
                fromEnd = true,
                clamp = { SplitEndPaneWidth.clamp(it, room) },
                label = end.label,
                onDrag = end.onDrag,
                onDragEnd = end.onDragEnd,
                onReset = end.onReset,
                modifier = Modifier.offset(x = panelWidth - endWidth - hairline / 2 - DividerHitWidth / 2),
            )
        }
    }
}

/** The end pane, [width] wide; as it opens or closes ([shown] under 1) it is cut at its start, not squeezed. */
@Composable
private fun EndPane(width: Dp, shown: Float, content: @Composable () -> Unit) {
    Box(Modifier.width(width * shown).fillMaxHeight().clipToBounds().background(Nadi2Theme.colors.background)) {
        Box(Modifier.wrapContentWidth(Alignment.End, unbounded = true).requiredWidth(width).fillMaxHeight()) { content() }
    }
}

/** What a split panel has beside its left pane, which asks for [leftWidth], and their line, in a window [windowWidth] wide. */
internal fun splitRoomBesideLeft(windowWidth: Dp, leftWidth: Dp): Dp =
    windowWidth - RailWidth - Nadi2Layout.panelGap - splitRightPaneStart(leftWidth, windowWidth, 1f)

/** The left edge of a split panel's right pane, from the panel's start: where a title over that pane begins. */
fun splitRightPaneStart(leftWidth: Dp, windowWidth: Dp, leftShown: Float): Dp =
    (SplitPaneWidth.clamp(leftWidth, windowWidth) + Nadi2Layout.hairline) * leftShown

/**
 * The draggable strip over a divider: the resize pointer on hover, drag to resize, double-click
 * to reset. [width] is the pane's width, measured from the panel's start, or from its end when
 * [fromEnd]; [clamp] keeps a dragged width in range.
 */
@Composable
internal fun DividerHandle(
    width: Dp,
    fromEnd: Boolean,
    clamp: (Dp) -> Dp,
    label: StringResource,
    onDrag: (Dp) -> Unit,
    onDragEnd: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val description = stringResource(label)
    val current by rememberUpdatedState(width)
    val keep by rememberUpdatedState(clamp)
    val drag by rememberUpdatedState(onDrag)
    val reset by rememberUpdatedState(onReset)
    // The pointer's own position, so that dragging past a limit and back picks the pane up where the pointer is.
    val pointer = remember { floatArrayOf(0f) }
    val state = rememberDraggableState { delta ->
        pointer[0] += if (fromEnd) -delta else delta
        drag(keep(with(density) { pointer[0].toDp() }))
    }
    Box(
        modifier
            .width(DividerHitWidth)
            .fillMaxHeight()
            .pointerHoverIcon(horizontalResizePointerIcon)
            .draggable(
                state,
                Orientation.Horizontal,
                onDragStarted = { pointer[0] = with(density) { current.toPx() } },
                onDragStopped = { onDragEnd() },
            )
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { reset() }) }
            .semantics { contentDescription = description },
    )
}
