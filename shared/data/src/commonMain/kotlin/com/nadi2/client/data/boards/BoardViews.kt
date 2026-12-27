package com.nadi2.client.data.boards

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

/** The ways to look at a board, in the order of its tabs. */
enum class BoardView { KANBAN, TABLE, CALENDAR, LIST }

/** The items that have one status; [choice] is null for those with none. */
data class StatusGroup(val choice: BoardChoice?, val items: List<BoardItem>)

/** The views this board can show: a Kanban needs a column with choices, a calendar one with dates. */
fun Board.viewsFor(items: List<BoardItem>): List<BoardView> = BoardView.entries.filter { view ->
    when (view) {
        BoardView.KANBAN -> statusColumn != null
        BoardView.CALENDAR -> dateColumn != null || isCalendar || items.any { it.startsAt != null }
        BoardView.TABLE, BoardView.LIST -> true
    }
}

/** The view a board opens with when none was chosen on this device: its Kanban if it has a status, else what suits the screen. */
fun Board.firstView(phone: Boolean): BoardView = when {
    hasStatus -> BoardView.KANBAN
    isCalendar -> BoardView.CALENDAR
    else -> if (phone) BoardView.LIST else BoardView.TABLE
}

/**
 * Whether the Kanban's column says how far along an item is, rather than sorts it, as an expense's
 * category does: it is called so, or the board was made to open on its Kanban.
 */
val Board.hasStatus: Boolean
    get() {
        val column = statusColumn ?: return false
        return views.firstOrNull()?.type == "board" || STATUS_WORDS.any { column.id.contains(it, ignoreCase = true) || column.name.contains(it, ignoreCase = true) }
    }

private val STATUS_WORDS = listOf("status", "stage", "progress", "peringkat", "kemajuan")

/**
 * The items under each choice of the status column, in the column's order and each group in the
 * order given. Those with no status, or one that is not a choice any more, come last, and only
 * when there are any.
 */
fun Board.byStatus(items: List<BoardItem>): List<StatusGroup> {
    val column = statusColumn ?: return emptyList()
    val groups = items.groupBy { it.choice(column)?.id }
    return column.choices.orEmpty().map { StatusGroup(it, groups[it.id].orEmpty()) } + listOfNotNull(groups[null]?.let { StatusGroup(null, it) })
}

/** The items on each day from [from] to [to], an item of several days on each of them. */
fun Board.byDay(items: List<BoardItem>, from: LocalDate, to: LocalDate, zone: TimeZone): Map<LocalDate, List<BoardItem>> {
    val days = HashMap<LocalDate, MutableList<BoardItem>>()
    for (item in items) {
        val range = item.days(this, zone) ?: continue
        var day = maxOf(range.start, from)
        while (day <= minOf(range.endInclusive, to)) {
            days.getOrPut(day) { mutableListOf() } += item
            day = day.plus(1, DateTimeUnit.DAY)
        }
    }
    return days
}

fun Board.withoutDate(items: List<BoardItem>, zone: TimeZone): List<BoardItem> = items.filter { it.days(this, zone) == null }
