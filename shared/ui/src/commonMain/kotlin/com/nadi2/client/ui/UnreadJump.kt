package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_unread_jump
import com.nadi2.client.ui.resources.home_unread_jump_above
import com.nadi2.client.ui.resources.home_unread_jump_below
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.menuShadow
import org.jetbrains.compose.resources.stringResource

/*
 * Jump to the next unread chat, on a phone: pills over the chat list count the unread chats
 * scrolled out of view above and below, and a tap brings the nearest one into view. Snoozed and
 * archived chats do not count, and only the space shown counts: its tabs count the others.
 */

/** One group of the chat list as the list lays it out: a heading or a gap, then its rows unless [folded]. */
data class ListGroupSpan(val rows: List<ChatRow>, val folded: Boolean)

/**
 * Where the unread chats sit in the list, as item indexes with how many unread chats each holds:
 * the pinned strip (one item, [pinned] chats) after [lead] items, then what [features] add, one item
 * each, then each group's heading and rows. Snoozed rows come after and never count.
 */
fun unreadListItems(lead: Int, pinned: List<ChatRow>, groups: List<ListGroupSpan>, features: Int = 0): Map<Int, Int> {
    val found = LinkedHashMap<Int, Int>()
    var index = lead
    if (pinned.isNotEmpty()) {
        pinned.count { it.unread }.takeIf { it > 0 }?.let { found[index] = it }
        index++
    }
    index += features
    for (group in groups) {
        index++ // its heading, or the gap where it has none
        if (group.folded) {
            continue
        }
        for (row in group.rows) {
            if (row.unread) found[index] = 1
            index++
        }
    }
    return found
}

/** A list item on screen: its index, where it starts and how tall it is, in pixels. */
data class ShownItem(val index: Int, val offset: Int, val size: Int)

/** The unread items out of view: their indexes, nearest first, and how many unread chats they hold. */
data class OffscreenUnreads(val above: List<Int> = emptyList(), val aboveCount: Int = 0, val below: List<Int> = emptyList(), val belowCount: Int = 0)

/**
 * Which of [unread] (item index to unread chats) are out of the window from [top] to [bottom]. An
 * item less than half on screen counts as out of view, so a row under the search bar still counts.
 */
fun offscreenUnreads(unread: Map<Int, Int>, shown: List<ShownItem>, top: Int, bottom: Int): OffscreenUnreads {
    if (unread.isEmpty() || shown.isEmpty()) return OffscreenUnreads()
    val byIndex = shown.associateBy { it.index }
    val first = shown.minOf { it.index }
    val last = shown.maxOf { it.index }
    val above = mutableListOf<Int>()
    val below = mutableListOf<Int>()
    for (index in unread.keys) {
        val item = byIndex[index]
        when {
            item == null -> if (index < first) above += index else if (index > last) below += index
            else -> {
                val seen = minOf(item.offset + item.size, bottom) - maxOf(item.offset, top)
                if (seen * 2 < item.size) {
                    if (item.offset + item.size / 2 < top) above += index else below += index
                }
            }
        }
    }
    above.sortDescending()
    below.sort()
    return OffscreenUnreads(above, above.sumOf { unread.getValue(it) }, below, below.sumOf { unread.getValue(it) })
}

/** [offscreenUnreads] for a list's current layout, with [bottomCover] pixels of it under the phone's search bar. */
fun offscreenUnreads(unread: Map<Int, Int>, layout: LazyListLayoutInfo, bottomCover: Int): OffscreenUnreads =
    offscreenUnreads(
        unread,
        layout.visibleItemsInfo.map { ShownItem(it.index, it.offset, it.size) },
        layout.viewportStartOffset,
        layout.viewportEndOffset - bottomCover,
    )

/** The capsule that says "2 unread" with a chevron pointing where they are, in the unread blue. */
@Composable
fun UnreadJumpPill(count: Int, above: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val said = stringResource(if (above) Res.string.home_unread_jump_above else Res.string.home_unread_jump_below, count)
    Row(
        modifier
            .height(38.dp)
            .menuShadow(CircleShape)
            .clip(CircleShape)
            .background(colors.unread)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = said; role = Role.Button; onClick { onClick(); true } }
            .padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(Res.string.home_unread_jump, count), color = Color.White, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
        Nadi2Icon(if (above) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown, 16.dp, Color.White)
    }
}
