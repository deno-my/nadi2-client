package com.nadi2.client.data.thread

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.time.Instant

/** Who wrote a message. */
enum class MessageRole {
    USER, BOT, SYSTEM;

    companion object {
        fun of(value: String?): MessageRole = when (value) {
            "user" -> USER
            "bot" -> BOT
            else -> SYSTEM
        }
    }
}

/** One piece of a message, as the chat shows it. Block kinds the app does not show yet are left out. */
sealed interface MessagePart {
    /** Shown as a card of its own under the message's bubble. */
    val isCard: Boolean get() = this is Ask || this is Secret || this is ToolQuestion || this is Choice || this is AppConnect

    /** Markdown text. */
    data class Text(val text: String) : MessagePart

    /** An attached image. The App API does not serve the file itself yet, so it shows as a tile. */
    data class Image(val artifactId: String, val name: String, val mimeType: String) : MessagePart

    /** An attached file. [size] in bytes, when known. */
    data class File(val artifactId: String, val name: String, val mimeType: String, val size: Long?) : MessagePart

    /** A page the bot saved, at the [version] it had then; 0 when the server did not say. */
    data class Page(val pageId: String, val title: String, val version: Int = 0) : MessagePart

    /** A small key and value table, such as a receipt. */
    data class Card(val lines: List<Pair<String, String>>) : MessagePart

    /** The tools the bot used for a reply, in order. [durationMillis] is how long the whole reply took, when known. */
    data class Steps(val steps: List<ToolStep>, val durationMillis: Long? = null) : MessagePart

    /** A line about the chat rather than a message: a hand-off, a note from another bot, a card the app cannot answer yet. */
    data class Notice(val text: String) : MessagePart

    /**
     * A bot's question or request for permission, waiting for the person. An [approval] is answered
     * with one of its [actions]; a question with one of its options or with typed words.
     */
    data class Ask(
        val text: String,
        val approval: Boolean = false,
        val actions: List<AskAction> = emptyList(),
        val detail: String? = null,
        val detailIsCode: Boolean = false,
        /** The site "Always allow" covers, when it covers one. */
        val site: String? = null,
        val answered: Boolean = false,
        val answer: String? = null,
        /** The answer is a message of its own in the chat. */
        val answeredByMessage: Boolean = false,
        val dismissed: Boolean = false,
        val expired: Boolean = false,
        /** A question that can be dismissed, and waits until it is answered or dismissed. */
        val staysOpen: Boolean = false,
        val instructionUpdate: Boolean = false,
        val draft: OutgoingDraft? = null,
        val routine: List<RoutineChange> = emptyList(),
        val receipt: AskReceipt? = null,
        val computer: ComputerAsk? = null,
        val readOutsideContent: Boolean = false,
    ) : MessagePart {
        /** What to send for [action]: its id, or for a drafted email or message the draft itself, which is what the server takes as its approval. */
        fun answerFor(action: AskAction): String =
            if (draft != null && action.id == ANSWER_ALLOW) JsonObject(mapOf("outgoingDraft" to draft.values)).toString() else action.id
    }

    /**
     * A request for a login, an API key or a one-time code. What is typed goes only to the server's
     * answer route: the chat and this app keep no copy.
     */
    data class Secret(
        val kind: SecretKind,
        val text: String,
        /** The site it is for, such as `https://api.example.com`. */
        val origin: String? = null,
        /** What a login asks for; empty for the other kinds, which are one masked value. */
        val fields: List<LoginField> = emptyList(),
        /** The bot's own words about a code, such as where it was sent. */
        val detail: String? = null,
        /** The site of the saved login this one replaces. */
        val replaces: String? = null,
        /** The site stays signed in for everyone in the bot's space. */
        val sharedBrowser: Boolean = false,
        val answered: Boolean = false,
        val dismissed: Boolean = false,
        /** False when a login was used once instead of saved. */
        val remembered: Boolean = true,
    ) : MessagePart {
        /** The site as a person knows it, such as `penanghotels.example`. */
        val site: String? get() = origin?.let { siteHost(it, full = kind == SecretKind.CODE) }
    }

    /**
     * The first bot's question, "What do you want me on first?", with its lettered options. The
     * server keeps the answer on it, so every device shows the same.
     */
    data class Choice(
        val question: String,
        val options: List<ChoiceOption>,
        val subtitle: String? = null,
        /** The chosen option's id, once there is one. */
        val answerId: String? = null,
    ) : MessagePart

    /** An app the bot suggests connecting. */
    data class AppConnect(
        val name: String,
        /** What the app does, when the server says. */
        val description: String? = null,
        /** The app's id in the Connect apps list, for one that is in it. The server does not say whether such an app is connected. */
        val appId: String? = null,
        val connected: Boolean = false,
    ) : MessagePart

    /** A small form a connected tool asks to have filled in while it works. */
    data class ToolQuestion(
        val source: String,
        val message: String,
        val fields: List<ToolField>,
        val status: ToolQuestionStatus,
        val expiresAt: Instant?,
    ) : MessagePart
}

/** Whether a message of yours reached the server. */
enum class Delivery { SENT, SENDING, FAILED }

/** What a message answers: the [text] of message [messageId], a passage picked in it or, when [whole], its first line. */
data class ReplyQuote(val messageId: String, val text: String, val whole: Boolean = false) {
    /** [text] as the server takes it: at most 2,000 characters, and no half of a surrogate pair at the end. */
    internal val sent: String?
        get() = if (whole) null else text.trim().take(MAX_LENGTH).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }.ifEmpty { null }

    private companion object {
        const val MAX_LENGTH = 2_000
    }
}

/** One message of a chat. */
data class ChatMessage(
    val id: String,
    /** Position in the chat; older messages have lower numbers. */
    val seq: Long,
    val role: MessageRole,
    val parts: List<MessagePart>,
    val createdAt: Instant?,
    /** The bot that wrote it, for bot messages. */
    val botId: String? = null,
    /** The person or bot named as author, when the server names one. */
    val authorName: String? = null,
    val runId: String? = null,
    val delivery: Delivery = Delivery.SENT,
    /** For a message being sent: the id the app gave it, so the server's copy can replace it. */
    val clientNonce: String? = null,
    /** For a message that could not be sent: why. */
    val sendError: String? = null,
    /** The passage this message answers. */
    val reply: ReplyQuote? = null,
    /** The message this one answers or reacts to, as the server links them. */
    val replyToMessageId: String? = null,
    /** It quotes one or more passages, so even one emoji is a message and not a reaction. */
    val hasReplyQuotes: Boolean = false,
    /** What the transcript's rules read from the raw blocks, which [parts] leave out. */
    val blocks: BlockFacts = BlockFacts(),
) {
    /** The message's text parts joined, for matching and previews. */
    val plainText: String get() = parts.filterIsInstance<MessagePart.Text>().joinToString("\n") { it.text }

    val isEmpty: Boolean get() = parts.isEmpty()

    companion object {
        /** Builds a message from the App API's message fields; [blocks] are the raw blocks. */
        fun from(
            id: String,
            seq: Long,
            role: String,
            blocks: List<JsonElement>,
            createdAt: String?,
            botId: String? = null,
            authorName: String? = null,
            runId: String? = null,
            replyToMessageId: String? = null,
            /** The passages it answers, one or several. */
            quotes: List<String?> = emptyList(),
            /** The server sent `replyQuotes` with at least one quote. */
            hasReplyQuotes: Boolean = false,
        ): ChatMessage = ChatMessage(
            id = id,
            seq = seq,
            role = MessageRole.of(role),
            parts = blocks.mapNotNull(::partOf),
            createdAt = createdAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
            botId = botId,
            authorName = authorName,
            runId = runId,
            reply = quotes.filterNot { it.isNullOrBlank() }.joinToString("\n").takeIf { it.isNotEmpty() }?.let { ReplyQuote(replyToMessageId.orEmpty(), it) },
            replyToMessageId = replyToMessageId?.takeIf { it.isNotEmpty() },
            hasReplyQuotes = hasReplyQuotes,
            blocks = BlockFacts.of(blocks),
        )

        /** One block as a part, or null for kinds the chat does not show (live progress, internals). */
        fun partOf(block: JsonElement): MessagePart? {
            val o = block as? JsonObject ?: return null
            fun str(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull
            return when (str("kind")) {
                "text" -> str("text")?.takeIf { it.isNotBlank() }?.let { MessagePart.Text(it) }
                "image" -> MessagePart.Image(str("artifactId").orEmpty(), str("name").orEmpty().ifBlank { "Image" }, str("mimeType").orEmpty())
                "file" -> MessagePart.File(
                    str("artifactId").orEmpty(),
                    str("name").orEmpty().ifBlank { "File" },
                    str("mimeType").orEmpty(),
                    (o["size"] as? JsonPrimitive)?.longOrNull,
                )
                "page" -> MessagePart.Page(str("pageId").orEmpty(), str("title").orEmpty().ifBlank { "Untitled page" }, (o["version"] as? JsonPrimitive)?.intOrNull ?: 0)
                "card" -> (o["lines"] as? JsonArray)?.mapNotNull { line ->
                    val l = line as? JsonObject ?: return@mapNotNull null
                    val k = l["k"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    k to (l["v"]?.jsonPrimitive?.contentOrNull ?: "")
                }?.takeIf { it.isNotEmpty() }?.let { MessagePart.Card(it) }
                "steps" -> stepsPart(o)
                "ask" -> secretPart(o) ?: askPart(o) ?: str("text")?.takeIf { it.isNotBlank() }?.let { MessagePart.Notice(it) }
                "tool_question" -> toolQuestionPart(o)
                    ?: (o["question"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { MessagePart.Notice(it) }
                "choice" -> choicePart(o)
                "app_connect", "curated_app_connect" -> str("name")?.takeIf { it.isNotBlank() }?.let { name ->
                    MessagePart.AppConnect(name, str("description")?.takeIf { it.isNotBlank() }, str("appId"), connected = str("status") == "connected")
                }
                "handoff", "bot_message_sent", "channel_message", "meta" ->
                    str("text")?.takeIf { it.isNotBlank() }?.let { MessagePart.Notice(it) }
                "bot_message_received" -> str("text")?.takeIf { it.isNotBlank() }?.let { text ->
                    MessagePart.Notice(str("fromBotName")?.let { "$it: $text" } ?: text)
                }
                else -> null
            }
        }

        /** Reads the blocks of an event payload, which hold the same shapes as messages. */
        fun blocksOf(payload: JsonObject): List<JsonElement> = (payload["blocks"] as? JsonArray)?.toList().orEmpty()
    }
}

/** What copying a reply takes: everything its bubble says, with the Markdown as the bot wrote it. Empty when it has no bubble. */
fun List<MessagePart>.copyText(): String = mapNotNull { part ->
    when (part) {
        is MessagePart.Text -> part.text
        is MessagePart.Notice -> part.text
        is MessagePart.Card -> part.lines.joinToString("\n") { (name, value) -> "$name: $value" }
        else -> null
    }
}.filter { it.isNotBlank() }.joinToString("\n\n")

/**
 * What the transcript's rules need from a message's raw blocks: their kinds in order, and the few
 * fields of them that decide whether the message shows, folds or counts as a reaction.
 */
data class BlockFacts(
    /** Each block's `kind`, in order, including kinds the chat does not draw. */
    val kinds: List<String> = emptyList(),
    /** For a message of exactly one text block, its text as stored. */
    val soleText: String? = null,
    /** The `intent` of each `bot_message_received` block, null where it has none. */
    val receivedIntents: List<String?> = emptyList(),
    /** A peer receipt the sender saved as unread. */
    val markUnread: Boolean = false,
    /** A received peer receipt that says files came with it. */
    val sharedFiles: Boolean = false,
    /** A text block another bot's run wrote for the person, shown in line. */
    val peerInlineText: Boolean = false,
    /** A steps block another bot's run wrote for the person, shown in line. */
    val peerInlineSteps: Boolean = false,
    /** The messages that answered this message's answered questions. */
    val answerMessageIds: List<String> = emptyList(),
) {
    fun has(kind: String): Boolean = kind in kinds

    companion object {
        fun of(blocks: List<JsonElement>): BlockFacts {
            val objects = blocks.map { it as? JsonObject }
            fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
            fun JsonObject.isTrue(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull == "true"
            val kinds = objects.map { it?.str("kind").orEmpty() }
            return BlockFacts(
                kinds = kinds,
                soleText = objects.singleOrNull()?.takeIf { it.str("kind") == "text" }?.str("text"),
                receivedIntents = objects.filter { it?.str("kind") == "bot_message_received" }.map { it?.str("intent") },
                markUnread = objects.any { it != null && it.str("kind") in PEER_RECEIPT_KINDS && it.isTrue("markUnread") },
                sharedFiles = objects.any { it?.str("kind") == "bot_message_received" && it.isTrue("hasSharedFiles") },
                peerInlineText = objects.any { it?.str("kind") == "text" && it.isTrue("peerInline") },
                peerInlineSteps = objects.any { it?.str("kind") == "steps" && it.isTrue("peerInline") },
                answerMessageIds = objects.mapNotNull { o ->
                    o?.takeIf { it.str("kind") == "ask" && it.str("status") == "answered" }?.str("answerMessageId")?.takeIf { it.isNotEmpty() }
                },
            )
        }
    }
}

internal val PEER_RECEIPT_KINDS = setOf("bot_message_sent", "bot_message_received")
