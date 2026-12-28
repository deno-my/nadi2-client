package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.HoverFollow
import com.nadi2.client.ui.components.HoverPointer
import com.nadi2.client.ui.components.UnreadDot
import com.nadi2.client.ui.components.followedByAvatars
import com.nadi2.client.ui.needsyou.NeedsYouDot
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_pinned
import com.nadi2.client.ui.resources.home_pinned_unread
import com.nadi2.client.ui.resources.home_pinned_unread_working
import com.nadi2.client.ui.resources.home_pinned_working
import com.nadi2.client.ui.resources.needs_you_pinned
import com.nadi2.client.ui.resources.needs_you_pinned_unread
import com.nadi2.client.ui.resources.needs_you_pinned_unread_working
import com.nadi2.client.ui.resources.needs_you_pinned_working
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/**
 * The pinned chats at the top of the chat list: big avatars with the name below, side by side in
 * one row that scrolls sideways once they no longer fit. A few are centred, as in the mockup.
 * A working bot moves and has the green dot, a chat that [needsYou] has the red one at the other
 * corner, and an unread chat has a dot beside its name. On a
 * computer the avatars are smaller and the open chat ([selected]) takes the selected fill.
 */
@Composable
fun PinnedChats(
    rows: List<ChatRow>,
    selected: ChatKey?,
    onOpenChat: (ChatRow) -> Unit,
    modifier: Modifier = Modifier,
    /** Added to each chat: what opens its menu. */
    itemModifier: @Composable (ChatRow) -> Modifier = { Modifier },
    /** The chat whose menu is open. */
    menuOpen: ChatKey? = null,
    /** A card in the chat waits for the person: its picture has the red dot. */
    needsYou: (ChatRow) -> Boolean = { false },
) {
    val dimens = Nadi2Theme.dimens
    val desktop = Nadi2Theme.isDesktop
    LazyRow(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = if (desktop) Nadi2Spacing.sm else Nadi2Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(if (desktop) Nadi2Spacing.xxs else Nadi2Spacing.xs, Alignment.CenterHorizontally),
    ) {
        items(rows, key = { "${it.kind}-${it.id}" }) { row ->
            PinnedChat(row, selected == row.key, dimens.pinnedAvatar, dimens.pinnedItemWidth, menuOpen == row.key, needsYou(row), onClick = { onOpenChat(row) }, itemModifier(row))
        }
    }
}

/** One pinned chat: the avatar, and the name (with the unread dot) under it. */
@Composable
private fun PinnedChat(row: ChatRow, selected: Boolean, avatar: Dp, width: Dp, menuOpen: Boolean, needsYou: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pointer = remember { HoverPointer() }
    val unread = row.unread && !selected
    val state = stringResource(
        when {
            needsYou && row.working && unread -> Res.string.needs_you_pinned_unread_working
            needsYou && row.working -> Res.string.needs_you_pinned_working
            needsYou && unread -> Res.string.needs_you_pinned_unread
            needsYou -> Res.string.needs_you_pinned
            row.working && unread -> Res.string.home_pinned_unread_working
            row.working -> Res.string.home_pinned_working
            unread -> Res.string.home_pinned_unread
            else -> Res.string.home_pinned
        },
    )
    val fill = when {
        selected || menuOpen -> colors.sidebarAccent
        hovered && desktop -> colors.sidebarHover
        else -> Color.Transparent
    }
    Column(
        modifier
            .width(width)
            .clip(RoundedCornerShape(Nadi2Radius.row))
            .background(fill)
            .hoverable(interaction)
            .followedByAvatars(pointer)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                stateDescription = state
            }
            .padding(vertical = if (desktop) Nadi2Spacing.sm else Nadi2Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            HoverFollow(pointer) { ChatAvatar(row, avatar, working = row.working) }
            if (needsYou) NeedsYouDot(fill.compositeOver(colors.background), Modifier.align(Alignment.TopEnd).offset(x = if (desktop) 2.dp else 0.dp, y = if (desktop) (-2).dp else 0.dp))
        }
        Spacer(Modifier.height(if (desktop) 6.dp else Nadi2Spacing.sm))
        Row(Modifier.padding(horizontal = Nadi2Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.name,
                Modifier.weight(1f, fill = false),
                color = colors.foreground,
                style = if (desktop) type.secondary else type.secondary.copy(fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (unread) {
                Spacer(Modifier.width(if (desktop) Nadi2Spacing.xxs else Nadi2Spacing.xs))
                UnreadDot()
            }
        }
    }
}
