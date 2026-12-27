package com.nadi2.client.desktop.fake

import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** What two bots said to each other, a page at a time, as `GET /thread/peer-messages` answers it. */
object FakePeers {
    private const val PAGE = 50
    private val RECEIPTS = setOf("bot_message_sent", "bot_message_received")

    /** The page of what [thread] (a chat's messages, as JSON) says between its bot and [peer] that ends before [before]. */
    fun page(thread: String, peer: String?, before: Long?): String {
        val all = exchange(thread, peer)
        val below = all.filter { before == null || it.seq < before }
        val page = below.takeLast(PAGE)
        val older = page.firstOrNull()?.seq?.takeIf { page.size < below.size }
        return """{"messages":${JsonArray(page)},"peerBotName":${page.lastOrNull()?.get("peerBotName") ?: "null"},"olderCursor":$older}"""
    }

    private val JsonObject.seq: Long get() = getValue("seq").jsonPrimitive.long

    private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull

    /** The receipts of [peer], and what the bot wrote in the runs it asked for. */
    private fun exchange(thread: String, peer: String?): List<JsonObject> {
        val asked = mutableMapOf<String, String>()
        return Json.parseToJsonElement(thread).jsonObject.getValue("messages").jsonArray.map { it.jsonObject }.flatMap { message ->
            val blocks = message.getValue("blocks").jsonArray.map { it.jsonObject }
            fun entry(sent: Boolean, name: String?, text: String?, shown: List<JsonObject>) = buildJsonObject {
                put("messageId", message.text("id"))
                put("seq", message.seq)
                put("direction", if (sent) "sent" else "received")
                put("peerBotId", peer)
                put("peerBotName", name)
                put("text", text)
                put("blocks", JsonArray(shown))
                put("createdAt", message.text("createdAt"))
            }
            val run = message.text("runId")
            val receipts = blocks.filter { it.text("kind") in RECEIPTS }
            val said = receipts.filter { (it.text("toBotId") ?: it.text("fromBotId")) == peer }.map { receipt ->
                val sent = receipt.text("kind") == "bot_message_sent"
                if (run != null && receipt.text("intent") in setOf("request", "question")) asked[run] = receipt.text("fromBotName").orEmpty()
                entry(sent, receipt.text(if (sent) "toBotName" else "fromBotName"), receipt.text("text"), if (sent) emptyList() else blocks.filter { it.text("kind") in setOf("file", "image") })
            }
            val shown = blocks.filter { it.text("kind") != "steps" }
            if (receipts.isNotEmpty() || message.text("role") != "bot" || run !in asked || shown.isEmpty()) said
            else listOf(entry(true, asked[run], shown.filter { it.text("kind") == "text" }.joinToString("\n") { it.text("text").orEmpty() }, shown))
        }
    }

    /** A chat in which its bot and [peer], called [name], have talked for long. */
    fun long(peer: String, name: String): String {
        val turns = listOf(
            "Did last night's copy finish?", "Yes, at 2:14. It took nine minutes and nothing was left out.",
            "How much room is there now?", "38% is free. At this pace it lasts until the end of March.",
            "Please check the photos folder too.", "Checked. 1,204 new pictures, and each one opens.",
            "Is anything there twice?", "Forty of them, from two phones. I left them alone until someone decides.",
        )
        val now = Clock.System.now()
        return (1..160).joinToString(",", """{"threadId":"t","olderCursor":null,"messages":[""", "]}") { seq ->
            val sent = seq % 2 == 1
            val text = JsonPrimitive("${turns[(seq - 1) % turns.size]} (${(seq + 1) / 2})")
            val block = if (sent) """{"kind":"bot_message_sent","toBotId":"$peer","toBotName":"$name","text":$text}""" else """{"kind":"bot_message_received","fromBotId":"$peer","fromBotName":"$name","text":$text,"intent":"result"}"""
            """{"id":"long-$seq","threadId":"t","seq":$seq,"role":"${if (sent) "bot" else "user"}","runId":"long-run-$seq","createdAt":"${now - (200 - seq).minutes}","blocks":[$block]}"""
        }
    }
}
