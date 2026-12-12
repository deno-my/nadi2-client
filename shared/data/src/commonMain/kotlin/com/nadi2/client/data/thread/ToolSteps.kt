package com.nadi2.client.data.thread

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * A tool the bot used, [count] times in a row. How the calls ended is taken from the saved reply,
 * so while a reply is being written (and in old ones) [succeeded], [failed] and [stopped] are all 0.
 */
data class ToolStep(
    /** The tool's name as the server shows it, such as "Web search". */
    val label: String,
    val count: Int,
    val succeeded: Int = 0,
    val failed: Int = 0,
    val stopped: Int = 0,
)

/** How many tool calls the steps stand for. */
val List<ToolStep>.callCount: Int get() = sumOf { it.count }

/** A `steps` block, or null when it names no step. */
internal fun stepsPart(block: JsonObject): MessagePart.Steps? {
    val steps = (block["steps"] as? JsonArray).orEmpty().mapNotNull { value ->
        val step = value as? JsonObject ?: return@mapNotNull null
        val label = step.text("label")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val outcomes = step["outcomes"] as? JsonObject
        fun outcome(key: String) = (outcomes?.get(key) as? JsonPrimitive)?.intOrNull ?: 0
        ToolStep(
            label,
            count = ((step["count"] as? JsonPrimitive)?.intOrNull ?: 1).coerceAtLeast(1),
            succeeded = outcome("succeeded"),
            failed = outcome("failed"),
            stopped = outcome("stopped"),
        )
    }
    if (steps.isEmpty()) return null
    return MessagePart.Steps(steps, (block["durationMs"] as? JsonPrimitive)?.longOrNull)
}

/** The steps with one more call of [toolName] (its raw name), joined to the last step when it is the same tool. */
internal fun List<ToolStep>.plusCall(toolName: String): List<ToolStep> {
    // A question to the person shows as its own card.
    if (toolName.isBlank() || toolName == ASK_USER) return this
    val label = stepLabel(toolName)
    val last = lastOrNull()
    return if (last?.label == label) dropLast(1) + last.copy(count = last.count + 1) else this + ToolStep(label, 1)
}

private const val ASK_USER = "ask_user"

/** `web_search` as "Web search": the label the server gives the step in the saved reply. */
private fun stepLabel(toolName: String): String =
    toolName.replace('_', ' ').trim().lowercase().replaceFirstChar { it.uppercase() }.ifEmpty { toolName }

/**
 * A reply being written, as `GET /thread` holds it: a stand-in message that is gone once the
 * reply is saved. The chat shows it as the run's [LiveRun], never as a message.
 */
internal class LiveRow(blocks: List<JsonElement>) {
    val steps: List<ToolStep>
    val text: String
    val activity: String?

    init {
        val objects = blocks.mapNotNull { it as? JsonObject }
        val saved = objects.filter { it.text("kind") == "steps" }.flatMap { stepsPart(it)?.steps.orEmpty() }
        val progress = objects.filter { it.text("kind") == "progress" }
        // Tools called in the middle of a sentence wait here until it ends.
        val waiting = progress.flatMap { (it["pendingToolNames"] as? JsonArray).orEmpty() }.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        steps = waiting.fold(saved) { all, name -> all.plusCall(name) }
        val (doing, writing) = objects.filter { it.text("kind") == "text" || it.text("kind") == "progress" }
            .partition { (it["activity"] as? JsonPrimitive)?.contentOrNull == "true" }
        text = writing.joinToString("") { it.text("text").orEmpty() }
        activity = doing.lastOrNull()?.text("text")?.takeIf { it.isNotBlank() }
    }

    companion object {
        private const val PREFIX = "progress:"

        fun isLive(messageId: String): Boolean = messageId.startsWith(PREFIX)

        fun idOf(runId: String): String = PREFIX + runId
    }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
