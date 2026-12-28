package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiException
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.SseItem
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.plus
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@OptIn(ExperimentalCoroutinesApi::class)
class PageLiveTest {
    @Test
    fun aSourceIsReadLessOftenAfterFailuresAndNotAtAllOnceRefused() {
        val clock = TestTimeSource()
        val pace = SourcePace(clock)
        fun ends(problem: SourceProblem?) = pace.end(pace.begin(false), problem)
        ends(null)
        assertFalse(pace.acts(60.seconds, true), "just read")
        clock += 55.seconds
        assertTrue(pace.acts(60.seconds, true))
        assertFalse(pace.acts(60.seconds, false), "out of sight")
        ends(SourceProblem.FAILED)
        clock += 60.seconds
        assertFalse(pace.acts(60.seconds, true))
        clock += 60.seconds
        assertTrue(pace.acts(60.seconds, true))
        repeat(20) { ends(SourceProblem.RATE_LIMITED) }
        clock += 1.hours
        assertTrue(pace.acts(60.seconds, true), "never slower than an hour")
        ends(SourceProblem.FORBIDDEN)
        clock += 5.hours
        assertFalse(pace.acts(60.seconds, true))
        pace.end(pace.begin(true), null)
        clock += 60.seconds
        assertTrue(pace.acts(60.seconds, true), "the page asked again and got it")
    }

    @Test
    fun aReadingAnswersThePageAndTicksPushNewOnes() = runTest {
        val ticks = MutableSharedFlow<SseItem<SourceTick>>(extraBufferCapacity = 8)
        val pushed = mutableListOf<Pair<String, SourceReading>>()
        var reads = 0
        var visible = true
        val life = backgroundScope + Job()
        val sources = PageSources(
            life, read = { reads++; Nadi2Result.Success(SourceValue(JsonPrimitive(reads))) }, follow = { ticks },
            visible = { visible }, clock = testTimeSource,
        ) { id, reading -> pushed += id to reading }
        sources.asked("weather")
        runCurrent()
        assertEquals(listOf<Pair<String, SourceReading>>("weather" to SourceReading.Value(JsonPrimitive(1), null)), pushed)
        val tick = SseItem.Event(SourceTick("tick", 60))
        ticks.emit(tick)
        runCurrent()
        assertEquals(1, reads, "read a moment ago")
        testScheduler.advanceTimeBy(60_000)
        ticks.emit(SseItem.Event(SourceTick("heartbeat")))
        runCurrent()
        assertEquals(1, reads)
        ticks.emit(tick)
        runCurrent()
        assertEquals(2, pushed.size)
        visible = false
        testScheduler.advanceTimeBy(60_000)
        ticks.emit(tick)
        runCurrent()
        assertEquals(2, reads)
        life.cancel()
        visible = true
        ticks.emit(tick)
        runCurrent()
        assertEquals(2, reads, "a closed page reads nothing")
    }

    @Test
    fun aRefusedStreamIsLeftAndAPageCannotNameEndlessSources() = runTest {
        var follows = 0
        val pushed = mutableListOf<Pair<String, SourceReading>>()
        val sources = PageSources(
            backgroundScope, read = { Nadi2Result.Failure(Nadi2Error.Http(403, "No", "PAGE_SOURCE_FORBIDDEN")) },
            follow = { flow { follows++; throw AppApiException(Nadi2Error.Http(403, "No")) } }, visible = { true }, clock = testTimeSource,
        ) { id, reading -> pushed += id to reading }
        sources.asked("s0")
        testScheduler.advanceTimeBy(300_000)
        assertEquals(1, follows)
        assertEquals(SourceReading.Problem(SourceProblem.FORBIDDEN), pushed.single().second)
        for (n in 1..40) { sources.asked("s$n"); runCurrent() }
        assertEquals(8, follows)
        assertEquals(41, pushed.size, "each still gets an answer")
    }

    @Test
    fun ticksOfALostConnectionComeAgain() = runTest {
        var follows = 0
        val sources = PageSources(
            backgroundScope, read = { Nadi2Result.Success(SourceValue(JsonPrimitive(1))) },
            follow = { flow { follows++; throw AppApiException(Nadi2Error.Network("gone")) } }, visible = { true }, clock = testTimeSource,
        ) { _, _ -> }
        sources.asked("s")
        testScheduler.advanceTimeBy(7_500)
        assertEquals(4, follows, "at once, then after 1, 2 and 4 seconds")
    }

    @Test
    fun ticksAreSavedOneRequestAtATimeWithTheNewestValue() = runTest {
        val sent = mutableListOf<JsonObject>()
        val gates = ArrayDeque<CompletableDeferred<Nadi2Result<Unit>>>()
        val queue = PageStateQueue(backgroundScope) { values -> sent += values; CompletableDeferred<Nadi2Result<Unit>>().also { gates += it }.await() }
        fun value(vararg of: Pair<String, Int>) = JsonObject(of.associate { it.first to JsonPrimitive(it.second) })
        queue.put(value("a" to 1))
        runCurrent()
        queue.put(value("a" to 2, "b" to 1))
        queue.put(value("a" to 3))
        runCurrent()
        assertEquals(1, sent.size)
        gates.removeFirst().complete(Nadi2Result.Failure(Nadi2Error.Network("down")))
        runCurrent()
        assertTrue(queue.unsaved.value)
        assertEquals(1, sent.size, "not again until something changes")
        queue.retry()
        runCurrent()
        assertEquals(value("a" to 3, "b" to 1), sent.last())
        gates.removeFirst().complete(Nadi2Result.Success(Unit))
        runCurrent()
        assertFalse(queue.unsaved.value)
        queue.put(value("c" to 1))
        runCurrent()
        gates.removeFirst().complete(Nadi2Result.Failure(Nadi2Error.Http(400, "No", "PAGE_STATE_LIMIT")))
        runCurrent()
        queue.retry()
        runCurrent()
        assertEquals(3, sent.size, "a refused value is not sent again")
        assertTrue(queue.unsaved.value)
    }

    private fun api(server: FakeThreadServer) = PagesApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine))

    @Test
    fun aQuestionWaitsForItsAnswer() = runTest {
        val server = FakeThreadServer(this)
        fun stream(vararg events: String) { server.routes["/api/app/pages/p1/ask"] = { respond(events.joinToString("") { "event: message\ndata: $it\n\n" }, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream")) } }
        stream("""{"kind":"working"}""", """{"kind":"answer","text":"12 km"}""")
        assertEquals("12 km", api(server).ask("p1", "How far?", "nonce-123"))
        assertEquals("""{"text":"How far?","clientNonce":"nonce-123"}""", server.bodies.single())
        stream("""{"kind":"working"}""", """{"kind":"failed","message":"Busy"}""")
        assertEquals(null, api(server).ask("p1", "How far?", "nonce-124"))
        stream("""{"kind":"working"}""")
        assertEquals(null, api(server).ask("p1", "How far?", "nonce-125"))
        server.json("/api/app/pages/p1/ask", """{"code":"FORBIDDEN","status":403,"message":"No"}""", HttpStatusCode.Forbidden)
        assertEquals(null, api(server).ask("p1", "How far?", "nonce-126"))
    }

    @Test
    fun aRoutineRunsAsItWasShown() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/pages/p1/routine-action", """{"name":"Morning brief","revision":"abc"}""")
        server.json("/api/app/pages/p1/routine-action/run", """{"runId":"r1","groupId":null}""")
        val preview = (api(server).routine("p1", 3, "rt") as Nadi2Result.Success).value
        api(server).runRoutine("p1", 3, "rt", preview, "n-1")
        assertEquals("""{"version":3,"routineId":"rt"}""", server.bodies[0])
        assertEquals("""{"version":3,"routineId":"rt","revision":"abc","clientNonce":"n-1"}""", server.bodies[1])
    }
}
