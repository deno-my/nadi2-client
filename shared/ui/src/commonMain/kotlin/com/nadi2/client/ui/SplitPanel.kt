package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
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
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.horizontalResizePointerIcon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.compose.resources.stringResource

/** The screens of the computer's window that are a split panel; each remembers its own left pane width. */
enum class SplitScreen(val preferenceKey: String, val defaultWidth: Dp) {
    /** The chat list beside the chat. */
    BOTS("split.bots.leftWidth", SidebarWidth),

    /** The Settings sections beside the section's page. */
    SETTINGS("split.settings.leftWidth", SectionsSidebarWidth),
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

/** The left pane width each split screen asked for. A narrow window may show it narrower. */
@Immutable
data class SplitWidthsState(val widths: Map<SplitScreen, Dp> = emptyMap()) {
    fun widthOf(screen: SplitScreen): Dp = widths[screen] ?: screen.defaultWidth
}

/**
 * Holds the left pane width of each split screen, and keeps it in [preferences] so the app opens
 * the same way next time. A drag changes the width at once ([drag]) and is saved when it ends
 * ([commit]), not on every step. The phone layout does not use it.
 */
class SplitWidthsViewModel(private val preferences: LocalPreferences) : ViewModel() {
    private val mutableState = MutableStateFlow(
        SplitWidthsState(SplitScreen.entries.associateWith { saved(it) ?: it.defaultWidth }),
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

    /** Puts [screen]'s left pane back to its default width, and saves that. */
    fun reset(screen: SplitScreen) {
        drag(screen, screen.defaultWidth)
        commit(screen)
    }

    private fun saved(screen: SplitScreen): Dp? =
        preferences.string(screen.preferenceKey)?.toFloatOrNull()?.takeIf { it.isFinite() }?.let { SplitPaneWidth.clamp(it.dp) }
}

/** The invisible strip around a split panel's divider that the pointer drags. */
private val DividerHitWidth = 8.dp

/**
 * One rounded panel of the computer's window holding two panes: [left], a 1 point line, and
 * [right]. The line can be dragged to resize [left] between [SplitPaneWidth.Min] and the widest
 * the window allows ([windowWidth]), and a double-click on it puts back the default width.
 *
 * [leftWidth] is the width asked for; [onDrag] gets the new one while dragging, [onDragEnd] is
 * called when the drag ends and [onReset] on a double-click. [leftShown] runs from 1 (the left
 * pane shows) to 0 (it is collapsed and [right] fills the panel): in between, as it collapses
 * or expands, the left pane is cut, not squeezed, and the line fades with it.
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
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    val colors = Nadi2Theme.colors
    val width = SplitPaneWidth.clamp(leftWidth, windowWidth)
    Box(modifier.panel()) {
        Row(Modifier.matchParentSize()) {
            if (leftShown > 0f) {
                Box(Modifier.width(width * leftShown).fillMaxHeight().clipToBounds()) {
                    Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(width).fillMaxHeight()) { left() }
                }
                Box(Modifier.width(Nadi2Layout.hairline * leftShown).fillMaxHeight().alpha(leftShown).background(colors.paneDivider))
            }
            Box(Modifier.weight(1f).fillMaxHeight()) { right() }
        }
        if (leftShown >= 1f) {
            DividerHandle(
                width = width,
                windowWidth = windowWidth,
                onDrag = onDrag,
                onDragEnd = onDragEnd,
                onReset = onReset,
                modifier = Modifier.offset(x = width + Nadi2Layout.hairline / 2 - DividerHitWidth / 2),
            )
        }
    }
}

/** The left edge of a split panel's right pane, from the panel's start: where a title over that pane begins. */
fun splitRightPaneStart(leftWidth: Dp, windowWidth: Dp, leftShown: Float): Dp =
    (SplitPaneWidth.clamp(leftWidth, windowWidth) + Nadi2Layout.hairline) * leftShown

/** The draggable strip over the divider: the resize pointer on hover, drag to resize, double-click to reset. */
@Composable
private fun DividerHandle(width: Dp, windowWidth: Dp, onDrag: (Dp) -> Unit, onDragEnd: () -> Unit, onReset: () -> Unit, modifier: Modifier) {
    val density = LocalDensity.current
    val label = stringResource(Res.string.split_resize)
    val current by rememberUpdatedState(width)
    val window by rememberUpdatedState(windowWidth)
    val drag by rememberUpdatedState(onDrag)
    val reset by rememberUpdatedState(onReset)
    // The pointer's own position, so that dragging past a limit and back picks the pane up where the pointer is.
    val pointer = remember { floatArrayOf(0f) }
    val state = rememberDraggableState { delta ->
        pointer[0] += delta
        drag(SplitPaneWidth.clamp(with(density) { pointer[0].toDp() }, window))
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
            .semantics { contentDescription = label },
    )
}

