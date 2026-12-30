package com.nadi2.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.key
import androidx.compose.ui.semantics.role
import com.nadi2.client.data.calls.PhoneCall
import com.nadi2.client.data.calls.besideCall
import com.nadi2.client.data.calls.phoneCalls
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.PeerExchange
import com.nadi2.client.data.thread.ReactionCount
import com.nadi2.client.data.thread.helperRowId
import com.nadi2.client.data.thread.isSettled
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** One row of the transcript: a day and time line, a message, or a call. */
sealed interface ChatItem {
    val key: String

    /** Whether the message [id] shows in this row. */
    fun holds(id: String): Boolean = false

    data class Separator(override val key: String, val text: String) : ChatItem

    /** The line where the unread messages start. */
    data class Unread(override val key: String) : ChatItem

    /**
     * [showAuthor]: the first of a run of messages by one bot in a group chat, which names it.
     * [reactions]: the chips under it. [peer]: how it shows when it is a peer receipt.
     */
    data class Message(
        override val key: String,
        val message: ChatMessage,
        val showAuthor: Boolean,
        val reactions: List<ReactionCount> = emptyList(),
        val peer: PeerExchange? = null,
        /** It follows another answered permission of the same bot, so the two quiet lines sit close. */
        val tight: Boolean = false,
    ) : ChatItem {
        override fun holds(id: String) = message.id == id
    }

    /** A call the person made to the bot, with all that was said in it. What else came of it has rows of its own after this one. */
    data class Call(override val key: String, val call: PhoneCall) : ChatItem {
        override fun holds(id: String) = call.holds(id)
    }
}

/**
 * Lays the messages out as the transcript shows them, oldest first: a day and time line before
 * the first message and wherever an hour or more passed (or the day changed), and in group chats
 * the bot's name at the start of each run of its messages. The messages of a call are one row.
 */
fun chatItems(
    messages: List<ChatMessage>,
    now: Instant,
    zone: TimeZone,
    group: Boolean,
    labels: ChatTimeLabels = ChatTimeLabels(),
    /** The reaction chips under each message, by its id. */
    reactions: Map<String, List<ReactionCount>> = emptyMap(),
    /** How each peer receipt shows, by its id. */
    peerLines: Map<String, PeerExchange> = emptyMap(),
    /** The first unread message, which the "New" line goes above. */
    unreadFrom: String? = null,
): List<ChatItem> {
    val items = ArrayList<ChatItem>(messages.size + 4)
    var previous: ChatMessage? = null
    var lastTime: Instant? = null
    // A helper's row stays the same one, with what is open in it, as its saved card takes the live one's place.
    val helperRows = HashSet<String>()
    val calls = phoneCalls(messages)
    val shownCalls = HashSet<String>()
    for (whole in messages) {
        val time = whole.createdAt
        val call = calls[whole.id]
        val startsCall = call != null && shownCalls.add(call.key)
        // Of a call's message only what is not words has a row, under the call's.
        val message = if (call == null) whole else whole.besideCall
        val inCall = call != null && !startsCall
        val newDay = !inCall && time != null && (lastTime == null || time - lastTime >= SEPARATOR_GAP || !sameDay(time, lastTime, zone))
        if (newDay) items += ChatItem.Separator("sep-${whole.id}", formatDateSeparator(time!!, now, zone, labels))
        val startsUnread = !inCall && unreadFrom != null && (if (call != null) call.holds(unreadFrom) else whole.id == unreadFrom)
        if (startsUnread) items += ChatItem.Unread("unread-$unreadFrom")
        if (startsCall) items += ChatItem.Call(call.key, call)
        if (time != null) lastTime = time
        if (call != null) previous = null
        if (message == null) continue
        val showAuthor = group && message.role == MessageRole.BOT &&
            (newDay || startsUnread || previous == null || previous.role != MessageRole.BOT || previous.botId != message.botId)
        items += ChatItem.Message(
            message.helperRowId?.takeIf(helperRows::add) ?: "msg-${message.clientNonce ?: message.id}", message, showAuthor,
            reactions = reactions[message.id].orEmpty(),
            peer = peerLines[message.id],
            tight = !newDay && !startsUnread && !showAuthor && previous != null && message.isSettledApprovalOnly && previous.isSettledApprovalOnly &&
                previous.botId == message.botId && reactions[previous.id].isNullOrEmpty(),
        )
        previous = message
    }
    return items
}

private val SEPARATOR_GAP = 60.minutes

/** A bot's message that is nothing but answered permissions, each one quiet line. */
private val ChatMessage.isSettledApprovalOnly: Boolean
    get() = role == MessageRole.BOT && parts.isNotEmpty() && parts.all { it is MessagePart.Ask && it.isSettled }

private fun sameDay(a: Instant, b: Instant, zone: TimeZone): Boolean = a.toLocalDateTime(zone).date == b.toLocalDateTime(zone).date
