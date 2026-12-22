package com.nadi2.client.ui

import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.RunFailure

/** One row of the open chat's list, oldest first. */
internal sealed interface ChatRowItem {
    val key: String

    data class Item(val item: ChatItem) : ChatRowItem {
        override val key get() = item.key
    }

    data class Failed(val failure: RunFailure) : ChatRowItem {
        override val key get() = "fail-${failure.runId}"
    }

    data class Live(val run: LiveRun) : ChatRowItem {
        override val key get() = "run-${run.runId}"
    }
}

/** The last of [writing] this message was sent during, or -1: it then shows among the messages. */
private fun ChatMessage.underRun(writing: List<String>): Int =
    if (sentDuring.isEmpty()) -1 else writing.indexOfLast { it in sentDuring }

/** [messages] with those sent while a reply of [writing] (run ids) is being written moved to the end. */
internal fun underReplies(messages: List<ChatMessage>, writing: List<String>): List<ChatMessage> =
    if (messages.none { it.underRun(writing) >= 0 }) messages else messages.sortedBy { it.underRun(writing) }

/**
 * The rows of the chat: the messages, then failed replies, then the replies being written. A
 * message sent while a reply is being written goes under that reply, where the person is looking;
 * above it, a long reply would hide it until the turn ends. [items] are laid out from [underReplies].
 */
internal fun chatRows(items: List<ChatItem>, failures: List<RunFailure>, writing: List<LiveRun>): List<ChatRowItem> {
    val ids = writing.map { it.runId }
    val under = HashMap<Int, MutableList<ChatRowItem>>()
    val rows = ArrayList<ChatRowItem>(items.size + failures.size + writing.size)
    items.forEachIndexed { i, item ->
        // A day and time line goes with the message after it.
        val message = (item as? ChatItem.Message ?: items.getOrNull(i + 1) as? ChatItem.Message)?.message
        val run = message?.underRun(ids) ?: -1
        (if (run < 0) rows else under.getOrPut(run) { ArrayList() }) += ChatRowItem.Item(item)
    }
    failures.mapTo(rows) { ChatRowItem.Failed(it) }
    writing.forEachIndexed { i, run ->
        rows += ChatRowItem.Live(run)
        rows += under[i].orEmpty()
    }
    return rows
}
