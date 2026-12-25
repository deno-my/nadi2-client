package com.nadi2.client.computer.apps

import com.nadi2.client.data.computer.AccountPlace
import com.nadi2.client.data.computer.AppQuestion
import com.nadi2.client.data.computer.EventDraft
import com.nadi2.client.data.computer.ReminderDue
import java.time.DateTimeException
import java.time.Duration
import java.time.LocalDate
import kotlin.time.toKotlinInstant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

private const val DEVICE = "device"
private const val MOST_PLACES = 200
private const val MOST_ITEMS = 100
private const val MOST_DAYS = 31L
private const val MOST_TITLE = 300
private const val MOST_NOTES = 4_000

/** The Mac's Calendar. */
internal val CALENDAR_ACTIONS = mapOf(
    "list_calendars" to AppAction("calendar") {
        input.only("source", "accountId")
        if (input.key("source") != DEVICE) refuse()
        val account = input.optional("accountId")
        // Even the names say something of the person, so they come before macOS's own question.
        ask(AppQuestion.ShareCalendars)
        access()
        val found = calendars().filter { account == null || it.said("accountId") == account }
        val shown = page("calendars", found, MOST_PLACES)
        ({ shown })
    },
    "list_calendar_events" to AppAction("calendar") {
        input.only("calendar", "window")
        val window = input.part("window").only("from", "to")
        val (from, to) = instant(window.key("from")) to instant(window.key("to"))
        if (from >= to || Duration.between(from, to) > Duration.ofDays(MOST_DAYS)) refuse()
        val calendar = calendar()
        ask(AppQuestion.ReadEvents(calendar.place(), from.toKotlinInstant(), to.toKotlinInstant()))
        val wanted = fields("target" to calendar.target("calendarId"), "from" to from, "to" to to, "limit" to MOST_ITEMS + 1)
        ({
            val named = "calendar" to input.part("calendar")
            page("events", tell("events", wanted).entries().mapNotNull { it.fields()?.kept("id", "title", "start", "end", "allDay", "timeZone", "recurrence")?.plus(named)?.let(::JsonObject) }, MOST_ITEMS)
        })
    },
    "create_calendar_event" to AppAction("calendar", writes = true) {
        input.only("calendar", "event")
        val event = input.part("event").strictly(EventDraft.serializer()).checked()
        val calendar = calendar()
        if (!calendar.writable) refuse(DENIED)
        ask(AppQuestion.AddEvent(calendar.place(), event))
        val wanted = fields("target" to calendar.target("calendarId"), "event" to Json.encodeToJsonElement(EventDraft.serializer(), event))
        ({ made(change("create-event", wanted), "calendar", input.part("calendar")) })
    },
)

/** The Mac's Reminders. */
internal val REMINDER_ACTIONS = mapOf(
    "list_reminders" to AppAction("reminders") {
        input.only("list")
        if ("list" !in input) {
            ask(AppQuestion.ShareReminderLists)
            access()
            val shown = page("lists", lists(), MOST_PLACES)
            return@AppAction { shown }
        }
        val list = list()
        ask(AppQuestion.ReadReminders(list.place()))
        ({
            val all = tell("reminders", fields("target" to list.target("listId"), "limit" to MOST_ITEMS + 1)).entries()
            val found = all.mapNotNull { it.fields()?.kept("id", "title", "due", "timeZone")?.let(::JsonObject) }
            JsonObject(page("reminders", found, MOST_ITEMS, all.size) + ("lists" to JsonArray(listOf(list))))
        })
    },
    "create_reminder" to AppAction("reminders", writes = true) {
        input.only("list", "title", "notes", "due")
        val title = input.words("title", MOST_TITLE)
        val notes = input.optional("notes", MOST_NOTES)
        val due = input["due"]?.strictly(ReminderDue.serializer())?.let {
            checkZone(it.timeZone)
            it.copy(at = instant(it.at).toString())
        }
        val list = list()
        if (!list.writable) refuse(DENIED)
        ask(AppQuestion.AddReminder(list.place(), title, notes, due))
        ({ made(change("create-reminder", fields("target" to list.target("listId"), "title" to title, "notes" to notes, "due" to due?.let { Json.encodeToJsonElement(ReminderDue.serializer(), it) })), "list", input.part("list")) })
    },
    "complete_reminder" to AppAction("reminders", writes = true) {
        input.only("list", "reminderId")
        val id = input.key("reminderId")
        val list = list()
        if (!list.writable) refuse(DENIED)
        val found = tell("reminder", fields("target" to list.target("listId"), "id" to id)).fields()
        val title = found?.said("title")
        if (title == null || found.said("id") != id || title.oneLine().isEmpty()) refuse()
        ask(AppQuestion.CompleteReminder(list.place(), title))
        // The helper checks that it still has the title that was shown.
        ({
            made(change("complete-reminder", fields("target" to list.target("listId"), "id" to id, "title" to title)), "list", input.part("list")).also { if (it.said("id") != id) refuse(UNCERTAIN) }
        })
    },
)

/** As it is shown and added. */
private fun EventDraft.checked(): EventDraft {
    val event = copy(title = title.trim(), timing = if (timing.allDay) timing else timing.copy(start = instant(timing.start).toString(), end = instant(timing.end).toString()))
    val timing = event.timing
    checkZone(timing.timeZone)
    val follows = if (timing.allDay) day(timing.start) < day(timing.end) else instant(timing.start) < instant(timing.end)
    val repeat = event.recurrence
    val repeats = repeat == null || repeat.frequency in setOf("daily", "weekly") && repeat.interval in 1..99 && (repeat.count ?: 2) in 2..999
    val fits = event.title.length in 1..MOST_TITLE && (event.location?.length ?: 0) <= 500 && (event.notes?.length ?: 0) <= MOST_NOTES
    return if (follows && repeats && fits) event else refuse()
}

private fun day(text: String): LocalDate = try {
    LocalDate.parse(text)
} catch (_: DateTimeException) {
    refuse()
}

private suspend fun AppWork.calendars(): List<JsonObject> = tell("calendars").places("calendarId").map { JsonObject(it + ("source" to JsonPrimitive(DEVICE))) }

private suspend fun AppWork.lists(): List<JsonObject> = tell("lists").places("listId")

private fun JsonElement.places(id: String): List<JsonObject> = entries().mapNotNull { entry ->
    val place = entry.fields()?.kept("accountId", id, "name", "accountName", "writable") ?: return@mapNotNull null
    fun name(key: String) = key to JsonPrimitive(JsonObject(place).said(key).orEmpty().oneLine())
    JsonObject(place + name("name") + name("accountName"))
}

/** The calendar the request names, which has to be in the account it names too. */
private suspend fun AppWork.calendar(): JsonObject {
    val named = input.part("calendar").only("source", "accountId", "calendarId")
    if (named.key("source") != DEVICE) refuse()
    return named(named, "calendarId") { calendars() }
}

private suspend fun AppWork.list(): JsonObject = named(input.part("list").only("accountId", "listId"), "listId") { lists() }

private suspend fun AppWork.named(named: JsonObject, id: String, all: suspend () -> List<JsonObject>): JsonObject {
    val (account, own) = named.key("accountId") to named.key(id)
    access()
    return all().firstOrNull { it.said("accountId") == account && it.said(id) == own && !it.said("name").isNullOrEmpty() } ?: refuse()
}

private fun JsonObject.target(id: String) = JsonObject(filterKeys { it == "accountId" || it == id })

private fun JsonObject.place() = AccountPlace(said("name").orEmpty(), said("accountName").orEmpty())

private val JsonObject.writable: Boolean get() = (this["writable"] as? JsonPrimitive)?.booleanOrNull == true

/** The answer to something added, whose id is all the app gives. */
private fun made(id: JsonElement, name: String, place: JsonObject): JsonObject {
    val own = (id as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() } ?: refuse(UNCERTAIN)
    return JsonObject(mapOf("id" to own, name to place))
}
