package com.nadi2.client.ui

import org.jetbrains.compose.resources.stringResource
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.resources.settings_open
import com.nadi2.client.ui.resources.home_new_bot
import com.nadi2.client.ui.resources.home_unread
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.UnreadDot
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/** Width of the expanded sidebar: the chat list. */
val SidebarWidth = 300.dp

/** Width of the collapsed sidebar: one column of icons, wide enough to clear the window's traffic lights. */
val CollapsedSidebarWidth = 76.dp

private val IconTarget = 44.dp

/**
 * The wide layout's one sidebar. Expanded it is the chat list ([chatList], which carries search,
 * the sections, and the collapse and compose buttons) with Settings and the account under it.
 * Collapsed it narrows to icons: the pinned chats, a divider, every other chat in the list's order,
 * New bot, then the gear and the account. The width animates between the two; the chat header's
 * toggle expands it again.
 */
@Composable
fun Sidebar(
    expanded: Boolean,
    icons: SidebarIcons,
    account: Account,
    /** The open chat, highlighted in both states. */
    selected: ChatKey?,
    settingsSelected: Boolean,
    onOpenChat: (ChatRow) -> Unit,
    onNewBot: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    chatList: @Composable () -> Unit,
) {
    val colors = Nadi2Theme.colors
    val width by animateDpAsState(if (expanded) SidebarWidth else CollapsedSidebarWidth, tween(Nadi2Motion.PANEL_MS), label = "sidebar width")
    Box(modifier.width(width).fillMaxHeight().background(colors.sidebar).clipToBounds()) {
        Crossfade(expanded, animationSpec = tween(Nadi2Motion.PANEL_MS), label = "sidebar content") { showList ->
            if (showList) {
                // Laid out at full width while the sidebar narrows, so the text is cut, not squeezed.
                Column(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(SidebarWidth).fillMaxHeight()) {
                    Box(Modifier.weight(1f)) { chatList() }
                    HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
                    SidebarSettingsRow(settingsSelected, onSettings)
                    SidebarAccountRow(account, onSettings)
                }
            } else {
                CollapsedSidebar(icons, account, selected, settingsSelected, onOpenChat, onNewBot, onSettings)
            }
        }
    }
}

@Composable
private fun SidebarSettingsRow(selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = Nadi2Spacing.sm, end = Nadi2Spacing.sm, top = Nadi2Spacing.sm)
            .clip(RoundedCornerShape(Nadi2Radius.row))
            .background(if (selected) colors.sidebarAccent else if (hovered) colors.accent else Color.Transparent)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .heightIn(min = IconTarget)
            .padding(horizontal = Nadi2Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Nadi2Icon(Nadi2Icons.Settings, 18.dp, if (selected) colors.foreground else colors.mutedForeground)
        Text(stringResource(Res.string.settings_title), color = colors.foreground, style = Nadi2Theme.type.body)
    }
}

@Composable
private fun SidebarAccountRow(account: Account, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(Nadi2Spacing.sm)
            .clip(RoundedCornerShape(Nadi2Radius.row))
            .background(if (hovered) colors.accent else Color.Transparent)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClickLabel = stringResource(Res.string.settings_open), onClick = onClick)
            .padding(horizontal = Nadi2Spacing.sm, vertical = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        PersonAvatar(account.displayName, 32.dp)
        Column(Modifier.weight(1f)) {
            Text(account.displayName, color = colors.foreground, style = type.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(account.email ?: account.server, color = colors.mutedForeground, style = type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CollapsedSidebar(
    icons: SidebarIcons,
    account: Account,
    selected: ChatKey?,
    settingsSelected: Boolean,
    onOpenChat: (ChatRow) -> Unit,
    onNewBot: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = Nadi2Theme.colors
    Column(Modifier.width(CollapsedSidebarWidth).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        // The window's traffic lights sit here; the toggle that expands the sidebar is in the chat header.
        LocalWindowChrome.current.dragArea(Modifier.fillMaxWidth().height(Nadi2Layout.topBarHeight)) {}
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(icons.pinned, key = { "pinned-${it.kind}-${it.id}" }) { row -> ChatIcon(row, selected == row.key, onOpenChat) }
            if (icons.pinned.isNotEmpty() && icons.others.isNotEmpty()) {
                item(key = "divider") {
                    HorizontalDivider(Modifier.width(28.dp).padding(vertical = Nadi2Spacing.xs), thickness = Nadi2Layout.hairline, color = colors.border)
                }
            }
            items(icons.others, key = { "chat-${it.kind}-${it.id}" }) { row -> ChatIcon(row, selected == row.key, onOpenChat) }
            item(key = "new-bot") {
                SidebarIcon(stringResource(Res.string.home_new_bot), selected = false, onClick = onNewBot) {
                    Box(
                        Modifier.size(32.dp).border(Nadi2Layout.hairline, colors.input, RoundedCornerShape(Nadi2Radius.row)),
                        contentAlignment = Alignment.Center,
                    ) { Nadi2Icon(Nadi2Icons.Plus, 16.dp, colors.foreground) }
                }
            }
        }
        SidebarIcon(stringResource(Res.string.settings_title), selected = settingsSelected, onClick = onSettings) {
            Nadi2Icon(Nadi2Icons.Settings, 20.dp, if (settingsSelected) colors.foreground else colors.mutedForeground)
        }
        Spacer(Modifier.height(6.dp))
        SidebarIcon(account.displayName, selected = false, onClick = onSettings) { PersonAvatar(account.displayName, 30.dp) }
        Spacer(Modifier.height(Nadi2Spacing.md))
    }
}

@Composable
private fun ChatIcon(row: ChatRow, selected: Boolean, onOpenChat: (ChatRow) -> Unit) {
    SidebarIcon(row.name, selected, unread = row.unread && !selected, onClick = { onOpenChat(row) }) { ChatAvatar(row, 32.dp) }
}

/**
 * One icon of the collapsed sidebar: a 44-point target with a hover fill, the selected fill and
 * marker, an unread dot, and its name as a tooltip and for screen readers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SidebarIcon(label: String, selected: Boolean, unread: Boolean = false, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val gap = with(LocalDensity.current) { Nadi2Spacing.xs.roundToPx() }
    val position = remember(gap) { EndOfAnchor(gap) }
    val unreadLabel = stringResource(Res.string.home_unread)
    TooltipBox(
        positionProvider = position,
        tooltip = { PlainTooltip(containerColor = colors.foreground, contentColor = colors.background) { Text(label, style = Nadi2Theme.type.caption) } },
        state = rememberTooltipState(),
    ) {
        Box(Modifier.width(CollapsedSidebarWidth).height(IconTarget)) {
            if (selected) {
                Box(Modifier.align(Alignment.CenterStart).size(3.dp, 20.dp).clip(RoundedCornerShape(2.dp)).background(colors.foreground))
            }
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(IconTarget)
                    .clip(RoundedCornerShape(Nadi2Radius.row))
                    .background(if (selected) colors.sidebarAccent else if (hovered) colors.accent else Color.Transparent)
                    .hoverable(interaction)
                    .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                    .semantics {
                        contentDescription = label
                        this.selected = selected
                        if (unread) stateDescription = unreadLabel
                    },
                contentAlignment = Alignment.Center,
            ) {
                content()
                if (unread) UnreadDot(Modifier.align(Alignment.TopEnd).padding(5.dp).border(1.5.dp, colors.sidebar, CircleShape))
            }
        }
    }
}

/** Puts a tooltip just past the anchor's end edge, centred on it, as macOS does beside an icon. */
private class EndOfAnchor(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right + gap else anchorBounds.left - gap - popupContentSize.width
        val y = anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2
        return IntOffset(x, y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}
