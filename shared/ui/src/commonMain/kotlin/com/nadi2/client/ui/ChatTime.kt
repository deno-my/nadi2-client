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
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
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
    /** How the device writes times and dates; without it they are `16:40` and `30 Nov`. */
    val format: DateTimeFormat? = null,
) {
    internal fun time(time: LocalTime): String = format?.time(time) ?: "${pad(time.hour)}:${pad(time.minute)}"

    internal fun date(date: LocalDate, withYear: Boolean): String =
        format?.date(date, withYear) ?: ("${date.day} ${month(date.month)}" + if (withYear) " ${date.year}" else "")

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
    val format = rememberDateTimeFormat(LocalAppLanguage.current)
    return remember(today, yesterday, weekdays, months, weekdaysShort, format) { ChatTimeLabels(today, yesterday, weekdays, months, weekdaysShort, format) }
}

/**
 * How the device writes the time of day and dates: the order of day and month, and the 12 or
 * 24-hour clock, as the person set them in the system's settings.
 */
interface DateTimeFormat {
    /** The time of day, such as `16:40` or `4:40 PM`. */
    fun time(time: LocalTime): String

    /** The day and short month, such as `30 Nov` or `Nov 30`, [withYear] or without. */
    fun date(date: LocalDate, withYear: Boolean): String
}

/** The device's format in the app's [language], read again when the app comes back to the front. */
@Composable
internal expect fun rememberDateTimeFormat(language: String): DateTimeFormat

/**
 * The locale to write dates in: the app's [language] in the device's region, as Apple's systems do
 * for an app with a language of its own. The device's own locale when the languages are the same,
 * which keeps what the person changed in it.
 */
internal fun formatLocaleTag(language: String, systemTag: String?): String {
    val parts = systemTag.orEmpty().split('-')
    if (parts.first().equals(language, ignoreCase = true)) return systemTag!!
    val override = parts.indexOf("rg").takeIf { it > 0 }?.let { parts.getOrNull(it + 1) }?.take(2)
    val own = parts.drop(1).takeWhile { it.length > 1 }.firstOrNull { it.length == 2 || (it.length == 3 && it.all(Char::isDigit)) }
    val region = override ?: own ?: return language
    return "$language-${region.uppercase()}"
}

/** When something was, inside a sentence: the date, or the time when it was today. */
internal fun formatWhen(time: Instant, now: Instant, zone: TimeZone, labels: ChatTimeLabels = ChatTimeLabels()): String {
    val local = time.toLocalDateTime(zone)
    val today = now.toLocalDateTime(zone).date
    return if (local.date == today) labels.time(local.time) else labels.date(local.date, withYear = local.date.year != today.year)
}

/** [formatWhen] of a server's time, as the device writes it. */
@Composable
internal fun whenText(iso: String): String = Instant.parseOrNull(iso)?.let { formatWhen(it, Clock.System.now(), TimeZone.currentSystemDefault(), chatTimeLabels()) } ?: iso

/** The day over a group of entries: `Today`, `Yesterday` or the date. */
internal fun formatDay(time: Instant, now: Instant, zone: TimeZone, labels: ChatTimeLabels = ChatTimeLabels()): String {
    val date = time.toLocalDateTime(zone).date
    val today = now.toLocalDateTime(zone).date
    return when (date.toEpochDays()) {
        today.toEpochDays() -> labels.today
        today.toEpochDays() - 1 -> labels.yesterday
        else -> labels.date(date, withYear = date.year != today.year)
    }
}

/**
 * The time on the right of a chat row, the one date rule for the whole app:
 * - today: the time, `16:40`, or `4:40 PM` on a device with a 12-hour clock;
 * - yesterday: `Yesterday`;
 * - 2 to 6 days ago: the weekday in full, `Monday`;
 * - older: the date, `30 Nov`, with the year added when it is not this year, `30 Dec 2025`, in the
 *   order the device writes it.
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
        daysAgo == 0 -> labels.time(local.time)
        daysAgo == 1 -> labels.yesterday
        daysAgo in 2..6 -> labels.weekday(date.dayOfWeek)
        else -> labels.date(date, withYear = date.year != today.year)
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
    val day = when (date.daysUntil(today)) {
        0 -> labels.today
        1 -> labels.yesterday
        in 2..6 -> labels.weekday(date.dayOfWeek)
        else -> labels.date(date, withYear = date.year != today.year)
    }
    return "$day ${labels.time(local.time)}"
}

/**
 * When a snoozed chat comes back: `10:41` today, `Sat 09:00` within a week, else `30 Nov 09:00`.
 * The one form for wake times, in the snooze choices and beside the snoozed chats.
 */
fun formatWakeTime(wake: Instant, now: Instant, zone: TimeZone, labels: ChatTimeLabels = ChatTimeLabels()): String {
    val local = wake.toLocalDateTime(zone)
    val clock = labels.time(local.time)
    return when (now.toLocalDateTime(zone).date.daysUntil(local.date)) {
        0 -> clock
        in 1..6 -> "${labels.weekdayShort(local.date.dayOfWeek)} $clock"
        else -> "${labels.date(local.date, withYear = false)} $clock"
    }
}

private fun pad(n: Int) = n.toString().padStart(2, '0')
