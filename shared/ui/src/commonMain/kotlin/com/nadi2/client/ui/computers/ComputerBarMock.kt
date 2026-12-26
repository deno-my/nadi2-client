package com.nadi2.client.ui.computers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.computers.BotComputerState
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.panel
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.botpc_busy
import com.nadi2.client.ui.resources.botpc_close
import com.nadi2.client.ui.resources.botpc_full
import com.nadi2.client.ui.resources.botpc_hand_back
import com.nadi2.client.ui.resources.botpc_in_control
import com.nadi2.client.ui.resources.botpc_more
import com.nadi2.client.ui.resources.botpc_name
import com.nadi2.client.ui.resources.botpc_needs_you
import com.nadi2.client.ui.resources.botpc_other_control
import com.nadi2.client.ui.resources.botpc_resting
import com.nadi2.client.ui.resources.botpc_screenshot
import com.nadi2.client.ui.resources.botpc_take
import com.nadi2.client.ui.resources.botpc_working
import com.nadi2.client.ui.resources.computer_answer_done
import com.nadi2.client.ui.resources.computer_answer_skip
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

// A MOCKUP, for pictures only: the computer panel with one bar at its top. The app never sets
// [LocalComputerBarMock], so nothing here runs in it. To be replaced once the design is agreed.

/** [chatWidth] is the chat's width beside the computer; [fullAtTop] puts the full window's bar in the title bar's place, not under it. */
class ComputerBarMock(val chatWidth: Dp, val fullAtTop: Boolean = false)

val LocalComputerBarMock = staticCompositionLocalOf<ComputerBarMock?> { null }

private val BarHeight = 44.dp
private val BarButtonHeight = 28.dp

/** Less room than this shows too little of the status to be worth it. */
private val StatusMinWidth = 64.dp

/** The same for the name. */
private val NameMinWidth = 48.dp

/** In a narrower bar the camera and the full window would move into the menu, so that the longest Malay buttons and Close fit. Only the sheet draws that. */
private val AllButtonsMinWidth = 420.dp

@Composable
internal fun MockComputerPane(mock: ComputerBarMock, computers: BotComputers, bot: ChatRow, modifier: Modifier) {
    val store = computers.of(bot)
    val state by store.state.collectAsStateWithLifecycle()
    WatchComputer(computers, bot, screen = true)
    var notice by remember(bot.id) { mutableStateOf<String?>(null) }
    val choices = computerChoices(computers, bot, state) { _, _ -> }
    val name = stringResource(Res.string.botpc_name, bot.name)
    val full = computers.full
    val shows = state.shows(computers.live)
    val colors = Nadi2Theme.colors
    val chrome = LocalWindowChrome.current
    val gap = Nadi2Layout.panelGap
    val bar: @Composable (Modifier) -> Unit = { at ->
        val (status, loud) = status(computers, bot, state)
        Bar(name, status.takeIf { shows in ON }, loud, at) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ControlButtons(computers, bot, state, height = BarButtonHeight) }
            Spacer(Modifier.width(4.dp))
            BarButtons(computers, bot, state, choices) { notice = it }
        }
    }
    Column(modifier.fillMaxSize().background(if (full) colors.rail else colors.background).semantics { paneTitle = name }) {
        // The bar keeps its place in the window: the title bar's strip stays above it.
        if (full && mock.fullAtTop) chrome.dragArea(Modifier.fillMaxWidth()) { bar(Modifier.padding(start = chrome.titleBarInset, end = gap)) }
        else if (full) chrome.dragArea(Modifier.fillMaxWidth().height(Nadi2Layout.windowStripHeight)) {}
        Column(if (full) Modifier.weight(1f).padding(start = gap, end = gap, bottom = gap).panel() else Modifier.weight(1f)) {
            if (!full || !mock.fullAtTop) {
                bar(Modifier)
                HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.paneDivider)
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().background(if (full && shows == Shows.SCREEN) ScreenSurround else colors.muted).padding(if (full) 0.dp else 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DiskWarning(computers, bot, state)
                if (shows == Shows.SCREEN) {
                    val shape = RoundedCornerShape(10.dp)
                    Box(Modifier.weight(1f, fill = false), contentAlignment = Alignment.Center) {
                        BotScreen(computers, bot, state, Modifier.aspectRatio(state.shape).then(if (full) Modifier else Modifier.clip(shape).border(1.dp, colors.border, shape)))
                    }
                } else {
                    NoScreen(shows, state, store, computers)
                }
            }
            (notice ?: failedText(state))?.let { NoticeLine(it) }
        }
    }
}

/** How the bot and its computer stand in one line, and whether it asks something of the person. */
@Composable
private fun status(computers: BotComputers, bot: ChatRow, state: BotComputerState): Pair<String, Boolean> {
    val work = botWork(computers, bot)
    val busyBot = state.status?.busyBot
    val asks = state.status?.needsPerson == true
    return when {
        asks -> listOfNotNull(stringResource(Res.string.botpc_needs_you, bot.name), work.asked).joinToString(". ")
        state.controls -> stringResource(Res.string.botpc_in_control)
        state.status?.controlledByOther == true -> stringResource(Res.string.botpc_other_control)
        work.working -> work.line ?: stringResource(Res.string.botpc_working)
        busyBot != null -> stringResource(Res.string.botpc_busy, busyBot)
        else -> stringResource(Res.string.botpc_resting)
    } to asks
}

/** The buttons are always whole. The status gives way first, then the name. */
@Composable
private fun Bar(name: String, status: String?, loud: Boolean, modifier: Modifier = Modifier, buttons: @Composable RowScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val nameStyle = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium)
    val statusStyle = Nadi2Theme.type.secondary
    Row(modifier.fillMaxWidth().height(BarHeight).padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val iconShows = maxWidth >= 16.dp
            val nameShows = maxWidth - IconWidth >= NameMinWidth
            val room = maxWidth - IconWidth - widthOf(name, nameStyle) - StatusGap
            val statusShows = status != null && room >= minOf(StatusMinWidth, widthOf(status, statusStyle))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (iconShows) Nadi2Icon(Nadi2Icons.Monitor, 16.dp, colors.mutedForeground)
                if (nameShows) Text(name, Modifier.weight(1f, fill = false).padding(start = IconWidth - 16.dp).semantics { heading() }, color = colors.foreground, style = nameStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (statusShows) Text(status!!, Modifier.padding(start = StatusGap).width(minOf(room, widthOf(status, statusStyle))), color = if (loud) colors.foreground else colors.mutedForeground, style = statusStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(4.dp))
        buttons()
    }
}

private val IconWidth = 26.dp
private val StatusGap = 10.dp

@Composable
private fun widthOf(text: String, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val width = remember(text, style) { measurer.measure(text, style, maxLines = 1).size.width }
    return with(LocalDensity.current) { width.toDp() } + 1.dp
}

/** The bar in each state at each of [widths], to see that its words fit. */
@Composable
fun ComputerBarMockSheet(bot: String, widths: List<Dp>) = Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val name = stringResource(Res.string.botpc_name, bot)
    for (width in widths) {
        Text("${width.value.toInt()} pt", color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
        for (state in 0..2) Box(Modifier.width(width).clip(RoundedCornerShape(8.dp)).background(Nadi2Theme.colors.background)) {
            Bar(name, stringResource(listOf(Res.string.botpc_resting, Res.string.botpc_in_control, Res.string.botpc_needs_you)[state], bot), loud = state == 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { when (state) {
                    0 -> Nadi2Button(stringResource(Res.string.botpc_take), {}, height = BarButtonHeight)
                    1 -> Nadi2Button(stringResource(Res.string.botpc_hand_back), {}, height = BarButtonHeight)
                    else -> {
                        Nadi2Button(stringResource(Res.string.computer_answer_skip), {}, variant = ButtonVariant.SECONDARY, height = BarButtonHeight)
                        Nadi2Button(stringResource(Res.string.computer_answer_done), {}, height = BarButtonHeight)
                    }
                } }
                Spacer(Modifier.width(4.dp))
                if (width >= AllButtonsMinWidth) PanelButton(Nadi2Icons.Camera, stringResource(Res.string.botpc_screenshot)) {}
                PanelButton(Nadi2Icons.Ellipsis, stringResource(Res.string.botpc_more)) {}
                if (width >= AllButtonsMinWidth) PanelButton(Nadi2Icons.Maximize, stringResource(Res.string.botpc_full)) {}
                PanelButton(Nadi2Icons.X, stringResource(Res.string.botpc_close)) {}
            }
        }
    }
}
