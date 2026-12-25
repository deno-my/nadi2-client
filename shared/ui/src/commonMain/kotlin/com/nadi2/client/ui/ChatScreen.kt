package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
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
import androidx.compose.ui.input.key.isShiftPressed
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.bots.isBotPhoto
import com.nadi2.client.data.settings.ChatChoices
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.ComposerFilesState
import com.nadi2.client.data.thread.Delivery
import com.nadi2.client.data.thread.FailedAction
import com.nadi2.client.data.thread.LiveCalls
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.OutgoingText
import com.nadi2.client.data.thread.PeerConversation
import com.nadi2.client.data.thread.PeerExchange
import com.nadi2.client.data.thread.PeerMessage
import com.nadi2.client.data.thread.PinsStore
import com.nadi2.client.data.thread.ReactionCount
import com.nadi2.client.data.thread.ReplyQuote
import com.nadi2.client.data.thread.RunFailure
import com.nadi2.client.data.thread.SideChat
import com.nadi2.client.data.thread.SlashAction
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ToolStep
import com.nadi2.client.data.thread.copyText
import com.nadi2.client.data.thread.LiveHelper
import com.nadi2.client.data.thread.helperRowId
import com.nadi2.client.data.thread.isPeerReceipt
import com.nadi2.client.data.thread.isSettled
import com.nadi2.client.data.thread.outgoingText
import com.nadi2.client.data.thread.sideChatQuestion
import com.nadi2.client.data.thread.sideChatStart
import com.nadi2.client.data.thread.speech
import com.nadi2.client.data.thread.transcriptView
import com.nadi2.client.data.thread.unreadDividerId
import com.nadi2.client.data.thread.workingLine
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.attach.AttachSource
import com.nadi2.client.ui.attach.PasteMenuAttaches
import com.nadi2.client.ui.attach.attachmentDropTarget
import com.nadi2.client.ui.attach.clipboardAttachments
import com.nadi2.client.ui.attach.clipboardHoldsAttachments
import com.nadi2.client.ui.attach.rememberAttachmentPicker
import com.nadi2.client.ui.cards.ChannelMessageRow
import com.nadi2.client.ui.cards.PointedAtCard
import com.nadi2.client.ui.cards.CardHost
import com.nadi2.client.ui.cards.ChatCards
import com.nadi2.client.ui.cards.DraftFormState
import com.nadi2.client.ui.cards.LocalCardHost
import com.nadi2.client.ui.cards.LocalChatCards
import com.nadi2.client.ui.cards.LocalRichCardHost
import com.nadi2.client.ui.cards.LoginFormHost
import com.nadi2.client.ui.cards.MessageCards
import com.nadi2.client.ui.cards.OpenHelper
import com.nadi2.client.ui.cards.RichCard
import com.nadi2.client.ui.cards.RichCardHost
import com.nadi2.client.ui.cards.ToolFormState
import com.nadi2.client.ui.cards.isRich
import com.nadi2.client.ui.components.AvatarMember
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Composer
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.CountBadge
import com.nadi2.client.ui.components.DateSeparator
import com.nadi2.client.ui.components.ErrorCard
import com.nadi2.client.ui.components.JumpToNewest
import com.nadi2.client.ui.components.LocalBubbleRing
import com.nadi2.client.ui.components.LocalListOffline
import com.nadi2.client.ui.components.LocalMessageActions
import com.nadi2.client.ui.components.LocalMessageTime
import com.nadi2.client.ui.components.LocalOnCopied
import com.nadi2.client.ui.components.LocalOnQuote
import com.nadi2.client.ui.components.LocalSelections
import com.nadi2.client.ui.components.LocalShownArea
import com.nadi2.client.ui.components.LocalTextSelecting
import com.nadi2.client.ui.components.MessageActions
import com.nadi2.client.ui.components.MessageSlot
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.PageCard
import com.nadi2.client.ui.components.PaneHeader
import com.nadi2.client.ui.components.ReactionChips
import com.nadi2.client.ui.components.SendingLine
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.UnreadDivider
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.components.WorkingRow
import com.nadi2.client.ui.components.workingRowHeight
import com.nadi2.client.ui.components.workingWords
import com.nadi2.client.ui.components.TextSelecting
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.components.cannotReach
import com.nadi2.client.ui.components.endsTextSelection
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.rememberAwayFromNewest
import com.nadi2.client.ui.files.ChatFileHost
import com.nadi2.client.ui.files.FileCard
import com.nadi2.client.ui.files.ImageViewerHost
import com.nadi2.client.ui.files.ImageViewerLayer
import com.nadi2.client.ui.files.LocalChatFileHost
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.LocalImageViewerHost
import com.nadi2.client.ui.files.PictureGrid
import com.nadi2.client.ui.files.ViewerImage
import com.nadi2.client.ui.files.ViewerRequest
import com.nadi2.client.ui.files.openUnsent
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.pages.LayersOverNativeViews
import com.nadi2.client.ui.pages.LocalPageHost
import com.nadi2.client.ui.pages.LocalPagePreviews
import com.nadi2.client.ui.pages.PageContent
import com.nadi2.client.ui.pages.PagePreviewCard
import com.nadi2.client.ui.pages.PhonePageBar
import com.nadi2.client.ui.quotes.ANSWER_COUNTER_FROM
import com.nadi2.client.ui.quotes.ANSWER_LIMIT
import com.nadi2.client.ui.quotes.CiteTextField
import com.nadi2.client.ui.quotes.LocalQuotePart
import com.nadi2.client.ui.quotes.MAX_CITES
import com.nadi2.client.ui.quotes.Passage
import com.nadi2.client.ui.quotes.citeInto
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.billing_resubscribe
import com.nadi2.client.ui.resources.card_image_skipped
import com.nadi2.client.ui.resources.card_waiting_for_you
import com.nadi2.client.ui.resources.chat_attachment_file
import com.nadi2.client.ui.resources.chat_attachment_image
import com.nadi2.client.ui.resources.chat_attachment_image_typed
import com.nadi2.client.ui.resources.chat_attachment_text
import com.nadi2.client.ui.resources.chat_bot_fallback_name
import com.nadi2.client.ui.resources.chat_bot_profile
import com.nadi2.client.ui.resources.chat_bots_paused
import com.nadi2.client.ui.resources.chat_composer_placeholder
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.resources.chat_delete
import com.nadi2.client.ui.resources.chat_file_not_sent
import com.nadi2.client.ui.resources.chat_not_sent
import com.nadi2.client.ui.resources.chat_offline_empty
import com.nadi2.client.ui.resources.chat_older_offline
import com.nadi2.client.ui.resources.chat_pin_failed
import com.nadi2.client.ui.resources.chat_pins_full
import com.nadi2.client.ui.resources.chat_react_failed
import com.nadi2.client.ui.resources.chat_retry_failed
import com.nadi2.client.ui.resources.chat_stop_failed
import com.nadi2.client.ui.resources.chat_stop_helper_failed
import com.nadi2.client.ui.resources.chat_unpin_failed
import com.nadi2.client.ui.resources.home_offline
import com.nadi2.client.ui.resources.chat_open_bot_profile
import com.nadi2.client.ui.resources.chat_say_hello
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.composer_side_chat
import com.nadi2.client.ui.resources.dictate_failed
import com.nadi2.client.ui.resources.dictate_no_microphone
import com.nadi2.client.ui.resources.dictate_no_voice
import com.nadi2.client.ui.resources.dictate_not_allowed
import com.nadi2.client.ui.resources.dictate_nothing
import com.nadi2.client.ui.resources.dictate_open_settings
import com.nadi2.client.ui.resources.dictate_open_voice
import com.nadi2.client.ui.resources.dictate_timed_out
import com.nadi2.client.ui.resources.home_back_unread
import com.nadi2.client.ui.resources.pins_gone
import com.nadi2.client.ui.resources.quote_too_long
import com.nadi2.client.ui.resources.quote_too_many
import com.nadi2.client.ui.resources.read_cannot_play
import com.nadi2.client.ui.resources.read_no_credit
import com.nadi2.client.ui.resources.read_no_voice
import com.nadi2.client.ui.resources.read_offline
import com.nadi2.client.ui.resources.read_stop
import com.nadi2.client.ui.resources.sharing_needed
import com.nadi2.client.ui.resources.sharing_not_now
import com.nadi2.client.ui.resources.side_chat_close
import com.nadi2.client.ui.resources.side_chat_needs_message
import com.nadi2.client.ui.resources.side_chat_not_started
import com.nadi2.client.ui.resources.side_chat_text_only
import com.nadi2.client.ui.resources.viewer_by
import com.nadi2.client.ui.resources.viewer_you
import com.nadi2.client.ui.speech.Dictation
import com.nadi2.client.ui.speech.DictationBar
import com.nadi2.client.ui.speech.DictationProblem
import com.nadi2.client.ui.speech.LocalReadAloud
import com.nadi2.client.ui.speech.ReadAloud
import com.nadi2.client.ui.speech.ReadAloudProblem
import com.nadi2.client.ui.speech.SpeechSpeedButton
import com.nadi2.client.ui.speech.microphoneSettings
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.userBubbleColors
import com.nadi2.client.ui.video.LocalVideoHost
import com.nadi2.client.ui.video.VideoCard
import com.nadi2.client.ui.video.isVideo
import com.nadi2.client.ui.video.videoPlaybackAvailable
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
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

/** One row of the transcript: a day and time line, or a message. */
sealed interface ChatItem {
    val key: String

    data class Separator(override val key: String, val text: String) : ChatItem

    /** The line where the unread messages start. */
    data class Unread(override val key: String) : ChatItem

    /**
     * [showAuthor]: the first of a run of messages by one bot in a group chat, which names it.
     * [reactions]: the chips under it. [peer]: how it shows when it is a peer receipt.
     */
    data class Message(
        override val key: String,
        val message: ChatMessage,
        val showAuthor: Boolean,
        val reactions: List<ReactionCount> = emptyList(),
        val peer: PeerExchange? = null,
        /** It follows another answered permission of the same bot, so the two quiet lines sit close. */
        val tight: Boolean = false,
    ) : ChatItem
}

/**
 * Lays the messages out as the transcript shows them, oldest first: a day and time line before
 * the first message and wherever an hour or more passed (or the day changed), and in group chats
 * the bot's name at the start of each run of its messages.
 */
fun chatItems(
    messages: List<ChatMessage>,
    now: Instant,
    zone: TimeZone,
    group: Boolean,
    labels: ChatTimeLabels = ChatTimeLabels(),
    /** The reaction chips under each message, by its id. */
    reactions: Map<String, List<ReactionCount>> = emptyMap(),
    /** How each peer receipt shows, by its id. */
    peerLines: Map<String, PeerExchange> = emptyMap(),
    /** The first unread message, which the "New" line goes above. */
    unreadFrom: String? = null,
): List<ChatItem> {
    val items = ArrayList<ChatItem>(messages.size + 4)
    var previous: ChatMessage? = null
    var lastTime: Instant? = null
    // A helper's row stays the same one, with what is open in it, as its saved card takes the live one's place.
    val helperRows = HashSet<String>()
    for (message in messages) {
        // One shown under the reply it waited for is older than that reply, and starts no new day.
        val time = message.createdAt?.let { at -> lastTime?.takeIf { message.belowId != null && it > at } ?: at }
        val newDay = time != null && (lastTime == null || time - lastTime >= SEPARATOR_GAP || !sameDay(time, lastTime, zone))
        if (newDay) items += ChatItem.Separator("sep-${message.id}", formatDateSeparator(time!!, now, zone, labels))
        val startsUnread = message.id == unreadFrom
        if (startsUnread) items += ChatItem.Unread("unread-${message.id}")
        val showAuthor = group && message.role == MessageRole.BOT &&
            (newDay || startsUnread || previous == null || previous.role != MessageRole.BOT || previous.botId != message.botId)
        items += ChatItem.Message(
            message.helperRowId?.takeIf(helperRows::add) ?: "msg-${message.clientNonce ?: message.id}", message, showAuthor,
            reactions = reactions[message.id].orEmpty(),
            peer = peerLines[message.id],
            tight = !newDay && !startsUnread && !showAuthor && previous != null && message.isSettledApprovalOnly && previous.isSettledApprovalOnly &&
                previous.botId == message.botId && reactions[previous.id].isNullOrEmpty(),
        )
        previous = message
        if (time != null) lastTime = time
    }
    return items
}

private val SEPARATOR_GAP = 60.minutes

/** A bot's message that is nothing but answered permissions, each one quiet line. */
private val ChatMessage.isSettledApprovalOnly: Boolean
    get() = role == MessageRole.BOT && parts.isNotEmpty() && parts.all { it is MessagePart.Ask && it.isSettled }

/** Draws [by] higher than its place and takes that much less room, closing the gap above it. */
private fun Modifier.pulledUp(by: Dp): Modifier = if (by <= 0.dp) this else layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val pull = by.roundToPx().coerceAtMost(placeable.height)
    layout(placeable.width, placeable.height - pull) { placeable.place(0, -pull) }
}

/** The server's words for a run it did not start because the subscription ended. */
private const val PLAN_ENDED = "Your subscription has ended, so your bots are paused. Resubscribe to keep running bots."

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

private fun sameDay(a: Instant, b: Instant, zone: TimeZone): Boolean = a.toLocalDateTime(zone).date == b.toLocalDateTime(zone).date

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
    onJumpHandled: () -> Unit = {},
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
        scope.launch { pins.setPinned(message.id, message.id !in pinnedIds, message.plainText.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(140)) }
    }) else null
    val pinDetail = chatPinDetail(state.messages, header, now, zone, timeLabels)
    // A pin picked from the list: the message, loaded if need be, ringed for a moment.
    var ringed by remember(store) { mutableStateOf<String?>(null) }
    var jumpTo by remember(store) { mutableStateOf<String?>(null) }
    var pinNotice by remember(store) { mutableStateOf<String?>(null) }
    val goneNotice = stringResource(Res.string.pins_gone)
    LaunchedEffect(jumpRequest) {
        val id = jumpRequest ?: return@LaunchedEffect
        // The first page has to arrive before older ones can be read.
        snapshotFlow { store.state.value.loading }.first { !it }
        pinNotice = null
        if (store.reveal(id)) jumpTo = id else pinNotice = goneNotice
        onJumpHandled()
    }
    LaunchedEffect(pins) {
        if (pins == null) return@LaunchedEffect
        pins.load()
        pins.jumps.collect { id ->
            pinNotice = null
            if (store.reveal(id)) jumpTo = id else pinNotice = goneNotice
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
        } else if (question.text.isNotEmpty() && (draft.quote != null || draft.cites.chipCount(draft.text.text) > 0 || store.files?.state?.value?.files?.isNotEmpty() == true)) {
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
            startSideChat(outgoingText(asked, draft.skills, draft.apps))
            if (asked.isEmpty()) draft.text.clearText()
            return@send
        }
        val cited = draft.cites.serialise(draft.text.text)
        val outgoing = outgoingText(cited.text, draft.skills, draft.apps, cited.quotes.mapNotNull { it.comment })
        if (store.send(outgoing.text, draft.quote, outgoing.connectionIds, cited.quotes)) {
            haptics.perform(HapticMoment.IMPACT)
            draft.sent()
        }
    }
    // What is being said still belongs to the message.
    val send: () -> Unit = { if (dictation?.active == true) dictation.finish(sendNow) else sendNow() }
    // A bot at work would read it as words added to what it is doing.
    val compacts = !header.group && readOnlyBanner == null && !state.working
    val allOffers = remember(offers, compacts, sideChats) {
        offers.copy(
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
            if (store.reveal(id)) jumpTo = id else pinNotice = goneNotice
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
    val fileHost = remember(store.target, viewer, you, captionFormat) {
        ChatFileHost(
            target = store.target,
            onOpenImage = { id ->
                val pictures = viewerImages(store.state.value.messages, latestHeader, latestMembers, you, captionFormat, Clock.System.now(), zone, latestLabels)
                viewer.open(ViewerRequest(pictures, pictures.indexOfFirst { it.artifactId == id }.coerceAtLeast(0), store.target))
            },
            onNotice = { fileNotice = it },
        )
    }
    val canAttach = files != null && readOnlyBanner == null && picker.sources.isNotEmpty()
    // Not while a conversation of two bots lies over the message box.
    val takesFiles = canAttach && peerChat == null
    val pasteWatch = remember(draft, canAttach) { if (canAttach) LargePasteWatch { draft.largePaste = it } else null }
    val filesLeft = filesState.limits.maxCount - filesState.files.size
    var attachMenuOpen by remember { mutableStateOf(false) }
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
    // The login card whose form is open. The form is drawn here, not in the list, so a row leaving the screen does not close it.
    var loginFor by remember(store) { mutableStateOf<String?>(null) }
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
        onOpenLogin = { loginFor = it },
        forms = toolForms, drafts = draftForms,
    )
    val loginMessage = loginFor?.let { id -> state.messages.firstOrNull { it.id == id } }
    val loginCard = loginMessage?.parts?.firstNotNullOfOrNull { it as? MessagePart.Secret }
    if (cardHost != null && loginMessage != null && loginCard != null && !loginCard.answered && state.cardAccess(loginMessage, loginCard) == CardAccess.OPEN) {
        val id = loginMessage.id
        LoginFormHost(
            loginCard, state.answers[id],
            onSend = { values, remember -> scope.launch { if (store.answerLogin(id, values, remember)) loginFor = null } },
            onDismissRequest = { scope.launch { if (store.dismiss(id)) loginFor = null } },
            onClose = { loginFor = null },
        )
    }
    val rows = remember(items, failures, writing, workingLine != null) { chatRows(items, failures, writing, atWork = workingLine != null) }
    // Failed replies, then replies being written.
    val liveKeys = failures.map { "fail-${it.runId}" } + writing.map { "run-${it.runId}" }

    LoadOlderWhenAtTop(listState, store, state)
    // Read here and not in its row, which is first drawn in the middle of a scroll.
    val olderOffline = stringResource(Res.string.chat_older_offline)
    val jumpIndex by rememberUpdatedState(jumpTo?.let { id ->
        rows.asReversed().indexOfFirst { row -> ((row as? ChatRowItem.Item)?.item as? ChatItem.Message)?.message?.id == id }.takeIf { it >= 0 }
    })
    LaunchedEffect(jumpTo) {
        val id = jumpTo ?: return@LaunchedEffect
        // The message may be a page or two back, still being drawn.
        val index = withTimeoutOrNull(3_000) { snapshotFlow { jumpIndex }.filterNotNull().first() } ?: return@LaunchedEffect
        // In a chat that has just opened, how much shows is known once it is drawn.
        withTimeoutOrNull(3_000) { snapshotFlow { room.box > 0 && listState.layoutInfo.viewportSize.height > 0 && listState.layoutInfo.beforeContentPadding >= room.covered }.first { it } }
        listState.animateScrollToItem(index, -listState.shownHeight / 3)
        ringed = id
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
        } else if (listState.firstVisibleItemIndex <= 2) {
            listState.animateScrollToItem(0)
        }
    }
    LaunchedEffect(liveKeys.lastOrNull()) {
        if (liveKeys.isNotEmpty() && listState.firstVisibleItemIndex <= 2) listState.animateScrollToItem(0)
    }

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
        LocalChatFileHost provides fileHost, LocalCardHost provides cardHost, LocalOpenSteps provides openSteps, LocalOnCopied provides onCopied, LocalSelections provides selections,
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
            // Something stands on the message box.
            val crowded = notice != null || botsPaused || draft.skills.isNotEmpty() || draft.quote != null || draft.largePaste != null || filesState.files.isNotEmpty() || filesState.skipped.isNotEmpty()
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
                        leading = { BackButton(unreadElsewhere, onBack) },
                        trailing = { if (pins != null) PinnedMessagesButton(pins, pinDetail) },
                        center = {
                            ChatTitle(
                                header, 28.dp, onOpenProfile,
                                sub = if (state.waitingForApproval && readOnlyBanner == null) stringResource(Res.string.card_waiting_for_you) else null,
                            )
                        },
                    )
                }
                if (readOnlyBanner != null) {
                    val inset = if (wide) Nadi2Spacing.lg else Nadi2Spacing.md
                    Box(Modifier.fillMaxWidth().padding(start = inset, end = inset, top = Nadi2Spacing.md)) { readOnlyBanner() }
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
                    val padding = remember(side, density, room) { RoomPadding(side, 14.dp, density, room) }
                    when {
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
                                if (trackpad != null) Modifier else Modifier.chatSwipes(swipe, listState) { key ->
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
                                        is ChatRowItem.Working -> Box(Modifier.heightIn(min = workingRowHeight()), contentAlignment = Alignment.CenterStart) { if (workingLine != null && row.runs.isNotEmpty()) {
                                            val names = if (header.group) row.runs.mapNotNull { run -> run.botId?.let { members[it] }?.name }.distinct().joinToString().ifEmpty { null } else null
                                            WorkingRow(workingBots(row.runs, header, members), workingWords(workingLine), names = names)
                                        } }
                                        is ChatRowItem.Live -> SwipedRow(swipe, row.key, time = { null }) { LiveReply(row.run, header, members, showAuthor = startsRun(rows, row)) }
                                        is ChatRowItem.Failed -> FailedReply(row.failure, if (readOnlyBanner == null) fixes else RunErrorFixes(), onRetry = { scope.launch { store.retry(row.failure.runId) } })
                                        is ChatRowItem.Item -> when (val item = row.item) {
                                            is ChatItem.Separator -> DateSeparator(item.text)
                                            is ChatItem.Unread -> UnreadDivider()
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
                                                        MessageRow(
                                                            item, header, members, onQuote, onResend = store::resend, onDiscard = store::discard, onOpenPeer = openPeerChat, onReact = onReact,
                                                            onPin = onPin, pinned = item.message.id in pinnedIds, ringed = ringed == item.message.id,
                                                            onShowInChat = showInChat,
                                                            sideChats = sideLines[item.message.id].orEmpty(), onOpenSideChat = { sideChats?.open(it) },
                                                        )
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
                val composer = @Composable {
                    val picked = draft.apps.map { it.name }
                    WithComposerPicker(composerPicker, Modifier.testTag(MESSAGE_BOX_TAG).keepsTouches().widthIn(max = if (wide) Nadi2Theme.dimens.threadMaxWidth else Dp.Unspecified)) { Composer(
                        draft.text,
                        placeholder = stringResource(Res.string.chat_composer_placeholder, header.title),
                        onSend = send,
                        field = { modifier ->
                            CiteTextField(
                                draft.text, draft.cites, stringResource(Res.string.chat_composer_placeholder, header.title), modifier,
                                tint = quoteTint(header), onShowInChat = { showInChat(it.messageId) }, onTooLong = { quoteNotice = tooLongComment },
                                inputTransformation = pasteWatch,
                                outputTransformation = if (picked.isEmpty()) null else MentionColors(picked, colors.link),
                                // The on-screen keyboard's return key sends.
                                keyboardOptions = if (enterSends && !wide) KeyboardOptions(imeAction = ImeAction.Send) else KeyboardOptions.Default,
                                onKeyboardAction = if (enterSends && !wide) KeyboardActionHandler { send() } else null,
                            )
                        },
                        beforeSend = { CommentCounter(draft) },
                        modifier = Modifier
                            .onPreviewKeyEvent { event ->
                                when {
                                    composerPicker.press(event) -> true
                                    // Shift+Return always starts a new line. Command sends when Return alone does not.
                                    event.type == KeyEventType.KeyDown && event.key == Key.Enter && !event.isShiftPressed &&
                                        (enterSends || (wide && (event.isMetaPressed || event.isCtrlPressed))) -> {
                                        send()
                                        true
                                    }
                                    // Paste attaches copied files or a copied picture; copied text pastes as usual.
                                    canAttach && event.type == KeyEventType.KeyDown && event.key == Key.V &&
                                        (event.isMetaPressed || event.isCtrlPressed) && clipboardHoldsAttachments() -> {
                                        scope.launch { clipboardAttachments()?.takeIf { it.isNotEmpty() }?.let { files.add(it) } }
                                        true
                                    }
                                    else -> false
                                }
                            },
                        onAttach = if (canAttach) ({ attachMenuOpen = true }) else null,
                        onDictate = dictate,
                        dictation = dictation?.takeIf { it.active }?.let { { DictationBar(it) } },
                        streaming = state.working,
                        onStop = { if (!state.stopping) scope.launch { store.stopReplies() } },
                        hasFiles = filesState.files.isNotEmpty() || draft.skills.isNotEmpty(),
                        attachMenu = {
                            AttachMenu(
                                attachMenuOpen,
                                picker.sources,
                                filesState.limits,
                                onPick = { source -> picker.pick(source, filesLeft) },
                                onDismiss = { attachMenuOpen = false },
                            )
                        },
                        focus = composerFocus,
                        model = modelButton,
                        modelMenu = modelMenu,
                        above = {
                            ComposerSkills(draft.skills, onRemove = { draft.skills.remove(it) })
                            draft.quote?.let { ComposerQuote(it.text, onRemove = { draft.quote = null }) }
                            draft.largePaste?.let { paste ->
                                LargePasteChoice(
                                    onAttach = {
                                        val before = filesState.files.size
                                        files?.add(listOf(paste.file()))
                                        // Refused, the text stays and the note under this says why.
                                        if (files != null && files.state.value.files.size > before) {
                                            paste.takeBack(draft.text)
                                            draft.largePaste = null
                                        }
                                        composerFocus.requestFocus()
                                    },
                                    onKeep = {
                                        draft.largePaste = null
                                        composerFocus.requestFocus()
                                    },
                                )
                            }
                            if (files != null) {
                                ComposerFileChips(filesState.files, onRemove = files::remove, onRetry = files::retry, onOpen = { viewer.openUnsent(files, it) })
                                SkippedFilesNote(filesState.skipped, filesState.limits, onDismiss = files::dismissSkipped)
                            }
                        },
                    ) }
                }
                when {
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
                onRetry = { scope.launch { open.chat.load() } },
                onOpenImage = { id, conversation, nameOf ->
                    val pictures = viewerImages(conversation, nameOf, captionFormat, Clock.System.now(), zone, timeLabels)
                    viewer.open(ViewerRequest(pictures, pictures.indexOfFirst { it.artifactId == id }.coerceAtLeast(0), store.target))
                },
                onNotice = { fileNotice = it },
                notice = fileNotice,
            )
            // A picture or a video fills the window. A sheet would lie over it, so it makes way and is back after.
            val covered = viewer.request != null || LocalVideoHost.current?.request != null
            if (wide || Nadi2Theme.isDesktop) PeerChatPane(host, wide, covered || table != null) else if (!covered) PeerChatSheet(host)
        }
        table?.let { TableViewer(it, onClose = { table = null }) }
        if (dragging) DropTargetOverlay(filesState.limits)
        if (peerChat == null) fileNotice?.let { FileNoticeToast(it, Modifier.align(Alignment.BottomCenter).roomBelow(room::covered).padding(bottom = 18.dp)) }
        if (windowViewer == null) ImageViewerLayer(paneViewer)
    }
    }
}

/** What marks a quoted passage in the composer: the bot's own colour, or the link colour in a group. */
@Composable
private fun quoteTint(header: ChatHeader): Color =
    if (header.group || header.botColor == null || isBotPhoto(header.botColor)) Nadi2Theme.colors.link else botLook(header.botColor, id = "").color

/** How much of the comment being typed on a quote is used, near its limit. */
@Composable
private fun CommentCounter(draft: ChatDraft) {
    val length by remember(draft) { derivedStateOf { draft.cites.spanAt(draft.text.text, draft.text.selection.max)?.answerLength ?: 0 } }
    if (length < ANSWER_COUNTER_FROM) return
    val colors = Nadi2Theme.colors
    Text("$length/$ANSWER_LIMIT", Modifier.padding(end = 6.dp), color = if (length >= ANSWER_LIMIT) colors.destructive else colors.mutedForeground, style = Nadi2Theme.type.caption)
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

/**
 * Every picture in the chat, oldest first, for the viewer: its file, its name, and who sent it
 * when, such as "You, today 09:30". Pictures still being sent have no file yet and are left out.
 */
fun viewerImages(
    messages: List<ChatMessage>,
    header: ChatHeader,
    members: Map<String, ChatMember>,
    you: String,
    captionFormat: String,
    now: Instant,
    zone: TimeZone,
    labels: ChatTimeLabels = ChatTimeLabels(),
): List<ViewerImage> = messages.flatMap { message ->
    val images = message.parts.filterIsInstance<MessagePart.Image>().filter { it.artifactId.isNotEmpty() }
    if (images.isEmpty()) return@flatMap emptyList()
    val who = when (message.role) {
        MessageRole.USER -> you
        else -> message.botId?.let { members[it]?.name }?.takeIf { it.isNotBlank() } ?: message.authorName ?: header.title
    }
    val caption = viewerCaption(who, message.createdAt, captionFormat, now, zone, labels)
    images.map { ViewerImage(it.artifactId, it.name, caption) }
}

/** Every picture two bots sent each other, oldest first, for the viewer. [nameOf] says who sent a message. */
internal fun viewerImages(conversation: PeerConversation, nameOf: (PeerMessage) -> String, captionFormat: String, now: Instant, zone: TimeZone, labels: ChatTimeLabels): List<ViewerImage> =
    conversation.messages.flatMap { message ->
        val caption = viewerCaption(nameOf(message), message.createdAt, captionFormat, now, zone, labels)
        message.parts.filterIsInstance<MessagePart.Image>().filter { it.artifactId.isNotEmpty() }.map { ViewerImage(it.artifactId, it.name, caption) }
    }

private fun viewerCaption(who: String, at: Instant?, format: String, now: Instant, zone: TimeZone, labels: ChatTimeLabels): String {
    val text = formatDateSeparator(at ?: return who, now, zone, labels)
    // "Today 09:30" reads "today 09:30" after a name.
    val time = if (text.startsWith(labels.today) || text.startsWith(labels.yesterday)) text.replaceFirstChar { it.lowercase() } else text
    return format.replace("%1\$s", who).replace("%2\$s", time)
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

/** Back to the list, and how much is unread in the spaces the list does not show. */
@Composable
private fun BackButton(unreadElsewhere: Int, onBack: () -> Unit) {
    if (unreadElsewhere == 0) {
        Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp)
        return
    }
    val said = stringResource(Res.string.home_back_unread, unreadElsewhere.toString())
    Row(
        Modifier
            .height(Nadi2Layout.touchTarget)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onBack)
            .clearAndSetSemantics { contentDescription = said; role = Role.Button; onClick { onBack(); true } }
            .padding(start = 9.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Nadi2Icon(Nadi2Icons.ChevronLeft, 26.dp, Nadi2Theme.colors.foreground)
        CountBadge(unreadElsewhere)
    }
}

/** The bots of [runs], for the one working row they share: one each, also where a helper runs under the same bot. */
internal fun workingBots(runs: List<LiveRun>, header: ChatHeader, members: Map<String, ChatMember>): List<AvatarMember> = runs.map { run ->
    val member = run.botId?.let { members[it] }
    // In a bot's own chat the header knows its look; a group's bots are its members.
    AvatarMember(
        run.botId ?: run.runId,
        member?.color ?: header.botColor,
        logo = member?.logoAvatar ?: (!header.group && header.logoAvatar),
    )
}

/** The reply without what is turned off in Settings. The bot still shows as working. */
private fun LiveRun.shown(choices: ChatChoices): LiveRun =
    copy(text = if (choices.streamReplies) text else "", calls = if (choices.toolActivity) calls else LiveCalls())

/** A bot's message with nothing but the tools it used. */
private val ChatMessage.isStepsOnly: Boolean
    get() = role == MessageRole.BOT && !isPeerReceipt && parts.isNotEmpty() && parts.all { it is MessagePart.Steps }

/** Whether the reply has something to show over the working row yet. */
internal val LiveRun.isWritten: Boolean get() = text.isNotBlank() || steps.isNotEmpty()

/** A reply being written: its steps, and the reply so far. The bot at work is in the [WorkingRow] under it. */
@Composable
internal fun LiveReply(run: LiveRun, header: ChatHeader, members: Map<String, ChatMember>, steps: List<ToolStep> = run.steps, showAuthor: Boolean = true) {
    BotColumn(header.group, showAuthor, run.botId?.let { members[it] }, run.botId.orEmpty(), authorName = null) { indent ->
        BotSteps(steps, durationMillis = null, running = true, messageId = null, runId = run.runId, indent)
        if (run.text.isNotBlank()) Box(indent) { BotBubble(copyText = run.text) { MarkdownContent(run.text) } }
    }
}

/** Whether [live] is the first of its bot's replies in a row, which has the bot's name over it in a group. */
private fun startsRun(rows: List<ChatRowItem>, live: ChatRowItem.Live): Boolean = when (val before = rows.getOrNull(rows.indexOf(live) - 1)) {
    is ChatRowItem.Live -> before.run.botId != live.run.botId
    is ChatRowItem.Item -> (before.item as? ChatItem.Message)?.message?.let { it.role != MessageRole.BOT || it.botId != live.run.botId } != false
    else -> true
}

/** A bot's reply, saved or being written: laid out the same, so that saving it moves nothing. In a group the bot is over it. */
@Composable
private fun BotColumn(group: Boolean, showAuthor: Boolean, member: ChatMember?, botId: String, authorName: String?, content: @Composable ColumnScope.(indent: Modifier) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (group && showAuthor) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                BotAvatar(member?.color, botId, 24.dp, logo = member?.logoAvatar == true)
                Text(
                    member?.name?.takeIf { it.isNotBlank() } ?: authorName ?: stringResource(Res.string.chat_bot_fallback_name),
                    color = Nadi2Theme.colors.mutedForeground,
                    style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
        content(Modifier.padding(start = if (group) 32.dp else 0.dp))
    }
}

@Composable
private fun BotSteps(steps: List<ToolStep>, durationMillis: Long?, running: Boolean, messageId: String?, runId: String?, indent: Modifier) =
    ToolSteps(steps, durationMillis, running, messageId, runId, indent.padding(bottom = Nadi2Spacing.sm))

/** The top of a chat with older messages: a spinner while they load, or [offline], why they do not. */
@Composable
private fun OlderMessages(loading: Boolean, offline: String?, modifier: Modifier) {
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
    val (text, action, open) = when {
        problem == DictationProblem.NoVoice && onVoiceSettings != null -> Triple(Res.string.dictate_no_voice, Res.string.dictate_open_voice, onVoiceSettings)
        problem == DictationProblem.NotAllowed && settings != null -> Triple(Res.string.dictate_not_allowed, Res.string.dictate_open_settings, { runCatching { browser.openUri(settings) }; Unit })
        else -> {
            val why = when (problem) {
                DictationProblem.NoVoice -> stringResource(Res.string.dictate_no_voice)
                DictationProblem.NotAllowed -> stringResource(Res.string.dictate_not_allowed)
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

/** The server has it and it is somebody's words, so the next message can answer it. */
private val ChatMessage.takesReply: Boolean get() = delivery == Delivery.SENT && role != MessageRole.SYSTEM && !isPeerReceipt && !LiveHelper.isLive(id)

/** One message on its side, with its attachments. */
@Composable
private fun MessageRow(
    item: ChatItem.Message,
    header: ChatHeader,
    members: Map<String, ChatMember>,
    onQuote: ((ReplyQuote) -> Unit)?,
    onResend: (String) -> Unit,
    onDiscard: (String) -> Unit,
    /** Opens what the chat's bot and the bot of a peer line said to each other. */
    onOpenPeer: (ChatMessage, PeerExchange) -> Unit = { _, _ -> },
    /** Puts or takes back the person's emoji on a message; null where the chat takes no reactions. */
    onReact: ((messageId: String, emoji: String) -> Unit)? = null,
    /** Pins or unpins a message; null where the chat takes no pins. */
    onPin: ((ChatMessage) -> Unit)? = null,
    pinned: Boolean = false,
    /** Jumped to from the pinned list just now. */
    ringed: Boolean = false,
    /** The side chats started at this message. */
    sideChats: List<SideChat> = emptyList(),
    onOpenSideChat: (String) -> Unit = {},
    /** Shows the message a quoted passage is from. */
    onShowInChat: (String) -> Unit = {},
) {
    val message = item.message
    // A message the server does not have yet cannot be answered, or reacted to.
    val live = LiveHelper.isLive(message.id)
    val quote: ((List<AnnotatedString>) -> Unit)? = if (onQuote == null || message.delivery != Delivery.SENT || live) null else { selected -> message.quotes(selected).forEach(onQuote) }
    val react: ((String) -> Unit)? = if (onReact == null || message.delivery != Delivery.SENT || message.isPeerReceipt || live) null else { emoji -> onReact(message.id, emoji) }
    val pin: (() -> Unit)? = if (onPin == null || message.delivery != Delivery.SENT || message.isPeerReceipt || live) null else { { onPin(message) } }
    val delete: (() -> Unit)? = if (message.delivery != Delivery.FAILED) null else { { onDiscard(message.id) } }
    val aloud = LocalReadAloud.current?.takeIf { it.ready && message.delivery == Delivery.SENT && !message.isPeerReceipt && message.speech.isNotBlank() }
    val chatBot = LocalChatBot.current
    val read: (() -> Unit)? = aloud?.let { { it.toggle(message, message.botId ?: chatBot) } }
    val reading = aloud?.messageId == message.id
    val actions = remember(react != null, item.reactions, pin != null, pinned, message, read != null, reading) {
        MessageActions(react, item.reactions.filter { it.mine }.mapTo(HashSet()) { it.emoji }, pin, pinned, read, reading, delete)
    }
    val pull = if (item.tight) Nadi2Theme.dimens.messageGap - 2.dp else 0.dp
    CompositionLocalProvider(LocalOnQuote provides quote, LocalMessageActions provides actions, LocalBubbleRing provides ringed) {
        Column(Modifier.fillMaxWidth().pulledUp(pull)) {
            val peer = item.peer
            if (peer != null) {
                PeerLineRow(peer, members[peer.peerBotId], onOpen = { onOpenPeer(message, peer) })
                // Anything else in a receipt's message shows under its line.
                if (!message.isEmpty) MessageBody(item, header, members, onResend, onDiscard, onShowInChat)
            } else {
                MessageBody(item, header, members, onResend, onDiscard, onShowInChat)
            }
            // While it is read, the way to stop shows without the menu.
            if (reading && read != null) {
                Row(Modifier.padding(start = if (header.group) 32.dp else 0.dp, top = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    Nadi2Button(stringResource(Res.string.read_stop), read, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.Square)
                    SpeechSpeedButton()
                }
            }
            // The person's reactions sit under the message, on its side; never under a bot's line.
            if (!message.isPeerReceipt) {
                val indent = if (header.group && message.role == MessageRole.BOT) 32.dp else 0.dp
                ReactionChips(item.reactions, end = message.role == MessageRole.USER, modifier = Modifier.fillMaxWidth().padding(start = indent), onReact = react)
            }
            SideChatLines(sideChats, end = message.role == MessageRole.USER, onOpen = onOpenSideChat)
        }
    }
}

@Composable
private fun MessageBody(
    item: ChatItem.Message,
    header: ChatHeader,
    members: Map<String, ChatMember>,
    onResend: (String) -> Unit,
    onDiscard: (String) -> Unit,
    onShowInChat: (String) -> Unit,
) {
    val message = item.message
    when (message.role) {
        MessageRole.USER -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            UserMessage(message, header, onShowInChat)
            if (message.delivery == Delivery.FAILED) NotSent(message, onResend, onDiscard) else SendingLine(message.beingSent)
        }
        MessageRole.BOT -> BotMessage(message, header, members[message.botId], item.showAuthor)
        MessageRole.SYSTEM -> Text(
            AnnotatedString(message.plainText).findMarked(0),
            Modifier.fillMaxWidth().padding(vertical = Nadi2Spacing.xs),
            color = Nadi2Theme.colors.faintForeground,
            style = Nadi2Theme.type.caption,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FailedAction.text(): String = stringResource(
    when (kind) {
        FailedAction.Kind.REACT -> Res.string.chat_react_failed
        FailedAction.Kind.STOP -> Res.string.chat_stop_failed
        FailedAction.Kind.STOP_HELPER -> Res.string.chat_stop_helper_failed
        FailedAction.Kind.RETRY -> Res.string.chat_retry_failed
        FailedAction.Kind.PIN -> Res.string.chat_pin_failed
        FailedAction.Kind.UNPIN -> Res.string.chat_unpin_failed
        FailedAction.Kind.PINS_FULL -> Res.string.chat_pins_full
    },
    error.userText(),
)

/**
 * Under a message that did not reach the server: a tap sends it again. When the server refused it
 * the reason is under that. Delete is in the message's menu, or here when it has no text and so no menu.
 */
@Composable
private fun NotSent(message: ChatMessage, onResend: (String) -> Unit, onDiscard: (String) -> Unit) {
    val colors = Nadi2Theme.colors
    Column(horizontalAlignment = Alignment.End) {
        Text(
            stringResource(Res.string.chat_not_sent),
            Modifier
                .clip(RoundedCornerShape(Nadi2Radius.control))
                .clickable(role = Role.Button) { onResend(message.id) }
                .padding(start = Nadi2Spacing.sm, end = 4.dp, top = 6.dp, bottom = 6.dp),
            color = colors.destructive,
            style = Nadi2Theme.type.caption,
        )
        message.sendError?.let { Text(message.failedFile?.let { file -> stringResource(Res.string.chat_file_not_sent, file, it.userText()) } ?: it.userText(), Modifier.padding(end = 4.dp), color = colors.mutedForeground, style = Nadi2Theme.type.caption, textAlign = TextAlign.End) }
        if (message.plainText.isBlank() && message.quotes.isEmpty()) {
            Nadi2Button(stringResource(Res.string.chat_delete), { onDiscard(message.id) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        }
    }
}

@Composable
internal fun UserMessage(message: ChatMessage, header: ChatHeader, onShowInChat: ((String) -> Unit)? = null) {
    val bubble = userBubbleColors(Nadi2Theme.colors, header.botColor, header.group)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        message.reply?.let { AnsweredQuote(it.text, Modifier.fillMaxWidth(Nadi2Theme.dimens.userBubbleMaxFraction).wrapContentWidth(Alignment.End).widthIn(max = Nadi2Theme.dimens.bubbleMaxWidth)) }
        val text = message.plainText
        message.parts.forEachIndexed { i, part ->
            when (part) {
                is MessagePart.PointedAt -> PointedAtCard(part, key = "${message.id}:$i")
                is MessagePart.ChannelMessage -> ChannelMessageRow(part)
                else -> Unit
            }
        }
        Attachments(message.parts, Alignment.CenterEnd, arrow = text.isBlank() && message.quotes.isEmpty())
        val quotes = message.quotes
        if (quotes.isNotEmpty()) UserBubble(text, bubble, copyText = message.copyText, above = { QuotedPassages(quotes, bubble.foreground, onShowInChat) })
        else if (text.isNotBlank()) UserBubble(text, bubble, copyText = text)
    }
}

@Composable
private fun BotMessage(message: ChatMessage, header: ChatHeader, member: ChatMember?, showAuthor: Boolean) {
    BotColumn(header.group, showAuthor, member, message.botId ?: message.id, message.authorName) { indent ->
        val steps = if (LocalChatChoices.current.toolActivity) message.parts.filterIsInstance<MessagePart.Steps>() else emptyList()
        // The server puts the whole reply's time on its last group of steps.
        BotSteps(steps.flatMap { it.steps }, steps.lastOrNull()?.durationMillis, running = false, messageId = message.id, runId = message.runId, indent)
        // A message of cards alone has no bubble, and leaves no empty room for one.
        if (message.parts.any { !it.isCard && it !is MessagePart.Steps }) {
            BotParts(message.parts, indent, message.createdAt, messageId = message.id)
        }
        MessageCards(message, indent)
    }
}

/** A bot's message parts: text, notices and tables in the bubble; pages and attachments under it. */
@Composable
internal fun BotParts(parts: List<MessagePart>, modifier: Modifier = Modifier, at: Instant? = null, messageId: String = "", trailing: @Composable ColumnScope.() -> Unit = {}) {
    val inBubble = parts.filter { it is MessagePart.Text || it is MessagePart.Notice || it is MessagePart.Card }
    // Where each part's find matches start among the message's.
    val query = LocalFindMarks.current?.query
    val findFrom = remember(inBubble, query) {
        var seen = 0
        inBubble.map { part ->
            seen.also {
                if (query != null) seen += when (part) {
                    is MessagePart.Text -> findCount(markdownFindSegments(part.text), query)
                    is MessagePart.Notice -> findRanges(part.text, query).size
                    else -> 0
                }
            }
        }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (inBubble.isNotEmpty()) {
            BotBubble(copyText = parts.copyText()) {
                inBubble.forEachIndexed { i, part ->
                    when (part) {
                        is MessagePart.Text -> CompositionLocalProvider(LocalQuotePart provides parts.indexOfFirst { it === part }) { MarkdownContent(part.text, findFrom[i]) }
                        is MessagePart.Notice -> Text(AnnotatedString(part.text).findMarked(findFrom[i]), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
                        is MessagePart.Card -> CardTable(part)
                        else -> Unit
                    }
                }
                trailing()
            }
        }
        // Charts, products, helpers and the other rich parts, each on its own.
        for (part in parts) if (part.isRich) RichCard(part, messageId)
        for (part in parts) if (part is MessagePart.Page) SavedPageCard(part, at)
        Attachments(parts, Alignment.CenterStart, arrow = inBubble.isEmpty())
    }
}

/** A page's card, as the message at [at] saved it. */
@Composable
internal fun SavedPageCard(page: MessagePart.Page, at: Instant?) {
    val labels = chatTimeLabels()
    val open = LocalOpenPage.current?.takeIf { page.pageId.isNotEmpty() }
    val updated = at?.let {
        val text = formatChatTime(it, Clock.System.now(), TimeZone.currentSystemDefault(), labels)
        // "Yesterday" reads "yesterday" after "updated".
        if (text == labels.yesterday) text.replaceFirstChar { c -> c.lowercase() } else text
    }
    val previews = LocalPagePreviews.current
    if (open != null && previews != null) {
        PagePreviewCard(page, previews, updated, onOpen = { open(page.pageId, page.title) })
    } else {
        PageCard(page.title, updated = updated, onClick = open?.let { { it(page.pageId, page.title) } })
    }
}

@Composable
private fun CardTable(card: MessagePart.Card) {
    val colors = Nadi2Theme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xxs)) {
        for ((k, v) in card.lines) {
            Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                Text(k, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                Text(v, color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
            }
        }
    }
}

/**
 * Images and files of a message, on its side: the pictures as one grid that opens the viewer, then
 * each file as a card that opens or saves it. Outside a chat (previews), or where the platform
 * cannot read files yet, they show as name tiles. [arrow]: no bubble shows the reply arrow, so the
 * first of these does.
 */
@Composable
private fun Attachments(parts: List<MessagePart>, alignment: Alignment, arrow: Boolean = false) {
    if (parts.none { it is MessagePart.Image || it is MessagePart.File }) return
    val host = LocalChatFileHost.current
    if (host == null || LocalChatFiles.current == null) {
        for (part in parts) if (part is MessagePart.Image || part is MessagePart.File) MessageSlot(0.8f, alignment) { FileTile(part) }
        return
    }
    val images = parts.filterIsInstance<MessagePart.Image>()
    if (images.isNotEmpty()) {
        AttachmentSlot(alignment, arrow) { PictureGrid(images, host.target, host.onOpenImage) }
        for (image in images) if (image.skipped) {
            Text(stringResource(Res.string.card_image_skipped, image.name), Modifier.fillMaxWidth(), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption, textAlign = if (alignment == Alignment.CenterEnd) TextAlign.End else TextAlign.Start)
        }
    }
    for (part in parts) {
        if (part is MessagePart.File) {
            AttachmentSlot(alignment, arrow && images.isEmpty() && part === parts.first { it is MessagePart.File }) { FileOrVideoCard(part, host.target) }
        }
    }
}

/** A file that opens or saves, or a video that plays where the app can play it. */
@Composable
internal fun FileOrVideoCard(file: MessagePart.File, target: ChatTarget) {
    val videos = LocalVideoHost.current
    if (videos != null && file.isVideo && videoPlaybackAvailable && file.artifactId.isNotEmpty()) {
        VideoCard(file, file.size?.let(::formatSize), target, onPlay = { videos.open(file, target) })
    } else {
        FileCard(file, describe(file.mimeType, file.size, image = false, attachmentLabels()), target)
    }
}

/** A picture or a file by name alone, where it cannot be read. */
@Composable
internal fun FileTile(part: MessagePart) {
    val labels = attachmentLabels()
    when (part) {
        is MessagePart.Image -> AttachmentTile(part.name, describe(part.mimeType, null, image = true, labels), image = true)
        is MessagePart.File -> AttachmentTile(part.name, describe(part.mimeType, part.size, image = false, labels), image = false)
        else -> Unit
    }
}

/** At most 80% of the row on the message's side; the content keeps its own size limit inside. */
@Composable
private fun AttachmentSlot(alignment: Alignment, arrow: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = alignment) {
        Box(Modifier.fillMaxWidth(0.8f), contentAlignment = alignment) {
            Box {
                content()
                if (arrow) ReplyArrow()
            }
        }
    }
}

/**
 * An attachment: an icon tile, the name, and its kind and size, where the file itself cannot be shown.
 */
@Composable
fun AttachmentTile(name: String, detail: String, image: Boolean, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Row(
        modifier.clip(shape).background(colors.card).hairline(colors.border, shape).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(colors.muted), contentAlignment = Alignment.Center) {
            Nadi2Icon(if (image) Nadi2Icons.Image else Nadi2Icons.FileText, 18.dp, colors.mutedForeground)
        }
        Column(Modifier.widthIn(max = 240.dp)) {
            Text(name, color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 1)
        }
        Spacer(Modifier.width(2.dp))
    }
}

/**
 * The words [describe] uses, in the app's language. [typedImage] holds `%1$s` where the image
 * type goes, such as "%1$s image". The defaults are English; screens take [attachmentLabels].
 */
data class AttachmentLabels(
    val image: String = "Image",
    val typedImage: String = "%1\$s image",
    val file: String = "File",
    val text: String = "Text",
)

/** [AttachmentLabels] from the string resources, in the app's language. */
@Composable
fun attachmentLabels(): AttachmentLabels {
    val image = stringResource(Res.string.chat_attachment_image)
    // Without arguments the resource comes back unformatted, with its %1$s for describe to fill.
    val typedImage = stringResource(Res.string.chat_attachment_image_typed)
    val file = stringResource(Res.string.chat_attachment_file)
    val text = stringResource(Res.string.chat_attachment_text)
    return remember(image, typedImage, file, text) { AttachmentLabels(image, typedImage, file, text) }
}

/** "PNG image", "PDF, 20 KB": the kind from the MIME type, and the size when known. */
fun describe(mimeType: String, size: Long?, image: Boolean, labels: AttachmentLabels = AttachmentLabels()): String {
    val subtype = mimeType.substringAfter('/', "").substringBefore(';').substringAfterLast('.').substringAfterLast('+')
    val kind = when {
        image -> if (subtype.isBlank()) labels.image else labels.typedImage.replace("%1\$s", subtype.uppercase())
        subtype.isBlank() -> labels.file
        subtype == "plain" -> labels.text
        else -> subtype.uppercase()
    }
    return if (size == null) kind else "$kind, ${formatSize(size)}"
}

/** Bytes as people read them: `820 B`, `20 KB`, `1.4 MB`. */
fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${(bytes + 512) / 1024} KB"
    else -> {
        val tenths = (bytes * 10 + 512 * 1024) / (1024 * 1024)
        if (tenths % 10 == 0L) "${tenths / 10} MB" else "${tenths / 10}.${tenths % 10} MB"
    }
}

/** How long a message jumped to from the pinned list wears its ring. */
private const val JUMP_RING_MS = 1_600L
