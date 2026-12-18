package com.nadi2.client.data.routines

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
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
import kotlin.test.assertTrue

class RoutinesStoreTest {
    private fun json(id: String, name: String, active: Boolean = true, next: String? = null, extra: String = "") =
        """{"id":"$id","botId":"b1","name":"$name","prompt":"Do it.","crons":["0 7 * * *"],"timezone":"UTC","active":$active,""" +
            """"webhookEnabled":false,"githubEnabled":false,"nextRunAt":${next?.let { "\"$it\"" } ?: "null"},"createdAt":"2026-12-01T00:00:00.000Z","failurePaused":false$extra}"""

    private fun store(server: FakeThreadServer) =
        RoutinesStore(RoutinesApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)), "b1")

    @Test
    fun listsSoonestFirst() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/routines", "[${json("r1", "Weekly", next = "2026-12-25T01:00:00.000Z")},${json("r2", "Off", active = false)},${json("r3", "Daily", next = "2026-12-19T23:00:00.000Z")}]")
        val routines = store(server)
        routines.refresh()
        assertEquals(listOf("Daily", "Weekly", "Off"), routines.state.value.routines.map { it.name })
    }

    @Test
    fun aRowKeepsItsPlaceWhenItIsSwitchedOff() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/routines", "[${json("r1", "Daily", next = "2026-12-19T23:00:00.000Z")},${json("r2", "Weekly", next = "2026-12-25T01:00:00.000Z")}]")
        val routines = store(server)
        routines.refresh()
        // The server answers a pause with no next run, which would sort it last.
        server.json("/api/app/routines/r1", json("r1", "Daily", active = false))
        server.json("/api/app/bots/b1/routines", "[${json("r1", "Daily", active = false)},${json("r2", "Weekly", next = "2026-12-25T01:00:00.000Z")},${json("r3", "Hourly", next = "2026-12-19T20:00:00.000Z")}]")
        routines.setActive("r1", false)
        routines.refresh()
        assertEquals(listOf("Daily", "Hourly", "Weekly"), routines.state.value.routines.map { it.name })
    }

    @Test
    fun theLastPressWins() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/routines", "[${json("r1", "Daily")}]")
        var active = true
        server.routes["/api/app/routines/r1"] = { request ->
            active = (request.body as io.ktor.http.content.OutgoingContent.ByteArrayContent).bytes().decodeToString().contains("true")
            respond(json("r1", "Daily", active = active), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        val routines = store(server)
        routines.refresh()
        val off = async { routines.setActive("r1", false) }
        val on = async { routines.setActive("r1", true) }
        val offAgain = async { routines.setActive("r1", false) }
        runCurrent()
        assertFalse(routines.state.value.routines.single().active)
        off.await(); on.await(); offAgain.await()
        // The first press went out; the second was overtaken by the third, which matched the server.
        assertEquals(listOf("""{"active":false}"""), server.bodies)
        assertFalse(active)
        assertFalse(routines.state.value.routines.single().active)
    }

    @Test
    fun aRefusedSwitchGoesBackWithTheReason() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/routines", "[${json("r1", "Daily", active = false)}]")
        server.json("/api/app/routines/r1", """{"code":"BAD_REQUEST","status":400,"message":"This routine has ended; set a later end date."}""", HttpStatusCode.BadRequest)
        val routines = store(server)
        routines.refresh()
        assertFalse(routines.setActive("r1", true))
        assertFalse(routines.state.value.routines.single().active)
        assertEquals("This routine has ended; set a later end date.", routines.state.value.notice)
    }

    @Test
    fun stopEndsTheRunThatIsGoing() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/routines", "[${json("r1", "Price check", extra = ",\"activeRunId\":\"run9\"")}]")
        val routines = store(server)
        routines.refresh()
        assertTrue(routines.state.value.routines.single().running)
        assertTrue(routines.stop("r1"))
        assertEquals("""{"botId":"b1","runId":"run9"}""", server.bodies.single())
        assertEquals("/api/app/routines/r1/stop", server.requests.last().url.encodedPath)
        assertFalse(routines.state.value.routines.single().running)
    }

    @Test
    fun aConflictReadsTheRoutineAgainForTheEdits() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/routines", "[${json("r1", "Renamed elsewhere")}]")
        server.json("/api/app/routines/r1", """{"code":"CONFLICT","status":409,"message":"Routine changed; retry."}""", HttpStatusCode.Conflict)
        val routines = store(server)
        routines.refresh()
        val opened = routines.state.value.routines.single().copy(name = "Daily")
        val result = routines.save(opened, RoutineDraft.from(opened).copy(prompt = "Do more."))
        assertIs<SaveResult.Changed>(result)
        assertEquals("Renamed elsewhere", result.latest?.name)
        assertEquals("Routine changed; retry.", result.message)
    }

    @Test
    fun aNewRoutineJoinsTheList() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/routines", json("r2", "Morning briefing"))
        val routines = store(server)
        val saved = routines.save(null, RoutineDraft.new("UTC").copy(name = "Morning briefing", prompt = "Do it."))
        assertIs<SaveResult.Saved>(saved)
        assertEquals(listOf("Morning briefing"), routines.state.value.routines.map { it.name })
        assertTrue(server.bodies.single().contains("\"notify\":true"))
    }

    @Test
    fun runNowSendsItsNonceAndMarksItRunning() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/bots/b1/routines", "[${json("r1", "Daily")}]")
        server.json("/api/app/routines/r1/run", """{"runId":"run1","groupId":null}""")
        val routines = store(server)
        routines.refresh()
        val started = routines.runNow("r1", nonce = "n1")
        assertEquals(Nadi2Result.Success(StartedRun("run1")), started)
        assertEquals("""{"clientNonce":"n1"}""", server.bodies.single())
        assertEquals("run1", routines.state.value.routines.single().activeRunId)
    }

    @Test
    fun historyPagesThroughTheCursor() = runTest {
        val server = FakeThreadServer(this)
        fun run(id: String) = """{"id":"$id","botId":"b1","groupId":null,"status":"completed","error":null,"createdAt":"2026-12-18T07:00:00.000Z","startedAt":null,"lateSince":null,"completedAt":null,"messageId":"m$id"}"""
        var page = 0
        server.routes["/api/app/routines/r1/runs"] = {
            page++
            respond(
                if (page == 1) """{"runs":[${run("a")},${run("b")}],"nextCursor":{"id":"b","createdAt":"2026-12-18T07:00:00.000Z"}}""" else """{"runs":[${run("b")},${run("c")}],"nextCursor":null}""",
                HttpStatusCode.OK, FakeThreadServer.JSON,
            )
        }
        val history = RunHistoryStore(RoutinesApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)), "r1", firstPage = 5)
        history.load()
        assertEquals("limit=5", server.requests.last().url.encodedQuery)
        history.loadOlder()
        assertEquals("beforeId=b&beforeCreatedAt=2026-12-18T07%3A00%3A00.000Z&limit=20", server.requests.last().url.encodedQuery)
        assertEquals(listOf("a", "b", "c"), history.state.value.runs.map { it.id })
        assertEquals(null, history.state.value.nextCursor)
    }
}
