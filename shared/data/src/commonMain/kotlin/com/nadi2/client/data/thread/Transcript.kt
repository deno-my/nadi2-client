package com.nadi2.client.data.thread

/*
 * Which stored messages a chat shows, and how: the same rules as the current Nadi2 app's
 * transcript, so every app shows one conversation the same way.
 *
 * - What woke a bot (a routine, a webhook, an email, a chat app's message) is stored as a message
 *   with a `delivery` block. It is the bot's prompt and never shows; only what the bot does does.
 * - A background run (such as ticket work) shows only the cards that need the person.
 * - Another bot's run shows as "Messaged X" and "Message from X" lines, with that bot's replies
 *   folded under the second. Lines with the same bot in a row are one "N messages with X" line.
 * - A reply of one emoji to a message is a reaction: a chip under that message, not a bubble.
 */

/** The emoji a reaction can be, as the server takes them, in the order the menu offers them. */
val MESSAGE_REACTIONS: List<String> = listOf("👍", "👎", "❤️", "😂", "🎉", "😮")

/** The run triggers whose messages stay out of the chat but for cards that need the person. */
val BACKGROUND_RUN_TRIGGERS: Set<String> = setOf("tickets")

/** The trigger of a run another bot started by messaging this one. */
const val PEER_RUN_TRIGGER = "bot_message"

/** How [foldPeerReplies] reads a page of messages. */
data class TranscriptOptions(
    /** Keep the "Messaged X" and "X replied" lines, with that bot's replies folded under them. */
    val includePeerReceipts: Boolean = false,
    /** Runs another bot started, known from their trigger, for when the receipt is not loaded. */
    val knownPeerRunIds: Set<String> = emptySet(),
    /** Background runs, known from their trigger. Only their cards that need the person show. */
    val backgroundRunIds: Set<String> = emptySet(),
    /**
     * Show another bot's run's own text reply beside its cards. False for previews, which never
     * echo bot-to-bot talk; a relay of delegated work is this bot's own reply and shows either way.
     */
    val includeDelegatedReplyText: Boolean = true,
)

/** A page of messages as the chat shows it, with other bots' replies folded away. */
data class FoldedTranscript(
    val messages: List<ChatMessage>,
    /** Another bot's replies, by the id of the "X replied" line they fold under. */
    val folded: Map<String, List<ChatMessage>> = emptyMap(),
    /** The line each folded message folds under, so a jump to it can open the line. */
    val markerOf: Map<String, String> = emptyMap(),
    /** The "Messaged X" line each dropped relay line merged into, so a jump lands there. */
    val mergedInto: Map<String, String> = emptyMap(),
)

/** What woke the bot (see the `delivery` block): its prompt, never shown as a message. */
val ChatMessage.isDelivery: Boolean get() = blocks.has("delivery")

/** A "Messaged X" or "X replied" line. */
val ChatMessage.isPeerReceipt: Boolean get() = blocks.kinds.any { it in PEER_RECEIPT_KINDS }

/** Cards that need the person, which stay in the chat while their run stays in the background. */
fun isBackgroundInputKind(kind: String): Boolean = kind in BACKGROUND_INPUT_KINDS

private val BACKGROUND_INPUT_KINDS = setOf("ask", "computer", "mcp_approval", "app_connect", "skill_install", "curated_app_connect", "tool_question")

/** Cards another bot's run stays in the chat for: the person has to act on them. */
private fun isPeerInputKind(kind: String) = isBackgroundInputKind(kind) || kind == "choice"

/**
 * Another bot handing this bot new work: a request or question that does not thread back to a
 * message of this bot's. Results, statuses and notes wake the bot to speak to the person instead.
 */
private fun startsPeerWork(message: ChatMessage): Boolean =
    message.replyToMessageId == null && message.blocks.receivedIntents.any { it == null || it == "request" || it == "question" }

/** A received line that says files came with it. */
private fun peerReceiptHasFiles(message: ChatMessage): Boolean =
    message.blocks.has("bot_message_received") && (message.blocks.sharedFiles || message.blocks.has("file") || message.blocks.has("image"))

/**
 * Drops other bots' activity and, with [TranscriptOptions.includePeerReceipts], keeps their sent
 * and received lines. A bot handed work by another bot then has its replies folded under the
 * received line; its cards for the person stay in place, and so do replies about work it handed
 * out itself. Such a relay's received line is dropped when its "Messaged X" line is loaded, so the
 * chat shows one line, unless files came with it or it was saved unread.
 */
fun foldPeerReplies(messages: List<ChatMessage>, options: TranscriptOptions = TranscriptOptions()): FoldedTranscript {
    val includePeerReceipts = options.includePeerReceipts
    val markerByRunId = LinkedHashMap<String, String>()
    // Runs not woken by new work from another bot: their replies are for the person.
    val relayRunIds = HashSet<String>()
    val sentReceiptIds = messages.filter { it.blocks.has("bot_message_sent") }.map { it.id }.toSet()
    val mergedInto = LinkedHashMap<String, String>()
    for (message in messages) {
        if (!message.blocks.has("bot_message_received")) continue
        val relay = !startsPeerWork(message)
        val replyTo = message.replyToMessageId
        if (includePeerReceipts && relay && !message.blocks.markUnread && !peerReceiptHasFiles(message) && replyTo != null && replyTo in sentReceiptIds) {
            mergedInto[message.id] = replyTo
        }
        val runId = message.runId
        if (runId != null && runId !in markerByRunId) {
            markerByRunId[runId] = message.id
            if (relay) relayRunIds += runId
        }
    }
    val peerRunIds = options.knownPeerRunIds + markerByRunId.keys
    val folded = LinkedHashMap<String, MutableList<ChatMessage>>()
    val markerOf = LinkedHashMap<String, String>()
    fun fold(markerId: String, message: ChatMessage): Boolean {
        folded.getOrPut(markerId) { mutableListOf() } += message
        markerOf[message.id] = markerId
        return false
    }

    val visible = messages.filter { message ->
        val runId = message.runId
        val kinds = message.blocks.kinds
        when {
            // What woke the bot is its prompt, not a message: only what it does with it shows.
            message.isDelivery -> false
            runId != null && runId in options.backgroundRunIds -> kinds.any(::isBackgroundInputKind)
            message.isPeerReceipt -> includePeerReceipts && message.id !in mergedInto
            else -> {
                // A reaction folds with its folded parent, so its count shows when that is opened.
                val parentMarkerId = message.replyToMessageId?.let { markerOf[it] }
                when {
                    parentMarkerId != null && messageReaction(message) != null -> fold(parentMarkerId, message)
                    runId == null || runId !in peerRunIds -> true
                    // Cards for the person stay in place; previews without receipts keep only questions.
                    kinds.any { if (includePeerReceipts) isPeerInputKind(it) else it == "ask" } -> true
                    message.blocks.peerInlineText || (includePeerReceipts && message.blocks.peerInlineSteps) -> true
                    // A relay is the bot's own reply to the person, so previews show it too.
                    (!options.includeDelegatedReplyText && runId !in relayRunIds) || kinds.none { it in PEER_REPLY_BLOCK_KINDS || it == "app" } -> false
                    // Only a bot's replies fold: a person's answer, steering or reaction stays in place.
                    message.role != MessageRole.BOT -> true
                    runId in relayRunIds -> true
                    else -> {
                        val markerId = if (includePeerReceipts) markerByRunId[runId] else null
                        // A reply whose line is outside the loaded page stays in place.
                        if (markerId == null) true else fold(markerId, message)
                    }
                }
            }
        }
    }
    return FoldedTranscript(visible, folded, markerOf, mergedInto)
}

/** The messages the person sees, other bots' replies left out. */
fun userVisibleMessages(messages: List<ChatMessage>, options: TranscriptOptions = TranscriptOptions()): List<ChatMessage> =
    foldPeerReplies(messages, options).messages

/** The transcript with each opened line's folded replies right after it. */
fun expandPeerReplies(transcript: FoldedTranscript, expandedMarkerIds: Set<String>): List<ChatMessage> {
    if (expandedMarkerIds.isEmpty()) return transcript.messages
    return transcript.messages.flatMap { message ->
        if (message.id in expandedMarkerIds) listOf(message) + transcript.folded[message.id].orEmpty() else listOf(message)
    }
}

/** Where a jump to a message lands: a dropped relay line resolves to the line it merged into. */
fun jumpTargetId(transcript: FoldedTranscript, messageId: String): String = transcript.mergedInto[messageId] ?: messageId

/**
 * The emoji of a reaction, or null for any other message. A reaction is the person's reply to a
 * message that is one text block holding one of [MESSAGE_REACTIONS] and quotes nothing.
 */
fun messageReaction(message: ChatMessage): String? {
    if (message.role != MessageRole.USER || message.replyToMessageId == null || message.blocks.kinds.size != 1 || message.hasReplyQuotes) return null
    return message.blocks.soleText?.takeIf { it in MESSAGE_REACTIONS }
}

/** One chip under a message: an emoji, how many people sent it, and whether the signed-in person is one of them. */
data class ReactionCount(val emoji: String, val count: Int, val mine: Boolean = false)

/** One person's emoji on one message: each person has at most one of each. */
data class ReactionKey(val messageId: String, val emoji: String)

/** The messages that show, and the reaction chips under each, by message id, in the order first sent. */
data class ReactionView(val visibleMessages: List<ChatMessage>, val reactions: Map<String, List<ReactionCount>>)

/**
 * Takes reactions out of [messages] and counts them on the messages they react to. Those by [me]
 * are marked as the person's own. [pending] are the person's changes the server has not sent back
 * yet: true adds their emoji, false takes it away.
 */
fun projectMessageReactions(messages: List<ChatMessage>, me: String? = null, pending: Map<ReactionKey, Boolean> = emptyMap()): ReactionView {
    val parents = messages.associateBy { it.id }
    val answerMessageIds = messages.flatMap { it.blocks.answerMessageIds }.toSet()
    val counts = LinkedHashMap<String, LinkedHashMap<String, Int>>()
    val mine = HashSet<ReactionKey>()
    val visible = messages.filter { message ->
        // A question's linked answer is its own bubble even when it is one emoji.
        if (message.id in answerMessageIds) return@filter true
        val emoji = messageReaction(message)
        val parentId = message.replyToMessageId
        val parent = parentId?.let { parents[it] }
        // A reply whose parent is outside the loaded page stays a bubble, so it can be opened.
        if (emoji == null || parentId == null || parent == null || (messageReaction(parent) != null && parent.id !in answerMessageIds) || parentId == message.id) {
            return@filter true
        }
        val key = ReactionKey(parentId, emoji)
        // A second one from the same person (sent before the server kept one each) counts once.
        if (me != null && message.authorId == me && !mine.add(key)) return@filter false
        val forParent = counts.getOrPut(parentId) { LinkedHashMap() }
        forParent[emoji] = (forParent[emoji] ?: 0) + 1
        false
    }
    for ((key, add) in pending) {
        if (add == (key in mine) || key.messageId !in parents) continue
        val forParent = counts.getOrPut(key.messageId) { LinkedHashMap() }
        val count = (forParent[key.emoji] ?: 0) + if (add) 1 else -1
        if (count > 0) forParent[key.emoji] = count else forParent.remove(key.emoji)
        if (add) mine += key else mine -= key
    }
    return ReactionView(
        visible,
        counts.filterValues { it.isNotEmpty() }.mapValues { (id, byEmoji) -> byEmoji.map { (emoji, count) -> ReactionCount(emoji, count, ReactionKey(id, emoji) in mine) } },
    )
}

/** The longest text one bot sends another; a longer one is cut, and its echo with it. */
const val BOT_MESSAGE_MAX_LENGTH = 8_000

/** A bot message as it is sent: trimmed, and cut to [BOT_MESSAGE_MAX_LENGTH] with an ellipsis. */
fun clampBotMessage(text: String): String {
    val trimmed = text.trim()
    if (trimmed.length <= BOT_MESSAGE_MAX_LENGTH) return trimmed
    var end = BOT_MESSAGE_MAX_LENGTH - 1
    // Never half of a surrogate pair.
    if (trimmed[end - 1].isHighSurrogate()) end--
    return trimmed.substring(0, end).trimEnd() + "…"
}

/** One line for peer receipts in a row with one bot: "Messaged X", "Message from X" or "N messages with X". */
data class PeerExchange(
    val peerBotId: String,
    /** The bot's name in the latest receipt, so a renamed bot shows its new name. */
    val peerBotName: String,
    /** The receipts, and the bot's replies that were not sent back as this bot's own words. */
    val count: Int,
    /** The first receipt was one this bot sent. */
    val sent: Boolean,
)

/** The peer lines of a transcript: each by the id of its first receipt, and the line each receipt is in. */
data class PeerExchanges(val lines: Map<String, PeerExchange> = emptyMap(), val lineOf: Map<String, String> = emptyMap())

/**
 * The replies folded under each received line that were not sent back to the other bot word for
 * word in the same run: those are the ones its line counts. An echo counts once, and only for a
 * reply of text alone.
 */
fun unreturnedPeerReplies(transcript: FoldedTranscript): Map<String, List<ChatMessage>> {
    // By run, then by bot: how many times each text was sent.
    val echoes = HashMap<String, HashMap<String, HashMap<String, Int>>>()
    for (message in transcript.messages) {
        val runId = message.runId ?: continue
        for ((botId, _, sent, text) in message.blocks.peerReceipts) {
            if (!sent) continue
            val counts = echoes.getOrPut(runId) { HashMap() }.getOrPut(botId) { HashMap() }
            val clamped = clampBotMessage(text)
            counts[clamped] = (counts[clamped] ?: 0) + 1
        }
    }
    val result = LinkedHashMap<String, List<ChatMessage>>()
    for (marker in transcript.messages) {
        val peer = marker.blocks.peerReceipt ?: continue
        val replies = transcript.folded[marker.id] ?: continue
        val counts = marker.runId?.let { echoes[it]?.get(peer.botId) }
        result[marker.id] = replies.filter { reply ->
            if (reply.role != MessageRole.BOT) return@filter false
            val content = reply.blocks.peerReplyTexts
            if (content.isEmpty()) return@filter false
            // A file or a picture is never in a text echo.
            if (content.any { it == null }) return@filter true
            val text = clampBotMessage(content.joinToString("\n"))
            val count = counts?.get(text) ?: 0
            if (count == 0) return@filter true
            counts!![text] = count - 1
            false
        }
    }
    return result
}

/**
 * Groups the receipts of [transcript]'s messages: receipts in a row with the same bot are one
 * line, unless the later one was saved unread. Any other message between them ends the line, so
 * pass only the messages that show.
 */
fun peerExchangeLines(transcript: FoldedTranscript): PeerExchanges {
    val lines = LinkedHashMap<String, PeerExchange>()
    val lineOf = LinkedHashMap<String, String>()
    val unreturned = unreturnedPeerReplies(transcript)
    var firstId: String? = null
    for (message in transcript.messages) {
        val receipt = message.blocks.peerReceipt
        if (receipt == null) {
            firstId = null
            continue
        }
        val count = message.blocks.peerReceipts.size + (unreturned[message.id]?.size ?: 0)
        val previous = firstId?.let { lines[it] }
        if (previous != null && previous.peerBotId == receipt.botId && !message.blocks.markUnread) {
            lines[firstId!!] = previous.copy(peerBotName = receipt.botName, count = previous.count + count)
        } else {
            firstId = message.id
            lines[message.id] = PeerExchange(receipt.botId, receipt.botName, count, receipt.sent)
        }
        lineOf[message.id] = firstId!!
    }
    return PeerExchanges(lines, lineOf)
}

/** How a receipt shows: its [exchange], and whether a tap opens ([opens]) or closes ([open]) its line. */
data class PeerLine(
    val exchange: PeerExchange,
    /** The id of the line's first receipt, which opening and closing go by. */
    val lineId: String,
    /** A tap shows more: the line's other receipts, or the replies folded under it. */
    val opens: Boolean,
    /** The line is open: each of its receipts shows, with the replies folded under it. */
    val open: Boolean,
)

/** What an open chat draws: its messages, the reaction chips under them, and how each peer receipt shows. */
data class TranscriptView(
    val messages: List<ChatMessage>,
    val reactions: Map<String, List<ReactionCount>> = emptyMap(),
    /** Each peer receipt that shows, by its message id. */
    val peerLines: Map<String, PeerLine> = emptyMap(),
)

/**
 * The chat as the person sees it: [messages] with the rules above applied, the peer lines in
 * [openPeerLines] (by their first receipt's id) opened, and reactions as chips. [runTriggers] says
 * what started each run.
 */
fun transcriptView(
    messages: List<ChatMessage>,
    runTriggers: Map<String, String> = emptyMap(),
    openPeerLines: Set<String> = emptySet(),
    me: String? = null,
    pendingReactions: Map<ReactionKey, Boolean> = emptyMap(),
): TranscriptView {
    val transcript = foldPeerReplies(
        messages,
        TranscriptOptions(
            includePeerReceipts = true,
            knownPeerRunIds = runTriggers.filterValues { it == PEER_RUN_TRIGGER }.keys,
            backgroundRunIds = runTriggers.filterValues { it in BACKGROUND_RUN_TRIGGERS }.keys,
        ),
    )
    // Lines are made of what shows with every line closed; a message that draws nothing ends none.
    val closed = projectMessageReactions(transcript.messages, me, pendingReactions).visibleMessages
    val exchanges = peerExchangeLines(transcript.copy(messages = closed.filter { !it.isEmpty || it.isPeerReceipt || it.hasReplyQuotes }))
    val open = openPeerLines.filterTo(HashSet()) { it in exchanges.lines }
    val openReceipts = exchanges.lineOf.filterValues { it in open }.keys
    val reactions = projectMessageReactions(expandPeerReplies(transcript, openReceipts), me, pendingReactions)
    val shown = reactions.visibleMessages.filter { message ->
        val line = exchanges.lineOf[message.id]
        line == null || line == message.id || line in open
    }
    val receiptsOf = exchanges.lineOf.entries.groupBy({ it.value }, { it.key })
    val peerLines = LinkedHashMap<String, PeerLine>()
    for (message in shown) {
        val lineId = exchanges.lineOf[message.id] ?: continue
        val receipt = message.blocks.peerReceipt ?: continue
        val receipts = receiptsOf[lineId].orEmpty()
        val opens = receipts.size > 1 || receipts.any { id -> transcript.folded[id].orEmpty().any { messageReaction(it) == null } }
        peerLines[message.id] = if (lineId in open) {
            // Open, each receipt says its own: its replies show under it.
            PeerLine(PeerExchange(receipt.botId, receipt.botName, message.blocks.peerReceipts.size, receipt.sent), lineId, opens = true, open = true)
        } else {
            PeerLine(exchanges.lines.getValue(lineId), lineId, opens, open = false)
        }
    }
    return TranscriptView(shown, reactions.reactions, peerLines)
}

/**
 * The message the "New" line goes above: the first of [shown] after [readUpTo], where the person
 * had read up to as they opened the chat, that is new to them. Their own messages never start it,
 * and it is never above the start of the chat, where nothing read comes before it. [oldestLoaded]
 * is the seq of the oldest message loaded, or null when the chat has no older ones: with the place
 * read up to still further back, there is no line, unless a receipt was saved as unread.
 */
fun unreadDividerId(shown: List<ChatMessage>, readUpTo: Long?, oldestLoaded: Long?, me: String? = null): String? {
    if (readUpTo == null) return null
    val sent = shown.filter { it.delivery == Delivery.SENT }
    val missing = oldestLoaded != null && oldestLoaded > readUpTo + 1
    if (missing && sent.none { it.seq > readUpTo && it.blocks.markUnread }) return null
    val first = sent.firstOrNull { message ->
        when {
            message.seq <= readUpTo -> false
            missing && message.blocks.has("bot_message_sent") -> message.blocks.markUnread
            message.role == MessageRole.BOT -> true
            message.role != MessageRole.USER -> false
            message.authorId != null -> me != null && message.authorId != me
            else -> message.blocks.markUnread
        }
    } ?: return null
    return first.id.takeUnless { oldestLoaded == null && first === sent.first() }
}
