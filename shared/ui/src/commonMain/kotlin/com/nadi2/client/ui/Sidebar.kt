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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/** Width of the computer's left icon bar. It clears the window's traffic lights at its top. */
val RailWidth = 76.dp

/** Width of the second sidebar while it shows the chat list. */
val SidebarWidth = 300.dp

/** Width of the second sidebar while it shows the Settings sections. */
val SectionsSidebarWidth = 220.dp

private val RailItemWidth = 62.dp

/** One place in the icon bar: where it leads, its label under the icon, and the icon. */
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

/**
 * The computer's left icon bar. It always stays. The window's traffic lights sit at its top; the
 * places ([RailTopItems]) follow, then at the bottom Connect, Settings and the profile avatar,
 * which opens Settings too. The chosen place gets a rounded fill.
 */
@Composable
fun AppRail(selected: Destination, account: Account, onSelect: (Destination) -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val railLabel = stringResource(Res.string.rail_label)
    Column(
        modifier.width(RailWidth).fillMaxHeight().background(colors.rail).selectableGroup().semantics { contentDescription = railLabel },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LocalWindowChrome.current.dragArea(Modifier.fillMaxWidth().height(Nadi2Layout.topBarHeight)) {}
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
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
        Spacer(Modifier.height(Nadi2Spacing.md))
    }
}

/** One place in the icon bar: the icon with its label under it, as a tab. */
@Composable
private fun RailButton(item: RailItem, selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val tint = if (selected) colors.foreground else colors.mutedForeground
    Column(
        Modifier
            .width(RailItemWidth)
            .clip(RoundedCornerShape(Nadi2Radius.row))
            .background(if (selected) colors.railAccent else if (hovered) colors.accent else Color.Transparent)
            .hoverable(interaction)
            .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick)
            .padding(top = 7.dp, bottom = 6.dp, start = 2.dp, end = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Nadi2Icon(item.icon, 20.dp, tint)
        Text(
            stringResource(item.label),
            color = tint,
            style = Nadi2Theme.type.footnote.copy(lineHeight = Nadi2Theme.type.footnote.fontSize),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** The signed-in person's avatar at the foot of the icon bar, named in a tooltip; it opens Settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileButton(account: Account, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val gap = with(LocalDensity.current) { Nadi2Spacing.xs.roundToPx() }
    val position = remember(gap) { EndOfAnchor(gap) }
    TooltipBox(
        positionProvider = position,
        tooltip = { PlainTooltip(containerColor = colors.foreground, contentColor = colors.background) { Text(account.displayName, style = Nadi2Theme.type.caption) } },
        state = rememberTooltipState(),
    ) {
        Box(
            Modifier
                .size(Nadi2Layout.touchTarget)
                .clip(RoundedCornerShape(Nadi2Radius.row))
                .background(if (hovered) colors.accent else Color.Transparent)
                .hoverable(interaction)
                .clickable(interaction, indication = null, role = Role.Button, onClickLabel = stringResource(Res.string.settings_open), onClick = onClick)
                .semantics { contentDescription = account.displayName },
            contentAlignment = Alignment.Center,
        ) { PersonAvatar(account.displayName, 30.dp) }
    }
}

/**
 * The second sidebar, beside the icon bar: [width] when [expanded], gone when collapsed. Only
 * collapsing and expanding animate; a new [width] (another place chosen in the icon bar) applies
 * at once. [content] is laid out at full width meanwhile, so its text is cut, not squeezed.
 */
@Composable
fun SecondSidebar(expanded: Boolean, width: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shown by animateFloatAsState(if (expanded) 1f else 0f, tween(Nadi2Motion.PANEL_MS), label = "second sidebar")
    if (shown == 0f && !expanded) return
    Box(modifier.width(width * shown).fillMaxHeight().background(Nadi2Theme.colors.sidebar).clipToBounds()) {
        Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(width).fillMaxHeight()) { content() }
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
