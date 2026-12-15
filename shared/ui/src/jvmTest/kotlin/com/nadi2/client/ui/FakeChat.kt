package com.nadi2.client.ui

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.ThreadStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * One chat on a made-up server for UI tests: it keeps what was [sent], and a message sent starts a
 * reply that never ends, so the bot stays at work.
 */
internal class FakeChat(
    private val messages: List<String> = emptyList(),
    /** More fields of `GET /thread`, such as `"activeRuns":[...]`, each with a comma before it. */
    private val threadExtra: String = "",
) {
    val sent = CopyOnWriteArrayList<JsonObject>()
    private val runs = AtomicInteger()

    private val engine = MockEngine { request ->
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        when (request.url.encodedPath) {
            "/api/app/thread" -> respond("""{"threadId":"t","cursor":9,"olderCursor":null,"messages":[${messages.joinToString(",")}]$threadExtra}""", HttpStatusCode.OK, json)
            "/api/app/thread/events" -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
            "/api/app/thread/send" -> {
                sent += Json.parseToJsonElement((request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
                val run = runs.incrementAndGet()
                respond("""{"taskId":"t$run","runId":"r$run","seq":${20 + run}}""", HttpStatusCode.OK, json)
            }
            else -> respond("""{"ok":true}""", HttpStatusCode.OK, json)
        }
    }

    fun store(scope: CoroutineScope, botId: String = BOT, files: ComposerFiles? = null): ThreadStore =
        ThreadStore(Nadi2AppApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)), ChatTarget(botId = botId), scope, files = files)

    companion object {
        const val BOT = "bot-nadi-225"

        fun message(id: String, seq: Int, role: String, text: String, extra: String = "") =
            """{"id":"$id","threadId":"t","seq":$seq,"role":"$role","blocks":[{"kind":"text","text":"$text"}],$extra"createdAt":"2026-12-09T10:0$seq:00.000Z"}"""
    }
}
