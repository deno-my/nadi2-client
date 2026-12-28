package com.nadi2.client.data.phone

import com.nadi2.client.api.Nadi2Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TestTimeSource
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class DeviceCalendarTest {
    private val home = PhoneCalendar("icloud", "c1", "Home", "iCloud", writable = true)
    private val holidays = PhoneCalendar("icloud", "c2", "Holidays", "iCloud", writable = false)
    private val server = PhoneServer()
    private val time = TestTimeSource()
    private val questions = mutableListOf<CalendarQuestion>()
    private var allowed = true
    private var allows = true

    private val phone = object : PhoneCalendars {
        val did = mutableListOf<String>()
        var fails = false
        var read: Pair<Instant, Instant>? = null

        override suspend fun allowed(reminders: Boolean) = allowed

        override suspend fun calendars(reminders: Boolean) = listOf(home, holidays)

        override suspend fun events(calendar: PhoneCalendar, from: Instant, to: Instant, atMost: Int): List<PhoneEvent> {
            read = from to to
            return List(atMost) { PhoneEvent("e$it", "Dinner", "2026-12-25T11:00:00Z", "2026-12-25T13:00:00Z", false, "Asia/Kuala_Lumpur") }
        }

        override suspend fun addEvent(calendar: PhoneCalendar, draft: EventDraft): String {
            if (fails) error("lost")
            did += "event ${draft.title}"
            return "new"
        }

        override suspend fun reminders(list: PhoneCalendar) = listOf(PhoneReminder("r1", "Buy milk"))

        override suspend fun addReminder(list: PhoneCalendar, title: String, notes: String?, due: ReminderDue?): String {
            did += "reminder $title $notes ${due?.at}"
            return "new"
        }

        override suspend fun completeReminder(list: PhoneCalendar, id: String): String {
            did += "done $id"
            return id
        }
    }
    private val calendar = DeviceCalendar(phone, time)

    private fun request(action: String, input: String, id: String = "q1", left: Int = 60_000) = """{"id":"$id","runId":"r","threadId":"t","remainingMs":$left,"operation":{"action":"$action","input":$input}}"""

    /** What the server hears about [requests], in order. */
    private suspend fun answers(vararg requests: String, current: () -> Boolean = { true }, onAsk: () -> Unit = {}): List<JsonObject> {
        server.answers["/thread/device-requests"] = { requests.joinToString(",", "[", "]") }
        server.answers[DeviceCalendar.CLAIM] = { body -> requests.first { """"id":"q""" in it && Nadi2Json.parseToJsonElement(it).jsonObject["id"] == Nadi2Json.parseToJsonElement(body).jsonObject["id"] } }
        server.answers[DeviceCalendar.RESULT] = { """{"accepted":true}""" }
        calendar.serve(server.transport, "bot", current) {
            questions += it
            onAsk()
            allows
        }
        return server.bodies(DeviceCalendar.RESULT).map { Nadi2Json.parseToJsonElement(it).jsonObject.getValue("response").jsonObject }
    }

    private fun JsonObject.status() = getValue("status").jsonPrimitive.content

    private val ref = """{"source":"device","accountId":"icloud","calendarId":"c1"}"""
    private val list = """{"accountId":"icloud","listId":"c1"}"""
    private val event = """{"title":"Tasting","timing":{"allDay":false,"start":"2026-12-29T02:00:00Z","end":"2026-12-29T03:00:00Z","timeZone":"Asia/Kuala_Lumpur"}}"""

    @Test
    fun theListOfCalendarsNeedsNoQuestionButItsEventsDo() = runTest {
        val said = answers(
            request("list_calendars", """{"source":"device"}"""),
            request("list_calendar_events", """{"calendar":$ref,"window":{"from":"2026-12-25T00:00:00Z","to":"2026-12-26T00:00:00Z"}}""", "q2"),
        )
        val from = Instant.parse("2026-12-25T00:00:00Z")
        val to = Instant.parse("2026-12-26T00:00:00Z")
        assertEquals(listOf<CalendarQuestion>(CalendarQuestion.ReadEvents(home, from, to)), questions)
        assertEquals(from to to, phone.read, "What is read is what the person was asked about")
        assertEquals(listOf("ok", "ok"), said.map { it.status() })
        assertEquals(2, said[0].getValue("data").jsonObject.getValue("calendars").jsonArray.size)
        val events = said[1].getValue("data").jsonObject
        assertEquals(100 to "true", events.getValue("events").jsonArray.size to events["truncated"].toString())
        assertEquals("bot" to calendar.deviceKey, server.asked.first().first.substringAfter("botId=").split("&deviceKey=").let { it[0] to it[1] })
    }

    @Test
    fun nothingIsAddedUntilThePersonSaysSo() = runTest {
        allows = false
        assertEquals(listOf("cancelled"), answers(request("create_calendar_event", """{"calendar":$ref,"event":$event}""")).map { it.status() })
        assertEquals(emptyList(), phone.did)
        server.asked.clear()
        allows = true
        val said = answers(request("create_calendar_event", """{"calendar":$ref,"event":$event}""")).single()
        assertEquals("""{"id":"new","calendar":$ref}""", said.getValue("data").toString())
        assertEquals(listOf("event Tasting"), phone.did)
    }

    @Test
    fun remindersAreReadAddedAndCompleted() = runTest {
        val said = answers(
            request("list_reminders", "{}"),
            request("list_reminders", """{"list":$list}""", "q2"),
            request("create_reminder", """{"list":$list,"title":"Call Mum","notes":"Before six","due":{"at":"2026-12-25T10:00:00Z","timeZone":"UTC"}}""", "q3"),
            request("complete_reminder", """{"list":$list,"reminderId":"r1"}""", "q4"),
        )
        assertEquals(listOf("ok", "ok", "ok", "ok"), said.map { it.status() })
        assertEquals("r1", said[1].getValue("data").jsonObject.getValue("reminders").jsonArray.single().jsonObject.getValue("id").jsonPrimitive.content)
        assertEquals(listOf("reminder Call Mum Before six 2026-12-25T10:00:00Z", "done r1"), phone.did)
        assertEquals(listOf("ReadReminders", "AddReminder", "CompleteReminder"), questions.map { it::class.simpleName })
    }

    @Test
    fun whatCannotBeDoneIsSaidWithoutAsking() = runTest {
        val readOnly = ref.replace("c1", "c2")
        assertEquals(
            listOf("denied", "unavailable", "unavailable", "unavailable"),
            answers(
                request("create_calendar_event", """{"calendar":$readOnly,"event":$event}"""),
                request("create_calendar_event", """{"calendar":${ref.replace("c1", "gone")},"event":$event}""", "q2"),
                request("list_calendars", """{"source":"connected"}""", "q3"),
                request("complete_reminder", """{"list":$list,"reminderId":"gone"}""", "q4"),
            ).map { it.status() },
        )
        allowed = false
        server.asked.clear()
        assertEquals(listOf("denied"), answers(request("list_reminders", "{}")).map { it.status() })
        assertEquals(emptyList(), questions)
    }

    @Test
    fun whatAnotherDeviceAnswersIsLeftToIt() = runTest {
        assertEquals(emptyList(), answers(request("list_notes", "{}")))
        assertEquals(emptyList(), server.bodies(DeviceCalendar.CLAIM))
    }

    @Test
    fun aRequestThatRanOutOrAChatThatClosedIsNotAnswered() = runTest {
        val add = request("create_calendar_event", """{"calendar":$ref,"event":$event}""", left = 30_000)
        assertEquals(emptyList(), answers(add) { time += 31.seconds })
        var open = true
        assertEquals(emptyList(), answers(add, current = { open }) { open = false })
        assertEquals(emptyList(), phone.did)
        assertEquals(emptyList(), server.bodies(DeviceCalendar.CLAIM))
    }

    @Test
    fun anEventThatMayHaveBeenAddedIsSaidToBeUncertainAndIsNotTriedAgain() = runTest {
        phone.fails = true
        assertEquals(listOf("uncertain"), answers(request("create_calendar_event", """{"calendar":$ref,"event":$event}""")).map { it.status() })
    }

    @Test
    fun aRequestAnotherPhoneTookIsLeft() = runTest {
        server.answers["/thread/device-requests"] = { "[${request("create_calendar_event", """{"calendar":$ref,"event":$event}""")}]" }
        server.answers[DeviceCalendar.CLAIM] = { "null" }
        calendar.serve(server.transport, "bot", { true }) { true }
        assertEquals(emptyList(), phone.did)
        assertTrue(server.bodies(DeviceCalendar.RESULT).isEmpty())
    }
}
