package com.nadi2.client.data.openwork

import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpenWorkStoreTest {
    private fun item(id: String, title: String, status: String = "open", notes: String = "") =
        """{"id":"$id","botId":"b1","title":"$title","status":"$status","notes":"$notes","createdAt":"2026-12-15T01:00:00.000Z","updatedAt":"2026-12-19T01:12:00.000Z"}"""

    private fun list(vararg items: String, canEdit: Boolean = true) = """{"items":[${items.joinToString(",")}],"canEdit":$canEdit}"""

    private fun store(server: FakeThreadServer) = OpenWorkStore(OpenWorkApi(server.api), "b1")

    private val refused = """{"code":"FORBIDDEN","status":403,"message":"You don't have permission to edit this bot."}"""

    @Test
    fun parkedItemsGoLastAndTheProfileShowsThree() = runTest {
        val server = FakeThreadServer(this)
        server.json(
            "/api/app/bots/b1/scratchpad",
            list(item("i5", "Renew the car insurance", "parked"), item("i1", "Compare flights"), item("i2", "Follow up on invoices"), item("i3", "Book the dentist"), item("i4", "Call the bank")),
        )
        val work = store(server)
        work.refresh()
        val titles = work.state.value.items.map { it.title }
        assertEquals(listOf("Compare flights", "Follow up on invoices", "Book the dentist", "Call the bank", "Renew the car insurance"), titles)
        assertEquals(listOf("Compare flights", "Follow up on invoices", "Book the dentist"), OpenWorkStore.preview(work.state.value.items).map { it.title })
        // With room to spare, a parked item shows in the profile too, after the open ones.
        assertEquals(
            listOf("Compare flights", "Renew the car insurance"),
            OpenWorkStore.preview(listOf(work.state.value.items.last(), work.state.value.items.first())).map { it.title },
        )
        assertTrue(work.state.value.canEdit)
    }

    @Test
    fun aRefusedTickGoesBackToItsPlace() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/scratchpad", list(item("i1", "Compare flights"), item("i2", "Follow up on invoices"), canEdit = false))
        server.json("/api/app/scratchpad/i1", refused, HttpStatusCode.Forbidden)
        val work = store(server)
        work.refresh()
        assertFalse(work.state.value.canEdit)

        val tick = async { work.setStatus("i1", ItemStatus.DONE) }
        runCurrent()
        assertFalse(tick.await())

        assertEquals(listOf("Compare flights", "Follow up on invoices"), work.state.value.items.map { it.title })
        assertEquals("You don't have permission to edit this bot.", work.state.value.notice)
        assertNull(work.state.value.undo)
        assertEquals(listOf("""{"status":"done"}"""), server.bodies)
    }

    @Test
    fun aTickLeavesTheListAndOffersUndo() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/scratchpad", list(item("i1", "Compare flights"), item("i2", "Follow up on invoices")))
        val work = store(server)
        work.refresh()
        var answered = false
        server.routes["/api/app/scratchpad/i1"] = {
            answered = true
            respond(item("i1", "Compare flights", "done"), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        work.setStatus("i1", ItemStatus.DONE)
        assertTrue(answered)
        assertEquals(listOf("Follow up on invoices"), work.state.value.items.map { it.title })
        assertEquals(UndoOffer.Kind.DONE, work.state.value.undo?.kind)
    }

    @Test
    fun undoAfterDoneOpensTheItemAgain() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/scratchpad", list(item("i1", "Compare flights", notes = "Friday evening"), item("i2", "Follow up on invoices")))
        server.json("/api/app/scratchpad/i1", item("i1", "Compare flights", "done", "Friday evening"))
        val work = store(server)
        work.refresh()
        work.setStatus("i1", ItemStatus.DONE)
        val offer = work.state.value.undo!!

        server.json("/api/app/scratchpad/i1", item("i1", "Compare flights", "open", "Friday evening"))
        assertTrue(work.undo(offer))

        assertEquals(listOf("""{"status":"done"}""", """{"status":"open"}"""), server.bodies)
        assertEquals(listOf("i1", "i2"), work.state.value.items.map { it.id })
        assertEquals(ItemStatus.OPEN, work.item("i1")?.status)
        assertNull(work.state.value.undo)
    }

    @Test
    fun undoAfterRemoveAddsTheItemBackWithANewId() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/scratchpad", list(item("i1", "Compare flights", notes = "Friday evening"), item("i2", "Renew the car insurance", "parked")))
        val work = store(server)
        work.refresh()
        assertTrue(work.remove("i2"))
        assertEquals(listOf("i1"), work.state.value.items.map { it.id })
        val offer = work.state.value.undo!!
        assertEquals(UndoOffer.Kind.REMOVED, offer.kind)

        server.json("/api/app/bots/b1/scratchpad", item("i9", "Renew the car insurance", "parked"))
        assertTrue(work.undo(offer))

        assertEquals("""{"title":"Renew the car insurance","status":"parked"}""", server.bodies.last())
        assertEquals(listOf("i1", "i9"), work.state.value.items.map { it.id })
    }

    @Test
    fun aRefusedRemoveComesBack() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/scratchpad", list(item("i1", "Compare flights"), item("i2", "Follow up on invoices")))
        server.json("/api/app/scratchpad/i1/remove", refused, HttpStatusCode.Forbidden)
        val work = store(server)
        work.refresh()
        assertFalse(work.remove("i1"))
        assertEquals(listOf("i1", "i2"), work.state.value.items.map { it.id })
        assertNull(work.state.value.undo)
    }

    @Test
    fun aChatModeChangeReadsTheListAgainAndShowsWhy() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/scratchpad", list(item("i1", "Compare flights")))
        val work = store(server)
        work.refresh()
        server.routes["/api/app/bots/b1/scratchpad"] = { request ->
            if (request.method.value == "POST") {
                respond("""{"code":"CONFLICT","status":409,"message":"This bot's chat changed. Try again."}""", HttpStatusCode.Conflict, FakeThreadServer.JSON)
            } else {
                respond(list(canEdit = false), HttpStatusCode.OK, FakeThreadServer.JSON)
            }
        }
        val result = work.add("  Ask the bank about the card fee ")
        assertIs<OpenWorkResult.Refused>(result)
        assertEquals("This bot's chat changed. Try again.", result.message)
        assertEquals(emptyList(), work.state.value.items)
        assertFalse(work.state.value.canEdit)
        assertEquals("""{"title":"Ask the bank about the card fee"}""", server.bodies.single())
    }

    @Test
    fun savingSendsOnlyWhatChanged() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/scratchpad", list(item("i1", "Compare flights", notes = "Friday"), item("i2", "Book the dentist")))
        server.json("/api/app/scratchpad/i1", item("i1", "Compare flights", "parked", "Friday evening"))
        val work = store(server)
        work.refresh()
        val original = work.item("i1")!!
        val result = work.save(original, "Compare flights", "Friday evening ", ItemStatus.PARKED)
        assertIs<OpenWorkResult.Saved>(result)
        assertEquals("""{"status":"parked","notes":"Friday evening"}""", server.bodies.single())
        assertEquals(listOf("i2", "i1"), work.state.value.items.map { it.id })
        // Nothing changed, nothing sent.
        work.save(work.item("i1")!!, "Compare flights", "Friday evening", ItemStatus.PARKED)
        assertEquals(1, server.bodies.size)
    }
}
