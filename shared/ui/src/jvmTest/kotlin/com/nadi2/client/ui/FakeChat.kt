package com.nadi2.client.ui

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.PinsStore
import com.nadi2.client.data.thread.ThreadStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * One chat on a made-up server for UI tests: it keeps what was [sent], and a message sent starts a
 * reply that never ends, so the bot stays at work.
 */
internal class FakeChat(
    private val messages: List<String> = emptyList(),
    /** More fields of `GET /thread`, such as `"activeRuns":[...]`, each with a comma before it. */
    private val threadExtra: String = "",
    /** What `GET /thread/pins` answers. */
    var pins: String = "[]",
    /** The status `POST /thread/pin` answers with, and its body. */
    var pinAnswer: Pair<HttpStatusCode, String> = HttpStatusCode.OK to """{"ok":true}""",
    /** The seq read up to before the chat was opened, as `POST /thread/read` answers. */
    private val unreadAfterSeq: Int? = null,
) {
    /** What other paths answer, in place of `{"ok":true}`; a status other than 200 is a refusal. */
    val answers = java.util.concurrent.ConcurrentHashMap<String, Pair<HttpStatusCode, String>>()
    /** What a path answers by what it is asked, before [answers]. */
    val answering = java.util.concurrent.ConcurrentHashMap<String, suspend (Parameters) -> Pair<HttpStatusCode, String>>()
    /** Paths that never answer. */
    val silent = CopyOnWriteArrayList<String>()
    val pinCalls = CopyOnWriteArrayList<JsonObject>()
    /** Other requests with a body: their path and body. */
    val posted = CopyOnWriteArrayList<Pair<String, String>>()
    val sent = CopyOnWriteArrayList<JsonObject>()
    private val runs = AtomicInteger()
    /** False while a message sent does not reach the server. */
    @Volatile
    var sends = true
    private var held: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    /** Messages sent from here on get no answer until [releaseSends]. */
    fun holdSends() {
        held = kotlinx.coroutines.CompletableDeferred()
    }

    fun releaseSends() {
        held?.complete(Unit)
    }

    private val events = ByteChannel()

    /** Sends one of the chat's live events. */
    fun event(seq: Int, type: String, payload: String, runId: String = "r1") = runBlocking {
        events.writeStringUtf8("""event: message${"\n"}data: {"id":"e$seq","spaceId":"s","threadId":"t","botId":"$BOT","seq":$seq,"type":"$type","runId":"$runId","createdAt":"2026-12-09T10:10:00.000Z","payload":$payload}${"\n\n"}""")
        events.flush()
    }

    private val engine = MockEngine { request ->
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        when (request.url.encodedPath) {
            "/api/app/thread" -> respond("""{"threadId":"t","cursor":9,"olderCursor":null,"messages":[${messages.joinToString(",")}]$threadExtra}""", HttpStatusCode.OK, json)
            "/api/app/thread/pins" -> respond(pins, HttpStatusCode.OK, json)
            "/api/app/thread/pin" -> {
                pinCalls += Json.parseToJsonElement((request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
                respond(pinAnswer.second, pinAnswer.first, json)
            }
            "/api/app/thread/read" -> respond("""{"ok":true,"unreadAfterSeq":$unreadAfterSeq}""", HttpStatusCode.OK, json)
            "/api/app/thread/events" -> respond(events, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
            "/api/app/thread/send" -> {
                sent += Json.parseToJsonElement((request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
                held?.await()
                if (!sends) throw IOException("offline")
                val run = runs.incrementAndGet()
                respond("""{"taskId":"t$run","runId":"r$run","seq":${20 + run}}""", HttpStatusCode.OK, json)
            }
            else -> {
                (request.body as? OutgoingContent.ByteArrayContent)?.let { posted += request.url.encodedPath to it.bytes().decodeToString() }
                if (request.url.encodedPath in silent) kotlinx.coroutines.awaitCancellation()
                val (status, body) = answering[request.url.encodedPath]?.invoke(request.url.parameters) ?: answers[request.url.encodedPath] ?: (HttpStatusCode.OK to """{"ok":true}""")
                respond(body, status, json)
            }
        }
    }

    val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)
    private val api = Nadi2AppApi(transport)

    /** The calls the chat's cards make. */
    fun chatApi() = ChatApi(transport)

    fun store(scope: CoroutineScope, botId: String = BOT, files: ComposerFiles? = null): ThreadStore =
        ThreadStore(api, ChatTarget(botId = botId), scope, files = files)

    /** The same chat as a group's. */
    fun groupStore(scope: CoroutineScope): ThreadStore = ThreadStore(api, ChatTarget(groupId = "g"), scope)

    fun groupPinsStore(): PinsStore = PinsStore(api, ChatTarget(groupId = "g"))

    fun pinsStore(botId: String = BOT): PinsStore = PinsStore(api, ChatTarget(botId = botId))

    companion object {
        const val BOT = "bot-nadi-225"

        fun message(id: String, seq: Int, role: String, text: String, extra: String = "") =
            """{"id":"$id","threadId":"t","seq":$seq,"role":"$role","blocks":[{"kind":"text","text":"$text"}],$extra"createdAt":"2026-12-09T10:0$seq:00.000Z"}"""
    }
}
