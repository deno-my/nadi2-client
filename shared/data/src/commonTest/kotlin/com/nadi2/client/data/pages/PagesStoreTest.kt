package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.serverRoutes
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PagesStoreTest {
    private fun page(id: String, title: String = "Page $id", day: Int = 1, pinned: Boolean = false) =
        """{"id":"$id","title":"$title","botId":"b1","groupId":null,"visibility":"private","currentVersion":2,"pinned":$pinned,"icon":"plane","iconColor":"blue","createdAt":"2026-12-01T00:00:00.000Z","updatedAt":"2026-12-${day.toString().padStart(2, '0')}T00:00:00.000Z"}"""

    private fun answer(vararg pages: String, next: String? = null) = """{"items":[${pages.joinToString(",")}],"nextCursor":${next?.let { "\"$it\"" }}}"""

    private fun transport(server: FakeThreadServer, space: String? = null) = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, spaceId = { space }, engine = server.engine)

    private fun store(server: FakeThreadServer, space: String? = null) = PagesStore(PagesApi(transport(server, space)))

    private val PagesStore.ids get() = state.value.pages.map { it.id }

    private fun FakeThreadServer.lists() = paths(PATH).map { it.url.parameters }

    /** Answers each search only once the test lets it. */
    private fun FakeThreadServer.holds(vararg searches: Pair<String, String>): Map<String, CompletableDeferred<Unit>> {
        val gates = searches.associate { it.first to CompletableDeferred<Unit>() }
        val answers = searches.toMap()
        routes[PATH] = { request ->
            val asked = request.url.parameters["query"].orEmpty()
            gates.getValue(asked).await()
            respond(answers.getValue(asked), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        return gates
    }

    @Test
    fun theListIsReadAsTheServerPutsIt() = runTest {
        val server = FakeThreadServer(this)
        server.json(PATH, answer(page("p1", "Penang weekend", pinned = true), page("p2", day = 9)))
        val store = store(server)
        assertFalse(store.state.value.ready)
        store.refresh()
        assertEquals(PageSummary("p1", "Penang weekend", botId = "b1", pinned = true, icon = "plane", iconColor = "blue", updatedAt = "2026-12-01T00:00:00.000Z"), store.state.value.pages.first())
        assertEquals(listOf("p1", "p2"), store.ids)
        with(store.state.value) { assertTrue(ready && !loading && !more && error == null) }
        with(server.lists().single()) {
            assertEquals("30", this["limit"])
            assertNull(this["query"])
            assertNull(this["cursor"])
        }
    }

    @Test
    fun theNextPagesComeAfterTheFirst() = runTest {
        val server = FakeThreadServer(this)
        server.json(PATH, answer(page("p1"), page("p2"), next = "c1"))
        val store = store(server)
        store.refresh()
        assertTrue(store.state.value.more)

        server.json(PATH, "", HttpStatusCode.ServiceUnavailable)
        store.loadMore()
        assertTrue(store.state.value.moreFailed && store.state.value.more)
        assertEquals(listOf("p1", "p2"), store.ids, "what showed stays")

        // One that moved meanwhile is listed once.
        server.json(PATH, answer(page("p2"), page("p3")))
        store.loadMore()
        assertEquals("c1", server.lists().last()["cursor"])
        assertEquals(listOf("p1", "p2", "p3"), store.ids)
        assertFalse(store.state.value.more || store.state.value.moreFailed)

        val asked = server.lists().size
        store.loadMore()
        assertEquals(asked, server.lists().size, "there are no more")
    }

    /** So that the list is where it was, and its pages are not taken for those found until the answer. */
    @Test
    fun afterASearchAsManyAreReadAsThereWere() = runTest {
        val server = FakeThreadServer(this)
        server.json(PATH, answer(*Array(30) { page("a$it") }, next = "c1"))
        val store = store(server)
        store.refresh()
        server.json(PATH, answer(*Array(15) { page("b$it") }))
        store.loadMore()
        val gates = server.holds("flight" to answer(page("p7")), "" to answer(page("p1")))
        val search = launch { store.search("flight") }
        runCurrent()
        assertEquals("flight" to "", store.state.value.let { it.query to it.answered })
        gates.getValue("flight").complete(Unit)
        search.join()
        assertEquals("flight", store.state.value.answered)
        val end = launch { store.search("") }
        runCurrent()
        assertEquals("" to "flight", store.state.value.let { it.query to it.answered })
        assertEquals("45", server.lists().last()["limit"])
        gates.getValue("").complete(Unit)
        end.join()
        assertEquals("", store.state.value.answered)
    }

    @Test
    fun aSearchIsTheServersAndItsNextPagesToo() = runTest {
        val server = FakeThreadServer(this)
        server.json(PATH, answer(page("p1")))
        val store = store(server)
        store.refresh()
        server.json(PATH, answer(page("p7"), next = "c7"))
        store.search("  flight ")
        assertEquals("flight", server.lists().last()["query"])
        assertEquals(listOf("p7"), store.ids)
        store.search("flight")
        assertEquals(2, server.lists().size, "the same words are not asked again")
        store.loadMore()
        assertEquals(listOf("flight", "c7"), server.lists().last().let { listOf(it["query"], it["cursor"]) })
        store.search("")
        assertNull(server.lists().last()["query"])
    }

    @Test
    fun aLateAnswerToAnOlderSearchIsDropped() = runTest {
        val server = FakeThreadServer(this)
        val gates = server.holds("pe" to answer(page("old"), next = "old"), "penang" to answer(page("new")))
        val store = store(server)
        launch { store.search("pe") }
        runCurrent()
        launch { store.search("penang") }
        runCurrent()
        gates.getValue("penang").complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("new"), store.ids)
        gates.getValue("pe").complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("new"), store.ids)
        with(store.state.value) { assertTrue(query == "penang" && ready && !loading && !more) }
    }

    @Test
    fun nextPagesOfAnOlderSearchAreDropped() = runTest {
        val server = FakeThreadServer(this)
        server.json(PATH, answer(page("p1"), next = "c1"))
        val store = store(server)
        store.refresh()
        val gates = server.holds("" to answer(page("p2")), "x" to answer(page("x1")))
        launch { store.loadMore() }
        runCurrent()
        assertTrue(store.state.value.loadingMore)
        launch { store.search("x") }
        runCurrent()
        gates.getValue("x").complete(Unit)
        testScheduler.advanceUntilIdle()
        gates.getValue("").complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("x1"), store.ids)
        assertFalse(store.state.value.loadingMore)
    }

    @Test
    fun aListThatCannotBeReadSaysSoUntilItIs() = runTest {
        val server = FakeThreadServer(this)
        server.json(PATH, "", HttpStatusCode.ServiceUnavailable)
        val store = store(server)
        store.refresh()
        assertNotNull(store.state.value.error)
        server.json(PATH, answer(page("p1")))
        store.refresh()
        assertNull(store.state.value.error)

        server.json(PATH, "", HttpStatusCode.ServiceUnavailable)
        store.refresh()
        assertEquals(listOf("p1"), store.ids, "what showed stays")
        assertNull(store.state.value.error)
        store.search("x")
        assertEquals(emptyList(), store.ids, "what was there is no answer to other words")
        assertNotNull(store.state.value.error)
    }

    @Test
    fun eachSpaceHasItsOwnPages() = runTest {
        val server = FakeThreadServer(this)
        server.routes[PATH] = { request -> respond(answer(page("of-${request.headers["x-nadi2-space-id"]}")), HttpStatusCode.OK, FakeThreadServer.JSON) }
        val personal = store(server, "personal")
        val work = store(server, "work")
        personal.refresh()
        assertEquals(emptyList(), work.ids)
        work.refresh()
        assertEquals(listOf("of-personal"), personal.ids)
        assertEquals(listOf("of-work"), work.ids)
    }

    @Test
    fun aPinMovesAPageToItsPlace() = runTest {
        val server = FakeThreadServer(this)
        server.json(PATH, answer(page("a", day = 9), page("b", day = 8), page("c", day = 7)))
        val store = store(server)
        store.refresh()
        assertFalse(store.pinned(listOf("c", "b")))
        assertEquals(listOf("c", "b", "a"), store.ids)
        assertEquals(listOf(true, true, false), store.state.value.pages.map { it.pinned })
        assertFalse(store.pinned(emptyList()))
        assertEquals(listOf("a", "b", "c"), store.ids)
        assertTrue(store.pinned(listOf("z")), "one that is not in the list yet")
    }

    @Test
    fun aDeletedPageLeavesTheListAndStaysAway() = runTest {
        val server = FakeThreadServer(this)
        server.json(PATH, answer(page("a"), page("b")))
        val store = store(server)
        store.refresh()
        server.json("$PATH/a/remove", """{"code":"X","status":403,"message":"No"}""", HttpStatusCode.Forbidden)
        assertTrue(store.remove("a") is Nadi2Result.Failure)
        assertEquals(listOf("a", "b"), store.ids)

        server.json("$PATH/a/remove", """{"ok":true}""")
        assertTrue(store.remove("a") is Nadi2Result.Success)
        assertEquals(listOf("b"), store.ids)
        store.refresh()
        assertEquals(listOf("b"), store.ids, "an answer from before the delete does not bring it back")

        server.json("$PATH/b/remove", """{"code":"NOT_FOUND","status":404,"message":"No"}""", HttpStatusCode.NotFound)
        assertTrue(store.remove("b") is Nadi2Result.Success, "gone already")
        assertEquals(emptyList(), store.ids)
    }

    @Test
    fun aServerWithoutTheListDoesNotSayItHasIt() = runTest {
        assertEquals(false, routes("""{"paths":{"/pages/{pageId}":{"get":{}}}}""")?.contains(ServerRoute.PAGES))
        assertEquals(true, routes("""{"paths":{"/pages":{"get":{}}}}""")?.contains(ServerRoute.PAGES))
    }

    private suspend fun TestScope.routes(description: String): Set<ServerRoute>? {
        val server = FakeThreadServer(this)
        server.json("/api/app/openapi.json", description)
        return serverRoutes(transport(server))
    }

    private companion object {
        const val PATH = "/api/app/pages"
    }
}
