package com.nadi2.client.data.thread

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.time.Instant

/**
 * A tool the bot used, [count] times in a row, and how those calls stand. A call in none of the
 * numbers is one whose result is not known, as in old replies.
 */
data class ToolStep(
    /** The tool's name as the server shows it, such as "Web search". */
    val label: String,
    val count: Int,
    val succeeded: Int = 0,
    val failed: Int = 0,
    val stopped: Int = 0,
    /** Calls still going on; always 0 in a saved reply. */
    val running: Int = 0,
)

/** How many tool calls the steps stand for. */
val List<ToolStep>.callCount: Int get() = sumOf { it.count }

/** A `steps` block, or null when it names no step. */
internal fun stepsPart(block: JsonObject): MessagePart.Steps? {
    val steps = toolSteps(block["steps"])
    if (steps.isEmpty()) return null
    return MessagePart.Steps(steps, (block["durationMs"] as? JsonPrimitive)?.longOrNull)
}

/** The steps in [list] that have a name. */
internal fun toolSteps(list: JsonElement?): List<ToolStep> = (list as? JsonArray).orEmpty().mapNotNull { value ->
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

/** A tool call of a reply being written. [failed] is null until its result is known. */
data class LiveCall(
    val label: String,
    /** The server's id of the call. Null for one the app learned of from a load, which has no ids. */
    val id: String? = null,
    val failed: Boolean? = null,
)

/** The tool calls of a reply being written, in order, with the results that have arrived. */
data class LiveCalls(
    val calls: List<LiveCall> = emptyList(),
    /** Whether each call that ended failed, by id. A result can arrive before its call does. */
    private val results: Map<String, Boolean> = emptyMap(),
    /** The ids of calls that are among [calls] without their id: a load names the calls but not which is which. */
    private val unplaced: Set<String> = emptySet(),
) {
    /** The calls as steps. Of the calls without an id, only the newest can be said to be running. */
    val steps: List<ToolStep> = calls.foldIndexed(emptyList()) { index, steps, call ->
        val running = call.failed == null && (call.id != null || index == calls.lastIndex)
        val one = ToolStep(
            call.label,
            count = 1,
            succeeded = if (call.failed == false) 1 else 0,
            failed = if (call.failed == true) 1 else 0,
            running = if (running) 1 else 0,
        )
        val last = steps.lastOrNull()
        if (last?.label != one.label) {
            steps + one
        } else {
            steps.dropLast(1) + last.copy(
                count = last.count + 1,
                succeeded = last.succeeded + one.succeeded,
                failed = last.failed + one.failed,
                running = last.running + one.running,
            )
        }
    }

    /** With a call of [toolName] (its raw name). One that goes on after waiting for an answer is announced again with the same [id]. */
    internal fun called(toolName: String, id: String?): LiveCalls {
        if (!isStep(toolName)) return this
        if (id != null && (id in unplaced || calls.any { it.id == id })) return this
        return copy(calls = calls + LiveCall(stepLabel(toolName), id, failed = id?.let { results[it] }))
    }

    /**
     * With the result of the call [id]. When that call came without its id, it is taken to be the newest one of the
     * tool without a result, unless a load has [counted] the result already.
     */
    internal fun ended(toolName: String, id: String, failed: Boolean, counted: Boolean = false): LiveCalls {
        if (id in results) return this
        val label = stepLabel(toolName)
        val exact = calls.indexOfFirst { it.id == id }
        val index = if (exact >= 0 || counted) exact else calls.indexOfLast { it.id == null && it.failed == null && it.label == label }
        return LiveCalls(
            calls.mapIndexed { i, call -> if (i == index) call.copy(failed = failed) else call },
            results + (id to failed),
            if (index >= 0 && exact < 0) unplaced + id else unplaced,
        )
    }

    /**
     * These calls after a load that found [row]. The longer list wins, since either side can be ahead. Without any
     * result in [row], as from an old server, the results known here stay as they are. Otherwise those of calls known
     * by their id stay, and the row says how the others of each step stand.
     */
    internal fun caughtUp(row: List<LiveCall>): LiveCalls {
        if (row.size < calls.size) return this
        val known = if (calls.map { it.label } == row.take(calls.size).map { it.label }) calls else emptyList()
        if (row.none { it.failed != null }) return copy(calls = known + row.drop(known.size))
        val all = ArrayList<LiveCall>(row.size)
        val lost = HashSet<String>()
        while (all.size < row.size) {
            val step = row.drop(all.size).let { rest -> rest.takeWhile { it.label == rest.first().label } }
            val here = known.drop(all.size).take(step.size)
            val told = step.mapNotNull { it.failed }.toMutableList()
            here.forEach { if (it.id != null && it.failed != null) told.remove(it.failed) }
            val news = told.isNotEmpty()
            // The open calls go last, where the newest one shows as running.
            all += step.mapIndexed { i, named ->
                val call = here.getOrNull(i)
                if (call?.id != null && (call.failed != null || !news)) return@mapIndexed call
                call?.id?.let { lost += it }
                LiveCall(named.label, failed = told.removeFirstOrNull())
            }.sortedBy { it.failed == null }
        }
        return copy(calls = all, unplaced = unplaced + lost)
    }
}

private const val ASK_USER = "ask_user"

/** Whether a call of [toolName] is a step. A question to the person shows as its own card. */
internal fun isStep(toolName: String): Boolean = toolName.isNotBlank() && toolName != ASK_USER

/** `web_search` as "Web search": the label the server gives the step in the saved reply. */
private fun stepLabel(toolName: String): String =
    toolName.replace('_', ' ').trim().lowercase().replaceFirstChar { it.uppercase() }.ifEmpty { toolName }

/**
 * A reply being written, as `GET /thread` holds it: a stand-in message that is gone once the
 * reply is saved. The chat shows it as the run's [LiveRun], never as a message.
 */
internal class LiveRow(blocks: List<JsonElement>, /** The newest event it was told of. */ val seq: Long) {
    /** Each tool call so far, with how it ended where the server says. In a step, the calls without a result are last. */
    val calls: List<LiveCall>
    val text: String
    val activity: String?
    val wait: ModelWait?

    /** As in [LiveRun]: how much of [text] came before the last tool, and whether one waits for the sentence to end. */
    val textAtStep: Int
    val stepWaits: Boolean

    init {
        val objects = blocks.mapNotNull { it as? JsonObject }
        val saved = objects.filter { it.text("kind") == "steps" }.flatMap { stepsPart(it)?.steps.orEmpty() }
        val progress = objects.filter { it.text("kind") == "progress" }
        // Tools called in the middle of a sentence wait here until it ends.
        val waiting = progress.flatMap { (it["pendingToolNames"] as? JsonArray).orEmpty() }.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        calls = saved.flatMap { step ->
            List(step.count) { i ->
                LiveCall(
                    step.label,
                    failed = when {
                        i < step.succeeded -> false
                        i < step.succeeded + step.failed -> true
                        else -> null
                    },
                )
            }
        } + waiting.filter(::isStep).map { LiveCall(stepLabel(it)) }
        val (doing, writing) = objects.filter { it.text("kind") == "text" || it.text("kind") == "progress" }
            .partition { (it["activity"] as? JsonPrimitive)?.contentOrNull == "true" }
        text = writing.joinToString("") { it.text("text").orEmpty() }
        // The text it is at is the newest block, or the one under what it says it is doing.
        val newest = objects.lastOrNull { it !in doing }?.takeIf { it.text("kind") == "progress" }
        textAtStep = text.length - newest?.text("text").orEmpty().length
        stepWaits = (newest?.get("pendingToolNames") as? JsonArray).orEmpty().isNotEmpty()
        activity = doing.lastOrNull()?.text("text")?.takeIf { it.isNotBlank() }
        wait = doing.lastOrNull()?.takeIf { activity != null }?.let(::modelWait)
    }

    companion object {
        private const val PREFIX = "progress:"

        fun isLive(messageId: String): Boolean = messageId.startsWith(PREFIX)

        fun idOf(runId: String): String = PREFIX + runId
    }
}

/** The last time a server can name, in milliseconds, as in the web app. */
private const val LAST_MOMENT = 8_640_000_000_000_000

/** Why a model request waits, as [told] of in a `thread.progress` payload or a live row's block; null for any other activity. */
internal fun modelWait(told: JsonObject): ModelWait? {
    val until = (told["quotaRetryAt"] as? JsonPrimitive)?.longOrNull?.takeIf { it in 1..LAST_MOMENT }
    return when {
        until != null -> ModelWait.Quota(Instant.fromEpochMilliseconds(until))
        told.text("modelRetry") == "true" -> ModelWait.Retry
        else -> null
    }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
