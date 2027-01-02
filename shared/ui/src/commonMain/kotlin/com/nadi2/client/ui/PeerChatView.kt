package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.PeerChat
import com.nadi2.client.data.thread.PeerChatState
import com.nadi2.client.data.thread.PeerConversation
import com.nadi2.client.ui.appcards.LocalOpenAppCards
import com.nadi2.client.data.thread.PeerMessage
import com.nadi2.client.ui.cards.RichCard
import com.nadi2.client.ui.cards.isRich
import com.nadi2.client.ui.chat.LocalPictureActions
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.BubbleSlot
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.JUMP_TO_NEWEST_DISTANCE
import com.nadi2.client.ui.components.JumpToNewest
import com.nadi2.client.ui.components.LocalMessageActions
import com.nadi2.client.ui.components.LocalOnQuote
import com.nadi2.client.ui.components.LocalTextSelecting
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.MessageActions
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.TextSelecting
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.WindowChrome
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.components.endsTextSelection
import com.nadi2.client.ui.components.rememberAwayFromNewest
import com.nadi2.client.ui.files.ChatFileHost
import com.nadi2.client.ui.files.LocalChatFileHost
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.PictureGrid
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_bot_fallback_name
import com.nadi2.client.ui.resources.chat_peer_between
import com.nadi2.client.ui.resources.chat_peer_empty
import com.nadi2.client.ui.resources.chat_peer_failed
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.resources.files_loading
import com.nadi2.client.ui.resources.home_try_again
import com.nadi2.client.ui.theme.Nadi2Colors
import com.nadi2.client.ui.theme.LocalNadi2Colors
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.readableOn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal const val PEER_CHAT_TAG = "peer-chat"

/** The conversation opened from a peer line. The chat keeps it, so that a picture shown over it leads back to the same place. */
@Stable
internal class OpenPeerChat(
    val chat: PeerChat,
    /** The other bot's name on the line, until the conversation has one. */
    val lineName: String,
) {
    /** Newest first, so it opens at the newest message. */
    val list = LazyListState()
}

/** What the view of two bots' conversation needs from the chat it was opened in. */
internal class PeerChatHost(
    val open: OpenPeerChat,
    /** The chat's own bot, and the other one. */
    val self: ChatMember,
    val peer: ChatMember,
    val onClose: () -> Unit,
    val onRetry: () -> Unit,
    /** Opens a picture of the conversation. */
    val onOpenImage: (artifactId: String, conversation: PeerConversation, nameOf: (PeerMessage) -> String) -> Unit,
    val onNotice: (String) -> Unit,
    /** A line about a file or a copy just made. */
    val notice: String?,
)

/** The conversation over the chat's own panel, on a computer. The cross or Escape closes it. */
@Composable
internal fun PeerChatPane(host: PeerChatHost, wide: Boolean, covered: Boolean) {
    val focus = remember { FocusRequester() }
    // Also once a picture, a video or a table over it has closed, so that Escape works again.
    LaunchedEffect(covered) { if (!covered) focus.requestFocus() }
    SystemBack(enabled = !covered, host.onClose)
    val name = peerName(host)
    Column(
        Modifier
            .testTag(PEER_CHAT_TAG)
            .fillMaxSize()
            .background(Nadi2Theme.colors.background)
            // Nothing under it reacts to the pointer, and a press on it takes the keyboard back.
            .pointerInput(focus) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    focus.requestFocus()
                }
            }
            .focusRequester(focus)
            .onKeyEvent {
                if (it.key != Key.Escape || it.type != KeyEventType.KeyDown) return@onKeyEvent false
                host.onClose()
                true
            }
            .focusable(),
    ) {
        // Beside the chat list the window's own strip is over the panel. Alone in the window, this bar is at its top.
        CompositionLocalProvider(LocalWindowChrome provides if (wide) WindowChrome() else LocalWindowChrome.current) {
            TopBar(
                hairline = true,
                trailing = { if (Nadi2Theme.isDesktop) CloseButton(host.onClose) else SheetButton(Nadi2Icons.X, stringResource(Res.string.common_close), 19.dp, Modifier, host.onClose) },
                center = { PeerPill(host, name, Modifier.padding(horizontal = 52.dp)) },
            )
        }
        PeerChatBody(host, name, onOpenedPage = host.onClose, side = if (wide) 32.dp else 20.dp, bottom = 24.dp)
    }
}

/** The conversation in a sheet over a phone's chat. The cross or a pull down closes it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PeerChatSheet(host: PeerChatHost) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { if (!sheet.isVisible) host.onClose() } }
    val name = peerName(host)
    Nadi2BottomSheet(host.onClose, sheetState = sheet, container = Nadi2Theme.colors.background, insets = false) {
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        // The sheet has touches of its own, which the chat under it does not see.
        val selecting = remember { TextSelecting() }
        CompositionLocalProvider(LocalTextSelecting provides selecting) {
            // The handle over it is 11 points high.
            Column(Modifier.testTag(PEER_CHAT_TAG).endsTextSelection(selecting).fillMaxWidth().height(LocalWindowInfo.current.containerDpSize.height - top - SheetGap - 11.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(min = 53.dp).padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = Nadi2Spacing.sm)) {
                    PeerPill(host, name, Modifier.align(Alignment.Center).padding(horizontal = 52.dp))
                    SheetButton(Nadi2Icons.X, stringResource(Res.string.common_close), 19.dp, Modifier.align(Alignment.TopEnd), close)
                }
                PeerChatBody(host, name, onOpenedPage = close, side = Nadi2Spacing.lg, bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
            }
        }
    }
}

/** The other bot's name: as its newest message says, as the line said, or as the app knows it. */
@Composable
private fun peerName(host: PeerChatHost): String {
    val state by host.open.chat.state.collectAsState()
    return listOf(state.conversation?.peerBotName, host.open.lineName, host.peer.name).firstOrNull { !it.isNullOrBlank() } ?: stringResource(Res.string.chat_bot_fallback_name)
}

/** The chat's own bot by name. A bot that is gone has none. */
@Composable
private fun selfName(host: PeerChatHost): String = host.self.name.ifBlank { stringResource(Res.string.chat_bot_fallback_name) }

/** A bot's own colour as its name wears it on a grey bubble. */
@Composable
private fun nameColor(bot: ChatMember): Color {
    val colors = Nadi2Theme.colors
    return remember(bot, colors) { peerNameColor(bot, colors) }
}

internal fun peerNameColor(bot: ChatMember, colors: Nadi2Colors): Color = readableOn(botLook(bot.color.ifBlank { null }, bot.botId).color, colors.muted, colors.foreground)

/** Who talks to whom, at the top. */
@Composable
private fun PeerPill(host: PeerChatHost, peerName: String, modifier: Modifier) {
    val desktop = Nadi2Theme.isDesktop
    val selfName = selfName(host)
    val said = stringResource(Res.string.chat_peer_between, selfName, peerName)
    val style = (if (desktop) Nadi2Theme.type.secondary else Nadi2Theme.type.body).copy(fontWeight = FontWeight.SemiBold)
    Row(
        modifier
            .clip(CircleShape)
            .background(Nadi2Theme.colors.muted)
            .heightIn(min = if (desktop) 32.dp else 40.dp)
            .padding(horizontal = 14.dp, vertical = Nadi2Spacing.xs)
            .clearAndSetSemantics {
                contentDescription = said
                heading()
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        for ((bot, name) in listOf(host.self to selfName, host.peer to peerName)) {
            if (bot === host.peer) Nadi2Icon(Nadi2Icons.ArrowLeftRight, if (desktop) 12.dp else 14.dp, Nadi2Theme.colors.mutedForeground)
            BotAvatar(bot.color.ifBlank { null }, bot.botId, if (desktop) 18.dp else 20.dp)
            Text(name, Modifier.weight(1f, fill = false), color = nameColor(bot), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The messages, or why there are none. */
@Composable
private fun PeerChatBody(host: PeerChatHost, peerName: String, onOpenedPage: () -> Unit, side: Dp, bottom: Dp) {
    val state by host.open.chat.state.collectAsState()
    val conversation = state.conversation
    val failed = stringResource(Res.string.chat_peer_failed)
    val colors = Nadi2Theme.colors
    LoadOlderNearTheOldest(host.open)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (state.loaded && (state.failed && !state.loading || state.olderFailed)) {
                Row(
                    Modifier.fillMaxWidth().background(colors.muted).padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.CenterHorizontally),
                ) {
                    Text(failed, Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.foreground, style = Nadi2Theme.type.caption)
                    Nadi2Button(stringResource(Res.string.home_try_again), host.onRetry, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val loading = stringResource(Res.string.files_loading)
                when {
                    !state.loaded && state.loading -> Box(Modifier.clearAndSetSemantics { contentDescription = loading }) { Spinner() }
                    !state.loaded -> RetryLine(failed, host.onRetry)
                    conversation == null -> Text(
                        stringResource(Res.string.chat_peer_empty, peerName),
                        Modifier.padding(horizontal = Nadi2Spacing.xxl),
                        color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center,
                    )
                    else -> PeerTranscript(host, conversation, state, peerName, onOpenedPage, PaddingValues(start = side, end = side, top = if (Nadi2Theme.isDesktop) 24.dp else Nadi2Spacing.sm, bottom = bottom))
                }
            }
        }
        host.notice?.let { FileNoticeToast(it, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom)) }
    }
}

@Composable
private fun PeerTranscript(host: PeerChatHost, conversation: PeerConversation, state: PeerChatState, peerName: String, onOpenedPage: () -> Unit, padding: PaddingValues) {
    val list = host.open.list
    val messages = conversation.messages
    val near = with(LocalDensity.current) { JUMP_TO_NEWEST_DISTANCE.roundToPx() }
    val rows = remember(messages) { peerRows(messages) }
    // Where the reader was before a new message came: the list keeps its place by the message at its end, not by the end.
    val newest = rows.first().first
    val following = remember(newest) { Snapshot.withoutReadObservation { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset <= near } }
    DisposableEffect(newest) {
        if (following) list.requestScrollToItem(0)
        onDispose {}
    }
    val selfName = selfName(host)
    val chatFiles = LocalChatFileHost.current
    val files = chatFiles?.let { chat ->
        ChatFileHost(chat.target, onOpenImage = { id -> host.onOpenImage(id, conversation) { if (it.sent) selfName else peerName } }, onNotice = host.onNotice, onOpenTable = chat.onOpenTable, onOpenText = chat.onOpenText)
    }
    val openPage = LocalOpenPage.current
    // The page shows in the chat, so the conversation makes room for it.
    val openAndClose: ((String, String) -> Unit)? = openPage?.let { open ->
        { id, title ->
            open(id, title)
            onOpenedPage()
        }
    }
    val scope = rememberCoroutineScope()
    CompositionLocalProvider(LocalChatFileHost provides files, LocalOpenPage provides openAndClose) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                reverseLayout = true,
                contentPadding = padding,
                // A short conversation starts at the top.
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Top),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(rows, key = { it.first }) { (_, message) ->
                    Box(Modifier.widthIn(max = Nadi2Theme.dimens.threadMaxWidth).fillMaxWidth()) {
                        PeerBubble(message, if (message.sent) selfName else peerName, nameColor(if (message.sent) host.self else host.peer))
                    }
                }
                if (state.hasOlder) item(key = "older") { OlderMessages(state.loadingOlder, offline = null, Modifier.fillMaxWidth()) }
            }
            JumpToNewest(rememberAwayFromNewest(list), onClick = { scope.launch { list.animateScrollToItem(0) } }, Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding()))
        }
    }
}

/**
 * [messages] newest first, each with a key it keeps when others come before or after it. One stored
 * message can hold several to the same bot, so its id alone is not enough.
 */
internal fun peerRows(messages: List<PeerMessage>): List<Pair<String, PeerMessage>> {
    val entries = HashMap<String, Int>()
    return messages.map { message ->
        val entry = entries[message.messageId] ?: 0
        entries[message.messageId] = entry + 1
        "${message.messageId}-$entry" to message
    }.asReversed()
}

/**
 * Loads older messages when the reader comes near the oldest one, and each time they scroll on there.
 * It goes on by itself while the messages do not fill the view. After a load that failed it waits for
 * "Try again".
 */
@Composable
private fun LoadOlderNearTheOldest(open: OpenPeerChat) {
    LaunchedEffect(open) {
        val list = open.list
        val chat = open.chat
        // The last three messages, and the row over them.
        fun near() = list.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - 4 }
        combine(snapshotFlow { near() to list.isScrollInProgress }, chat.state.map { it.hasOlder && !it.olderFailed }.distinctUntilChanged()) { (near), wanted -> near && wanted }.collect { load ->
            // It may be long past, while an earlier page was loading.
            if (!load || !near()) return@collect
            do {
                val shown = chat.state.value.shown
                chat.loadOlder()
                // Once drawn: a page of which nothing shows leaves the reader at the top.
                repeat(2) { withFrameNanos { } }
                val now = chat.state.value
                val more = now.hasOlder && !now.olderFailed && near() && (now.shown != shown || !list.canScrollForward && !list.canScrollBackward)
            } while (more)
        }
    }
}

private val PeerChatState.shown: Int get() = conversation?.messages.orEmpty().size

/** One bot's message, with its name on top: the chat's own bot on the right, the other on the left. */
@Composable
private fun PeerBubble(message: PeerMessage, name: String, tint: Color) {
    val colors = Nadi2Theme.colors
    BubbleSlot(if (Nadi2Theme.isDesktop) 0.70f else 0.85f, atEnd = message.sent, copyText = message.text) {
        Column(Modifier.clip(RoundedCornerShape(Nadi2Radius.bubble)).background(colors.peerBubble).padding(Nadi2Theme.dimens.bubblePadding)) {
            DisableSelection { Text(name, color = tint, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(3.dp))
            // A card's own fill hardly shows on the bubble's, so cards have the page's colour here.
            CompositionLocalProvider(LocalNadi2Colors provides colors.copy(card = colors.background, fileCard = colors.background)) {
                Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    if (message.text.isNotBlank()) MarkdownContent(message.text)
                    if (message.parts.isNotEmpty()) DisableSelection { PeerParts(message) }
                }
            }
        }
    }
}

/** What came with a message: its pictures as one grid, then the rest in order. */
@Composable
private fun PeerParts(message: PeerMessage) {
    val host = LocalChatFileHost.current
    val readable = host != null && LocalChatFiles.current != null
    val images = message.parts.filterIsInstance<MessagePart.Image>()
    // The bots' messages cannot be answered here, so a picture's menu has Copy image and Download alone.
    CompositionLocalProvider(LocalPictureActions provides { emptyList() }, LocalMessageActions provides MessageActions(), LocalOnQuote provides null) {
        if (readable) PictureGrid(images, host.target, host.onOpenImage) else for (image in images) NamedPicture(image)
    }
    for (part in message.parts) when {
        part is MessagePart.Image -> Unit
        part is MessagePart.File -> if (readable) FileOrVideoCard(part, host.target) else FileTile(part)
        part is MessagePart.Page -> SavedPageCard(part, message.createdAt)
        // Its document is a file of the other bot's chat, so it only says what was done.
        part is MessagePart.AppCard -> CompositionLocalProvider(LocalOpenAppCards provides null) { RichCard(part, message.messageId) }
        part.isRich -> RichCard(part, message.messageId)
        else -> Unit
    }
}
