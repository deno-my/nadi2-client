package com.nadi2.client.desktop.fake

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionTokenStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * In-memory stand-in for the Nadi2 server: the account, the spaces list with
 * made-up bots and groups (the same chats the design mockups show), and an open event stream. It
 * runs on a Ktor MockEngine, so nothing goes over the network and no real account is used. Shared
 * by the screenshot harness and the demo run; both live in the desktop app's test source set and
 * are not part of the shipped app.
 *
 * [empty] serves an account with no chats yet. [offline] refuses the event stream, so the app
 * shows itself offline.
 * With [down] nothing is answered at all.
 *
 * [showcase] adds, for the demo run, bots with the web's other bodies (a shape, the logo), one of
 * them always at work, and a chat with messages from several days and photos.
 *
 * Chats answer too: each starts with a short made-up exchange, and a message sent gets a canned
 * reply streamed in small pieces over the chat's event stream (the way a real model's reply
 * arrives), which Stop cuts short.
 */
class FakeNadi2Server(var empty: Boolean = false, var offline: Boolean = false, private val showcase: Boolean = false) {
    @Volatile
    var down: Boolean = false

    /** Serves only the routes a server has today, without those the app waits for. */
    @Volatile
    var today: Boolean = false

    /** The account's spaces; only the first when there is one. */
    @Volatile
    var spaces: List<FakeSpace> = FakeSpace.TWO

    /** Whether the bots of the first space have made the files of [FakeArtifacts]. */
    var hasFiles = false

    /** The sections of the first space, by id. */
    val sections = java.util.concurrent.ConcurrentSkipListMap(FakeSpace.SECTIONS)

    /** A chat to serve in place of the usual opening exchange, as `GET /thread` JSON. */
    @Volatile
    var thread: String? = null

    /** The routines, each with its bot. */
    @Volatile
    var routines: List<Pair<String, String>> = OWN_MODEL_ROUTINES

    /** The chat two bots talk in, in place of the demo's own, as `GET /thread` JSON. */
    @Volatile
    var peerHistory: String? = null

    /** Reading it is refused, or takes a minute. */
    @Volatile
    var peerHistoryFails = false
    @Volatile
    var peerHistorySlow = false

    /** The two above are only for older messages than the newest page. */
    @Volatile
    var peerOlderOnly = false

    /** [thread] also takes the place of the demo's own chats. */
    @Volatile
    var oneThread = false

    /** The first space has a group of three bots too, called [TRIP]. */
    @Volatile
    var trip = false
    var tripGroup = FakeTripGroup(this)

    /** What a chat says was read before it was opened; null for nothing unread. */
    @Volatile
    var unreadAfterSeq: Int? = null

    /** The side chats beside every bot's chat, and what one of them holds. */
    @Volatile
    var sideChats: String = "[]"
    @Volatile
    var sideThread: String = """{"threadId":"side-1","cursor":0,"olderCursor":null,"messages":[]}"""
    val chatFiles = FakeChatFiles()
    val computers = FakeComputers()
    val organization = FakeOrganization()
    val pages = FakePages()

    @Volatile
    var boards = FakeBoards()
    val threadsServed = AtomicInteger()
    val spacesServed = AtomicInteger()
    val live = AtomicInteger()
    val eventsAsked = AtomicInteger()
    val botsServed = AtomicInteger()

    /** The documents of connected apps' cards, by their ids. */
    @Volatile
    var cardDocuments: Map<String, String> = emptyMap()

    fun reset() {
        phone.bots = null
        cardDocuments = emptyMap()
        chatFiles.reset()
        computers.reset()
        FakeTables.listed = false
        organization.reset()
        pages.reset()
        thread = null
        routines = OWN_MODEL_ROUTINES
        peerHistory = null
        peerHistoryFails = false
        peerHistorySlow = false
        peerOlderOnly = false
        trip = false
        tripGroup = FakeTripGroup(this)
        unreadAfterSeq = null
        sideChats = "[]"
        today = false
        spaces = FakeSpace.TWO
        hasFiles = false
        managing = FakeSpaces(this)
        sections.clear()
        sections.putAll(FakeSpace.SECTIONS)
        threadsServed.set(0)
        spacesServed.set(0)
        live.set(0)
        eventsAsked.set(0)
        botsServed.set(0)
        clearedChats.clear()
        replies.values.forEach { it.cancel() }
        replies.clear()
        written.clear()
        voice.reset()
        bots.clear()
        bots.putAll(FakeBotProfile.initial().associateBy { it.id })
        removedGroups.clear()
        providers = null
        account = FakeAccount()
        chats.clear()
        chats.putAll(FakeChat.initial())
    }

    private fun changeChat(id: String?, change: (FakeChat) -> FakeChat) {
        if (id != null) chats[id] = change(chats[id] ?: FakeChat())
    }

    /** A session manager on this server, either signed in with the made-up token or signed out. */
    fun session(signedIn: Boolean): SessionManager {
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { null }, defaultConfig = CONFIG, engine = engine())
        runBlocking {
            if (signedIn) {
                tokens.saveToken(CONFIG, TOKEN)
                tokens.saveLastServer(CONFIG)
            }
            session.restore()
        }
        return session
    }

    /** Who signs in, and what they still have to do. */
    @Volatile
    var account: FakeAccount = FakeAccount()

    /** The bots that are working, by id, as `/spaces` reports them. */
    var working: Set<String> = emptySet()

    /** How each bot's chat stands in the list, by id. */
    val chats = ConcurrentHashMap(FakeChat.initial())

    /** Made-up providers to connect; null leaves the short lists the other screens use. */
    var providers: FakeProviders? = null

    /** The bots, as their profiles show them; a bot made with New bot joins them. */
    val bots = ConcurrentHashMap(FakeBotProfile.initial().associateBy { it.id })

    /** What the bots remember. */
    val memory = FakeMemory()

    val approvals = FakeApprovals()

    val vault = FakeVault()
    val apps = FakeApps()
    val voice = FakeVoice()
    val phone = FakePhone()
    private var managing = FakeSpaces(this)
    /** The groups deleted with a bot, by name. */
    private val removedGroups = ConcurrentHashMap.newKeySet<String>()

    /** The account has bots only. */
    fun withoutGroups() {
        removedGroups += listOf(FakeGroups.FAMILY, FakeGroups.LAUNCH)
    }
    private val seededBotIds = FakeBotProfile.initial().map { it.id }.toSet()

    private val clearedChats = ConcurrentHashMap.newKeySet<String>()

    private val streams = ConcurrentHashMap<String, ByteChannel>()
    private val seq = AtomicLong(100)

    /** What was said in each chat since the start, so that it is still there when the chat is opened again. */
    private val written = ConcurrentHashMap<String, List<JsonObject>>()

    /** The server takes no answer to a card, as when it is out of order. */
    @Volatile
    var refusesAnswers = false

    /** False while the server finds no quoted passage in its message, and so leaves each out. */
    @Volatile
    var findsQuotes = true

    /** Whether an open chat hears from the server now and then, without which the app takes it for gone. */
    @Volatile
    var heartbeats = false

    /** One event is written at a time. */
    private val writing = Mutex()

    /** True while uploads do not end. */
    @Volatile
    var holdsUploads = false

    /** [thread], as `GET /thread` answers it, with what was [written] in the chat [key] after it. */
    private fun withWritten(key: String?, thread: String): String {
        val added = key?.let { written[it] } ?: return thread
        val answer = Json.parseToJsonElement(thread).jsonObject
        return JsonObject(answer + ("messages" to JsonArray((answer["messages"] as? JsonArray).orEmpty() + added))).toString()
    }
    private val replies = ConcurrentHashMap<String, Job>()
    private val replyScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The open notification streams. */
    private val listening = java.util.concurrent.CopyOnWriteArrayList<ByteChannel>()

    /** Sends the open apps an alert about a bot's chat, as when it has replied. */
    suspend fun alert(kind: String, title: String, body: String, botId: String, spaceId: String) = tell(
        buildJsonObject {
            put("type", "alert")
            putJsonObject("alert") {
                for ((name, value) in listOf("kind" to kind, "title" to title, "body" to body, "botId" to botId, "spaceId" to spaceId, "threadId" to "thread-$botId")) put(name, value)
            }
        }.toString(),
    )

    /** Has the bot of the open chat ask [what] of the phone, as [FakePhone.ask] names it. */
    suspend fun askPhone(what: String) {
        phone.ask(what)
        tell("""{"type":"nativeCalendar"}""")
    }

    /** Tells the lists to load again, as the real server does when a chat is read. */
    suspend fun rosterChanged() = tell("""{"type":"roster"}""")

    /** Tells the app that a board changed. */
    suspend fun boardsChanged() = tell("""{"type":"collections"}""")

    private suspend fun tell(news: String) {
        for (channel in listening) runCatching {
            channel.writeStringUtf8("data: $news\n\n")
            channel.flush()
        }.onFailure { listening -= channel }
    }

    /** Tells the open chat of [botId] what happens in a run. */
    private suspend fun hear(key: String, botId: String, runId: String, type: String, payload: String, n: Long = seq.incrementAndGet()) {
        val event = """{"id":"e$n","spaceId":"personal","threadId":"t","botId":"$botId","seq":$n,"type":"$type","runId":"$runId",""" +
            """"createdAt":"${Clock.System.now()}","payload":$payload}"""
        val channel = streams[key] ?: return
        if (channel.isClosedForWrite) return
        writing.withLock {
            channel.writeStringUtf8("event: message\ndata: $event\n\n")
            channel.flush()
        }
    }

    /** Whether the app listens to the chat of [botId]. */
    fun hears(botId: String): Boolean = streams[chatKey(botId, null)]?.isClosedForWrite == false

    /** The bot changes something on a board in its run [runId] with [change], after it looked, and says it does [words]. The run goes on. */
    suspend fun changesBoard(botId: String, runId: String, words: String, change: () -> Unit) {
        val key = chatKey(botId, null)
        for ((tool, does) in listOf<Pair<String, () -> Unit>>("read_collection" to {}, "save_collection" to change)) {
            val call = "x-${seq.get()}"
            hear(key, botId, runId, "agent.tool.called", """{"name":"$tool","executionId":"$call"}""")
            does()
            hear(key, botId, runId, "agent.tool.completed", """{"name":"$tool","executionId":"$call","durationMs":20,"outcome":"succeeded"}""")
        }
        hear(key, botId, runId, "thread.progress", """{"text":${JsonPrimitive(words)},"activity":true}""")
        boardsChanged()
    }

    private fun chatKey(botId: String?, groupId: String?) = groupId?.let { "g:$it" } ?: "b:$botId"

    fun engine() = MockEngine.create {
        addHandler { request ->
            if (down) {
                eventsAsked.incrementAndGet()
                throw java.io.IOException("The server is down.")
            }
            if (request.url.encodedPath == "/api/voice/live") return@addHandler with(FakeCallLine) { connect(voice) }
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            val query = request.url.parameters
            organization.answer(request.url.encodedPath.removePrefix("/api/app/"), request.method.value == "POST")?.let { return@addHandler respond(it, HttpStatusCode.OK, json) }
            account.answer(
                request.method.value, request.url.encodedPath,
                bodyText(request).takeIf { it.startsWith("{") }?.let { Json.parseToJsonElement(it).jsonObject } ?: JsonObject(emptyMap()),
            )?.let { return@addHandler respond(it.body, HttpStatusCode.fromValue(it.status), json) }
            providers?.let { providers ->
                val path = request.url.encodedPath
                if (!path.startsWith("/api/app/models") && path != "/api/app/billing/status") return@let
                val body = if (request.method.value == "GET") JsonObject(emptyMap()) else Json.parseToJsonElement(bodyText(request)).jsonObject
                if (providers.checking && path == "/api/app/models/credentials" && request.method.value == "POST") kotlinx.coroutines.awaitCancellation()
                providers.answer(request.method.value, path, body)?.let { return@addHandler respond(it.body, HttpStatusCode.fromValue(it.status), json) }
            }
            tripGroup.answer(request.url.encodedPath.removePrefix("/api/app/"), bodyText(request))?.let { (status, answer) ->
                return@addHandler respond(answer, HttpStatusCode.fromValue(status), json)
            }
            apps.answer(request.url.encodedPath.removePrefix("/api/app/"), request.method.value == "POST")?.let { (status, answer) ->
                return@addHandler respond(answer, HttpStatusCode.fromValue(status), json)
            }
            computers.refusal(request.url.encodedPath)?.let { (status, answer) -> return@addHandler respond(answer, HttpStatusCode.fromValue(status), json) }
            boards.answer(request.url.encodedPath.removePrefix("/api/app/"), { query[it] }, request.method.value == "POST", bodyText(request))?.let { (status, answer) ->
                return@addHandler respond(answer, HttpStatusCode.fromValue(status), json)
            }
            computers.answer(request.url.encodedPath.removePrefix("/api/app/"), request.method.value == "POST", bodyText(request))?.let { return@addHandler respond(it, HttpStatusCode.OK, json) }
            cardDocuments[request.url.encodedPath.removePrefix("/api/app/files/")]?.let { return@addHandler respond(it, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html")) }
            FakeTables.file(request.url.encodedPath.removePrefix("/api/app/files/"))?.let { return@addHandler respond(it.bytes, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, it.mimeType)) }
            if (request.url.encodedPath == "/api/app/artifacts") FakeTables.page()?.let { return@addHandler respond(it, HttpStatusCode.OK, json) }
            chatFiles.answer(request.url.encodedPath.removePrefix("/api/app/"), request.method.value == "POST")?.let { return@addHandler respond(it, HttpStatusCode.OK, json) }
            if (Showcase.pageMode == null) {
                val path = request.url.encodedPath.removePrefix("/api/app/")
                if (path.startsWith("pages/") && path.endsWith("/source/events")) return@addHandler respond(io.ktor.utils.io.ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                if (path == "pages" && pages.slow) kotlinx.coroutines.awaitCancellation()
                if (path == "pages" && pages.fails) return@addHandler respond("""{"code":"INTERNAL","status":500,"message":"No"}""", HttpStatusCode.InternalServerError, json)
                if (path == "pages") return@addHandler respond(pages.list(request.headers["x-nadi2-space-id"], query["query"]), HttpStatusCode.OK, json)
                pages.answer(path, request.method.value == "POST", bodyText(request))?.let { return@addHandler respond(it, HttpStatusCode.OK, json) }
            }
            chatFiles.picture(request.url.encodedPath.removePrefix("/api/app/files/"))?.let { return@addHandler respond(it, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/png")) }
            phone.answer(request.url.encodedPath.removePrefix("/api/app"), bodyText(request))?.let { return@addHandler respond(it, HttpStatusCode.OK, json) }
            voice.answer(request.url.encodedPath.removePrefix("/api/app/"), inSpace = query["scope"] == "space")?.let { return@addHandler respond(it, HttpStatusCode.OK, json) }
            val space = request.headers["x-nadi2-space-id"]
            val fileId = request.url.encodedPath.removePrefix("/api/app/files/")
            if ((showcase || hasFiles) && (request.url.encodedPath == "/api/app/artifacts" || FakeArtifacts.isOne(fileId))) {
                if (!FakeArtifacts.has(space, spaces)) return@addHandler respond("""{"code":"UNAUTHORIZED","status":401,"message":"Sign in first."}""", HttpStatusCode.Unauthorized, json)
                if (request.url.encodedPath == "/api/app/artifacts") return@addHandler respond(FakeArtifacts.page(space, query["botId"]), HttpStatusCode.OK, json)
                val (bytes, type) = FakeArtifacts.file(fileId, space) ?: return@addHandler respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
                return@addHandler respond(bytes, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, type))
            }
            when (request.url.encodedPath) {
                "/api/app/thread" -> respond(
                    withWritten(
                        chatKey(query["botId"], query["groupId"]).takeIf { query["sideThreadId"] == null },
                        if (query["sideThreadId"] != null) sideThread
                        else if (query["botId"].let { it != null && it in clearedChats }) threadJson(query["botId"], null, fresh = true)
                        else if (showcase && !oneThread && query["botId"] in Showcase.threads) Showcase.thread(query["botId"]!!)
                        else thread.also { threadsServed.incrementAndGet() } ?: threadJson(query["botId"], query["groupId"], fresh = query["botId"].let { it != null && bots.containsKey(it) && it !in seededBotIds }),
                    ),
                    HttpStatusCode.OK, json,
                )
                "/api/app/thread/messages" -> respond(NO_MESSAGES, HttpStatusCode.OK, json)
                "/api/app/thread/peer-messages" -> {
                    val before = query["before"]?.toLongOrNull()
                    val troubled = before != null || !peerOlderOnly
                    if (peerHistorySlow && troubled) delay(1.minutes)
                    val said = peerHistory ?: if (showcase && !oneThread) Showcase.history(query["botId"]) else NO_MESSAGES
                    respond(FakePeers.page(said, query["peerBotId"], before), if (peerHistoryFails && troubled) HttpStatusCode.InternalServerError else HttpStatusCode.OK, json)
                }
                "/api/app/thread/events" -> {
                    val channel = ByteChannel()
                    streams[chatKey(query["botId"], query["groupId"])] = channel
                    if (heartbeats) replyScope.launch {
                        while (!channel.isClosedForWrite) {
                            delay(20.seconds)
                            writing.withLock { if (!channel.isClosedForWrite) runCatching { channel.writeStringUtf8(HEARTBEAT_EVENT); channel.flush() } }
                        }
                    }
                    respond(channel, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                }
                "/api/app/thread/send" -> {
                    val body = Json.parseToJsonElement(bodyText(request)).jsonObject
                    val botId = body["botId"]?.jsonPrimitive?.contentOrNull
                    val groupId = body["groupId"]?.jsonPrimitive?.contentOrNull
                    val text = body["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val runId = "run-${seq.incrementAndGet()}"
                    val said = seq.incrementAndGet()
                    replies[chatKey(botId, groupId)] = replyScope.launch { streamReply(chatKey(botId, groupId), botId ?: FakeBots.TRAVEL, runId, text, body, said) }
                    respond("""{"taskId":"task-$runId","runId":"$runId","seq":$said}""", HttpStatusCode.OK, json)
                }
                // A secret that was asked for: told by its length only, and its card is then answered.
                "/api/app/thread/answer" -> {
                    val body = Json.parseToJsonElement(bodyText(request)).jsonObject
                    val answer = body["answer"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val dismissed = body["dismiss"]?.jsonPrimitive?.contentOrNull == "true"
                    if (refusesAnswers) {
                        if (showcase) println("Demo server: an answer was refused")
                        return@addHandler respond("""{"code":"UNAVAILABLE","status":503,"message":"Try later"}""", HttpStatusCode.ServiceUnavailable, json)
                    }
                    if (showcase) println("Demo server: ${if (dismissed) "a request was dismissed" else "an answer of ${answer.length} characters with ${answer.count { it == '\n' }} line feeds and ${answer.count { it == '\r' }} carriage returns"}")
                    thread = thread?.replace("\"input\":\"secret\"", "\"input\":\"secret\",\"status\":\"answered\",\"answer\":\"\",\"dismissed\":$dismissed")
                    respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
                "/api/app/thread/stop" -> {
                    val body = Json.parseToJsonElement(bodyText(request)).jsonObject
                    val key = chatKey(body["botId"]?.jsonPrimitive?.contentOrNull, body["groupId"]?.jsonPrimitive?.contentOrNull)
                    replies.remove(key)?.cancel()
                    respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
                "/api/app/thread/read", "/api/app/thread/unread" -> {
                    val unread = request.url.encodedPath.endsWith("/unread")
                    changeChat(Json.parseToJsonElement(bodyText(request)).jsonObject["botId"]?.jsonPrimitive?.contentOrNull) { it.copy(unread = unread) }
                    rosterChanged()
                    respond("""{"ok":true,"unreadAfterSeq":$unreadAfterSeq}""", HttpStatusCode.OK, json)
                }
                "/api/app/thread/snooze" -> {
                    val body = Json.parseToJsonElement(bodyText(request)).jsonObject
                    changeChat(body["botId"]?.jsonPrimitive?.contentOrNull) { chat -> chat.copy(snoozedUntil = body.getValue("until").jsonPrimitive.contentOrNull?.let(kotlin.time.Instant::parse)) }
                    respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
                "/api/app/bots/archived" -> respond(bots.values.filter { chats[it.id]?.archived == true }.joinToString(",", "[", "]") { it.json() }, HttpStatusCode.OK, json)
                "/api/app/openapi.json" -> respond(openApi(if (today) listOf("/bots/{botId}/remove" to "post") else ServerRoute.entries.map { it.path to it.method.lowercase() }), HttpStatusCode.OK, json)
                "/api/app/thread/clear" -> {
                    Json.parseToJsonElement(bodyText(request)).jsonObject["botId"]?.jsonPrimitive?.contentOrNull?.let {
                        clearedChats += it
                        written.remove(chatKey(it, null))
                    }
                    respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
                "/api/app/thread/export" -> respond("""{"fileName":"chat.md","markdown":"# Chat"}""", HttpStatusCode.OK, json)
                "/api/app/bot-sections" -> {
                    val body = Json.parseToJsonElement(bodyText(request)).jsonObject
                    val id = "section-${seq.incrementAndGet()}"
                    sections[id] = body.getValue("name").jsonPrimitive.content
                    changeChat(body["botId"]?.jsonPrimitive?.contentOrNull) { it.copy(section = id) }
                    respond("""{"id":"$id"}""", HttpStatusCode.OK, json)
                }
                "/api/app/thread/side-chats" -> if (request.method.value == "POST") respond("""{"id":"side-2"}""", HttpStatusCode.OK, json) else respond(sideChats, HttpStatusCode.OK, json)
                "/api/app/search" -> respond(FakeSearch.answer(request.url.parameters["q"].orEmpty(), request.headers["x-nadi2-space-id"].orEmpty(), trip), HttpStatusCode.OK, json)
                "/api/app/skills" -> respond(SKILLS, HttpStatusCode.OK, json)
                "/api/app/voice/prepare" -> respond("""{"ready":true,"utterances":["Hello."]}""", HttpStatusCode.OK, json)
                // The voice never comes, so pictures of a message being read make no sound.
                "/api/app/voice/speak", "/api/app/voice/transcribe" -> {
                    val heard = voice.heard ?: kotlinx.coroutines.awaitCancellation()
                    respond("""{"text":${JsonPrimitive(heard)}}""", HttpStatusCode.OK, json)
                }
                "/api/app/skills/curated" -> respond(CURATED_SKILLS, HttpStatusCode.OK, json)
                "/api/app/apps/catalog" -> respond(APP_CATALOG, HttpStatusCode.OK, json)
                "/api/app/apps/accounts" -> respond(APP_ACCOUNTS, HttpStatusCode.OK, json)
                "/api/app/spaces" -> if (request.method.value == "POST") {
                    val id = "space-${seq.incrementAndGet()}"
                    spaces = spaces + FakeSpace(id, Json.parseToJsonElement(bodyText(request)).jsonObject.getValue("name").jsonPrimitive.content)
                    respond("""{"id":"$id"}""", HttpStatusCode.OK, json)
                } else {
                    spacesServed.incrementAndGet()
                    respond(if (empty) emptySpacesJson() else spacesJson(bots.values.toList(), working, chats, if (showcase) Showcase.bots() else emptyList(), spaces, sections, removedGroups, tripGroup.takeIf { trip }, tripGroup.restricted).let(chatFiles::spaces).let(organization::spaces).let { if (account.unifiedInbox) inOrganizations(it) else if (account.twoOrganizations) ofOrganization(it, second = request.headers["x-nadi2-space-id"].orEmpty() !in listOf("", "personal")) else it }.let(phone::dressed), HttpStatusCode.OK, json)
                }
                "/api/app/models" -> respond(MODELS_JSON, HttpStatusCode.OK, json)
                "/api/app/models/credentials" -> respond(CREDENTIALS_JSON, HttpStatusCode.OK, json)
                // Creating and changing bots: the routes the app asks for, which the real server does not have yet.
                "/api/app/bots" -> if (request.method.value == "POST") {
                    val body = Json.parseToJsonElement(bodyText(request)).jsonObject
                    val id = "bot-${seq.incrementAndGet()}"
                    val bot = FakeBotProfile(
                        id = id,
                        name = body["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        description = body["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        instructions = "",
                        color = body["color"]?.jsonPrimitive?.contentOrNull ?: "#3EC5A8",
                        createdAt = Clock.System.now(),
                    )
                    bots[id] = bot
                    respond(bot.json(), HttpStatusCode.OK, json)
                } else {
                    val here = if (request.headers["x-nadi2-space-id"] == "work") WORK_BOTS else bots.values
                    respond(here.joinToString(",", "[", "]") { it.json() }, HttpStatusCode.OK, json)
                }
                "/api/app/routines" -> respond(routines.filter { it.first in request.url.parameters["botIds"].orEmpty().split(',') }.joinToString(",", "[", "]") { (bot, routine) -> """{"botId":"$bot","routines":[$routine]}""" }, HttpStatusCode.OK, json)
                "/api/app/notifications/push" -> {
                    if (showcase) println("Demo server: push registered ${(request.body as? io.ktor.http.content.TextContent)?.text}")
                    respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
                "/api/app/notifications/events" -> {
                    eventsAsked.incrementAndGet()
                    if (offline) return@addHandler respond("", HttpStatusCode.ServiceUnavailable)
                    // An event stream that stays open, so the list shows as live (no "Reconnecting…").
                    val channel = ByteChannel()
                    channel.writeStringUtf8("data: {\"type\":\"heartbeat\"}\n\n")
                    channel.flush()
                    live.incrementAndGet()
                    listening += channel
                    // The demo stays open long enough for a silent stream to count as lost.
                    if (showcase) replyScope.launch {
                        while (true) {
                            delay(10_000)
                            runCatching {
                                channel.writeStringUtf8("data: {\"type\":\"heartbeat\"}\n\n")
                                channel.flush()
                            }.getOrElse { break }
                        }
                    }
                    respond(
                        channel,
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "text/event-stream"),
                    )
                }
                "/api/app/files" -> if (holdsUploads) kotlinx.coroutines.awaitCancellation() else respond("""{"id":"file-${seq.incrementAndGet()}","name":"file","mimeType":"application/pdf","size":1}""", HttpStatusCode.OK, json)
                "/api/app/files/${Showcase.videoId}" -> respond(Showcase.video(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "video/mp4"))
                else -> if (showcase && request.url.encodedPath.startsWith("/api/app/files/")) {
                    val chosen = Showcase.file(request.url.encodedPath.substringAfterLast('/'))
                    val (bytes, type) = chosen ?: (Showcase.photo(request.url.encodedPath.last().digitToInt()) to "image/jpeg")
                    respond(bytes, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, type))
                } else if (request.url.encodedPath.startsWith("/api/app/pages/")) {
                    if (Showcase.pageMode == "slow") delay(1.minutes)
                    if (Showcase.pageMode == "missing") {
                        respond("""{"error":"not_found"}""", HttpStatusCode.NotFound, json)
                    } else {
                        respond(Showcase.page(request.url.encodedPath.substringAfterLast('/')), HttpStatusCode.OK, json)
                    }
                } else if (request.url.encodedPath.startsWith("/api/app/bot-sections/")) {
                    val id = request.url.encodedPath.removePrefix("/api/app/bot-sections/").substringBefore('/')
                    if (request.url.encodedPath.endsWith("/remove")) sections.remove(id) else sections[id] = Json.parseToJsonElement(bodyText(request)).jsonObject.getValue("name").jsonPrimitive.content
                    respond("""{"id":"$id"}""", HttpStatusCode.OK, json)
                } else if (request.method.value == "GET" && request.url.encodedPath.endsWith("/routines")) {
                    respond(routines.filter { "/${it.first}/" in request.url.encodedPath }.joinToString(",", "[", "]") { it.second }, HttpStatusCode.OK, json)
                } else if (request.url.encodedPath.startsWith("/api/app/space")) {
                    managing.answer(request.url.encodedPath.removePrefix("/api/app/"), request.method.value == "POST", bodyText(request))
                        ?.let { respond(it, HttpStatusCode.OK, json) } ?: respond("", HttpStatusCode.NotFound)
                } else if (request.url.encodedPath == "/api/app/vault-bots") {
                    respond(FakeVault.BOTS, HttpStatusCode.OK, json)
                } else if (request.url.encodedPath == "/api/app/bots/email-addresses") {
                    respond(FakeVault.ADDRESSES, HttpStatusCode.OK, json)
                } else if (request.url.encodedPath == "/api/app/audit-events") {
                    respond(FakeActivityLog.page(request.url.parameters["action"], request.url.parameters["cursor"]), HttpStatusCode.OK, json)
                } else if (request.url.encodedPath.startsWith("/api/app/vault")) {
                    val ofSpace = request.url.parameters["scope"] == "space" || "\"scope\":\"space\"" in bodyText(request)
                    val (status, answer) = (if (ofSpace) managing.vault else vault).answer(request.url.encodedPath.removePrefix("/api/app/vault").trim('/'), request.method.value == "POST", bodyText(request))
                    respond(answer, HttpStatusCode.fromValue(status), json)
                } else if (request.url.encodedPath.startsWith("/api/app/approvals/")) {
                    approvals.answer(request.url.encodedPath.removePrefix("/api/app/approvals/"), request.method.value == "POST", bodyText(request))
                        ?.let { respond(it, HttpStatusCode.OK, json) } ?: respond("", HttpStatusCode.NotFound)
                } else if (request.url.encodedPath.startsWith("/api/app/memory-provider")) {
                    val ofSpace = request.url.parameters["scope"] == "space" || "\"scope\":\"space\"" in bodyText(request)
                    respond((if (ofSpace) managing.memory else memory).provider(request.url.encodedPath.removePrefix("/api/app/memory-provider").trim('/'), request.method.value == "POST", bodyText(request)), HttpStatusCode.OK, json)
                } else if (request.url.encodedPath.startsWith("/api/app/memory")) {
                    memory.answer(request.url.encodedPath.removePrefix("/api/app/memory").trim('/'), request.url.parameters["scope"], request.url.parameters["botId"], bodyText(request))
                        ?.let { respond(it, HttpStatusCode.OK, json) } ?: respond("""{"code":"CONFLICT","status":409,"message":"Memory changed"}""", HttpStatusCode.Conflict, json)
                } else if (request.url.encodedPath.startsWith("/api/app/bots/")) {
                    val id = request.url.encodedPath.removePrefix("/api/app/bots/").substringBefore('/')
                    val action = request.url.encodedPath.substringAfterLast('/')
                    if (request.url.encodedPath.endsWith("/instructions/restore")) {
                        val old = bots.getValue(id)
                        val wanted = Json.parseToJsonElement(bodyText(request)).jsonObject.getValue("versionId").jsonPrimitive.content
                        val history = Json.parseToJsonElement(old.settings.getValue("instructionHistory")).jsonArray
                        val back = history.first { it.jsonObject.getValue("id").jsonPrimitive.content == wanted }.jsonObject.getValue("instructions").jsonPrimitive.content
                        val now = FakeBotProfile.version("v-${seq.incrementAndGet()}", old.instructions, "Restore", Clock.System.now().toString())
                        val restored = old.copy(instructions = back, settings = old.settings + ("instructionHistory" to (listOf(now) + history.map { it.toString() }).joinToString(",", "[", "]")))
                        bots[id] = restored
                        return@addHandler respond(restored.json(), HttpStatusCode.OK, json)
                    }
                    if (action == "archive" || action == "restore") {
                        changeChat(id) { it.copy(archived = action == "archive") }
                        return@addHandler respond("""{"ok":true}""", HttpStatusCode.OK, json)
                    }
                    if (bots.containsKey(id) && (action == "remove" || action == "remove-preview")) {
                        // Every made-up group has two bots, so it goes with either.
                        val going = FakeGroups.membersByName.filterValues { id in it }.keys - removedGroups
                        if (action == "remove-preview") {
                            return@addHandler respond(going.joinToString(",", "[", "]") { """{"id":"$it","name":"$it"}""" }, HttpStatusCode.OK, json)
                        }
                        changeChat(id) { it.copy(removed = true) }
                        bots.remove(id)
                        removedGroups += going
                        return@addHandler respond("""{"ok":true,"removedGroupIds":[${going.joinToString(",") { "\"$it\"" }}]}""", HttpStatusCode.OK, json)
                    }
                    if (request.url.encodedPath.endsWith("/computer/preview")) return@addHandler respond("""{"image":"${fakeScreen()}"}""", HttpStatusCode.OK, json)
                    val bot = bots[id] ?: return@addHandler respond("""{"code":"BOT_NOT_FOUND","status":404,"message":"No such bot"}""", HttpStatusCode.NotFound, json)
                    if (action == "email") {
                        return@addHandler respond("""{"domain":"example.test","address":${bot.email?.let { "\"$it\"" }}}""", HttpStatusCode.OK, json)
                    }
                    if (action == "memory-budget") return@addHandler respond(FakeMemory.BUDGET, HttpStatusCode.OK, json)
                    if (action == "mode") {
                        val mode = Json.parseToJsonElement(bodyText(request)).jsonObject.getValue("mode").jsonPrimitive.content
                        val changed = bot.copy(settings = bot.settings + ("computerMode" to "\"$mode\""))
                        bots[id] = changed
                        return@addHandler respond(changed.json(), HttpStatusCode.OK, json)
                    }
                    if (action == "duplicate") {
                        val copy = bot.copy(id = "bot-${seq.incrementAndGet()}", createdAt = Clock.System.now())
                        bots[copy.id] = copy
                        return@addHandler respond(copy.json(), HttpStatusCode.OK, json)
                    }
                    if (action == "models") {
                        val saved = if (request.method.value != "POST") bot else {
                            val list = Json.parseToJsonElement(bodyText(request)).jsonObject.getValue("models").jsonArray.map { it.jsonObject }
                            fun text(key: String) = list.firstOrNull()?.get(key)?.jsonPrimitive?.contentOrNull
                            bot.copy(modelProvider = text("provider"), modelId = text("modelId"), thinkingLevel = text("thinkingLevel"), backups = list.drop(1).map { it.toString() }).also { bots[id] = it }
                        }
                        return@addHandler respond("""{"bot":${saved.json()},"fallbacks":[${saved.backups.joinToString(",")}]}""", HttpStatusCode.OK, json)
                    }
                    if (request.method.value == "POST") {
                        val body = Json.parseToJsonElement(bodyText(request)).jsonObject
                        fun text(key: String) = body[key]?.let { if (it is kotlinx.serialization.json.JsonNull) null else it.jsonPrimitive.contentOrNull }
                        if (text("expectedInstructions").let { it != null && it != bot.instructions }) return@addHandler respond("""{"code":"CONFLICT","status":409,"message":"Instructions changed"}""", HttpStatusCode.Conflict, json)
                        val updated = bot.copy(
                            name = text("name") ?: bot.name,
                            description = text("description") ?: bot.description,
                            instructions = text("instructions") ?: bot.instructions,
                            color = text("color") ?: bot.color,
                            notifyOnFinish = text("notifyOnFinish")?.toBooleanStrictOrNull() ?: bot.notifyOnFinish,
                            modelProvider = if ("modelProvider" in body) text("modelProvider") else bot.modelProvider,
                            modelId = if ("modelId" in body) text("modelId") else bot.modelId,
                            thinkingLevel = if ("thinkingLevel" in body) text("thinkingLevel") else bot.thinkingLevel,
                            settings = bot.settings + body.filterKeys { it in FakeBotProfile.SETTINGS }.mapValues { it.value.toString() },
                        )
                        bots[id] = updated
                        text("pinned")?.toBooleanStrictOrNull()?.let { pinned -> changeChat(id) { it.copy(pinned = pinned) } }
                        if ("sectionId" in body) changeChat(id) { it.copy(section = text("sectionId")) }
                        respond(updated.json(), HttpStatusCode.OK, json)
                    } else {
                        botsServed.incrementAndGet()
                        respond(bot.json(), HttpStatusCode.OK, json)
                    }
                } else {
                    respond("", HttpStatusCode.NotFound)
                }
            }
        }
    }

    private fun bodyText(request: io.ktor.client.request.HttpRequestData): String =
        (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString() ?: "{}"

    /** How long each thing a bot does before it writes its canned reply takes, in milliseconds. */
    @Volatile
    var workPace = 700L

    /** A bot writes the start of its reply after its first tool, then uses the others before the rest. */
    @Volatile
    var writesBetween = false

    /** Has [botId] answer [text] in its open chat, as if it was sent from another device, or as the [routine] of that name. */
    fun ask(text: String, botId: String, routine: String? = null) {
        val key = chatKey(botId, null)
        replies[key] = replyScope.launch { streamReply(key, botId, "run-${seq.incrementAndGet()}", text, JsonObject(emptyMap()), seq.incrementAndGet(), routine) }
    }

    /** The user's message, then the canned reply a few words at a time, as a model streams it. */
    private suspend fun streamReply(key: String, botId: String, runId: String, text: String, sent: JsonObject, said: Long, routine: String? = null) {
        suspend fun emit(type: String, payload: String, n: Long = seq.incrementAndGet()) {
            if (type == "thread.message.created") {
                val said = Json.parseToJsonElement(payload).jsonObject
                val by = if (said["role"]?.jsonPrimitive?.content == "bot") """"botId":"$botId",""" else ""
                val head = Json.parseToJsonElement("""{"id":${said["messageId"]},"threadId":"t",$by"seq":$n,"createdAt":"${Clock.System.now()}"}""").jsonObject
                written.merge(key, listOf(JsonObject(said + head))) { before, new -> before + new }
            }
            hear(key, botId, runId, type, payload, n)
        }
        val passages = (sent["replyQuotes"] as? JsonArray).orEmpty().map { it.jsonObject }
        // As the real server keeps them: a passage's words under another name, or without them what is answered.
        val quotes = if (!findsQuotes) emptyList() else passages.map { JsonObject(it - "text" + ("quote" to it.getValue("text"))) }
        val answered = passages.firstOrNull()?.get("messageId") ?: sent["replyToMessageId"]
        val quote = answered?.let {
            """"replyToMessageId":$it,"replyQuote":${quotes.firstOrNull()?.get("quote") ?: sent["replyQuote"] ?: "\"\""},"replyQuotes":${JsonArray(quotes)},""" +
                """"replyPreview":{"role":"bot","text":"The message this answers"},"""
        }.orEmpty()
        // What was said about a passage that is left out is still said.
        val words = (if (findsQuotes) emptyList() else passages.mapNotNull { it["comment"]?.jsonPrimitive?.contentOrNull }).plus(text).filter { it.isNotEmpty() }.joinToString("\n\n")
        val blocks = (sent["artifactIds"] as? JsonArray).orEmpty().map { """{"kind":"file","artifactId":$it,"name":"Deadlines.pdf","mimeType":"application/pdf","size":240009}""" } +
            """{"kind":"text","text":${JsonPrimitive(words)}}"""
        var finished = false
        try {
            emit("thread.message.created", """{"seq":$said,"role":"user","messageId":"m-$runId-u",$quote"blocks":[${blocks.joinToString(",")}]}""", said)
            emit("run.started", if (routine == null) """{"trigger":"user"}""" else """{"trigger":"routine","routineId":"routine-1","routineName":${JsonPrimitive(routine)}}""")
            delay(workPace)
            // Each tool, with the bot's words for the call. Between two calls it has none, and the app names the step itself.
            suspend fun work(tools: List<Triple<String, String, String>>) = tools.forEach { (tool, words, outcome) ->
                val call = "x-${seq.get()}"
                emit("agent.tool.called", """{"name":"$tool","executionId":"$call"}""")
                emit("thread.progress", """{"text":${JsonPrimitive(words)},"activity":true}""")
                delay(workPace)
                emit("agent.tool.completed", """{"name":"$tool","executionId":"$call","durationMs":900,"outcome":"$outcome"}""")
                emit("thread.progress", """{"text":"","activity":true}""")
                delay(workPace)
            }
            suspend fun write(reply: String) = reply.split(Regex("(?<= )")).forEach { piece ->
                emit("thread.progress", """{"delta":${JsonPrimitive(piece)},"streaming":true}""")
                delay(90)
            }
            val start = if (writesBetween) CANNED_START else ""
            if (writesBetween) {
                work(CANNED_WORK.take(1))
                write(start)
                delay(workPace)
            }
            work(CANNED_WORK.drop(if (writesBetween) 1 else 0))
            write(CANNED_REPLY)
            emit("thread.message.created", """{"role":"bot","messageId":"m-$runId-b","blocks":[$CANNED_STEPS,{"kind":"text","text":${JsonPrimitive(start + CANNED_REPLY)}}]}""")
            emit("run.completed", "{}")
            finished = true
        } finally {
            if (!finished) withContext(NonCancellable) { emit("run.cancelled", "{}") }
        }
    }

    companion object {
        const val TRIP = "Penang trip"

        private val WORK_BOTS = listOf(FakeBotProfile("work-bot-0", "Invoices", "Sends and follows up invoices", "", FakeBots.TRAVEL_COLOR, modelProvider = "openrouter", modelId = "anthropic/claude-opus-5.5"))

        private fun routineOf(bot: String, id: String, name: String, provider: String, model: String) = bot to
            """{"id":"$id","botId":"$bot","name":"$name","prompt":"Do it.","crons":["0 7 * * *"],"timezone":"UTC","active":true,"notify":true,"webhookEnabled":false,"githubEnabled":false,"nextRunAt":null,"createdAt":"2026-12-01T00:00:00.000Z","modelProvider":"$provider","modelId":"$model"}"""

        /** A routine an email starts, of a bot without an address. */
        val EMAIL_ROUTINE = FakeBots.TRAVEL to
            """{"id":"mail-1","botId":"${FakeBots.TRAVEL}","name":"Booking emails","prompt":"Add the booking to the trip plan.","crons":[],"timezone":"UTC","active":true,"notify":true,"webhookEnabled":false,"githubEnabled":false,"emailSenders":"owner","nextRunAt":null,"createdAt":"2026-12-01T00:00:00.000Z"}"""

        /** Routines with a model of their own, by their bot. */
        private val OWN_MODEL_ROUTINES = listOf(
            routineOf(FakeBots.WRITER, "own-1", "Morning briefing", "anthropic", "claude-haiku-5-5"),
            routineOf("work-bot-0", "own-2", "Chase late payments", "anthropic", "claude-opus-5-5"),
        )

        private const val HEARTBEAT_EVENT = "data: {\"id\":\"heartbeat\",\"spaceId\":\"personal\",\"threadId\":\"t\",\"botId\":\"\",\"seq\":0,\"type\":\"heartbeat\",\"createdAt\":\"\",\"payload\":{}}\n\n"

        private const val SKILLS = """[{"id":"s1","name":"weekly-report","description":"Writes the Friday summary from this week's chats"},""" +
            """{"id":"s2","name":"trip-planner","description":"Plans a trip day by day, with times, prices and a map"},""" +
            """{"id":"s3","name":"pdf","description":"Reads, fills in and creates PDF files"}]"""
        private const val APP_CATALOG = """{"categories":[{"id":"work","name":"Work"}],"apps":[{"id":"notion","name":"Notion","category":"work","connect":"sign_in"},""" +
            """{"id":"linear","name":"Linear","category":"work","connect":"sign_in"},{"id":"outlook","name":"Outlook","category":"work","connect":"microsoft"}]}"""
        private const val APP_ACCOUNTS = """{"accounts":[{"id":"a1","appId":"notion","name":"Notion","allBots":true,"kind":"sign_in"},""" +
            """{"id":"a2","appId":"linear","name":"Linear","allBots":true,"kind":"sign_in","status":"needs_sign_in"},""" +
            """{"id":"a3","appId":"outlook","name":"Outlook","allBots":true,"kind":"microsoft"}]}"""
        /** The tools of the canned reply, with the bot's words for each and how it ended. */
        private val CANNED_WORK = listOf(
            Triple("web_search", "Searching the web: a day in George Town", "succeeded"),
            Triple("web_fetch", "Reading: A first visit to George Town, its street food, its clan houses and the best time to go up Penang Hill", "succeeded"),
            Triple("web_fetch", "Reading: Ferry times", "error"),
        )
        private const val CANNED_STEPS = """{"kind":"steps","durationMs":9000,"steps":[{"label":"Web search","count":1,"outcomes":{"succeeded":1}},""" +
            """{"label":"Web fetch","count":2,"outcomes":{"succeeded":1,"failed":1}}]}"""
        private const val CANNED_START = "George Town is easy to see on foot, so one day is enough. I will check the opening hours and the ferry next.\n\n"
        private val CANNED_REPLY = """Here is a relaxed day in **George Town**:

1. **08:30** breakfast at a kopitiam on Lebuh Chulia
2. **10:00** street art walk along Armenian Street
3. **12:30** lunch at the hawker centre near the jetty
4. **16:00** tea and a slow walk on the Esplanade

Book the ferry back before 18:00."""

        /** A made-up server address. The MockEngine answers for it; nothing resolves or connects. */
        val CONFIG = Nadi2Config("https://example.test")
        const val TOKEN = "fake-token-for-screenshots"
    }
}

// ---- made-up data ----

/** A chat's opening exchange, so an opened chat has something to show. */
private fun threadJson(botId: String?, groupId: String?, fresh: Boolean = false): String {
    val now = Clock.System.now()
    fun message(id: String, seq: Int, role: String, text: String, ago: kotlin.time.Duration, bot: String? = null) =
        """{"id":"$id","threadId":"t","seq":$seq,"role":"$role","blocks":[{"kind":"text","text":${JsonPrimitive(text)}}],""" +
            (bot?.let { "\"botId\":\"$it\"," } ?: "") + """"createdAt":"${now - ago}"}"""
    val bot = botId ?: FakeBots.TRAVEL
    // A bot made in the demo has no history yet.
    val messages = if (fresh) emptyList() else listOf(
        message("m1", 1, "user", "Hi! Can you help me with a trip to Penang?", 2.hours),
        message("m2", 2, "bot", "Of course. Tell me when you are going and who is coming, and I will plan the day.", 2.hours - 1.minutes, bot),
    )
    val target = if (groupId != null) "\"groupId\":\"$groupId\"" else "\"botId\":\"$bot\""
    return """{"threadId":"t",$target,"cursor":${messages.size},"olderCursor":null,"messages":[${messages.joinToString(",")}]}"""
}

/**
 * The made-up account. The bot ids below are chosen so that each bot gets the same drawn body as
 * in the design mockups (the body is picked from a hash of the id).
 */
private const val CREDENTIALS_JSON = """[{"id":"c1","provider":"openrouter","label":"OpenRouter","hasKey":true,"isDefault":false},{"id":"c2","provider":"deepseek","label":"DeepSeek","hasKey":true,"isDefault":false}]"""

private val MODELS_JSON = run {
    fun model(provider: String, id: String, label: String, name: String, credit: Boolean) =
        """{"provider":"$provider","id":"$id","label":"$label","thinkingLevels":["off","low","medium","high"],""" +
            if (credit) """"billing":"Uses Nadi Bot credits","managed":true,"providerName":"Nadi Bot Credit","ownKeyProviderName":"$name"}""" else """"billing":"Uses your key","providerName":"$name"}"""
    val credit = listOf("claude-sonnet-5-5" to "Claude Sonnet 5.5", "claude-opus-5-5" to "Claude Opus 5.5", "claude-haiku-5-5" to "Claude Haiku 5.5")
        .map { (id, label) -> model("anthropic", id, label, "Anthropic", credit = true) } +
        listOf(
            "google/gemini-3-pro" to "Google: Gemini 3 Pro", "openai/gpt-5.2" to "OpenAI: GPT-5.2", "deepseek/deepseek-v4.1-flash" to "DeepSeek: DeepSeek V4.1 Flash",
            "moonshotai/kimi-k3" to "MoonshotAI: Kimi K3", "x-ai/grok-5-fast" to "xAI: Grok 5 Fast", "z-ai/glm-5.3" to "Z.ai: GLM 5.3",
        ).map { (id, label) -> model("openrouter", id, label, "OpenRouter", credit = true) }
    val openRouter = listOf("anthropic/claude-sonnet-5.5" to "Anthropic: Claude Sonnet 5.5", "anthropic/claude-opus-5.5" to "Anthropic: Claude Opus 5.5", "qwen/qwen-max" to "Qwen: Qwen Max", "x-ai/grok-5" to "xAI: Grok 5")
        .map { (id, label) -> model("openrouter", id, label, "OpenRouter", credit = false) }
    val others = listOf(model("deepseek", "deepseek-v4", "DeepSeek V4", "DeepSeek", credit = false), model("openai", "gpt-6", "GPT-6", "OpenAI", credit = false), model("mistral", "mistral-large", "Mistral Large", "Mistral", credit = false))
    (credit + openRouter + others).joinToString(",", "[", "]")
}

/** A made-up bot as `GET /bots/{botId}` answers it. */
data class FakeBotProfile(
    val id: String,
    val name: String,
    val description: String,
    val instructions: String,
    val color: String,
    val notifyOnFinish: Boolean = true,
    val modelProvider: String? = null,
    val modelId: String? = null,
    val thinkingLevel: String? = null,
    /** Its backups, as the JSON objects `GET /bots/{botId}/models` lists. */
    val backups: List<String> = emptyList(),
    val createdAt: kotlin.time.Instant? = null,
    /** Its last message, as the archived list shows it. */
    val preview: String = "",
    /** Its switches and lists, by field, as JSON. */
    val settings: Map<String, String> = SETTINGS,
    /** The address claimed for it. */
    val email: String? = null,
) {
    fun json(): String {
        fun q(value: String?) = value?.let { JsonPrimitive(it).toString() } ?: "null"
        return """{"id":"$id","spaceId":"personal","name":${q(name)},"title":"","description":${q(description)},"instructions":${q(instructions)},
            "color":"$color","notifyOnFinish":$notifyOnFinish,"pinned":false,"sectionId":null,"archivedAt":null,"unread":false,
            "parentBotId":null,"memoryScope":null,"threadId":"t-$id","preview":${q(preview)},"status":"idle",
            "updatedAt":"2026-12-10T08:15:00Z","createdAt":"2026-12-01T08:15:00Z","voiceId":null,${settings.entries.joinToString(",") { (key, value) -> "\"$key\":$value" }},
            "modelProvider":${q(modelProvider)},"modelId":${q(modelId)},"thinkingLevel":${q(thinkingLevel)},"teamChatAmbientEnabled":false,
            "teamChatRules":"","webhookConfigured":false}"""
    }

    companion object {
        /** What a new bot starts with. */
        val SETTINGS = mapOf(
            "computerMode" to "\"team\"", "autoSpeak" to "false", "dailyCheckIns" to "true", "replyMode" to "\"chat\"", "fleetManagement" to "true", "crossSpaceCommunication" to "true",
            "disabledBuiltinTools" to "[]", "conversationMode" to "\"shared\"", "canChangeConversationMode" to "true", "access" to "\"space\"", "canEdit" to "true",
        )

        fun version(id: String, instructions: String, reason: String, at: String) =
            """{"id":"$id","instructions":${JsonPrimitive(instructions)},"reason":${JsonPrimitive(reason)},"createdAt":"$at"}"""

        private val writerHistory = listOf(
            version("v3", "Write in a warm, plain voice. Keep emails under 200 words.", "Manual edit", "2026-12-08T02:10:00Z"),
            version("v2", "Write in a warm voice.", "You asked me to keep emails shorter", "2026-12-03T07:42:00Z"),
            version("v1", "", "Manual edit", "2026-12-01T08:15:00Z"),
        ).joinToString(",", "[", "]")

        fun initial() = listOf(
            FakeBotProfile(FakeBots.NADI, "Nadi", "Your everyday helper for plans, notes and pages", "Keep answers short. Save plans as pages.", FakeBots.NADI_COLOR),
            FakeBotProfile(
                FakeBots.WRITER, "Writer", "Drafts emails, posts and notes in your voice",
                "Write in a warm, plain voice. Keep emails under 150 words. Sign off with my first name, Aina.", FakeBots.WRITER_COLOR,
                email = "writer@example.test", settings = SETTINGS + ("instructionHistory" to writerHistory),
            ),
            FakeBotProfile(
                FakeBots.RESEARCHER, "Researcher", "Finds good sources and sums them up", "Cite every source with a link.", FakeBots.RESEARCHER_COLOR,
                modelProvider = "openrouter", modelId = "anthropic/claude-opus-5.5", backups = listOf("""{"provider":"deepseek","modelId":"deepseek-v4"}"""),
            ),
            FakeBotProfile(FakeBots.TRAVEL, "Travel planner", "Plans trips, days out and the ferry times", "", FakeBots.TRAVEL_COLOR, notifyOnFinish = false, preview = "Your Penang day plan is ready."),
        )
    }
}

/** How a made-up bot's chat stands in the list. */
data class FakeChat(
    val pinned: Boolean = false,
    val unread: Boolean = false,
    val archived: Boolean = false,
    val snoozedUntil: kotlin.time.Instant? = null,
    val section: String? = null,
    /** Deleted for good. */
    val removed: Boolean = false,
) {
    companion object {
        fun initial() = mapOf(FakeBots.NADI to FakeChat(pinned = true, unread = true), FakeBots.WRITER to FakeChat(unread = true, section = "writing"), FakeBots.RESEARCHER to FakeChat(section = "writing"))
    }
}

/** A made-up space: how many of its chats are unread, for one with no chats of its own in the fake, and whether it is [shared], when the server says so. */
data class FakeSpace(val id: String, val name: String, val unread: Int = 0, val shared: Boolean? = null) {
    companion object {
        /** Only this person reads its chats. */
        val OWN = listOf(FakeSpace("personal", "Personal", shared = false))
        val ONE = listOf(FakeSpace("personal", "Personal"))
        val TWO = ONE + FakeSpace("work", "Work", unread = 4)
        val THREE = TWO + FakeSpace("school", "School")
        val SIX = TWO + listOf(FakeSpace("family", "Family"), FakeSpace("university", "University", 5), FakeSpace("residents", "Residents", 2), FakeSpace("club", "Book club", 1))

        val SECTIONS = mapOf("writing" to "Writing and research")
    }
}

/** What the server's description says of a route: only that it is there, or also the fields the app looks for. */
private fun described(path: String, method: String): String {
    val fields = ServerRoute.entries.filter { it.path == path && it.method.lowercase() == method }.mapNotNull { it.field }.ifEmpty { return "{}" }
    return """{"requestBody":{"content":{"application/json":{"schema":{"properties":{${fields.joinToString(",") { "\"$it\":{}" }}}}}}}}"""
}

private fun openApi(routes: List<Pair<String, String>>) =
    routes.groupBy({ it.first }, { it.second }).entries.joinToString(",", """{"openapi":"3.1.0","paths":{""", "}}") { (path, methods) ->
        "\"$path\":{${methods.distinct().joinToString(",") { "\"$it\":${described(path, it)}" }}}"
    }

/** The made-up bots: ids and colours, shared with the harness's specimen screens. */
object FakeBots {
    const val NADI = "bot-nadi-225"
    const val WRITER = "bot-writer-13"
    const val TRAVEL = "bot-travel-154"
    const val RESEARCHER = "bot-researcher-688"

    const val NADI_COLOR = "#FF781C"
    const val WRITER_COLOR = "#A27952"
    const val TRAVEL_COLOR = "#A97EFE"
    const val RESEARCHER_COLOR = "#2A92FE"
}

/** The made-up groups, whose names are also their ids, and their bots. */
private object FakeGroups {
    const val FAMILY = "Family"
    const val LAUNCH = "Launch team"
    val membersByName = mapOf(FAMILY to setOf(FakeBots.TRAVEL, FakeBots.WRITER), LAUNCH to setOf(FakeBots.WRITER, FakeBots.RESEARCHER))
}

private fun emptySpacesJson(): String {
    val personal = """{"id":"personal","name":"Personal","isDefault":true,"hasContent":false,"bots":[],"groups":[],
        "externalConversations":[],"botSections":[]}"""
    return """{"current":{"id":"personal","name":"Personal","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[$personal]}"""
}

/** Only the spaces of the organization the request acts in: the personal one, or the others. */
private fun ofOrganization(json: String, second: Boolean): String {
    val all = Json.parseToJsonElement(json).jsonObject
    val spaces = all.getValue("spaces").jsonArray.filter { (it.jsonObject.getValue("id").jsonPrimitive.content != "personal") == second }
    return JsonObject(all + mapOf("spaces" to JsonArray(spaces), "current" to JsonObject(all.getValue("current").jsonObject + spaces.first().jsonObject.filterKeys { it == "id" || it == "name" }))).toString()
}

/** The personal space in one organization and the others in a second, as the unified inbox lists them. */
private fun inOrganizations(json: String): String = json
    .replace(""""isDefault":true,"hasContent"""", """"isDefault":true,"inboxOrganization":{"id":"o1","name":"Personal"},"hasContent"""")
    .replace(""""isDefault":false,"hasContent"""", """"isDefault":false,"inboxOrganization":{"id":"o2","name":"Acme"},"hasContent"""")

private fun spacesJson(profiles: List<FakeBotProfile>, working: Set<String>, chats: Map<String, FakeChat>, more: List<String>, spaces: List<FakeSpace>, sections: Map<String, String>, removedGroups: Set<String>, trip: FakeTripGroup?, restricted: Set<String>): String {
    val now = Clock.System.now()
    fun at(ago: kotlin.time.Duration) = (now - ago).toString()

    fun bot(id: String, space: String, name: String, color: String, preview: String, ago: kotlin.time.Duration): String? {
        val chat = chats[id] ?: FakeChat()
        if (chat.archived || chat.removed) return null
        return """{"id":"$id","spaceId":"$space","name":"$name","title":${JsonPrimitive(profiles.firstOrNull { it.id == id }?.description.orEmpty())},"color":"$color","notifyOnFinish":false,"pinned":${chat.pinned},${if (id in restricted) "\"access\":\"selected\"," else ""}
            "sectionId":${chat.section?.let { "\"$it\"" }},"unread":${chat.unread},"snoozedUntil":${chat.snoozedUntil?.let { "\"$it\"" }},"parentBotId":null,"preview":"$preview","status":"${if (id in working) "running" else "idle"}","updatedAt":"${at(ago)}"}"""
    }

    fun member(id: String, name: String, color: String) = """{"botId":"$id","name":"$name","color":"$color"}"""

    fun group(id: String, space: String, name: String, members: String, preview: String, ago: kotlin.time.Duration, pinned: Boolean = false) =
        """{"id":"$id","spaceId":"$space","name":"$name","pinned":$pinned,"sectionId":null,"members":[$members],
            "preview":"$preview","unread":false,"updatedAt":"${at(ago)}"}"""

    val nadi = FakeBots.NADI_COLOR
    val writer = FakeBots.WRITER_COLOR
    val travel = FakeBots.TRAVEL_COLOR
    val researcher = FakeBots.RESEARCHER_COLOR
    val byId = profiles.associateBy { it.id }
    fun name(id: String, fallback: String) = byId[id]?.name ?: fallback
    fun color(id: String, fallback: String) = byId[id]?.color ?: fallback
    val made = profiles.filter { it.createdAt != null }.map {
        bot(it.id, "personal", it.name, it.color, it.preview, now - it.createdAt!!)
    }
    val personalBots = listOf(
        bot(FakeBots.NADI, "personal", name(FakeBots.NADI, "Nadi"), color(FakeBots.NADI, nadi), "I saved your weekly plan as a page.", 12.minutes),
        bot(FakeBots.WRITER, "personal", name(FakeBots.WRITER, "Writer"), color(FakeBots.WRITER, writer), "Here is a short thank you note for the team.", 1.hours + 30.minutes),
        bot(FakeBots.RESEARCHER, "personal", name(FakeBots.RESEARCHER, "Researcher"), color(FakeBots.RESEARCHER, researcher), "I found three good sources on sleep and memory.", 1.days + 2.hours),
        bot(FakeBots.TRAVEL, "personal", name(FakeBots.TRAVEL, "Travel planner"), color(FakeBots.TRAVEL, travel), "Your Penang day plan is ready.", 4.days + 3.hours),
    ) + made + more
    val family = group(
        FakeGroups.FAMILY, "personal", FakeGroups.FAMILY,
        "${member(FakeBots.TRAVEL, "Travel planner", travel)},${member(FakeBots.WRITER, "Writer", writer)}",
        "Travel planner: Dinner is at 7:30 on Saturday", 1.days + 1.hours, pinned = true,
    )
    val launch = group(
        FakeGroups.LAUNCH, "work", FakeGroups.LAUNCH,
        "${member(FakeBots.WRITER, "Writer", writer)},${member(FakeBots.RESEARCHER, "Researcher", researcher)}",
        "Writer: The first draft is in the doc.", 10.days,
    )
    val penang = trip?.json()
    val personal = """{"id":"personal","name":${JsonPrimitive(spaces.firstOrNull { it.id == "personal" }?.name ?: "Personal")},"isDefault":true,"hasContent":true,"canRename":true,"canDelete":false,"shared":${spaces.firstOrNull { it.id == "personal" }?.shared},"botCount":${personalBots.size},"bots":[${personalBots.filterNotNull().joinToString(",")}],
        "groups":[${listOfNotNull(family.takeUnless { FakeGroups.FAMILY in removedGroups }, penang).joinToString(",")}],"externalConversations":[],"botSections":[${sections.entries.withIndex().joinToString(",") { (i, s) ->
        """{"id":"${s.key}","name":${JsonPrimitive(s.value)},"position":$i,"createdAt":"${at(9.days)}","updatedAt":"${at(9.days)}"}"""
    }}]}"""
    // The other spaces have a few bots with work in them, so their tabs have something to say.
    val topics = listOf("Invoices", "Standup notes", "Hiring", "Launch plan", "Suppliers")
    val others = spaces.drop(1).map { space ->
        val theirs = List(space.unread) { n ->
            """{"id":"${space.id}-bot-$n","spaceId":"${space.id}","name":"${topics[n % topics.size]}","title":"","color":"${listOf(travel, researcher, nadi, writer)[n % 4]}","notifyOnFinish":false,"pinned":false,
                "sectionId":null,"unread":true,"parentBotId":null,"preview":"There is something new to read.","status":"idle","updatedAt":"${at((n + 1).hours)}"}"""
        }
        """{"id":"${space.id}","name":${JsonPrimitive(space.name)},"isDefault":false,"hasContent":true,"canRename":true,"canDelete":true,"botCount":${theirs.size},"bots":[${theirs.joinToString(",")}],
        "groups":[${if (space.id == "work" && FakeGroups.LAUNCH !in removedGroups) launch else ""}],"externalConversations":[],"botSections":[]}"""
    }
    return """{"current":{"id":"personal","name":"Personal","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[${(listOf(personal) + others).joinToString(",")}]}"""
}

private const val CURATED_SKILLS = """[{"name":"xlsx","mark":"XL","line":"Read, change and make spreadsheets.","added":false},{"name":"pdf","mark":"PDF","line":"Read, fill and join PDF files.","added":true}]"""

/** A sign-in page on a bot's screen, as `GET /bots/{botId}/computer/preview` sends it. */
internal fun fakeScreen(): String {
    val image = java.awt.image.BufferedImage(1280, 800, java.awt.image.BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
    fun box(rgb: Int, x: Int, y: Int, w: Int, h: Int) {
        g.color = java.awt.Color(rgb)
        g.fillRoundRect(x, y, w, h, 16, 16)
    }
    box(0xEEF1F5, -20, -20, 1320, 840)
    box(0xD5DBE4, -20, -20, 1320, 84)
    box(0xFFFFFF, 160, 14, 900, 36)
    box(0xFFFFFF, 400, 180, 480, 440)
    box(0xF4F6F9, 440, 330, 400, 56)
    box(0xF4F6F9, 440, 410, 400, 56)
    box(0x0B6E4F, 440, 500, 400, 60)
    g.color = java.awt.Color(0x1F2933)
    g.font = java.awt.Font("SansSerif", java.awt.Font.BOLD, 34)
    g.drawString("Penang Hotels", 440, 260)
    g.font = java.awt.Font("SansSerif", java.awt.Font.PLAIN, 22)
    g.drawString("Sign in to see your booking", 440, 300)
    g.dispose()
    val out = java.io.ByteArrayOutputStream()
    javax.imageio.ImageIO.write(image, "png", out)
    return "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(out.toByteArray())
}

/** A chat with nothing in it. */
internal const val NO_MESSAGES = """{"threadId":"t","olderCursor":null,"messages":[]}"""
