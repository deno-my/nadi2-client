package com.nadi2.client.data

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.api.app.Nadi2AppApi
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
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
    fun mixesBotsAndGroupsPinnedFirstThenNewest() {
        val list = ChatList.from(Nadi2Json.decodeFromString(SpacesListResponse.serializer(), spacesJson))

        assertEquals(listOf("Work", "Home"), list.sections.map { it.title })
        assertTrue(list.sections[0].isCurrent)
        val rows = list.sections[0].rows
        assertEquals(listOf("Pinned Bot", "Customer Care", "Launch team", "Chief of Staff"), rows.map { it.name })
        assertEquals(ChatRow.Kind.GROUP, rows[2].kind)
        assertEquals(listOf("#F5A03C"), rows[2].memberColors)
        assertEquals(listOf("b1"), rows[2].memberIds)
        assertEquals("daily plan sent, Oakridge brief", rows[3].preview)
        // Helper bots started by another bot stay out of the list and the menu.
        assertEquals(listOf("Chief of Staff", "Customer Care", "Pinned Bot"), list.bots.map { it.name })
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
        val api = Nadi2AppApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine))
        val store = ChatListStore(api, backgroundScope, refreshDebounceMillis = 100)

        store.start()
        runCurrent()
        advanceTimeBy(150)
        runCurrent()

        assertEquals(2, spacesCalls)
        assertEquals(4, store.state.value.list.sections[0].rows.size)
        assertEquals(false, store.state.value.loading)
        store.stop()
    }
}
