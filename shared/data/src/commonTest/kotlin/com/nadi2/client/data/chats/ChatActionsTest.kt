package com.nadi2.client.data.chats

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone

class ChatActionsTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val wake = Instant.parse("2026-12-13T01:00:00Z")

    private fun bot(id: String, updatedAt: String, snoozedUntil: String? = null) =
        """{"id":"$id","spaceId":"home","name":"$id","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,
            "unread":false,"snoozedUntil":${snoozedUntil?.let { "\"$it\"" }},"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"$updatedAt"}"""

    private fun space(id: String, bots: String) =
        """{"id":"$id","name":"$id","isDefault":true,"hasContent":true,"groups":[${if (id == "home") FAMILY else ""}],"externalConversations":[],"botSections":[],"bots":[$bots]}"""

    private val spaces = """{"current":{"id":"home","name":"home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[
        ${space("home", listOf(bot("writer", "2026-12-12T02:00:00Z"), bot("nadi", "2026-12-12T01:00:00Z"), bot("coach", "2026-12-11T01:00:00Z", "2026-12-13T01:00:00.000Z")).joinToString(","))},
        ${space("work", bot("notes", "2026-12-12T01:00:00Z"))}]}"""

    private class Call(val path: String, val space: String?, val body: String)

    private val calls = mutableListOf<Call>()
    private var refuse = false

    /** Holds the answer to a change until completed. */
    private var hold: CompletableDeferred<Unit>? = null

    private fun TestScope.store(): ChatListStore {
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                val path = request.url.encodedPath.removePrefix("/api/app")
                if (path == "/spaces" && request.method == HttpMethod.Get) return@addHandler respond(spaces, HttpStatusCode.OK, json)
                calls += Call(path, request.headers["x-nadi2-space-id"], (request.body as? TextContent)?.text.orEmpty())
                hold?.await()
                when {
                    refuse -> respond("""{"code":"INTERNAL","status":500,"message":"Boom"}""", HttpStatusCode.InternalServerError, json)
                    path.startsWith("/bots/") && path.endsWith("/remove") -> respond("""{"ok":true,"removedGroupIds":["family"]}""", HttpStatusCode.OK, json)
                    path.startsWith("/bots/") && path.count { it == '/' } == 2 -> respond(PROFILE, HttpStatusCode.OK, json)
                    path == "/thread/export" -> respond("""{"fileName":"Nadi.md","markdown":"# Nadi"}""", HttpStatusCode.OK, json)
                    path.endsWith("/duplicate") || path == "/bot-sections" || path == "/spaces" -> respond("""{"id":"made"}""", HttpStatusCode.OK, json)
                    else -> respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
            }
        }
        return ChatListStore({ space -> AppApiTransport(Nadi2Config("https://example.test"), { "t" }, spaceId = { space }, engine = engine) }, backgroundScope)
    }

    private fun ChatListStore.row(id: String) = state.value.list.spaces.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.id == id } }
    private fun ChatListStore.ids() = state.value.list.spaces.first().rows.map { it.id }

    @Test
    fun theListSaysHowLongAChatIsSnoozed() = runTest {
        val store = store().apply { refresh() }
        assertEquals(wake, store.row("coach")!!.snoozedUntil)
        assertTrue(store.row("coach")!!.isSnoozed(Instant.parse("2026-12-13T00:59:59Z")))
        assertFalse(store.row("coach")!!.isSnoozed(wake))
        assertFalse(store.row("nadi")!!.isSnoozed(wake))
    }

    @Test
    fun snoozingSendsTheWakeTimeAndUnsnoozingSendsNull() = runTest {
        val store = store().apply { refresh() }
        assertIs<Nadi2Result.Success<Unit>>(store.snooze(store.row("nadi")!!, wake))
        assertEquals(wake, store.row("nadi")!!.snoozedUntil)
        assertIs<Nadi2Result.Success<Unit>>(store.snooze(store.row("nadi")!!, null))
        assertNull(store.row("nadi")!!.snoozedUntil)
        assertEquals(
            listOf("""{"botId":"nadi","until":"2026-12-13T01:00:00Z"}""", """{"botId":"nadi","until":null}"""),
            calls.map { it.body },
        )
        assertTrue(calls.all { it.path == "/thread/snooze" })
    }

    @Test
    fun pinningMovesTheChatFirstAndChangesNothingElse() = runTest {
        val store = store().apply { refresh() }
        assertEquals(listOf("writer", "nadi", "coach", "family"), store.ids())
        assertIs<Nadi2Result.Success<Unit>>(store.setPinned(store.row("nadi")!!, true))
        assertEquals(listOf("nadi", "writer", "coach", "family"), store.ids())
        assertEquals("/bots/nadi", calls.single().path)
        assertEquals("""{"botId":"nadi","pinned":true}""", calls.single().body)
    }

    @Test
    fun aChangeNamesTheSpaceOfItsChat() = runTest {
        val store = store().apply { refresh() }
        store.setUnread(store.row("notes")!!, true)
        store.archive(store.row("notes")!!)
        store.archive(store.row("nadi")!!)
        assertEquals(listOf<String?>("work", "work", "home"), calls.map { it.space })
    }

    @Test
    fun archivingTakesTheBotOutOfTheList() = runTest {
        val store = store().apply { refresh() }
        assertIs<Nadi2Result.Success<Unit>>(store.archive(store.row("nadi")!!))
        assertEquals("/bots/nadi/archive", calls.single().path)
        assertNull(store.row("nadi"))
        assertEquals(listOf("writer", "coach", "family"), store.ids())
    }

    @Test
    fun movingAChatToASectionNamesOnlyTheSection() = runTest {
        val store = store().apply { refresh() }
        assertIs<Nadi2Result.Success<Unit>>(store.moveTo(store.row("nadi")!!, "trips"))
        assertEquals("trips", store.row("nadi")!!.sectionId)
        store.moveTo(store.row("nadi")!!, null)
        assertNull(store.row("nadi")!!.sectionId)
        assertEquals(listOf("""{"botId":"nadi","sectionId":"trips"}""", """{"botId":"nadi","sectionId":null}"""), calls.map { it.body })
    }

    @Test
    fun aClearedChatHasNoLastMessage() = runTest {
        val store = store().apply { refresh() }
        assertIs<Nadi2Result.Success<Unit>>(store.clear(store.row("nadi")!!))
        assertEquals("", store.row("nadi")!!.preview)
        assertEquals("/thread/clear" to """{"botId":"nadi"}""", calls.single().run { path to body })
    }

    @Test
    fun sectionsSpacesAndCopiesAreMadeInTheSpaceOfTheChat() = runTest {
        val store = store().apply { refresh() }
        val notes = store.row("notes")!!
        assertEquals(Nadi2Result.Success("made"), store.createSection("work", " Trips ", notes))
        store.renameSection("work", "s 1", "Travel")
        store.removeSection("work", "s1")
        assertEquals(Nadi2Result.Success("made"), store.duplicate(notes))
        assertEquals(Nadi2Result.Success("made"), store.createSpace("Family "))
        assertEquals(
            listOf(
                Triple("/bot-sections", "work", """{"name":"Trips","botId":"notes"}"""),
                Triple("/bot-sections/s%201", "work", """{"name":"Travel"}"""),
                Triple("/bot-sections/s1/remove", "work", "{}"),
                Triple("/bots/notes/duplicate", "work", "{}"),
                Triple("/spaces", null, """{"name":"Family"}"""),
            ),
            calls.map { Triple(it.path, it.space, it.body) },
        )
        assertEquals(Nadi2Result.Success(ExportedChat("Nadi.md", "# Nadi")), store.export(store.row("nadi")!!))
    }

    @Test
    fun aDeletedBotLeavesTheListWithItsGroupsOnceTheServerAnswers() = runTest {
        val store = store().apply { refresh() }
        val answer = CompletableDeferred<Unit>().also { hold = it }
        val removal = async { store.remove(store.row("nadi")!!, deleteMemories = false) }
        runCurrent()
        assertEquals("/bots/nadi/remove", calls.single().path)
        assertEquals("home", calls.single().space)
        assertTrue(store.row("nadi") != null && store.row("family") != null)
        answer.complete(Unit)
        assertEquals(Nadi2Result.Success(setOf("family")), removal.await())
        assertEquals(listOf("writer", "coach"), store.ids())
        assertNull(store.row("family"))
    }

    @Test
    fun aRefusedDeleteKeepsTheBot() = runTest {
        refuse = true
        val store = store().apply { refresh() }
        assertIs<Nadi2Result.Failure>(store.remove(store.row("nadi")!!, deleteMemories = true))
        assertTrue(store.row("nadi") != null)
    }

    @Test
    fun aRefusedChangeGoesBack() = runTest {
        refuse = true
        val store = store().apply { refresh() }
        assertIs<Nadi2Result.Failure>(store.archive(store.row("nadi")!!))
        assertIs<Nadi2Result.Failure>(store.setPinned(store.row("nadi")!!, true))
        assertIs<Nadi2Result.Failure>(store.snooze(store.row("nadi")!!, wake))
        assertEquals(listOf("writer", "nadi", "coach", "family"), store.ids())
        assertNull(store.row("nadi")!!.snoozedUntil)
    }

    @Test
    fun aListLoadedBeforeTheServerHasAChangeStillShowsIt() = runTest {
        val store = store().apply { refresh() }
        val answer = CompletableDeferred<Unit>().also { hold = it }
        val change = async { store.snooze(store.row("nadi")!!, wake) }
        runCurrent()
        assertEquals(wake, store.row("nadi")!!.snoozedUntil)
        store.refresh()
        assertEquals(wake, store.row("nadi")!!.snoozedUntil)
        answer.complete(Unit)
        change.await()
        assertEquals(wake, store.row("nadi")!!.snoozedUntil)
    }

    @Test
    fun changesReachTheServerInTheOrderTheyWereMade() = runTest {
        val store = store().apply { refresh() }
        val answer = CompletableDeferred<Unit>().also { hold = it }
        val row = store.row("nadi")!!
        val first = async { store.snooze(row, wake) }
        val second = async { store.snooze(row, null) }
        runCurrent()
        assertEquals(1, calls.size)
        assertNull(store.row("nadi")!!.snoozedUntil)
        answer.complete(Unit)
        first.await()
        second.await()
        assertEquals("""{"botId":"nadi","until":null}""", calls.last().body)
        assertNull(store.row("nadi")!!.snoozedUntil)
    }

    private fun wakes(now: String) = SnoozePreset.entries.map { it.wakeTime(Instant.parse(now), TimeZone.of("UTC+8")).toString() }

    @Test
    fun snoozePresetsWakeInTheMorning() {
        // Friday 11 December 2026, 09:41 in Kuala Lumpur.
        assertEquals(listOf("2026-12-11T02:41:00Z", "2026-12-11T04:41:00Z", "2026-12-12T01:00:00Z", "2026-12-14T01:00:00Z"), wakes("2026-12-11T01:41:00Z"))
        // On a Monday, next week is the Monday after.
        assertEquals("2026-12-21T01:00:00Z", wakes("2026-12-14T00:30:00Z").last())
        // On a Sunday it is tomorrow.
        assertEquals("2026-12-14T01:00:00Z", wakes("2026-12-13T04:00:00Z").last())
    }

    private companion object {
        const val FAMILY = """{"id":"family","spaceId":"home","name":"family","pinned":false,"sectionId":null,"members":[],"preview":"hi","unread":false,"updatedAt":"2026-12-01T01:00:00Z"}"""
        const val PROFILE = """{"id":"nadi","spaceId":"home","name":"nadi","title":"","description":"","instructions":"","color":"#2A92FE",
            "notifyOnFinish":true,"pinned":true,"sectionId":null,"archivedAt":null,"unread":false,"parentBotId":null,"memoryScope":null,
            "threadId":"t","preview":"","status":"idle","computerMode":"team","updatedAt":"2026-12-10T08:15:00Z","createdAt":"2026-12-01T08:15:00Z",
            "voiceId":null,"autoSpeak":false,"modelProvider":null,"modelId":null,"thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false}"""
    }
}
