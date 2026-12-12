package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.UnreadDot
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_pinned
import com.nadi2.client.ui.resources.home_pinned_unread
import com.nadi2.client.ui.resources.home_pinned_unread_working
import com.nadi2.client.ui.resources.home_pinned_working
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.botColor
import org.jetbrains.compose.resources.stringResource

/**
 * The pinned chats at the top of the chat list: big avatars with the name below, side by side in
 * one row that scrolls sideways once they no longer fit. A few are centred, as in the mockup.
 * Each avatar carries a small pin badge, a working bot's a ring, and an unread chat a dot beside
 * its name. On a computer the avatars are smaller and the open chat ([selected]) takes the
 * selected fill.
 */
@Composable
fun PinnedChats(
    rows: List<ChatRow>,
    selected: ChatKey?,
    onOpenChat: (ChatRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dimens = Nadi2Theme.dimens
    val desktop = Nadi2Theme.isDesktop
    LazyRow(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = if (desktop) Nadi2Spacing.sm else Nadi2Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(if (desktop) Nadi2Spacing.xxs else Nadi2Spacing.xs, Alignment.CenterHorizontally),
    ) {
        items(rows, key = { "${it.kind}-${it.id}" }) { row ->
            PinnedChat(row, selected == row.key, dimens.pinnedAvatar, dimens.pinnedItemWidth, onClick = { onOpenChat(row) })
        }
    }
}

/** One pinned chat: the avatar with its pin badge, and the name (with the unread dot) under it. */
@Composable
private fun PinnedChat(row: ChatRow, selected: Boolean, avatar: Dp, width: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val unread = row.unread && !selected
    val state = stringResource(
        when {
            row.working && unread -> Res.string.home_pinned_unread_working
            row.working -> Res.string.home_pinned_working
            unread -> Res.string.home_pinned_unread
            else -> Res.string.home_pinned
        },
    )
    Column(
        modifier
            .width(width)
            .clip(RoundedCornerShape(Nadi2Radius.row))
            .background(
                when {
                    selected -> colors.sidebarAccent
                    hovered && desktop -> colors.sidebarHover
                    else -> Color.Transparent
                },
            )
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                stateDescription = state
            }
            .padding(vertical = if (desktop) Nadi2Spacing.sm else Nadi2Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(avatar)) {
            // The pin badge has the corner where the working dot would go, so only the ring shows.
            ChatAvatar(row, avatar, working = row.working)
            PinBadge(row, Modifier.align(Alignment.BottomEnd).offset(if (desktop) 3.dp else 4.dp, if (desktop) 3.dp else 2.dp))
        }
        Spacer(Modifier.height(if (desktop) 6.dp else Nadi2Spacing.sm))
        Row(Modifier.padding(horizontal = Nadi2Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.name,
                Modifier.weight(1f, fill = false),
                color = colors.foreground,
                style = if (desktop) type.caption else type.secondary.copy(fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal),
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

/** The small pin on a pinned chat's avatar: the bot's colour (the muted fill for a group), ringed by the list's background. */
@Composable
private fun PinBadge(row: ChatRow, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val size = if (desktop) 16.dp else 22.dp
    val ring = colors.background
    val bot = row.kind == ChatRow.Kind.BOT
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (bot) botColor(row.color, row.id) else colors.secondary)
            .border(2.dp, ring, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Nadi2Icon(Nadi2Icons.Pin, if (desktop) 8.dp else 11.dp, if (bot) Nadi2Brand.botEye else colors.foreground)
    }
}
