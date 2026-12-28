package com.nadi2.client.ui.computers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.computers.BotComputerState
import com.nadi2.client.data.computers.ComputerStatus
import com.nadi2.client.ui.ChatTitle
import com.nadi2.client.ui.components.HoverLabel
import com.nadi2.client.ui.components.HoverLabelPlace
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.overKeyboard
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.header
import com.nadi2.client.ui.pages.ChatWidthBesidePage
import com.nadi2.client.ui.panel
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.botpc_beside
import com.nadi2.client.ui.resources.botpc_close
import com.nadi2.client.ui.resources.botpc_full
import com.nadi2.client.ui.resources.botpc_hide_chat
import com.nadi2.client.ui.resources.botpc_more
import com.nadi2.client.ui.resources.botpc_name
import com.nadi2.client.ui.resources.botpc_screenshot
import com.nadi2.client.ui.resources.botpc_show_chat
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.windowButtonStart
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** The open computer on a Mac: beside the chat, or over the whole window. Its bar and buttons stand in the same place in both. */
@Composable
internal fun ComputerPane(computers: BotComputers, bot: ChatRow, modifier: Modifier = Modifier) {
    val store = computers.of(bot)
    val state by store.state.collectAsStateWithLifecycle()
    WatchComputer(computers, bot, screen = true)
    var asked by remember(bot.id) { mutableStateOf<Pair<RiskyChange, String>?>(null) }
    LaunchedEffect(computers.notice) {
        if (computers.notice == null) return@LaunchedEffect
        delay(NOTICE_MS)
        computers.notice = null
    }
    val choices = computerChoices(computers, bot, state) { change, id -> asked = change to id }
    val name = stringResource(Res.string.botpc_name, bot.name)
    val full = computers.full
    val shows = state.shows(computers.live)
    val colors = Nadi2Theme.colors
    val gap = Nadi2Layout.panelGap
    // The open chat shows where this leaves room: nothing is drawn over it.
    val chat = computers.chatShown
    val around = when {
        !full -> Modifier.background(colors.background)
        chat -> Modifier
        else -> Modifier.background(colors.rail)
    }
    val panel = when {
        !full -> Modifier
        chat -> Modifier.padding(start = gap + ChatWidthBesidePage + Nadi2Layout.hairline, end = gap, bottom = gap)
            .clip(RoundedCornerShape(topEnd = Nadi2Radius.panel, bottomEnd = Nadi2Radius.panel)).background(colors.background)
        else -> Modifier.padding(start = gap, end = gap, bottom = gap).panel()
    }
    Column(modifier.fillMaxSize().then(around).semantics { paneTitle = name }) {
        // The window's top strip keeps its place, so no button moves between the two. The row over it is the clock's.
        if (full) Spacer(Modifier.fillMaxWidth().background(colors.rail).windowInsetsTopHeight(LocalWindowChrome.current.topInsets()))
        if (full) LocalWindowChrome.current.dragArea(Modifier.fillMaxWidth().height(Nadi2Layout.windowStripHeight).background(colors.rail)) { ChatSwitch(computers, bot) }
        Column(Modifier.weight(1f).then(if (full) Modifier.overKeyboard() else Modifier).then(panel)) {
            ComputerBar(computers, bot, state, name, choices)
            HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.paneDivider)
            if (full && shows == Shows.SCREEN) {
                if (state.status?.diskFullPercent != null) Box(Modifier.background(colors.muted).padding(14.dp)) { DiskWarning(computers, bot, state) }
                Box(Modifier.weight(1f).fillMaxWidth().background(ScreenSurround), contentAlignment = Alignment.Center) {
                    BotScreen(computers, bot, state, Modifier.aspectRatio(state.shape))
                }
            } else {
                Column(Modifier.weight(1f).fillMaxWidth().background(colors.muted).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                    DiskWarning(computers, bot, state)
                    if (shows == Shows.SCREEN) {
                        val shape = RoundedCornerShape(10.dp)
                        // The whole screen shows, also in a wide and low window.
                        Box(Modifier.weight(1f, fill = false), contentAlignment = Alignment.Center) {
                            BotScreen(computers, bot, state, Modifier.aspectRatio(state.shape).clip(shape).border(1.dp, colors.border, shape))
                        }
                    } else {
                        NoScreen(shows, state, store, computers, choices.erase)
                    }
                }
            }
            (computers.notice ?: failedText(state))?.let { NoticeLine(it) }
        }
    }
    RiskyQuestion(asked, state, store) { asked = null }
}

/** Shows and hides the chat in the full window, where the chat list's button is in the window. The chat's name stands beside it. */
@Composable
private fun ChatSwitch(computers: BotComputers, bot: ChatRow) {
    if (!computers.chatFits) return
    val colors = Nadi2Theme.colors
    val shown = computers.chatShown
    val label = stringResource(if (shown) Res.string.botpc_hide_chat else Res.string.botpc_show_chat)
    Row(Modifier.fillMaxHeight().padding(start = windowButtonStart()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        HoverLabel(label, if (shown) HoverLabelPlace.BELOW else HoverLabelPlace.END) {
            Nadi2IconButton(
                Nadi2Icons.PanelLeft, label, computers::toggleChat, if (shown) Modifier.clip(RoundedCornerShape(8.dp)).background(colors.railAccent) else Modifier,
                tint = if (shown) colors.foreground else colors.mutedForeground, square = true,
            )
        }
        if (shown) ChatTitle(bot.header(), 24.dp, null)
    }
}

/** What shows of a computer that runs. */
private val ON = setOf(Shows.SCREEN, Shows.CONNECTING, Shows.AGAIN, Shows.LOST)

private val BotComputerState.shape: Float get() = status?.screenShape ?: ComputerStatus.DEFAULT_SHAPE

/** How a change or a save went, at the bottom of the panel. */
@Composable
private fun NoticeLine(text: String) = Text(
    text, Modifier.fillMaxWidth().background(Nadi2Theme.colors.muted).padding(horizontal = 14.dp, vertical = Nadi2Spacing.sm).semantics { liveRegion = LiveRegionMode.Polite },
    color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.caption,
)

/** The one bar of the open computer: its name, how it stands, who controls it, and what can be done with it. */
@Composable
private fun ComputerBar(computers: BotComputers, bot: ChatRow, state: BotComputerState, name: String, choices: ComputerChoices) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val store = computers.of(bot)
    val on = state.shows(computers.live) in ON
    val shot = rememberScreenshot(store) { computers.notice = it }
    val saveShot = stringResource(Res.string.botpc_screenshot)
    val resize = stringResource(if (computers.full) Res.string.botpc_beside else Res.string.botpc_full)
    val resizeIcon = if (computers.full) Nadi2Icons.Minimize else Nadi2Icons.Maximize
    val resizes = on || computers.full
    val inMenu = maxWidth < ComputerMinWidth
    Row(Modifier.fillMaxWidth().height(BarHeight).padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        // A computer that is not on has nobody at work on it.
        NameAndStanding(name, if (on) standingLine(bot, state, botWork(computers, bot)) else null, loud = state.status?.needsPerson == true, Modifier.weight(1f))
        if (on) Row(Modifier.padding(horizontal = Nadi2Spacing.sm), horizontalArrangement = Arrangement.spacedBy(8.dp)) { ControlButtons(computers, bot, state, height = BarButtonHeight) }
        if (on && !inMenu) PanelButton(Nadi2Icons.Camera, saveShot, enabled = !shot.taking, onClick = shot.take)
        val moved = if (!inMenu) emptyList() else listOfNotNull(
            MenuItem(saveShot, Nadi2Icons.Camera, onClick = shot.take).takeIf { on && !shot.taking },
            MenuItem(resize, resizeIcon, onClick = computers::resize).takeIf { resizes },
        )
        if (choices.any || moved.isNotEmpty()) MoreButton(computerMenu(choices, moved, store::keepAwake))
        if (resizes && !inMenu) PanelButton(resizeIcon, resize, onClick = computers::resize)
        PanelButton(Nadi2Icons.X, stringResource(Res.string.botpc_close), onClick = computers::leave)
    }
}

/** The bar's start. The buttons after it stay whole: [status] gives way to them first, then [name]. What is cut shows in full when the pointer rests on it. */
@Composable
private fun NameAndStanding(name: String, status: String?, loud: Boolean, modifier: Modifier) = BoxWithConstraints(modifier) {
    val colors = Nadi2Theme.colors
    val nameStyle = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium)
    val statusStyle = Nadi2Theme.type.secondary
    val nameShows = maxWidth - NameStart >= NameMinWidth
    val room = maxWidth - NameStart - widthOf(name, nameStyle) - StatusGap
    val statusWidth = if (status == null) 0.dp else widthOf(status, statusStyle)
    val statusShows = status != null && room >= minOf(StatusMinWidth, statusWidth)
    HoverLabel(status.takeIf { !statusShows || room < statusWidth }, HoverLabelPlace.BELOW, long = true) {
        Row(
            Modifier.semantics {
                if (!nameShows) contentDescription = name
                if (status != null && !statusShows) stateDescription = status
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Nadi2Icon(Nadi2Icons.Monitor, BarIcon, colors.mutedForeground)
            if (nameShows) Text(name, Modifier.weight(1f, fill = false).padding(start = NameStart - BarIcon).semantics { heading() }, color = colors.foreground, style = nameStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (statusShows) Text(status, Modifier.padding(start = StatusGap).width(minOf(room, statusWidth)), color = if (loud) colors.foreground else colors.mutedForeground, style = statusStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val BarHeight = 44.dp
private val BarButtonHeight = 28.dp
private val BarIcon = 16.dp

/** Where the name starts, after the icon. */
private val NameStart = 26.dp
private val StatusGap = 10.dp

/** With less room than this, too little of the words shows to be of use. */
private val StatusMinWidth = 64.dp
private val NameMinWidth = 48.dp

/** How wide [text] is in one line. */
@Composable
private fun widthOf(text: String, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // A hair more, as rounding down would cut the last letter.
    return remember(text, style, density, measurer) { with(density) { measurer.measure(text, style, maxLines = 1).size.width.toDp() } + 1.dp }
}

@Composable
private fun MoreButton(items: List<MenuItem>) {
    val menus = LocalMenuHost.current
    val label = stringResource(Res.string.botpc_more)
    var anchor by remember { mutableStateOf(Rect.Zero) }
    val opened = menus.request?.key == MENU_KEY
    PanelButton(
        Nadi2Icons.Ellipsis, label,
        Modifier.onGloballyPositioned { anchor = it.boundsInRoot() }.then(if (opened) Modifier.clip(RoundedCornerShape(8.dp)).background(Nadi2Theme.colors.accent) else Modifier),
    ) { menus.open(MenuRequest(label, items, anchor, key = MENU_KEY, roomy = true)) }
}

private const val MENU_KEY = "bot-computer"

@Composable
private fun PanelButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Nadi2IconButton(icon, label, onClick, modifier, tint = Nadi2Theme.colors.mutedForeground, iconSize = 16.dp, size = 28.dp, square = true, enabled = enabled)

/** The open computer over the whole window. Escape puts it back beside the chat, unless the person uses the computer, which has that key too. */
@Composable
internal fun FullComputer(computers: BotComputers, bot: ChatRow) {
    val focus = remember { FocusRequester() }
    // Also as the chat is hidden, so that no key goes to a message box out of sight.
    LaunchedEffect(computers.chatShown) { if (!computers.chatShown) focus.requestFocus() }
    ComputerPane(
        computers, bot,
        Modifier.focusRequester(focus).onKeyEvent {
            if (it.key != Key.Escape || it.type != KeyEventType.KeyDown || computers.of(bot).state.value.controls) return@onKeyEvent false
            computers.resize()
            true
        }.focusable(),
    )
}

/** How long the line under the screen stays up. */
internal const val NOTICE_MS = 4_000L
