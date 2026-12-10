package com.nadi2.client.data.thread

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
    /** Markdown text. */
    data class Text(val text: String) : MessagePart

    /** An attached image. The App API does not serve the file itself yet, so it shows as a tile. */
    data class Image(val artifactId: String, val name: String, val mimeType: String) : MessagePart

    /** An attached file. [size] in bytes, when known. */
    data class File(val artifactId: String, val name: String, val mimeType: String, val size: Long?) : MessagePart

    /** A page the bot saved. */
    data class Page(val pageId: String, val title: String) : MessagePart

    /** A small key and value table, such as a receipt. */
    data class Card(val lines: List<Pair<String, String>>) : MessagePart

    /** A line about the chat rather than a message: a question asked, a hand-off, a note from another bot. */
    data class Notice(val text: String) : MessagePart
}

/** Whether a message of yours reached the server. */
enum class Delivery { SENT, SENDING, FAILED }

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
        ): ChatMessage = ChatMessage(
            id = id,
            seq = seq,
            role = MessageRole.of(role),
            parts = blocks.mapNotNull(::partOf),
            createdAt = createdAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
            botId = botId,
            authorName = authorName,
            runId = runId,
        )

        /** One block as a part, or null for kinds the chat does not show (live progress, steps, internals). */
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
                "page" -> MessagePart.Page(str("pageId").orEmpty(), str("title").orEmpty().ifBlank { "Untitled page" })
                "card" -> (o["lines"] as? JsonArray)?.mapNotNull { line ->
                    val l = line as? JsonObject ?: return@mapNotNull null
                    val k = l["k"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    k to (l["v"]?.jsonPrimitive?.contentOrNull ?: "")
                }?.takeIf { it.isNotEmpty() }?.let { MessagePart.Card(it) }
                "ask" -> str("text")?.takeIf { it.isNotBlank() }?.let { MessagePart.Notice(it) }
                "choice" -> str("question")?.takeIf { it.isNotBlank() }?.let { question ->
                    val options = (o["options"] as? JsonArray)?.mapNotNull {
                        it.jsonObject["label"]?.jsonPrimitive?.contentOrNull
                    }.orEmpty()
                    MessagePart.Notice(if (options.isEmpty()) question else "$question\n" + options.joinToString("\n") { "- $it" })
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
