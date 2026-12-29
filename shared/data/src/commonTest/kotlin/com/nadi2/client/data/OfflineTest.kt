package com.nadi2.client.data

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.thread.PictureApi
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.FakeThreadServer
import com.nadi2.client.data.thread.ThreadStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.close
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A made-up network between the app and its server: it can be slow, down, silent, or drop and come back. */
class FakeNetwork(private val scope: TestScope) {
    var up = true
    /** Requests go out and are never answered, as on a network with no way through. */
    var silent = false
    /** How long the live connection takes to open. */
    var streamOpensIn = 0L
    private val streams = mutableListOf<ByteChannel>()
    val asked = mutableListOf<String>()
    /** The bodies of the sends that reached the server. */
    val sent = mutableListOf<String>()
    val routes = mutableMapOf<String, () -> Pair<HttpStatusCode, String>>()
    /** What each file that reached the server was sent with. */
    val uploads = mutableListOf<Map<String, String>>()

    fun count(path: String) = asked.count { it == path }

    /** The network goes: open connections end and new ones fail. */
    fun drop() {
        up = false
        streams.forEach { it.close(IllegalStateException("connection lost")) }
        streams.clear()
    }

    private val transport = AppApiTransport(
        Nadi2Config("https://example.test"), { "t" },
        engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(scope.testScheduler)
            addHandler { request ->
                val path = request.url.encodedPath.removePrefix("/api/app")
                asked += path
                if (silent) awaitCancellation()
                if (path.endsWith("/events")) {
                    delay(streamOpensIn)
                    check(up) { "connection refused" }
                    return@addHandler respond(ByteChannel().also { streams += it }, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                }
                check(up) { "connection refused" }
                if (path == "/files") uploads += request.url.parameters.entries().associate { it.key to it.value.first() }
                if (path == "/thread/send") sent += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                val (status, body) = routes[path]?.invoke() ?: (HttpStatusCode.OK to """{"ok":true}""")
                respond(body, status, FakeThreadServer.JSON)
            }
        },
    )
    private val api = Nadi2AppApi(transport)

    init {
        routes["/spaces"] = { HttpStatusCode.OK to """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[]}""" }
        // One file for each nonce.
        routes["/files"] = { uploads.map { it["clientNonce"] }.distinct().size.let { HttpStatusCode.OK to """{"id":"f$it","name":"p.png","mimeType":"image/png","size":3}""" } }
        routes["/thread"] = { HttpStatusCode.OK to FakeThreadServer.thread(listOf(FakeThreadServer.message("m1", 1, "user", "Hi")), olderCursor = 1) }
    }

    fun list() = ChatListStore({ transport }, scope.backgroundScope)
    fun chat(life: CoroutineScope = scope.backgroundScope) = ThreadStore(api, ChatTarget(botId = "b1"), life, pictures = PictureApi(transport))

    private val seqs = LinkedHashMap<String, Int>()

    /** The words of the messages the server stored, in its order. A nonce it has seen stores nothing. */
    val stored: List<String> get() = seqs.keys.map { words.getValue(it) }
    private val words = HashMap<String, String>()

    /** The server stores what is sent and answers with its place, as the real one does. [lost] loses that many answers on the way back. */
    var lost = 0

    /** The words the server refuses. */
    var refused: String? = null

    fun takesMessages() {
        routes["/thread/send"] = {
            val body = Json.parseToJsonElement(sent.last()).jsonObject
            val nonce = body.getValue("clientNonce").jsonPrimitive.content
            val text = body.getValue("text").jsonPrimitive.content
            if (text == refused) {
                HttpStatusCode.NotFound to """{"code":"NOT_FOUND","status":404,"message":"This bot was deleted."}"""
            } else {
                words[nonce] = text
                val seq = seqs.getOrPut(nonce) { 11 + seqs.size }
                check(lost-- <= 0) { "connection lost" }
                HttpStatusCode.OK to """{"taskId":"k$seq","runId":"r$seq","seq":$seq,"runIds":["r$seq"]}"""
            }
        }
        val before = routes.getValue("/thread")
        routes["/thread"] = {
            if (seqs.isEmpty()) before() else HttpStatusCode.OK to FakeThreadServer.thread(
                listOf(FakeThreadServer.message("m1", 1, "user", "Hi")) + seqs.map { (nonce, seq) -> FakeThreadServer.message("m$seq", seq.toLong(), "user", words.getValue(nonce)).replace("10:0$seq", "10:$seq") },
                cursor = 10L + seqs.size, olderCursor = 1,
            )
        }
    }
}

/** The chat list and an open chat say that the server is out of reach by the same rule. */
class OfflineTest {
    /** One of the two stores, as what they share. [said] turns true once it says it is offline, however briefly. */
    private class Screen(val name: String, val start: () -> Unit, val stop: () -> Unit, val left: () -> Unit, val returned: () -> Unit, val loaded: () -> Boolean, val offline: () -> Boolean) {
        var said = false
    }

    private fun TestScope.list(net: FakeNetwork): Screen {
        val s = net.list()
        return Screen("list", s::start, s::stop, s::left, s::returned, { !s.state.value.loading && !s.state.value.unreachable }, { s.state.value.offline })
            .also { screen -> s.state.onEach { if (it.offline) screen.said = true }.launchIn(backgroundScope) }
    }

    private fun TestScope.chat(net: FakeNetwork): Screen {
        val s = net.chat()
        return Screen("chat", s::start, s::stop, s::left, s::returned, { s.state.value.messages.isNotEmpty() }, { s.state.value.offline })
            .also { screen -> s.state.onEach { if (it.offline) screen.said = true }.launchIn(backgroundScope) }
    }

    private fun onBoth(check: suspend TestScope.(FakeNetwork, Screen) -> Unit) = runTest {
        for (make in listOf<TestScope.(FakeNetwork) -> Screen>({ list(it) }, { chat(it) })) {
            val net = FakeNetwork(this)
            val screen = make(net)
            check(net, screen)
            screen.stop()
        }
    }

    private fun TestScope.pass(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun aSlowStartIsConnectingNotOffline() = onBoth { net, screen ->
        net.streamOpensIn = 12_000
        screen.start()
        pass(1_000)
        assertTrue(screen.loaded(), "${screen.name}: loaded while the live connection is still opening")
        pass(30_000)
        assertFalse(screen.said, screen.name)
    }

    @Test
    fun offlineAtStartSaysSoAtOnceAndLoadsOnceBack() = onBoth { net, screen ->
        net.up = false
        screen.start()
        runCurrent()
        assertTrue(screen.offline(), screen.name)
        net.up = true
        pass(5_000)
        assertFalse(screen.offline(), screen.name)
        assertTrue(screen.loaded(), screen.name)
    }

    @Test
    fun aNetworkThatNeverAnswersIsOfflineInTheEnd() = onBoth { net, screen ->
        net.silent = true
        screen.start()
        pass(ANSWER_MILLIS - 1_000)
        assertFalse(screen.said, screen.name)
        pass(1_100)
        assertTrue(screen.offline(), screen.name)
    }

    @Test
    fun aShortDropSaysNothingAndALongOneDoes() = onBoth { net, screen ->
        screen.start()
        pass(1_000)
        net.drop()
        pass(500)
        net.up = true
        pass(OfflineNotice.GRACE_MILLIS * 2)
        assertFalse(screen.said, "${screen.name}: back within a few seconds")

        net.drop()
        pass(OfflineNotice.GRACE_MILLIS - 100)
        assertFalse(screen.said, screen.name)
        pass(200)
        assertTrue(screen.offline(), screen.name)
        net.up = true
        pass(10_000)
        assertFalse(screen.offline(), "${screen.name}: back again")
    }

    @Test
    fun comingBackFromTheBackgroundDoesNotFlashIt() = onBoth { net, screen ->
        screen.start()
        pass(1_000)
        // Dropped just before the app leaves, so the wait would end the moment it returns.
        net.drop()
        pass(OfflineNotice.GRACE_MILLIS - 100)
        screen.left()
        pass(600_000)
        assertFalse(screen.said, "${screen.name}: nobody sees it")
        screen.returned()
        pass(1_000)
        assertFalse(screen.said, screen.name)
        net.up = true
        pass(60_000)
        assertFalse(screen.offline(), screen.name)
    }

    @Test
    fun backInAnAppThatIsStillOfflineSaysSoAfterAFewSeconds() = onBoth { net, screen ->
        screen.start()
        pass(1_000)
        screen.left()
        net.drop()
        pass(60_000)
        screen.returned()
        pass(OfflineNotice.GRACE_MILLIS - 100)
        assertFalse(screen.said, screen.name)
        pass(200)
        assertTrue(screen.offline(), screen.name)
    }

    private fun FakeNetwork.pages() {
        fun page(from: Int, to: Int) = (from..to).map { FakeThreadServer.message("m$it", it.toLong(), if (it % 2 == 0) "user" else "bot", "Message $it").replace("10:0$it", "10:$it") }
        routes["/thread"] = { HttpStatusCode.OK to FakeThreadServer.thread(page(40, 49), cursor = 90, olderCursor = 40) }
        var older = 0
        routes["/thread/messages"] = {
            older++
            HttpStatusCode.OK to if (older == 1) """{"threadId":"t1","olderCursor":30,"messages":[${page(30, 39).joinToString(",")}]}"""
            else """{"threadId":"t1","olderCursor":null,"messages":[${page(20, 29).joinToString(",")}]}"""
        }
    }

    @Test
    fun olderMessagesWaitForTheNetworkAndLoadByThemselves() = runTest {
        val net = FakeNetwork(this)
        net.pages()
        val store = net.chat()
        store.start()
        pass(1_000)
        store.loadOlder()
        assertEquals(30L, store.state.value.messages.first().seq)

        net.drop()
        store.loadOlder()
        assertFalse(store.state.value.loadingOlder)
        assertTrue(store.state.value.olderWaits)
        assertTrue(store.state.value.hasOlder)
        assertEquals(2, net.count("/thread/messages"))
        pass(20_000)
        assertEquals(2, net.count("/thread/messages"), "not asked for again until the server is reached")

        net.up = true
        pass(30_000)
        assertFalse(store.state.value.olderWaits)
        assertFalse(store.state.value.offline)
        // The page before the oldest one shown, although the chat itself loaded again first.
        assertEquals((20L..49L).toList(), store.state.value.messages.map { it.seq })
        assertFalse(store.state.value.hasOlder)
        assertEquals(3, net.count("/thread/messages"))
        store.stop()
    }

    @Test
    fun olderMessagesStopLoadingOnANetworkThatNeverAnswers() = runTest {
        val net = FakeNetwork(this)
        net.pages()
        val store = net.chat()
        store.start()
        pass(1_000)
        net.silent = true
        val asking = launch { store.loadOlder() }
        pass(1_000)
        assertTrue(store.state.value.loadingOlder)
        pass(ANSWER_MILLIS)
        assertFalse(store.state.value.loadingOlder)
        assertTrue(store.state.value.olderWaits)
        asking.join()
        net.silent = false
        pass(60_000)
        assertFalse(store.state.value.olderWaits)
        assertEquals(30L, store.state.value.messages.first().seq)
        store.stop()
    }

    @Test
    fun olderMessagesCanLoadAgainAfterTheScreenThatAskedIsGone() = runTest {
        val net = FakeNetwork(this)
        net.pages()
        val store = net.chat()
        store.load()
        net.silent = true
        val screen = launch { store.loadOlder() }
        pass(100)
        screen.cancel()
        runCurrent()
        assertFalse(store.state.value.loadingOlder)
        net.silent = false
        store.loadOlder()
        assertEquals(30L, store.state.value.messages.first().seq)
    }

    @Test
    fun aFailedRequestIsAskedAgainWhileTheLiveConnectionIsUp() = onBoth { net, screen ->
        var fail = true
        val answers = net.routes.toMap()
        for (path in listOf("/spaces", "/thread")) net.routes[path] = { if (fail) HttpStatusCode.BadGateway to "" else answers.getValue(path)() }
        screen.start()
        runCurrent()
        assertTrue(screen.offline(), screen.name)
        fail = false
        pass(3_100)
        assertFalse(screen.offline(), screen.name)
        assertTrue(screen.loaded(), screen.name)
    }
}
