package com.nadi2.client.data.thread

import com.nadi2.client.api.app.ThreadsSubscribeEvent
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** How a message of yours sent to the run [runId] while it was at work fared, as the chat's events tell it. */
internal data class MessageWait(
    val runId: String,
    /** The bot took it. */
    val taken: Boolean,
    /** The run ended. */
    val ended: Boolean,
    /** The last message the bot wrote before it took this one. */
    val belowId: String?,
) {
    companion object {
        /** Reads [events], oldest first. Null when they do not go back to [message]. */
        fun of(message: ChatMessage, events: List<ThreadsSubscribeEvent>): MessageWait? {
            val runId = message.runId ?: return null
            val sent = events.sent(message)
            if (sent < 0) return null
            var belowId: String? = null
            for (event in events.subList(sent + 1, events.size)) {
                if (event.runId != runId) continue
                when (event.type) {
                    "thread.message.created" -> if (event.text("role") == "bot") belowId = event.text("messageId")
                    "run.steering.claimed" -> if (((event.payload["nextMessageSeq"] as? JsonPrimitive)?.longOrNull ?: 0) > message.seq) {
                        return MessageWait(runId, taken = true, ended = false, belowId)
                    }
                    "run.completed", "run.cancelled", "run.failed" -> return MessageWait(runId, taken = false, ended = true, belowId)
                }
            }
            return MessageWait(runId, taken = false, ended = false, belowId)
        }

        /** Whether [events] show that the run [message] went to had started before it was sent. */
        fun sentAtWork(message: ChatMessage, events: List<ThreadsSubscribeEvent>): Boolean =
            events.take(events.sent(message).coerceAtLeast(0)).any { it.type == "run.started" && it.runId != null && it.runId == message.runId }

        private fun List<ThreadsSubscribeEvent>.sent(message: ChatMessage): Int =
            indexOfFirst { it.type == "thread.message.created" && it.text("messageId") == message.id }

        private fun ThreadsSubscribeEvent.text(key: String): String? = (payload[key] as? JsonPrimitive)?.contentOrNull
    }
}
