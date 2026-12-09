package com.nadi2.client.ui

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * The time on the right of a chat row: `16:40` today, `Yesterday`, a weekday name such as `Mon`
 * within the last week, `3 Dec` this year, and `3 Dec 2025` before that.
 */
fun formatChatTime(time: Instant, now: Instant, zone: TimeZone): String {
    val local = time.toLocalDateTime(zone)
    val today = now.toLocalDateTime(zone).date
    val date = local.date
    return when {
        date == today -> "${pad(local.hour)}:${pad(local.minute)}"
        date == today.minus(1, DateTimeUnit.DAY) -> "Yesterday"
        date > today.minus(7, DateTimeUnit.DAY) && date < today -> weekday(date.dayOfWeek)
        date.year == today.year -> "${date.day} ${month(date.month)}"
        else -> "${date.day} ${month(date.month)} ${date.year}"
    }
}

private fun pad(n: Int) = n.toString().padStart(2, '0')

private fun weekday(day: DayOfWeek) = when (day) {
    DayOfWeek.MONDAY -> "Mon"
    DayOfWeek.TUESDAY -> "Tue"
    DayOfWeek.WEDNESDAY -> "Wed"
    DayOfWeek.THURSDAY -> "Thu"
    DayOfWeek.FRIDAY -> "Fri"
    DayOfWeek.SATURDAY -> "Sat"
    DayOfWeek.SUNDAY -> "Sun"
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
