package com.nadi2.client.ui

import androidx.compose.foundation.layout.offset
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.resources.needs_you
import com.nadi2.client.ui.needsyou.NeedsYouDot
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.HoverLabel
import com.nadi2.client.ui.components.HoverLabelPlace
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.boards_title
import com.nadi2.client.ui.resources.account_menu
import com.nadi2.client.ui.resources.page_pins_title
import com.nadi2.client.ui.resources.page_shared_tab
import com.nadi2.client.ui.resources.place_bots
import com.nadi2.client.ui.resources.rail_artifacts
import com.nadi2.client.ui.resources.rail_connect
import com.nadi2.client.ui.resources.rail_label
import com.nadi2.client.ui.resources.rail_usage
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.resources.space_settings
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import com.nadi2.client.ui.updates.LocalAppUpdates
import com.nadi2.client.ui.updates.UpdateRailButton

/** Width of the computer's left icon bar, under the window's top strip. */
val RailWidth = 52.dp

/** The chat list's default width, beside the chat in the Bots split panel. */
val SidebarWidth = 320.dp

/** The Settings sections' default width, beside the page in the Settings split panel. */
val SectionsSidebarWidth = 320.dp

/** The width of the boards beside the open one. */
val BoardsSidebarWidth = 264.dp

/** The space above a panel's large title (Bots, Settings, a section's name). */
val PanelTitleTop = 20.dp

internal val RailButtonSize = 36.dp

/** One place in the icon bar: where it leads, its name (the tooltip), and the icon. */
@Immutable
data class RailItem(val destination: Destination, val label: StringResource, val icon: ImageVector)

/** The icon bar's top group, in order. New places go here. */
val RailTopItems: List<RailItem> = listOf(
    RailItem(Destination.CHATS, Res.string.place_bots, Nadi2Icons.Bot),
    RailItem(Destination.PAGES, Res.string.page_pins_title, Nadi2Icons.FileText),
    RailItem(Destination.ARTIFACTS, Res.string.rail_artifacts, Nadi2Icons.Layers),
    RailItem(Destination.BOARDS, Res.string.boards_title, Nadi2Icons.ClipboardList),
    RailItem(Destination.CONNECT, Res.string.rail_connect, Nadi2Icons.Blocks),
    RailItem(Destination.USAGE, Res.string.rail_usage, Nadi2Icons.ChartColumn),
    RailItem(Destination.SPACE_SETTINGS, Res.string.space_settings, Nadi2Icons.SlidersHorizontal),
)

/** The icon bar's bottom group, above the profile avatar. */
val RailBottomItems: List<RailItem> = listOf(
    RailItem(Destination.SHARED_PAGES, Res.string.page_shared_tab, Nadi2Icons.Inbox),
    RailItem(Destination.SETTINGS, Res.string.settings_title, Nadi2Icons.Settings),
)

/** The places of pages, which are there only with a server that lists them. A computer has both, a phone has the second in the first, and a tablet has neither. */
internal val PagePlaces: Set<Destination> = setOf(Destination.PAGES, Destination.SHARED_PAGES)

/** Those of [PagePlaces] that a server with [routes] has something for. */
internal fun pagePlacesOn(routes: Set<ServerRoute>): Set<Destination> = if (ServerRoute.READ_PAGE !in routes) emptySet() else setOfNotNull(
    Destination.PAGES.takeIf { ServerRoute.PAGES in routes },
    Destination.SHARED_PAGES.takeIf { ServerRoute.PAGE_REVIEWS in routes },
)

/** The icon [destination] has on a computer: the icon bar's, or the person's for the profile, which is not in it. */
val Destination.railIcon: ImageVector
    get() = (RailTopItems + RailBottomItems).firstOrNull { it.destination == this }?.icon ?: Nadi2Icons.CircleUser

/** The default width of the second sidebar (the split panel's left pane) for [destination], or zero when it has none. */
fun secondSidebarWidth(destination: Destination): Dp = when (destination) {
    Destination.CHATS, Destination.PAGES, Destination.SHARED_PAGES -> SidebarWidth
    Destination.BOARDS -> BoardsSidebarWidth
    Destination.USAGE, Destination.SPACE_SETTINGS, Destination.SETTINGS -> SectionsSidebarWidth
    else -> 0.dp
}

/** A panel of the computer's window: rounded, in the page colour, with no outline. */
@Composable
fun Modifier.panel(): Modifier = clip(RoundedCornerShape(Nadi2Radius.panel)).background(Nadi2Theme.colors.background)

/** Where the first button of the window's top strip starts: after a Mac's traffic lights. */
@Composable
internal fun windowButtonStart(): Dp = LocalWindowChrome.current.titleBarInset.let { if (it > 0.dp) it + Nadi2Spacing.xs else Nadi2Spacing.sm + Nadi2Spacing.xxs }

/**
 * The strip across the top of the computer's window, in the window's own colour. On a Mac it
 * takes the title bar's place: the traffic lights sit at its start, and the window is dragged by
 * it. After the lights comes the sidebar button ([onToggleSidebar]; none on pages that have no
 * list to collapse), then [title], which starts over the page's panel at [titleStart] or right
 * after the button when the list is collapsed. [trailing] sits at the far end. With several Spaces
 * their [tabs] have the strip, at the same place on every page, and there is no title.
 */
@Composable
fun WindowStrip(
    titleStart: Dp,
    modifier: Modifier = Modifier,
    sidebarOpen: Boolean = true,
    onToggleSidebar: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
    tabs: (@Composable () -> Unit)? = null,
    title: @Composable () -> Unit = {},
) {
    val chrome = LocalWindowChrome.current
    val buttonStart = windowButtonStart()
    val afterButton = if (onToggleSidebar != null) buttonStart + Nadi2Theme.dimens.iconButton + Nadi2Spacing.sm else buttonStart
    chrome.dragArea(modifier.fillMaxWidth().height(Nadi2Layout.windowStripHeight)) {
        Box(Modifier.fillMaxSize()) {
            if (onToggleSidebar != null) {
                SidebarToggleButton(listOpen = sidebarOpen, onClick = onToggleSidebar, Modifier.align(Alignment.CenterStart).padding(start = buttonStart))
            }
            // Room is left at the end to drag the window by, however many Spaces there are.
            if (tabs != null) Box(
                Modifier.fillMaxSize().padding(start = buttonStart + Nadi2Theme.dimens.iconButton + Nadi2Spacing.xxs, end = Nadi2Layout.touchTarget + Nadi2Spacing.lg),
                contentAlignment = Alignment.BottomStart,
            ) { tabs() } else Box(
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
 * place names itself in a tooltip. First come the places of the Space that shows ([RailTopItems]).
 * At the bottom, under a short line, is what is the person's in every Space: a ring for each linked AI
 * subscription ([LimitRingButton]), what others shared, Settings and the profile avatar, which opens the
 * account menu. The chosen place gets a rounded fill. The places in [hidden] are left out.
 */
@Composable
fun AppRail(selected: Destination, account: Account, onSelect: (Destination) -> Unit, modifier: Modifier = Modifier, usage: UsageUiState = UsageUiState(), menu: AccountMenuActions = AccountMenuActions(), /** A card waits for the person in any Space: Chats has the red dot. */ needsYou: Boolean = false, hidden: Set<Destination> = emptySet()) {
    val colors = Nadi2Theme.colors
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
            RailTopItems.filter { it.destination !in hidden }.forEach { item -> RailButton(item, item.destination == selected, needsYou && item.destination == Destination.CHATS) { onSelect(item.destination) } }
        }
        Column(
            Modifier.padding(top = Nadi2Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
        ) {
            // The places above are of the Space that shows, and what is under the line is the person's in all of them.
            Box(Modifier.padding(bottom = 5.dp).size(width = 20.dp, height = 1.dp).background(colors.input))
            for (plan in usage.limits) if (plan.windows.isNotEmpty()) key(plan.credentialId) { LimitRingButton(plan, menu.onUsage) }
            RailBottomItems.filter { it.destination !in hidden }.forEach { item -> RailButton(item, item.destination == selected) { onSelect(item.destination) } }
            LocalAppUpdates.current?.let { UpdateRailButton(it) }
            ProfileButton(account, usage, menu)
        }
        Spacer(Modifier.height(Nadi2Spacing.xs))
    }
}

/** What the strip says where the Spaces' tabs stand, on what is of all of them: the search, or the person's own settings. */
@Composable
internal fun StripTitle(icon: ImageVector, title: String) = Row(
    Modifier.height(Nadi2Layout.windowStripHeight).padding(start = Nadi2Spacing.xs),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(7.dp),
) {
    Nadi2Icon(icon, 15.dp, Nadi2Theme.colors.foreground)
    Text(title, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
}

/** The bar on top of a chat while the Spaces' tabs have the window's strip: its [title], and its buttons at the end. */
@Composable
internal fun ChatBar(trailing: @Composable RowScope.() -> Unit, title: @Composable () -> Unit) = Column {
    Row(
        Modifier.fillMaxWidth().height(Nadi2Layout.windowStripHeight - Nadi2Layout.hairline).padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.sm + Nadi2Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { title() }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xxs), content = trailing)
    }
    HorizontalDivider(thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.paneDivider)
}

/** One place in the icon bar: its icon as a tab, named in a tooltip. */
@Composable
private fun RailButton(item: RailItem, selected: Boolean, needsYou: Boolean = false, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val label = stringResource(item.label)
    val waits = stringResource(Res.string.needs_you)
    HoverLabel(label, HoverLabelPlace.END) {
        Box(
            Modifier
                .size(RailButtonSize)
                .clip(RoundedCornerShape(Nadi2Radius.inset))
                .background(if (selected) colors.railAccent else if (hovered) colors.accent else Color.Transparent)
                .keyboardOutline(interaction, RoundedCornerShape(Nadi2Radius.inset))
                .hoverable(interaction)
                .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick)
                .semantics {
                    contentDescription = label
                    if (needsYou) stateDescription = waits
                },
            contentAlignment = Alignment.Center,
        ) {
            Nadi2Icon(item.icon, 20.dp, if (selected) colors.foreground else colors.mutedForeground)
            if (needsYou) NeedsYouDot(if (selected) colors.railAccent else colors.rail, Modifier.align(Alignment.TopStart).offset(x = 22.dp, y = 4.dp))
        }
    }
}

/** The signed-in person's avatar at the foot of the icon bar, named in a tooltip; it opens the account menu. */
@Composable
private fun ProfileButton(account: Account, usage: UsageUiState, menu: AccountMenuActions) = Box {
    var open by remember { mutableStateOf(false) }
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    HoverLabel(account.displayName, HoverLabelPlace.END) {
        Box(
            Modifier
                .size(RailButtonSize)
                .clip(RoundedCornerShape(Nadi2Radius.inset))
                .background(if (hovered) colors.accent else Color.Transparent)
                .hoverable(interaction)
                .clickable(interaction, indication = null, role = Role.Button, onClickLabel = stringResource(Res.string.account_menu)) {
                    menu.onOpen()
                    open = true
                }
                .semantics { contentDescription = account.displayName },
            contentAlignment = Alignment.Center,
        ) { PersonAvatar(account.displayName, 26.dp, picture = account.pictureUrl) }
    }
    AccountMenu(open, account, usage, menu) { open = false }
}

/** An outline while the keyboard is on it. A press gives it the focus too, and gets none. */
@Composable
internal fun Modifier.keyboardOutline(interaction: InteractionSource, shape: Shape): Modifier {
    val focused by interaction.collectIsFocusedAsState()
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(focused) { if (!focused) pressed = false }
    val watched = pointerInput(Unit) {
        awaitPointerEventScope { while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) pressed = true }
    }
    return if (focused && !pressed) watched.border(2.dp, Nadi2Theme.colors.link, shape) else watched
}
