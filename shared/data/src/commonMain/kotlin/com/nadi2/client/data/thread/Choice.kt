package com.nadi2.client.data.thread

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** One option of a [MessagePart.Choice]. */
data class ChoiceOption(val id: String, val letter: String, val label: String)

/** The `answerId` of a question the person closed without choosing. */
private const val DISMISSED_CHOICE = "_dismissed"

/** A `choice` block; null once dismissed, and plain text when its options cannot be offered as buttons. */
internal fun choicePart(o: JsonObject): MessagePart? {
    fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    val question = o.str("question") ?: return null
    val answerId = o.str("answerId")
    if (answerId == DISMISSED_CHOICE) return null
    val raw = (o["options"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.filter { it.str("label") != null }
    val options = raw.mapIndexedNotNull { index, option ->
        ChoiceOption(option.str("id") ?: return@mapIndexedNotNull null, option.str("letter") ?: ('A' + index).toString(), option.str("label")!!)
    }
    if (options.isEmpty() || options.size != raw.size) {
        return MessagePart.Notice((listOf(question) + raw.map { "- ${it.str("label")}" }).joinToString("\n"))
    }
    return MessagePart.Choice(question, options, o.str("subtitle"), answerId)
}

/**
 * The messages with each open [MessagePart.Choice] answered by the person's later message that says
 * one of its options. The App API has no route to record the choice on the question itself, so the
 * reply is what says it was answered. Other words leave it open, as the web app does.
 */
fun List<ChatMessage>.withChoiceAnswers(): List<ChatMessage> {
    if (none { m -> m.parts.any { it is MessagePart.Choice && it.answerId == null } }) return this
    return mapIndexed { index, message ->
        if (message.parts.none { it is MessagePart.Choice && it.answerId == null }) return@mapIndexed message
        val replies = drop(index + 1).filter { it.role == MessageRole.USER && it.delivery != Delivery.FAILED }.map { it.plainText.trim() }
        message.copy(
            parts = message.parts.map { part ->
                if (part is MessagePart.Choice && part.answerId == null) {
                    part.copy(answerId = replies.firstNotNullOfOrNull { said -> part.options.firstOrNull { it.label.trim().equals(said, ignoreCase = true) } }?.id)
                } else {
                    part
                }
            },
        )
    }
}
