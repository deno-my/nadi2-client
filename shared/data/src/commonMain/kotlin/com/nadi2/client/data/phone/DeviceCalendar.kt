package com.nadi2.client.data.phone

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** A calendar, or a list of reminders, of the phone. [accountId] is the account in the phone's settings it is from. */
@Serializable
data class PhoneCalendar(val accountId: String, val calendarId: String, val name: String, val accountName: String, val writable: Boolean)

/** When an event is. An all-day one has dates alone, and ends on the day after its last. */
@Serializable
data class EventTiming(val allDay: Boolean, val start: String, val end: String, val timeZone: String)

@Serializable
data class EventRepeat(val frequency: String, val interval: Int, val count: Int? = null)

/** An event a bot wants to add. */
@Serializable
data class EventDraft(val title: String, val timing: EventTiming, val location: String? = null, val notes: String? = null, val recurrence: EventRepeat? = null)

@Serializable
data class ReminderDue(val at: String, val timeZone: String)

/** An event of the phone. Its times are instants, or dates for an all-day one. */
data class PhoneEvent(
    val id: String,
    val title: String,
    val start: String,
    val end: String,
    val allDay: Boolean,
    val timeZone: String? = null,
    val seriesId: String? = null,
    val originalStart: String? = null,
    /** One of a series that was changed by itself. */
    val exception: Boolean = false,
)

data class PhoneReminder(val id: String, val title: String, val due: String? = null, val timeZone: String? = null)

/** The phone's Calendar and Reminders. What goes wrong in them is thrown. */
interface PhoneCalendars {
    /** Whether the person lets the app in, asking them the first time. */
    suspend fun allowed(reminders: Boolean): Boolean

    /** Every calendar, or every list of reminders. */
    suspend fun calendars(reminders: Boolean): List<PhoneCalendar>

    /** The events of [calendar] from [from] to [to], the first [atMost] by when they start. */
    suspend fun events(calendar: PhoneCalendar, from: Instant, to: Instant, atMost: Int): List<PhoneEvent>

    /** Adds the event and answers its id. */
    suspend fun addEvent(calendar: PhoneCalendar, draft: EventDraft): String

    /** The reminders of [list] that are not done. */
    suspend fun reminders(list: PhoneCalendar): List<PhoneReminder>

    suspend fun addReminder(list: PhoneCalendar, title: String, notes: String?, due: ReminderDue?): String

    suspend fun completeReminder(list: PhoneCalendar, id: String): String
}

/** What the person is asked before a bot reads or changes something. */
sealed interface CalendarQuestion {
    val calendar: PhoneCalendar

    /** The events from [from] to [to], as [PhoneCalendars.events] reads them. */
    data class ReadEvents(override val calendar: PhoneCalendar, val from: Instant, val to: Instant) : CalendarQuestion

    data class AddEvent(override val calendar: PhoneCalendar, val event: EventDraft) : CalendarQuestion

    data class ReadReminders(override val calendar: PhoneCalendar) : CalendarQuestion

    data class AddReminder(override val calendar: PhoneCalendar, val title: String, val due: ReminderDue?) : CalendarQuestion

    data class CompleteReminder(override val calendar: PhoneCalendar, val title: String) : CalendarQuestion
}

/** One thing a bot asks of the phone, which the server waits [remainingMs] for. */
@Serializable
internal data class DeviceRequest(val id: String, val runId: String, val threadId: String, val remainingMs: Long, val operation: Operation) {
    @Serializable
    data class Operation(val action: String, val input: JsonObject)
}

/**
 * Answers what the bots ask of this phone's Calendar and Reminders. The server only asks for a
 * message that came with [deviceKey], and the person allows each request in that bot's chat while
 * it is open.
 */
class DeviceCalendar(private val calendars: PhoneCalendars, private val clock: TimeSource = TimeSource.Monotonic) {
    /** Names this phone while the app runs; another start is another one. */
    @OptIn(ExperimentalUuidApi::class)
    val deviceKey: String = Uuid.random().toString()

    /**
     * Answers what waits for the bot [botId] now.
     *
     * @param current whether the chat is still open, and the app in front.
     * @param ask shows the person the question and says whether they allow it.
     */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun serve(transport: AppApiTransport, botId: String, current: () -> Boolean, ask: suspend (CalendarQuestion) -> Boolean) {
        val read = clock.markNow()
        val query = listOf("botId" to botId, "deviceKey" to deviceKey)
        val requests = (transport.get(ServerRoute.DEVICE_REQUESTS.path, query, ListSerializer(DeviceRequest.serializer())) as? Nadi2Result.Success)?.value ?: return
        for (request in requests) {
            // What another device answers, such as a Mac's Notes, is left to it.
            if (request.operation.action !in ACTIONS) continue
            val live = { current() && read.elapsedNow() < request.remainingMs.milliseconds }
            if (!live()) continue
            val prepared = try {
                prepare(request.operation, live, ask)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Prepared.Answer(refusal("unavailable"))
            }
            if (!live()) continue
            val ids = buildJsonObject {
                put("id", request.id)
                put("runId", request.runId)
                put("threadId", request.threadId)
                put("deviceKey", deviceKey)
                put("attemptId", Uuid.random().toString())
            }
            // The server lets one device answer, and says how long is left. Asking twice with one attempt is safe.
            val (asked, claim) = transport.claim(ids, live) ?: continue
            // Once the phone is changed the server has to hear of it, also when the chat closes meanwhile.
            withContext(NonCancellable) {
                val response = when {
                    !current() || asked.elapsedNow() >= claim.remainingMs.milliseconds -> refusal("unavailable")
                    prepared is Prepared.Answer -> prepared.response
                    else -> try {
                        buildJsonObject {
                            put("status", "ok")
                            put("data", (prepared as Prepared.Work).perform())
                        }
                    } catch (_: Exception) {
                        // Whether it was done is not known. The server says so, and does not try again.
                        refusal(if (request.operation.action.startsWith("list_")) "unavailable" else "uncertain")
                    }
                }
                twice({ true }) { transport.post(RESULT, JsonObject(ids + ("response" to response)), JsonElement.serializer()) }
            }
        }
    }

    private suspend fun AppApiTransport.claim(ids: JsonObject, live: () -> Boolean): Pair<TimeMark, DeviceRequest>? {
        var asked = clock.markNow()
        val answer = twice(live) {
            asked = clock.markNow()
            post(CLAIM, ids, DeviceRequest.serializer().nullable)
        }
        return (answer as? Nadi2Result.Success)?.value?.let { asked to it }
    }

    /** Only a request is sent again, never what was done on the phone. */
    private suspend fun <T> twice(again: () -> Boolean, send: suspend () -> Nadi2Result<T>): Nadi2Result<T> {
        val first = send()
        return if (first is Nadi2Result.Failure && first.error is Nadi2Error.Network && again()) send() else first
    }

    private suspend fun <T> AppApiTransport.post(path: String, body: JsonObject, answer: KSerializer<T>): Nadi2Result<T> =
        send("POST", path, emptyList(), body, JsonObject.serializer(), answer)

    private sealed interface Prepared {
        class Answer(val response: JsonObject) : Prepared

        class Work(val perform: suspend () -> JsonObject) : Prepared
    }

    /** Finds what the request names and has the person allow it, before the server is told that this phone takes it. */
    private suspend fun prepare(operation: DeviceRequest.Operation, live: () -> Boolean, ask: suspend (CalendarQuestion) -> Boolean): Prepared {
        fun refused(status: String) = Prepared.Answer(refusal(status))
        val input = operation.input
        val reminders = "reminder" in operation.action
        if (!calendars.allowed(reminders)) return refused("denied")
        if (!live()) return refused("unavailable")
        val all = calendars.calendars(reminders)
        fun named(key: String, idKey: String): PhoneCalendar? = (input[key] as? JsonObject)?.let { named ->
            all.firstOrNull { it.accountId == named.text("accountId") && it.calendarId == named.text(idKey) }
        }
        when (operation.action) {
            LIST_CALENDARS -> {
                if (input.text("source") != DEVICE) return refused("unavailable")
                val account = input.text("accountId")
                val found = all.filter { account == null || it.accountId == account }
                return Prepared.Work { page("calendars", found.map { it.asCalendar() }, MAX_CALENDARS) }
            }
            LIST_EVENTS, ADD_EVENT -> {
                val ref = input["calendar"] as? JsonObject
                if (ref?.text("source") != DEVICE) return refused("unavailable")
                val calendar = named("calendar", "calendarId") ?: return refused("unavailable")
                if (operation.action == LIST_EVENTS) {
                    val window = input.getValue("window").jsonObject
                    val from = Instant.parse(window.text("from").orEmpty())
                    val to = Instant.parse(window.text("to").orEmpty())
                    if (!ask(CalendarQuestion.ReadEvents(calendar, from, to))) return refused("cancelled")
                    return Prepared.Work { page("events", calendars.events(calendar, from, to, MAX_ITEMS + 1).map { it.asJson(ref) }, MAX_ITEMS) }
                }
                if (!calendar.writable) return refused("denied")
                val event = Nadi2Json.decodeFromJsonElement(EventDraft.serializer(), input.getValue("event"))
                if (!ask(CalendarQuestion.AddEvent(calendar, event))) return refused("cancelled")
                return Prepared.Work { made(calendars.addEvent(calendar, event), "calendar", ref) }
            }
        }
        val ref = input["list"] as? JsonObject
            ?: return if (operation.action == LIST_REMINDERS) Prepared.Work { page("lists", all.map { it.asList() }, MAX_CALENDARS) } else refused("unavailable")
        val list = named("list", "listId") ?: return refused("unavailable")
        if (operation.action == LIST_REMINDERS) {
            if (!ask(CalendarQuestion.ReadReminders(list))) return refused("cancelled")
            return Prepared.Work {
                val found = page("reminders", calendars.reminders(list).map { it.asJson() }, MAX_ITEMS)
                JsonObject(found + ("lists" to JsonArray(listOf(list.asList()))))
            }
        }
        if (!list.writable) return refused("denied")
        if (operation.action == ADD_REMINDER) {
            val title = input.text("title") ?: return refused("unavailable")
            val due = input["due"]?.let { Nadi2Json.decodeFromJsonElement(ReminderDue.serializer(), it) }
            if (!ask(CalendarQuestion.AddReminder(list, title, due))) return refused("cancelled")
            return Prepared.Work { made(calendars.addReminder(list, title, input.text("notes"), due), "list", ref) }
        }
        val id = input.text("reminderId")
        val reminder = calendars.reminders(list).firstOrNull { it.id == id } ?: return refused("unavailable")
        if (!live()) return refused("unavailable")
        if (!ask(CalendarQuestion.CompleteReminder(list, reminder.title))) return refused("cancelled")
        return Prepared.Work { made(calendars.completeReminder(list, reminder.id), "list", ref) }
    }

    private fun page(name: String, found: List<JsonObject>, most: Int) = buildJsonObject {
        put(name, JsonArray(found.take(most)))
        put("truncated", found.size > most)
    }

    private fun made(id: String, key: String, place: JsonObject) = buildJsonObject {
        put("id", id)
        put(key, place)
    }

    private fun PhoneCalendar.asCalendar() = buildJsonObject {
        put("source", DEVICE)
        put("accountId", accountId)
        put("calendarId", calendarId)
        put("name", name.take(MAX_LABEL))
        put("accountName", accountName.take(MAX_LABEL))
        put("writable", writable)
    }

    private fun PhoneCalendar.asList() = buildJsonObject {
        put("accountId", accountId)
        put("listId", calendarId)
        put("name", name.take(MAX_LABEL))
        put("accountName", accountName.take(MAX_LABEL))
        put("writable", writable)
    }

    private fun PhoneEvent.asJson(calendar: JsonObject) = buildJsonObject {
        put("id", id)
        put("calendar", calendar)
        put("title", title.take(MAX_LABEL))
        put("start", start)
        put("end", end)
        put("allDay", allDay)
        timeZone?.let { put("timeZone", it) }
        seriesId?.let { series ->
            put("recurrence", buildJsonObject {
                put("seriesId", series)
                originalStart?.let { put("originalStart", it) }
                put("exception", exception)
            })
        }
    }

    private fun PhoneReminder.asJson() = buildJsonObject {
        put("id", id)
        put("title", title.take(MAX_LABEL))
        due?.let { put("due", it) }
        timeZone?.let { put("timeZone", it) }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun refusal(status: String) = buildJsonObject { put("status", status) }

    companion object {
        /** Beside [ServerRoute.DEVICE_REQUESTS]: this device takes a request, and what came of it. */
        const val CLAIM = "/thread/device-requests/claim"
        const val RESULT = "/thread/device-requests/result"

        private const val DEVICE = "device"
        private const val LIST_CALENDARS = "list_calendars"
        private const val LIST_EVENTS = "list_calendar_events"
        private const val ADD_EVENT = "create_calendar_event"
        private const val LIST_REMINDERS = "list_reminders"
        private const val ADD_REMINDER = "create_reminder"
        private const val COMPLETE_REMINDER = "complete_reminder"
        private val ACTIONS = setOf(LIST_CALENDARS, LIST_EVENTS, ADD_EVENT, LIST_REMINDERS, ADD_REMINDER, COMPLETE_REMINDER)

        // As the server takes them.
        private const val MAX_CALENDARS = 200
        private const val MAX_ITEMS = 100
        private const val MAX_LABEL = 512
    }
}
