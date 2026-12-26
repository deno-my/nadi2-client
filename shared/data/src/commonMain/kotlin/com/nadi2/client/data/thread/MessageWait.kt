package com.nadi2.client.data.thread

import com.nadi2.client.api.app.ThreadsSubscribeEvent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** The runs a message of a person's went to, by how each stood when the server got it. */
internal data class SentTo(
    /** Already at work, so it waits until they take it. */
    val during: Set<String>,
    /** They have it from the start: it started them, or answers what they asked. */
    val readBy: Set<String>,
)

/**
 * The runs the chat's events have told of. The server saves a message and the run it starts in one
 * step, and tells of the message first. So a run heard of before a message was there already, and any
 * other the message names was started by it. The times do not say: a run's is a little before its message's.
 */
internal class RunsHeard {
    enum class Stand { AT_WORK, ASKS, HANDED_OVER }

    private class Heard(var since: Long, var stand: Stand, var at: Long)

    private val runs = HashMap<String, Heard>()

    fun asks(runId: String): Boolean = runs[runId]?.stand == Stand.ASKS

    /** A load says how [runId] stood at the event [seq]. */
    fun told(runId: String, seq: Long, stand: Stand = Stand.AT_WORK) {
        val run = runs.getOrPut(runId) { Heard(seq, stand, seq) }
        if (seq > run.at) run.stand(stand, seq)
    }

    fun hear(event: ThreadsSubscribeEvent) {
        for (id in (event.runsSentTo + event.runId).filterNotNull()) {
            val run = runs.getOrPut(id) { Heard(event.seq, Stand.AT_WORK, event.seq) }
            run.since = minOf(run.since, event.seq)
            when (event.type) {
                "run.started" -> run.stand(Stand.AT_WORK, event.seq)
                "run.waiting_input" -> run.stand(Stand.ASKS, event.seq)
                "computer.takeover.requested" -> run.stand(Stand.HANDED_OVER, event.seq)
                // The answer sets it going again.
                "thread.message.created" -> if (event.text("role") == "user" && run.stand == Stand.ASKS) run.stand(Stand.AT_WORK, event.seq)
            }
        }
    }

    /** Where the message that [event] tells of went. Ask before [hear] is given the event. */
    fun sentTo(event: ThreadsSubscribeEvent): SentTo {
        val (during, readBy) = event.runsSentTo.partition { id -> runs[id]?.let { it.since < event.seq && it.stand == Stand.AT_WORK } == true }
        return SentTo(during.toSet(), readBy.toSet())
    }

    private fun Heard.stand(next: Stand, seq: Long) {
        stand = next
        at = maxOf(at, seq)
    }
}

/** How a message of yours fared with the runs it went to, as the chat's events tell it. */
internal data class MessageWait(
    /** At work when it was sent, and they have not taken it. */
    val during: Set<String>,
    /** Started by it, answered by it, or they took it since. */
    val readBy: Set<String>,
    /** One of those at work took it. */
    val taken: Boolean,
    /** Those of them that ended. */
    val ended: Set<String>,
    /** The last message a bot wrote before it took this one. */
    val belowId: String?,
) {
    companion object {
        /** Reads [events], oldest first; [earlier] are runs known to be older than [message]. Null when the events do not go back to it. */
        fun of(message: ChatMessage, events: List<ThreadsSubscribeEvent>, earlier: Set<String>): MessageWait? {
            val sent = events.indexOfFirst { it.type == "thread.message.created" && it.text("messageId") == message.id }
            if (sent < 0) return null
            val heard = RunsHeard()
            earlier.forEach { heard.told(it, -1) }
            events.take(sent).forEach(heard::hear)
            val to = heard.sentTo(events[sent])
            var wait = MessageWait(to.during, to.readBy, taken = false, emptySet(), belowId = null)
            var answered = false
            for (event in events.drop(sent + 1)) {
                val run = event.runId ?: continue
                when (event.type) {
                    "thread.message.created" -> if (event.text("role") == "bot") {
                        if (run in wait.readBy) answered = true else if (run in wait.during && !answered) wait = wait.copy(belowId = event.text("messageId"))
                    }
                    "run.steering.claimed" -> if (run in wait.during && ((event.payload["nextMessageSeq"] as? JsonPrimitive)?.longOrNull ?: 0) > message.seq) {
                        wait = wait.copy(during = wait.during - run, readBy = wait.readBy + run, taken = true)
                    }
                    "run.completed", "run.cancelled", "run.failed" -> wait = wait.copy(ended = wait.ended + run)
                }
            }
            return wait
        }
    }
}

/** The runs a person's message went to. The server lists them when it started them or they are a group's; else it names the one. */
private val ThreadsSubscribeEvent.runsSentTo: List<String>
    get() = when {
        type != "thread.message.created" || text("role") != "user" -> emptyList()
        else -> (payload["runIds"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: listOfNotNull(runId)
    }

private fun ThreadsSubscribeEvent.text(key: String): String? = (payload[key] as? JsonPrimitive)?.contentOrNull
