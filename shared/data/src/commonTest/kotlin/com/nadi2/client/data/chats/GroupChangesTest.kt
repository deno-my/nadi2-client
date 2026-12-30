package com.nadi2.client.data.chats

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** Making, changing and deleting a group, and which route each goes to. */
class GroupChangesTest {
    private class Call(val method: String, val path: String, val space: String?, val body: String)

    private val calls = mutableListOf<Call>()

    /** The changes sent, without what was read. */
    private val sent get() = calls.filter { it.method == "POST" }.map { Triple(it.path, it.space, it.body) }

    /** What a path answers instead of the usual, as `METHOD path`. */
    private val refused = mutableMapOf<String, Int>()
    private var members = listOf("writer", "coach")
    private var listed = true
    private var made = false
    private val madeGroup get() = group("made", listOf("nadi", "writer"), "Made")

    private fun bot(id: String, extra: String = "") =
        """{"id":"$id","spaceId":"home","name":"$id","title":"Helps","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,
            "unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-12T02:00:00Z"$extra}"""

    private fun group(id: String, bots: List<String>, name: String = "Trip", extra: String = ""","threadStatus":"idle","canDelete":true""") =
        """{"id":"$id","spaceId":"home","name":"$name","pinned":false,"sectionId":"trips","members":[${bots.joinToString(",") { """{"botId":"$it","name":"$it","color":"#2A92FE","status":"running"}""" }}],
            "preview":"hello","unread":true,"updatedAt":"2026-12-12T01:00:00Z"$extra}"""

    private val spaces get() = """{"current":{"id":"home","name":"home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[
        {"id":"home","name":"home","isDefault":true,"hasContent":true,"externalConversations":[],"botSections":[{"id":"trips","name":"Trips","position":0,"createdAt":"2026-12-01T00:00:00Z","updatedAt":"2026-12-01T00:00:00Z"}],
         "bots":[${bot("writer")},${bot("coach")},${bot("nadi")},${bot("closed", ""","access":"selected"""")}],"groups":[${listOfNotNull(group("g1", members).takeIf { listed }, madeGroup.takeIf { made }).joinToString(",")}]}]}"""

    private fun TestScope.store(): ChatListStore {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                val path = request.url.encodedPath.removePrefix("/api/app")
                val method = request.method.value
                calls += Call(method, path, request.headers["x-nadi2-space-id"], (request.body as? TextContent)?.text.orEmpty())
                val status = refused["$method $path"]
                when {
                    status != null -> respond("""{"code":"X","status":$status,"message":"No"}""", HttpStatusCode.fromValue(status), json)
                    path == "/spaces" -> respond(spaces, HttpStatusCode.OK, json)
                    path == "/bots" -> respond(bots, HttpStatusCode.OK, json)
                    path == "/groups" -> respond(madeGroup.also { made = true }, HttpStatusCode.OK, json)
                    path == "/groups/g1" && method == "GET" -> respond(group("g1", members), HttpStatusCode.OK, json)
                    path == "/groups/g1" -> respond(group("g1", listOf("writer", "nadi"), "Renamed"), HttpStatusCode.OK, json)
                    path == "/thread/export" -> respond("""{"fileName":"Trip.md","markdown":"# Trip"}""", HttpStatusCode.OK, json)
                    path == "/bot-sections" -> respond("""{"id":"made"}""", HttpStatusCode.OK, json)
                    else -> respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
            }
        }
        return ChatListStore({ space -> AppApiTransport(Nadi2Config("https://example.test"), { "t" }, spaceId = { space }, engine = engine) }, backgroundScope)
    }

    private fun ChatListStore.group(id: String = "g1") = state.value.list.row(ChatRow.Kind.GROUP, id)

    @Test
    fun noGroupIdEverReachesABotsRoute() = runTest {
        val store = store().apply { refresh() }
        val group = store.group()!!
        store.setPinned(group, true)
        store.moveTo(group, "writing")
        store.moveTo(group, null)
        store.snooze(group, Instant.parse("2026-12-13T01:00:00Z"))
        store.setUnread(group, false)
        store.clear(group)
        store.export(group)
        store.createSection("home", "New", group)
        store.renameGroup(group, "Other")
        store.setGroupBots(group, listOf("writer", "nadi"))
        // Only bots have these.
        assertIs<Nadi2Result.Failure>(store.archive(group))
        assertIs<Nadi2Result.Failure>(store.duplicate(group))
        assertIs<Nadi2Result.Failure>(store.remove(group, deleteMemories = true))
        store.removeGroup(group)
        assertEquals(emptyList(), calls.map { it.path }.filter { it.startsWith("/bots") })
        assertTrue(calls.size > 10)
    }

    @Test
    fun eachChangeOfAGroupHasItsRoute() = runTest {
        val store = store().apply { refresh() }
        val group = store.group()!!
        assertIs<Nadi2Result.Success<Unit>>(store.setPinned(group, true))
        assertTrue(store.group()!!.pinned)
        assertIs<Nadi2Result.Success<Unit>>(store.moveTo(group, "writing"))
        assertEquals("writing", store.group()!!.sectionId)
        assertIs<Nadi2Result.Success<Unit>>(store.moveTo(store.group()!!, null))
        assertNull(store.group()!!.sectionId)
        store.createSection("home", "New", group)
        assertEquals(
            listOf(
                Triple("/groups/g1", "home", """{"pinned":true}"""),
                Triple("/bot-sections/writing/members", "home", """{"groupId":"g1"}"""),
                Triple("/bot-sections/writing/members/remove", "home", """{"groupId":"g1"}"""),
                Triple("/bot-sections", "home", """{"name":"New","groupId":"g1"}"""),
            ),
            sent,
        )
    }

    @Test
    fun aNewGroupIsInTheListAtOnce() = runTest {
        val store = store().apply { refresh() }
        val made = assertIs<Nadi2Result.Success<ChatRow>>(store.createGroup("home", " Made ", listOf("nadi", "writer"))).value
        assertEquals(Triple("/groups", "home", """{"name":"Made","botIds":["nadi","writer"]}"""), sent.single())
        assertEquals(made, store.group("made"))
        assertEquals(listOf("nadi", "writer"), made.memberIds)
        assertEquals("home", made.spaceId)
    }

    @Test
    fun aRefusedBotReadsTheListAgain() = runTest {
        val store = store().apply { refresh() }
        for (status in listOf(404, 409)) {
            refused["POST /groups"] = status
            val before = calls.count { it.path == "/spaces" }
            assertIs<Nadi2Result.Failure>(store.createGroup("home", "Made", listOf("nadi", "writer")))
            assertEquals(before + 1, calls.count { it.path == "/spaces" })
        }
    }

    @Test
    fun aRenameSendsOnlyTheName() = runTest {
        val store = store().apply { refresh() }
        assertIs<GroupOutcome.Done>(store.renameGroup(store.group()!!, " Renamed "))
        assertEquals("""{"name":"Renamed"}""", sent.single().third)
        assertEquals("Renamed", store.group()!!.name)
    }

    @Test
    fun newBotsGoWithTheOnesThePersonSaw() = runTest {
        val store = store().apply { refresh() }
        assertIs<GroupOutcome.Done>(store.setGroupBots(store.group()!!, listOf("writer", "nadi")))
        assertEquals("""{"botIds":["writer","nadi"],"expectedBotIds":["writer","coach"]}""", sent.single().third)
        assertEquals(listOf("writer", "nadi"), store.group()!!.memberIds)
    }

    @Test
    fun aMissingAnswerWhileTheGroupIsThereMeansItsBotsChanged() = runTest {
        val store = store().apply { refresh() }
        refused["POST /groups/g1"] = 404
        members = listOf("writer", "coach", "nadi")
        assertEquals(GroupOutcome.BotsChanged, store.setGroupBots(store.group()!!, listOf("writer", "nadi")))
        assertEquals(members, store.group()!!.memberIds)
        // It says nothing of the bots when they were not what was sent.
        assertIs<GroupOutcome.Failed>(store.renameGroup(store.group()!!, "Other"))
    }

    @Test
    fun aMissingAnswerWhileTheGroupIsMissingMeansItIsGone() = runTest {
        refused["POST /groups/g1"] = 404
        refused["GET /groups/g1"] = 404
        for (change in listOf<suspend ChatListStore.(ChatRow) -> Any>({ setGroupBots(it, listOf("writer", "nadi")) }, { renameGroup(it, "Other") })) {
            val store = store().apply { refresh() }
            listed = false
            assertEquals(GroupOutcome.Gone, store.change(store.group()!!))
            assertNull(store.group())
            listed = true
        }
        val store = store().apply { refresh() }
        assertIs<Nadi2Result.Failure>(store.setPinned(store.group()!!, true))
        assertNull(store.group())
    }

    @Test
    fun aGroupStaysWhenNobodyCanSayWhetherItIsGone() = runTest {
        val store = store().apply { refresh() }
        refused["POST /groups/g1"] = 404
        refused["GET /groups/g1"] = 500
        assertIs<GroupOutcome.Failed>(store.renameGroup(store.group()!!, "Other"))
        assertNotNull(store.group())
    }

    @Test
    fun aDeletedGroupLeavesTheListOnceTheServerDidIt() = runTest {
        val store = store().apply { refresh() }
        refused["POST /groups/g1/remove"] = 403
        val failure = assertIs<Nadi2Result.Failure>(store.removeGroup(store.group()!!))
        assertEquals(403, (failure.error as Nadi2Error.Http).status)
        assertNotNull(store.group())
        // Deleted elsewhere first, it is as deleted.
        refused["POST /groups/g1/remove"] = 404
        assertIs<Nadi2Result.Success<Unit>>(store.removeGroup(store.group()!!))
        assertNull(store.group())
        assertNotNull(store.state.value.list.row(ChatRow.Kind.BOT, "writer"))
    }

    /** What `/bots` answers. */
    private var bots = "[]"

    @Test
    fun whatTheListLeavesOutOfABotIsReadFromItsSpace() = runTest {
        val store = store().apply { refresh() }
        fun bot(id: String) = store.state.value.list.row(ChatRow.Kind.BOT, id)!!
        bots = "[${bot("nadi", ""","access":"selected"""").replace("Helps", "Plans trips")}]"
        assertFalse(bot("nadi").restricted)
        store.readBots("home")
        assertEquals("home", calls.last { it.path == "/bots" }.space)
        assertTrue(bot("nadi").restricted)
        assertEquals("Plans trips", bot("nadi").about)
        // It stays with the lists loaded after it.
        store.refresh()
        assertTrue(bot("nadi").restricted)
        assertFalse(bot("writer").restricted)
        // A refusal of the bots reads them again.
        bots = "[${bot("nadi", ""","access":"space"""")},${bot("coach", ""","access":"selected"""")}]"
        refused["POST /groups"] = 409
        assertIs<Nadi2Result.Failure>(store.createGroup("home", "Trip", listOf("writer", "coach")))
        assertEquals(listOf(false, true), listOf(bot("nadi").restricted, bot("coach").restricted))
    }

    @Test
    fun aBotOnlySomeCanUseIsMarked() = runTest {
        val store = store().apply { refresh() }
        val rows = store.state.value.list.spaces.single().rows
        assertEquals(listOf("closed"), rows.filter { it.restricted }.map { it.id })
        assertFalse(store.group()!!.restricted)
        assertTrue(store.group()!!.canDelete)
        assertEquals("Helps", rows.first { it.id == "writer" }.about)
    }

    @Test
    fun aGroupWithoutANameTakesThoseOfItsBots() {
        assertEquals("Nadi, Writer", GroupLimits.nameOf(listOf("Nadi", " Writer ")))
        assertEquals(80, GroupLimits.nameOf(List(10) { "A long name of a bot" }).length)
        // Never half of a character of two parts.
        assertEquals("a".repeat(79), GroupLimits.nameOf(listOf("a".repeat(79) + "\uD83D\uDE00")))
    }
}
