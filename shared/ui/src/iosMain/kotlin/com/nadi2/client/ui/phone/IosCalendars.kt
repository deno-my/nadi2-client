@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.nadi2.client.ui.phone

import com.nadi2.client.data.phone.EventDraft
import com.nadi2.client.data.phone.EventTiming
import com.nadi2.client.data.phone.PhoneCalendar
import com.nadi2.client.data.phone.PhoneCalendars
import com.nadi2.client.data.phone.PhoneEvent
import com.nadi2.client.data.phone.PhoneReminder
import com.nadi2.client.data.phone.ReminderDue
import kotlin.coroutines.resume
import kotlin.time.Instant
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toKotlinInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.toNSDate
import platform.EventKit.EKAuthorizationStatusFullAccess
import platform.EventKit.EKCalendar
import platform.EventKit.EKEntityType
import platform.EventKit.EKEvent
import platform.EventKit.EKEventStatusCanceled
import platform.EventKit.EKEventStore
import platform.EventKit.EKRecurrenceEnd
import platform.EventKit.EKRecurrenceFrequency
import platform.EventKit.EKRecurrenceRule
import platform.EventKit.EKReminder
import platform.EventKit.EKSpan
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitSecond
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDateComponentUndefined
import platform.Foundation.NSTimeZone
import platform.Foundation.timeZoneWithName

/** The iPhone's Calendar and Reminders, through EventKit. */
internal class IosCalendars : PhoneCalendars {
    private val store by lazy { EKEventStore() }

    override suspend fun allowed(reminders: Boolean): Boolean = main {
        val type = type(reminders)
        if (EKEventStore.authorizationStatusForEntityType(type) == EKAuthorizationStatusFullAccess) return@main true
        // iOS asks once. After a refusal it answers at once, and only the Settings app changes it.
        suspendCancellableCoroutine { waiting ->
            val answer = { granted: Boolean -> if (waiting.isActive) waiting.resume(granted) }
            if (reminders) store.requestFullAccessToRemindersWithCompletion { granted, _ -> answer(granted) }
            else store.requestFullAccessToEventsWithCompletion { granted, _ -> answer(granted) }
        }
    }

    override suspend fun calendars(reminders: Boolean): List<PhoneCalendar> = main {
        store.calendarsForEntityType(type(reminders)).filterIsInstance<EKCalendar>().map {
            PhoneCalendar(it.source?.sourceIdentifier.orEmpty(), it.calendarIdentifier, it.title, it.source?.title.orEmpty(), it.allowsContentModifications)
        }
    }

    override suspend fun events(calendar: PhoneCalendar, from: Instant, to: Instant, atMost: Int): List<PhoneEvent> = main {
        val predicate = store.predicateForEventsWithStartDate(from.toNSDate(), to.toNSDate(), listOf(find(calendar, reminders = false)))
        store.eventsMatchingPredicate(predicate).filterIsInstance<EKEvent>().filter { it.status != EKEventStatusCanceled }
            .sortedBy { it.startDate?.toKotlinInstant() ?: Instant.DISTANT_FUTURE }.take(atMost).mapNotNull { it.said() }
    }

    override suspend fun addEvent(calendar: PhoneCalendar, draft: EventDraft): String = main {
        val event = EKEvent.eventWithEventStore(store)
        event.setCalendar(find(calendar, reminders = false, toChange = true))
        event.setTitle(draft.title)
        event.setLocation(draft.location)
        event.setNotes(draft.notes)
        event.setTimeZone(zone(draft.timing.timeZone))
        event.setAllDay(draft.timing.allDay)
        event.setStartDate(draft.timing.at(draft.timing.start).toNSDate())
        event.setEndDate(draft.timing.at(draft.timing.end).toNSDate())
        draft.recurrence?.let { repeat ->
            val frequency = if (repeat.frequency == "daily") EKRecurrenceFrequency.EKRecurrenceFrequencyDaily else EKRecurrenceFrequency.EKRecurrenceFrequencyWeekly
            val end = repeat.count?.let { EKRecurrenceEnd.recurrenceEndWithOccurrenceCount(it.toULong()) }
            event.setRecurrenceRules(listOf(EKRecurrenceRule(frequency, repeat.interval.toLong(), end)))
        }
        check(store.saveEvent(event, EKSpan.EKSpanThisEvent, commit = true, error = null)) { "The event was not saved." }
        event.calendarItemIdentifier
    }

    override suspend fun reminders(list: PhoneCalendar): List<PhoneReminder> = main {
        val predicate = store.predicateForIncompleteRemindersWithDueDateStarting(null, null, listOf(find(list, reminders = true)))
        // Read into plain values where EventKit hands them over: its objects stay on that thread.
        suspendCancellableCoroutine<List<PhoneReminder>?> { waiting ->
            store.fetchRemindersMatchingPredicate(predicate) { found ->
                val said = found?.filterIsInstance<EKReminder>()?.map { it.said() }
                if (waiting.isActive) waiting.resume(said)
            }
        } ?: error("The reminders could not be read.")
    }

    override suspend fun addReminder(list: PhoneCalendar, title: String, notes: String?, due: ReminderDue?): String = main {
        val reminder = EKReminder.reminderWithEventStore(store)
        reminder.setCalendar(find(list, reminders = true, toChange = true))
        reminder.setTitle(title)
        reminder.setNotes(notes)
        due?.let {
            val calendar = NSCalendar(NSCalendarIdentifierGregorian).apply { setTimeZone(zone(it.timeZone)) }
            val units = NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or NSCalendarUnitHour or NSCalendarUnitMinute or NSCalendarUnitSecond
            reminder.setDueDateComponents(calendar.components(units, fromDate = Instant.parse(it.at).toNSDate()).apply { setTimeZone(zone(it.timeZone)) })
        }
        check(store.saveReminder(reminder, commit = true, error = null)) { "The reminder was not saved." }
        reminder.calendarItemIdentifier
    }

    override suspend fun completeReminder(list: PhoneCalendar, id: String): String = main {
        val within = find(list, reminders = true, toChange = true)
        val reminder = store.calendarItemWithIdentifier(id) as? EKReminder
        check(reminder?.calendar?.calendarIdentifier == within.calendarIdentifier) { "The reminder is gone." }
        if (!reminder!!.completed) {
            reminder.setCompleted(true)
            check(store.saveReminder(reminder, commit = true, error = null)) { "The reminder was not saved." }
        }
        reminder.calendarItemIdentifier
    }

    /** The calendar as it is now: it may have been removed since the person was asked. */
    private fun find(calendar: PhoneCalendar, reminders: Boolean, toChange: Boolean = false): EKCalendar {
        val found = store.calendarsForEntityType(type(reminders)).filterIsInstance<EKCalendar>()
            .firstOrNull { it.calendarIdentifier == calendar.calendarId && it.source?.sourceIdentifier.orEmpty() == calendar.accountId }
        return checkNotNull(found?.takeIf { !toChange || it.allowsContentModifications }) { "The calendar is gone." }
    }

    private fun type(reminders: Boolean) = if (reminders) EKEntityType.EKEntityTypeReminder else EKEntityType.EKEntityTypeEvent

    private suspend fun <T> main(block: suspend () -> T): T = withContext(Dispatchers.Main) { block() }
}

private fun zone(name: String): NSTimeZone = checkNotNull(NSTimeZone.timeZoneWithName(name)) { "There is no time zone $name." }

/** The moment [value] names: an instant, or the start of a date in the event's own time zone. */
internal fun EventTiming.at(value: String): Instant = if (allDay) LocalDate.parse(value).atStartOfDayIn(TimeZone.of(timeZone)) else Instant.parse(value)

private fun EKEvent.said(): PhoneEvent? {
    val from = startDate?.toKotlinInstant() ?: return null
    val to = endDate?.toKotlinInstant() ?: return null
    val name = timeZone?.name
    val zone = name?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
    fun said(moment: Instant) = if (allDay) moment.toLocalDateTime(zone).date.toString() else moment.toString()
    val repeats = hasRecurrenceRules || isDetached
    return PhoneEvent(
        id = calendarItemIdentifier,
        title = title.orEmpty(),
        start = said(from),
        end = if (allDay) dayAfter(from, to, zone).toString() else to.toString(),
        allDay = allDay,
        timeZone = name,
        seriesId = if (repeats) calendarItemExternalIdentifier ?: calendarItemIdentifier else null,
        originalStart = if (repeats) occurrenceDate?.toKotlinInstant()?.let(::said) else null,
        exception = isDetached,
    )
}

/** The day after an all-day event's last. iOS keeps its end within the last day, or at the midnight after it. */
internal fun dayAfter(from: Instant, to: Instant, zone: TimeZone): LocalDate {
    val last = to.toLocalDateTime(zone).date
    return if (to == last.atStartOfDayIn(zone) && to > from) last else LocalDate.fromEpochDays(last.toEpochDays() + 1)
}

private fun EKReminder.said(): PhoneReminder {
    val due = dueDateComponents
    val zone = due?.timeZone
    val calendar = NSCalendar(NSCalendarIdentifierGregorian).apply { zone?.let { setTimeZone(it) } }
    val moment = due?.let { calendar.dateFromComponents(it) }?.toKotlinInstant()
    val inZone = zone?.name?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
    return PhoneReminder(
        calendarItemIdentifier, title.orEmpty(),
        due = moment?.let { if (due.hour == NSDateComponentUndefined) it.toLocalDateTime(inZone).date.toString() else it.toString() },
        timeZone = zone?.name,
    )
}
