package com.nadi2.client.ui

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * The time on the right of a chat row, the one date rule for the whole app:
 * - today: the time, `16:40` (24-hour);
 * - yesterday: `Yesterday`;
 * - 2 to 6 days ago: the weekday in full, `Monday`;
 * - older: the date, `30 Nov`, with the year added when it is not this year, `30 Dec 2025`.
 *
 * Days are calendar days in [zone], not 24-hour spans. A time later than [now] (clock skew) shows
 * as the time when it is still today and as the date otherwise.
 */
fun formatChatTime(time: Instant, now: Instant, zone: TimeZone): String {
    val local = time.toLocalDateTime(zone)
    val today = now.toLocalDateTime(zone).date
    val date = local.date
    val daysAgo = date.daysUntil(today)
    return when {
        daysAgo == 0 -> "${pad(local.hour)}:${pad(local.minute)}"
        daysAgo == 1 -> "Yesterday"
        daysAgo in 2..6 -> weekday(date.dayOfWeek)
        date.year == today.year -> "${date.day} ${month(date.month)}"
        else -> "${date.day} ${month(date.month)} ${date.year}"
    }
}

private fun pad(n: Int) = n.toString().padStart(2, '0')

private fun weekday(day: DayOfWeek) = when (day) {
    DayOfWeek.MONDAY -> "Monday"
    DayOfWeek.TUESDAY -> "Tuesday"
    DayOfWeek.WEDNESDAY -> "Wednesday"
    DayOfWeek.THURSDAY -> "Thursday"
    DayOfWeek.FRIDAY -> "Friday"
    DayOfWeek.SATURDAY -> "Saturday"
    DayOfWeek.SUNDAY -> "Sunday"
}

private fun month(m: Month) = when (m) {
    Month.JANUARY -> "Jan"
    Month.FEBRUARY -> "Feb"
    Month.MARCH -> "Mar"
    Month.APRIL -> "Apr"
    Month.MAY -> "May"
    Month.JUNE -> "Jun"
    Month.JULY -> "Jul"
    Month.AUGUST -> "Aug"
    Month.SEPTEMBER -> "Sep"
    Month.OCTOBER -> "Oct"
    Month.NOVEMBER -> "Nov"
    Month.DECEMBER -> "Dec"
}
