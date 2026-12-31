package com.nadi2.client.data.calls

import com.nadi2.client.api.LiveSocket
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/** The line's side of a connection. The test is the server. */
class FakeSocket(val returning: Boolean) : LiveSocket {
    val sent = mutableListOf<JsonObject>()
    var closedWith: Int? = null
    private val coming = Channel<String>(Channel.UNLIMITED)

    /** The network takes nothing until this is complete. */
    var stuck: CompletableDeferred<Unit>? = null

    override suspend fun send(text: String): Boolean {
        stuck?.await()
        if (closedWith != null) return false
        sent += Nadi2Json.parseToJsonElement(text) as JsonObject
        return true
    }

    override suspend fun receive(): String? = coming.receiveCatching().getOrNull()

    override suspend fun close(code: Int) {
        if (closedWith == null) closedWith = code
        coming.close()
    }

    fun say(text: String) {
        coming.trySend(text)
    }

    fun drop() {
        coming.close()
    }
}

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalEncodingApi::class)
class LiveLineTest {
    private val sockets = mutableListOf<FakeSocket>()
    private val events = mutableListOf<String>()
    private val clock = TestTimeSource()

    /** What a try to connect gets; null never answers. */
    private var doors: (returning: Boolean) -> Nadi2Result<LiveSocket>? = { returning -> Nadi2Result.Success(FakeSocket(returning).also { sockets += it }) }
    private var tries = 0
    private val line = LiveLine(
        { returning ->
            tries++
            doors(returning) ?: awaitCancellation()
        },
        clock,
    )

    private fun TestScope.begin(): Deferred<LineEnd> {
        backgroundScope.launchEvents()
        val run = async { line.run() }
        runCurrent()
        return run
    }

    private fun kotlinx.coroutines.CoroutineScope.launchEvents() = async {
        for (event in line.events) {
            events += when (event) {
                is LineEvent.Sound -> "sound ${event.pcm.decodeToString()} ${event.pause}"
                is LineEvent.Words -> "${if (event.byPerson) "person" else "bot"} ${event.text} ${event.finished}"
                is LineEvent.Phase -> event.phase.name
                is LineEvent.Other -> event.type
                else -> event.toString()
            }
        }
    }

    private fun TestScope.server(text: String) {
        sockets.last().say(text)
        runCurrent()
    }

    private fun TestScope.dropConnection() {
        sockets.last().drop()
        runCurrent()
    }

    private fun TestScope.say(vararg words: String) {
        words.forEach { line.say(it.encodeToByteArray()) }
        runCurrent()
    }

    /** Lets [time] pass, with the server saying it is there twice a second when [alive]. */
    private fun TestScope.pass(time: Duration, alive: Boolean = false) {
        repeat((time / STEP).toInt()) { step ->
            clock += STEP
            advanceTimeBy(STEP)
            runCurrent()
            if (alive && step % 2 == 1) server(ALIVE)
        }
    }

    private fun FakeSocket.said(): List<String> = sent.map { message ->
        fun of(name: String) = message[name]?.jsonPrimitive?.content
        listOfNotNull(of("type"), of("token"), of("seq"), of("payload")?.let { Base64.decode(it).decodeToString() }, of("received")).joinToString(" ")
    }

    private fun audio(words: String, seq: Int) = """{"type":"audio","payload":"${Base64.encode(words.encodeToByteArray())}","seq":$seq}"""

    private fun TestScope.ready(): Deferred<LineEnd> = begin().also {
        server(READY)
        assertEquals(listOf("Ready"), events)
        events.clear()
    }

    private suspend fun Deferred<LineEnd>.andHangUp() {
        line.hangUp()
        assertEquals(LineEnd.HungUp, await())
    }

    @Test
    fun theCallIsTakenBackWhereItBrokeOff() = runTest {
        val run = ready()
        server(audio("bot", 7))
        say("a", "b", "c")
        server("""{"type":"alive","received":2}""")
        dropConnection()
        assertEquals(listOf("sound bot 0s", "Away"), events)
        assertEquals(listOf(false, true), sockets.map { it.returning })
        // What the server did not get goes again, and only then what is said now.
        say("d")
        assertEquals(listOf("return $CODE 7", "audio 3 c", "alive 7", "audio 4 d"), sockets[1].said())
        server("""{"type":"returned","received":3}""")
        assertEquals("Back", events.last())
        dropConnection()
        assertEquals(listOf("return $CODE 7", "audio 4 d", "alive 7"), sockets[2].said())
        server("""{"type":"returned","received":4}""")
        run.andHangUp()
    }

    @Test
    fun whatIsSaidWithoutAConnectionIsKept() = runTest {
        val run = ready()
        doors = { null }
        dropConnection()
        say("a", "b")
        doors = { Nadi2Result.Success(FakeSocket(it).also { sockets += it }) }
        pass(4.seconds)
        assertEquals(listOf("return $CODE 0", "audio 1 a", "audio 2 b", "alive 0"), sockets.last().said())
        server("""{"type":"returned","received":2}""")
        run.andHangUp()
    }

    /** The seconds that went over the line, each of which begins with its own number, in the order of their numbers. */
    private fun FakeSocket.seconds() = sent.filter { it["type"]?.jsonPrimitive?.content == "audio" }.map { it.getValue("seq").jsonPrimitive.content.toInt() to Base64.decode(it.getValue("payload").jsonPrimitive.content)[0].toInt() }

    private fun TestScope.saySeconds(numbers: IntRange) {
        for (number in numbers) line.say(ByteArray(LiveLine.SAMPLE_RATE * 2).also { it[0] = number.toByte() })
        runCurrent()
    }

    @Test
    fun aNetworkTooSlowForSpeechLeavesOutTheOldest() = runTest {
        val run = ready()
        // The library takes all it is given, and the server confirms nothing.
        saySeconds(1..40)
        assertEquals((1..5).map { it to it }, sockets.single().seconds(), "no more goes to the library than the server can confirm soon")
        server("""{"type":"alive","received":5}""")
        assertEquals((1..5).map { it to it } + (6..10).map { it to it + 25 }, sockets.single().seconds(), "the last ten seconds, with numbers that go on")
        server("""{"type":"alive","received":8}""")
        assertEquals((11..13).map { it to it + 25 }, sockets.single().seconds().drop(10))
        run.andHangUp()
    }

    @Test
    fun allThatWasSaidWhileTheConnectionWasAwayIsSentAfterIt() = runTest {
        val run = ready()
        doors = { null }
        dropConnection()
        saySeconds(1..29)
        doors = { Nadi2Result.Success(FakeSocket(it).also { sockets += it }) }
        pass(4.seconds)
        // After its first `alive` on the new connection the server leaves out what comes much faster than speech.
        assertEquals(listOf("return", *Array(29) { "audio" }, "alive"), sockets.last().sent.map { it.getValue("type").jsonPrimitive.content })
        server("""{"type":"returned","received":0}""")
        saySeconds(30..32)
        for (received in 5..30 step 5) server("""{"type":"alive","received":$received}""")
        assertEquals((1..32).map { it to it }, sockets.last().seconds())
        run.andHangUp()
    }

    @Test
    fun soundThatComesAgainOrLateIsPlayedOnce() = runTest {
        val run = ready()
        server(audio("one", 1))
        server(audio("two", 2))
        dropConnection()
        val old = sockets.first()
        server("""{"type":"returned","received":0}""")
        server(audio("two", 2))
        // Number 3 never comes, which is no reason to wait for it.
        server(audio("four", 4))
        server(audio("three", 3))
        old.say(audio("old", 9))
        runCurrent()
        assertEquals(listOf("sound one 0s", "sound two 0s", "Away", "Back", "sound four 0s"), events)
        run.andHangUp()
    }

    @Test
    fun aSilentConnectionIsLeftAfterTwoSecondsAndASlowOneIsNot() = runTest {
        val run = ready()
        repeat(5) {
            pass(1_750.milliseconds)
            server(ALIVE)
        }
        assertEquals(emptyList(), events)
        pass(2_250.milliseconds)
        assertEquals(listOf("Away"), events)
        // Any other code would end the call when the close gets through after all.
        assertEquals(LiveLine.CONNECTION_LOST, sockets.first().closedWith)
        run.andHangUp()
    }

    @Test
    fun aDeviceThatStoodStillDoesNotBlameTheConnection() = runTest {
        val run = ready()
        pass(1.seconds, alive = true)
        clock += 20.seconds
        pass(250.milliseconds)
        server(ALIVE)
        pass(1.seconds, alive = true)
        assertEquals(emptyList(), events)
        run.andHangUp()
    }

    @Test
    fun itTriesUntilTheServerStopsWaiting() = runTest {
        val run = ready()
        doors = { null }
        dropConnection()
        pass(29.seconds)
        assertEquals(listOf("Away"), events)
        assertTrue(tries > 7, "$tries tries")
        pass(1_500.milliseconds)
        assertEquals(LineEnd.Lost, run.await())
        val before = tries
        pass(10.seconds)
        assertEquals(before, tries)
    }

    @Test
    fun aNetworkThatAnswersNoIsNotAskedAllTheTime() = runTest {
        val run = ready()
        doors = { Nadi2Result.Failure(Nadi2Error.Network("offline")) }
        dropConnection()
        pass(31.seconds)
        assertEquals(LineEnd.Lost, run.await())
        assertTrue(tries in 10..20, "$tries tries")
    }

    @Test
    fun aConnectionThatOpensAndSaysNothingIsTriedAgain() = runTest {
        val run = ready()
        dropConnection()
        pass(4_250.milliseconds)
        assertEquals(3, sockets.size)
        assertEquals(LiveLine.CONNECTION_LOST, sockets[1].closedWith)
        server("""{"type":"returned","received":0}""")
        assertEquals(listOf("Away", "Back"), events)
        run.andHangUp()
    }

    @Test
    fun aServerThatStartedAnewEndsTheCall() = runTest {
        val run = ready()
        dropConnection()
        server("""{"type":"closed","error":"This call has ended."}""")
        assertEquals(LineEnd.Closed("This call has ended.", null), run.await())
        val sent = sockets.last().sent.size
        line.playable()
        pass(5.seconds)
        assertEquals(sent to 2, sockets.last().sent.size to tries)
        assertEquals(listOf("Away"), events)
    }

    @Test
    fun theBotsGoodbyeComesWithTheEnd() = runTest {
        val run = ready()
        server("""{"type":"closed","farewell":"Talk soon."}""")
        assertEquals(LineEnd.Closed(null, "Talk soon."), run.await())
        assertEquals(LiveLine.CALL_OVER, sockets.single().closedWith)
    }

    @Test
    fun aTicketThatIsNotTakenOnTheWayBackIsReplaced() = runTest {
        val run = ready()
        val open = doors
        doors = { Nadi2Result.Failure(Nadi2Error.Http(401, "no", LiveLine.TICKET_REFUSED)) }
        dropConnection()
        doors = open
        pass(500.milliseconds)
        server("""{"type":"returned","received":0}""")
        assertEquals(listOf("Away", "Back"), events)
        run.andHangUp()
    }

    @Test
    fun aPersonWhoMayNotCallAnyMoreIsNotTakenBack() = runTest {
        for (error in listOf(Nadi2Error.Unauthorized(), Nadi2Error.Http(402, "Plan", "SUBSCRIPTION_REQUIRED"), Nadi2Error.Http(403, "Ask first", "AI_CONSENT_REQUIRED"))) {
            val sockets = mutableListOf<FakeSocket>()
            val line = LiveLine({ if (it) Nadi2Result.Failure(error) else Nadi2Result.Success(FakeSocket(it).also { new -> sockets += new }) }, clock)
            val run = async { line.run() }
            runCurrent()
            sockets.single().say(READY)
            runCurrent()
            sockets.single().drop()
            assertEquals(LineEnd.Refused(error), run.await())
        }
    }

    @Test
    fun aCallThatDoesNotStartSaysWhy() = runTest {
        val error = Nadi2Error.Http(402, "Plan", "SUBSCRIPTION_REQUIRED")
        assertEquals(LineEnd.Refused(error), LiveLine({ Nadi2Result.Failure(error) }, clock).run())
        val cut = FakeSocket(false).apply { drop() }
        assertIs<LineEnd.Refused>(LiveLine({ Nadi2Result.Success(cut) }, clock).run())
        val refused = FakeSocket(false).apply { say("""{"type":"closed","error":"Calls are busy."}""") }
        assertEquals(LineEnd.Closed("Calls are busy.", null), LiveLine({ Nadi2Result.Success(refused) }, clock).run())
        doors = { null }
        val run = begin()
        pass(20.seconds)
        assertIs<LineEnd.Refused>(run.await())
        assertEquals(1, tries)
    }

    @Test
    fun aServerThatCannotHoldTheCallEndsItWithTheConnection() = runTest {
        val run = begin()
        say("early")
        server("""{"type":"ready","callId":"c","provider":"p"}""")
        say("a")
        pass(10.seconds)
        assertEquals(listOf("audio a"), sockets.single().said())
        // Nothing says what arrived, so sound behind a stuck network is left out and not piled up.
        val stuck = CompletableDeferred<Unit>()
        sockets.single().stuck = stuck
        line.say(ByteArray(900_000))
        say("b")
        stuck.complete(Unit)
        runCurrent()
        say("c")
        assertEquals(3, sockets.single().sent.size)
        assertEquals("audio c", sockets.single().said().last())
        dropConnection()
        assertEquals(LineEnd.Lost, run.await())
        assertEquals(1, tries)
    }

    @Test
    fun theServerHearsThatSoundCanBePlayedAlsoAfterAReturn() = runTest {
        val run = ready()
        dropConnection()
        line.playable()
        server("""{"type":"returned","received":0}""")
        assertEquals("playback_ready", sockets.last().said().last())
        run.andHangUp()
    }

    @Test
    fun theAppSaysTwiceASecondThatItIsThere() = runTest {
        val run = ready()
        server(audio("bot", 5))
        pass(2.seconds, alive = true)
        assertEquals(List(4) { "alive 5" }, sockets.single().said())
        line.gap(300.milliseconds, 120.milliseconds)
        runCurrent()
        assertEquals("""{"type":"gap","ms":300,"lateMs":120}""", sockets.single().sent.last().toString())
        run.andHangUp()
    }

    @Test
    fun hangingUpSaysSoBeforeItCloses() = runTest {
        val run = ready()
        say("bye")
        run.andHangUp()
        assertEquals(listOf("audio 1 bye", "end"), sockets.single().said())
        assertEquals(LiveLine.CALL_OVER, sockets.single().closedWith)
        assertTrue(line.events.receiveCatching().isClosed)
    }

    @Test
    fun aLineThatIsCancelledClosesItsConnection() = runTest {
        val run = ready()
        run.cancelAndJoin()
        assertEquals(LiveLine.CALL_OVER, sockets.single().closedWith)
    }

    @Test
    fun whatComesOverTheLineIsTold() = runTest {
        val run = ready()
        listOf(
            """{"type":"audio","payload":"${Base64.encode("hi".encodeToByteArray())}","pauseMs":5000}""",
            """{"type":"speech_started"}""", """{"type":"caption","speaker":"user","text":"He"}""", """{"type":"transcript","speaker":"bot","text":"Hello."}""",
            """{"type":"phase","phase":"thinking"}""", """{"type":"phase","phase":"new one"}""", """{"type":"highlight","label":"Save"}""",
            """{"type":"audio","payload":"%%%"}""", "not json", "[]", "{}",
        ).forEach { server(it) }
        assertEquals(listOf("sound hi 1s", "Interrupted", "person He false", "bot Hello. true", "THINKING", "highlight"), events)
        run.andHangUp()
    }

    @Test
    fun nothingSecretIsInAnyText() = runTest {
        val run = ready()
        val words = LineEvent.Words(true, "my secret", true)
        val texts = listOf(line, words, LineTicket("made-up-ticket"), LineEvent.Other("x", JsonObject(mapOf("token" to JsonPrimitive(CODE))))).map { it.toString() }
        for (text in texts) for (secret in listOf(CODE, "my secret", "made-up-ticket")) assertFalse(secret in text, text)
        assertNull(events.firstOrNull { CODE in it })
        run.andHangUp()
    }

    private companion object {
        val STEP = 250.milliseconds
        const val CODE = "made-up-code"
        const val READY = """{"type":"ready","callId":"c","provider":"p","resume":{"token":"made-up-code","holdMs":30000}}"""
        const val ALIVE = """{"type":"alive","received":0}"""
    }
}
