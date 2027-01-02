package com.nadi2.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.Delivery
import com.nadi2.client.data.thread.FailedAction
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.PeerExchange
import com.nadi2.client.data.thread.ReplyQuote
import com.nadi2.client.data.thread.SideChat
import com.nadi2.client.data.thread.ToolStep
import com.nadi2.client.data.thread.copyText
import com.nadi2.client.data.thread.LiveHelper
import com.nadi2.client.data.thread.isPeerReceipt
import com.nadi2.client.data.thread.namedBots
import com.nadi2.client.data.thread.speech
import com.nadi2.client.data.thread.waitsForPerson
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.cards.ChannelMessageRow
import com.nadi2.client.ui.cards.PointedAtCard
import com.nadi2.client.ui.cards.MessageCards
import com.nadi2.client.ui.cards.RichCard
import com.nadi2.client.ui.cards.isRich
import com.nadi2.client.ui.chat.LocalMessagePicking
import com.nadi2.client.ui.chat.LocalPictureActions
import com.nadi2.client.ui.chat.pickedText
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.cards.LocalRichCardHost
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.BotName
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.LocalBubbleRing
import com.nadi2.client.ui.components.LocalCardRing
import com.nadi2.client.ui.components.LocalMessageActions
import com.nadi2.client.ui.components.LocalMessageHover
import com.nadi2.client.ui.components.LocalOnQuote
import com.nadi2.client.ui.components.MessageActions
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.PageCard
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.ReactionChips
import com.nadi2.client.ui.components.SenderIndent
import com.nadi2.client.ui.components.SenderNameStart
import com.nadi2.client.ui.components.SenderPhoto
import com.nadi2.client.ui.components.SendingLine
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.files.pictureChoices
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.pages.LocalPagePreviews
import com.nadi2.client.ui.pages.PagePreviewCard
import com.nadi2.client.ui.quotes.LocalQuotePart
import com.nadi2.client.ui.needsyou.needsYou
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_bot_fallback_name
import com.nadi2.client.ui.resources.chat_delete
import com.nadi2.client.ui.resources.chat_file_not_sent
import com.nadi2.client.ui.resources.chat_not_sent
import com.nadi2.client.ui.resources.chat_pin_failed
import com.nadi2.client.ui.resources.chat_pins_full
import com.nadi2.client.ui.resources.chat_react_failed
import com.nadi2.client.ui.resources.chat_retry_failed
import com.nadi2.client.ui.resources.chat_stop_failed
import com.nadi2.client.ui.resources.chat_stop_helper_failed
import com.nadi2.client.ui.resources.chat_unpin_failed
import com.nadi2.client.ui.resources.mark_skip_failed
import com.nadi2.client.ui.resources.org_member
import com.nadi2.client.ui.resources.read_stop
import com.nadi2.client.ui.resources.select_messages
import com.nadi2.client.ui.speech.LocalReadAloud
import com.nadi2.client.ui.speech.SpeechSpeedButton
import com.nadi2.client.ui.theme.BubbleColors
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.userBubbleColors
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.filter
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource

/** Draws [by] higher than its place and takes that much less room, closing the gap above it. */
internal fun Modifier.pulledUp(by: Dp): Modifier = if (by <= 0.dp) this else layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val pull = by.roundToPx().coerceAtMost(placeable.height)
    layout(placeable.width, placeable.height - pull) { placeable.place(0, -pull) }
}

/** A bot's message with nothing but the tools it used. */
internal val ChatMessage.isStepsOnly: Boolean
    get() = role == MessageRole.BOT && !isPeerReceipt && parts.isNotEmpty() && parts.all { it is MessagePart.Steps }

/** A bot's reply, saved or being written: laid out the same, so that saving it moves nothing. In a group it is the bot's as [SenderColumn] shows it. */
@Composable
internal fun BotColumn(group: Boolean, showAuthor: Boolean, photo: Boolean, member: ChatMember?, botId: String, authorName: String?, content: @Composable ColumnScope.(indent: Modifier) -> Unit) {
    if (!group) return Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) { content(Modifier) }
    SenderColumn(botName(member, authorName), showAuthor, if (photo) ({ BotAvatar(member?.color, botId, SenderPhoto) }) else null, content)
}

@Composable
private fun botName(member: ChatMember?, authorName: String?): String =
    member?.name?.ifBlank { null } ?: authorName?.ifBlank { null } ?: stringResource(Res.string.chat_bot_fallback_name)

/** The name of the person who wrote this, or [member] where it has none. */
internal fun ChatMessage.personName(member: String): String = authorName?.trim()?.ifEmpty { null } ?: member

/** Who wrote a message on the left of a group; null for any other. */
@Composable
internal fun ChatItem.Message.senderName(members: Map<String, ChatMember>): String? = when {
    sender == null -> null
    ofAnother -> message.personName(stringResource(Res.string.org_member))
    else -> botName(members[message.botId], message.authorName)
}

/**
 * A message on the left of a group: the [name] of who wrote it over the first of a run, lined up with
 * the words in the bubble, and their [photo] beside the end of the last. Where the name is not drawn a screen reader still says it.
 */
@Composable
private fun SenderColumn(name: String, showName: Boolean, photo: (@Composable () -> Unit)?, content: @Composable ColumnScope.(indent: Modifier) -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().then(if (showName) Modifier else Modifier.semantics { contentDescription = name }), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (showName) BotName(name, Modifier.padding(start = SenderNameStart))
            content(Modifier.padding(start = SenderIndent))
        }
        if (photo != null) {
            val swiped = LocalRowSwipe.current
            // It adds no height, and makes way for the arrow of a swipe, which comes where it is.
            Box(Modifier.matchParentSize().clearAndSetSemantics {}.graphicsLayer { alpha = if (swiped?.pulled == true) 1f - swiped.progress else 1f }) {
                Box(Modifier.align(Alignment.BottomStart).wrapContentHeight(Alignment.Bottom, unbounded = true).testTag(SENDER_PHOTO_TAG)) { photo() }
            }
        }
    }
}

internal const val SENDER_PHOTO_TAG = "sender-photo"

/** How much higher a message sits that goes on with the run of the one above it. */
@Composable
internal fun runPull(joined: Boolean): Dp = if (joined) Nadi2Theme.dimens.messageGap - Nadi2Spacing.xs else 0.dp

@Composable
internal fun BotSteps(steps: List<ToolStep>, durationMillis: Long?, running: Boolean, messageId: String?, runId: String?, indent: Modifier) =
    ToolSteps(steps, durationMillis, running, messageId, runId, indent.padding(bottom = Nadi2Spacing.sm))

/** The server has it and it is somebody's words, so the next message can answer it. */
internal val ChatMessage.takesReply: Boolean get() = delivery == Delivery.SENT && role != MessageRole.SYSTEM && !isPeerReceipt && !LiveHelper.isLive(id)

/** Why a message was jumped to, which is the ring it wears for a moment. */
internal enum class JumpRing { JUMP, NEEDS_YOU }

/** One message on its side, with its attachments. */
@Composable
internal fun MessageRow(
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
    /** Jumped to just now, from the pinned list or from the notice of what needs the person. */
    ringed: JumpRing? = null,
    /** The side chats started at this message. */
    sideChats: List<SideChat> = emptyList(),
    onOpenSideChat: (String) -> Unit = {},
    /** Shows the message that is answered or that a quoted passage is from; null where there is no way to it. */
    onShowInChat: ((String) -> Unit)? = null,
    /** As [ChatRowItem] has them: the sender's photo is beside it, and it sits close to the message above. */
    photo: Boolean = false,
    joined: Boolean = false,
) {
    val message = item.message
    val atEnd = message.role == MessageRole.USER && !item.ofAnother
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
    val place = LocalChatPlace.current
    val featured = place?.takeIf { message.delivery == Delivery.SENT && !message.isPeerReceipt && !live }
    val picking = LocalMessagePicking.current?.takeIf { message.pickedText.isNotBlank() }
    val select = picking?.let { PlaceAction(stringResource(Res.string.select_messages), Nadi2Icons.CircleCheck) { it.start(message.id) } }
    val more = featured?.features?.flatMap { it.messageActions(featured, message) }.orEmpty()
    val pictureActions: @Composable (MessagePart.Image) -> List<PlaceAction> = { picture -> featured?.features?.flatMap { it.pictureActions(featured, message, picture, inViewer = false) }.orEmpty() }
    val images = remember(message) { message.parts.filterIsInstance<MessagePart.Image>() }
    // Of one picture: what features add for it, then what they add for its message and it does not have.
    val ofPictures = if (images.isEmpty()) null else pictureChoices(images, images.singleOrNull()?.let { pictureActions(it) }.orEmpty().let { own -> own + more.filter { m -> own.none { it.label == m.label } } })
    val actions = remember(react != null, item.reactions, pin != null, pinned, message, read != null, reading, select, more, ofPictures) {
        MessageActions(react, item.reactions.filter { it.mine }.mapTo(HashSet()) { it.emoji }, pin, pinned, read, reading, delete, select, more, ofPictures)
    }
    val hover = remember { MutableInteractionSource() }.takeIf { images.isNotEmpty() }
    val toCard = ringed == JumpRing.NEEDS_YOU && message.parts.any { it.waitsForPerson }
    val ring = if (ringed == null || toCard) null else if (ringed == JumpRing.NEEDS_YOU) Nadi2Theme.colors.needsYou else Nadi2Theme.colors.ring
    val pull = if (item.tight) Nadi2Theme.dimens.messageGap - 2.dp else runPull(joined)
    CompositionLocalProvider(LocalOnQuote provides quote, LocalMessageActions provides actions, LocalPictureActions provides pictureActions, LocalBubbleRing provides ring, LocalCardRing provides toCard, LocalMessageHover provides hover) {
        Column(Modifier.fillMaxWidth().pulledUp(pull)) {
            val peer = item.peer
            if (peer != null) {
                PeerLineRow(peer, members[peer.peerBotId], onOpen = { onOpenPeer(message, peer) })
                // Anything else in a receipt's message shows under its line.
                if (!message.isEmpty) MessageBody(item, header, members, photo, onResend, onDiscard, onShowInChat)
            } else {
                MessageBody(item, header, members, photo, onResend, onDiscard, onShowInChat)
            }
            // While it is read, the way to stop shows without the menu.
            if (reading && read != null) {
                Row(Modifier.padding(start = if (header.group) SenderIndent else 0.dp, top = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    Nadi2Button(stringResource(Res.string.read_stop), read, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.Square)
                    SpeechSpeedButton()
                }
            }
            // The person's reactions sit under the message, on its side; never under a bot's line.
            val indent = if (item.sender != null) SenderIndent else 0.dp
            if (!message.isPeerReceipt) {
                ReactionChips(item.reactions, end = atEnd, modifier = Modifier.fillMaxWidth().padding(start = indent), onReact = react)
            }
            SideChatLines(sideChats, end = atEnd, onOpen = onOpenSideChat, modifier = Modifier.padding(start = indent))
        }
    }
}

@Composable
private fun MessageBody(
    item: ChatItem.Message,
    header: ChatHeader,
    members: Map<String, ChatMember>,
    photo: Boolean,
    onResend: (String) -> Unit,
    onDiscard: (String) -> Unit,
    onShowInChat: ((String) -> Unit)?,
) {
    val message = item.message
    when (message.role) {
        MessageRole.USER -> if (item.ofAnother) {
            val name = item.senderName(members).orEmpty()
            SenderColumn(name, item.showAuthor, if (photo) ({ PersonAvatar(name, SenderPhoto) }) else null) { indent ->
                UserMessage(message, header, members.values, onShowInChat, ofAnother = true, indent)
            }
        } else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            UserMessage(message, header, members.values, onShowInChat)
            if (message.delivery == Delivery.FAILED) NotSent(message, onResend, onDiscard) else SendingLine(message.beingSent)
        }
        MessageRole.BOT -> BotMessage(message, header, members[message.botId], item.showAuthor, photo)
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
internal fun FailedAction.text(): String = stringResource(
    when (kind) {
        FailedAction.Kind.REACT -> Res.string.chat_react_failed
        FailedAction.Kind.STOP -> Res.string.chat_stop_failed
        FailedAction.Kind.STOP_HELPER -> Res.string.chat_stop_helper_failed
        FailedAction.Kind.RETRY -> Res.string.chat_retry_failed
        FailedAction.Kind.PIN -> Res.string.chat_pin_failed
        FailedAction.Kind.UNPIN -> Res.string.chat_unpin_failed
        FailedAction.Kind.PINS_FULL -> Res.string.chat_pins_full
        FailedAction.Kind.SKIP_IMAGE -> Res.string.mark_skip_failed
    },
    error.userText(),
)

/**
 * Under a message that did not reach the server: a tap sends it again. When the server refused it
 * the reason is under that. Delete is in the message's menu, or here when it has neither text nor pictures and so no menu.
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
        if (message.plainText.isBlank() && message.quotes.isEmpty() && message.parts.none { it is MessagePart.Image }) {
            Nadi2Button(stringResource(Res.string.chat_delete), { onDiscard(message.id) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        }
    }
}

/** A person's message: the reader's own on the right, and one [ofAnother] on the left, in the bubble a bot's message has. */
@Composable
internal fun UserMessage(message: ChatMessage, header: ChatHeader, bots: Collection<ChatMember>, onShowInChat: ((String) -> Unit)? = null, ofAnother: Boolean = false, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val dimens = Nadi2Theme.dimens
    val bubble = if (ofAnother) BubbleColors(colors.botBubble, colors.foreground) else userBubbleColors(colors, header.botColor, header.group)
    val side = if (ofAnother) Alignment.Start else Alignment.End
    Column(modifier.fillMaxWidth(), horizontalAlignment = side, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        message.reply?.let { reply ->
            AnsweredQuote(
                reply, Modifier.fillMaxWidth(if (ofAnother) dimens.botBubbleMaxFraction else dimens.userBubbleMaxFraction).wrapContentWidth(side).widthIn(max = dimens.bubbleMaxWidth),
                onShow = onShowInChat?.takeIf { reply.messageId.isNotEmpty() }?.let { show -> { show(reply.messageId) } },
            )
        }
        val text = message.plainText
        message.parts.forEachIndexed { i, part ->
            when (part) {
                is MessagePart.PointedAt -> PointedAtCard(part, key = "${message.id}:$i")
                is MessagePart.ChannelMessage -> ChannelMessageRow(part)
                else -> Unit
            }
        }
        Attachments(message.parts, if (ofAnother) Alignment.CenterStart else Alignment.CenterEnd, alone = text.isBlank() && message.quotes.isEmpty())
        val quotes = message.quotes
        val tags = remember(text, bots, header.group) { namedBots(text, bots, header.group) }
        val openBot = LocalRichCardHost.current.onOpenBot
        if (quotes.isNotEmpty()) UserBubble(text, bubble, copyText = message.copyText, tags = tags, onOpenBot = openBot, atEnd = !ofAnother, above = { QuotedPassages(quotes, bubble.foreground, onShowInChat) })
        else if (text.isNotBlank()) UserBubble(text, bubble, copyText = text, tags = tags, onOpenBot = openBot, atEnd = !ofAnother)
    }
}

@Composable
private fun BotMessage(message: ChatMessage, header: ChatHeader, member: ChatMember?, showAuthor: Boolean, photo: Boolean) {
    BotColumn(header.group, showAuthor, photo, member, message.botId ?: message.id, message.authorName) { indent ->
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
    // What a connected app did before the bot said anything stands over the words, as it came.
    val appCards = parts.filterIsInstance<MessagePart.AppCard>()
    val cardsFirst = if (inBubble.isEmpty()) 0 else parts.takeWhile { it !== inBubble.first() }.count { it is MessagePart.AppCard }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (place in 0 until cardsFirst) RichCard(appCards[place], messageId, place = place)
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
        var place = 0
        for (part in parts) when {
            part is MessagePart.AppCard -> place++.let { if (it >= cardsFirst) RichCard(part, messageId, place = it) }
            part.isRich -> RichCard(part, messageId)
        }
        for (part in parts) if (part is MessagePart.Page) SavedPageCard(part, at)
        Attachments(parts, Alignment.CenterStart, alone = inBubble.isEmpty())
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
