package com.nadi2.client.data.chats

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/** The screen opens and closes chats while the server's answers come in on other threads. */
class ChatListThreadsTest {
    private val bots = (1..5).joinToString(",") {
        """{"id":"b$it","spaceId":"home","name":"b$it","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-28T01:00:00Z"}"""
    }
    private val engine = MockEngine { request ->
        val body = if (request.url.encodedPath.endsWith("/spaces")) {
            """{"current":{"id":"home","name":"home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"home","isDefault":true,"hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[$bots]}]}"""
        } else {
            """{"ok":true,"unreadAfterSeq":null}"""
        }
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    @Test
    fun chatsOpenAndCloseWhileOthersAreMarkedRead() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        val store = ChatListStore({ AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine) }, scope).apply { refresh() }
        val rows = store.state.value.list.spaces.single().rows
        val reads = (1..2_000).map { turn ->
            val row = rows[turn % rows.size]
            store.opened(row)
            store.read(row).also { store.closed(row) }
        }
        reads.awaitAll()
        assertEquals(rows, store.state.value.list.spaces.single().rows)
        scope.cancel()
    }
}
