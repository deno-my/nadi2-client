package com.nadi2.client.data.computers

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class BotComputerStoreTest {
    private val base = "/api/app/bots/b1/computer"

    private fun status(state: String = "running", more: String = "") =
        """{"botId":"b1","computerId":"c1","mode":"dedicated","kind":"k","state":"$state","controlHolder":"bot","controlBotId":null,"takeoverRequested":false,"screenAvailable":${state == "running"},"screenWidth":1280,"screenHeight":800,"homeRevision":null,"busyBotName":null,"canUpdate":false,"terminalAvailable":true$more}"""

    private fun FakeThreadServer.screen(seal: String = "a", kind: String = "view") =
        json("$base/screen", """{"url":"https://example.test/novnc/session/$kind/3600000.$seal/vnc.html"}""")

    private fun TestScope.store(server: FakeThreadServer) = BotComputerStore(
        ComputersApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)), "b1", backgroundScope,
        elapsed = { currentTime }, now = { Instant.fromEpochMilliseconds(currentTime) },
    )

    private fun TestScope.looking(server: FakeThreadServer): BotComputerStore = store(server).also {
        it.look()
        runCurrent()
    }

    @Test
    fun readsHowItStands() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status(more = ""","awakeUntil":"2026-12-25T10:00:00.000Z","diskFullPercent":92"""))
        server.screen()
        val status = looking(server).state.value.status!!
        assertEquals(ComputerState.RUNNING, status.state)
        assertTrue(status.own && status.showsScreen && status.canRestart && status.canRestore)
        assertEquals(1.6f, status.screenShape)
        assertEquals(92, status.diskFullPercent)
        assertEquals(Awake.Until(Instant.parse("2026-12-25T10:00:00Z")), status.awake)

        server.json(base, status(more = ""","awakeUntil":null"""))
        assertEquals(Awake.Automatic, looking(server).state.value.status?.awake)
        server.json(base, status())
        assertEquals(Awake.Unavailable, looking(server).state.value.status?.awake, "a server that says nothing of it cannot do it")
    }

    @Test
    fun startsAndStops() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status("stopped"))
        val store = looking(server)
        assertNull(store.state.value.screen)
        assertTrue(server.paths("$base/screen").isEmpty())

        server.json("$base/start", status("booting"))
        server.json(base, status("booting"))
        store.start()
        assertEquals(ComputerAction.START, store.state.value.doing)
        runCurrent()
        assertNull(store.state.value.doing)
        assertEquals(ComputerState.STARTING, store.state.value.status?.state)

        server.json(base, status())
        server.screen()
        advanceTimeBy(9_000)
        assertEquals(ComputerState.RUNNING, store.state.value.status?.state)
        assertNotNull(store.state.value.screen)

        server.json("$base/stop", status("stopped"))
        server.json(base, status("stopped"))
        store.stop()
        runCurrent()
        assertEquals(ComputerState.STOPPED, store.state.value.status?.state)
        assertNull(store.state.value.screen)
    }

    @Test
    fun aRefusalIsToldAndTheComputerReadAgain() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status("stopped"))
        server.json("$base/start", """{"code":"BAD_REQUEST","status":400,"message":"Not enough credit"}""", HttpStatusCode.BadRequest)
        val store = looking(server)
        store.start()
        runCurrent()
        assertEquals(ComputerAction.START, store.state.value.failed?.action)
        assertEquals("Not enough credit", store.state.value.failed?.error?.message)
        store.dismissFailed()
        assertNull(store.state.value.failed)
    }

    @Test
    fun controlHasAScreenOfItsOwnAndGoesBackWhenItCloses() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status())
        server.screen()
        val store = looking(server)
        assertEquals("""{"viewOnly":true}""", server.bodies.single { "viewOnly" in it })

        server.json("$base/takeover", """{"leaseId":"l1","expiresAt":"2026-12-25T10:00:00.000Z"}""")
        server.json(base, status().replace(""""controlHolder":"bot"""", """"controlHolder":"user""""))
        server.screen("b", "control")
        store.takeControl()
        runCurrent()
        assertEquals(ControlLease("l1"), store.state.value.lease)
        assertTrue("control" in store.state.value.screen!!.open())
        assertTrue("""{"viewOnly":false,"controlLeaseId":"l1"}""" in server.bodies)

        store.touched()
        server.bodies.clear()
        advanceTimeBy(16_000)
        assertTrue("""{"controlLeaseId":"l1","userInput":true}""" in server.bodies, "the person is still there")

        store.close()
        runCurrent()
        assertNull(store.state.value.lease)
        assertEquals("""{"leaseId":"l1"}""", server.bodies.last())
        val asked = server.requests.size
        advanceTimeBy(300_000)
        assertEquals(asked, server.requests.size, "nothing runs while nobody looks")
    }

    @Test
    fun controlThatComesAfterTheScreenClosedGoesStraightBack() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status())
        server.screen()
        val store = looking(server)
        server.routes["$base/takeover"] = {
            store.close()
            respond("""{"leaseId":"l1","expiresAt":"2026-12-25T10:00:00.000Z"}""", HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        store.takeControl()
        runCurrent()
        assertNull(store.state.value.lease)
        assertNull(store.state.value.doing)
        assertEquals("""{"leaseId":"l1"}""", server.bodies.last())
        assertEquals(1, server.paths("$base/release").size)
    }

    @Test
    fun answersTheBotThatAskedForThePerson() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status(more = "").replace(""""takeoverRequested":false""", """"takeoverRequested":true"""))
        server.screen()
        server.json("$base/takeover", """{"leaseId":"l1","expiresAt":""}""")
        val store = looking(server)
        assertTrue(store.state.value.status!!.needsPerson)
        server.json(base, status().replace(""""controlHolder":"bot"""", """"controlHolder":"user""""))
        store.takeControl()
        runCurrent()
        store.handBack(skipped = false)
        runCurrent()
        assertTrue("""{"leaseId":"l1","reason":"done"}""" in server.bodies)
        assertFalse(store.state.value.controls)
    }

    @Test
    fun controlThatEndedElsewhereEndsHere() = runTest {
        val server = FakeThreadServer(this)
        val held = status().replace(""""controlHolder":"bot"""", """"controlHolder":"user"""")
        server.json(base, held)
        server.screen()
        server.json("$base/takeover", """{"leaseId":"l1","expiresAt":""}""")
        val store = looking(server)
        store.takeControl()
        runCurrent()
        assertTrue(store.state.value.controls)
        server.json(base, status())
        advanceTimeBy(9_000)
        assertFalse(store.state.value.controls)

        server.json(base, held)
        store.takeControl()
        runCurrent()
        server.json("$base/heartbeat", """{"code":"CONFLICT","status":409,"message":"gone"}""", HttpStatusCode.Conflict)
        advanceTimeBy(16_000)
        assertFalse(store.state.value.controls, "the server no longer knows it")
    }

    @Test
    fun takingControlStartsAStoppedComputerFirst() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status("stopped"))
        server.json("$base/start", status("booting"))
        server.json("$base/takeover", """{"leaseId":"l1","expiresAt":""}""")
        val store = looking(server)
        server.json(base, status("booting"))
        store.takeControl()
        advanceTimeBy(5_000)
        assertTrue(server.paths("$base/takeover").isEmpty())
        server.json(base, status().replace(""""controlHolder":"bot"""", """"controlHolder":"user""""))
        server.screen()
        advanceTimeBy(5_000)
        assertTrue(store.state.value.controls)
    }

    @Test
    fun restartAndRestoreNameTheComputerThePersonWasAskedAbout() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status())
        server.screen()
        val store = looking(server)
        server.json("$base/restart", status("booting"))
        store.restart("c1")
        runCurrent()
        assertTrue("""{"expectedComputerId":"c1"}""" in server.bodies)
        server.json("$base/reset", status("stopped"))
        store.restore("c1")
        runCurrent()
        assertEquals(1, server.paths("$base/reset").size)

        server.json(base, status().replace(""""canUpdate":false""", """"canUpdate":true"""))
        advanceTimeBy(9_000)
        store.restore("c1")
        runCurrent()
        assertEquals(1, server.paths("$base/recover").size, "one that can be rebuilt is")
        assertEquals(1, server.paths("$base/reset").size)
    }

    // Erasing

    /** A computer that can be erased, with [saved] files; [more] is added to its status. */
    private fun erasable(state: String = "running", id: String = "c1", saved: Boolean = true, more: String = "") =
        status(state, ""","canErase":true$more""").replace(""""computerId":"c1"""", """"computerId":"$id"""").replace(""""homeRevision":null""", """"homeRevision":${if (saved) "\"r1\"" else "\"empty\""}""")

    private val blocked = ""","repairBlocked":true"""

    private fun FakeThreadServer.refuses(status: HttpStatusCode, code: String) = json("$base/erase", """{"defined":false,"code":"$code","status":${status.value},"message":"No"}""", status)

    /** The connection drops while the server erases, and [then] is how the computer stands from there on. */
    private fun FakeThreadServer.losesTheAnswer(then: String) {
        routes["$base/erase"] = {
            json(base, then)
            throw IllegalStateException("connection lost")
        }
    }

    private fun TestScope.erasing(server: FakeThreadServer, before: String = erasable()): BotComputerStore {
        server.json(base, before)
        server.screen()
        return looking(server).also {
            it.erase("c1")
            assertEquals(ComputerAction.ERASE, it.state.value.doing)
            runCurrent()
        }
    }

    private fun FakeThreadServer.erases() = paths("$base/erase").size

    @Test
    fun anErasedComputerRunsEmpty() = runTest {
        val server = FakeThreadServer(this)
        server.routes["$base/erase"] = {
            server.json(base, erasable(saved = false))
            respond(erasable(saved = false), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        val store = erasing(server)
        assertEquals(1, server.erases())
        with(store.state.value) {
            assertNull(doing)
            assertNull(failed)
            assertTrue(status!!.empty && !halfErased)
            assertNotNull(screen, "the empty computer's screen shows")
        }
    }

    @Test
    fun theRequestNamesTheComputerAndAnotherOneIsNeverErased() = runTest {
        val server = FakeThreadServer(this)
        server.json("$base/erase", erasable(saved = false))
        server.json(base, erasable(id = "c2"))
        server.screen()
        val store = looking(server)
        store.erase("c1")
        runCurrent()
        assertNull(store.state.value.doing)
        assertEquals(0, server.erases(), "the question was about a computer the bot no longer has")
        store.erase("c2")
        runCurrent()
        assertEquals(listOf("""{"expectedComputerId":"c2"}"""), server.bodies.filter { "expectedComputerId" in it })
    }

    @Test
    fun onlyAComputerTheServerLetsThePersonEraseIsErased() = runTest {
        for (more in listOf("", ""","canErase":false""", ""","canErase":true,"runsOnUserMachine":true""", ""","canErase":true,"controlledByOther":true""")) {
            val server = FakeThreadServer(this)
            server.json(base, status(more = more))
            server.screen()
            val store = looking(server)
            assertFalse(store.state.value.status!!.canErase, more)
            store.erase("c1")
            runCurrent()
            assertEquals(0, server.erases(), more)
        }
    }

    @Test
    fun theServerSaysThatTheBotHasAnotherComputerByNow() = runTest {
        val server = FakeThreadServer(this)
        server.routes["$base/erase"] = {
            server.json(base, erasable(id = "c2"))
            respond("""{"code":"CONFLICT","status":409,"message":"The computer changed."}""", HttpStatusCode.Conflict, FakeThreadServer.JSON)
        }
        val store = erasing(server)
        with(store.state.value) {
            assertEquals("c2", status?.computerId)
            assertEquals(ComputerAction.ERASE, failed?.action)
            assertFalse(failed!!.inUse || halfErased)
        }
        advanceTimeBy(60_000)
        assertEquals(1, server.erases())
    }

    @Test
    fun aComputerInUseIsNotErased() = runTest {
        for ((code, after) in listOf("COMPUTER_BUSY" to erasable(more = blocked), "CONFLICT" to erasable(more = ""","controlledByOther":true"""))) {
            val server = FakeThreadServer(this)
            server.routes["$base/erase"] = {
                server.json(base, after)
                respond("""{"code":"$code","status":409,"message":"No"}""", HttpStatusCode.Conflict, FakeThreadServer.JSON)
            }
            val store = erasing(server)
            with(store.state.value) {
                assertNull(doing)
                assertTrue(failed!!.inUse, code)
                assertFalse(halfErased)
                assertNotNull(screen, "it is still there to see")
            }
        }
    }

    /** An answer of [status] and [code], after which the computer stands as [then]. */
    private fun FakeThreadServer.failsLeaving(then: String, status: HttpStatusCode, code: String) {
        routes["$base/erase"] = {
            json(base, then)
            respond("""{"defined":false,"code":"$code","status":${status.value},"message":"No"}""", status, FakeThreadServer.JSON)
        }
    }

    @Test
    fun inUseIsNotSaidOfOneTheServerHadBegunWith() = runTest {
        val erased = FakeThreadServer(this).also { it.failsLeaving(erasable(saved = false), HttpStatusCode.Conflict, "COMPUTER_BUSY") }
        with(erasing(erased).state.value) {
            assertNull(doing)
            assertNull(failed, "its files are gone")
        }

        // What it says only shows later, as nothing tells of the end of an erase.
        for (state in listOf("error", "stopped")) {
            val server = FakeThreadServer(this).also { it.failsLeaving(erasable(more = blocked), HttpStatusCode.Conflict, "COMPUTER_BUSY") }
            val store = erasing(server)
            assertTrue(store.state.value.failed!!.inUse)
            server.json(base, erasable(state, saved = state == "error"))
            advanceTimeBy(9_000)
            assertNull(store.state.value.failed)
            assertEquals(state == "error", store.state.value.halfErased)
            assertEquals(1, server.erases())
        }
    }

    @Test
    fun whatBecameOfAnEarlierComputerIsNotClaimed() = runTest {
        val server = FakeThreadServer(this).also { it.failsLeaving(erasable(id = "c2"), HttpStatusCode.ServiceUnavailable, "SERVICE_UNAVAILABLE") }
        with(erasing(server).state.value) {
            assertEquals("c2", status?.computerId)
            assertNull(doing)
            assertNull(failed)
            assertFalse(halfErased)
        }
    }

    @Test
    fun oneThatFailedWithNothingSavedHasNothingToRestore() {
        val saved = ComputerStatus("a", "c1", state = ComputerState.FAILED)
        assertTrue(saved.canRestore)
        assertFalse(saved.copy(empty = true).canRestore)
    }

    @Test
    fun aRefusalOfAnotherKindSaysThatItWasNotErased() = runTest {
        for (state in listOf("running", "error")) {
            val server = FakeThreadServer(this)
            server.refuses(HttpStatusCode.Forbidden, "FORBIDDEN")
            val store = erasing(server, erasable(state))
            with(store.state.value) {
                assertNull(doing)
                assertEquals(ComputerAction.ERASE, failed?.action)
                assertFalse(failed!!.inUse || halfErased, "one that could not start before is not half erased now")
            }
        }
    }

    @Test
    fun oneThatStopsPartWayIsErasedAgainOnlyWhenAsked() = runTest {
        val server = FakeThreadServer(this)
        server.routes["$base/erase"] = {
            server.json(base, erasable("error"))
            respond("""{"code":"INTERNAL_SERVER_ERROR","status":500,"message":"Internal server error"}""", HttpStatusCode.InternalServerError, FakeThreadServer.JSON)
        }
        val store = erasing(server)
        assertTrue(store.state.value.halfErased)
        assertNull(store.state.value.failed)
        assertNull(store.state.value.doing)
        advanceTimeBy(120_000)
        assertEquals(1, server.erases(), "it is never sent again by itself")
        store.close()
        store.look()
        runCurrent()
        assertTrue(store.state.value.halfErased, "it is still so when the computer is opened again")

        // Refused for now: it stays half erased.
        server.refuses(HttpStatusCode.Forbidden, "SPACE_PAUSED")
        store.erase("c1")
        runCurrent()
        assertTrue(store.state.value.halfErased)

        server.routes["$base/erase"] = {
            server.json(base, erasable(saved = false))
            respond(erasable(saved = false), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        store.erase("c1")
        runCurrent()
        assertFalse(store.state.value.halfErased)
        assertEquals(ComputerState.RUNNING, store.state.value.status?.state)
    }

    @Test
    fun aLostAnswerIsWaitedOutByReadingHowTheComputerStands() = runTest {
        val server = FakeThreadServer(this)
        server.losesTheAnswer(then = erasable(more = blocked))
        val store = erasing(server)
        advanceTimeBy(30_000)
        assertEquals(ComputerAction.ERASE, store.state.value.doing, "the server is still at it")
        server.json(base, erasable("booting", saved = false))
        advanceTimeBy(10_000)
        assertEquals(ComputerAction.ERASE, store.state.value.doing)
        server.json(base, erasable(saved = false))
        advanceTimeBy(5_000)
        with(store.state.value) {
            assertNull(doing)
            assertNull(failed)
            assertFalse(halfErased)
        }
        assertEquals(1, server.erases())
    }

    @Test
    fun aLostAnswerCanTurnOutEachWay() = runTest {
        // Nothing happened. One read is not enough to say so.
        val same = FakeThreadServer(this).also { it.losesTheAnswer(then = erasable()) }
        val asBefore = erasing(same)
        assertEquals(ComputerAction.ERASE, asBefore.state.value.doing)
        advanceTimeBy(4_000)
        assertEquals(ComputerAction.ERASE, asBefore.state.value.failed?.action)
        assertNull(asBefore.state.value.doing)

        val halfway = FakeThreadServer(this).also { it.losesTheAnswer(then = erasable("error")) }
        assertTrue(erasing(halfway).state.value.halfErased)

        val stopped = FakeThreadServer(this).also { it.losesTheAnswer(then = erasable("stopped", saved = false)) }
        with(erasing(stopped).state.value) {
            assertNull(failed, "it is erased, and can be started")
            assertEquals(ComputerState.STOPPED, status?.state)
        }

        // A computer that was never saved looks the same after as before, so only its start tells.
        val unsaved = FakeThreadServer(this).also { it.losesTheAnswer(then = erasable("booting", saved = false)) }
        val store = erasing(unsaved, erasable(saved = false))
        unsaved.json(base, erasable(saved = false))
        advanceTimeBy(4_000)
        assertNull(store.state.value.doing)
        assertNull(store.state.value.failed)

        assertEquals(listOf(1, 1, 1, 1), listOf(same, halfway, stopped, unsaved).map { it.erases() })
    }

    @Test
    fun withoutAWayToReadItNothingIsClaimed() = runTest {
        val server = FakeThreadServer(this)
        server.routes["$base/erase"] = {
            server.routes[base] = { throw IllegalStateException("offline") }
            throw IllegalStateException("offline")
        }
        val store = erasing(server)
        advanceTimeBy(60_000)
        with(store.state.value) {
            assertNull(doing)
            assertNull(failed)
            assertNull(status)
            assertTrue(unreachable)
        }
        server.json(base, erasable("error"))
        store.refresh()
        assertTrue(store.state.value.halfErased, "what it says once it can be read")
        assertEquals(1, server.erases())
    }

    @Test
    fun anEraseGoesOnWhileNobodyLooks() = runTest {
        val server = FakeThreadServer(this)
        server.losesTheAnswer(then = erasable(more = blocked))
        val store = erasing(server)
        store.close()
        store.look()
        runCurrent()
        assertEquals(ComputerAction.ERASE, store.state.value.doing)
        store.erase("c1")
        store.start()
        runCurrent()
        assertEquals(1, server.erases())
        assertEquals(0, server.paths("$base/start").size)
        server.json(base, erasable(saved = false))
        advanceTimeBy(4_000)
        assertNull(store.state.value.doing)
        assertNull(store.state.value.failed)
    }

    @Test
    fun keepsAwakeForTheChosenHours() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status(more = ""","awakeUntil":null"""))
        server.screen()
        val store = looking(server)
        server.json("$base/keep-awake", status(more = ""","awakeUntil":"2026-12-25T10:00:00.000Z""""))
        store.keepAwake(4)
        runCurrent()
        assertTrue("""{"computerId":"c1","hours":4}""" in server.bodies)
    }

    @Test
    fun aScreenThatDropsComesBackAndThenSaysItIsLost() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status())
        server.screen()
        val store = looking(server)
        val first = store.state.value.load
        store.pageSays(first, ScreenPageState.CONNECTED)
        assertEquals(ScreenConnection.SHOWN, store.state.value.connection)
        advanceTimeBy(6_000)
        store.pageSays(first, ScreenPageState.DISCONNECTED)
        assertEquals(ScreenConnection.AGAIN, store.state.value.connection)
        assertNull(store.state.value.screen)
        advanceTimeBy(1_500)
        assertEquals(first + 1, store.state.value.load)
        val check = server.requests.single { it.url.encodedPath.startsWith("/novnc/") }
        assertNull(check.headers["Authorization"], "the check carries nothing of the session")
        store.pageSays(first, ScreenPageState.FAILED)
        assertNotNull(store.state.value.screen, "the old page has no say any more")

        // It never connects again: the page is loaded a few times more, and then the person decides.
        advanceTimeBy(60_000)
        assertEquals(ScreenConnection.LOST, store.state.value.connection)
        val loads = store.state.value.load
        advanceTimeBy(60_000)
        assertEquals(loads, store.state.value.load)
        store.reconnect()
        runCurrent()
        assertEquals(loads + 1, store.state.value.load)
    }

    @Test
    fun aScreenThatCannotBeReachedIsNotTried() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status())
        server.json("$base/screen", """{"url":null}""")
        val store = looking(server)
        assertEquals(ScreenConnection.LOADING, store.state.value.connection)
        advanceTimeBy(16_000)
        assertEquals(ScreenConnection.LOST, store.state.value.connection)
        assertEquals(5, server.paths("$base/screen").size)
    }

    @Test
    fun aPictureIsReadAsItCame() = runTest {
        val server = FakeThreadServer(this)
        server.json("$base/preview", """{"image":"data:image/jpeg;base64,AQID"}""")
        val picture = assertIs<Nadi2Result.Success<ScreenPicture?>>(store(server).picture()).value!!
        assertEquals("jpg", picture.extension)
        assertEquals(listOf<Byte>(1, 2, 3), picture.bytes.toList())
        server.json("$base/preview", """{"image":null}""")
        assertNull(assertIs<Nadi2Result.Success<ScreenPicture?>>(store(server).picture()).value)
    }

    @Test
    fun theDiskWarningGoesAtOnce() = runTest {
        val server = FakeThreadServer(this)
        server.json(base, status(more = ""","diskFullPercent":95"""))
        server.screen()
        val store = looking(server)
        store.dismissDiskWarning()
        assertNull(store.state.value.status?.diskFullPercent)
        runCurrent()
        assertEquals(1, server.paths("$base/disk-warning/dismiss").size)
    }
}
