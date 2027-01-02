package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiException
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.SseItem
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The boards of a shown page: what it reads, what it may change, and how it stays current. */
@OptIn(ExperimentalCoroutinesApi::class)
class PageRecordsTest {
    private val said = mutableListOf<JsonObject>()
    private val answers get() = said.filter { "id" in it }.map { it.toString().substringAfter("list-answer\",") }
    private val changed get() = said.count { it == PageAnswers.recordsChanged }

    private fun read(id: String, cursor: String? = null) = PageMessage.Records(id, "deals", RecordsAsk.Read(cursor))

    private fun remove(id: String) = PageMessage.Records(id, "deals", RecordsAsk.Change(JsonObject(mapOf("kind" to JsonPrimitive("delete"), "recordId" to JsonPrimitive("r1")))))

    private fun api(server: FakeThreadServer) = PagesApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, { "work" }, engine = server.engine))

    private fun records(life: CoroutineScope, api: PagesApi) =
        PageRecords(life, { source, cursor -> api.records("p1", source, cursor) }, { source, change -> api.changeRecord("p1", source, change) }, say = { said += it })

    /** A server whose stream ticks as it opens. */
    private class Stream {
        var opened = 0
        var open = 0
        val news = MutableSharedFlow<SseItem<RecordsTick>>(extraBufferCapacity = 8)
        var refuses: Nadi2Error? = null
        var drop = CompletableDeferred<Unit>()

        fun follow(): Flow<SseItem<RecordsTick>> = flow {
            opened++
            refuses?.let { throw AppApiException(it) }
            open++
            try {
                emit(SseItem.Open)
                emit(SseItem.Event(RecordsTick("tick")))
                emitAll(news)
            } finally {
                open--
            }
        }
    }

    private fun TestScope.followed(stream: Stream, life: CoroutineScope = backgroundScope + Job()) =
        PageRecords(life, { _, _ -> Nadi2Result.Success(JsonObject(emptyMap())) }, follow = stream::follow, say = { said += it })

    @Test
    fun aPageReadsItsBoardAndThenTheNextOfIt() = runTest {
        val server = FakeThreadServer(this)
        val records = records(this, api(server))
        server.json("/api/app/pages/p1/records", """{"name":"Deals","fields":[],"records":[],"nextCursor":"c 2&x=1","can":["create"]}""")
        records.asked(read("1"), allowed = false)
        testScheduler.advanceUntilIdle()
        assertEquals(""""id":"1","ok":true,"result":{"name":"Deals","fields":[],"records":[],"nextCursor":"c 2&x=1","can":["create"]}}""", answers.single())
        records.asked(read("2", "c 2&x=1"), allowed = false)
        testScheduler.advanceUntilIdle()
        assertEquals(2, answers.size)
        val asked = server.requests.map { it.url }
        assertEquals(listOf("/api/app/pages/p1/records"), asked.map { it.encodedPath }.distinct())
        assertEquals(listOf("deals" to null, "deals" to "c 2&x=1"), asked.map { it.parameters["sourceId"] to it.parameters["cursor"] })
        assertEquals(listOf<String?>("work"), server.requests.map { it.headers["x-nadi2-space-id"] }.distinct())
    }

    @Test
    fun eachKindOfChangeGoesAsThePageSaidIt() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/pages/p1/records", """{"record":null}""")
        val records = records(this, api(server))
        val reader = PageMessageReader("secret")
        val changes = listOf(
            """{"kind":"create","clientNonce":"nonce-0001","values":{"name":"Aina","price":12.5}}""",
            """{"kind":"create","clientNonce":"nonce-0001","values":{"name":"Aina","price":12.5}}""",
            """{"kind":"update","recordId":"r1","values":{"name":null}}""",
            """{"kind":"delete","recordId":"r1"}""",
            """{"kind":"restore","recordId":"r1"}""",
        )
        for ((at, change) in changes.withIndex()) {
            val heard = reader.read("""{"pass":"secret","type":"nadi2-page:list","id":"$at","source":"deals","change":$change,"gesture":1}""")!!
            records.asked(heard.message as PageMessage.Records, heard.allowed)
            testScheduler.advanceUntilIdle()
        }
        assertEquals(changes.map { """{"sourceId":"deals","change":$it}""" }, server.bodies, "the same nonce both times, so the server adds it once")
        assertEquals(List(5) { """"id":"$it","ok":true,"result":{"record":null}}""" }, answers)
    }

    @Test
    fun nothingChangesBeforeThePersonUsedThePageNorInAPreview() = runTest {
        var changes = 0
        val records = PageRecords(this, { _, _ -> error("not read") }, { _, _ -> changes++; Nadi2Result.Success(JsonObject(emptyMap())) }, say = { said += it })
        records.asked(remove("1"), allowed = false)
        runCurrent()
        val preview = PageRecords(this, { _, _ -> Nadi2Result.Success(JsonObject(emptyMap())) }, change = null, say = { said += it })
        preview.asked(remove("2"), allowed = true)
        preview.asked(read("3"), allowed = false)
        assertEquals(1, preview.waiting)
        runCurrent()
        assertEquals(0, preview.waiting)
        assertEquals(0, changes)
        assertEquals(listOf(""""id":"1","ok":false,"error":"failed"}""", """"id":"2","ok":false,"error":"failed"}""", """"id":"3","ok":true,"result":{}}"""), answers)
    }

    @Test
    fun aRefusalIsSaidInTheServersWordsAndNothingTechnical() = runTest {
        suspend fun saidOf(status: Int, body: String): String {
            val server = FakeThreadServer(this)
            server.json("/api/app/pages/p1/records", body, HttpStatusCode.fromValue(status))
            records(this, api(server)).asked(remove("1"), allowed = true)
            testScheduler.advanceUntilIdle()
            return answers.last().substringAfter("\"ok\":false,\"error\":").removeSuffix("}")
        }
        fun error(status: Int, message: String) = """{"code":"X","status":$status,"message":${JsonPrimitive(message)}}"""
        assertEquals("\"You can view this board but not change it.\"", saidOf(403, error(403, "You can view this board but not change it.")))
        assertEquals("\"\\\"Amount\\\" must be a number\"", saidOf(400, error(400, "\"Amount\" must be a number")))
        for ((status, body) in listOf(
            500 to error(500, "Internal Server Error"), 502 to "<html>", 503 to error(503, "The server starts again"), 403 to "", 200 to "not json", 200 to "[]",
            400 to error(400, "Input validation failed"), 400 to error(400, "[body.change] Invalid input"), 400 to error(400, "PAGE_LIST_REFUSED"), 500 to error(500, "TypeError: x is not a function"),
            500 to error(500, "connect ECONNREFUSED"), 400 to error(400, "   "),
        )) assertEquals("\"failed\"", saidOf(status, body), "$status $body")
        val down = PageRecords(this, { _, _ -> Nadi2Result.Failure(Nadi2Error.Network("Connection reset by example.test")) }, say = { said += it })
        down.asked(read("9"), allowed = false)
        runCurrent()
        assertEquals(""""id":"9","ok":false,"error":"failed"}""", answers.last())
    }

    @Test
    fun theStreamOpensWithTheFirstRequestAndEachTickIsPassedOn() = runTest {
        val stream = Stream()
        val records = followed(stream)
        runCurrent()
        assertEquals(0, stream.opened, "a page without boards has none")
        records.asked(read("1"), false)
        records.asked(read("2"), false)
        runCurrent()
        assertEquals(1 to 1, stream.opened to changed)
        // Someone else changed a record.
        stream.news.emit(SseItem.Event(RecordsTick("heartbeat")))
        stream.news.emit(SseItem.Event(RecordsTick("tick")))
        runCurrent()
        assertEquals(2, changed)
    }

    @Test
    fun aHiddenPageHasNoStreamAndCatchesUpWhenShown() = runTest {
        val stream = Stream()
        val records = followed(stream)
        records.visible = false
        records.asked(read("1"), false)
        runCurrent()
        assertEquals(0, stream.opened)
        records.visible = true
        records.visible = true
        runCurrent()
        assertEquals(1, stream.open)
        records.visible = false
        runCurrent()
        assertEquals(0, stream.open)
        records.visible = true
        runCurrent()
        assertEquals(1, stream.open)
        assertEquals(2, changed, "once for each time it opened")
        records.stop()
        records.visible = true
        runCurrent()
        assertEquals(0, stream.open, "its document went")
        records.asked(read("2"), false)
        runCurrent()
        assertEquals(1, stream.open)
    }

    @Test
    fun aLostConnectionComesBackAndARefusalIsNotAskedAgain() = runTest {
        val stream = Stream().apply { refuses = Nadi2Error.Network("gone") }
        val records = followed(stream)
        records.asked(read("1"), false)
        testScheduler.advanceTimeBy(60_000)
        assertTrue(stream.opened in 4..8, "later each time, not ${stream.opened} times")
        stream.refuses = null
        testScheduler.advanceTimeBy(31_000)
        assertEquals(1 to 1, stream.open to changed, "the tick as it opens catches up")

        val refused = Stream().apply { refuses = Nadi2Error.Http(403, "No") }
        val other = followed(refused)
        other.asked(read("1"), false)
        testScheduler.advanceTimeBy(600_000)
        assertEquals(1, refused.opened)
        other.visible = false
        other.visible = true
        runCurrent()
        assertEquals(2, refused.opened, "once more when it is shown again")
    }

    @Test
    fun aStreamTheServerEndsIsOpenedAgain() = runTest {
        var opened = 0
        val records = PageRecords(backgroundScope, { _, _ -> Nadi2Result.Success(JsonObject(emptyMap())) }, follow = { flow { if (++opened == 1) emit(SseItem.Open) else awaitCancellation() } }, say = { said += it })
        records.asked(read("1"), false)
        testScheduler.advanceTimeBy(15_001)
        assertEquals(2, opened)
    }

    @Test
    fun aClosedPageHearsNothingButItsChangeIsFinished() = runTest {
        val stream = Stream()
        val life = backgroundScope + Job()
        val gate = CompletableDeferred<Unit>()
        var readings = 0
        var finished = 0
        val records = PageRecords(
            life,
            read = { _, _ -> gate.await(); readings++; Nadi2Result.Success(JsonObject(emptyMap())) },
            change = { _, _ -> gate.await(); finished++; Nadi2Result.Success(JsonObject(emptyMap())) },
            follow = stream::follow, changes = backgroundScope, say = { said += it },
        )
        records.asked(read("1"), true)
        records.asked(remove("2"), true)
        runCurrent()
        said.clear()
        life.cancel()
        runCurrent()
        gate.complete(Unit)
        testScheduler.advanceTimeBy(60_000)
        assertEquals(0 to 1, readings to finished)
        assertEquals(0, stream.open)
        assertEquals(emptyList(), said)
        assertFalse(records.waiting > 0)
    }
}
