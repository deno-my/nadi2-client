package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.calls.CallHost
import com.nadi2.client.ui.calls.FakeLines
import com.nadi2.client.ui.spaces.FakeOwnSettings
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * The whole app on a made-up server, which has every route there is a name for but those in
 * [without]. A test says what a path answers, and reads what was [posted].
 */
@OptIn(ExperimentalTestApi::class)
internal class FakeHome(private val without: Set<ServerRoute> = emptySet(), answersOn: CoroutineDispatcher = Dispatchers.IO) {
    /** What a path answers: a status and a body, from the body it was sent. One asked in a space can have its own answer there, at `space:path`. */
    val answers = ConcurrentHashMap<String, (String) -> Pair<Int, String>>()

    /** The same for a path whose answer depends on what is asked for in its address. */
    val answersTo = ConcurrentHashMap<String, (Parameters) -> Pair<Int, String>>()

    /** Files by their id. */
    val files = ConcurrentHashMap<String, ByteArray>()

    /** The files that are not there, by their ids. */
    val missingFiles: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val posted = CopyOnWriteArrayList<Pair<String, String>>()
    val asked = CopyOnWriteArrayList<String>()

    /** The token each path was asked with, in order. */
    val askedAs = CopyOnWriteArrayList<Pair<String, String?>>()

    /** How often the chat list was asked for. Others read parts of the same answer. */
    @Volatile
    var listAsked = 0
        private set

    fun answer(path: String, body: String, status: Int = 200) {
        answers[path] = { status to body }
    }

    /** What speaks, by the space it is asked in and for. */
    val voices = FakeVoices()

    /** The settings the account and its spaces have apart, for tests of their pages. */
    var ownSettings: FakeOwnSettings? = null

    /** The spaces a path was asked in, in order. */
    fun askedIn(path: String): List<String?> = askedInSpaces.filter { it.first == path }.map { it.second }

    private val askedInSpaces = CopyOnWriteArrayList<Pair<String, String?>>()

    fun sentTo(path: String): List<String> = posted.filter { it.first == path }.map { it.second }

    init {
        answer("/spaces", spaces(bots = listOf(bot("a", "Writer"), bot("b", "Researcher"))))
        answer("/thread", thread("""{"kind":"text","text":"Here is the plan"}"""))
    }

    /** Whether the server can be reached. */
    @Volatile
    var up = true

    /** The live calls of the server. */
    val lines = FakeLines()

    /** Holds back what the server says it can do, until this is completed. */
    @Volatile
    var routesHeld: CompletableDeferred<Unit>? = null

    lateinit var session: SessionManager
        private set

    /** The live news of the account, on the connection that is open. */
    @Volatile
    private var news: ByteChannel? = null

    /** Tells the open app that something of [type] changed. */
    fun tell(type: String) = runBlocking {
        news!!.writeStringUtf8("data: {\"type\":\"$type\"}\n\n")
        news!!.flush()
    }

    /** The live events of the chat that is open, on the connection opened last. */
    @Volatile
    private var chatNews: ByteChannel? = null

    /** Whether the open chat is followed, so that [reply] reaches it. */
    val followed: Boolean get() = chatNews != null

    /** The live events of each bot's chat, by the bot, on the connection opened last. */
    private val chats = ConcurrentHashMap<String, ByteChannel>()

    /** Tells the open chat of a new message of the bot's. */
    fun reply(id: String, seq: Int, text: String) = happened(chatNews!!, "a", "thread.message.created", seq, "r$id", said(id, seq, "bot", """{"kind":"text","text":"$text"}"""))

    /** Tells those who follow the chat of [bot] that something of [type] happened. */
    fun happens(bot: String, type: String, seq: Int, runId: String?, payload: String) = happened(chats.getValue(bot), bot, type, seq, runId, payload)

    private fun happened(news: ByteChannel, bot: String, type: String, seq: Int, runId: String?, payload: String) = runBlocking {
        news.writeStringUtf8("event: message\ndata: {\"id\":\"e$seq\",\"spaceId\":\"home\",\"threadId\":\"t\",\"botId\":\"$bot\",\"seq\":$seq,\"type\":\"$type\",\"runId\":${runId?.let { "\"$it\"" }},\"createdAt\":\"2026-12-24T01:20:00.000Z\",\"payload\":$payload}\n\n")
        news.flush()
    }

    /** Every other live connection, by its path, in the order they were opened. One whose reader left is closed once it is written to. */
    val streams = CopyOnWriteArrayList<Pair<String, ByteChannel>>()

    private val handler: MockRequestHandler = handler@{ request ->
        check(up) { "connection refused" }
        if (request.url.encodedPath == "/api/voice/live") {
            asked += "/api/voice/live"
            return@handler with(lines) { connect(request) }
        }
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val path = request.url.encodedPath.removePrefix("/api/app")
        val body = when (val sent = request.body) {
            is OutgoingContent.ByteArrayContent -> sent.bytes().decodeToString()
            is OutgoingContent.WriteChannelContent -> if (sent.contentType == ContentType.Application.Json) sent.toByteArray().decodeToString() else ""
            else -> ""
        }
        asked += path
        if (path == "/spaces" && request.url.parameters["inbox"] == "true") listAsked++
        askedAs += path to request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")
        if (request.method.value == "POST") posted += path to body
        val space = request.headers["x-nadi2-space-id"]
        askedInSpaces += path to space
        val asksFor = (space?.let { answersTo["$it:$path"] } ?: answersTo[path])?.let { said -> { _: String -> said(request.url.parameters) } }
        val answer = asksFor ?: space?.let { answers["$it:$path"] } ?: answers[path] ?: ownSettings?.answer(request.method.value, path, request.url.parameters::get, body, space)?.let { said -> { _: String -> 200 to said } }
        when {
            path == "/openapi.json" -> routesHeld?.await().let { respond(
                (ServerRoute.entries - without).groupBy({ it.path }, { it.method.lowercase() }).entries.joinToString(",", """{"openapi":"3.1.0","paths":{""", "}}") { (route, methods) -> methods.distinct().joinToString(",", "\"$route\":{", "}") { "\"$it\":${described(route, it, without)}" } },
                HttpStatusCode.OK, json,
            ) }
            "/files/" in path && path.substringAfterLast('/') in missingFiles -> respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
            "/files/" in path -> respond(files[path.substringAfterLast('/')] ?: ByteArray(0), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/png"))
            answer != null -> answer(body).let { (status, said) -> respond(said, HttpStatusCode.fromValue(status), json) }
            path == "/voice/settings" -> respond(voices.settings(space, request.url.parameters["scope"]), HttpStatusCode.OK, json)
            path == "/space-settings" && request.method.value == "GET" -> respond(voices.ownSettings(space), HttpStatusCode.OK, json)
            path == "/notifications/events" -> respond(ByteChannel().also { news = it }, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
            path == "/thread/events" -> respond(
                ByteChannel().also { news ->
                    chatNews = news
                    request.url.parameters["botId"]?.let { chats[it] = news }
                },
                HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"),
            )
            path.endsWith("/events") -> respond(ByteChannel().also { streams += path to it }, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
            else -> respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
        }
    }

    private val engine = MockEngine(
        MockEngineConfig().apply {
            dispatcher = answersOn
            addHandler(handler)
        },
    )

    /** Opens the app, and the chat of [chat] in it. [shown] is a text to wait for, [offlineDisk] is what the device keeps, [size] is a computer's window and [touchSize] the screen of anything else, [still] leaves out the motion, and [around] goes around the home. */
    fun open(form: Nadi2FormFactor, chat: String? = "a", shown: String = if (chat == null) "Writer" else "Here is the plan", destination: Destination = Destination.CHATS, start: HomeStart = HomeStart(chatWithBot = chat), offlineDisk: OfflineDisk? = null, size: DpSize = DpSize(1000.dp, 700.dp), touchSize: DpSize = DpSize(390.dp, 700.dp), preferences: LocalPreferences = InMemoryLocalPreferences(), commands: AppCommands = AppCommands(), notifications: AppNotifications = AppNotifications.None, still: Boolean = true, sale: PlanSale = PlanSale.None, around: @Composable (@Composable () -> Unit) -> Unit = { it() }, test: ComposeUiTest.() -> Unit) = runDesktopComposeUiTest(maxOf(1024, size.width.value.toInt()), maxOf(768, size.height.value.toInt())) {
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        val signedIn = runBlocking {
            tokens.saveToken(config, "t")
            session.restore()
            session.state.value as SessionState.SignedIn
        }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = still) {
                Box(Modifier.requiredSize(if (form == Nadi2FormFactor.DESKTOP) size else touchSize)) {
                    around { HomeScreen(session, signedIn, initialDestination = destination, start = start, offlineDisk = offlineDisk, preferences = preferences, notifications = notifications, commands = commands, sale = sale) }
                }
            }
        }
        waitFor(shown)
        test()
    }

    /** Opens the whole app with the token `t`, past its first steps. */
    fun openApp(preferences: LocalPreferences = InMemoryLocalPreferences(mapOf(ONBOARDED to true)), calls: (SessionManager) -> CallHost? = { null }, test: ComposeUiTest.() -> Unit) = runDesktopComposeUiTest(1024, 768) {
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        runBlocking {
            tokens.saveToken(config, "t")
            tokens.saveLastServer(config)
        }
        val host = calls(session)
        setContent { Nadi2App(session, browserSignInAvailable = false, preferences = preferences, calls = host) }
        waitFor("Writer")
        test()
    }

    companion object {
        /** What the server says of a new message; one said in a call has its id. */
        fun said(id: String, seq: Int, role: String, block: String, callId: String? = null) =
            """{"messageId":"$id","seq":$seq,"role":"$role",${callId?.let { "\"callId\":\"$it\"," }.orEmpty()}"blocks":[$block]}"""

        fun bot(id: String, name: String, section: String? = null, extra: String = "") =
            """{"id":"$id","spaceId":"home","name":"$name","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":${section?.let { "\"$it\"" }},"unread":false,"parentBotId":null,"preview":"hi $name","status":"idle","updatedAt":"2026-12-24T01:00:00Z"$extra}"""

        /** A group of [bots], each an id and a name. */
        fun group(id: String, name: String, vararg bots: Pair<String, String>, section: String? = null, extra: String = ",\"canDelete\":true") =
            """{"id":"$id","spaceId":"home","name":"$name","pinned":false,"sectionId":${section?.let { "\"$it\"" }},"members":[${bots.joinToString(",") { (bot, called) -> """{"botId":"$bot","name":"$called","color":"#2A92FE"}""" }}],"preview":"hi $name","unread":false,"updatedAt":"2026-12-24T01:00:00Z"$extra}"""

        fun spaces(bots: List<String>, sections: String = "", chats: String = "", currentBots: String = "", guests: Boolean = false, groups: List<String> = emptyList(), extra: String = "") =
            """{"current":{"id":"home","name":"Home","bots":[$currentBots],"groups":[],"externalConversations":[$chats],"botSections":[$sections]},"spaces":[{"id":"home","name":"Home","isDefault":true,"hasContent":true,"hasGuests":$guests$extra,"groups":[${groups.joinToString(",")}],"externalConversations":[],"botSections":[$sections],"bots":[${bots.joinToString(",")}]}]}"""

        /** A chat of one message of the bot's, and [more] after it. */
        fun thread(blocks: String, vararg more: String) =
            """{"threadId":"t","botId":"a","userId":"me","cursor":5,"olderCursor":null,"messages":[${(listOf(message("m1", 1, "bot", blocks)) + more).joinToString(",")}],"activeRuns":[]}"""

        fun message(id: String, seq: Int, role: String, blocks: String) =
            """{"id":"$id","threadId":"t","seq":$seq,"role":"$role",${if (role == "bot") "\"botId\":\"a\",\"runId\":\"r\"," else ""}"createdAt":"2026-12-24T01:1$seq:00.000Z","blocks":[$blocks]}"""
    }
}

/** What the server's description says of a route: only that it is there, or also the fields the app looks for. */
internal fun described(path: String, method: String, without: Set<ServerRoute> = emptySet()): String {
    val fields = (ServerRoute.entries - without).filter { it.path == path && it.method.lowercase() == method }.mapNotNull { it.field }.ifEmpty { return "{}" }
    return """{"requestBody":{"content":{"application/json":{"schema":{"properties":{${fields.joinToString(",") { "\"$it\":{}" }}}}}}}}"""
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.shows(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() || onAllNodesWithContentDescription(text).fetchSemanticsNodes().isNotEmpty()

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.waitFor(text: String) = waitUntil(conditionDescription = "\"$text\" shows", timeoutMillis = 10_000) { shows(text) }

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.waitGone(text: String) = waitUntil(conditionDescription = "\"$text\" is gone", timeoutMillis = 10_000) { !shows(text) }
