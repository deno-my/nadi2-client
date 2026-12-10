package com.nadi2.client.ui

import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_bots
import com.nadi2.client.ui.resources.rail_artifacts
import com.nadi2.client.ui.resources.rail_connect
import com.nadi2.client.ui.resources.rail_label
import com.nadi2.client.ui.resources.rail_usage
import com.nadi2.client.ui.resources.settings_open
import com.nadi2.client.ui.resources.settings_title
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/** Width of the computer's left icon bar, under the window's top strip. */
val RailWidth = 52.dp

/** Width of the second sidebar while it shows the chat list. */
val SidebarWidth = 300.dp

/** Width of the second sidebar while it shows the Settings sections. */
val SectionsSidebarWidth = 220.dp

/** The space above a panel's large title (Bots, Settings, a section's name). */
val PanelTitleTop = 20.dp

private val RailButtonSize = 36.dp

/** One place in the icon bar: where it leads, its name (the tooltip), and the icon. */
@Immutable
data class RailItem(val destination: Destination, val label: StringResource, val icon: ImageVector)

/** The icon bar's top group, in order. New places go here. */
val RailTopItems: List<RailItem> = listOf(
    RailItem(Destination.CHATS, Res.string.home_bots, Nadi2Icons.Bot),
    RailItem(Destination.ARTIFACTS, Res.string.rail_artifacts, Nadi2Icons.Layers),
    RailItem(Destination.USAGE, Res.string.rail_usage, Nadi2Icons.ChartColumn),
)

/** The icon bar's bottom group, above the profile avatar. */
val RailBottomItems: List<RailItem> = listOf(
    RailItem(Destination.CONNECT, Res.string.rail_connect, Nadi2Icons.Plug),
    RailItem(Destination.SETTINGS, Res.string.settings_title, Nadi2Icons.Settings),
)

/** The icon [destination] has in the icon bar. */
val Destination.railIcon: ImageVector
    get() = (RailTopItems + RailBottomItems).first { it.destination == this }.icon

/** The width of the second sidebar for [destination], or zero when it has none. */
fun secondSidebarWidth(destination: Destination): Dp = when (destination) {
    Destination.CHATS -> SidebarWidth
    Destination.SETTINGS -> SectionsSidebarWidth
    else -> 0.dp
}

/** A panel of the computer's window: rounded, in the page colour, with no outline. */
@Composable
fun Modifier.panel(): Modifier = clip(RoundedCornerShape(Nadi2Radius.panel)).background(Nadi2Theme.colors.background)

/**
 * The strip across the top of the computer's window, in the window's own colour. On a Mac it
 * takes the title bar's place: the traffic lights sit at its start, and the window is dragged by
 * it. After the lights comes the sidebar button ([onToggleSidebar]; none on pages that have no
 * list to collapse), then [title], which starts over the page's panel at [titleStart] or right
 * after the button when the list is collapsed. [trailing] sits at the far end.
 */
@Composable
fun WindowStrip(
    titleStart: Dp,
    modifier: Modifier = Modifier,
    sidebarOpen: Boolean = true,
    onToggleSidebar: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
    title: @Composable () -> Unit = {},
) {
    val chrome = LocalWindowChrome.current
    val buttonStart = if (chrome.titleBarInset > 0.dp) chrome.titleBarInset + Nadi2Spacing.xs else Nadi2Spacing.sm + Nadi2Spacing.xxs
    val afterButton = if (onToggleSidebar != null) buttonStart + Nadi2Layout.controlHeight + Nadi2Spacing.sm else buttonStart
    chrome.dragArea(modifier.fillMaxWidth().height(Nadi2Layout.windowStripHeight)) {
        Box(Modifier.fillMaxSize()) {
            if (onToggleSidebar != null) {
                SidebarToggleButton(listOpen = sidebarOpen, onClick = onToggleSidebar, Modifier.align(Alignment.CenterStart).padding(start = buttonStart))
            }
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = titleStart.coerceAtLeast(afterButton), end = Nadi2Layout.touchTarget + Nadi2Spacing.lg),
            ) { title() }
            Row(
                Modifier.align(Alignment.CenterEnd).padding(end = Nadi2Layout.panelGap + Nadi2Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xxs),
                content = trailing,
            )
        }
    }
}

/**
 * The computer's left icon bar, under the top strip. It always stays, and has icons only: each
 * place ([RailTopItems]) names itself in a tooltip. At the bottom are Connect, Settings and the
 * profile avatar, which opens Settings too. The chosen place gets a rounded fill.
 */
@Composable
fun AppRail(selected: Destination, account: Account, onSelect: (Destination) -> Unit, modifier: Modifier = Modifier) {
    val railLabel = stringResource(Res.string.rail_label)
    Column(
        modifier.width(RailWidth).fillMaxHeight().selectableGroup().semantics { contentDescription = railLabel },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = Nadi2Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
        ) {
            RailTopItems.forEach { item -> RailButton(item, item.destination == selected) { onSelect(item.destination) } }
        }
        Column(
            Modifier.padding(top = Nadi2Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
        ) {
            RailBottomItems.forEach { item -> RailButton(item, item.destination == selected) { onSelect(item.destination) } }
            ProfileButton(account) { onSelect(Destination.SETTINGS) }
        }
        Spacer(Modifier.height(Nadi2Spacing.xs))
    }
}

/** One place in the icon bar: its icon as a tab, named in a tooltip. */
@Composable
private fun RailButton(item: RailItem, selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val label = stringResource(item.label)
    RailTooltip(label) {
        Box(
            Modifier
                .size(RailButtonSize)
                .clip(RoundedCornerShape(Nadi2Radius.inset))
                .background(if (selected) colors.railAccent else if (hovered) colors.accent else Color.Transparent)
                .hoverable(interaction)
                .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Nadi2Icon(item.icon, 20.dp, if (selected) colors.foreground else colors.mutedForeground) }
    }
}

/** The signed-in person's avatar at the foot of the icon bar, named in a tooltip; it opens Settings. */
@Composable
private fun ProfileButton(account: Account, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    RailTooltip(account.displayName) {
        Box(
            Modifier
                .size(RailButtonSize)
                .clip(RoundedCornerShape(Nadi2Radius.inset))
                .background(if (hovered) colors.accent else Color.Transparent)
                .hoverable(interaction)
                .clickable(interaction, indication = null, role = Role.Button, onClickLabel = stringResource(Res.string.settings_open), onClick = onClick)
                .semantics { contentDescription = account.displayName },
            contentAlignment = Alignment.Center,
        ) { PersonAvatar(account.displayName, 26.dp) }
    }
}

/** Names an item of the icon bar when the pointer rests on it, just past the bar's edge. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RailTooltip(text: String, content: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val gap = with(LocalDensity.current) { Nadi2Spacing.sm.roundToPx() }
    val position = remember(gap) { EndOfAnchor(gap) }
    TooltipBox(
        positionProvider = position,
        tooltip = { PlainTooltip(containerColor = colors.foreground, contentColor = colors.background) { Text(text, style = Nadi2Theme.type.caption) } },
        state = rememberTooltipState(),
        content = content,
    )
}

/**
 * The second sidebar, a panel beside the icon bar: [width] wide plus the gap to the page's panel
 * when [shown] is 1, gone at 0, and cut (not squeezed) in between, as it collapses or expands.
 */
@Composable
fun SecondSidebar(shown: Float, width: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (shown <= 0f) return
    Box(modifier.width((width + Nadi2Layout.panelGap) * shown).fillMaxHeight().clipToBounds()) {
        Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(width).fillMaxHeight().panel()) { content() }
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
