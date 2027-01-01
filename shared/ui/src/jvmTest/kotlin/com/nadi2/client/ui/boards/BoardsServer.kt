package com.nadi2.client.ui.boards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FixedDates
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.pages.LocalPageWeb
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.withSystemDates
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What the app sent: where to, in which Space, and the body. */
internal class Sent(val path: String, val space: String?, val body: String)

private const val CUSTOMER_FIELDS = """[{"id":"name","name":"Name","type":"text","primary":true,"required":true},
    {"id":"status","name":"Status","type":"select","options":[{"id":"lead","label":"Lead","color":"blue"},{"id":"talking","label":"Talking","color":"orange"},{"id":"won","label":"Won","color":"green"}]},
    {"id":"phone","name":"Phone","type":"phone"},{"id":"next","name":"Next follow-up","type":"date"}]"""

/**
 * The boards of a person in the Spaces `home` and `work`. It keeps what the app changes, and as the
 * real server does, it does not find a board in another Space than its own.
 */
internal class BoardsServer(private val missing: Boolean = false) {
    val sent = CopyOnWriteArrayList<Sent>()

    /** The Space each request about boards named. */
    val readIn = CopyOnWriteArrayList<String?>()

    /** The status that changes to items and boards are answered with, when it is not success. */
    @Volatile
    var refuses: Int? = null

    /** The items cannot be read. */
    @Volatile
    var keepsItems = false

    /** What an item is linked with, by its id; one that is null here cannot be read. */
    val links = java.util.concurrent.ConcurrentHashMap<String, () -> String?>()

    private val boards = LinkedHashMap<String, JsonObject>()
    private val items = HashMap<String, List<JsonObject>>()
    private val spaces = HashMap<String, String>()
    private val pins = LinkedHashSet<String>()
    private val events = CopyOnWriteArrayList<ByteChannel>()
    private val chatEvents = CopyOnWriteArrayList<ByteChannel>()

    /** The messages of each chat, by its bot, as the server writes them. */
    val talks = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** The saved pages, by their ids. */
    val pages = java.util.concurrent.ConcurrentHashMap<String, String>()
    private var seq = 100L
    private var made = 0

    fun board(id: String, name: String, space: String = "home", fields: String = CUSTOMER_FIELDS, icon: String? = null) = apply {
        boards[id] = Json.parseToJsonElement(
            """{"id":"$id","spaceId":"$space","name":"$name","icon":${icon?.let { "\"$it\"" }},"iconColor":null,"createdByBotId":null,"createdByUserId":"me","memberUserId":null,"kind":null,"fields":$fields,"views":[],"archivedAt":null,"createdAt":"2027-01-01T00:00:00.000Z","updatedAt":"2027-01-01T00:00:00.000Z"}""",
        ).jsonObject
        spaces[id] = space
        items.getOrPut(id) { emptyList() }
    }

    fun item(board: String, id: String, vararg values: Pair<String, String>) = apply { items[board] = items.getValue(board) + record(id, board, JsonObject(values.associate { it.first to JsonPrimitive(it.second) })) }

    /** Writes [values] into an item as a bot does. */
    fun write(board: String, id: String, vararg values: Pair<String, String>) = synchronized(this) {
        items[board] = items.getValue(board).map { item ->
            if (item.getValue("id").jsonPrimitive.content != id) item else JsonObject(item + ("values" to JsonObject(item.getValue("values").jsonObject + values.associate { it.first to JsonPrimitive(it.second) })))
        }
    }

    /** The bot of a chat changes [values] of an item, or adds it, [at] this moment, as it does with a call of its own, and the app hears of it. */
    fun works(board: String, id: String, vararg values: Pair<String, String>, at: String = "2027-01-12T02:00:00.000Z", run: String = "r1", bot: String = "writer", ends: Boolean = false) {
        synchronized(this) {
            val before = items.getValue(board).firstOrNull { it.getValue("id").jsonPrimitive.content == id }
            val item = before ?: JsonObject(record(id, board, JsonObject(emptyMap())) + mapOf("createdByBotId" to JsonPrimitive(bot), "createdAt" to JsonPrimitive(at)))
            val after = JsonObject(item + mapOf("updatedAt" to JsonPrimitive(at), "values" to JsonObject(item.getValue("values").jsonObject + values.associate { it.first to JsonPrimitive(it.second) })))
            items[board] = listOf(after) + (items.getValue(board) - listOfNotNull(before).toSet())
        }
        val call = "call-$seq"
        chat("agent.tool.called", """{"name":"save_collection","executionId":"$call"}""", run, bot, at)
        chat("agent.tool.completed", """{"name":"save_collection","executionId":"$call","durationMs":20,"outcome":"succeeded"}""", run, bot, at)
        if (ends) chat("run.completed", "{}", run, bot, at)
        tell()
    }

    /** What the open chat hears. */
    fun chat(type: String, payload: String, run: String = "r1", bot: String = "writer", at: String = "2027-01-12T02:00:00.000Z") = runBlocking {
        val now = seq++
        for (channel in chatEvents) runCatching {
            channel.writeStringUtf8("data: {\"id\":\"e$now\",\"seq\":$now,\"type\":\"$type\",\"spaceId\":\"home\",\"threadId\":\"t\",\"botId\":\"$bot\",\"runId\":\"$run\",\"createdAt\":\"$at\",\"payload\":$payload}\n\n")
            channel.flush()
        }
    }

    /** Whether a chat is open and hears what is said. */
    val isHeard: Boolean get() = chatEvents.isNotEmpty()

    fun remove(board: String) = synchronized(this) { boards.remove(board) }

    /** When items are made, on the server's clock. */
    var madeAt = "2027-01-08T03:00:00.000Z"

    private fun record(id: String, board: String, values: JsonObject) = Json.parseToJsonElement(
        """{"id":"$id","collectionId":"$board","spaceId":"${spaces[board]}","values":$values,"startsAt":null,"endsAt":null,"allDay":true,"keys":[],"createdByBotId":null,"createdByUserId":"me","archivedAt":null,"createdAt":"$madeAt","updatedAt":"$madeAt"}""",
    ).jsonObject

    /** Two customers and a third with no status, and a board of the other Space. */
    fun shop() = board("customers", "Customers", icon = "users").item("customers", "aina", "name" to "Aina", "status" to "talking", "phone" to "012-000 0101", "next" to "2027-01-12")
        .item("customers", "farid", "name" to "Farid", "status" to "lead").item("customers", "siti", "name" to "Siti")
        .board("clients", "Clients at work", space = "work").item("clients", "omar", "name" to "Omar", "status" to "lead")

    fun values(board: String, item: String): JsonObject? = items[board]?.firstOrNull { it.getValue("id").jsonPrimitive.content == item }?.getValue("values")?.jsonObject

    fun fields(board: String): JsonArray = boards.getValue(board).getValue("fields").jsonArray

    fun has(board: String) = board in boards

    /** Writes [fields] as a bot does, and tells the app when [tells]. */
    fun changeFields(board: String, fields: String) {
        boards[board] = JsonObject(boards.getValue(board) + ("fields" to Json.parseToJsonElement(fields)))
    }

    /** What the app hears when a bot has worked. */
    fun tell() = runBlocking {
        for (channel in events) runCatching {
            channel.writeStringUtf8("data: {\"type\":\"collections\"}\n\n")
            channel.flush()
        }
    }

    private fun space(id: String, name: String, bot: String) =
        """{"id":"$id","name":"$name","isDefault":${id == "home"},"hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[{"id":"$bot","spaceId":"$id","name":"${bot.replaceFirstChar(Char::uppercase)}","title":"","color":"#2A92FE",
            "notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2027-01-10T01:00:00Z"}]}"""

    val engine = MockEngine { request ->
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val path = request.url.encodedPath.removePrefix("/api/app/")
        val post = request.method == HttpMethod.Post
        val body = if (post) request.body.toByteArray().decodeToString() else ""
        val named = request.headers["x-nadi2-space-id"]
        val here = named ?: "home"
        if (post) sent += Sent(path, named, body)
        if (path.startsWith("collections") || path.startsWith("sidebar-pins")) readIn += named
        when {
            path == "spaces" -> respond("""{"current":{"id":"$here","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[${space("home", "Home", "writer")},${space("work", "Work", "clerk")}]}""", HttpStatusCode.OK, json)
            path == "me" -> respond("""{"ticketBoardEnabled":false,"userId":"me","email":"aina@example.com","name":"Aina","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"","avatarStyle":"robot","billingEnabled":false}""", HttpStatusCode.OK, json)
            path == "openapi.json" -> respond(ServerRoute.entries.groupBy { it.path }.entries.joinToString(",", """{"paths":{""", "}}") { (at, routes) -> routes.joinToString(",", "\"$at\":{", "}") { "\"${it.method.lowercase()}\":{}" } }, HttpStatusCode.OK, json)
            path.endsWith("events") -> respond(ByteChannel().also { (if (path.startsWith("thread")) chatEvents else events) += it }, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
            path == "thread" -> respond("""{"threadId":"t","botId":"${request.url.parameters["botId"]}","userId":"me","cursor":5,"messages":[${talks[request.url.parameters["botId"]].orEmpty()}],"olderCursor":null,"activeRuns":[]}""", HttpStatusCode.OK, json)
            path.startsWith("pages/") && pages[path.removePrefix("pages/")] != null -> respond(pages.getValue(path.removePrefix("pages/")), HttpStatusCode.OK, json)
            else -> {
                val (status, answer) = synchronized(this@BoardsServer) { answer(path, here, post, body, request.url.parameters["limit"]) } ?: (404 to """{"code":"NOT_FOUND","status":404,"message":"Not found"}""")
                respond(answer, HttpStatusCode.fromValue(status), json)
            }
        }
    }

    private fun answer(path: String, here: String, post: Boolean, body: String, limit: String?): Pair<Int, String>? {
        val parts = path.split('/')
        if (missing || parts[0] != "collections" && parts[0] != "sidebar-pins") return null
        refuses?.let { if (post) return it to """{"code":"X","status":$it,"message":"The server is busy."}""" }
        val sent = if (post) Json.parseToJsonElement(body).jsonObject else JsonObject(emptyMap())
        if (parts[0] == "sidebar-pins") {
            if (!post) return 200 to pins.filter { spaces[it] == here }.mapIndexed { at, id -> pin(at, id) }.joinToString(",", "[", "]")
            val id = sent.getValue("collectionId").jsonPrimitive.content
            if (parts.size > 1) pins -= id else pins += id
            return 200 to if (parts.size > 1) """{"ok":true}""" else pin(0, id)
        }
        if (parts.size == 1) {
            if (!post) return 200 to JsonArray(boards.values.filter { spaces[it.getValue("id").jsonPrimitive.content] == here }.map { JsonObject(it + ("recordCount" to JsonPrimitive(items[it.getValue("id").jsonPrimitive.content].orEmpty().size))) }).toString()
            val id = "made-${++made}"
            board(id, sent.getValue("name").jsonPrimitive.content, here, sent.getValue("fields").toString())
            return 200 to boards.getValue(id).toString()
        }
        val id = parts[1]
        val board = boards[id]?.takeIf { spaces[id] == here } ?: return null
        return when {
            parts.size == 2 -> {
                if (post) boards[id] = JsonObject(board + sent.filterKeys { it == "name" || it == "fields" })
                200 to boards.getValue(id).toString()
            }
            parts[2] == "archive" -> 200 to boards.remove(id).toString()
            parts.size == 3 && !post && keepsItems -> 503 to """{"code":"X","status":503,"message":"The server is busy."}"""
            parts.size == 3 && !post -> 200 to JsonArray(items.getValue(id).take(limit!!.toInt())).toString()
            parts.size == 3 -> {
                val values = sent["values"] as? JsonObject ?: return 400 to """{"code":"BAD_REQUEST","status":400,"message":"values"}"""
                val itemId = sent["recordId"]?.jsonPrimitive?.content ?: "new-${++made}"
                val before = items.getValue(id).firstOrNull { it.getValue("id").jsonPrimitive.content == itemId } ?: record(itemId, id, JsonObject(emptyMap()))
                val after = JsonObject(before + ("values" to JsonObject((before.getValue("values").jsonObject + values).filterValues { it != JsonNull })) + sent.filterKeys { it in setOf("startsAt", "endsAt", "allDay") })
                items[id] = listOf(after) + (items.getValue(id) - before)
                200 to after.toString()
            }
            parts[4] == "archive" -> {
                val gone = items.getValue(id).first { it.getValue("id").jsonPrimitive.content == parts[3] }
                items[id] = items.getValue(id) - gone
                200 to gone.toString()
            }
            else -> (links[parts[3]] ?: { "[]" })()?.let { 200 to it } ?: (503 to """{"code":"X","status":503,"message":"The server is busy."}""")
        }
    }

    private fun pin(at: Int, id: String) = """{"id":"p$id","collectionId":"$id","position":$at,"createdAt":"2027-01-01T00:00:00.000Z","page":null,"collection":{"id":"$id","name":"x","icon":null,"iconColor":null,"kind":null}}"""
}

/** The real home on Boards, or on the chats of a phone, on the 12th of January 2027. [window] is how wide a computer's window is. */
@OptIn(ExperimentalTestApi::class)
internal fun boardsApp(server: BoardsServer, phone: Boolean = false, preferences: LocalPreferences = InMemoryLocalPreferences(), destination: Destination = Destination.BOARDS, offlineDisk: OfflineDisk? = null, window: Int = 1360, commands: AppCommands = AppCommands(), dark: Boolean = false, test: ComposeUiTest.() -> Unit) {
    withSystemDates("en-MY") {
        val width = if (phone) 390 else window
        runDesktopComposeUiTest(width, 844) {
            val config = Nadi2Config("https://example.test")
            val tokens = SessionTokenStore(InMemorySecureStore())
            val session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = server.engine)
            runBlocking {
                tokens.saveToken(config, "t")
                tokens.saveLastServer(config)
                session.restore()
            }
            val now = LocalDateTime(2027, 1, 12, 10, 0).toInstant(TimeZone.currentSystemDefault())
            setContent {
                Nadi2Theme(darkTheme = dark, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                    FixedDates {
                        CompositionLocalProvider(LocalBoardsClock provides { now }, LocalPageWeb provides { _, modifier, _, _ -> Text("the page itself", modifier) }) {
                            Box(Modifier.requiredSize(width.dp, 844.dp)) {
                                HomeScreen(session, session.state.value as SessionState.SignedIn, preferences = preferences, commands = commands.apply { signedIn = true }, initialDestination = destination, offlineDisk = offlineDisk)
                            }
                        }
                    }
                }
            }
            test()
        }
    }
}
