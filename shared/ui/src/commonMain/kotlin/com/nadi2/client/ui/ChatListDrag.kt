package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.menuSurface
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.list_drag_to
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.stringResource

/**
 * A chat's row dragged with the mouse from one section of the list into another. It only changes
 * the section: the order in a section stays newest first, so there is no place between two rows to
 * drop it at.
 */
@Stable
internal class SectionDrag {
    /** The row on its way; null while none is. */
    var row: ChatRow? by mutableStateOf(null)
        private set

    /** Where the pointer is in the list. */
    var at: Offset by mutableStateOf(Offset.Zero)
        private set

    /** The [ChatGroup.key] it would go to now; null over its own section and where there is none. */
    var target: String? by mutableStateOf(null)
        private set

    private var from: String? = null

    fun start(row: ChatRow, from: String, at: Offset) {
        this.row = row
        this.from = from
        this.at = at
    }

    fun move(at: Offset, over: String?) {
        this.at = at
        target = over?.takeIf { it != from }
    }

    fun end() {
        row = null
        target = null
        from = null
    }
}

/** What each item of the list is, by its key: the group it belongs to, and the row that can be dragged from it. */
internal class DragItems(val groups: Map<Any, String>, val rows: Map<Any, ChatRow>)

internal const val DRAG_TAG = "section-drag"

private fun LazyListState.keyAt(y: Float): Any? =
    layoutInfo.visibleItemsInfo.firstOrNull { y.roundToInt() in it.offset until it.offset + it.size }?.key

/** Lets the mouse drag the rows of [items] between groups. The list does the listening, as a dragged row may scroll out of it. */
@Composable
internal fun Modifier.dragsIntoSections(drag: SectionDrag, list: LazyListState, items: DragItems, onDrop: (ChatRow, group: String) -> Unit): Modifier {
    val latest by rememberUpdatedState(items)
    val drop by rememberUpdatedState(onDrop)
    val edge = with(LocalDensity.current) { 36.dp.toPx() }
    // Near the top or the bottom the list scrolls on, for as long as it can.
    LaunchedEffect(drag.row != null) {
        if (drag.row != null) snapshotFlow { drag.at }.collectLatest { at ->
            while (true) {
                val bottom = list.layoutInfo.viewportSize.height - edge
                val by = if (at.y < edge) at.y - edge else if (at.y > bottom) at.y - bottom else 0f
                if (by == 0f || list.scrollBy((by / 4).coerceIn(-12f, 12f)) == 0f) break
                drag.move(at, list.keyAt(at.y)?.let { latest.groups[it] })
                withFrameNanos { }
            }
        }
    }
    return pointerInput(drag, list) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            val key = list.keyAt(down.position.y)
            val row = latest.rows[key] ?: return@awaitEachGesture
            val from = latest.groups[key] ?: return@awaitEachGesture
            try {
                while (true) {
                    // Before the row under it hears of it, so that letting go does not open the chat.
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (drag.row == null) {
                        if (!change.pressed || (change.position - down.position).getDistance() < viewConfiguration.touchSlop) {
                            if (change.pressed) continue else break
                        }
                        drag.start(row, from, change.position)
                    }
                    change.consume()
                    drag.move(change.position, list.keyAt(change.position.y)?.let { latest.groups[it] })
                    if (!change.pressed) {
                        drag.target?.let { drop(row, it) }
                        break
                    }
                }
            } finally {
                drag.end()
            }
        }
    }
}

/** The dragged row beside the pointer, and the section it would go to. */
@Composable
internal fun DraggedRow(drag: SectionDrag, titleOf: (String) -> String?) {
    val row = drag.row ?: return
    val colors = Nadi2Theme.colors
    Row(
        // Beside the pointer, and never past the list's right edge, which cuts it off.
        Modifier.layout { measurable, limits ->
            val card = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
            layout(limits.maxWidth, card.height) {
                card.place((drag.at.x.roundToInt() + 10.dp.roundToPx()).coerceIn(0, (limits.maxWidth - card.width - 8.dp.roundToPx()).coerceAtLeast(0)), drag.at.y.roundToInt() + 8.dp.roundToPx())
            }
        }.testTag(DRAG_TAG).widthIn(max = 220.dp).menuSurface().background(colors.dialog).padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        ChatAvatar(row, 24.dp)
        Column {
            Text(row.name, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            drag.target?.let(titleOf)?.let {
                Text(stringResource(Res.string.list_drag_to, it), color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
