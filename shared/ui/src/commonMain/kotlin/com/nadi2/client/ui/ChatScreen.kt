package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.pages.citingMessage
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.ComposerFilesState
import com.nadi2.client.data.thread.Delivery
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.OutgoingText
import com.nadi2.client.data.thread.PeerExchange
import com.nadi2.client.data.thread.PinsStore
import com.nadi2.client.data.thread.ReplyQuote
import com.nadi2.client.data.thread.SecretKind
import com.nadi2.client.data.thread.SlashAction
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.outgoingText
import com.nadi2.client.data.thread.sideChatQuestion
import com.nadi2.client.data.thread.sideChatStart
import com.nadi2.client.data.thread.transcriptView
import com.nadi2.client.data.thread.unreadDividerId
import com.nadi2.client.data.thread.waitsForPerson
import com.nadi2.client.data.thread.workingLine
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.ui.attach.AttachSource
import com.nadi2.client.ui.attach.PasteMenuAttaches
import com.nadi2.client.ui.attach.attachmentDropTarget
import com.nadi2.client.ui.attach.rememberAttachmentPicker
import com.nadi2.client.ui.calls.CallCard
import com.nadi2.client.ui.cards.CardHost
import com.nadi2.client.ui.cards.CardRuleHost
import com.nadi2.client.ui.cards.ChatCards
import com.nadi2.client.ui.cards.DraftFormState
import com.nadi2.client.ui.cards.LocalCardHost
import com.nadi2.client.ui.cards.LocalChatCards
import com.nadi2.client.ui.cards.LocalRichCardHost
import com.nadi2.client.ui.cards.LoginFormHost
import com.nadi2.client.ui.cards.OpenHelper
import com.nadi2.client.ui.cards.RichCardHost
import com.nadi2.client.ui.cards.SecretFormHost
import com.nadi2.client.ui.cards.ToolFormState
import com.nadi2.client.ui.chat.LocalMessagePicking
import com.nadi2.client.ui.chat.MessagePicking
import com.nadi2.client.ui.chat.PickBar
import com.nadi2.client.ui.chat.PickableMessage
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.CountBadge
import com.nadi2.client.ui.components.DateSeparator
import com.nadi2.client.ui.components.JumpToNewest
import com.nadi2.client.ui.components.LocalListOffline
import com.nadi2.client.ui.components.LocalMessageTime
import com.nadi2.client.ui.components.LocalOnCopied
import com.nadi2.client.ui.components.LocalSelections
import com.nadi2.client.ui.components.LocalShownArea
import com.nadi2.client.ui.components.LocalTextSelecting
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.PaneHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.UnreadDivider
import com.nadi2.client.ui.components.WorkingRow
import com.nadi2.client.ui.components.workingRowHeight
import com.nadi2.client.ui.components.workingWords
import com.nadi2.client.ui.components.TextSelecting
import com.nadi2.client.ui.components.cannotReach
import com.nadi2.client.ui.components.endsTextSelection
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.rememberAwayFromNewest
import com.nadi2.client.ui.files.ChatFileHost
import com.nadi2.client.ui.files.ImageViewerHost
import com.nadi2.client.ui.files.ImageViewerLayer
import com.nadi2.client.ui.files.LocalChatFileHost
import com.nadi2.client.ui.files.LocalImageViewerHost
import com.nadi2.client.ui.files.TableFile
import com.nadi2.client.ui.files.TableFileViewer
import com.nadi2.client.ui.files.ViewerImage
import com.nadi2.client.ui.files.ViewerRequest
import com.nadi2.client.ui.files.openUnsent
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.meetings.meetingBar
import com.nadi2.client.ui.pages.LayersOverNativeViews
import com.nadi2.client.ui.pages.LocalPageHost
import com.nadi2.client.ui.pages.PageContent
import com.nadi2.client.ui.pages.PhonePageBar
import com.nadi2.client.ui.pages.TakesPageQuotes
import com.nadi2.client.ui.quotes.ANSWER_LIMIT
import com.nadi2.client.ui.quotes.MAX_CITES
import com.nadi2.client.ui.quotes.Passage
import com.nadi2.client.ui.quotes.citeInto
import com.nadi2.client.ui.needsyou.CardSide
import com.nadi2.client.ui.needsyou.LocalNeedsYou
import com.nadi2.client.ui.needsyou.NeedsYouDot
import com.nadi2.client.ui.needsyou.NeedsYouNotice
import com.nadi2.client.ui.needsyou.NoticePlace
import com.nadi2.client.ui.needsyou.neededCards
import com.nadi2.client.ui.needsyou.subject
import com.nadi2.client.ui.resources.needs_you_back
import com.nadi2.client.ui.resources.needs_you_back_unread
import com.nadi2.client.ui.resources.needs_you_gone
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.billing_resubscribe
import com.nadi2.client.ui.resources.chat_bot_profile
import com.nadi2.client.ui.resources.chat_bots_paused
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.resources.chat_offline_empty
import com.nadi2.client.ui.resources.chat_older_offline
import com.nadi2.client.ui.resources.home_offline
import com.nadi2.client.ui.resources.chat_open_bot_profile
import com.nadi2.client.ui.resources.chat_say_hello
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.composer_side_chat
import com.nadi2.client.ui.resources.dictate_failed
import com.nadi2.client.ui.resources.dictate_in_use
import com.nadi2.client.ui.resources.dictate_no_microphone
import com.nadi2.client.ui.resources.dictate_no_voice
import com.nadi2.client.ui.resources.dictate_not_allowed
import com.nadi2.client.ui.resources.dictate_nothing
import com.nadi2.client.ui.resources.dictate_open_settings
import com.nadi2.client.ui.resources.dictate_open_voice
import com.nadi2.client.ui.resources.dictate_speech_refused
import com.nadi2.client.ui.resources.dictate_timed_out
import com.nadi2.client.ui.resources.home_back_unread
import com.nadi2.client.ui.resources.pins_gone
import com.nadi2.client.ui.resources.quote_too_long
import com.nadi2.client.ui.resources.quote_too_many
import com.nadi2.client.ui.resources.read_cannot_play
import com.nadi2.client.ui.resources.read_no_credit
import com.nadi2.client.ui.resources.read_no_voice
import com.nadi2.client.ui.resources.read_offline
import com.nadi2.client.ui.resources.sharing_not_now
import com.nadi2.client.ui.resources.side_chat_close
import com.nadi2.client.ui.resources.side_chat_needs_message
import com.nadi2.client.ui.resources.side_chat_not_started
import com.nadi2.client.ui.resources.side_chat_text_only
import com.nadi2.client.ui.resources.viewer_by
import com.nadi2.client.ui.resources.viewer_you
import com.nadi2.client.ui.speech.Dictation
import com.nadi2.client.ui.speech.DictationProblem
import com.nadi2.client.ui.speech.LocalReadAloud
import com.nadi2.client.ui.speech.LocalSystemSpeech
import com.nadi2.client.ui.speech.ReadAloud
import com.nadi2.client.ui.speech.ReadAloudProblem
import com.nadi2.client.ui.speech.microphoneSettings
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.video.LocalVideoHost
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** What the open chat is, as the chat list knows it: its name and how to draw it. */
data class ChatHeader(
    val title: String,
    /** The bot's stored avatar value; null for a group. */
    val botColor: String?,
    val group: Boolean,
    /** Members the chat list knows, used until the chat itself names them. */
    val members: List<ChatMember> = emptyList(),
    /** The bot is in the logo avatar set. */
    val logoAvatar: Boolean = false,
    val avatar: @Composable (Dp) -> Unit,
)

/** The server's words for a run it did not start because the subscription ended. */
internal const val PLAN_ENDED = "Your subscription has ended, so your bots are paused. Resubscribe to keep running bots."

/** The bots are paused until the plan is taken again, which only [onResubscribe] can do; null for someone who does not manage billing. */
@Composable
internal fun BotsPausedCard(onResubscribe: (() -> Unit)?, modifier: Modifier = Modifier) {
    val desktop = Nadi2Theme.isDesktop
    val colors = Nadi2Theme.colors
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(if (desktop) 14.dp else 18.dp)).background(colors.warning.copy(alpha = 0.11f))
            .padding(horizontal = 14.dp, vertical = if (desktop) 10.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg),
    ) {
        Text(stringResource(Res.string.chat_bots_paused), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.foreground, style = Nadi2Theme.type.secondary)
        if (onResubscribe != null) Nadi2Button(stringResource(Res.string.billing_resubscribe), onResubscribe, size = ButtonSize.SMALL, height = if (desktop) null else 44.dp)
    }
}

/**
 * An open chat: its header, the transcript (newest at the bottom; scrolling up loads older
 * messages), and the offline banner. On a phone it fills the screen with a back button; in the
 * wide layout it is the pane beside the chat list, with the transcript centred, no wider than [com.nadi2.client.ui.theme.Nadi2Dimens.threadMaxWidth].
 */
@Composable
fun ChatScreen(
    store: ThreadStore,
    header: ChatHeader,
    wide: Boolean,
    onBack: () -> Unit,
    /** The unread chats of the other spaces, told on the phone's Back button. */
    unreadElsewhere: Int = 0,
    /** Another chat of any Space has a card that waits for the person, told there too. */
    needsYouElsewhere: Boolean = false,
    /** What was typed before, when the chat is opened again. */
    draft: ChatDraft = remember { ChatDraft() },
    /** Wide layout with the chat list hidden: the header's button that brings the list back. */
    onShowList: (() -> Unit)? = null,
    /** A bot's chat: opens (or on a computer, toggles) the bot's profile from the header. */
    onOpenProfile: (() -> Unit)? = null,
    /** False when the window draws the chat's name itself, as the computer's top strip does. */
    showHeader: Boolean = true,
    /** Beside an open page, where the chat has little width. */
    narrow: Boolean = false,
    /** The space's bots, for the look and name of one that works in this chat without being its member. */
    knownBots: List<ChatMember> = emptyList(),
    /** Shown above the messages, as an archived chat's banner is; the chat can then only be read. */
    readOnlyBanner: (@Composable () -> Unit)? = null,
    /** A bot's chat: the button in the message box that shows and changes its model. */
    modelButton: @Composable () -> Unit = {},
    /** What [modelButton] opens. */
    modelMenu: @Composable () -> Unit = {},
    /** Why a change of model made here was put back. */
    modelNotice: String? = null,
    /** Connects the app a card in this chat suggests. */
    onConnectApp: (ChatMessage, MessagePart.AppConnect) -> Unit = { _, _ -> },
    /** The menu's commands; on a computer Command-F opens the find bar. */
    commands: AppCommands? = null,
    /** The server takes reactions: the message menu offers emoji and the chips under a message are buttons. */
    canReact: Boolean = false,
    /** The chat's pinned messages, where the server has them: Pin in the message menu, and the list's jumps. */
    pins: PinsStore? = null,
    /** The server can stop one helper: a running helper's card offers Stop. */
    canStopHelpers: Boolean = false,
    /** Opens a helper's work beside the chat; without it, it opens under its card. */
    onOpenHelper: ((OpenHelper) -> Unit)? = null,
    /** A message to answer in the composer, from outside the chat's list; [onReplyHandled] runs once it is there. */
    replyRequest: String? = null,
    onReplyHandled: () -> Unit = {},
    /** Opens another bot's chat, from the card of a bot this one made. */
    onOpenBot: ((String) -> Unit)? = null,
    /** Opens where credit is added, for someone who manages billing; null for anyone else. */
    onAddCredit: (() -> Unit)? = null,
    /** Opens where the plan is taken again, for someone who manages billing; null for anyone else. */
    onResubscribe: (() -> Unit)? = null,
    /** Shows the models of the bot whose reply failed, to pick another one. */
    onChooseModel: ((botId: String?) -> Unit)? = null,
    /** Opens the model connections. */
    onConnectModel: (() -> Unit)? = null,
    /** A message to show as the chat opens, such as a routine run's reply; [onJumpHandled] runs once it was looked for. */
    jumpRequest: String? = null,
    /** [jumpRequest] has a card that waits for the person. */
    jumpToCard: Boolean = false,
    onJumpHandled: () -> Unit = {},
    /** Shows a card that waits in one of this chat's side chats. */
    onOpenSideCard: ((sideChatId: String, messageId: String) -> Unit)? = null,
    /** What `/` and `@` offer in the composer. */
    offers: ComposerOffers = ComposerOffers(),
    /** The side chats beside this chat, which `/btw` starts; null where there are none. */
    sideChats: SideChatHost? = null,
    /** What the cards about skills, tool servers and the bot's computer do; null in a chat that is only read. */
    cards: ChatCards? = null,
    /** Reads messages aloud; null where the server or this device cannot. */
    readAloud: ReadAloud? = null,
    /** Types what the person says; null where the server or this device cannot. */
    dictation: Dictation? = null,
    /** Opens Settings' Voice. */
    onVoiceSettings: (() -> Unit)? = null,
    /** This chat is itself a side chat. */
    sidePane: SidePane? = null,
    /** Reads the saved contacts that a payment card typed here can bill to. */
    billingContacts: suspend () -> List<VaultItem> = { emptyList() },
) {
    val colors = Nadi2Theme.colors
    // On a phone an open page lies over the messages.
    val page = LocalPageHost.current?.takeIf { !wide && it.request != null }
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val now by produceState(Clock.System.now()) {
        while (true) {
            delay(60_000)
            value = Clock.System.now()
        }
    }
    val choices = LocalChatChoices.current
    val zone = remember { TimeZone.currentSystemDefault() }
    val timeLabels = chatTimeLabels()
    val transcript = remember(state.messages, state.helpers, state.runTriggers, state.userId, state.pendingReactions) {
        transcriptView(state.shown, state.runTriggers, state.userId, state.pendingReactions)
    }
    val onReact: ((String, String) -> Unit)? = if (canReact) ({ id, emoji -> scope.launch { store.react(id, emoji) } }) else null
    val pinsState = pins?.state?.collectAsState()?.value
    val pinnedIds = remember(pinsState?.pins) { pinsState?.pins?.mapTo(HashSet()) { it.messageId }.orEmpty() }
    val onPin: ((ChatMessage) -> Unit)? = if (pins != null && readOnlyBanner == null) ({ message ->
        scope.launch { pins.setPinned(message.id, message.id !in pinnedIds, message.plainText.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(140), image = message.parts.any { it is MessagePart.Image }) }
    }) else null
    val pinDetail = chatPinDetail(state.messages, header, now, zone, timeLabels)
    // A pin picked from the list or a card that waits: the message, loaded if need be, ringed for a moment.
    var ringed by remember(store) { mutableStateOf<Pair<String, JumpRing>?>(null) }
    var jumpTo by remember(store) { mutableStateOf<Pair<String, JumpRing>?>(null) }
    var pinNotice by remember(store) { mutableStateOf<String?>(null) }
    val goneNotice = stringResource(Res.string.pins_gone)
    val cardGone = stringResource(Res.string.needs_you_gone)
    val showCard: suspend (String) -> Unit = { id ->
        pinNotice = null
        if (store.reveal(id)) jumpTo = id to JumpRing.NEEDS_YOU else pinNotice = cardGone
    }
    LaunchedEffect(jumpRequest) {
        val id = jumpRequest ?: return@LaunchedEffect
        if (jumpToCard) showCard(id) else {
            pinNotice = null
            if (store.reveal(id)) jumpTo = id to JumpRing.JUMP else pinNotice = goneNotice
        }
        onJumpHandled()
    }
    LaunchedEffect(pins) {
        if (pins == null) return@LaunchedEffect
        pins.load()
        pins.jumps.collect { id ->
            pinNotice = null
            if (store.reveal(id)) jumpTo = id to JumpRing.JUMP else pinNotice = goneNotice
        }
    }
    LaunchedEffect(ringed) {
        if (ringed != null) {
            delay(JUMP_RING_MS)
            ringed = null
        }
    }
    val items = remember(transcript, now, header.group, timeLabels, choices.toolActivity, state.readUpTo) {
        val shown = transcript.messages.filter { choices.toolActivity || !it.isStepsOnly }
        val unreadFrom = unreadDividerId(shown, state.readUpTo, if (state.hasOlder) state.messages.firstOrNull()?.seq else null, state.userId)
        chatItems(shown, now, zone, header.group, timeLabels, transcript.reactions, transcript.peerLines, unreadFrom)
    }
    // The conversation between two bots that lies over the chat, opened from one of its lines.
    var peerChat by remember(store) { mutableStateOf<OpenPeerChat?>(null) }
    val focusManager = LocalFocusManager.current
    val openPeerChat: (ChatMessage, PeerExchange) -> Unit = { message, line ->
        focusManager.clearFocus()
        peerChat = OpenPeerChat(store.peerChat(message.botId ?: store.target.botId, line.peerBotId), line.peerBotName)
    }
    peerChat?.let { open -> LaunchedEffect(open) { open.chat.follow(store.state) } }
    val members = remember(state.members, header.members, knownBots) { (knownBots + header.members + state.members).associateBy { it.botId } }
    val listState = rememberLazyListState()
    val room = rememberChatBottomRoom(listState, wideGap = if (!wide) null else if (narrow) 12.dp else 18.dp)
    val swipe = rememberChatSwipe()
    val trackpad = if (Nadi2Theme.isDesktop) rememberTrackpadReplies(swipe) else null
    val find = remember(store) { FindInChatState() }
    val findQuery = find.query.text.toString()
    val matches = remember(items, findQuery, find.open) { if (find.open) findMatches(items, findQuery) else emptyList() }
    val currentMatch = matches.getOrNull(find.index.coerceIn(0, (matches.size - 1).coerceAtLeast(0)))
    val retry: () -> Unit = { scope.launch { store.load(userInitiated = true) } }
    val enterSends = choices.enterSends ?: wide
    // Why `/btw` did not start a side chat, until the next send.
    var sideNotice by remember(store) { mutableStateOf<String?>(null) }
    // Why a passage or what was typed about one was not taken, until the next.
    var quoteNotice by remember(store) { mutableStateOf<String?>(null) }
    var sideStarting by remember(store) { mutableStateOf(false) }
    val sideTexts = listOf(Res.string.side_chat_needs_message, Res.string.side_chat_text_only, Res.string.side_chat_not_started).map { stringResource(it) }
    val startSideChat: (OutgoingText) -> Unit = { question ->
        val at = store.state.value.sideChatStart()
        sideNotice = null
        if (at == null) {
            sideNotice = sideTexts[0]
        } else if (question.text.isNotEmpty() && (draft.quote != null || draft.pages.isNotEmpty() || draft.cites.chipCount(draft.text.text) > 0 || store.files?.state?.value?.files?.isNotEmpty() == true)) {
            sideNotice = sideTexts[1]
        } else if (sideChats != null && !sideStarting) {
            sideStarting = true
            scope.launch {
                val error = sideChats.start(at, question)
                sideStarting = false
                if (error != null) sideNotice = error.takeIf { it !is Nadi2Error.Network }?.message?.ifBlank { null } ?: sideTexts[2]
                else if (question.text.isNotEmpty()) draft.sent()
            }
        }
    }
    val latestStartSide by rememberUpdatedState(startSideChat)
    val sideLines = sideChats?.store?.chats?.collectAsState()?.value?.groupBy { it.messageId }.orEmpty()
    LaunchedEffect(sideChats) { sideChats?.store?.load() }
    val haptics = LocalHaptics.current
    LaunchedEffect(store, haptics) { store.done.collect { haptics.perform(HapticMoment.SUCCESS) } }
    val sendNow: () -> Unit = send@{
        sideNotice = null
        quoteNotice = null
        val asked = if (sideChats == null) null else sideChatQuestion(draft.text.text.toString())
        if (asked != null) {
            startSideChat(outgoingText(asked, draft.skills, draft.apps, bots = draft.bots.tags.map { it.bot }))
            if (asked.isEmpty()) draft.text.clearText()
            return@send
        }
        val cited = draft.cites.serialise(draft.text.text)
        val about = citingMessage(cited.text, draft.pages, store.state.value.messages, draft.quote, quotesPassages = cited.quotes.isNotEmpty())
        val outgoing = outgoingText(about.text, draft.skills, draft.apps, cited.quotes.mapNotNull { it.comment }, draft.bots.tags.map { it.bot })
        if (store.send(outgoing.text, about.reply, outgoing.connectionIds, cited.quotes, outgoing.botIds)) {
            haptics.perform(HapticMoment.IMPACT)
            draft.sent()
        }
    }
    // What is being said still belongs to the message.
    val send: () -> Unit = { if (dictation?.active == true) dictation.finish(sendNow) else sendNow() }
    // A bot at work would read it as words added to what it is doing.
    val compacts = !header.group && readOnlyBanner == null && !state.working
    val allOffers = remember(offers, compacts, sideChats, knownBots, header.group, header.members, state.members) {
        offers.copy(
            bots = knownBots,
            memberIds = if (header.group) state.members.ifEmpty { header.members }.mapTo(HashSet()) { it.botId } else emptySet(),
            actions = listOfNotNull(SlashAction.COMPACT.takeIf { compacts }) + offers.actions + listOfNotNull(SlashAction.SIDE_CHAT.takeIf { sideChats != null }),
            onAction = {
                when (it) {
                    SlashAction.COMPACT -> store.compact()
                    SlashAction.SIDE_CHAT -> latestStartSide(OutgoingText(""))
                    else -> offers.onAction(it)
                }
            },
        )
    }
    val composerPicker = rememberComposerPicker(draft, allOffers)
    val composerFocus = remember { FocusRequester() }
    val tooManyQuotes = stringResource(Res.string.quote_too_many, MAX_CITES)
    val tooLongComment = stringResource(Res.string.quote_too_long, ANSWER_LIMIT)
    val onQuote: ((ReplyQuote) -> Unit)? = if (readOnlyBanner != null) null else { quote ->
        quoteNotice = null
        val text = draft.text.text
        if (quote.whole) {
            // A reply to a whole message quotes nothing, so it takes the place of any quotes. What was typed stays.
            if (draft.cites.chipCount(text) > 0) draft.text.setTextAndPlaceCursorAtEnd(draft.cites.withoutChips(text))
            draft.quote = quote
        } else if (draft.cites.spans(text).none { draft.cites.passage(it.chip)?.let { p -> p.messageId == quote.messageId && p.text == quote.text } == true }) {
            if (citeInto(draft.text, draft.cites, Passage(quote.text, quote.messageId, pinDetail(quote.messageId).orEmpty()))) draft.quote = null else quoteNotice = tooManyQuotes
        }
        composerFocus.requestFocus()
    }
    if (sidePane == null && readOnlyBanner == null) TakesPageQuotes(draft.text, draft.pages, composerFocus) { quoteNotice = tooManyQuotes }
    val dictate: (() -> Unit)? = dictation?.let {
        {
            readAloud?.stop()
            it.start { words -> draft.text.edit { append(if (length == 0 || asCharSequence().last().isWhitespace()) words else " $words") } }
        }
    }
    val latestDictate by rememberUpdatedState(dictate)
    val selections = remember { mutableListOf<() -> Boolean>() }
    val keyboard = Nadi2Theme.isDesktop
    LaunchedEffect(commands, keyboard) {
        if (keyboard) commands?.commands?.collect { command ->
            // An open dialog keeps the keyboard, and so does a conversation over the chat.
            if (LayersOverNativeViews.count > 0 || peerChat != null) return@collect
            when (command) {
                AppCommand.FindInChat -> find.show()
                is AppCommand.FocusMessage -> if (readOnlyBanner == null) {
                    composerFocus.requestFocus()
                    if (command.typed.isNotEmpty()) draft.text.edit { append(command.typed) }
                }
                AppCommand.QuoteSelection -> selections.any { it() }
                AppCommand.Dictate -> if (dictation?.active == false) latestDictate?.invoke()
                else -> Unit
            }
        }
    }
    /** What a swipe on the message does; null for one that cannot be answered. */
    val swipeReply: (ChatMessage?) -> (() -> Unit)? = { message -> if (onQuote == null || message == null || !message.takesReply) null else message.quote()?.let { { onQuote(it) } } }
    val reply: (String) -> Unit = { id -> store.state.value.messages.firstOrNull { it.id == id }?.quote()?.let { onQuote?.invoke(it) } }
    LaunchedEffect(replyRequest) {
        if (replyRequest != null) {
            reply(replyRequest)
            onReplyHandled()
        }
    }
    val showInChat: (String) -> Unit = { id ->
        scope.launch {
            pinNotice = null
            if (store.reveal(id)) jumpTo = id to JumpRing.JUMP else pinNotice = goneNotice
        }
    }
    val files = store.files
    val filesState by (files?.state ?: remember { MutableStateFlow(ComposerFilesState()) }).collectAsState()
    val picker = rememberAttachmentPicker { picked -> files?.add(picked) }
    var fileNotice by remember { mutableStateOf<String?>(null) }
    val copied = stringResource(Res.string.chat_copied)
    val onCopied = remember(copied) { { fileNotice = copied } }
    readAloud?.problem?.let { problem ->
        val why = readAloudProblem(problem)
        LaunchedEffect(problem) {
            fileNotice = why
            readAloud.problemShown()
        }
    }
    if (dictation != null) DictationProblems(dictation, onVoiceSettings) { fileNotice = it }
    LaunchedEffect(fileNotice) {
        if (fileNotice != null) {
            delay(3_500)
            fileNotice = null
        }
    }
    val windowViewer = LocalImageViewerHost.current
    val paneViewer = remember { ImageViewerHost() }
    val viewer = windowViewer ?: paneViewer
    // On a computer the keyboard is the composer's again once a picture waiting in it is closed.
    val viewsUnsent = viewer.request?.unsent?.files === store.files && viewer.request?.unsent != null
    if (keyboard && viewsUnsent) DisposableEffect(Unit) { onDispose { runCatching { composerFocus.requestFocus() } } }
    val you = stringResource(Res.string.viewer_you)
    val captionFormat = stringResource(Res.string.viewer_by)
    val latestHeader by rememberUpdatedState(header)
    val latestMembers by rememberUpdatedState(members)
    val latestLabels by rememberUpdatedState(timeLabels)
    val latestPlace by rememberUpdatedState(LocalChatPlace.current)
    val onPicture: @Composable (ViewerImage) -> List<PlaceAction> = remember(store) {
        { image ->
            val place = latestPlace
            val message = image.messageId?.let { id -> store.state.value.messages.firstOrNull { it.id == id && it.delivery == Delivery.SENT } }
            val picture = message?.parts?.firstNotNullOfOrNull { part -> (part as? MessagePart.Image)?.takeIf { it.artifactId == image.artifactId } }
            if (place == null || message == null || picture == null) emptyList() else place.features.flatMap { it.pictureActions(place, message, picture, inViewer = true) }
        }
    }
    // Opened from here, as a table of a message is.
    var tableFile by remember(store) { mutableStateOf<TableFile?>(null) }
    val fileHost = remember(store.target, viewer, you, captionFormat) {
        ChatFileHost(
            target = store.target,
            onOpenImage = { id ->
                val pictures = viewerImages(store.state.value.messages, latestHeader, latestMembers, you, captionFormat, Clock.System.now(), zone, latestLabels)
                viewer.open(ViewerRequest(pictures, pictures.indexOfFirst { it.artifactId == id }.coerceAtLeast(0), store.target, more = onPicture))
            },
            onNotice = { fileNotice = it },
            onOpenTable = { tableFile = it },
        )
    }
    val canAttach = files != null && readOnlyBanner == null && picker.sources.isNotEmpty()
    // Not while a conversation of two bots lies over the message box.
    val takesFiles = canAttach && peerChat == null
    val filesLeft = filesState.limits.maxCount - filesState.files.size
    var dragging by remember { mutableStateOf(false) }
    // A reply that waits for an answer shows as its card, not as being written.
    val writing = remember(state.writing, choices) { state.writing.map { it.shown(choices) } }
    // From all of what the bots do, also what Settings leaves out of the reply, as on the web. Null while a reply is written in sight.
    val workingLine = remember(state.writing, choices.streamReplies) { workingLine(state.writing, streamed = choices.streamReplies) }
    // A plan that ended is told over the message box, once, and not as a failed reply.
    val fixes = RunErrorFixes(onChooseModel, onConnectModel, onAddCredit, onResubscribe)
    val botsPaused = readOnlyBanner == null && state.failures.any { it.message.trim() == PLAN_ENDED }
    val failures = if (botsPaused) state.failures.filter { it.message.trim() != PLAN_ENDED } else state.failures
    val toolForms = remember(store) { HashMap<String, ToolFormState>() }
    val draftForms = remember(store) { HashMap<String, DraftFormState>() }
    val openSteps = remember(store) { OpenSteps() }
    // The card whose form is open. The form is drawn here, not in the list, so a row leaving the screen does not close it.
    var formFor by remember(store) { mutableStateOf<String?>(null) }
    val cardHost = if (readOnlyBanner != null) null else CardHost(
        access = state::cardAccess,
        sent = state.answers::get,
        onAnswer = { id, answer -> scope.launch { store.answer(id, answer) } },
        onDismiss = { id -> scope.launch { store.dismiss(id) } },
        onChoose = { id, option -> scope.launch { store.choose(id, option) } },
        onDismissChoice = { id -> scope.launch { store.dismissChoice(id) } },
        onConnectApp = onConnectApp,
        onToolAnswer = { id, values -> scope.launch { store.answerToolQuestion(id, values) } },
        onSecret = { id, value -> scope.launch { store.answerSecret(id, value) } },
        onOpenForm = { formFor = it },
        forms = toolForms, drafts = draftForms, savedRule = state.savedRules::get,
    )
    val cardRules = cards?.rules
    cardRules?.open?.let { rule ->
        // Answered elsewhere, the card takes no rule any more. What became of an answer from here still shows.
        val waits = cardHost != null && (rule.messageId in state.answers || cardRules.waits(rule.messageId))
        if (waits) CardRuleHost(cardRules, rule, state.answers[rule.messageId]) else LaunchedEffect(rule) { cardRules.close() }
    }
    val formMessage = formFor?.let { id -> state.messages.firstOrNull { it.id == id } }
    // The one an answer goes to: another ask of its message can come before it.
    val formCard = formMessage?.parts?.firstNotNullOfOrNull { part -> (part as? MessagePart.Secret)?.takeIf { it.waitsForPerson } }
    if (cardHost != null && formMessage != null && formCard != null && state.cardAccess(formMessage, formCard) == CardAccess.OPEN) {
        val id = formMessage.id
        val close = { if (formFor == id) formFor = null }
        if (formCard.kind == SecretKind.LOGIN) LoginFormHost(
            formCard, state.answers[id],
            onSend = { values, remember -> scope.launch { if (store.answerLogin(id, values, remember)) close() } },
            onDismissRequest = { scope.launch { if (store.dismiss(id)) close() } },
            onClose = close,
        ) else androidx.compose.runtime.key(id) {
            SecretFormHost(
                formCard, state.answers[id], billingContacts,
                onSend = { value, failed -> scope.launch { if (store.answerSecret(id, value)) close() else failed() } },
                onDismissRequest = { failed -> scope.launch { if (store.dismiss(id)) close() else failed() } },
                onClose = close,
            )
        }
    }
    val rows = remember(items, failures, writing, workingLine != null) { chatRows(items, failures, writing, atWork = workingLine != null) }
    val latestRows by rememberUpdatedState(rows)
    // What waits for the person here, also in messages that are not loaded, where the server lists it.
    val needsYou = LocalNeedsYou.current
    val waitingCards = needsYou?.store?.state?.collectAsState()?.value
    val sideChatId = sidePane?.id
    val listed = remember(waitingCards, store, sideChatId, onOpenSideCard != null) {
        waitingCards?.inChat(store.target, sideChatId).orEmpty().filter { it.sideChatId == sideChatId || onOpenSideCard != null }
    }
    val needed = remember(state.messages, state.runs, state.userId, listed, sideChatId, readOnlyBanner == null) {
        if (readOnlyBanner != null) emptyList() else neededCards(state, listed, sideChatId)
    }
    val noticePlace = remember(store) { NoticePlace() }
    // A card that came or went here is news for every other place that shows it.
    val waitingHere = remember(state.messages, state.runs, state.userId) { state.needingYou.map { it.id } }
    val waitedBefore = remember(store) { arrayOf<List<String>?>(null) }
    LaunchedEffect(waitingHere) {
        if (waitedBefore[0] != null) needsYou?.store?.refreshSoon()
        waitedBefore[0] = waitingHere
    }
    // Failed replies, then replies being written.
    val liveKeys = failures.map { "fail-${it.runId}" } + writing.map { "run-${it.runId}" }

    LoadOlderWhenAtTop(listState, store, state)
    // Read here and not in its row, which is first drawn in the middle of a scroll.
    val olderOffline = stringResource(Res.string.chat_older_offline)
    val jumpIndex by rememberUpdatedState(jumpTo?.let { (id) ->
        rows.asReversed().indexOfFirst { row -> (row as? ChatRowItem.Item)?.item?.holds(id) == true }.takeIf { it >= 0 }
    })
    LaunchedEffect(jumpTo) {
        val jump = jumpTo ?: return@LaunchedEffect
        // The message may be a page or two back, still being drawn.
        val index = withTimeoutOrNull(3_000) { snapshotFlow { jumpIndex }.filterNotNull().first() }
        if (index == null) {
            jumpTo = null
            return@LaunchedEffect
        }
        // In a chat that has just opened, how much shows is known once it is drawn.
        withTimeoutOrNull(3_000) { snapshotFlow { room.box > 0 && listState.layoutInfo.viewportSize.height > 0 && listState.layoutInfo.beforeContentPadding >= room.covered }.first { it } }
        try {
            listState.animateScrollToItem(index, -listState.shownHeight / 3)
        } catch (e: CancellationException) {
            // Another scroll took over, such as the person's own: the ring still says which one it is.
            currentCoroutineContext().ensureActive()
        }
        ringed = jump
        jumpTo = null
    }
    // The current match scrolls to the middle of the transcript.
    LaunchedEffect(currentMatch) {
        val match = currentMatch ?: return@LaunchedEffect
        val index = rows.asReversed().indexOfFirst { it.key == match.itemKey }
        if (index < 0) return@LaunchedEffect
        listState.animateScrollToItem(index, -listState.shownHeight / 3)
    }
    // A new message at the bottom scrolls into view when the reader was already at the bottom, and
    // the reader's own from anywhere. The first row is the room for the bots at work, and the message
    // that was the newest before is the third.
    LaunchedEffect(items.lastOrNull()?.key) {
        val sending = (items.lastOrNull() as? ChatItem.Message)?.takeIf { it.message.delivery == Delivery.SENDING }
        if (sending != null) {
            // Under it comes the reply being written, which can fill the screen: the message shows
            // above as much of that as leaves it in view. With less under it this is the bottom.
            val index = rows.asReversed().indexOfFirst { it.key == sending.key }.coerceAtLeast(0)
            listState.animateScrollToItem(index, -listState.shownHeight * 3 / 5)
        } else if (jumpTo == null && listState.firstVisibleItemIndex <= 2) {
            listState.animateScrollToItem(0)
        }
    }
    LaunchedEffect(liveKeys.lastOrNull()) {
        // A chat that opens for a jump hears of its bots at work in the middle of it.
        if (jumpTo == null && liveKeys.isNotEmpty() && listState.firstVisibleItemIndex <= 2) listState.animateScrollToItem(0)
    }

    val picking = remember(store) { MessagePicking() }
    if (picking.on) SystemBack(enabled = true, picking::end)
    // Opened from here, so a table stays open when its message scrolls away.
    var table by remember(store) { mutableStateOf<MdBlock.Table?>(null) }
    val latestReply by rememberUpdatedState(reply)
    val latestShow by rememberUpdatedState(showInChat)
    val richCards = remember(store, canStopHelpers, onOpenBot, onAddCredit, readOnlyBanner == null, onOpenHelper) {
        RichCardHost(
            onStopHelper = if (canStopHelpers && readOnlyBanner == null) ({ id -> scope.launch { store.stopHelper(id) } }) else null,
            onOpenHelper = onOpenHelper,
            onReply = if (readOnlyBanner == null) ({ latestReply(it) }) else null,
            onShowInChat = { latestShow(it) },
            onAddCredit = onAddCredit,
            onOpenBot = onOpenBot,
        )
    }
    val selecting = LocalTextSelecting.current ?: remember { TextSelecting() }
    val listArea = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val shownArea = remember(room) {
        { listArea[0]?.takeIf { it.isAttached }?.boundsInWindow()?.let { it.copy(bottom = it.bottom - room.covered) } }
    }
    CompositionLocalProvider(
        LocalShownArea provides shownArea,
        LocalTextSelecting provides selecting,
        LocalChatFileHost provides fileHost, LocalCardHost provides cardHost, LocalOpenSteps provides openSteps, LocalOnCopied provides onCopied, LocalMessagePicking provides picking.takeUnless { Nadi2Theme.isDesktop }, LocalSelections provides selections,
        LocalRichCardHost provides richCards, LocalChatCards provides cards, LocalReadAloud provides readAloud, LocalExpandTable provides { table = it },
    ) {
    Box(
        Modifier
            .fillMaxSize()
            .endsTextSelection(selecting)
            .then(if (wide) Modifier else Modifier.imePadding().keyboardFollowsDrag { room.covered })
            .then(if (takesFiles) Modifier.attachmentDropTarget(onHover = { dragging = it }, onDrop = { files.add(it) }) else Modifier)
            .onPreviewKeyEvent { event ->
                // Command O opens the file chooser on a computer.
                if (takesFiles && wide && event.type == KeyEventType.KeyDown && event.key == Key.O && (event.isMetaPressed || event.isCtrlPressed) &&
                    AttachSource.FILES in picker.sources
                ) {
                    picker.pick(AttachSource.FILES, filesLeft)
                    true
                } else {
                    false
                }
            },
    ) {
        // Under a conversation of two bots the chat stays as it is, out of reach.
        val under = peerChat != null
        Box(
            Modifier.fillMaxSize().background(colors.background).alpha(if (dragging) 0.35f else 1f)
                .then(if (under) Modifier.clearAndSetSemantics {} else Modifier)
                .focusProperties { onEnter = { if (under) cancelFocusChange() } }
                .focusGroup(),
        ) {
            val notice = state.notice?.text() ?: sideNotice?.let { said(it) } ?: quoteNotice ?: pinsState?.notice?.text() ?: pinNotice ?: modelNotice
            val place = LocalChatPlace.current
            val onBox = if (place == null || readOnlyBanner != null) emptyList() else place.features.mapNotNull { it.onComposer(place) }
            // In every chat, also one that is only read. Beside the chat, a side chat leaves it to the chat.
            val meetingBar = if (sidePane == null || !wide || !narrow) meetingBar() else null
            // Something stands on the message box.
            val crowded = notice != null || onBox.isNotEmpty() || meetingBar != null || botsPaused || draft.skills.isNotEmpty() || draft.quote != null || draft.pages.isNotEmpty() || draft.largePaste != null || filesState.files.isNotEmpty() || filesState.skipped.isNotEmpty()
            val reading: @Composable ColumnScope.() -> Unit = {
                if (sidePane != null) {
                    val name = @Composable { Text(stringResource(Res.string.composer_side_chat), Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.cardTitle, maxLines = 1) }
                    if (wide) PaneHeader(
                        actions = { Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.side_chat_close), sidePane.onClose, tint = colors.mutedForeground, square = true) },
                    ) { name() }
                    else TopBar(hairline = true, leading = { BackButton(0, sidePane.onClose) }, trailing = {}, center = { name() })
                } else if (!showHeader) {
                    // The window's top strip carries the chat's name and its buttons.
                } else if (wide) {
                    PaneHeader(
                        startInset = if (onShowList != null) -Nadi2Spacing.sm else 0.dp,
                        actions = {
                            if (pins != null) PinnedMessagesButton(pins, pinDetail)
                            if (onOpenProfile != null) {
                                Nadi2IconButton(Nadi2Icons.PanelRight, stringResource(Res.string.chat_bot_profile), onOpenProfile, tint = colors.mutedForeground, square = true)
                            }
                        },
                    ) {
                        if (onShowList != null) SidebarToggleButton(listOpen = false, onClick = onShowList)
                        ChatTitle(header, 26.dp, onOpenProfile)
                    }
                } else {
                    TopBar(
                        hairline = true,
                        leading = { BackButton(unreadElsewhere, onBack, needsYouElsewhere) },
                        trailing = {
                            if (place != null) ChatFeatureButtons(place.features, place.row)
                            if (pins != null) PinnedMessagesButton(pins, pinDetail)
                        },
                        center = {
                            ChatTitle(header, 28.dp, onOpenProfile)
                        },
                    )
                }
                if (readOnlyBanner != null) {
                    val inset = if (wide) Nadi2Spacing.lg else Nadi2Spacing.md
                    Box(Modifier.fillMaxWidth().padding(start = inset, end = inset, top = Nadi2Spacing.md)) { readOnlyBanner() }
                }
                if (needed.isNotEmpty()) {
                    val at = noticePlace.of(needed)
                    val go: (Int) -> Unit = { index ->
                        noticePlace.show(needed, index)
                        val card = needed[index]
                        if (card.sideChatId != null) onOpenSideCard?.invoke(card.sideChatId, card.messageId) else scope.launch { showCard(card.messageId) }
                    }
                    val side by remember(listState, needed) {
                        derivedStateOf {
                            val id = needed.singleOrNull()?.takeIf { it.sideChatId == null }?.messageId
                            val index = if (id == null) -1 else latestRows.asReversed().indexOfFirst { row -> (row as? ChatRowItem.Item)?.item?.holds(id) == true }
                            val shown = listState.layoutInfo.visibleItemsInfo
                            when {
                                // One that is not loaded is further up.
                                index < 0 || shown.isEmpty() || index > shown.last().index -> CardSide.ABOVE
                                index < shown.first().index -> CardSide.BELOW
                                else -> CardSide.IN_VIEW
                            }
                        }
                    }
                    NeedsYouNotice(needed[at].subject(), at + 1, needed.size, side, onOpen = { go(at) }, onNext = { go((at + 1) % needed.size) })
                }
                val neverLoaded = state.messages.isEmpty() && state.unreachable
                val listOffline = LocalListOffline.current
                if (state.offline || listOffline != null) {
                    OfflineBanner(
                        stringResource(if (neverLoaded) Res.string.chat_offline_empty else Res.string.home_offline, cannotReach()),
                        trying = state.trying || listOffline?.trying == true,
                        onRetry = {
                            if (state.offline) retry()
                            listOffline?.retry?.invoke()
                        },
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { listArea[0] = it }, contentAlignment = Alignment.TopCenter) {
                    val side = if (narrow) 16.dp else if (wide) 32.dp else 20.dp
                    val density = LocalDensity.current
                    val columnWidth = if (wide) Nadi2Theme.dimens.threadMaxWidth else Dp.Unspecified
                    val padding = remember(side, density, room) { RoomPadding(side, top = 14.dp, bottom = UnderWorkingRow, density, room) }
                    when {
                        // The device's copy is there in a moment.
                        state.opening -> Unit
                        state.loading && state.messages.isEmpty() -> Box(Modifier.fillMaxSize().roomBelow(room::covered)) { Spinner() }
                        state.error != null && state.messages.isEmpty() -> Box(Modifier.fillMaxSize().roomBelow(room::covered), contentAlignment = Alignment.TopCenter) { RetryLine(state.error!!.userText(), retry) }
                        transcript.messages.isEmpty() && !state.unreachable && liveKeys.isEmpty() -> if (readOnlyBanner == null) Text(
                            stringResource(Res.string.chat_say_hello, header.title),
                            Modifier.fillMaxWidth().padding(top = 120.dp),
                            color = colors.faintForeground,
                            style = Nadi2Theme.type.secondary,
                            textAlign = TextAlign.Center,
                        )
                        else -> LazyColumn(
                            Modifier.fillMaxSize().fadesBehindBox(room, colors.background, crowded).then(
                                if (trackpad != null || picking.on) Modifier else Modifier.chatSwipes(swipe, listState) { key ->
                                    swipeReply(items.firstNotNullOfOrNull { (it as? ChatItem.Message)?.takeIf { row -> row.key == key }?.message })
                                },
                            ),
                            state = listState,
                            reverseLayout = true,
                            contentPadding = padding,
                            verticalArrangement = Arrangement.spacedBy(Nadi2Theme.dimens.messageGap),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val width = Modifier.widthIn(max = columnWidth).fillMaxWidth()
                            items(rows.asReversed(), key = { it.key }) { row ->
                                Box(width) {
                                    when (row) {
                                        // As high without a bot at work, so that nothing moves as one begins or ends.
                                        is ChatRowItem.Working -> Box(Modifier.pulledUp(Nadi2Theme.dimens.messageGap - WorkingGap).heightIn(min = workingRowHeight()), contentAlignment = Alignment.CenterStart) { if (workingLine != null && row.runs.isNotEmpty()) {
                                            val names = if (header.group) row.runs.mapNotNull { run -> run.botId?.let { members[it] }?.name }.distinct().joinToString().ifEmpty { null } else null
                                            WorkingRow(workingBots(row.runs, header, members), workingWords(workingLine), names = names)
                                        } }
                                        is ChatRowItem.Live -> SwipedRow(swipe, row.key, time = { null }) { LiveReply(row.run, header, members, showAuthor = startsRun(rows, row)) }
                                        is ChatRowItem.Failed -> FailedReply(row.failure, if (readOnlyBanner == null) fixes else RunErrorFixes(), onRetry = { scope.launch { store.retry(row.failure.runId) } }, botName = row.failure.botId?.let { members[it]?.name } ?: header.title)
                                        is ChatRowItem.Item -> when (val item = row.item) {
                                            is ChatItem.Separator -> DateSeparator(item.text)
                                            is ChatItem.Unread -> UnreadDivider()
                                            is ChatItem.Call -> {
                                                val at = currentMatch?.takeIf { it.itemKey == item.key }?.occurrence ?: -1
                                                CompositionLocalProvider(LocalFindMarks provides if (find.open && matches.isNotEmpty()) FindMarks(findQuery, at) else null) {
                                                    CallCard(item.call, botName = item.call.messages.firstNotNullOfOrNull { it.botId }?.let { members[it]?.name } ?: header.title, wide, ringed = ringed?.first?.let(item::holds) == true)
                                                }
                                            }
                                            is ChatItem.Message -> {
                                                val marks = if (find.open && matches.isNotEmpty()) {
                                                    FindMarks(findQuery, if (currentMatch?.itemKey == item.key) currentMatch.occurrence else -1)
                                                } else {
                                                    null
                                                }
                                                val time = { item.message.createdAt?.let { timeLabels.time(it.toLocalDateTime(zone).time) } }
                                                CompositionLocalProvider(LocalFindMarks provides marks, LocalMessageTime provides if (keyboard) time() else null) {
                                                    val fingers = if (trackpad == null) Modifier else Modifier.trackpadReply(trackpad, item.key) { swipeReply(item.message) }
                                                    SwipedRow(swipe.takeIf { item.message.role != MessageRole.SYSTEM }, item.key, time, fingers) {
                                                        PickableMessage(item.message, picking) { MessageRow(
                                                            item, header, members, onQuote, onResend = store::resend, onDiscard = store::discard, onOpenPeer = openPeerChat, onReact = onReact,
                                                            onPin = onPin, pinned = item.message.id in pinnedIds, ringed = ringed?.takeIf { it.first == item.message.id }?.second,
                                                            onShowInChat = showInChat,
                                                            sideChats = sideLines[item.message.id].orEmpty(), onOpenSideChat = { sideChats?.open(it) },
                                                        ) }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            // There as long as something older is, so that loading it changes neither the count of rows nor their place.
                            if (state.hasOlder) item(key = "older") { OlderMessages(state.loadingOlder, olderOffline.takeIf { state.olderWaits }, width) }
                        }
                    }
                    if (find.open) {
                        FindBar(find, matches.size, Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 12.dp))
                    }
                    JumpToNewest(
                        rememberAwayFromNewest(listState, room = workingRoom()),
                        onClick = { scope.launch { listState.animateScrollToItem(0) } },
                        modifier = Modifier.align(Alignment.BottomCenter).roomBelow(room::covered).padding(bottom = 12.dp),
                    )
                }
            }
            if (wide) {
                Column(Modifier.fillMaxSize()) { reading() }
            } else {
                // An open page lies over the messages, ends over the composer, and leads back to them.
                val messages = PhonePage("messages") { Column(Modifier.fillMaxSize()) { reading() } }
                val opened = page?.let { host ->
                    PhonePage("page") {
                        Column(Modifier.fillMaxSize().roomBelow(room::covered)) {
                            PhonePageBar(host) { fileNotice = it }
                            PageContent(host, Modifier.testTag(OPEN_PAGE_TAG).weight(1f).fillMaxWidth())
                        }
                    }
                }
                PhonePages(listOfNotNull(messages, opened), onBack = { page?.close() })
            }
            val side = if (wide && !narrow) 32.dp else 12.dp
            Column(
                Modifier.align(Alignment.BottomCenter).roomBelow(room::gap).onSizeChanged { room.boxResized(it.height) }.fillMaxWidth().padding(start = side, end = side, top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                notice?.let {
                    Text(it, Modifier.padding(bottom = 6.dp), color = colors.destructive, style = Nadi2Theme.type.caption)
                }
                if (botsPaused) BotsPausedCard(onResubscribe, Modifier.keepsTouches().widthIn(max = if (wide) Nadi2Theme.dimens.threadMaxWidth else Dp.Unspecified))
                for (content in onBox + listOfNotNull(meetingBar)) Box(Modifier.keepsTouches().widthIn(max = if (wide) Nadi2Theme.dimens.threadMaxWidth else Dp.Unspecified).padding(bottom = 8.dp)) { content() }
                val composer = @Composable {
                    ChatComposer(
                        store, state, header, draft, wide, enterSends,
                        attachments = picker,
                        canAttach = canAttach,
                        picker = composerPicker,
                        focus = composerFocus,
                        onSend = send,
                        onDictate = dictate,
                        dictation = dictation,
                        model = modelButton,
                        modelMenu = modelMenu,
                        onShowInChat = showInChat,
                        onTooLong = { quoteNotice = tooLongComment },
                        onOpenUnsent = { id -> files?.let { viewer.openUnsent(it, id) } },
                    )
                }
                when {
                    picking.on -> Box(Modifier.keepsTouches()) { PickBar(picking, state.messages) }
                    readOnlyBanner != null -> Unit
                    canAttach -> PasteMenuAttaches(onFiles = { files.add(it) }, composer)
                    else -> composer()
                }
            }
        }
        peerChat?.let { open ->
            val peerId = open.chat.peerBotId
            val selfId = open.chat.botId.orEmpty()
            val host = PeerChatHost(
                open,
                self = if (header.group) members[selfId] ?: ChatMember(selfId, "", "") else ChatMember(selfId, header.title, header.botColor.orEmpty(), header.logoAvatar),
                peer = members[peerId] ?: ChatMember(peerId, "", ""),
                onClose = { peerChat = null },
                onRetry = { scope.launch { open.chat.retry() } },
                onOpenImage = { id, conversation, nameOf ->
                    val pictures = viewerImages(conversation, nameOf, captionFormat, Clock.System.now(), zone, timeLabels)
                    viewer.open(ViewerRequest(pictures, pictures.indexOfFirst { it.artifactId == id }.coerceAtLeast(0), store.target))
                },
                onNotice = { fileNotice = it },
                notice = fileNotice,
            )
            // A picture or a video fills the window. A sheet would lie over it, so it makes way and is back after.
            val covered = viewer.request != null || LocalVideoHost.current?.request != null
            if (wide || Nadi2Theme.isDesktop) PeerChatPane(host, wide, covered || table != null || tableFile != null) else if (!covered) PeerChatSheet(host)
        }
        table?.let { TableViewer(it, onClose = { table = null }) }
        tableFile?.let { TableFileViewer(it, onClose = { tableFile = null }) }
        if (dragging) DropTargetOverlay(filesState.limits)
        if (peerChat == null) fileNotice?.let { FileNoticeToast(it, Modifier.align(Alignment.BottomCenter).roomBelow(room::covered).padding(bottom = 18.dp)) }
        if (windowViewer == null) ImageViewerLayer(paneViewer)
    }
    }
}

/** A short line after opening or saving a file or copying a message, over the bottom of the chat. */
@Composable
internal fun FileNoticeToast(text: String, modifier: Modifier) {
    Text(
        text,
        modifier
            .padding(horizontal = Nadi2Spacing.lg)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xE6202124))
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = Color.White,
        style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium),
        textAlign = TextAlign.Center,
    )
}

/** The chat's avatar and name, with [sub] under it; for a bot it opens the bot's profile. */
@Composable
internal fun ChatTitle(header: ChatHeader, avatarSize: Dp, onOpenProfile: (() -> Unit)?, sub: String? = null) {
    Row(
        Modifier
            .clip(RoundedCornerShape(Nadi2Radius.control))
            .then(if (onOpenProfile != null) Modifier.clickable(onClickLabel = stringResource(Res.string.chat_open_bot_profile), role = Role.Button, onClick = onOpenProfile) else Modifier)
            .padding(horizontal = Nadi2Spacing.xs, vertical = Nadi2Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        header.avatar(avatarSize)
        Column {
            Text(header.title, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.footnote, maxLines = 1)
        }
    }
}

/** Back to the list, how much is unread in the spaces the list does not show, and whether another chat needs the person. */
@Composable
private fun BackButton(unreadElsewhere: Int, onBack: () -> Unit, needsYou: Boolean = false) {
    if (unreadElsewhere == 0 && !needsYou) {
        Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp)
        return
    }
    val unread = unreadElsewhere.toString()
    val said = when {
        !needsYou -> stringResource(Res.string.home_back_unread, unread)
        unreadElsewhere == 0 -> stringResource(Res.string.needs_you_back)
        else -> stringResource(Res.string.needs_you_back_unread, unread)
    }
    Row(
        Modifier
            .height(Nadi2Layout.touchTarget)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onBack)
            .clearAndSetSemantics { contentDescription = said; role = Role.Button; onClick { onBack(); true } }
            .padding(start = 9.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Nadi2Icon(Nadi2Icons.ChevronLeft, 26.dp, Nadi2Theme.colors.foreground)
            if (needsYou) NeedsYouDot(Nadi2Theme.colors.background, Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-3).dp))
        }
        if (unreadElsewhere > 0) CountBadge(unreadElsewhere, Modifier.padding(start = if (needsYou) 2.dp else 0.dp))
    }
}

/** The top of a chat with older messages: a spinner while they load, or [offline], why they do not. */
@Composable
internal fun OlderMessages(loading: Boolean, offline: String?, modifier: Modifier) {
    Box(modifier.heightIn(min = OLDER_HEIGHT), contentAlignment = Alignment.Center) {
        if (offline != null) Text(
            offline,
            Modifier.padding(horizontal = Nadi2Spacing.lg).semantics { liveRegion = LiveRegionMode.Polite },
            color = Nadi2Theme.colors.mutedForeground,
            style = Nadi2Theme.type.caption,
            textAlign = TextAlign.Center,
        )
        else if (loading) Spinner()
    }
}

private val OLDER_HEIGHT = 48.dp

@Composable
private fun LoadOlderWhenAtTop(listState: LazyListState, store: ThreadStore, state: ThreadState) {
    val atTop by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            // The last three messages, and the row over them.
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(listState, state.hasOlder) {
        snapshotFlow { atTop }.distinctUntilChanged().filter { it && state.hasOlder }.collect {
            do {
                val oldest = store.state.value.messages.firstOrNull()?.id
                store.loadOlder()
                // Once drawn: a page of which nothing shows leaves the reader at the top.
                repeat(2) { withFrameNanos { } }
            } while (atTop && store.state.value.hasOlder && store.state.value.messages.firstOrNull()?.id != oldest)
        }
    }
}

/** Says why nothing was dictated: a question where the person can do something about it, else [notice]. */
@Composable
private fun DictationProblems(dictation: Dictation, onVoiceSettings: (() -> Unit)?, notice: (String) -> Unit) {
    val browser = LocalUriHandler.current
    val problem = dictation.problem ?: return
    val settings = microphoneSettings
    val speechSettings = LocalSystemSpeech.current?.settings
    val (text, action, open) = when {
        problem == DictationProblem.NoVoice && onVoiceSettings != null -> Triple(Res.string.dictate_no_voice, Res.string.dictate_open_voice, onVoiceSettings)
        problem == DictationProblem.NotAllowed && settings != null -> Triple(Res.string.dictate_not_allowed, Res.string.dictate_open_settings, { runCatching { browser.openUri(settings) }; Unit })
        problem == DictationProblem.SpeechNotAllowed && speechSettings != null -> Triple(Res.string.dictate_speech_refused, Res.string.dictate_open_settings, { runCatching { browser.openUri(speechSettings) }; Unit })
        else -> {
            val why = when (problem) {
                DictationProblem.NoVoice -> stringResource(Res.string.dictate_no_voice)
                DictationProblem.InUse -> stringResource(Res.string.dictate_in_use)
                DictationProblem.NotAllowed -> stringResource(Res.string.dictate_not_allowed)
                DictationProblem.SpeechNotAllowed -> stringResource(Res.string.dictate_speech_refused)
                DictationProblem.NoMicrophone -> stringResource(Res.string.dictate_no_microphone)
                DictationProblem.NothingHeard -> stringResource(Res.string.dictate_nothing)
                is DictationProblem.Refused -> when ((problem.error as? Nadi2Error.Http)?.code) {
                    "VOICE_OUT_OF_CREDIT" -> stringResource(Res.string.read_no_credit)
                    VoiceApi.TIMED_OUT -> stringResource(Res.string.dictate_timed_out)
                    else -> problem.error.userText()
                }
            }
            LaunchedEffect(problem) {
                notice(why)
                dictation.problemShown()
            }
            return
        }
    }
    Nadi2Dialog(dictation::problemShown) {
        ConfirmContent(
            stringResource(Res.string.dictate_failed), stringResource(text), stringResource(action),
            onConfirm = {
                dictation.problemShown()
                open()
            },
            onDismiss = dictation::problemShown, dismissLabel = stringResource(Res.string.sharing_not_now),
        )
    }
}

@Composable
private fun readAloudProblem(problem: ReadAloudProblem): String = when (problem) {
    ReadAloudProblem.NoVoice -> stringResource(Res.string.read_no_voice)
    ReadAloudProblem.CannotPlay -> stringResource(Res.string.read_cannot_play)
    is ReadAloudProblem.Refused -> when (val error = problem.error) {
        is Nadi2Error.Network -> stringResource(Res.string.read_offline)
        else -> if ((error as? Nadi2Error.Http)?.code == "VOICE_OUT_OF_CREDIT") stringResource(Res.string.read_no_credit) else error.userText()
    }
}

/** How long a message jumped to from the pinned list wears its ring. */
private const val JUMP_RING_MS = 1_600L
