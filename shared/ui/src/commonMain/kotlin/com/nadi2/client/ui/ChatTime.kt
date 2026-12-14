package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_months
import com.nadi2.client.ui.resources.chat_today
import com.nadi2.client.ui.resources.chat_weekdays
import com.nadi2.client.ui.resources.chat_weekdays_short
import com.nadi2.client.ui.resources.chat_yesterday
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * The words the chat times use, in the app's language. [weekdays] run Monday to Sunday and
 * [months] January to December. The defaults are English; screens take [chatTimeLabels].
 */
data class ChatTimeLabels(
    val today: String = "Today",
    val yesterday: String = "Yesterday",
    val weekdays: List<String> = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"),
    val months: List<String> = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
    val weekdaysShort: List<String> = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
) {
    internal fun weekdayShort(day: DayOfWeek) = weekdaysShort.getOrNull(day.isoDayNumber - 1) ?: ENGLISH.weekdaysShort[day.isoDayNumber - 1]

    internal fun weekday(day: DayOfWeek) = weekdays.getOrNull(day.isoDayNumber - 1) ?: ENGLISH.weekdays[day.isoDayNumber - 1]

    internal fun month(m: Month) = months.getOrNull(m.ordinal) ?: ENGLISH.months[m.ordinal]

    private companion object {
        val ENGLISH = ChatTimeLabels()
    }
}

/**
 * [ChatTimeLabels] from the string resources, in the app's language. On the web the arrays load
 * after the first frame, so a short list falls back to English until they arrive.
 */
@Composable
fun chatTimeLabels(): ChatTimeLabels {
    val today = stringResource(Res.string.chat_today)
    val yesterday = stringResource(Res.string.chat_yesterday)
    val weekdays = stringArrayResource(Res.array.chat_weekdays)
    val months = stringArrayResource(Res.array.chat_months)
    val weekdaysShort = stringArrayResource(Res.array.chat_weekdays_short)
    return remember(today, yesterday, weekdays, months, weekdaysShort) { ChatTimeLabels(today, yesterday, weekdays, months, weekdaysShort) }
}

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
fun formatChatTime(time: Instant, now: Instant, zone: TimeZone, labels: ChatTimeLabels = ChatTimeLabels()): String {
    val local = time.toLocalDateTime(zone)
    val today = now.toLocalDateTime(zone).date
    val date = local.date
    val daysAgo = date.daysUntil(today)
    return when {
        daysAgo == 0 -> "${pad(local.hour)}:${pad(local.minute)}"
        daysAgo == 1 -> labels.yesterday
        daysAgo in 2..6 -> labels.weekday(date.dayOfWeek)
        date.year == today.year -> "${date.day} ${labels.month(date.month)}"
        else -> "${date.day} ${labels.month(date.month)} ${date.year}"
    }
}

/**
 * The line above a run of messages in a chat: the day and the time, such as `Today 10:02`,
 * `Yesterday 18:20`, `Monday 09:41`, `30 Nov 09:41`, or `30 Dec 2025 09:41` in another year.
 */
fun formatDateSeparator(time: Instant, now: Instant, zone: TimeZone, labels: ChatTimeLabels = ChatTimeLabels()): String {
    val local = time.toLocalDateTime(zone)
    val today = now.toLocalDateTime(zone).date
    val date = local.date
    val clock = "${pad(local.hour)}:${pad(local.minute)}"
    val day = when (date.daysUntil(today)) {
        0 -> labels.today
        1 -> labels.yesterday
        in 2..6 -> labels.weekday(date.dayOfWeek)
        else -> if (date.year == today.year) "${date.day} ${labels.month(date.month)}" else "${date.day} ${labels.month(date.month)} ${date.year}"
    }
    return "$day $clock"
}

/**
 * When a snoozed chat comes back: `10:41` today, `Sat 9:00` within a week, else `30 Nov 9:00`.
 * The one form for wake times, in the snooze choices and beside the snoozed chats.
 */
fun formatWakeTime(wake: Instant, now: Instant, zone: TimeZone, labels: ChatTimeLabels = ChatTimeLabels()): String {
    val local = wake.toLocalDateTime(zone)
    val clock = "${local.hour}:${pad(local.minute)}"
    return when (now.toLocalDateTime(zone).date.daysUntil(local.date)) {
        0 -> clock
        in 1..6 -> "${labels.weekdayShort(local.date.dayOfWeek)} $clock"
        else -> "${local.date.day} ${labels.month(local.date.month)} $clock"
    }
}

private fun pad(n: Int) = n.toString().padStart(2, '0')
