package com.nadi2.client.data.phone

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.time.Instant

/** Answers the phone's routes with [answers], by path; any other path is one the server does not have. */
internal class PhoneServer {
    val answers = mutableMapOf<String, (String) -> String?>()

    /** Each request: its path and query, and its body. */
    val asked = mutableListOf<Pair<String, String>>()

    /** The connection is down for so many requests. */
    var down = 0

    private val engine = MockEngine { request ->
        val body = request.body.toByteArray().decodeToString()
        if (down > 0) {
            down--
            throw kotlinx.io.IOException("offline")
        }
        val path = request.url.encodedPath.removePrefix("/api/app")
        asked += (path + request.url.encodedQuery.let { if (it.isEmpty()) "" else "?$it" }) to body
        val answer = answers[path]?.invoke(body)
        respond(answer ?: """{"code":"NOT_FOUND","status":404,"message":"Not found"}""", if (answer == null) HttpStatusCode.NotFound else HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)

    fun bodies(path: String) = asked.filter { it.first.substringBefore('?') == path }.map { it.second }
}

internal fun bot(id: String, working: Boolean = false, waiting: Boolean = false, unread: Boolean = false, pinned: Boolean = false, day: Int = 1, preview: String = "hi", snoozedUntil: Instant? = null) = ChatRow(
    id, ChatRow.Kind.BOT, id.uppercase(), preview, Instant.parse("2026-12-0${day}T00:00:00Z"), "#2A92FE", emptyList(),
    pinned = pinned, unread = unread, working = working, waiting = waiting, spaceId = "s", snoozedUntil = snoozedUntil,
)

internal fun chats(vararg rows: ChatRow) = ChatList(listOf(ChatSpace("s", "Personal", true, rows.toList())))
