package com.nadi2.client.ui

import com.nadi2.client.data.thread.BotAtWork
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.RunFailure

/** One row of the open chat's list, oldest first. */
internal sealed interface ChatRowItem {
    val key: String

    /** The last of a run of messages by one sender in a group, which has the sender's photo beside it. */
    val photo: Boolean get() = false

    /** It goes on with the run of the row right above it, so the two sit close. */
    val joined: Boolean get() = false

    data class Item(val item: ChatItem, override val photo: Boolean = false, override val joined: Boolean = false) : ChatRowItem {
        override val key get() = item.key
    }

    data class Failed(val failure: RunFailure) : ChatRowItem {
        override val key get() = "fail-${failure.runId}"
    }

    /** [showAuthor] as in [ChatItem.Message]. */
    data class Live(val run: LiveRun, val showAuthor: Boolean = false, override val photo: Boolean = false, override val joined: Boolean = false) : ChatRowItem {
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
 * nothing in the chat moves as a bot begins and ends. In a [group] each row knows its place in its sender's run.
 */
internal fun chatRows(items: List<ChatItem>, failures: List<RunFailure>, writing: List<LiveRun>, atWork: List<BotAtWork> = emptyList(), group: Boolean = false): List<ChatRowItem> {
    val rows = items.mapTo(ArrayList<ChatRowItem>(items.size + failures.size + writing.size)) { ChatRowItem.Item(it) }
    failures.mapTo(rows) { ChatRowItem.Failed(it) }
    writing.filter { it.isWritten }.mapTo(rows) { ChatRowItem.Live(it) }
    if (group) rows.placeRuns()
    if (rows.isNotEmpty() || writing.isNotEmpty()) rows += ChatRowItem.Working(atWork)
    return rows
}

/**
 * Marks the last message of each run, and names the replies being written as they will be once saved.
 * Any row that is no message of the sender ends the run. A message that draws nothing of its own, as
 * most receipts of what two bots said, is passed over: it has no photo, and the run goes on after it.
 */
private fun MutableList<ChatRowItem>.placeRuns() {
    var sender: String? = null
    var last = -1
    fun goesOn(at: Int, by: String?): Boolean {
        val same = by != null && by == sender
        if (!same && last >= 0) this[last] = when (val row = this[last]) {
            is ChatRowItem.Item -> row.copy(photo = true)
            is ChatRowItem.Live -> row.copy(photo = true)
            else -> row
        }
        last = if (by == null) -1 else at
        sender = by
        return same
    }
    for (i in indices) {
        val above = last
        when (val row = this[i]) {
            is ChatRowItem.Live -> {
                val same = goesOn(i, senderOfBot(row.run.botId))
                this[i] = row.copy(showAuthor = !same, joined = same && above == i - 1 && !hasReactions(above))
            }
            is ChatRowItem.Item -> {
                val item = row.item as? ChatItem.Message
                if (item != null && item.message.isEmpty) continue
                val same = goesOn(i, item?.sender)
                // What a message answers is over it, and the reactions to one are under it: those keep their room.
                this[i] = row.copy(joined = same && above == i - 1 && !hasReactions(above) && !(item?.ofAnother == true && item.message.reply != null))
            }
            else -> goesOn(i, null)
        }
    }
    goesOn(size, null)
}

private fun List<ChatRowItem>.hasReactions(at: Int): Boolean = ((this[at] as? ChatRowItem.Item)?.item as? ChatItem.Message)?.reactions?.isNotEmpty() == true
