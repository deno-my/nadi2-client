package com.nadi2.client.data.boards

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.FakeThreadServer
import com.nadi2.client.data.thread.ThreadStore
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val ROOT = "/api/app"

/** Which board and items a bot changed, told from when its calls ran. */
class BoardWorkTest {
    private fun board(id: String) = """{"id":"$id","spaceId":"s1","name":"$id","fields":[{"id":"name","name":"Name","type":"text","primary":true}],"views":[],"createdAt":"2027-01-01T00:00:00.000Z","updatedAt":"2027-01-01T00:00:00.000Z"}"""

    private fun item(board: String, id: String, at: String, made: String = "2027-01-01T00:00:00.000Z", bot: String? = null) =
        """{"id":"$id","collectionId":"$board","values":{"name":"$id"},"createdByBotId":${bot?.let { "\"$it\"" }},"createdAt":"$made","updatedAt":"$at"}"""

    private fun call(id: String = "x1", run: String = "r1", bot: String = "b1", from: String = "2027-01-08T03:00:00.000Z", until: String? = "2027-01-08T03:00:02.000Z") =
        BoardCall(id, run, bot, Instant.parse(from), until?.let(Instant::parse))

    private fun TestScope.server() = FakeThreadServer(this).apply {
        json("$ROOT/collections", "[${board("posts")},${board("tasks")}]")
        json("$ROOT/sidebar-pins", "[]")
        json("$ROOT/collections/posts/records", "[${item("posts", "clip", "2027-01-08T03:00:01.000Z")},${item("posts", "cat", "2027-01-07T03:00:00.000Z")}]")
        json("$ROOT/collections/tasks/records", "[${item("tasks", "call", "2027-01-08T02:00:00.000Z")}]")
    }

    private fun store(server: FakeThreadServer) = BoardsStore(BoardsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, { "s1" }, engine = server.engine)))

    private fun TestScope.chat() = ThreadStore(FakeThreadServer(this).api, ChatTarget(botId = "b1"), backgroundScope)

    private fun event(seq: Long, type: String, payload: String) = FakeThreadServer.decode(FakeThreadServer.event(seq, type, payload, "r1"))

    @Test
    fun aCallCoversWhatHappenedWhileItRan() {
        val call = call()
        assertTrue(call.covers("2027-01-08T03:00:01.000Z"))
        assertTrue(!call.covers("2027-01-08T02:59:59.000Z"))
        assertTrue(!call.covers("2027-01-08T03:00:03.000Z"))
        assertTrue(!call.covers(null))
        assertTrue(!call(until = null).covers("2027-01-08T03:00:01.000Z"), "one that goes on has not changed anything for sure")
    }

    @Test
    fun theChatNotesTheCallsThatChangeABoard() = runTest {
        val chat = chat()
        chat.apply(event(1, "agent.tool.called", """{"name":"web_search","executionId":"x0"}"""))
        chat.apply(event(2, "agent.tool.called", """{"name":"save_collection","executionId":"x1"}"""))
        assertNull(chat.state.value.boardCalls.single().until)
        val end = event(3, "agent.tool.completed", """{"name":"save_collection","executionId":"x1","durationMs":40,"outcome":"succeeded"}""")
        chat.apply(end)
        chat.apply(end)
        val call = chat.state.value.boardCalls.single()
        assertEquals(40, (call.until!! - call.from).inWholeMilliseconds)
        assertEquals("r1", call.runId)
        chat.apply(event(4, "agent.tool.called", """{"name":"save_collection","executionId":"x2"}"""))
        chat.apply(event(5, "agent.tool.completed", """{"name":"save_collection","executionId":"x2","durationMs":4,"outcome":"error"}"""))
        assertEquals(listOf("x1"), chat.state.value.boardCalls.map { it.id }, "a call that failed changed nothing")
    }

    @Test
    fun theBoardACallChangedIsFound() = runTest {
        val store = store(server())
        assertEquals(listOf(BoardChange("r1", "posts", setOf("clip"))), store.changesOf(listOf(call())))
        store.loadItems("posts")
        assertEquals(listOf("clip"), store.state.value.changedBy(listOf(call()), "posts").map { it.id })
    }

    @Test
    fun aCallThatFitsTwoBoardsIsLeftOut() = runTest {
        val server = server()
        server.json("$ROOT/collections/tasks/records", "[${item("tasks", "call", "2027-01-08T03:00:01.500Z")}]")
        assertEquals(emptyList(), store(server).changesOf(listOf(call())))
    }

    @Test
    fun aBoardThatCannotBeReadLeavesItOpen() = runTest {
        val server = server()
        server.json("$ROOT/collections/tasks/records", """{"code":"X","status":500,"message":"No"}""", HttpStatusCode.InternalServerError)
        assertNull(store(server).changesOf(listOf(call())))
    }

    @Test
    fun whatThePersonSavedHereIsNotTheBots() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        store.loadItems("posts")
        // The answer to a save is the item as it is now.
        server.json("$ROOT/collections/posts/records", item("posts", "cat", "2027-01-08T03:00:01.200Z"))
        store.changeItem("posts", "cat", ItemChange(JsonObject(mapOf("name" to JsonPrimitive("Cat")))))
        assertTrue(store.send("cat"))
        assertEquals(listOf("clip"), store.state.value.changedBy(listOf(call()), "posts").map { it.id })
    }

    @Test
    fun onlyAnItemTheBotAddedInARunThatGoesOnHasItsSign() = runTest {
        val server = server()
        val at = "2027-01-08T03:00:01.000Z"
        server.json("$ROOT/collections/posts/records", "[${item("posts", "new", at, made = at, bot = "b1")},${item("posts", "changed", at, bot = "b1")},${item("posts", "others", at, made = at, bot = "b2")}]")
        val store = store(server)
        store.loadItems("posts")
        assertEquals(setOf("new"), store.state.value.addedIn(setOf("r1"), listOf(call()), "posts"))
        assertEquals(emptySet(), store.state.value.addedIn(emptySet(), listOf(call()), "posts"), "the run has ended")
    }

    @Test
    fun changesOfOneRunOnOneBoardAreOne() {
        val all = listOf(BoardChange("r1", "posts", setOf("a"))).with(listOf(BoardChange("r1", "tasks", setOf("t")), BoardChange("r1", "posts", setOf("a", "b"))))
        assertEquals(listOf(BoardChange("r1", "tasks", setOf("t")), BoardChange("r1", "posts", setOf("a", "b"))), all)
    }
}
