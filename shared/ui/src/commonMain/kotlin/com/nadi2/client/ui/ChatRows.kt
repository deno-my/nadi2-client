package com.nadi2.client.ui

import com.nadi2.client.data.thread.BotAtWork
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

    /** The one row for all [bots] at work, a line each in a group. Without any it is the empty room kept for them. */
    data class Working(val bots: List<BotAtWork>) : ChatRowItem {
        override val key get() = "working"
    }
}

/**
 * The rows of the chat: the messages, then failed replies, then the replies with something written,
 * then one row for the bots [atWork], which stay last whatever is sent meanwhile. With none of them,
 * as while the only one writes its reply, that last row says nothing. It is still there, so that
 * nothing in the chat moves as a bot begins and ends.
 */
internal fun chatRows(items: List<ChatItem>, failures: List<RunFailure>, writing: List<LiveRun>, atWork: List<BotAtWork> = emptyList()): List<ChatRowItem> {
    val rows = items.mapTo(ArrayList<ChatRowItem>(items.size + failures.size + writing.size)) { ChatRowItem.Item(it) }
    failures.mapTo(rows) { ChatRowItem.Failed(it) }
    writing.filter { it.isWritten }.mapTo(rows) { ChatRowItem.Live(it) }
    if (rows.isNotEmpty() || writing.isNotEmpty()) rows += ChatRowItem.Working(atWork)
    return rows
}
