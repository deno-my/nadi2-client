package com.nadi2.client.data.calls

import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.isPeerReceipt

/** What the person, or the bot, said in one message of a call. */
data class CallWords(val messageId: String, val mine: Boolean, val text: String)

/**
 * A call the person made to a bot, as the chat keeps it: the [messages] said in it, oldest first,
 * which show as one card. A message typed meanwhile ends the card, and what is said after it is
 * another one. [key] stays the same as older messages load.
 */
data class PhoneCall(val key: String, val messages: List<ChatMessage>) {
    private val end: MessagePart.VoiceCall? get() = messages.firstNotNullOfOrNull { it.callEnd }

    /** What the bot called it as it hung up; empty when the person did. */
    val title: String get() = end?.title.orEmpty()

    /** How long it took: as the caller's device measured it, else from the first message to the last. */
    val seconds: Int
        get() {
            end?.seconds?.let { return it }
            val from = messages.first().createdAt ?: return 0
            val to = messages.last().createdAt ?: return 0
            return (to - from).inWholeSeconds.toInt().coerceAtLeast(0)
        }

    /** What was said, without the tools the bot used. */
    val words: List<CallWords> = messages.filter { !it.isPeerReceipt }.mapNotNull { message ->
        val said = message.parts.mapNotNull { part ->
            when (part) {
                is MessagePart.Text -> part.text
                is MessagePart.Notice -> part.text
                else -> null
            }
        }
        if (said.isEmpty()) null else CallWords(message.id, message.role == MessageRole.USER, said.joinToString("\n\n"))
    }

    fun holds(messageId: String): Boolean = messages.any { it.id == messageId }
}

private val ChatMessage.callEnd: MessagePart.VoiceCall? get() = if (role == MessageRole.BOT) parts.firstNotNullOfOrNull { it as? MessagePart.VoiceCall } else null

/**
 * What of a call's message shows under the call's card, as nobody can say it: a page, a file, a
 * permission that waits, a line about another bot. Null when all of it is words.
 */
val ChatMessage.besideCall: ChatMessage?
    get() {
        if (isPeerReceipt) return this
        val rest = parts.filterNot { it is MessagePart.Text || it is MessagePart.Notice || it is MessagePart.Steps || it is MessagePart.VoiceCall }
        return if (rest.isEmpty()) null else copy(parts = rest)
    }

/**
 * The calls in [messages], by the id of each message said in one. A call has the messages with its
 * id and the bot's answers to them, up to the message that ends it: what the bot does after that is
 * chat. A call that a bot made is none of these, and its messages are left as they are.
 */
fun phoneCalls(messages: List<ChatMessage>): Map<String, PhoneCall> {
    val byBot = messages.filter { it.blocks.has("call_request") }.mapNotNullTo(HashSet()) { it.callId }
    val calls = ArrayList<Pair<String, MutableList<ChatMessage>>>()
    val count = HashMap<String, Int>()
    val runs = HashSet<String>()
    var active: String? = null
    var open: MutableList<ChatMessage>? = null
    for (message in messages) {
        val end = message.callEnd
        val answers = message.role == MessageRole.BOT && message.runId != null && message.runId in runs
        val callId = message.callId ?: active.takeIf { answers } ?: end?.let { it.callId ?: message.id }
        if (callId != active) {
            active = callId
            open = null
            runs.clear()
        }
        if (callId == null || callId in byBot) continue
        message.runId?.let(runs::add)
        val said = open ?: ArrayList<ChatMessage>().also {
            val n = (count[callId] ?: 0) + 1
            count[callId] = n
            calls += (if (n == 1) "call:$callId" else "call:$callId:$n") to it
            open = it
        }
        said += message
        if (end != null) {
            active = null
            open = null
            runs.clear()
        }
    }
    return buildMap { for ((key, said) in calls) PhoneCall(key, said).let { call -> said.forEach { put(it.id, call) } } }
}
