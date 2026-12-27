package com.nadi2.client.data.boards

import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** A value as plain words, as it was written. Empty where there is none. */
fun BoardItem.text(columnId: String): String = plain(values[columnId])

private fun plain(value: JsonElement?): String = when (value) {
    null, JsonNull -> ""
    is JsonPrimitive -> value.contentOrNull.orEmpty()
    is JsonArray -> value.map(::plain).filter { it.isNotEmpty() }.joinToString(", ")
    is JsonObject -> value.toString()
}

/** The choice the item has in [column]; null when it has none, or one that is not among them any more. */
fun BoardItem.choice(column: BoardColumn): BoardChoice? = text(column.id).takeIf { it.isNotBlank() }?.let(column::choice)

/** The choices the item has in [column]. One that is not in the column stands with its own words. */
fun BoardItem.choices(column: BoardColumn): List<BoardChoice> {
    val written = when (val value = values[column.id]) {
        is JsonArray -> value.map(::plain)
        null -> emptyList()
        else -> listOf(plain(value))
    }
    return written.filter { it.isNotBlank() }.map { column.choice(it) ?: BoardChoice(it, it) }
}

fun BoardItem.yes(columnId: String): Boolean = (values[columnId] as? JsonPrimitive)?.booleanOrNull == true

/** What the item is called, or null when nothing names it. */
fun BoardItem.title(board: Board): String? {
    val ids = listOfNotNull(board.nameColumn?.id, "title", "name") + board.columns.filter { it.type == ColumnType.TEXT }.map { it.id }
    val id = ids.firstOrNull { (values[it] as? JsonPrimitive)?.takeIf { v -> v.isString }?.content?.isNotBlank() == true } ?: return null
    val written = text(id).trim()
    val column = board.column(id)
    return if (column?.type == ColumnType.CHOICE) column.choice(written)?.label ?: written else written
}

/** Whether [words] are in the item: in its name, its values as they are shown, or what it is linked with. */
fun BoardItem.matches(words: String, board: Board): Boolean {
    val looked = words.trim()
    if (looked.isEmpty()) return true
    return board.columns.any { column ->
        val shown = if (column.type?.hasChoices == true) choices(column).joinToString(", ") { it.label } else if (column.type == ColumnType.YES_NO) "" else text(column.id)
        shown.contains(looked, ignoreCase = true)
    } || links.orEmpty().any { it.title.contains(looked, ignoreCase = true) } || title(board)?.contains(looked, ignoreCase = true) == true
}

private val DAY = Regex("""\d{4}-\d{2}-\d{2}""")

/**
 * The day a written date is on. A day alone, and a time that names no zone, are read as they are
 * written; a time in a zone is the day it falls on in [zone].
 */
fun dayOf(written: String?, zone: TimeZone): LocalDate? {
    val text = written?.trim().orEmpty()
    if (text.isEmpty()) return null
    if (DAY.matches(text)) return LocalDate.parseOrNull(text)
    LocalDateTime.parseOrNull(text)?.let { return it.date }
    return Instant.parseOrNull(text)?.toLocalDateTime(zone)?.date
}

/** The time of day a written date has in [zone]; null for a day alone. */
fun timeOf(written: String?, zone: TimeZone): LocalTime? {
    val text = written?.trim().orEmpty()
    if (text.isEmpty() || DAY.matches(text)) return null
    return LocalDateTime.parseOrNull(text)?.time ?: Instant.parseOrNull(text)?.toLocalDateTime(zone)?.time
}

fun BoardItem.day(column: BoardColumn, zone: TimeZone): LocalDate? = dayOf(text(column.id), zone)

/** The days an item takes on the calendar: those of its date column, or else its own start; null when it has no date. */
fun BoardItem.days(board: Board, zone: TimeZone): ClosedRange<LocalDate>? {
    val start = dayOf(startsAt, zone)
    val first = board.dateColumn?.let { day(it, zone) } ?: start ?: return null
    val last = lastDay(zone)
    // An end belongs to the start that was saved with it.
    return first..(if (last != null && start == first && last > first) last else first)
}

/** The last day of an item that has an end; one that ends at midnight does not take the day that begins then. */
private fun BoardItem.lastDay(zone: TimeZone): LocalDate? {
    val end = endsAt?.let(Instant::parseOrNull)?.toLocalDateTime(zone) ?: return null
    return if (end.time == LocalTime(0, 0)) end.date.minus(1, DateTimeUnit.DAY) else end.date
}

/** Something typed into a column, as the server takes it; null when it does not fit there. */
fun valueOf(type: ColumnType?, typed: String): JsonElement? {
    val text = typed.trim()
    if (text.isEmpty()) return JsonNull
    return when (type) {
        ColumnType.NUMBER -> numberOf(text)
        ColumnType.YES_NO -> JsonPrimitive(text.toBooleanStrictOrNull() ?: return null)
        ColumnType.DATE -> if (dayOf(text, TimeZone.UTC) != null) JsonPrimitive(text) else null
        ColumnType.CHOICES -> JsonArray(text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct().map(::JsonPrimitive))
        ColumnType.LINKED, null -> null
        else -> JsonPrimitive(text)
    }
}

private val GROUPS_BY_COMMA = Regex("""-?\d{1,3}(,\d{3})+(\.\d+)?""")
private val GROUPS_BY_DOT = Regex("""-?\d{1,3}(\.\d{3}){2,}(,\d+)?|-?\d{1,3}(\.\d{3})+,\d+""")

/** A number as people write it: `4,800`, `4 800.50` and `4800,5`. */
private fun numberOf(text: String): JsonPrimitive? {
    val tight = text.filterNot { it.isWhitespace() || it == '\u00A0' || it == '\u202F' }
    val plain = when {
        GROUPS_BY_COMMA.matches(tight) -> tight.replace(",", "")
        GROUPS_BY_DOT.matches(tight) -> tight.replace(".", "").replace(',', '.')
        else -> tight.replace(',', '.')
    }
    if (!Regex("""-?(\d+(\.\d*)?|\.\d+)""").matches(plain)) return null
    val whole = plain.toLongOrNull()
    return if (whole != null) JsonPrimitive(whole) else plain.toDoubleOrNull()?.takeIf { it.isFinite() }?.let(::JsonPrimitive)
}

/** What the numbers of a column count, from the end of its name: RM in `Amount (RM)`. */
val BoardColumn.unit: String? get() = Regex("""\(([^()]{1,4})\)\s*$""").find(name)?.groupValues?.get(1)

/** How many decimals the numbers of [items] in this column are shown with, so that they line up: the most one has, and two for a unit's parts. */
fun BoardColumn.decimals(items: List<BoardItem>): Int {
    val most = items.maxOfOrNull { it.number(id).substringAfter('.', "").length } ?: 0
    return if (most == 1 && unit != null) 2 else most.coerceAtMost(4)
}

/** The number in a column with its thousands parted and at least so many [decimals], or as it was written when it is none. */
fun BoardItem.number(columnId: String, decimals: Int = 0): String {
    val value = values[columnId] as? JsonPrimitive ?: return text(columnId)
    val written = value.longOrNull?.toString() ?: value.doubleOrNull?.let(::plainDecimal) ?: return text(columnId)
    val sign = if (written.startsWith("-")) "-" else ""
    val whole = written.removePrefix("-").substringBefore('.')
    val part = written.substringAfter('.', "").trimEnd('0').padEnd(decimals, '0').takeIf { it.isNotEmpty() }
    if (!whole.all(Char::isDigit)) return written
    return sign + whole.reversed().chunked(3).joinToString(",").reversed() + part?.let { ".$it" }.orEmpty()
}

/** A decimal without the `E` that very large and very small ones are written with, where it can be. */
private fun plainDecimal(value: Double): String {
    val text = value.toString()
    if ('E' !in text && 'e' !in text) return text
    return if (value % 1.0 == 0.0 && value > -9e15 && value < 9e15) value.toLong().toString() else text
}

/**
 * What saving [written] in the date column does to the item's place on the Space's calendar, so
 * that it shows there too: a day alone is kept as that whole day where the person is, a time as
 * that time. An end the item had moves with it. Null clears both.
 */
fun BoardItem?.calendarDates(written: String?, zone: TimeZone): CalendarDates {
    val day = dayOf(written, zone) ?: return CalendarDates(null, null, allDay = false)
    val time = timeOf(written, zone)
    val start = Instant.parseOrNull(written.orEmpty()) ?: if (time != null) LocalDateTime(day, time).toInstant(zone) else day.atStartOfDayIn(zone)
    val oldStart = this?.startsAt?.let(Instant::parseOrNull)
    val oldEnd = this?.endsAt?.let(Instant::parseOrNull)
    val end = if (oldStart == null || oldEnd == null || oldEnd < oldStart) null else {
        val from = oldStart.toLocalDateTime(zone)
        val to = oldEnd.toLocalDateTime(zone)
        // By calendar days, so an end at midnight stays at midnight when the clocks change in between.
        LocalDateTime(day.plus(from.date.daysUntil(to.date), DateTimeUnit.DAY), to.time).toInstant(zone).takeIf { it >= start }
    }
    return CalendarDates(start.toString(), end?.toString(), allDay = time == null)
}

/** An item's place on the Space's calendar, as the server takes it. */
data class CalendarDates(val startsAt: String?, val endsAt: String?, val allDay: Boolean)

private fun LocalDate.Companion.parseOrNull(text: String): LocalDate? = runCatching { parse(text) }.getOrNull()

private fun LocalDateTime.Companion.parseOrNull(text: String): LocalDateTime? = runCatching { parse(text.replace(' ', 'T')) }.getOrNull()
