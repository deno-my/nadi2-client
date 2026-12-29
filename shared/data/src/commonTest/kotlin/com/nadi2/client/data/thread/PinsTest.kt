package com.nadi2.client.data.thread

import com.nadi2.client.data.thread.FakeThreadServer.Companion.message
import com.nadi2.client.data.thread.FakeThreadServer.Companion.thread
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class PinsTest {
    private val target = ChatTarget(botId = "b1")

    @Test
    fun readsTheListNewestPinFirst() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/pins", """[{"messageId":"m3","text":"Hotel: Seven Terraces"},{"messageId":"m1","text":"","image":true}]""")
        val pins = PinsStore(server.api, target)
        pins.load()
        assertEquals(listOf(Pin("m3", "Hotel: Seven Terraces"), Pin("m1", "", image = true)), pins.state.value.pins)
        assertTrue(pins.isPinned("m1"))
        assertEquals("botId=b1", server.paths("/api/app/thread/pins").single().url.encodedQuery)
    }

    @Test
    fun pinningSendsItAndReadsTheListAgain() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/pins", """[{"messageId":"m2","text":"Flights"}]""")
        val pins = PinsStore(server.api, target)
        assertTrue(pins.setPinned("m2", pinned = true, text = "Flights"))
        assertEquals("""{"botId":"b1","messageId":"m2","pinned":true}""", server.bodies.single())
        assertEquals(listOf(Pin("m2", "Flights")), pins.state.value.pins)
    }

    @Test
    fun aFullListIsPutBackWithTheServersReason() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/pin", """{"code":"CONFLICT","status":409,"message":"Unpin a message before adding another."}""", HttpStatusCode.Conflict)
        val pins = PinsStore(server.api, target)
        assertFalse(pins.setPinned("m9", pinned = true))
        assertEquals(emptyList(), pins.state.value.pins)
        assertEquals(FailedAction.Kind.PINS_FULL to "Unpin a message before adding another.", pins.state.value.notice?.let { it.kind to it.error.message })
        assertEquals(emptyList(), server.paths("/api/app/thread/pins"))
    }

    @Test
    fun anUnpinThatFailsComesBack() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/pins", """[{"messageId":"m2","text":"Flights"}]""")
        val pins = PinsStore(server.api, target)
        pins.load()
        server.json("/api/app/thread/pin", """{"code":"INTERNAL","status":500,"message":"Try again"}""", HttpStatusCode.InternalServerError)
        assertFalse(pins.setPinned("m2", pinned = false))
        assertEquals(listOf(Pin("m2", "Flights")), pins.state.value.pins)
        assertEquals(FailedAction.Kind.UNPIN to "Try again", pins.state.value.notice?.let { it.kind to it.error.message })
    }

    @Test
    fun aPinnedMessageOnAnOlderPageIsLoaded() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", thread(listOf(message("m5", 5, "user", "Newest")), olderCursor = 5))
        val store = ThreadStore(server.api, target, backgroundScope)
        store.start()
        runCurrent()
        server.routes["/api/app/thread/messages"] = { request ->
            val before = request.url.parameters["before"]
            val body = if (before == "5") """{"threadId":"t1","messages":[${message("m4", 4, "bot", "Four", "b1")}],"olderCursor":4}""" else """{"threadId":"t1","messages":[${message("m1", 1, "bot", "Hotel", "b1")}],"olderCursor":null}"""
            respond(body, HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        assertTrue(store.reveal("m1"))
        assertEquals(listOf("m1", "m4", "m5"), store.state.value.messages.map { it.id })
        assertFalse(store.reveal("gone"))
        store.stop()
    }

    @Test
    fun aJumpWaitsForAChatThatIsStillOpening() = runTest {
        val server = FakeThreadServer(this)
        val opened = CompletableDeferred<Unit>()
        server.routes["/api/app/thread"] = {
            opened.await()
            respond(thread(listOf(message("m5", 5, "bot", "Newest", "b1"))), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        val store = ThreadStore(server.api, target, backgroundScope)
        store.start()
        val found = async { store.reveal("m5") }
        val gone = async { store.reveal("gone") }
        runCurrent()
        assertFalse(found.isCompleted || gone.isCompleted)
        opened.complete(Unit)
        assertTrue(found.await())
        assertFalse(gone.await())
        store.stop()
    }

    @Test
    fun aJumpWaitsForAPageThatIsAlreadyOnItsWay() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", thread(listOf(message("m5", 5, "user", "Newest")), olderCursor = 5))
        val store = ThreadStore(server.api, target, backgroundScope)
        store.start()
        runCurrent()
        val sent = CompletableDeferred<Unit>()
        var asked = 0
        server.routes["/api/app/thread/messages"] = {
            asked++
            sent.await()
            respond("""{"threadId":"t1","messages":[${message("m4", 4, "bot", "Four", "b1")}],"olderCursor":null}""", HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        // A scroll to the top asked for it.
        launch { store.loadOlder() }
        runCurrent()
        val found = async { store.reveal("m4") }
        runCurrent()
        assertFalse(found.isCompleted)
        sent.complete(Unit)
        assertTrue(found.await())
        assertEquals(1, asked)
        store.stop()
    }
}
