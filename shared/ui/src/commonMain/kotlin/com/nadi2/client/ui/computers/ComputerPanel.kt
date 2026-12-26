package com.nadi2.client.ui.computers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.computers.BotComputerState
import com.nadi2.client.data.computers.ComputerStatus
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.botpc_beside
import com.nadi2.client.ui.resources.botpc_close
import com.nadi2.client.ui.resources.botpc_full
import com.nadi2.client.ui.resources.botpc_in_control
import com.nadi2.client.ui.resources.botpc_more
import com.nadi2.client.ui.resources.botpc_name
import com.nadi2.client.ui.resources.botpc_needs_you
import com.nadi2.client.ui.resources.botpc_resting
import com.nadi2.client.ui.resources.botpc_screenshot
import com.nadi2.client.ui.resources.botpc_stop
import com.nadi2.client.ui.resources.botpc_working
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** The open computer on a Mac: beside the chat, or over the whole window. */
@Composable
internal fun ComputerPane(computers: BotComputers, bot: ChatRow, modifier: Modifier = Modifier) {
    LocalComputerBarMock.current?.let { return MockComputerPane(it, computers, bot, modifier) }
    val store = computers.of(bot)
    val state by store.state.collectAsStateWithLifecycle()
    WatchComputer(computers, bot, screen = true)
    var asked by remember(bot.id) { mutableStateOf<Pair<RiskyChange, String>?>(null) }
    var notice by remember(bot.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(NOTICE_MS)
        notice = null
    }
    val choices = computerChoices(computers, bot, state) { change, id -> asked = change to id }
    val name = stringResource(Res.string.botpc_name, bot.name)
    val full = computers.full
    val colors = Nadi2Theme.colors
    Column(modifier.fillMaxSize().background(if (full) colors.rail else colors.background).semantics { paneTitle = name }) {
        if (full) FullBar(computers, bot, state, name, choices, { notice = it }) else PanelBar(computers, bot, state, name, choices, { notice = it })
        val shows = state.shows(computers.live)
        val line = notice ?: failedText(state)
        if (full) {
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(if (shows == Shows.SCREEN) ScreenSurround else colors.muted),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state.status?.diskFullPercent != null) Box(Modifier.background(colors.muted).padding(12.dp)) { DiskWarning(computers, bot, state) }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (shows == Shows.SCREEN) BotScreen(computers, bot, state, Modifier.aspectRatio(state.shape)) else NoScreen(shows, state, store, computers)
                }
                line?.let { NoticeLine(it) }
            }
        } else {
            HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.paneDivider)
            Column(Modifier.weight(1f).fillMaxWidth().background(colors.muted).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                DiskWarning(computers, bot, state)
                if (shows == Shows.SCREEN) {
                    val shape = RoundedCornerShape(10.dp)
                    // The whole screen shows, also in a wide and low window.
                    Box(Modifier.weight(1f, fill = false), contentAlignment = Alignment.Center) {
                        BotScreen(computers, bot, state, Modifier.aspectRatio(state.shape).clip(shape).border(1.dp, colors.border, shape))
                    }
                } else {
                    NoScreen(shows, state, store, computers)
                }
            }
            line?.let { NoticeLine(it) }
            // A computer that is not on has nobody at work on it.
            if (shows !in ON) return@Column
            HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.paneDivider)
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotAtWork(bot, state, botWork(computers, bot), Modifier.weight(1f))
                ControlButtons(computers, bot, state)
            }
        }
    }
    RiskyQuestion(asked, state, store) { asked = null }
}

/** What shows of a computer that runs. */
internal val ON = setOf(Shows.SCREEN, Shows.CONNECTING, Shows.AGAIN, Shows.LOST)

internal val BotComputerState.shape: Float get() = status?.screenShape ?: ComputerStatus.DEFAULT_SHAPE

/** How a change or a save went, over the bottom bar. */
@Composable
internal fun NoticeLine(text: String) = Text(
    text, Modifier.fillMaxWidth().background(Nadi2Theme.colors.muted).padding(horizontal = 14.dp, vertical = Nadi2Spacing.sm).semantics { liveRegion = LiveRegionMode.Polite },
    color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.caption,
)

@Composable
private fun PanelBar(computers: BotComputers, bot: ChatRow, state: BotComputerState, name: String, choices: ComputerChoices, onNotice: (String) -> Unit) {
    val colors = Nadi2Theme.colors
    Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        Nadi2Icon(Nadi2Icons.Monitor, 16.dp, colors.mutedForeground)
        Text(
            name, Modifier.weight(1f).padding(start = 6.dp).semantics { heading() },
            color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        BarButtons(computers, bot, state, choices, onNotice)
    }
}

@Composable
private fun FullBar(computers: BotComputers, bot: ChatRow, state: BotComputerState, name: String, choices: ComputerChoices, onNotice: (String) -> Unit) {
    val colors = Nadi2Theme.colors
    val chrome = LocalWindowChrome.current
    val work = botWork(computers, bot)
    chrome.dragArea(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(Nadi2Layout.topBarHeight).padding(start = chrome.titleBarInset + 14.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val asks = state.status?.needsPerson == true
            BotAvatar(bot.color, bot.id, 26.dp, working = work.working && !state.controls && !asks, logo = bot.logoAvatar)
            Text(name, Modifier.weight(1f, fill = false).padding(start = 2.dp).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val said = when {
                asks -> listOfNotNull(stringResource(Res.string.botpc_needs_you, bot.name), work.asked).joinToString(". ")
                state.controls -> stringResource(Res.string.botpc_in_control)
                work.working -> stringResource(Res.string.botpc_working)
                else -> stringResource(Res.string.botpc_resting)
            }
            Text(said, Modifier.weight(2f).padding(start = 4.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!state.controls) choices.stop?.let { Nadi2Button(stringResource(Res.string.botpc_stop), it, variant = ButtonVariant.SECONDARY) }
            ControlButtons(computers, bot, state)
            Spacer(Modifier.width(4.dp))
            // Stop has a button of its own here.
            BarButtons(computers, bot, state, ComputerChoices(choices.awake, null, choices.restart, choices.restore), onNotice)
        }
    }
}

@Composable
internal fun BarButtons(computers: BotComputers, bot: ChatRow, state: BotComputerState, choices: ComputerChoices, onNotice: (String) -> Unit) {
    val store = computers.of(bot)
    val on = state.shows(computers.live) in ON
    val shot = rememberScreenshot(store, onNotice)
    if (on) PanelButton(Nadi2Icons.Camera, stringResource(Res.string.botpc_screenshot), enabled = !shot.taking, onClick = shot.take)
    if (choices.any) MoreButton(choices, store::keepAwake)
    if (on || computers.full) PanelButton(if (computers.full) Nadi2Icons.Minimize else Nadi2Icons.Maximize, stringResource(if (computers.full) Res.string.botpc_beside else Res.string.botpc_full)) { computers.full = !computers.full }
    PanelButton(Nadi2Icons.X, stringResource(Res.string.botpc_close), onClick = computers::close)
}

@Composable
private fun MoreButton(choices: ComputerChoices, onAwake: (Int) -> Unit) {
    val menus = LocalMenuHost.current
    val label = stringResource(Res.string.botpc_more)
    val items = computerMenu(choices, onAwake)
    var anchor by remember { mutableStateOf(Rect.Zero) }
    val opened = menus.request?.key == MENU_KEY
    PanelButton(
        Nadi2Icons.Ellipsis, label,
        Modifier.onGloballyPositioned { anchor = it.boundsInRoot() }.then(if (opened) Modifier.clip(RoundedCornerShape(8.dp)).background(Nadi2Theme.colors.accent) else Modifier),
    ) { menus.open(MenuRequest(label, items, anchor, key = MENU_KEY, roomy = true)) }
}

private const val MENU_KEY = "bot-computer"

@Composable
internal fun PanelButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Nadi2IconButton(icon, label, onClick, modifier, tint = Nadi2Theme.colors.mutedForeground, iconSize = 16.dp, size = 28.dp, square = true, enabled = enabled)

/** The open computer over the whole window. Escape puts it back beside the chat, unless the person uses the computer, which has that key too. */
@Composable
internal fun FullComputer(computers: BotComputers, bot: ChatRow) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    ComputerPane(
        computers, bot,
        Modifier.focusRequester(focus).onKeyEvent {
            if (it.key != Key.Escape || it.type != KeyEventType.KeyDown || computers.of(bot).state.value.controls) return@onKeyEvent false
            computers.full = false
            true
        }.focusable(),
    )
}

/** How long the line under the screen stays up. */
internal const val NOTICE_MS = 4_000L
