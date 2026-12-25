package com.nadi2.client.data.thread

import com.nadi2.client.api.app.ThreadsSubscribeEvent
import kotlin.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A helper at work whose card the server has not saved yet. [message] is its card, drawn like a
 * saved one. It shows after the messages that were there when it began, up to [afterSeq].
 */
data class LiveHelper(
    val message: ChatMessage,
    val agentId: String,
    /** The newest event that told of it. */
    val heardSeq: Long,
    val afterSeq: Long,
) {
    val card: MessagePart.Helper? get() = message.helper(agentId)

    companion object {
        /** How the server names a live helper's row in `GET /thread`. */
        private const val PREFIX = "subagent:"

        /** A helper's card that is not saved: it cannot be answered, stopped, pinned or reacted to. */
        fun isLive(messageId: String): Boolean = messageId.startsWith(PREFIX)

        /** One name for a helper while it is live and once its card is saved. An agent id alone can come again in a later turn. */
        internal fun idOf(runId: String?, agentId: String): String = "$PREFIX${runId.orEmpty()}:$agentId"

        /** A `thread.subagent` event, or null when it names no helper. */
        internal fun of(event: ThreadsSubscribeEvent, afterSeq: Long): LiveHelper? =
            of(JsonObject(event.payload + ("kind" to JsonPrimitive("subagent"))), event.runId, event.botId, event.createdAt, event.seq, afterSeq)

        internal fun of(block: JsonObject, runId: String?, botId: String?, createdAt: String?, seq: Long, afterSeq: Long): LiveHelper? {
            val card = ChatMessage.partOf(block) as? MessagePart.Helper ?: return null
            if (card.agentId.isEmpty()) return null
            val message = ChatMessage(
                id = idOf(runId, card.agentId),
                seq = afterSeq,
                role = MessageRole.BOT,
                parts = listOf(card),
                createdAt = createdAt?.let { Instant.parseOrNull(it) },
                botId = botId,
                runId = runId,
                blocks = BlockFacts.of(listOf(block)),
            )
            return LiveHelper(message, card.agentId, seq, afterSeq)
        }
    }
}

/** The card of the helper [agentId] in this message. */
fun ChatMessage.helper(agentId: String): MessagePart.Helper? = parts.firstNotNullOfOrNull { part -> (part as? MessagePart.Helper)?.takeIf { it.agentId == agentId } }

/** The name a message with one helper's card keeps when the saved card takes the live one's place; null for any other. */
val ChatMessage.helperRowId: String?
    get() = if (runId == null) null else (parts.singleOrNull() as? MessagePart.Helper)?.agentId?.takeIf { it.isNotEmpty() }?.let { LiveHelper.idOf(runId, it) }

/** These rows with [next] in its place: a helper already shown stays where it is. */
internal fun List<LiveHelper>.with(next: LiveHelper): List<LiveHelper> {
    val at = indexOfFirst { it.message.id == next.message.id }
    if (at < 0) return this + next
    val known = this[at]
    if (known.heardSeq >= next.heardSeq) return this
    // The row keeps its time, which is when the helper began.
    val placed = next.copy(message = next.message.copy(seq = known.message.seq, createdAt = known.message.createdAt), afterSeq = known.afterSeq)
    return toMutableList().also { it[at] = placed }
}

/** Without those whose card is in [saved]. */
internal fun List<LiveHelper>.without(saved: List<ChatMessage>): List<LiveHelper> =
    if (isEmpty()) this else filterNot { live -> saved.any { it.runId == live.message.runId && it.helper(live.agentId) != null } }

/** The run [runId] ended, or stopped for an answer: its helpers go no further. */
internal fun List<LiveHelper>.settled(runId: String): List<LiveHelper> =
    if (none { it.message.runId == runId && it.card?.status == HelperStatus.RUNNING }) this else map { it.copy(message = it.message.helpersStopped(runId)) }

/** This message with the helpers of [runId] that still run marked as stopped. */
internal fun ChatMessage.helpersStopped(runId: String): ChatMessage {
    if (this.runId != runId || parts.none { it is MessagePart.Helper && it.status == HelperStatus.RUNNING }) return this
    return copy(parts = parts.map { if (it is MessagePart.Helper && it.status == HelperStatus.RUNNING) it.copy(status = HelperStatus.STOPPED, body = "") else it })
}

/** [messages] with the live helpers between them, each after what was there when it began. */
internal fun withLiveHelpers(messages: List<ChatMessage>, helpers: List<LiveHelper>): List<ChatMessage> {
    if (helpers.isEmpty()) return messages
    val under = helpers.groupBy { live -> messages.indexOfLast { it.delivery == Delivery.SENT && it.seq <= live.afterSeq } }
    return buildList(messages.size + helpers.size) {
        under[-1]?.mapTo(this) { it.message }
        messages.forEachIndexed { i, message ->
            add(message)
            under[i]?.mapTo(this) { it.message }
        }
    }
}
