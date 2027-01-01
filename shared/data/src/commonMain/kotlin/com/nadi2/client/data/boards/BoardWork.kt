package com.nadi2.client.data.boards

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * A call with which a bot changes the items of one board, on the server's clock. The server says when a call
 * ended and how long it took, but not which board or items it changed: those are the ones last changed meanwhile.
 */
data class BoardCall(
    val id: String,
    val runId: String,
    val botId: String?,
    val from: Instant,
    /** When it ended; null while it goes on. */
    val until: Instant? = null,
) {
    /** What happened [at] this moment can be the work of this call. */
    fun covers(at: String?): Boolean {
        val end = until ?: return false
        val moment = at?.let(Instant::parseOrNull) ?: return false
        return moment >= from - SLACK && moment <= end + SLACK
    }

    companion object {
        /** The server writes the item, the call's end and how long it took one after the other. */
        private val SLACK = 250.milliseconds

        /** The tools that change items: those of a board, and those of the Space's calendar. */
        private val TOOLS = setOf("save_collection", "workspace_calendar")

        fun isOne(tool: String): Boolean = tool in TOOLS

        /** The most items the server changes in one call. */
        internal const val MOST_ITEMS = 50
    }
}

/** What the run [runId] changed on a board, as far as the app could tell. */
data class BoardChange(val runId: String, val boardId: String, val itemIds: Set<String>)

/** These and [more], with what one run changed on one board as one. The last changed board of a run comes last. */
fun List<BoardChange>.with(more: List<BoardChange>): List<BoardChange> = more.fold(this) { all, next ->
    val before = all.firstOrNull { it.runId == next.runId && it.boardId == next.boardId }
    all - listOfNotNull(before).toSet() + next.copy(itemIds = before?.itemIds.orEmpty() + next.itemIds)
}

/** The items of a board that [calls] changed, the last changed first. What the person saved here is not among them. */
fun BoardsState.changedBy(calls: List<BoardCall>, boardId: String): List<BoardItem> =
    if (calls.isEmpty()) emptyList() else items[boardId]?.takeIf { it.loaded }?.items.orEmpty().changedBy(calls, this).sortedByDescending { it.updatedAt?.let(Instant::parseOrNull) }

internal fun List<BoardItem>.changedBy(calls: List<BoardCall>, state: BoardsState) = filter { item -> !state.savedHere(item) && calls.any { it.covers(item.updatedAt) } }

/**
 * The items of a board that a bot added in one of the [runs] it is still at. The server names the bot of a new
 * item only, so an item that was there before is never among them, whoever changes it.
 */
fun BoardsState.addedIn(runs: Set<String>, calls: List<BoardCall>, boardId: String): Set<String> {
    val now = calls.filter { it.runId in runs && it.botId != null }
    if (now.isEmpty()) return emptySet()
    return items[boardId]?.takeIf { it.loaded }?.items.orEmpty().filter { item -> now.any { it.botId == item.createdByBotId && it.covers(item.createdAt) } }.map { it.id }.toSet()
}
