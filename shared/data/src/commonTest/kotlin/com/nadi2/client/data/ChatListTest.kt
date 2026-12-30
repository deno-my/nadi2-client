package com.nadi2.client.data

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.api.app.SpacesListResponse
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class ChatListTest {
    private fun bot(id: String, name: String, updatedAt: String, pinned: Boolean = false, parent: String? = null, preview: String = "") = """
        {"id":"$id","spaceId":"s","name":"$name","title":"","color":"#3EC5A8","notifyOnFinish":false,"pinned":$pinned,
         "sectionId":null,"unread":false,"parentBotId":${parent?.let { "\"$it\"" } ?: "null"},"preview":"$preview",
         "status":"idle","updatedAt":"$updatedAt"}
    """.trimIndent()

    private fun group(id: String, name: String, updatedAt: String, pinned: Boolean = false) = """
        {"id":"$id","spaceId":"s","name":"$name","pinned":$pinned,"sectionId":null,
         "members":[{"botId":"b1","name":"A","color":"#F5A03C"}],"preview":"hi","unread":true,"updatedAt":"$updatedAt"}
    """.trimIndent()

    private fun space(id: String, name: String, bots: List<String>, groups: List<String>) = """
        {"id":"$id","name":"$name","isDefault":false,"hasContent":true,"bots":[${bots.joinToString(",")}],
         "groups":[${groups.joinToString(",")}],"externalConversations":[],"botSections":[]}
    """.trimIndent()

    private val spacesJson = """
        {"current":{"id":"work","name":"Work","bots":[],"groups":[],"externalConversations":[],"botSections":[]},
         "spaces":[
           ${space("home", "Home", listOf(bot("h1", "Helper", "2026-12-01T00:00:00Z")), emptyList())},
           ${space(
        "work",
        "Work",
        listOf(
            bot("b1", "Chief of Staff", "2026-12-09T07:42:00Z", preview = "daily plan sent,\\nOakridge brief"),
            bot("b2", "Customer Care", "2026-12-09T09:40:00Z"),
            bot("b3", "Pinned Bot", "2026-11-01T00:00:00Z", pinned = true),
            bot("b4", "Sub agent", "2026-12-09T10:00:00Z", parent = "b1"),
        ),
        listOf(group("g1", "Launch team", "2026-12-09T08:00:00Z")),
    )}
         ]}
    """.trimIndent()

    @Test
    fun theAvatarSetTheServerNamesChangesNothing() {
        val json = spacesJson
            .replaceFirst("\"name\":\"Customer Care\"", "\"name\":\"Customer Care\",\"avatarSet\":\"nadi2\"")
            .replaceFirst("\"name\":\"A\"", "\"name\":\"A\",\"avatarSet\":\"nadi2\"")
        fun read(answer: String) = ChatList.from(Nadi2Json.decodeFromString(SpacesListResponse.serializer(), answer)).spaces
        assertEquals(read(spacesJson), read(json))
    }

    @Test
    fun mixesBotsAndGroupsPinnedFirstThenNewest() {
        val list = ChatList.from(Nadi2Json.decodeFromString(SpacesListResponse.serializer(), spacesJson))

        assertEquals(listOf("Work", "Home"), list.spaces.map { it.title })
        assertTrue(list.spaces[0].isCurrent)
        val rows = list.spaces[0].rows
        assertEquals(listOf("Pinned Bot", "Sub agent", "Customer Care", "Launch team", "Chief of Staff"), rows.map { it.name })
        assertEquals(ChatRow.Kind.GROUP, rows[3].kind)
        assertEquals(listOf("#F5A03C"), rows[3].memberColors)
        assertEquals(listOf("b1"), rows[3].memberIds)
        assertEquals("daily plan sent, Oakridge brief", rows[4].preview)
        // A bot another bot created (it has a parentBotId) is listed like any other bot, by pin and recency.
    }

    /** A member's own status is about all of its chats, so only the group's says that somebody works there. */
    @Test
    fun aGroupWorksOnlyWhenItsOwnStatusSaysSo() {
        fun row(more: String) = ChatList.from(
            Nadi2Json.decodeFromString(
                SpacesListResponse.serializer(),
                spacesJson.replaceFirst("\"color\":\"#F5A03C\"}", "\"color\":\"#F5A03C\",\"status\":\"running\"}").replaceFirst("\"preview\":\"hi\"", "\"preview\":\"hi\"$more"),
            ),
        ).row(ChatRow.Kind.GROUP, "g1")!!
        assertEquals(false to false, row("").run { working to waiting })
        assertEquals(false to false, row(""","threadStatus":"idle"""").run { working to waiting })
        for (status in listOf("queued", "leased", "running")) assertEquals(true to false, row(""","threadStatus":"$status"""").run { working to waiting })
        for (status in listOf("waiting_input", "waiting_takeover")) assertEquals(false to true, row(""","threadStatus":"$status"""").run { working to waiting })
    }

    @Test
    fun aGroupSaysHowLongItIsSnoozed() {
        val json = spacesJson.replaceFirst("\"preview\":\"hi\"", "\"preview\":\"hi\",\"snoozedUntil\":\"2026-12-13T01:00:00Z\"")
        val row = ChatList.from(Nadi2Json.decodeFromString(SpacesListResponse.serializer(), json)).row(ChatRow.Kind.GROUP, "g1")!!
        assertEquals(Instant.parse("2026-12-13T01:00:00Z"), row.snoozedUntil)
    }

    @Test
    fun aBotAnotherBotCreatedKeepsItsSection() {
        val json = """
            {"current":{"id":"work","name":"Work","bots":[],"groups":[],"externalConversations":[],"botSections":[]},
             "spaces":[{"id":"work","name":"Personal","isDefault":true,"hasContent":true,"groups":[],"externalConversations":[],
               "bots":[${bot("b1", "Chief", "2026-12-09T07:42:00Z")},${bot("otto", "Otto", "2026-12-09T10:00:00Z", parent = "b1").replace("\"sectionId\":null", "\"sectionId\":\"sec-work\"")}],
               "botSections":[{"id":"sec-work","name":"Work","position":0,"createdAt":"2026-12-01T00:00:00Z","updatedAt":"2026-12-01T00:00:00Z"}]}]}
        """.trimIndent()
        val space = ChatList.from(Nadi2Json.decodeFromString(SpacesListResponse.serializer(), json)).spaces.single()
        assertEquals(listOf("Work"), space.sections.map { it.name })
        assertEquals("sec-work", space.rows.single { it.name == "Otto" }.sectionId)
    }

    @Test
    fun aBotSaysWhetherEachPersonHasAChatOfTheirOwn() {
        fun privateChat(mode: String) = ChatList.from(Nadi2Json.decodeFromString(SpacesListResponse.serializer(), spacesWith("idle").replace("\"status\":\"idle\"", "\"status\":\"idle\"$mode")))
            .spaces.flatMap { it.rows }.first { it.id == "b1" }.privateChat
        assertEquals(listOf(true, false, false), listOf(privateChat(",\"conversationMode\":\"private\""), privateChat(",\"conversationMode\":\"shared\""), privateChat("")))
    }

    private fun spacesWith(status: String) = """
        {"current":{"id":"work","name":"Work","bots":[],"groups":[],"externalConversations":[],"botSections":[]},
         "spaces":[${space("work", "Work", listOf(bot("b1", "Nadi", "2026-12-09T07:42:00Z").replace("\"idle\"", "\"$status\"")), listOf(group("g1", "Launch team", "2026-12-09T08:00:00Z")))}]}
    """.trimIndent()

    @Test
    fun aBotInLineStartingOrRunningIsWorking() {
        fun working(status: String) = ChatList.from(Nadi2Json.decodeFromString(SpacesListResponse.serializer(), spacesWith(status)))
            .spaces.single().rows.associate { it.id to it.working }

        for (status in listOf("queued", "leased", "running")) assertEquals(mapOf("g1" to false, "b1" to true), working(status), status)
        for (status in listOf("idle", "waiting_input", "waiting_takeover", "failed", "something new")) {
            assertEquals(mapOf("g1" to false, "b1" to false), working(status), status)
        }
    }

    /** A store whose `/spaces` answers come from [answer], with the sender's end of its live event stream. */
    private fun kotlinx.coroutines.test.TestScope.liveStore(answer: () -> String): Pair<ChatListStore, io.ktor.utils.io.ByteChannel> {
        val events = io.ktor.utils.io.ByteChannel(autoFlush = true)
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                if (request.url.encodedPath == "/api/app/spaces") {
                    respond(answer(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                } else if (request.url.encodedPath == "/api/app/notifications/events") {
                    respond(events, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                } else {
                    respond("", HttpStatusCode.NotFound)
                }
            }
        }
        val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)
        return ChatListStore({ transport }, backgroundScope, refreshDebounceMillis = 100) to events
    }

    private fun ChatListStore.working() = state.value.list.spaces.single().rows.first { it.id == "b1" }.working

    @Test
    fun theWorkingMarkFollowsTheRunSignals() = runTest {
        var status = "idle"
        val (store, events) = liveStore { spacesWith(status) }
        store.start()
        runCurrent()
        assertEquals(false, store.working())

        for (next in listOf("running", "waiting_input", "running", "idle")) {
            status = next
            events.writeStringUtf8("data: {\"type\":\"runs\"}\n\n")
            runCurrent()
            advanceTimeBy(150)
            runCurrent()
            assertEquals(next == "running", store.working(), next)
        }
        store.stop()
    }

    @Test
    fun aChangeOfABoardOrAPinIsPassedOn() = runTest {
        val (store, events) = liveStore { spacesWith("idle") }
        var heard = 0
        backgroundScope.launch { store.boardChanges.collect { heard++ } }
        store.start()
        runCurrent()
        assertEquals(0, heard, "the first connection is no change")
        for (type in listOf("collections", "pins", "runs", "somethingNew")) {
            events.writeStringUtf8("data: {\"type\":\"$type\"}\n\n")
            runCurrent()
        }
        assertEquals(2, heard)
        store.stop()
    }

    @Test
    fun aCardThatMayWaitOrBeAnsweredIsPassedOn() = runTest {
        val (store, events) = liveStore { spacesWith("idle") }
        var heard = 0
        backgroundScope.launch { store.cardChanges.collect { heard++ } }
        store.start()
        runCurrent()
        assertEquals(0, heard, "the first connection is no change")
        for (type in listOf("runs", "alert", "collections", "somethingNew")) {
            events.writeStringUtf8("data: {\"type\":\"$type\"}\n\n")
            runCurrent()
        }
        assertEquals(2, heard)
        store.stop()
    }

    @Test
    fun storeLoadsAndReloadsOnAChangeSignal() = runTest {
        var spacesCalls = 0
        val sse = headersOf(HttpHeaders.ContentType, "text/event-stream")
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
            when (request.url.encodedPath) {
                "/api/app/spaces" -> {
                    spacesCalls++
                    respond(spacesJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
                "/api/app/notifications/events" -> respond(
                    ByteReadChannel("data: {\"type\":\"heartbeat\"}\n\ndata: {\"type\":\"roster\"}\n\n"),
                    HttpStatusCode.OK,
                    sse,
                )
                else -> respond("", HttpStatusCode.NotFound)
            }
            }
        }
        val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)
        val store = ChatListStore({ transport }, backgroundScope, refreshDebounceMillis = 100)

        store.start()
        runCurrent()
        advanceTimeBy(150)
        runCurrent()

        assertEquals(2, spacesCalls)
        assertEquals(5, store.state.value.list.spaces[0].rows.size)
        assertEquals(false, store.state.value.loading)
        store.stop()
    }

    private val emptyJson = """
        {"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},
         "spaces":[${space("home", "Home", emptyList(), emptyList())}]}
    """.trimIndent()

    /** A server whose `/spaces` answers come from [spaces] in turn and whose event stream [streamUp] decides. */
    private fun kotlinx.coroutines.test.TestScope.storeOn(
        spaces: MutableList<() -> io.ktor.client.engine.mock.MockRequestHandleScope.() -> io.ktor.client.request.HttpResponseData>,
        streamUp: () -> Boolean = { true },
    ): ChatListStore {
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                when (request.url.encodedPath) {
                    "/api/app/spaces" -> (if (spaces.size > 1) spaces.removeAt(0) else spaces[0])().invoke(this)
                    "/api/app/notifications/events" -> if (streamUp()) {
                        // Left open, as a live stream is.
                        respond(io.ktor.utils.io.ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                    } else {
                        throw IllegalStateException("connection refused")
                    }
                    else -> respond("", HttpStatusCode.NotFound)
                }
            }
        }
        val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)
        return ChatListStore({ transport }, backgroundScope, refreshDebounceMillis = 100)
    }

    private val ok: () -> io.ktor.client.engine.mock.MockRequestHandleScope.() -> io.ktor.client.request.HttpResponseData =
        { { respond(spacesJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) } }
    private val down: () -> io.ktor.client.engine.mock.MockRequestHandleScope.() -> io.ktor.client.request.HttpResponseData =
        { { throw IllegalStateException("connection refused") } }

    @Test
    fun saysWhenItTriesAgainAndTriesAtOnceForSomeoneWhoComesBack() = runTest {
        var up = true
        var reads = 0
        val lists = mutableListOf(ok, { reads++; if (up) ok() else down() })
        val store = storeOn(lists, streamUp = { up })
        store.reconnect()
        assertEquals(2, lists.size, "nothing to do while the server is reached")
        up = false
        store.start()
        runCurrent()
        assertEquals(false, store.state.value.offline, "it may be back in a moment")
        advanceTimeBy(OfflineNotice.GRACE_MILLIS + 100)
        runCurrent()
        assertTrue(store.state.value.offline)
        assertEquals(false, store.state.value.trying, "it waits for the next try")
        assertEquals(0, reads)

        up = true
        store.reconnect()
        runCurrent()
        assertEquals(false, store.state.value.offline)
        assertEquals(false, store.state.value.trying)
        store.stop()
    }

    @Test
    fun unreachableServerKeepsTheLastListAndShowsOffline() = runTest {
        val store = storeOn(mutableListOf(ok, down))
        store.refresh()
        assertEquals(false, store.state.value.unreachable)
        store.refresh(userInitiated = true)

        val state = store.state.value
        assertTrue(state.unreachable)
        assertTrue(state.offline)
        assertEquals(false, state.refreshing)
        assertEquals(null, state.error)
        // The list loaded before is still shown.
        assertEquals(5, state.list.spaces[0].rows.size)
        assertEquals(false, state.empty)
    }

    @Test
    fun comingBackOnlineLoadsAgain() = runTest {
        var up = false
        val store = storeOn(mutableListOf(down, ok), streamUp = { up })
        store.start()
        runCurrent()
        assertTrue(store.state.value.unreachable)
        assertTrue(store.state.value.list.isEmpty)

        up = true
        advanceTimeBy(2_000)
        runCurrent()

        val state = store.state.value
        assertEquals(false, state.unreachable)
        assertTrue(state.live)
        assertEquals(false, state.offline)
        assertEquals(5, state.list.spaces[0].rows.size)
        store.stop()
    }

    @Test
    fun tryNowOpensTheLiveConnectionAtOnce() = runTest {
        var up = false
        val store = storeOn(mutableListOf(ok), streamUp = { up })
        store.start()
        runCurrent()
        // A long outage: the live connection waits longer and longer between tries.
        advanceTimeBy(60_000)
        runCurrent()
        assertTrue(store.state.value.offline)

        up = true
        store.refresh(userInitiated = true)
        advanceTimeBy(100)
        runCurrent()
        assertTrue(store.state.value.live)
        assertEquals(false, store.state.value.offline)
        store.stop()
    }

    @Test
    fun aRefusedLoadIsAnErrorNotOffline() = runTest {
        val store = storeOn(mutableListOf({ { respond("""{"code":"INTERNAL","status":500,"message":"Boom"}""", HttpStatusCode.InternalServerError, headersOf(HttpHeaders.ContentType, "application/json")) } }))
        store.refresh()
        assertEquals("Boom", store.state.value.error?.message)
        assertEquals(false, store.state.value.unreachable)
        assertEquals(false, store.state.value.empty)
    }

    @Test
    fun anAccountWithNoChatsIsEmpty() = runTest {
        val store = storeOn(mutableListOf({ { respond(emptyJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) } }))
        assertEquals(false, store.state.value.empty)
        store.refresh()
        assertTrue(store.state.value.empty)
        assertTrue(store.state.value.loaded)
    }

    @Test
    fun aChatThatOnlyAsksShowsItsQuestion() = runTest {
        // The server's preview reads only text, so the first bot's question comes back blank.
        val choice = """{"kind":"choice","question":"What do you want me on first?","options":[{"id":"day","letter":"A","label":"Day-to-day work"}]"""
        var question = "$choice}"
        val threads = mutableListOf<String?>()
        val json = """
            {"current":{"id":"work","name":"Work","bots":[],"groups":[],"externalConversations":[],"botSections":[]},
             "spaces":[${space("work", "Work", listOf(bot("b1", "Nadi", "2026-12-09T07:42:00Z"), bot("b2", "Chief", "2026-12-09T07:00:00Z", preview = "Hello")), emptyList())}]}
        """.trimIndent()
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                when (request.url.encodedPath) {
                    "/api/app/spaces" -> respond(json, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                    "/api/app/thread" -> {
                        threads += request.url.parameters["botId"]
                        respond(
                            """{"threadId":"t1","cursor":3,"olderCursor":null,"messages":[{"id":"m1","threadId":"t1","seq":1,"role":"bot","blocks":[$question],"botId":"b1","createdAt":"2026-12-09T07:42:00.000Z"}]}""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }
                    else -> respond("", HttpStatusCode.NotFound)
                }
            }
        }
        val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)
        val store = ChatListStore({ transport }, backgroundScope)
        fun previews() = store.state.value.list.spaces.single().rows.associate { it.id to it.preview }

        store.refresh()
        runCurrent()
        assertEquals(mapOf("b1" to "What do you want me on first?", "b2" to "Hello"), previews())
        assertEquals(listOf<String?>("b1"), threads)

        // Nothing new in the chat: it is not read again.
        store.refresh()
        runCurrent()
        assertEquals(listOf<String?>("b1"), threads)
        assertEquals("What do you want me on first?", previews()["b1"])

        // Once dismissed, no app shows the question, nor its preview.
        question = "$choice,\"answerId\":\"_dismissed\"}"
        val changed = ChatListStore({ transport }, backgroundScope)
        changed.refresh()
        runCurrent()
        assertEquals("", changed.state.value.list.spaces.single().rows.first { it.id == "b1" }.preview)
    }

    @Test
    fun aSessionRefusedWhileLoadingSignsOut() = runTest {
        var refused = 0
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { respond("""{"code":"UNAUTHORIZED","status":401,"message":"Sign in again."}""", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.ContentType, "application/json")) }
        }
        val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)
        ChatListStore({ transport }, backgroundScope, onSessionRefused = { refused++ }).refresh()
        assertEquals(1, refused)
    }
}
