package com.nadi2.client.data.thread

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** One option of a [MessagePart.Choice]. */
data class ChoiceOption(val id: String, val letter: String, val label: String)

/** The `answerId` of a question the person closed without choosing. */
internal const val DISMISSED_CHOICE = "_dismissed"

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
