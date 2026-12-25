package com.nadi2.client.ui.phone

import androidx.compose.runtime.Composable
import com.nadi2.client.data.phone.CalendarQuestion
import com.nadi2.client.data.phone.EventDraft
import com.nadi2.client.data.phone.EventTiming
import com.nadi2.client.data.phone.PhoneCalendar
import com.nadi2.client.ui.ChatTimeLabels
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.phone_add
import com.nadi2.client.ui.resources.phone_add_event
import com.nadi2.client.ui.resources.phone_add_reminder
import com.nadi2.client.ui.resources.phone_all_day
import com.nadi2.client.ui.resources.phone_allow
import com.nadi2.client.ui.resources.phone_complete
import com.nadi2.client.ui.resources.phone_complete_reminder
import com.nadi2.client.ui.resources.phone_every_days
import com.nadi2.client.ui.resources.phone_every_weeks
import com.nadi2.client.ui.resources.phone_from_to
import com.nadi2.client.ui.resources.phone_read_events
import com.nadi2.client.ui.resources.phone_read_reminders
import com.nadi2.client.ui.resources.phone_times
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Asks the person what a bot wants of their Calendar or Reminders, and names everything it would add. */
@Composable
internal fun CalendarQuestionDialog(question: CalendarQuestion, onAnswer: (Boolean) -> Unit) {
    val (title, action) = when (question) {
        is CalendarQuestion.ReadEvents -> Res.string.phone_read_events to Res.string.phone_allow
        is CalendarQuestion.AddEvent -> Res.string.phone_add_event to Res.string.phone_add
        is CalendarQuestion.ReadReminders -> Res.string.phone_read_reminders to Res.string.phone_allow
        is CalendarQuestion.AddReminder -> Res.string.phone_add_reminder to Res.string.phone_add
        is CalendarQuestion.CompleteReminder -> Res.string.phone_complete_reminder to Res.string.phone_complete
    }
    ConfirmDialog(stringResource(title), question.lines().joinToString("\n"), stringResource(action), onConfirm = { onAnswer(true) }, onDismiss = { onAnswer(false) })
}

@Composable
private fun CalendarQuestion.lines(): List<String> {
    val times = chatTimeLabels()
    return when (this) {
        is CalendarQuestion.ReadEvents -> calendar.lines() + fromTo(period(from, to, TimeZone.currentSystemDefault(), times))
        is CalendarQuestion.ReadReminders -> calendar.lines()
        is CalendarQuestion.AddEvent -> listOf(event.title) + calendar.lines() + event.lines(times)
        is CalendarQuestion.AddReminder -> listOf(title) + calendar.lines() + due?.let { listOf(moment(it.at, it.timeZone, times), it.timeZone) }.orEmpty()
        is CalendarQuestion.CompleteReminder -> listOf(title) + calendar.lines()
    }
}

private fun PhoneCalendar.lines() = listOf(name, accountName).filter { it.isNotBlank() }

@Composable
private fun fromTo(said: Pair<String, String>): String = said.let { (from, to) -> if (from == to) from else stringResource(Res.string.phone_from_to, from, to) }

@Composable
private fun EventDraft.lines(times: ChatTimeLabels): List<String> {
    val repeat = recurrence?.let {
        val every = pluralStringResource(if (it.frequency == "daily") Res.plurals.phone_every_days else Res.plurals.phone_every_weeks, it.interval, it.interval)
        it.count?.let { count -> "$every, ${stringResource(Res.string.phone_times, count)}" } ?: every
    }
    return listOfNotNull(
        fromTo(timing.said(times)),
        if (timing.allDay) stringResource(Res.string.phone_all_day) else timing.timeZone,
        repeat,
        location?.takeIf { it.isNotBlank() },
        notes?.takeIf { it.isNotBlank() }?.let { if (it.length > NOTES_SHOWN) it.take(NOTES_SHOWN).trimEnd() + "…" else it },
    )
}

/** The first and last day in [zone] that a bot reads something of. A period that ends at midnight ends on the day before. */
internal fun period(from: Instant, to: Instant, zone: TimeZone, times: ChatTimeLabels): Pair<String, String> {
    fun day(moment: Instant) = times.date(moment.toLocalDateTime(zone).date, withYear = true)
    return day(from) to day(maxOf(from, to - 1.nanoseconds))
}

/** When an event starts and ends as the person reads it: an all-day one ends on its last day, not on the day after. */
internal fun EventTiming.said(times: ChatTimeLabels): Pair<String, String> {
    if (!allDay) return moment(start, timeZone, times) to moment(end, timeZone, times)
    fun day(date: LocalDate) = times.date(date, withYear = true)
    val first = runCatching { LocalDate.parse(start) }.getOrNull() ?: return start to end
    val last = runCatching { LocalDate.parse(end).minus(1, DateTimeUnit.DAY) }.getOrNull() ?: return start to end
    return day(first) to day(last)
}

private fun moment(iso: String, timeZone: String, times: ChatTimeLabels): String {
    val zone = runCatching { TimeZone.of(timeZone) }.getOrNull() ?: return iso
    val local = Instant.parseOrNull(iso)?.toLocalDateTime(zone) ?: return iso
    return "${times.date(local.date, withYear = true)} ${times.time(local.time)}"
}

private const val NOTES_SHOWN = 200
