package com.nadi2.client.ui.computers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.computers.Awake
import com.nadi2.client.data.computers.BotComputerState
import com.nadi2.client.data.computers.ComputerAction
import com.nadi2.client.data.computers.ComputerState
import com.nadi2.client.data.computers.ComputerStatus
import com.nadi2.client.data.computers.ComputersApi
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.appApiFileUploader
import com.nadi2.client.ui.ChatScreen
import com.nadi2.client.ui.ChatTitle
import com.nadi2.client.ui.WithBotModels
import com.nadi2.client.ui.cards.ChatCards
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DialogScrim
import com.nadi2.client.ui.components.HoverLabel
import com.nadi2.client.ui.components.HoverLabelPlace
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.header
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.ChatWidthBesidePage
import com.nadi2.client.ui.panel
import com.nadi2.client.ui.rememberDictation
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.botpc_name
import com.nadi2.client.ui.resources.botpc_restart
import com.nadi2.client.ui.resources.botpc_restore
import com.nadi2.client.ui.resources.botpc_screenshot
import com.nadi2.client.ui.resources.botpc_stop
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.target
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/*
 * Mockups of erasing a bot's computer and of the chat beside a computer in the full window, for
 * pictures only: nothing in the app opens these screens, and their new words are not translated.
 */

private const val ERASE = "Erase computer"
private const val ERASE_TITLE = "Erase the computer?"
private const val ERASE_TEXT = "This deletes everything on it for good: files, installed tools and website sign-ins, for every bot that uses it. " +
    "Its saves are deleted too, so nothing can be restored. Chats, memory and files already sent to you stay."
private const val ERASE_CONFIRM = "Erase"
private const val ERASING = "Erasing the computer…"
private const val ERASING_DETAIL = "This can take a minute. The computer then starts empty."
private const val ERASE_BUSY = "The computer is in use, so it was not erased."
private const val UNFINISHED = "Could not finish erasing the computer"
private const val UNFINISHED_DETAIL = "Some of it may already be deleted. Erase it again to finish."
private const val ERASE_AGAIN = "Erase again…"
private const val SHOW_CHAT = "Show chat"
private const val HIDE_CHAT = "Hide chat"

/** How an erase goes on after the question. */
enum class EraseStep { ERASING, BUSY, UNFINISHED }

/** The menu of the computer's bar with Erase in it, under the button at [anchor]. [awake] is false for one that is not on. */
@Composable
fun EraseMenuMock(anchor: Rect, awake: Boolean) {
    val choices = ComputerChoices(if (awake) Awake.Automatic else null, if (awake) ({}) else null, {}, {})
    val items = computerMenu(choices) {} + MenuItem("$ERASE…", Nadi2Icons.Eraser, startsGroup = true, destructive = true)
    val host = remember { MenuHost() }
    if (host.request == null) host.open(MenuRequest(ERASE, items, anchor, roomy = true))
    MenuLayer(host)
}

@Composable
fun EraseQuestionMock() = DialogScrim({}) { ConfirmContent(ERASE_TITLE, ERASE_TEXT, ERASE_CONFIRM, {}, {}, destructive = true) }

/** The computer beside the chat after the question, over the app's own at [place]. */
@Composable
fun EraseStepMacMock(session: SessionManager, bot: ChatRow, step: EraseStep, place: Rect) {
    val computers = rememberComputers(session, bot, full = false)
    val corner = Nadi2Radius.panel
    with(LocalDensity.current) {
        MockPane(
            computers, bot, step,
            Modifier.offset(place.left.toDp(), place.top.toDp()).size(place.width.toDp(), place.height.toDp()).clip(RoundedCornerShape(topEnd = corner, bottomEnd = corner)),
        )
    }
}

@Composable
private fun rememberComputers(session: SessionManager, bot: ChatRow, full: Boolean, control: Boolean = false): BotComputers = remember {
    BotComputers(live = true) { space -> ComputersApi(session.appTransport { space }) }.apply {
        routes = ServerRoute.entries.toSet()
        show(bot, control)
        if (full) resize()
    }
}

/** [ComputerPane] without its window strip, at a [step] of erasing. */
@Composable
private fun MockPane(computers: BotComputers, bot: ChatRow, step: EraseStep?, modifier: Modifier = Modifier) {
    val state by computers.of(bot).state.collectAsStateWithLifecycle()
    WatchComputer(computers, bot, screen = true)
    val colors = Nadi2Theme.colors
    // A change on its way takes the buttons and the menu out of the bar.
    val shown = if (step == EraseStep.ERASING) state.copy(doing = ComputerAction.STOP) else state
    val shape = state.status?.screenShape ?: ComputerStatus.DEFAULT_SHAPE
    Column(modifier.background(colors.background)) {
        ComputerBar(computers, bot, shown, stringResource(Res.string.botpc_name, bot.name), computerChoices(computers, bot, shown) { _, _ -> })
        HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.paneDivider)
        if (computers.full) {
            Box(Modifier.weight(1f).fillMaxWidth().background(ScreenSurround), contentAlignment = Alignment.Center) { BotScreen(computers, bot, state, Modifier.aspectRatio(shape)) }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth().background(colors.muted).padding(14.dp), contentAlignment = Alignment.Center) {
                val corners = RoundedCornerShape(10.dp)
                if (step == EraseStep.BUSY) BotScreen(computers, bot, state, Modifier.aspectRatio(shape).clip(corners).border(1.dp, colors.border, corners)) else StepSays(step)
            }
        }
        if (step == EraseStep.BUSY) NoticeLine(ERASE_BUSY)
    }
}

@Composable
private fun StepSays(step: EraseStep?) {
    if (step == EraseStep.ERASING) Says(ERASING, ERASING_DETAIL, busy = true)
    else Says(UNFINISHED, UNFINISHED_DETAIL) { Nadi2Button(ERASE_AGAIN, {}, icon = Nadi2Icons.Eraser, pill = !Nadi2Theme.isDesktop) }
}

/** The computer's page on a phone with Erase in it, at a [step] of erasing or before; [asks] puts the question over it. */
@Composable
fun ErasePhoneMock(session: SessionManager, bot: ChatRow, step: EraseStep? = null, asks: Boolean = false) {
    val computers = rememberComputers(session, bot, full = false)
    val state by computers.of(bot).state.collectAsStateWithLifecycle()
    WatchComputer(computers, bot, screen = true)
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).statusBarsPadding()) { ErasePage(computers, bot, state, step) }
    if (asks) EraseQuestionMock()
}

@Composable
private fun ErasePage(computers: BotComputers, bot: ChatRow, state: BotComputerState, step: EraseStep?) {
    val colors = Nadi2Theme.colors
    val shows = state.shows(computers.live)
    val says = step == EraseStep.ERASING || step == EraseStep.UNFINISHED
    val screen = shows == Shows.SCREEN && !says
    TopBar(
        hairline = true,
        leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), {}, iconSize = 26.dp) },
        trailing = { if (screen) Nadi2IconButton(Nadi2Icons.Camera, stringResource(Res.string.botpc_screenshot), {}) },
    ) { TopBarTitle(stringResource(Res.string.botpc_name, bot.name)) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val shape = RoundedCornerShape(14.dp)
        if (screen) BotScreen(computers, bot, state, Modifier.fillMaxWidth().aspectRatio(state.status?.screenShape ?: ComputerStatus.DEFAULT_SHAPE).clip(shape).border(1.dp, colors.border, shape))
        else Box(Modifier.fillMaxWidth().height(260.dp).clip(shape).background(colors.muted), contentAlignment = Alignment.Center) {
            if (says) StepSays(step) else NoScreen(shows, state, computers.of(bot), computers)
        }
        if (step == EraseStep.BUSY) Text(ERASE_BUSY, color = colors.foreground, style = Nadi2Theme.type.secondary)
        // Nothing can be done with it until the erase is over.
        if (step == EraseStep.ERASING) return@Column
        if (state.status?.state == ComputerState.RUNNING) BotAtWork(bot, state, botWork(computers, bot), Modifier.fillMaxWidth())
        if (computers.canTake(state)) Row { ControlButtons(computers, bot, state, Modifier.weight(1f), height = 50.dp) }
        val choices = computerChoices(computers, bot, state) { _, _ -> }
        choices.awake?.let { AwakeRow(it) {} }
        val stop = stringResource(Res.string.botpc_stop)
        val restart = stringResource(Res.string.botpc_restart)
        val restore = stringResource(Res.string.botpc_restore)
        SettingsSection(null) {
            choices.stop?.let { row(stop, icon = Nadi2Icons.Square, onClick = it) }
            choices.restart?.let { row(restart, icon = Nadi2Icons.RotateCcw, onClick = it) }
            choices.restore?.let { row(restore, icon = Nadi2Icons.History, onClick = it) }
        }
        SettingsSection(null) { row(ERASE, icon = Nadi2Icons.Eraser, titleColor = colors.destructive, iconTint = colors.destructive, onClick = {}) }
    }
}

/**
 * The computer over the whole window with its bot's chat beside it, or without where [chatShown] is
 * false. The button that switches stands where the one of the chat list does, so it never moves.
 */
@Composable
fun FullComputerChatMock(session: SessionManager, bot: ChatRow, chatShown: Boolean, control: Boolean = false) {
    val computers = rememberComputers(session, bot, full = true, control)
    val menus = remember { MenuHost() }
    val colors = Nadi2Theme.colors
    val chrome = LocalWindowChrome.current
    val gap = Nadi2Layout.panelGap
    CompositionLocalProvider(LocalMenuHost provides menus) {
        Column(Modifier.fillMaxSize().background(colors.rail)) {
            chrome.dragArea(Modifier.fillMaxWidth().height(Nadi2Layout.windowStripHeight)) {
                Row(
                    Modifier.fillMaxHeight().padding(start = chrome.titleBarInset + Nadi2Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
                ) {
                    val label = if (chatShown) HIDE_CHAT else SHOW_CHAT
                    HoverLabel(label, if (chatShown) HoverLabelPlace.BELOW else HoverLabelPlace.END) {
                        Nadi2IconButton(
                            Nadi2Icons.PanelLeft, label, {}, if (chatShown) Modifier.clip(RoundedCornerShape(8.dp)).background(colors.railAccent) else Modifier,
                            tint = if (chatShown) colors.foreground else colors.mutedForeground, square = true,
                        )
                    }
                    if (chatShown) ChatTitle(bot.header(), 24.dp, null)
                }
            }
            Row(Modifier.weight(1f).fillMaxWidth().padding(start = gap, end = gap, bottom = gap).panel()) {
                if (chatShown) {
                    Box(Modifier.width(ChatWidthBesidePage).fillMaxHeight()) { MockChat(session, bot, computers) }
                    Box(Modifier.width(Nadi2Layout.hairline).fillMaxHeight().background(colors.paneDivider))
                }
                MockPane(computers, bot, step = null, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

/** The app's own chat with [bot], as narrow as it is beside a page. */
@Composable
private fun MockChat(session: SessionManager, bot: ChatRow, computers: BotComputers) {
    val scope = rememberCoroutineScope()
    val routes = computers.routes
    val api = remember { ChatApi(session.appTransport()) }
    val store = remember { ThreadStore(session.appApi(), bot.target, scope, files = ComposerFiles(bot.target, scope, appApiFileUploader(session.appTransport())), chat = api) }
    val cards = remember { ChatCards(api, store, scope, routes) }
    val bots = remember { AppApiBotRepository(session.appTransport()) }
    DisposableEffect(store) {
        store.start()
        computers.chat = bot.id to store
        onDispose { store.stop() }
    }
    val dictation = rememberDictation(session, routes, scope, bot)
    WithBotModels(bot, bots, null) { modelButton, modelMenu, modelNotice, _ ->
        ChatScreen(
            store, bot.header(), wide = true, onBack = {}, showHeader = false, narrow = true,
            modelButton = modelButton, modelMenu = modelMenu, modelNotice = modelNotice, cards = cards, dictation = dictation,
        )
    }
}
