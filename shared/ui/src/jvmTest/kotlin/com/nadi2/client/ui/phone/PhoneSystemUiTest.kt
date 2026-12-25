package com.nadi2.client.ui.phone

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.notify.SystemNotifier
import com.nadi2.client.data.phone.Arrival
import com.nadi2.client.data.phone.Arrivals
import com.nadi2.client.data.phone.DeviceCalendar
import com.nadi2.client.data.phone.EventDraft
import com.nadi2.client.data.phone.HomeShelf
import com.nadi2.client.data.phone.InMemorySharedFolder
import com.nadi2.client.data.phone.PhoneCalendar
import com.nadi2.client.data.phone.PhoneCalendars
import com.nadi2.client.data.phone.PhoneEvent
import com.nadi2.client.data.phone.PhoneReminder
import com.nadi2.client.data.phone.ReminderDue
import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.ui.ChatTimeLabels
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn

/** What comes into the home from the iPhone's own places, and what it leaves there. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PhoneSystemUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val arrivals = Arrivals()
    private val folder = InMemorySharedFolder()
    private val kept = CopyOnWriteArrayList<String>()
    private val did = CopyOnWriteArrayList<String>()
    private val front = MutableStateFlow(true)

    /** Requests that change something: path and body. */
    private val posted = CopyOnWriteArrayList<Pair<String, String>>()
    private val calendar = """"calendar":{"source":"device","accountId":"icloud","calendarId":"c1"}"""
    private var request = request("create_calendar_event", """$calendar,"event":{"title":"Tasting","timing":{"allDay":false,"start":"2026-12-29T02:00:00Z","end":"2026-12-29T03:00:00Z","timeZone":"Asia/Kuala_Lumpur"}}""")

    /** How the app writes dates here. */
    private var labels = ChatTimeLabels()

    private fun request(action: String, input: String) = """{"id":"q1","runId":"r","threadId":"t","remainingMs":60000,"operation":{"action":"$action","input":{$input}}}"""

    private val calendars = object : PhoneCalendars {
        override suspend fun allowed(reminders: Boolean) = true

        override suspend fun calendars(reminders: Boolean) = listOf(PhoneCalendar("icloud", "c1", "Work", "iCloud", writable = true))

        override suspend fun events(calendar: PhoneCalendar, from: Instant, to: Instant, atMost: Int) = emptyList<PhoneEvent>()

        override suspend fun addEvent(calendar: PhoneCalendar, draft: EventDraft): String = "new".also { did += draft.title }

        override suspend fun reminders(list: PhoneCalendar) = emptyList<PhoneReminder>()

        override suspend fun addReminder(list: PhoneCalendar, title: String, notes: String?, due: ReminderDue?) = "new"

        override suspend fun completeReminder(list: PhoneCalendar, id: String) = id
    }

    private fun bot(id: String, name: String) = """{"id":"$id","spaceId":"home","name":"$name","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-24T01:00:00Z"}"""

    private fun home(chat: String? = null, routes: List<ServerRoute> = emptyList(), test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        var asks = 1
        val engine = MockEngine { asked ->
            val path = asked.url.encodedPath.removePrefix("/api/app")
            if (asked.method.value == "POST") posted += path to asked.body.toByteArray().decodeToString()
            val answer = when (path) {
                "/openapi.json" -> routes.joinToString(",", """{"openapi":"3.1.0","paths":{""", "}}") { """"${it.path}":{"${it.method.lowercase()}":{}}""" }
                "/spaces" -> """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,"hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[${bot("a", "Writer")},${bot("b", "Planner")}]}]}"""
                "/thread" -> """{"threadId":"t","botId":"${asked.url.parameters["botId"]}","cursor":5,"olderCursor":null,"messages":[{"id":"m1","threadId":"t","seq":1,"role":"bot","botId":"a","runId":"r","createdAt":"2026-12-24T01:10:00.000Z","blocks":[{"kind":"text","text":"Chat ${asked.url.parameters["botId"]}"}]}],"activeRuns":[]}"""
                "/thread/device-requests" -> if (asks-- > 0) "[$request]" else "[]"
                DeviceCalendar.CLAIM -> request
                DeviceCalendar.RESULT -> """{"accepted":true}"""
                "/files" -> """{"id":"f1","name":"trip.png","mimeType":"image/png","size":3}"""
                else -> null
            }
            when {
                path.endsWith("/events") -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                answer != null -> respond(answer, HttpStatusCode.OK, json)
                else -> respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
            }
        }
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        val signedIn = runBlocking {
            tokens.saveToken(config, "t")
            session.restore()
            session.state.value as SessionState.SignedIn
        }
        val phone = PhoneSystem(BotShelf(folder, png = { byteArrayOf(1) }, reload = {}), arrivals, calendar = DeviceCalendar(calendars), onWordsKept = kept::add)
        setContent {
            CompositionLocalProvider(LocalPhoneSystem provides phone) {
                labels = chatTimeLabels()
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                    Box(Modifier.requiredSize(390.dp, 700.dp)) {
                        HomeScreen(session, signedIn, start = HomeStart(chatWithBot = chat), notifications = AppNotifications(front, SystemNotifier.None))
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 10_000) { shows(chat?.let { "Chat $it" } ?: "Writer") }
        test()
    }

    private fun ComposeUiTest.shows(text: String) = onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 10_000) { shows(text) }

    @Test
    fun whatIsSharedOpensItsChatWithTheFilesAndSendsNothing() = home {
        arrivals.add(Arrival("b", "home", "Look at these", listOf(AttachmentFile("trip.png", "image/png", BytesUploadBody(byteArrayOf(1, 2, 3))))))
        waitFor("Chat b")
        waitFor("Look at these")
        waitUntil(timeoutMillis = 10_000) { posted.any { it.first == "/files" } }
        waitForIdle()
        assertEquals(emptyList(), arrivals.waiting.value)
        assertEquals(emptyList(), posted.filter { it.first.startsWith("/thread/send") })
    }

    @Test
    fun wordsSiriCouldNotSendWaitInTheirChatWithoutOpeningIt() = home(chat = "a") {
        front.value = false
        arrivals.add(Arrival("b", "home", "Move the tasting", opens = false, key = "k1"))
        waitForIdle()
        assertEquals(emptyList(), kept.toList(), "They are not let go of while the app can be closed at any time")
        front.value = true
        waitUntil(timeoutMillis = 10_000) { kept.toList() == listOf("k1") }
        assertTrue(shows("Chat a"))
        arrivals.add(Arrival("b", "home", "and call me"))
        waitFor("Chat b")
        waitFor("Move the tasting\nand call me")
    }

    @Test
    fun aBotThatIsGoneTakesNothing() = home {
        var discarded = false
        arrivals.add(Arrival("gone", null, "Hi", listOf(AttachmentFile("a.png", "image/png", BytesUploadBody(byteArrayOf(1)), discard = { discarded = true }))))
        waitUntil(timeoutMillis = 10_000) { discarded }
        assertEquals(emptyList(), arrivals.waiting.value)
        assertTrue(shows("Writer"))
    }

    @Test
    fun theWidgetsGetTheBotsOfTheList() = home {
        waitUntil(timeoutMillis = 10_000) { folder.read(BotShelf.FILE) != null }
        val shelf = Nadi2Json.decodeFromString(HomeShelf.serializer(), folder.read(BotShelf.FILE)!!.decodeToString())
        assertEquals(setOf("Writer", "Planner"), shelf.bots.map { it.name }.toSet())
        assertTrue(shelf.bots.all { it.picture != null && it.spaceName == "Home" })
    }

    @Test
    fun aBotAsksBeforeItAddsAnEvent() = home(chat = "a", routes = listOf(ServerRoute.DEVICE_REQUESTS)) {
        waitFor("Add calendar event?")
        assertTrue(shows("Tasting") && shows("Work") && shows("Asia/Kuala_Lumpur"))
        assertEquals(emptyList(), did.toList())
        onNodeWithText("Add").performClick()
        waitUntil(timeoutMillis = 10_000) { posted.any { it.first == DeviceCalendar.RESULT } }
        assertEquals(listOf("Tasting"), did.toList())
        assertTrue("\"ok\"" in posted.last { it.first == DeviceCalendar.RESULT }.second)
    }

    /** What a bot asks when it wants the events from the midnight [first] starts at to the one [end] starts at. */
    private fun reading(first: LocalDate, end: LocalDate): String {
        fun midnight(day: LocalDate) = day.atStartOfDayIn(TimeZone.currentSystemDefault())
        return request("list_calendar_events", """$calendar,"window":{"from":"${midnight(first)}","to":"${midnight(end)}"}""")
    }

    private fun day(date: LocalDate) = labels.date(date, withYear = true)

    @Test
    fun aBotSaysWhichDatesItWantsToRead() {
        request = reading(LocalDate(2026, 12, 1), LocalDate(2027, 1, 1))
        home(chat = "a", routes = listOf(ServerRoute.DEVICE_REQUESTS)) {
            waitFor("Read calendar events?")
            onNodeWithText("Work\niCloud\n${day(LocalDate(2026, 12, 1))} to ${day(LocalDate(2026, 12, 31))}").assertExists()
        }
    }

    @Test
    fun aSingleDayToReadIsNamedOnce() {
        request = reading(LocalDate(2026, 12, 29), LocalDate(2026, 12, 30))
        home(chat = "a", routes = listOf(ServerRoute.DEVICE_REQUESTS)) {
            waitFor("Read calendar events?")
            onNodeWithText("Work\niCloud\n${day(LocalDate(2026, 12, 29))}").assertExists()
        }
    }

    @Test
    fun aServerWithoutTheRouteNeverAsks() = home(chat = "a") {
        waitForIdle()
        assertTrue(!shows("Add calendar event?"))
        assertEquals(emptyList(), posted.filter { it.first.startsWith("/thread/device-requests") })
    }
}
