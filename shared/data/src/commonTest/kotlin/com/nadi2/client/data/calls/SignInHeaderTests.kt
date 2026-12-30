package com.nadi2.client.data.calls

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.api.SocketAnswer
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The ticket as the sign-in of a WebSocket, over a real connection inside this device and with the app's
 * own HTTP client: OkHttp on a computer, NSURLSession on an iPhone. Every value is made up.
 */
abstract class SignInHeaderTests {
    protected abstract val threads: CoroutineDispatcher
    protected abstract fun listen(): TestPort
    private val servers = mutableListOf<FakeCallServer>()

    private fun server(answer: (FakeRequest) -> FakeAnswer?) = FakeCallServer(listen(), threads, answer).also { servers += it }

    private fun appOf(server: FakeCallServer) = AppApiTransport(Nadi2Config(server.address), token = { "made-up-session" }, spaceId = { "home" }, clientBuild = "test/1")

    private suspend fun AppApiTransport.dial() = openSocket(LINE, listOf("callId" to "call-0001", "none" to null), "made-up-ticket")

    protected abstract fun block(test: suspend CoroutineScope.() -> Unit)
    protected abstract fun closeThreads()

    private fun overNetwork(test: suspend CoroutineScope.() -> Unit) = block { withTimeout(30.seconds) { test() } }

    @AfterTest
    fun stop() {
        servers.forEach { it.stop() }
        closeThreads()
    }

    @Test
    fun theTicketGoesWithTheUpgrade() = overNetwork {
        val server = server { null }
        val app = appOf(server)
        val socket = assertIs<SocketAnswer.Open>(app.dial()).socket
        val request = server.asked.receive()
        println("The upgrade as the server got it: ${request.method} ${request.path} ${request.query} ${request.headers}")
        assertEquals("Bearer made-up-ticket", request.headers["authorization"])
        assertEquals("websocket", request.headers["upgrade"]?.lowercase())
        assertEquals(LINE to mapOf("callId" to "call-0001"), request.path to request.query)
        assertEquals("test/1", request.headers["x-nadi2-client-build"])
        // Only the ticket signs in, and the server refuses an origin that is not its own.
        assertTrue(request.headers.values.none { "made-up-session" in it })
        assertNull(request.headers[AppApiTransport.SPACE_HEADER])
        assertNull(request.headers["origin"])

        val line = server.lines.receive()
        assertTrue(socket.send("one") && socket.send("two"))
        assertEquals(listOf("one", "two"), listOf(line.got.receive(), line.got.receive()))
        line.say("three")
        assertEquals("three", socket.receive())
        socket.send("last")
        socket.close(4_000)
        assertEquals("last", line.got.receive())
        assertTrue(line.got.receiveCatching().isClosed)
        assertEquals(4_000, line.closedWith)
        app.close()
    }

    @Test
    fun aConnectionThatIsCutOrClosedEnds() = overNetwork {
        val server = server { null }
        val app = appOf(server)
        val cut = assertIs<SocketAnswer.Open>(app.dial()).socket
        server.lines.receive().run {
            say("before")
            assertEquals("before", cut.receive())
            cut()
        }
        assertNull(cut.receive())
        cut.close(4_000)
        app.close()
    }

    @Test
    fun aTicketThatIsNotTakenOpensNothing() = overNetwork {
        val server = server { FakeAnswer(401, "") }
        val app = appOf(server)
        assertEquals(SocketAnswer.Refused, app.dial())
        app.close()
    }

    @Test
    fun aLineTheServerDoesNotGiveIsNotTakenForALostNetwork() = overNetwork {
        val server = server { FakeAnswer(if (it.path == LINE) 429 else 200, if (it.path == LINE) "" else """{"ticket":"made-up-ticket"}""") }
        val app = appOf(server)
        val declined = assertIs<SocketAnswer.Declined>(app.dial())
        // An iPhone does not say with which status.
        assertTrue(declined.status == 429 || declined.status == null, "${declined.status}")
        val refused = assertIs<LineEnd.Refused>(LiveLine(CallApi(app).door("bot", "home", CALL)).run())
        assertEquals(if (declined.status == 429) LiveLine.TWO_CALLS else LiveLine.NO_LINE, assertIs<Nadi2Error.Http>(refused.error).code)
        app.close()
    }

    @Test
    fun aRedirectDoesNotGetTheTicket() = overNetwork {
        val elsewhere = server { null }
        val server = server { FakeAnswer(302, "", mapOf("Location" to elsewhere.address + LINE)) }
        val app = appOf(server)
        assertTrue(app.dial() !is SocketAnswer.Open)
        assertTrue(elsewhere.asked.tryReceive().isFailure)
        app.close()
    }

    @Test
    fun aServerThatIsNotThereIsNotReached() = overNetwork {
        val server = server { null }
        val app = appOf(server)
        server.stop()
        assertEquals(SocketAnswer.Unreached, app.dial())
        app.close()
    }

    /** Gives out tickets that work once, as the server does. */
    private fun callServer(): FakeCallServer {
        val tickets = mutableListOf<String>()
        var last = 0
        return server { request ->
            if (request.path == "/api/app/calls/ticket") {
                val ticket = "made-up-ticket-${++last}"
                tickets += ticket
                FakeAnswer(200, """{"ticket":"$ticket","expiresAt":"2026-12-30T00:01:00.000Z"}""")
            } else {
                if (tickets.remove(request.headers["authorization"]?.removePrefix("Bearer "))) null else FakeAnswer(401, "")
            }
        }
    }

    private suspend fun FakeLine.hears(): JsonObject = Nadi2Json.parseToJsonElement(got.receive()) as JsonObject

    /** Skips what says only that the app is there. */
    private suspend fun FakeLine.hearsOf(type: String): JsonObject {
        while (true) hears().let { if (it["type"]?.jsonPrimitive?.content == type) return it }
    }

    @Test
    fun aCutCallComesBackWithANewTicketAndTheCode() = overNetwork {
        val server = callServer()
        val app = appOf(server)
        val line = LiveLine(CallApi(app).door("bot", "home", CALL))
        val end = async { line.run() }
        val first = server.lines.receive()
        first.say(READY)
        assertIs<LineEvent.Ready>(line.events.receive())
        line.say(byteArrayOf(1, 2))
        assertEquals("1", first.hearsOf("audio").getValue("seq").jsonPrimitive.content)
        first.say("""{"type":"audio","payload":"AQI=","seq":4}""")
        assertIs<LineEvent.Sound>(line.events.receive())
        first.cut()
        assertIs<LineEvent.Away>(line.events.receive())
        val second = server.lines.receive()
        assertEquals("""{"type":"return","token":"made-up-code","received":4}""", second.hears().toString())
        assertEquals("audio", second.hears().getValue("type").jsonPrimitive.content)
        second.say("""{"type":"returned","received":1}""")
        assertIs<LineEvent.Back>(line.events.receive())
        line.hangUp()
        second.hearsOf("end")
        assertEquals(LineEnd.HungUp, end.await())

        assertEquals(listOf("made-up-ticket-1" to "offer", "made-up-ticket-2" to "return"), listOf(first, second).map { it.request.headers["authorization"]?.removePrefix("Bearer ") to it.request.query["resume"] })
        assertTrue(listOf(first, second).all { it.request.query["callId"] == CALL && it.request.query["spaceId"] == "home" })
        app.close()
    }

    @Test
    fun aServerThatStartedAnewDoesNotKnowTheCall() = overNetwork {
        val server = callServer()
        val app = appOf(server)
        val line = LiveLine(CallApi(app).door("bot", "home", CALL))
        val end = async { line.run() }
        server.lines.receive().run {
            say(READY)
            assertIs<LineEvent.Ready>(line.events.receive())
            cut()
        }
        server.lines.receive().run {
            hearsOf("return")
            say("""{"type":"closed","error":"This call has ended."}""")
        }
        assertEquals(LineEnd.Closed("This call has ended.", null), end.await())
        app.close()
    }

    private companion object {
        const val CALL = "call-0001"
        const val READY = """{"type":"ready","callId":"call-0001","provider":"p","resume":{"token":"made-up-code","holdMs":30000}}"""
        const val LINE = "/api/voice/live"
    }
}
