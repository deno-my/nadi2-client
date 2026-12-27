package com.nadi2.client.data.boards

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.offline.KeptServer
import com.nadi2.client.data.offline.KeptValue
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteReadChannel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

private const val ROOT = "/api/app"
private const val FIELDS = """[{"id":"name","name":"Name","type":"text","primary":true},{"id":"status","name":"Status","type":"select","options":[{"id":"lead","label":"Lead"},{"id":"won","label":"Won"}]}]"""

private fun board(id: String, name: String, extra: String = "", fields: String = FIELDS) =
    """{"id":"$id","spaceId":"s1","name":"$name","icon":null,"iconColor":null,"fields":$fields,"views":[],"archivedAt":null,"createdAt":"2027-01-01T00:00:00.000Z","updatedAt":"2027-01-01T00:00:00.000Z"$extra}"""

private fun record(id: String, name: String, status: String = "lead") =
    """{"id":"$id","collectionId":"c1","spaceId":"s1","values":{"name":"$name","status":"$status"},"startsAt":null,"endsAt":null,"allDay":false,"keys":[],"createdByBotId":null,"createdByUserId":"u1","archivedAt":null,"createdAt":"2027-01-01T00:00:00.000Z","updatedAt":"2027-01-01T00:00:00.000Z"}"""

private const val DOWN = """{"code":"X","status":500,"message":"No"}"""

private fun values(vararg values: Pair<String, String?>) = ItemChange(JsonObject(values.associate { (key, value) -> key to (value?.let(::JsonPrimitive) ?: JsonNull) }))

class BoardsStoreTest {
    private fun TestScope.server() = FakeThreadServer(this).apply {
        json("$ROOT/collections", "[${board("c2", "Tasks", ""","recordCount":3""")},${board("c1", "Customers", ""","recordCount":2""")}]")
        json("$ROOT/sidebar-pins", """[{"id":"p0","pageId":"page","position":0,"createdAt":"","page":{"id":"page","title":"Plan"}},{"id":"p1","pageId":null,"collectionId":"c1","position":1,"createdAt":"","page":null,"collection":{"id":"c1","name":"Customers","icon":null,"iconColor":null,"kind":null}}]""")
        json("$ROOT/collections/c1/records", "[${record("r1", "Aina")},${record("r2", "Farid")}]")
    }

    private fun store(server: FakeThreadServer, space: String = "s1") = BoardsStore(BoardsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, { space }, engine = server.engine)))

    @Test
    fun pinnedBoardsComeFirst() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        assertEquals(listOf("Customers", "Tasks"), store.state.value.boards.map { it.name })
        assertEquals(listOf(true, false), store.state.value.boards.map { it.pinned })
        assertEquals("true", server.paths("$ROOT/sidebar-pins").single().url.parameters["includeCollections"])
    }

    @Test
    fun aServerWithoutBoardsIsNotAFailure() = runTest {
        val server = server()
        server.json("$ROOT/collections", """{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound)
        val store = store(server)
        store.load()
        assertTrue(store.state.value.unavailable)
        server.json("$ROOT/collections", "[]")
        store.load()
        assertFalse(store.state.value.unavailable)
        assertTrue(store.state.value.loaded)
    }

    @Test
    fun whatShowedStaysWhenTheServerCannotBeRead() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        store.loadItems("c1")
        server.json("$ROOT/collections", DOWN, HttpStatusCode.InternalServerError)
        server.json("$ROOT/collections/c1/records", DOWN, HttpStatusCode.InternalServerError)
        store.load()
        store.loadItems("c1")
        assertEquals(2, store.state.value.boards.size)
        assertFalse(store.state.value.unavailable)
        assertEquals(listOf("r1", "r2"), store.state.value.itemsOf("c1").map { it.id })
        assertTrue(store.state.value.items.getValue("c1").error != null)
    }

    @Test
    fun aMoveShowsAtOnceOnTopAndIsSentAlone() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        store.loadItems("c1")
        assertEquals("500", server.paths("$ROOT/collections/c1/records").last().url.parameters["limit"])
        store.changeItem("c1", "r2", values("status" to "won"))
        assertEquals(listOf("r2", "r1"), store.state.value.itemsOf("c1").map { it.id })
        assertEquals("won", store.state.value.item("c1", "r2")?.text("status"))
        assertEquals("Farid", store.state.value.item("c1", "r2")?.text("name"))

        server.json("$ROOT/collections/c1/records", record("r2", "Farid", "won"))
        assertTrue(store.send("r2"))
        assertEquals("""{"recordId":"r2","values":{"status":"won"}}""", server.bodies.last())
        assertTrue(store.state.value.unsaved.isEmpty())
        assertEquals(listOf("r2", "r1"), store.state.value.itemsOf("c1").map { it.id })
    }

    @Test
    fun aFailedSaveKeepsWhatWasTypedUntilItIsSentAgain() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        store.loadItems("c1")
        server.json("$ROOT/collections/c1/records", DOWN, HttpStatusCode.InternalServerError)
        store.changeItem("c1", "r1", values("name" to "Aina Rashid"))
        assertFalse(store.send("r1"))
        assertTrue(store.state.value.unsaved("r1")?.error != null)
        assertEquals("Aina Rashid", store.state.value.item("c1", "r1")?.text("name"))

        // The server's list comes again, now without the item: what was typed is still there.
        server.json("$ROOT/collections/c1/records", "[${record("r2", "Farid")}]")
        store.loadItems("c1")
        assertEquals("Aina Rashid", store.state.value.item("c1", "r1")?.text("name"))

        store.changeItem("c1", "r1", values("status" to null))
        server.json("$ROOT/collections/c1/records", record("r1", "Aina Rashid", ""))
        assertTrue(store.send("r1"))
        assertEquals("""{"recordId":"r1","values":{"name":"Aina Rashid","status":null}}""", server.bodies.last(), "both changes go together")
        assertTrue(store.state.value.unsaved.isEmpty())
    }

    private fun link(column: String, id: String) = ItemLink(column, itemId = id, boardId = "c2")

    @Test
    fun linksThatWereNotReadAreNotNone() = runTest {
        val server = server()
        val store = store(server)
        store.loadItems("c1")
        fun links() = store.state.value.let { it.linksOf(it.item("c1", "r1")!!) }
        assertNull(links())
        server.json("$ROOT/collections/c1/records/r1/relations", DOWN, HttpStatusCode.InternalServerError)
        store.loadLinks("c1", "r1")
        assertNull(links())
        assertEquals(setOf("r1"), store.state.value.linksFailed)
        server.json("$ROOT/collections/c1/records/r1/relations", """[{"fieldId":"a","direction":"outgoing","recordId":"x","collectionId":"c2"},{"fieldId":"b","direction":"outgoing","recordId":"y","collectionId":"c2"}]""")
        store.loadLinks("c1", "r1")
        assertEquals(emptySet(), store.state.value.linksFailed)
        // What another column links to stays known, before the change is saved and after.
        store.changeItem("c1", "r1", ItemChange(links = mapOf("a" to listOf(link("a", "x"), link("a", "z")))))
        assertEquals(setOf("x", "y", "z"), links()?.map { it.itemId }?.toSet())
        server.json("$ROOT/collections/c1/records", record("r1", "Aina"))
        assertTrue(store.send("r1"))
        assertEquals(setOf("x", "y", "z"), links()?.map { it.itemId }?.toSet())
        // A new item is linked to nothing but what it was given.
        val own = store.addItem("c1", values("name" to "Rahim"))
        assertEquals(emptyList(), store.state.value.let { it.linksOf(it.item("c1", own)!!) })
        server.json("$ROOT/collections/c1/records", record("r9", "Rahim"))
        assertTrue(store.send(own))
        assertEquals(emptyList(), store.state.value.let { it.linksOf(it.item("c1", own)!!) })
    }

    @Test
    fun theCopyOnTheDeviceIsNeverSavedOverTheRealWords() = runTest {
        val device = KeptServer(this).run { App(disk()) }
        val server = server()
        server.json("$ROOT/collections/c1/records", "[${record("r1", "Password: tr1cky-One")}]")
        fun open() = BoardsStore(BoardsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, { "s1" }, engine = server.engine))) { KeptValue(device.store, "boards:$it") }
        open().loadItems("c1")
        runCurrent()

        server.json("$ROOT/collections/c1/records", DOWN, HttpStatusCode.InternalServerError)
        val store = open()
        store.loadItems("c1")
        assertEquals("Password: ••••••••", store.state.value.item("c1", "r1")?.text("name"))
        store.changeItem("c1", "r1", values("name" to "Password: ••••••••"))
        assertTrue(store.state.value.unsaved.isEmpty())

        server.json("$ROOT/collections/c1/records", "[${record("r1", "Password: tr1cky-One")}]")
        store.loadItems("c1")
        store.changeItem("c1", "r1", values("status" to "won"))
        assertEquals(1, store.state.value.unsaved.size)
        device.quit()
    }

    @Test
    fun aChangeCanBeLetGo() = runTest {
        val server = server()
        val store = store(server)
        store.loadItems("c1")
        store.changeItem("c1", "r1", values("name" to "X"))
        store.discard("r1")
        assertEquals("Aina", store.state.value.item("c1", "r1")?.text("name"))
    }

    @Test
    fun aNewItemKeepsItsPlaceWhenTheServerNamesIt() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        store.loadItems("c1")
        server.json("$ROOT/collections/c1/records", DOWN, HttpStatusCode.InternalServerError)
        val own = store.addItem("c1", values("name" to "Rahim"))
        assertFalse(store.send(own))
        assertEquals("Rahim", store.state.value.itemsOf("c1").first().text("name"))
        assertEquals("""{"values":{"name":"Rahim"},"keys":[{"kind":"source","value":"$own"}]}""", server.bodies.last())

        server.json("$ROOT/collections/c1/records", record("r3", "Rahim"))
        assertTrue(store.send(own))
        assertEquals("r3", store.state.value.idOf(own))
        assertEquals("Rahim", store.state.value.item("c1", own)?.text("name"))
        assertEquals(3, store.state.value.board("c1")?.count)
        store.changeItem("c1", own, values("status" to "won"))
        store.send(own)
        assertTrue(""""recordId":"r3"""" in server.bodies.last())
    }

    /** The server has the item but its answer was lost. The key says it is the same one, so the server changes it instead of making another. */
    @Test
    fun aNewItemIsSentAgainAsTheSameOne() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        store.loadItems("c1")
        server.json("$ROOT/collections/c1/records", DOWN, HttpStatusCode.InternalServerError)
        val own = store.addItem("c1", values("name" to "Rahim"))
        assertFalse(store.send(own))
        val keys = Nadi2Json.parseToJsonElement(server.bodies.last()).jsonObject["keys"]
        assertEquals("""[{"kind":"source","value":"$own"}]""", keys.toString())

        val made = record("r3", "Rahim").replace(""""keys":[]""", """"keys":$keys""")
        server.json("$ROOT/collections/c1/records", "[$made,${record("r1", "Aina")}]")
        store.loadItems("c1")
        assertEquals(listOf("Rahim", "Aina"), store.state.value.itemsOf("c1").map { it.text("name") }, "it shows once")

        server.json("$ROOT/collections/c1/records", made)
        assertTrue(store.send(own))
        assertEquals(keys, Nadi2Json.parseToJsonElement(server.bodies.last()).jsonObject["keys"])
        assertEquals(listOf("Rahim", "Aina"), store.state.value.itemsOf("c1").map { it.text("name") })
        assertEquals(2, store.state.value.board("c1")?.count, "it was counted already")
        store.changeItem("c1", own, values("status" to "won"))
        store.send(own)
        assertFalse("keys" in server.bodies.last(), "a change leaves the keys alone")
    }

    @Test
    fun noTwoNewItemsHaveTheSameKey() = runTest {
        val first = store(server()).addItem("c1", values("name" to "A"))
        val second = store(server()).addItem("c1", values("name" to "A"))
        assertNotEquals(first, second)
        assertTrue(Regex("[bcdfghjklmnpqrstvwxz]{24}").matches(first), "no words or numbers a search could find: $first")
    }

    @Test
    fun whatIsChangedWhileSavingIsSavedToo() = runTest {
        val server = server()
        val store = store(server)
        store.loadItems("c1")
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        server.routes["$ROOT/collections/c1/records"] = {
            val body = record("r9", "Rahim")
            respond(ByteReadChannel(body), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        val own = store.addItem("c1", values("name" to "Rahim"))
        val sending = async { store.send(own); gate.complete(Unit) }
        store.changeItem("c1", own, values("status" to "won"))
        runCurrent()
        sending.await()
        assertTrue(""""status":"won"""" in server.bodies.last())
        assertTrue(store.state.value.unsaved.isEmpty())
    }

    @Test
    fun aRefusedChangeMakesTheBoardReadOnly() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        store.loadItems("c1")
        server.json("$ROOT/collections/c1/records", """{"code":"FORBIDDEN","status":403,"message":"No"}""", HttpStatusCode.Forbidden)
        store.changeItem("c1", "r1", values("name" to "X"))
        assertFalse(store.send("r1"))
        assertEquals(setOf("c1"), store.state.value.readOnly)
    }

    @Test
    fun columnsChangedElsewhereAreNotWrittenOver() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        val draft = ColumnsDraft.of(store.state.value.board("c1")!!).rename("status", "Stage")
        server.json("$ROOT/collections/c1", board("c1", "Customers", fields = FIELDS.dropLast(1) + ""","x":0},{"id":"phone","name":"Phone","type":"phone"}]""".replace(""","x":0}""", "")))
        val saved = assertIs<ColumnsSaved.ChangedElsewhere>(store.saveColumns("c1", draft))
        assertEquals(listOf("name", "status", "phone"), saved.board.columns.map { it.id })
        assertEquals(3, store.state.value.board("c1")?.columns?.size)
        assertEquals(2, store.state.value.board("c1")?.count, "the count stays")
        assertEquals(1, server.paths("$ROOT/collections/c1").size, "nothing was sent")
    }

    @Test
    fun columnsAreSentWithTheirIds() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        server.json("$ROOT/collections/c1", board("c1", "Customers"))
        assertEquals(ColumnsSaved.Done, store.saveColumns("c1", ColumnsDraft.of(store.state.value.board("c1")!!).rename("status", "Stage")))
        assertEquals(
            """{"fields":[{"id":"name","name":"Name","type":"text","primary":true},{"id":"status","name":"Stage","type":"select","options":[{"id":"lead","label":"Lead"},{"id":"won","label":"Won"}]}]}""",
            server.bodies.last(),
        )
    }

    @Test
    fun aRefusedPinIsPutBack() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        server.json("$ROOT/sidebar-pins", DOWN, HttpStatusCode.InternalServerError)
        assertIs<Nadi2Result.Failure>(store.setPinned("c2", true))
        assertEquals("""{"collectionId":"c2"}""", server.bodies.last())
        assertEquals(listOf(true, false), store.state.value.boards.map { it.pinned })
        assertIs<Nadi2Result.Success<Unit>>(store.setPinned("c1", false))
        assertEquals(1, server.paths("$ROOT/sidebar-pins/remove").size)
        assertTrue(store.state.value.boards.none { it.pinned == true })
    }

    @Test
    fun deletingTakesABoardAndAnItemAway() = runTest {
        val server = server()
        val store = store(server)
        store.load()
        store.loadItems("c1")
        store.removeItem("c1", "r1")
        assertEquals("""{"archived":true}""", server.bodies.last())
        assertEquals(1, server.paths("$ROOT/collections/c1/records/r1/archive").size)
        assertEquals(1, store.state.value.board("c1")?.count)
        assertNull(store.state.value.item("c1", "r1"))
        store.remove("c1")
        assertEquals(1, server.paths("$ROOT/collections/c1/archive").size)
        assertEquals(listOf("c2"), store.state.value.boards.map { it.id })
    }

    @Test
    fun aReadyMadeBoardIsMadeWithItsColumns() = runTest {
        val server = server()
        val store = store(server)
        val words = object : ReadyWords {
            override fun board(board: ReadyBoard) = "Expenses"
            override fun column(id: String) = id
            override fun choice(id: String) = id
        }
        server.json("$ROOT/collections", board("c9", "Expenses"))
        store.create(newBoard(ReadyBoard.EXPENSES, words))
        val body = server.bodies.last()
        assertTrue(""""type":"select"""" in body && """"type":"date"""" in body)
        assertTrue(""""views":[{"id":"table"""" in body, "expenses open on the table")
        assertEquals("c9", store.state.value.boards.first().id)
        store.create(newBoard(ReadyBoard.TASKS, words))
        assertTrue(""""views":[{"id":"board"""" in server.bodies.last())
        for (ready in ReadyBoard.entries) assertTrue(newBoard(ready, words).columns.map { it.id }.let { it.size == it.toSet().size })
    }

    @Test
    fun everyRequestNamesItsOwnSpace() = runTest {
        val server = server()
        val home = store(server, "s1")
        val work = store(server, "s2")
        home.load()
        server.json("$ROOT/collections", "[]")
        work.load()
        assertEquals(2, home.state.value.boards.size)
        assertEquals(0, work.state.value.boards.size)
        val spaces = server.paths("$ROOT/collections").map { request -> request.headers.entries().flatMap { it.value }.filter { it == "s1" || it == "s2" } }
        assertEquals(listOf(listOf("s1"), listOf("s2")), spaces)
    }

    @Test
    fun anItemsDatesAndLinksAreSentBesideItsValues() {
        val link = ItemLink("customer", itemId = "r7", boardId = "c3", title = "Aina")
        val change = ItemChange(dates = CalendarDates("2027-01-11T16:00:00Z", null, allDay = true), links = mapOf("customer" to listOf(link)))
        assertEquals("""{"recordId":"r1","values":{},"startsAt":"2027-01-11T16:00:00Z","endsAt":null,"allDay":true,"relations":{"customer":["r7"]}}""", change.body("r1").toString())
        val incoming = ItemLink("order", ItemLink.INCOMING, "r8", "c4")
        val old = ItemLink("customer", itemId = "r6", boardId = "c3")
        assertEquals(listOf(incoming, link), change.on(BoardItem("r1", "c1", links = listOf(old, incoming))).links)
    }
}
