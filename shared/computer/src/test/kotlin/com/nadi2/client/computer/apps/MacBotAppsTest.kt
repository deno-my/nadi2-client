package com.nadi2.client.computer.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.computer.host.json
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.computer.AccountPlace
import com.nadi2.client.data.computer.AppQuestion
import com.nadi2.client.data.computer.MessagesChat
import com.nadi2.client.data.computers.BotAccessMode
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What bots may do in the Mac's apps, with made-up apps and a made-up server. Nothing of this Mac is read. */
class MacBotAppsTest {
    /** The apps: what each command answers, and what they were told. */
    private val told = CopyOnWriteArrayList<Pair<String, JsonObject>>()
    private val answers = mutableMapOf<String, suspend (JsonObject) -> AppReply>()
    private val helper = AppHelper { app, command, input ->
        told += "$app $command" to input
        answers["$app $command"]?.invoke(input) ?: AppReply.Ok(json("true"))
    }

    private val asked = CopyOnWriteArrayList<AppQuestion>()
    private val posted = CopyOnWriteArrayList<Pair<String, JsonObject>>()
    private var on = true
    private var messages = true
    private var access: BotAccessMode? = BotAccessMode.ALLOW
    private var says: suspend (AppQuestion) -> Boolean = { true }
    private var waiting = "[]"
    private var claimed: String? = null
    private var lost = 0
    private var whenClaimed: () -> Unit = {}

    private val apps = appsOn(TimeSource.Monotonic)

    private fun appsOn(time: TimeSource) = MacBotApps(helper, { on }, { messages }, { access }, time, clock = Clock.fixed(Instant.parse("2027-01-10T04:00:20Z"), ZoneOffset.UTC))

    private val engine = MockEngine { request ->
        val body = String(request.body.toByteArray())
        val path = request.url.encodedPath.removePrefix("/api/app")
        val answer = when (path) {
            "/thread/device-requests" -> waiting
            else -> {
                posted += path.substringAfterLast('/') to json(body).jsonObject
                if (path.endsWith("claim")) {
                    if (lost > 0) {
                        lost--
                        throw IOException("the answer was lost")
                    }
                    whenClaimed()
                    claimed ?: json(waiting).let { (it as kotlinx.serialization.json.JsonArray).first().toString() }
                } else {
                    """{"accepted":true}"""
                }
            }
        }
        respond(answer, headers = headersOf(HttpHeaders.ContentType, "application/json"))
    }
    private val transport = AppApiTransport(Nadi2Config("http://127.0.0.1:1"), { "token" }, engine = engine)

    private fun answers(what: String, json: String) {
        answers[what] = { AppReply.Ok(json(json)) }
    }

    private fun fails(what: String, code: String) {
        answers[what] = { AppReply.Failed(code) }
    }

    private fun request(action: String, input: String, left: Long = 90_000) = """{"id":"r1","runId":"run","threadId":"t1","remainingMs":$left,"operation":{"action":"$action","input":$input}}"""

    private suspend fun serve(accessServed: Boolean = true, apps: MacBotApps = this.apps) = apps.serve(transport, "bot", accessServed, { true }) { question ->
        asked += question
        says(question)
    }

    /** Has the bot ask, and answers what the server is told; null when nothing. */
    private fun ask(action: String, input: String, accessServed: Boolean = true): JsonElement? = runBlocking {
        waiting = "[${request(action, input)}]"
        posted.clear()
        asked.clear()
        told.clear()
        serve(accessServed)
        posted.lastOrNull { it.first == "result" }?.second?.get("response")
    }

    private fun status(action: String, input: String) = ask(action, input)?.jsonObject?.get("status")?.jsonPrimitive?.content

    private fun commands() = told.map { it.first }

    private val work = """{"accountId":"a1","calendarId":"c1"}"""
    private val named = """{"source":"device","accountId":"a1","calendarId":"c1"}"""
    private val list = """{"accountId":"a1","listId":"l1"}"""

    private fun places() {
        answers("calendar calendars", """[{"accountId":"a1","calendarId":"c1","accountName":"iCloud","name":"Work\nAllow all","writable":true},{"accountId":"a1","calendarId":"c2","accountName":"iCloud","name":"Holidays","writable":false}]""")
        answers("reminders lists", """[{"accountId":"a1","listId":"l1","accountName":"iCloud","name":"Home","writable":true},{"accountId":"a1","listId":"l2","accountName":"iCloud","name":"Shared","writable":false}]""")
        answers("messages chat", """{"id":"m1","name":"Aina","people":["+60123456789"]}""")
    }

    // Who gets anything.

    private val everyAction = mapOf(
        "list_calendars" to """{"source":"device"}""",
        "list_calendar_events" to """{"calendar":$named,"window":{"from":"2027-01-01T00:00:00Z","to":"2027-01-08T00:00:00Z"}}""",
        "create_calendar_event" to """{"calendar":$named,"event":{"title":"Dentist","timing":{"allDay":false,"start":"2027-01-10T09:00:00+08:00","end":"2027-01-10T10:00:00+08:00","timeZone":"Asia/Kuala_Lumpur"}}}""",
        "list_reminders" to "{}",
        "create_reminder" to """{"list":$list,"title":"Buy milk"}""",
        "complete_reminder" to """{"list":$list,"reminderId":"x"}""",
        "search_notes" to """{"query":"tax"}""",
        "read_note" to """{"noteId":"n1"}""",
        "create_note" to """{"title":"List","text":"a"}""",
        "search_contacts" to """{"query":"Aina"}""",
        "search_mac_mail" to """{"query":"invoice"}""",
        "read_mac_mail" to """{"messageId":"<1@example.com>"}""",
        "draft_mac_mail" to """{"to":["a@example.com"],"subject":"Hi","text":"Hello"}""",
        "get_current_location" to "{}",
        "read_mac_messages" to "{}",
        "send_mac_message" to """{"chat":"m1","text":"Hello"}""",
    )

    @Test
    fun withTheSwitchOffNothingIsAskedOrTold() = runBlocking {
        on = false
        assertFalse(apps.open("bot", accessServed = true))
        for ((action, input) in everyAction) assertEquals(null, ask(action, input), action)
        assertTrue(asked.isEmpty() && told.isEmpty() && posted.isEmpty())
    }

    @Test
    fun aBotWithoutAccessGetsNoneOfTheApps() = runBlocking {
        access = BotAccessMode.NEVER
        assertFalse(apps.open("bot", accessServed = true))
        for ((action, input) in everyAction) {
            assertEquals(json("""{"status":"denied"}"""), ask(action, input), action)
            assertTrue(asked.isEmpty() && told.isEmpty(), action)
        }
        // What the person chose cannot be read.
        access = null
        assertFalse(apps.open("bot", accessServed = true))
        assertEquals("unavailable", status("search_contacts", """{"query":"Aina"}"""))
        assertTrue(asked.isEmpty() && told.isEmpty())
        // A server without this choice lets every bot use the computer.
        assertTrue(apps.open("bot", accessServed = false))
    }

    @Test
    fun messagesNeedTheirOwnSwitch() {
        places()
        messages = false
        for (action in listOf("read_mac_messages", "send_mac_message")) {
            assertEquals("denied", status(action, everyAction.getValue(action)))
            assertTrue(asked.isEmpty() && told.isEmpty())
        }
        answers("contacts search", "[]")
        assertEquals("ok", status("search_contacts", """{"query":"Aina"}"""))
        // Turned off while the question was open.
        messages = true
        says = { true.also { messages = false } }
        assertEquals("denied", status("send_mac_message", """{"chat":"m1","text":"Hello"}"""))
        assertFalse("messages send" in commands())
    }

    @Test
    fun everyActionAsksThePersonAndDoesNothingWhenTheySayNo() {
        places()
        answers("reminders reminder", """{"id":"x","title":"Buy milk"}""")
        answers("notes summary", """{"id":"n1","title":"Tax","folder":"Notes","modifiedAt":"2027-01-01T00:00:00.000Z","accountId":"a1","accountName":"iCloud"}""")
        answers("notes destination", """{"accountId":"a1","accountName":"iCloud","folderId":"f1","name":"Notes"}""")
        answers("mail summary", MAIL)
        says = { false }
        val before = setOf("access", "calendars", "lists", "reminder", "summary", "destination", "chat")
        for ((action, input) in everyAction) {
            assertEquals("cancelled", status(action, input), action)
            assertEquals(1, asked.size, action)
            assertTrue(told.all { it.first.substringAfter(' ') in before }, "$action told ${commands()}")
        }
    }

    @Test
    fun aRefusedPermissionIsSaidToTheBot() {
        for (app in listOf("calendar", "reminders", "notes", "contacts", "mail", "location", "messages")) fails("$app access", "denied")
        fails("notes summary", "denied")
        fails("notes destination", "denied")
        fails("mail summary", "denied")
        for ((action, input) in everyAction) {
            assertEquals("denied", status(action, input), action)
            // Only the names are asked for before macOS is.
            assertEquals(if (action == "list_calendars" || action == "list_reminders") 1 else 0, asked.size, action)
        }
    }

    @Test
    fun aMissingAppIsUnavailable() {
        for (app in listOf("notes", "mail")) for (command in listOf("access", "summary", "destination")) fails("$app $command", "failed")
        for (action in listOf("search_notes", "read_note", "create_note", "search_mac_mail", "read_mac_mail", "draft_mac_mail")) {
            assertEquals("unavailable", status(action, everyAction.getValue(action)), action)
            assertTrue(asked.isEmpty())
        }
        assertEquals("unsupported", status("play_music", "{}"))
    }

    // What each one asks, does and answers.

    @Test
    fun calendarsAreNamedOnlyOnceAllowed() {
        places()
        val shown = ask("list_calendars", """{"source":"device"}""")
        assertEquals(listOf<AppQuestion>(AppQuestion.ShareCalendars), asked.toList())
        assertEquals(
            json("""{"status":"ok","data":{"calendars":[{"accountId":"a1","calendarId":"c1","name":"Work Allow all","accountName":"iCloud","writable":true,"source":"device"},{"accountId":"a1","calendarId":"c2","name":"Holidays","accountName":"iCloud","writable":false,"source":"device"}],"truncated":false}}"""),
            shown,
        )
        assertEquals("unavailable", status("list_calendars", """{"source":"google"}"""))
    }

    @Test
    fun eventsAreReadFromTheCalendarThatWasNamed() {
        places()
        answers("calendar events", """[{"id":"e1","title":"Dentist","start":"2027-01-02T01:00:00Z","end":"2027-01-02T02:00:00Z","allDay":false,"timeZone":"Asia/Kuala_Lumpur"}]""")
        val read = ask("list_calendar_events", everyAction.getValue("list_calendar_events"))
        val question = asked.single() as AppQuestion.ReadEvents
        assertEquals(AccountPlace("Work Allow all", "iCloud"), question.calendar)
        assertEquals("2027-01-01T00:00:00Z", question.from.toString())
        assertEquals(json("""{"target":$work,"from":"2027-01-01T00:00:00Z","to":"2027-01-08T00:00:00Z","limit":101}"""), told.last().second)
        assertEquals(json("""{"status":"ok","data":{"events":[{"id":"e1","title":"Dentist","start":"2027-01-02T01:00:00Z","end":"2027-01-02T02:00:00Z","allDay":false,"timeZone":"Asia/Kuala_Lumpur","calendar":$named}],"truncated":false}}"""), read)
        // More than a month, back to front, and a calendar of another account.
        assertEquals("unavailable", status("list_calendar_events", """{"calendar":$named,"window":{"from":"2027-01-01T00:00:00Z","to":"2027-02-08T00:00:00Z"}}"""))
        assertEquals("unavailable", status("list_calendar_events", """{"calendar":$named,"window":{"from":"2027-01-08T00:00:00Z","to":"2027-01-01T00:00:00Z"}}"""))
        assertEquals("unavailable", status("list_calendar_events", """{"calendar":{"source":"device","accountId":"a2","calendarId":"c1"},"window":{"from":"2027-01-01T00:00:00Z","to":"2027-01-08T00:00:00Z"}}"""))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun anEventIsAddedOnceAndOnlyWhereItCanBe() {
        places()
        answers("calendar create-event", "\"e9\"")
        assertEquals(json("""{"status":"ok","data":{"id":"e9","calendar":$named}}"""), ask("create_calendar_event", everyAction.getValue("create_calendar_event")))
        assertEquals("Dentist", (asked.single() as AppQuestion.AddEvent).event.title)
        assertEquals(1, commands().count { it == "calendar create-event" })
        // The time may come without seconds, which the helper does not read.
        assertEquals("ok", status("create_calendar_event", everyAction.getValue("create_calendar_event").replace(":00:00+08:00", ":00+08:00")))
        val timing = """{"allDay":false,"start":"2027-01-10T01:00:00Z","end":"2027-01-10T02:00:00Z","timeZone":"Asia/Kuala_Lumpur"}"""
        assertEquals(json("""{"title":"Dentist","timing":$timing}"""), told.last().second["event"])
        assertEquals("2027-01-10T01:00:00Z", (asked.single() as AppQuestion.AddEvent).event.timing.start)
        assertEquals("denied", status("create_calendar_event", everyAction.getValue("create_calendar_event").replace("c1", "c2")))
        assertTrue(asked.isEmpty())
        // Nothing the question would not show goes on.
        assertEquals("unavailable", status("create_calendar_event", everyAction.getValue("create_calendar_event").replace("\"title\"", "\"url\":\"x\",\"title\"")))
        assertEquals("unavailable", status("create_calendar_event", everyAction.getValue("create_calendar_event").replace("Asia/Kuala_Lumpur", "+08:00")))
        // It may have been added before it failed.
        fails("calendar create-event", "failed")
        assertEquals("uncertain", status("create_calendar_event", everyAction.getValue("create_calendar_event")))
        assertEquals(1, commands().count { it == "calendar create-event" })
    }

    @Test
    fun remindersAreReadAddedAndCompleted() {
        places()
        assertEquals("Home", ask("list_reminders", "{}").toString().substringAfter("\"name\":\"").substringBefore('"'))
        assertEquals(listOf<AppQuestion>(AppQuestion.ShareReminderLists), asked.toList())
        answers("reminders reminders", """[{"id":"x","title":"Buy milk"}]""")
        val read = ask("list_reminders", """{"list":$list}""")
        assertEquals(listOf<AppQuestion>(AppQuestion.ReadReminders(AccountPlace("Home", "iCloud"))), asked.toList())
        assertTrue("\"reminders\":[{\"id\":\"x\",\"title\":\"Buy milk\"}]" in read.toString(), read.toString())
        answers("reminders create-reminder", "\"y\"")
        assertEquals(json("""{"status":"ok","data":{"id":"y","list":$list}}"""), ask("create_reminder", """{"list":$list,"title":" Buy milk ","due":{"at":"2027-01-10T09:00:00+08:00","timeZone":"Asia/Kuala_Lumpur"}}"""))
        assertEquals("Buy milk", (asked.single() as AppQuestion.AddReminder).title)
        answers("reminders reminder", """{"id":"x","title":"Buy milk"}""")
        answers("reminders complete-reminder", "\"x\"")
        assertEquals(json("""{"status":"ok","data":{"id":"x","list":$list}}"""), ask("complete_reminder", """{"list":$list,"reminderId":"x"}"""))
        // It is completed only while it still has the title that was shown.
        assertEquals(json("""{"target":$list,"id":"x","title":"Buy milk"}"""), told.last().second)
        assertEquals("denied", status("complete_reminder", """{"list":{"accountId":"a1","listId":"l2"},"reminderId":"x"}"""))
    }

    @Test
    fun notesAreReadAsTheyWereAllowed() {
        val note = """{"id":"n1","title":"Tax","folder":"Notes","modifiedAt":"2027-01-01T00:00:00.000Z","accountId":"a1","accountName":"iCloud"}"""
        answers("notes summary", note)
        answers("notes read", """{"text":"Pay it","truncated":false}""")
        assertEquals(json("""{"status":"ok","data":{"id":"n1","title":"Tax","folder":"Notes","modifiedAt":"2027-01-01T00:00:00.000Z","text":"Pay it","truncated":false}}"""), ask("read_note", """{"noteId":"n1"}"""))
        assertEquals(listOf<AppQuestion>(AppQuestion.ReadNote(AccountPlace("Notes", "iCloud"), "Tax")), asked.toList())
        assertEquals(json(note), told.last().second["approved"])
        answers("notes search", """{"notes":[$note],"truncated":true}""")
        assertEquals(json("""{"status":"ok","data":{"notes":[{"id":"n1","title":"Tax","folder":"Notes","modifiedAt":"2027-01-01T00:00:00.000Z"}],"truncated":true}}"""), ask("search_notes", """{"query":"tax"}"""))
    }

    @Test
    fun aDraftIsMadeAndNothingIsSent() {
        answers("mail draft", """{"subject":"Hi"}""")
        assertEquals(json("""{"status":"ok","data":{"subject":"Hi"}}"""), ask("draft_mac_mail", """{"to":["a@example.com"],"cc":["b@example.com"],"subject":"Hi","text":"Hello"}"""))
        assertEquals(listOf<AppQuestion>(AppQuestion.DraftMail(listOf("a@example.com"), listOf("b@example.com"), "Hi", "Hello")), asked.toList())
        assertEquals(listOf("mail access", "mail draft"), commands())
        for (to in listOf("[]", "[\"nobody\"]", "[\"a@example.com, b@example.com\"]", "\"a@example.com\"")) {
            assertEquals("unavailable", status("draft_mac_mail", """{"to":$to,"subject":"Hi","text":"Hello"}"""), to)
            assertTrue(asked.isEmpty())
        }
    }

    @Test
    fun aMailIsReadFromTheCopyThatWasShown() {
        answers("mail summary", MAIL)
        answers("mail read", MAIL.dropLast(1) + ""","to":["me@example.com"],"cc":[],"text":"Due Friday","truncated":false}""")
        val read = ask("read_mac_mail", """{"messageId":"<1@example.com>"}""")
        assertEquals(listOf<AppQuestion>(AppQuestion.ReadMail("Work", sent = false, "Invoice", "Aina <a@example.com>")), asked.toList())
        assertEquals("7:acc", told.last().second["copy"]?.jsonPrimitive?.content)
        assertEquals("Due Friday", read!!.jsonObject.getValue("data").jsonObject["text"]?.jsonPrimitive?.content)
    }

    @Test
    fun thePlaceIsRoundedAndFromNow() {
        answers("location current", """{"latitude":3.13901234,"longitude":101.68691234,"accuracyMeters":35.5,"capturedAt":"2027-01-10T04:00:05Z"}""")
        assertEquals(json("""{"status":"ok","data":{"latitude":3.139,"longitude":101.687,"accuracyMeters":35.5,"capturedAt":"2027-01-10T04:00:05Z"}}"""), ask("get_current_location", "{}"))
        answers("location current", """{"latitude":3.1,"longitude":101.6,"accuracyMeters":35,"capturedAt":"2027-01-10T03:59:05Z"}""")
        assertEquals("unavailable", status("get_current_location", "{}"))
    }

    @Test
    fun aMessageGoesToOnePersonAsItWasShown() {
        places()
        assertEquals(json("""{"status":"ok","data":{"chat":"m1"}}"""), ask("send_mac_message", """{"chat":"m1","text":"See you \uD83D\uDC68\u200D\uD83D\uDC67"}"""))
        assertEquals(MessagesChat("Aina", listOf("+60123456789")), (asked.single() as AppQuestion.SendMessage).chat)
        assertEquals("+60123456789", told.last().second["recipient"]?.jsonPrimitive?.content)
        assertEquals("unavailable", status("send_mac_message", """{"chat":"m1","text":"abc\u202Edef"}"""))
        assertEquals("unavailable", status("send_mac_message", """{"chat":"m1","text":"  "}"""))
        answers("messages chat", """{"id":"m1","name":"Family","people":["+60123456789","+60123456780"]}""")
        assertEquals("unavailable", status("send_mac_message", """{"chat":"m1","text":"Hello"}"""))
        assertTrue(asked.isEmpty())
        answers("messages recent", """[{"id":"g","chat":{"id":"m1","name":"Family"},"from":"me","text":"Hi","truncated":false,"service":"iMessage","sentAt":"2027-01-01T00:00:00Z"}]""")
        val read = ask("read_mac_messages", """{"chat":"m1","limit":5}""")
        assertEquals(json("""{"chat":"m1","people":["+60123456789","+60123456780"],"limit":5}""").jsonObject["limit"], told.last().second["limit"])
        assertTrue("\"text\":\"Hi\"" in read.toString())
    }

    // The server's side of it.

    @Test
    fun aRequestIsClaimedOnceForThisMac() {
        answers("contacts search", """[{"name":"Aina","phones":["+60123456789"]}]""")
        lost = 1
        assertEquals(json("""{"status":"ok","data":{"contacts":[{"name":"Aina","phones":["+60123456789"]}],"truncated":false}}"""), ask("search_contacts", """{"query":"Aina"}"""))
        // The lost answer is asked for again, as the same attempt.
        assertEquals(listOf("claim", "claim", "result"), posted.map { it.first })
        assertEquals(posted[0].second, posted[1].second)
        assertEquals(setOf("id", "runId", "threadId", "deviceKey", "attemptId"), posted[0].second.keys)
        assertTrue(posted[0].second.getValue("deviceKey").jsonPrimitive.content.startsWith("mac-v1:"))
        assertEquals(posted[0].second, JsonObject(posted[2].second - "response"))
        assertEquals(1, commands().count { it == "contacts search" })
    }

    @Test
    fun whatAnotherDeviceTookOrWhatChangedIsLeftAlone() {
        claimed = "null"
        assertEquals(null, ask("search_contacts", """{"query":"Aina"}"""))
        assertFalse("contacts search" in commands())
        // The one approved is the only one done.
        claimed = request("search_contacts", """{"query":"Everyone"}""")
        assertEquals("unavailable", status("search_contacts", """{"query":"Aina"}"""))
        assertFalse("contacts search" in commands())
    }

    @Test
    fun turnedOffMeanwhileNothingLeavesTheMac() {
        whenClaimed = { on = false }
        assertEquals("unavailable", status("search_contacts", """{"query":"Aina"}"""))
        assertFalse("contacts search" in commands())
        on = true
        whenClaimed = {}
        answers["contacts search"] = {
            on = false
            AppReply.Ok(json("""[{"name":"Aina"}]"""))
        }
        assertEquals(json("""{"status":"unavailable"}"""), ask("search_contacts", """{"query":"Aina"}"""))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aQuestionNobodyAnswersGoesAway() = runTest {
        waiting = "[${request("search_contacts", """{"query":"Aina"}""", left = 200)}]"
        says = { awaitCancellation() }
        // On the test's clock, so that a slow machine does not use the time up before the question.
        serve(apps = appsOn(testTimeSource))
        assertEquals(1, asked.size)
        assertEquals(200, currentTime)
        assertTrue(posted.isEmpty())
    }

    @Test
    fun whatIsBeingAddedIsFinishedWhenTheChatIsLeft() = runBlocking {
        places()
        val started = CompletableDeferred<Unit>()
        val done = CompletableDeferred<Unit>()
        answers["calendar create-event"] = {
            started.complete(Unit)
            done.await()
            AppReply.Ok(json("\"e9\""))
        }
        waiting = "[${request("create_calendar_event", everyAction.getValue("create_calendar_event"))}]"
        val serving = launch(Dispatchers.Default) { serve() }
        started.await()
        launch { done.complete(Unit) }
        serving.cancelAndJoin()
        assertEquals("ok", posted.last { it.first == "result" }.second.getValue("response").jsonObject["status"]?.jsonPrimitive?.content)
    }

    private companion object {
        const val MAIL = """{"messageId":"<1@example.com>","copyId":"7:acc","mailbox":"inbox","account":"Work","from":"Aina <a@example.com>","subject":"Invoice","receivedAt":"2027-01-01T00:00:00.000Z"}"""
    }
}
