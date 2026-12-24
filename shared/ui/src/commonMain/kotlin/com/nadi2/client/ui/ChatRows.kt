package com.nadi2.client.ui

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

    /** The one row for every bot at work. Without [runs] it is the empty room kept for it. */
    data class Working(val runs: List<LiveRun>) : ChatRowItem {
        override val key get() = "working"
    }
}

/**
 * The rows of the chat: the messages, then failed replies, then the replies with something written,
 * then one row for the bots at work, which stay last whatever is sent meanwhile. A failed reply goes above the messages that waited for it,
 * as the reply itself would have. Without [atWork], as while one of them writes its reply, that last row says nothing. It is still
 * there, so that nothing in the chat moves as the bots begin and end.
 */
internal fun chatRows(items: List<ChatItem>, failures: List<RunFailure>, writing: List<LiveRun>, atWork: Boolean = true): List<ChatRowItem> {
    val rows = items.mapTo(ArrayList<ChatRowItem>(items.size + failures.size + writing.size)) { ChatRowItem.Item(it) }
    for (failure in failures) {
        val waited = rows.indexOfFirst { row -> ((row as? ChatRowItem.Item)?.item as? ChatItem.Message)?.message?.sentDuring?.contains(failure.runId) == true }
        var at = if (waited < 0) rows.size else waited
        // A day and time line, and the line over new messages, go with the message after them.
        if (waited >= 0) while (at > 0 && (rows[at - 1] as? ChatRowItem.Item)?.item.let { it != null && it !is ChatItem.Message }) at--
        rows.add(at, ChatRowItem.Failed(failure))
    }
    writing.filter { it.isWritten }.mapTo(rows) { ChatRowItem.Live(it) }
    if (rows.isNotEmpty() || writing.isNotEmpty()) rows += ChatRowItem.Working(if (atWork) writing else emptyList())
    return rows
}
