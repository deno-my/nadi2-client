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

    /** A bot changed the board [boardId] in the run [runId]. */
    data class Changed(val runId: String, val boardId: String, val count: Int) : ChatRowItem {
        override val key get() = "board-$runId-$boardId"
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

/**
 * These rows with the boards that were [changed]: each under what its run has said or written so far, and over the bots
 * at work where it has nothing yet. Those of a run that is not among the loaded messages are left out.
 */
internal fun List<ChatRowItem>.withBoards(changed: List<ChatRowItem.Changed>, atWork: Set<String>): List<ChatRowItem> = changed.fold(this) { rows, change ->
    val last = rows.indexOfLast { it is ChatRowItem.Changed && it.runId == change.runId || it is ChatRowItem.Live && it.run.runId == change.runId || ((it as? ChatRowItem.Item)?.item as? ChatItem.Message)?.message?.runId == change.runId }
    val at = when {
        last >= 0 -> last + 1
        change.runId in atWork -> rows.indexOfFirst { it is ChatRowItem.Working }
        else -> -1
    }
    if (at < 0) rows else rows.subList(0, at) + change + rows.subList(at, rows.size)
}
