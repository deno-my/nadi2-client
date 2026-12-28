package com.nadi2.client.data.offline

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.ThreadStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.close
import io.ktor.utils.io.writeStringUtf8
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** A made-up server with bots' chats, paged as the real one pages them, behind a network that can go away. */
class KeptServer(private val scope: TestScope, var now: Instant = Instant.parse("2026-12-20T12:00:00Z")) {
    class Row(val id: String, val seq: Long, val role: String, var text: String, val at: Instant, val artifact: String? = null, val hidden: Boolean = false)

    val chats = LinkedHashMap<String, MutableList<Row>>()
    private val cursors = HashMap<String, Long>()
    var user = "aina"
    var up = true
    val asked = mutableListOf<String>()
    private val streams = HashMap<String?, ByteChannel>()

    /** Adds a message, [ago] before now, and answers it. A [hidden] one counts in a page but is left out of it, as a bot's talk with another is. */
    fun say(bot: String, text: String, role: String = "user", ago: Duration = Duration.ZERO, artifact: String? = null, hidden: Boolean = false): Row {
        val chat = chats.getOrPut(bot) { ArrayList() }
        val seq = (cursors[bot] ?: 0) + 1
        cursors[bot] = seq
        return Row("$bot-$seq", seq, role, text, now - ago, artifact, hidden).also { chat += it }
    }

    /** [count] messages a minute apart, the last of them now. */
    fun talk(bot: String, count: Int, last: Duration = Duration.ZERO) = repeat(count) { say(bot, "message ${it + 1}", ago = last + (count - 1 - it).minutes) }

    fun clear(bot: String) {
        chats[bot]?.clear()
        cursors[bot] = (cursors[bot] ?: 0) + 1
    }

    fun delete(bot: String, id: String) {
        chats.getValue(bot).removeAll { it.id == id }
        cursors[bot] = cursors.getValue(bot) + 1
    }

    private fun json(row: Row): JsonObject = JsonObject(
        mapOf(
            "id" to JsonPrimitive(row.id), "threadId" to JsonPrimitive("t"), "seq" to JsonPrimitive(row.seq), "role" to JsonPrimitive(row.role), "createdAt" to JsonPrimitive(row.at.toString()),
            "blocks" to JsonArray(
                listOfNotNull(
                    JsonObject(mapOf("kind" to JsonPrimitive("text"), "text" to JsonPrimitive(row.text))),
                    row.artifact?.let { JsonObject(mapOf("kind" to JsonPrimitive("file"), "artifactId" to JsonPrimitive(it), "name" to JsonPrimitive("a.pdf"), "mimeType" to JsonPrimitive("application/pdf"))) },
                ),
            ),
        ),
    )

    private fun page(bot: String, before: Long, size: Int): Pair<JsonArray, JsonPrimitive> {
        val all = chats[bot].orEmpty().filter { it.seq < before }
        val rows = all.takeLast(size)
        return JsonArray(rows.filter { !it.hidden }.map(::json)) to JsonPrimitive(rows.firstOrNull()?.seq?.takeIf { all.size > rows.size })
    }

    private fun list(): String {
        val bots = chats.map { (id, rows) ->
            val last = rows.lastOrNull()
            """{"id":"$id","spaceId":"home","name":"Bot $id","title":"","description":"","instructions":"","color":"#112233","notifyOnFinish":false,"pinned":false,"sectionId":null,"archivedAt":null,"unread":false,""" +
                """"parentBotId":null,"memoryScope":null,"threadId":"t","preview":${JsonPrimitive(last?.text.orEmpty())},"status":"idle","computerMode":"team","updatedAt":"${last?.at ?: now}","createdAt":"$now","voiceId":null,"autoSpeak":false,""" +
                """"modelProvider":null,"modelId":null,"thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false}"""
        }.joinToString(",")
        val home = """"id":"home","name":"Home","bots":[$bots],"groups":[],"externalConversations":[],"botSections":[]"""
        return """{"current":{$home},"spaces":[{$home,"isDefault":true,"hasContent":true}]}"""
    }

    suspend fun event(bot: String, seq: Long, type: String, payload: String) {
        val event = """{"id":"e$seq","spaceId":"s","threadId":"t","botId":"$bot","seq":$seq,"type":"$type","createdAt":"$now","payload":$payload}"""
        streams.getValue(bot).writeStringUtf8("event: message\ndata: $event\n\n")
        streams.getValue(bot).flush()
    }

    fun drop() {
        up = false
        streams.values.forEach { it.close(IllegalStateException("connection lost")) }
        streams.clear()
    }

    val transport = AppApiTransport(
        Nadi2Config("https://example.test"), { "t" },
        engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(scope.testScheduler)
            addHandler { request ->
                val path = request.url.encodedPath.removePrefix("/api/app")
                val bot = request.url.parameters["botId"]
                asked += path + bot?.let { " $it" }.orEmpty()
                check(up) { "connection refused" }
                if (path.endsWith("/events")) return@addHandler respond(ByteChannel().also { streams[bot] = it }, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                val body = when (path) {
                    "/thread" -> page(bot!!, Long.MAX_VALUE, 40).let { (rows, older) -> """{"threadId":"t","cursor":${cursors[bot] ?: 0},"olderCursor":$older,"messages":$rows}""" }
                    "/thread/messages" -> page(bot!!, request.url.parameters["before"]!!.toLong(), 100).let { (rows, older) -> """{"threadId":"t","olderCursor":$older,"messages":$rows}""" }
                    "/thread/send" -> Json.parseToJsonElement((request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject.let { sent ->
                        val row = say((sent.getValue("botId") as JsonPrimitive).content, (sent.getValue("text") as JsonPrimitive).content)
                        """{"taskId":"k","runId":"r${row.seq}","seq":${row.seq},"runIds":["r${row.seq}"]}"""
                    }
                    "/me" -> """{"userId":"$user","name":"Aina","email":"aina@example.test"}"""
                    "/spaces" -> list()
                    else -> """{"ok":true}"""
                }
                respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        },
    )
    val api = Nadi2AppApi(transport)

    /** The app from its start to its end on one device: the [disk] and [preferences] are what it finds there. */
    inner class App(
        val disk: MemoryOfflineDisk, token: String = "token-$user", server: String = "https://example.test", val preferences: LocalPreferences = InMemoryLocalPreferences(), maxBytes: Long = OfflineStore.MAX_BYTES,
    ) {
        val life = CoroutineScope(scope.backgroundScope.coroutineContext + SupervisorJob(scope.backgroundScope.coroutineContext[Job]))
        val store = OfflineStore(disk, preferences, server, token, life, readUser = { if (up) user else null }, now = { now }, maxBytes = maxBytes, work = StandardTestDispatcher(scope.testScheduler)).also { it.start() }
        val fill = OfflineFill(store, life) { api }

        fun chat(bot: String) = ThreadStore(api, ChatTarget(botId = bot), life, kept = store.chat("bot:$bot"))
        fun list() = ChatListStore({ transport }, life, kept = KeptList(store, home = null, fill = fill))

        fun quit() {
            store.close()
            life.cancel()
        }
    }

    fun disk() = MemoryOfflineDisk { now.toEpochMilliseconds() }
}

internal val ThreadStore.words: List<String> get() = state.value.messages.map(ChatMessage::plainText)
