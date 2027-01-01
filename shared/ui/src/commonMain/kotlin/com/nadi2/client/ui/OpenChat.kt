package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.core.getOrNull
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.approvals.AppApiApprovals
import com.nadi2.client.data.apps.AppsApi
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.offline.OfflineStore
import com.nadi2.client.data.offline.offlineKey
import com.nadi2.client.data.onboarding.AppApiOnboarding
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.HelperStatus
import com.nadi2.client.data.thread.LiveHelper
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.PictureApi
import com.nadi2.client.data.thread.PinsStore
import com.nadi2.client.data.thread.SideChatsStore
import com.nadi2.client.data.thread.SlashAction
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ThreadStores
import com.nadi2.client.data.thread.sideChatStart
import com.nadi2.client.data.vault.savedContacts
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.ui.apps.LocalAppCards
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.apps.toastText
import com.nadi2.client.ui.boards.BoardsDialogs
import com.nadi2.client.ui.boards.ChatBoards
import com.nadi2.client.ui.boards.ChatDock
import com.nadi2.client.ui.boards.ChatWidthModel
import com.nadi2.client.ui.boards.DockPlace
import com.nadi2.client.ui.boards.DockTab
import com.nadi2.client.ui.boards.DockTabs
import com.nadi2.client.ui.boards.DockedBoard
import com.nadi2.client.ui.boards.LocalDockPlace
import com.nadi2.client.ui.boards.PhoneDockedBoard
import com.nadi2.client.ui.boards.PhoneItemPage
import com.nadi2.client.ui.boards.ReadsBoards
import com.nadi2.client.ui.bots.FollowBots
import com.nadi2.client.ui.artifacts.ArtifactNotice
import com.nadi2.client.ui.calls.LocalCalls
import com.nadi2.client.ui.calls.callProblem
import com.nadi2.client.ui.calls.whether
import com.nadi2.client.ui.cards.CardPlace
import com.nadi2.client.ui.cards.ChatCards
import com.nadi2.client.ui.cards.HelperActions
import com.nadi2.client.ui.cards.HelperPane
import com.nadi2.client.ui.cards.NewRoutine
import com.nadi2.client.ui.cards.OpenHelper
import com.nadi2.client.ui.components.LocalTextSelecting
import com.nadi2.client.ui.components.overKeyboard
import com.nadi2.client.ui.offline.LocalOfflineFill
import com.nadi2.client.ui.offline.LocalOfflineStore
import com.nadi2.client.ui.computers.ComputerPane
import com.nadi2.client.ui.computers.LocalBotComputers
import com.nadi2.client.ui.computers.chatWidthBesideComputer
import com.nadi2.client.ui.computers.computerFitsBesideChat
import com.nadi2.client.ui.pages.ChatPagePreviews
import com.nadi2.client.ui.pages.ChatWidthBesidePage
import com.nadi2.client.ui.pages.LocalAllPagePreviews
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.pages.LocalPageHost
import com.nadi2.client.ui.pages.LocalPagePreviews
import com.nadi2.client.ui.pages.PageHost
import com.nadi2.client.ui.pages.PageMinWidth
import com.nadi2.client.ui.pages.PageRequest
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_model
import com.nadi2.client.ui.resources.dock_resize
import com.nadi2.client.ui.speech.Dictation
import com.nadi2.client.ui.speech.LocalSpeechSpeed
import com.nadi2.client.ui.speech.LocalSystemSpeech
import com.nadi2.client.ui.speech.SystemSpeech
import com.nadi2.client.ui.speech.VoiceRecorder
import com.nadi2.client.ui.speech.LocalVoiceRecorder
import com.nadi2.client.ui.speech.ReadAloud
import com.nadi2.client.ui.speech.ReadNewReplies
import com.nadi2.client.ui.speech.recordingAvailable
import com.nadi2.client.ui.speech.speechPlaybackAvailable
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.jetbrains.compose.resources.stringResource

/** Where the open chats' stores are kept. */
internal val LocalThreadStores = staticCompositionLocalOf<ThreadStores> { error("No chats outside the home") }

/** A message to show, in the bot's chat or in its side chat [sideChatId]. With [toCard] it has a card that waits for the person. */
internal data class ChatJump(val messageId: String, val toCard: Boolean = false, val sideChatId: String? = null)

/** One open chat: its store follows the chat live while it is shown. */
@Composable
internal fun OpenChat(
    session: SessionManager,
    signedIn: SessionState.SignedIn,
    row: ChatRow,
    wide: Boolean,
    onBack: () -> Unit,
    onOpenProfile: (() -> Unit)?,
    /** The chat list this chat is in, which counts nothing in it as unread while it is open; null for a chat that is in none. */
    inbox: ChatListStore? = null,
    /** What waits in the composer; null for a chat that can only be read. */
    draft: ChatDraft? = null,
    readOnlyBanner: (@Composable () -> Unit)? = null,
    unreadElsewhere: Int = 0,
    needsYouElsewhere: Boolean = false,
    canReadPages: Boolean = false,
    /** The routes the server has, for what the chat offers. */
    routes: Set<ServerRoute> = emptySet(),
    features: List<ChatFeature> = emptyList(),
    /** Told of the open chat's pinned messages, for the window's top strip; null as it closes. */
    onPins: (PinsStore?) -> Unit = {},
    /** Opens another bot's chat. */
    onOpenBot: ((String) -> Unit)? = null,
    /** The bots of the chat's space. */
    knownBots: List<ChatMember> = emptyList(),
    /** Opens the billing page to add credit; null for someone who does not manage billing. */
    onAddCredit: (() -> Unit)? = null,
    /** Opens the billing page to take the plan again; null for someone who does not manage billing. */
    onResubscribe: (() -> Unit)? = null,
    onConnectModel: (() -> Unit)? = null,
    /** Reads and changes the bot's models; null when the chat is only read. */
    bots: BotRepository? = null,
    commands: AppCommands? = null,
    /** A message to show as the chat opens; [onJumpHandled] clears it. */
    jumpRequest: ChatJump? = null,
    onJumpHandled: () -> Unit = {},
    /** Does what the `/` menu's Chat Settings and Settings lines say. */
    onSlashAction: ((SlashAction) -> Unit)? = null,
    /** What waits in the composer of one of the chat's side chats. */
    sideDraft: (sideChatId: String) -> ChatDraft = { ChatDraft() },
    /** A computer has room for one thing beside the chat: the profile, a page or a side chat. */
    profileOpen: Boolean = false,
    onSideChat: () -> Unit = {},
    /** Opens a new routine of the bot, from the card of a skill it was taught. */
    onAddRoutine: (botId: String, NewRoutine) -> Unit = { _, _ -> },
    /** Opens where a card of the chat leads. */
    onOpenPlace: (botId: String, CardPlace) -> Unit = { _, _ -> },
) {
    key(row.key) {
        val scope = rememberCoroutineScope()
        val stores = LocalThreadStores.current
        // Of an archived chat nothing is kept.
        val offline = LocalOfflineStore.current.takeIf { readOnlyBanner == null }
        val fill = LocalOfflineFill.current.takeIf { readOnlyBanner == null }
        val canReact = ServerRoute.REACT in routes && readOnlyBanner == null
        val store = remember {
            stores.open(ChatDrafts.storeKey(row, readOnly = readOnlyBanner != null)) { life ->
                chatStore(session, signedIn, row, sideChatId = null, life, draft?.files, offline, readOnly = readOnlyBanner != null, reactions = canReact)
            }
        }
        SideEffect { store.reactions = canReact }
        FollowBots(store, row.target.botId)
        DisposableEffect(store) {
            fill?.opened(row.offlineKey)
            inbox?.opened(row)
            store.markReadInList = inbox?.let { { it.read(row) } }
            store.start()
            onDispose {
                stores.leave(store)
                inbox?.closed(row)
                fill?.left(row.offlineKey)
            }
        }
        AppInSight(store::left, store::returned, store::reconnect)
        // Other bots are in the group now, which the @ list and the names over the replies follow.
        val membersBefore = remember { arrayOf(row.memberIds) }
        LaunchedEffect(row.memberIds) {
            if (row.memberIds != membersBefore[0]) store.load()
            membersBefore[0] = row.memberIds
        }
        val pins = remember(ServerRoute.PINS in routes) { if (ServerRoute.PINS in routes) PinsStore(session.appApi { row.spaceId }, row.target) else null }
        DisposableEffect(pins) {
            onPins(pins)
            onDispose { onPins(null) }
        }
        val appCards = LocalAppCards.current
        val offers = if (readOnlyBanner != null) ComposerOffers() else rememberComposerOffers(
            remember { ChatApi(session.appTransport { row.spaceId }) }.takeIf { ServerRoute.SKILLS in routes },
            appCards?.modelIn(row.spaceId), remember { AppsApi(session.appTransport { row.spaceId }) }, row.target.botId,
            actions = if (onSlashAction == null) emptyList() else SlashAction.entries.filter {
                // The chat adds Compact and Side chat itself where it has them.
                it != SlashAction.COMPACT && it != SlashAction.SIDE_CHAT && (it != SlashAction.CHAT_SETTINGS || row.kind == ChatRow.Kind.BOT)
            },
            onAction = { onSlashAction?.invoke(it) },
        )
        val pages = LocalPageHost.current
        DisposableEffect(pages) { onDispose { pages?.chatLeft(row.key) } }
        // A board beside the chat, which shares the panel with a page.
        val dockPlace = LocalDockPlace.current.takeIf { readOnlyBanner == null }
        val dock = dockPlace?.of(row)
        LaunchedEffect(dock, store) { dock?.follow(store.state.map { it.boardCalls }) }
        LaunchedEffect(dock, pages?.request) { dock?.tab = if (pages?.request != null) DockTab.PAGE else DockTab.BOARD }
        val sideChats = remember(ServerRoute.SIDE_CHATS in routes) {
            row.target.botId?.takeIf { ServerRoute.SIDE_CHATS in routes && readOnlyBanner == null }
                ?.let { SideChatHost(SideChatsStore(ChatApi(session.appTransport { row.spaceId }), it)) }
        }
        // A card that waits in a side chat, which opens with it in sight.
        var sideJump by remember { mutableStateOf<ChatJump?>(null) }
        val openSideCard: ((String, String) -> Unit)? = remember(sideChats) {
            sideChats?.let { host ->
                { sideChatId, messageId ->
                    sideJump = ChatJump(messageId, toCard = true, sideChatId)
                    host.open(sideChatId)
                }
            }
        }
        LaunchedEffect(jumpRequest) {
            val sideChatId = jumpRequest?.sideChatId ?: return@LaunchedEffect
            openSideCard?.invoke(sideChatId, jumpRequest.messageId)
            onJumpHandled()
        }
        val openWeb = appCards?.let { { botId: String -> it.openWeb(botId) } }
        val latestAddRoutine by rememberUpdatedState(onAddRoutine)
        val latestOpenPlace by rememberUpdatedState(onOpenPlace)
        val cards = remember {
            if (readOnlyBanner != null) null
            else ChatCards(ChatApi(session.appTransport { row.spaceId }), store, scope, routes, appCards?.modelIn(row.spaceId), { botId, routine -> latestAddRoutine(botId, routine) }, openWeb, { botId, place -> latestOpenPlace(botId, place) }, AppApiApprovals(session.appTransport { row.spaceId }))
        }
        SideEffect { cards?.routes = routes }
        val readAloud = rememberReadAloud(session, routes, scope, row, sideThreadId = null)
        val dictation = if (readOnlyBanner != null) null else rememberDictation(session, routes, scope, row)
        val botId = row.target.botId
        if (readAloud != null && botId != null && bots != null && readOnlyBanner == null) {
            ReadNewReplies(store.state, readAloud, botId, { dictation?.active == true || MicrophoneTurn.device.user.value.let { it == MicrophoneUser.MEETING || it == MicrophoneUser.CALL || it == MicrophoneUser.DICTATION } }) { bots.profile(botId).getOrNull()?.settings?.autoSpeak == true }
        }
        var openHelper by remember { mutableStateOf<OpenHelper?>(null) }
        // The computer of the chat's bot, which opens in the same place as a page.
        val computers = LocalBotComputers.current?.takeIf { row.kind == ChatRow.Kind.BOT && readOnlyBanner == null }
        val wideNow by rememberUpdatedState(wide)
        DisposableEffect(computers, store) {
            computers?.chat = row.id to store
            onDispose { computers?.chatLeft(row, store, wideNow) }
        }
        val computerOpen = computers?.beside?.id == row.id
        val calls = LocalCalls.current?.takeIf { row.kind == ChatRow.Kind.BOT && readOnlyBanner == null && ServerRoute.CALL_BOT in routes && it.offered }
        val callGoesOn = calls?.call?.whether { it.end == null } == true
        val onCall: (() -> Unit)? = if (calls != null && !callGoesOn && !calls.full) ({ calls.start(row, full = !wide) }) else null
        LaunchedEffect(computerOpen, wide) {
            if (computerOpen && wide) {
                sideChats?.close()
                openHelper = null
            }
        }
        val sideOpen = sideChats?.open
        LaunchedEffect(sideOpen?.id, wide) {
            if (sideOpen != null && wide) {
                pages?.close()
                computers?.close()
                openHelper = null
                onSideChat()
            }
        }
        LaunchedEffect(openHelper, wide) {
            if (openHelper != null && wide) {
                pages?.close()
                computers?.close()
                sideChats?.close()
                onSideChat()
            }
        }
        LaunchedEffect(pages?.request, profileOpen) {
            if (wide && (pages?.request != null || profileOpen)) {
                sideChats?.close()
                openHelper = null
            }
        }
        // What the helper's work asks of the chat: to answer it, or to show the message with its files.
        var replyTo by remember { mutableStateOf<String?>(null) }
        var showMessage by remember { mutableStateOf<String?>(null) }
        val thread by store.state.collectAsState()
        val helper = openHelper?.let { thread.helper(it.messageId, it.agentId) }
        val boardOver = dock?.takeIf { !wide && it.over && it.boardId != null }
        // A window made narrow keeps the board it shows, over the chat.
        LaunchedEffect(dock, wide) { if (wide && dock?.boardId != null) dock.over = true }
        // Only the pages with a message box have the call's bar on it.
        val coversChat = !wide && (helper != null || boardOver != null)
        DisposableEffect(calls, coversChat) {
            calls?.chatCovered = coversChat
            onDispose { calls?.chatCovered = false }
        }
        val helperPane: @Composable (MessagePart.Helper, OpenHelper) -> Unit = { shown, open ->
            key(open) {
                HelperPane(
                    shown, open.messageId,
                    HelperActions(
                        onReply = if (readOnlyBanner != null || LiveHelper.isLive(open.messageId)) null else ({
                            replyTo = open.messageId
                            if (!wide) openHelper = null
                        }),
                        onStop = if (readOnlyBanner != null || ServerRoute.STOP_HELPER !in routes || shown.status != HelperStatus.RUNNING || LiveHelper.isLive(open.messageId)) null else ({ scope.launch { store.stopHelper(open.messageId) } }),
                        onShowFiles = { id ->
                            openHelper = null
                            showMessage = id
                        },
                    ),
                    wide, onClose = { openHelper = null },
                )
            }
        }
        val sideChat: @Composable (OpenSideChat, narrow: Boolean) -> Unit = { open, narrow ->
            key(open.id) {
                SideChatPane(session, signedIn, row, open, sideChats!!, sideDraft(open.id), wide, narrow, offers, routes, knownBots, onAddCredit, onResubscribe, onOpenBot, chooseModel = onOpenProfile?.let { { _: String? -> it() } }, onConnectModel, onAddRoutine, onOpenPlace, sideJump?.takeIf { it.sideChatId == open.id }, onJumpHandled = { sideJump = null })
            }
        }
        val openBoard: (String) -> Unit = { id ->
            if (wide) {
                sideChats?.close()
                computers?.close()
                openHelper = null
                onSideChat()
            }
            dock?.open(id)
        }
        val chatBar = LocalChatBar.current
        val openPage: ((String, String) -> Unit)? = if (pages != null && canReadPages) ({ id, title -> pages.open(PageRequest(id, title, row.spaceId)) }) else null
        val allPreviews = LocalAllPagePreviews.current
        val previews = remember(allPreviews) { allPreviews?.let { ChatPagePreviews(it, row.spaceId) } }
        CompositionLocalProvider(LocalOpenPage provides openPage, LocalPagePreviews provides previews, LocalChatBot provides row.target.botId) {
            BoxWithConstraints {
                val pageBeside = wide && pages?.request != null
                val sideBeside = wide && !pageBeside && sideOpen != null
                val helperBeside = wide && !pageBeside && !sideBeside && helper != null
                val computerBeside = wide && !pageBeside && !sideBeside && !helperBeside && computerOpen
                // All else takes the board's place for as long as it is open.
                val boardBeside = wide && dock?.boardId != null && !sideBeside && !helperBeside && !computerBeside && !profileOpen && computers?.chatShown != true
                val panelBeside = pageBeside || boardBeside
                // A live page lies over all the app draws, also over a computer that has the whole window.
                val overWindow = computers?.full == true
                val besideFull = computers?.chatShown == true
                val beside = panelBeside || sideBeside || helperBeside || computerBeside || besideFull
                val fits = if (besideFull) true else if (computerBeside) computerFitsBesideChat(maxWidth) else maxWidth >= ChatWidthBesidePage + PageMinWidth
                val roomWidth = maxWidth
                val widest = (maxWidth - Nadi2Layout.hairline - PageMinWidth).coerceAtLeast(ChatWidthModel.Min)
                val chatWidth = when {
                    computerBeside && !besideFull -> chatWidthBesideComputer(maxWidth)
                    panelBeside && dockPlace != null -> dockPlace.width.width.coerceIn(ChatWidthModel.Min, widest)
                    else -> ChatWidthBesidePage
                }
                // Beside a board or a page the chat's bar ends at the line between them, and the panel's own begins at the top.
                val barOnChat = panelBeside && !besideFull && fits
                val place = remember(row, store, features) { if (readOnlyBanner != null || features.isEmpty()) null else ChatPlace(row, store, features) }
                val chatBoards = remember(dock, boardBeside, openBoard) { dock?.let { ChatBoards(it, shownBeside = boardBeside, openBoard) } }
                val main: @Composable () -> Unit = {
                    CompositionLocalProvider(LocalChatPlace provides place) {
                        val chatDraft = draft ?: remember { ChatDraft() }
                        WithBotModels(row, bots, commands) { modelButton, modelMenu, modelNotice, pickModel ->
                            ChatScreen(
                                store, row.header(), wide, onBack, unreadElsewhere, needsYouElsewhere, chatDraft,
                                onOpenProfile = onOpenProfile, showHeader = !wide, narrow = beside && fits, readOnlyBanner = readOnlyBanner,
                                modelButton = modelButton, modelMenu = modelMenu, modelNotice = modelNotice, commands = commands,
                                canReact = canReact,
                                pins = pins,
                                canStopHelpers = ServerRoute.STOP_HELPER in routes,
                                onOpenHelper = { openHelper = it },
                                boards = chatBoards,
                                replyRequest = replyTo,
                                onReplyHandled = { replyTo = null },
                                onOpenBot = onOpenBot,
                                knownBots = knownBots,
                                onAddCredit = onAddCredit,
                                onResubscribe = onResubscribe,
                                // The picker, or the profile where the message box has none. In a group, the bot's own chat.
                                onChooseModel = (pickModel ?: onOpenProfile.takeIf { row.kind == ChatRow.Kind.BOT })?.let { { _: String? -> it() } } ?: onOpenBot?.let { { id: String? -> if (id != null) it(id) } },
                                onConnectModel = onConnectModel,
                                jumpRequest = jumpRequest?.takeIf { it.sideChatId == null }?.messageId ?: showMessage,
                                jumpToCard = jumpRequest?.toCard == true,
                                onOpenSideCard = openSideCard,
                                onJumpHandled = {
                                    showMessage = null
                                    onJumpHandled()
                                },
                                offers = offers,
                                cards = cards,
                                readAloud = readAloud,
                                dictation = dictation,
                                onVoiceSettings = LocalOpenVoiceSettings.current?.let { open -> { open(row.spaceId) } },
                                sideChats = sideChats,
                                onConnectApp = { message, card -> appCards?.connect(card.appId, message.botId ?: row.target.botId, message.id) },
                                billingContacts = { savedContacts(session.appTransport { row.spaceId }) },
                                onCall = onCall,
                                callProblem = callProblem(row.key),
                            )
                        }
                    }
                }
                if (wide) Column(Modifier.fillMaxSize()) { if (!barOnChat) chatBar?.invoke()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Row(Modifier.fillMaxSize()) {
                        // On a computer the window's top strip shows the chat's name, or a bar over the chat.
                        Column(if ((panelBeside || computerBeside || besideFull) && fits) Modifier.width(chatWidth) else Modifier.weight(1f)) {
                            if (barOnChat) chatBar?.invoke()
                            Box(Modifier.weight(1f)) { main() }
                        }
                        if (beside && fits) {
                            Box(Modifier.width(Nadi2Layout.hairline).fillMaxHeight().background(Nadi2Theme.colors.paneDivider))
                            if (sideBeside) Box(Modifier.width(ChatWidthBesidePage)) { sideChat(sideOpen!!, true) }
                            else if (helperBeside) Box(Modifier.width(ChatWidthBesidePage)) { helperPane(helper!!, openHelper!!) }
                            else if (computerBeside || besideFull) Spacer(Modifier.weight(1f))
                            else ChatPanel(dock, dockPlace, pages, thread, overWindow, Modifier.weight(1f))
                        }
                    }
                    if (panelBeside && !besideFull && fits && dockPlace != null) DividerHandle(
                        chatWidth, fromEnd = false, clamp = { it.coerceIn(ChatWidthModel.Min, widest) }, Res.string.dock_resize,
                        dockPlace.width::drag, dockPlace.width::commit, dockPlace.width::reset, Modifier.offset(x = chatWidth + Nadi2Layout.hairline / 2 - DividerHitWidth / 2),
                    )
                    // With no room beside the chat, the page or side chat covers it.
                    if (sideBeside && !fits) sideChat(sideOpen!!, false)
                    if (helperBeside && !fits) helperPane(helper!!, openHelper!!)
                    // One place for both, so that its screen stays connected as the window or the chat list changes the room.
                    if (computerBeside && !computers.full) ComputerPane(computers, row, if (fits) Modifier.align(Alignment.CenterEnd).width(roomWidth - chatWidth - Nadi2Layout.hairline) else Modifier)
                    if (panelBeside && !fits) ChatPanel(dock, dockPlace, pages, thread, overWindow, Modifier.fillMaxSize())
                } } else {
                    PhonePages(
                        listOfNotNull(PhonePage("chat") { main() }, sideOpen?.let { open -> PhonePage("side-${open.id}") { sideChat(open, false) } }, helper?.let { PhonePage("helper") { helperPane(it, openHelper ?: return@PhonePage) } }) + boardOver?.let { over ->
                            listOf(PhonePage("board") { PhoneDockedBoard(over, dockPlace, thread, row.name) }) + over.model.openItems.map { place ->
                                PhonePage("item ${place.boardId} ${place.itemId}") { Box(Modifier.background(Nadi2Theme.colors.background).overKeyboard().navigationBarsPadding()) { PhoneItemPage(over.model, place, dockPlace.bots, dockPlace.personId) } }
                            }
                        }.orEmpty(),
                        onBack = {
                            when {
                                boardOver != null -> if (!boardOver.model.openItems.isEmpty()) boardOver.model.closeItem() else boardOver.close()
                                helper != null -> openHelper = null
                                else -> sideChats?.close()
                            }
                        },
                        swipes = LocalTextSelecting.current?.on != true,
                    )
                }
                if (boardOver != null) {
                    ReadsBoards(boardOver.model)
                    BoardsDialogs(boardOver.model)
                }
                // "Linear is connected. Nadi can use it now.", after a card's sign-in.
                if (appCards != null) {
                    val toast = toastText(appCards.modelIn(row.spaceId))
                    ArtifactNotice(toast.first, toast.second, Modifier.align(Alignment.TopCenter).padding(top = if (wide) 16.dp else 64.dp))
                }
            }
        }
    }
}

/** The bar on top of the open chat, with its name and buttons, where the window's strip does not have them. */
internal val LocalChatBar = staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/** What is open beside the chat on a computer: its board, a page, or the one of both whose tab is chosen. */
@Composable
private fun ChatPanel(dock: ChatDock?, place: DockPlace?, pages: PageHost?, thread: ThreadState, overWindow: Boolean, modifier: Modifier) {
    val board = dock?.takeIf { it.boardId != null }
    val page = pages?.takeIf { it.request != null }
    if (page != null && (board == null || board.tab == DockTab.PAGE)) {
        // A live page lies over all else, so there is only one of it.
        if (page.fullSize || overWindow) Spacer(modifier)
        else NoticedPage(page, modifier, closes = board == null, tabs = board?.let { { room -> DockTabs(it, page, room) } })
    } else if (board != null && place != null) DockedBoard(board, place, thread, page, modifier)
}

/** A side chat beside [row]'s chat: a chat of its own with the same bot, which asks the question it was opened with. */
@Composable
private fun SideChatPane(
    session: SessionManager,
    signedIn: SessionState.SignedIn,
    row: ChatRow,
    open: OpenSideChat,
    host: SideChatHost,
    draft: ChatDraft,
    wide: Boolean,
    narrow: Boolean,
    offers: ComposerOffers,
    routes: Set<ServerRoute>,
    knownBots: List<ChatMember>,
    onAddCredit: (() -> Unit)?,
    onResubscribe: (() -> Unit)?,
    onOpenBot: ((String) -> Unit)?,
    chooseModel: ((String?) -> Unit)?,
    onConnectModel: (() -> Unit)?,
    onAddRoutine: (botId: String, NewRoutine) -> Unit,
    onOpenPlace: (botId: String, CardPlace) -> Unit,
    jump: ChatJump?,
    onJumpHandled: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val appCards = LocalAppCards.current
    val stores = LocalThreadStores.current
    val canReact = ServerRoute.REACT in routes
    val store = remember {
        stores.open(ChatDrafts.sideStoreKey(open.id)) { life -> chatStore(session, signedIn, row, open.id, life, draft.files, offline = null, reactions = canReact) }
    }
    SideEffect { store.reactions = canReact }
    FollowBots(store, row.target.botId)
    val cards = remember(store) {
        // No rules from cards: the server looks for the card in the bot's main chat only.
        ChatCards(ChatApi(session.appTransport(open.id) { row.spaceId }), store, scope, routes, appCards?.modelIn(row.spaceId), onAddRoutine, appCards?.let { { botId: String -> it.openWeb(botId) } }, onOpenPlace)
    }
    SideEffect { cards.routes = routes }
    DisposableEffect(store) {
        store.start()
        onDispose { stores.leave(store) }
    }
    AppInSight(store::left, store::returned, store::reconnect)
    LaunchedEffect(store) {
        open.question?.let {
            host.asked()
            store.send(it.text, connectionIds = it.connectionIds, botIds = it.botIds)
        }
        // Its line under the message shows the first question, once the server has that.
        store.state.first { it.sideChatStart() != null }
        host.store.load()
    }
    ChatScreen(
        store, row.header(), wide, onBack = host::close, draft = draft, narrow = narrow,
        canReact = canReact, canStopHelpers = ServerRoute.STOP_HELPER in routes,
        onOpenBot = onOpenBot, knownBots = knownBots, onAddCredit = onAddCredit, onResubscribe = onResubscribe,
        onChooseModel = chooseModel, onConnectModel = onConnectModel, offers = offers, cards = cards, readAloud = rememberReadAloud(session, routes, scope, row, open.id), dictation = rememberDictation(session, routes, scope, row), onVoiceSettings = LocalOpenVoiceSettings.current?.let { open -> { open(row.spaceId) } }, sidePane = SidePane(host::close, open.id),
        jumpRequest = jump?.messageId, jumpToCard = true, onJumpHandled = onJumpHandled,
        billingContacts = { savedContacts(session.appTransport { row.spaceId }) },
    )
}

/**
 * A bot's chat gets its model in the message box, and the picker the button or Shift-Command-M
 * opens. A group, or a chat that can only be read ([bots] null), gets none.
 */
@Composable
private fun WithBotModels(
    row: ChatRow,
    bots: BotRepository?,
    commands: AppCommands?,
    content: @Composable (modelButton: @Composable () -> Unit, modelMenu: @Composable () -> Unit, modelNotice: String?, pickModel: (() -> Unit)?) -> Unit,
) {
    // Turned off in Settings, its shortcuts go with it.
    if (bots == null || row.kind != ChatRow.Kind.BOT || !LocalChatChoices.current.modelPicker) {
        content({}, {}, null, null)
        return
    }
    val models = viewModel(key = "bot-models-${row.id}") { BotModelsViewModel(bots, row.id) }
    val modelsState by models.state.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    // They may have changed on the web since this chat was last open; the picker reads them itself.
    LaunchedEffect(Unit) { if (modelsState.models != null) models.load() }
    LaunchedEffect(commands) {
        commands?.commands?.collect { command ->
            when (command) {
                AppCommand.ModelPicker -> picking = !picking
                AppCommand.NextThinking -> models.nextThinking()
                else -> Unit
            }
        }
    }
    content(
        { ModelChip(modelsState.modelName ?: stringResource(Res.string.bot_model), modelsState.shownModel, onClick = { picking = true }) },
        { if (picking) BotModelPicker(models, modelsState, row.name, ModelTarget.Main, onDismiss = { picking = false }, above = true, showShortcuts = true) },
        modelsState.notice.takeUnless { picking }?.text(),
        { picking = true },
    )
}

/** Types what the person says in the chat, where the system writes it down, or the server does and this device records. */
@Composable
private fun rememberDictation(session: SessionManager, routes: Set<ServerRoute>, scope: CoroutineScope, row: ChatRow): Dictation? {
    val speech = LocalSystemSpeech.current
    val language by rememberUpdatedState(LocalAppLanguage.current)
    val recorder = LocalVoiceRecorder.current
    val dictation = remember(row.key, transcribes(routes), speech) { dictationIn(row.spaceId, session, routes, scope, recorder, speech, { language }) } ?: return null
    DisposableEffect(dictation) { onDispose { dictation.leave() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { dictation.leave() }
    return dictation
}

private fun transcribes(routes: Set<ServerRoute>) = recordingAvailable && ServerRoute.TRANSCRIBE in routes

/** Writes down what is said for a chat of the Space [spaceId]; null where nothing can. What it has to ask goes to [consent]. */
internal fun dictationIn(
    spaceId: String?, session: SessionManager, routes: Set<ServerRoute>, scope: CoroutineScope, recorder: VoiceRecorder, speech: SystemSpeech?, language: () -> String, consent: AiConsent = session.consent,
): Dictation? {
    val transcribes = transcribes(routes)
    if (speech == null && !transcribes) return null
    val transport = session.appTransport { spaceId }
    val voice = VoiceApi(transport)
    return Dictation(
        scope, ready = { if (transcribes) voice.settingsInUse().map { it.transcribe } else Nadi2Result.Success(false) }, consent = { consent.check(transport, spaceId, "POST", "/voice/transcribe", JsonObject(emptyMap())) },
        transcribe = { voice.transcribe(it, language().substringBefore('-')) }, recorder, speech, language,
    )
}

/** Reads the chat's messages aloud while it is open, where the server speaks and this device plays it. */
@Composable
private fun rememberReadAloud(session: SessionManager, routes: Set<ServerRoute>, scope: CoroutineScope, row: ChatRow, sideThreadId: String?): ReadAloud? {
    if (!speechPlaybackAvailable || ServerRoute.SPEAK !in routes) return null
    val speed = LocalSpeechSpeed.current
    val aloud = remember(sideThreadId) { ReadAloud(ChatApi(session.appTransport(sideThreadId) { row.spaceId }), scope, speed::value) }
    // On a phone Settings lies over the chat, which stays as it is.
    val voiceChanges by session.voiceChanges.collectAsStateWithLifecycle()
    LaunchedEffect(aloud, voiceChanges) { aloud.check(row.id.takeIf { row.kind == ChatRow.Kind.BOT }) }
    DisposableEffect(aloud) { onDispose { aloud.stop() } }
    return aloud
}

/**
 * The store of [row]'s chat, or of the side chat [sideChatId] beside it, of which the device keeps nothing. One made
 * to send a message is also the one the chat opens with.
 */
internal fun chatStore(
    session: SessionManager,
    signedIn: SessionState.SignedIn,
    row: ChatRow,
    sideChatId: String?,
    life: CoroutineScope,
    files: ComposerFiles?,
    offline: OfflineStore?,
    readOnly: Boolean = false,
    reactions: Boolean = false,
) = ThreadStore(
    session.appApi(sideChatId) { row.spaceId }, row.target, life,
    onSessionRefused = { session.onSessionRefused(signedIn.token) }, files = files, readOnly = readOnly,
    onboarding = AppApiOnboarding(session.appTransport { row.spaceId }),
    reactions = reactions,
    chat = ChatApi(session.appTransport(sideChatId) { row.spaceId }), kept = if (sideChatId == null) offline?.chat(row.offlineKey) else null,
    pictures = if (sideChatId == null) PictureApi(session.appTransport { row.spaceId }) else null,
)
