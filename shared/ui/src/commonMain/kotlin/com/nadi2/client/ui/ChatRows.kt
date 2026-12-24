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

    /** The one row for every bot at work. */
    data class Working(val runs: List<LiveRun>) : ChatRowItem {
        override val key get() = "working"
    }
}

/**
 * The rows of the chat: the messages, then failed replies, then the replies with something written,
 * then one row for the bots at work, which stay last whatever is sent meanwhile. A failed reply goes above the messages that waited for it,
 * as the reply itself would have.
 */
internal fun chatRows(items: List<ChatItem>, failures: List<RunFailure>, writing: List<LiveRun>): List<ChatRowItem> {
    val rows = items.mapTo(ArrayList<ChatRowItem>(items.size + failures.size + writing.size)) { ChatRowItem.Item(it) }
    for (failure in failures) {
        val waited = rows.indexOfFirst { row -> ((row as? ChatRowItem.Item)?.item as? ChatItem.Message)?.message?.sentDuring?.contains(failure.runId) == true }
        // A day and time line goes with the message after it.
        val separated = waited > 0 && (rows[waited - 1] as? ChatRowItem.Item)?.item is ChatItem.Separator
        rows.add(if (waited < 0) rows.size else if (separated) waited - 1 else waited, ChatRowItem.Failed(failure))
    }
    writing.filter { it.isWritten }.mapTo(rows) { ChatRowItem.Live(it) }
    if (writing.isNotEmpty()) rows += ChatRowItem.Working(writing)
    return rows
}
