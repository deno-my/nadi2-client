package com.nadi2.client.data.calls

import com.nadi2.client.api.LiveSocket
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.SecretKind
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.calls.CallNote.TurnByTurn.Why
import com.nadi2.client.data.voice.MicrophoneTurn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive

/** A call over a live line, where the server hears and speaks. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveCallTest {
    private val clock = TestTimeSource()
    private val sockets = mutableListOf<FakeSocket>()
    private var door: (Boolean) -> Nadi2Result<LiveSocket> = { returning -> Nadi2Result.Success(FakeSocket(returning).also { sockets += it }) }
    private val work = FakeWork()
    private val ears = FakeEars()
    private val voice = FakeVoice()
    private val microphone = MicrophoneTurn()
    private val chat = MutableStateFlow(ThreadState(loading = false))
    private val played = mutableListOf<String>()
    private val sound = object : CallSound {
        override fun play(sound: LineEvent.Sound) {
            played += "${sound.pcm.size}"
        }

        override fun flush() {
            played += "flush"
        }
    }
    private val call = CallSession("call-0001", chat, work, voice, ears, { "" }, LiveLine({ door(it) }, clock), sound, greeting = "Hello.", microphone = microphone, time = clock)
    private lateinit var job: Job
    private val state get() = call.state.value

    private fun TestScope.begin(vararg messages: String) {
        job = launch { call.run() }
        runCurrent()
        messages.forEach { server(it) }
    }

    private fun TestScope.server(text: String) {
        sockets.last().say(text)
        runCurrent()
    }

    private fun TestScope.hangUp() {
        call.hangUp()
        runCurrent()
        assertTrue(job.isCompleted)
    }

    private fun audioSent() = sockets.last().sent.count { it["type"]?.jsonPrimitive?.content == "audio" }

    @Test
    fun theServerSaysWhatTheCallDoes() = runTest {
        begin()
        assertEquals(CallPhase.CONNECTING to false, state.phase to state.hearing)
        assertNull(state.began)
        server(READY)
        assertEquals(CallPhase.LISTENING to true, state.phase to state.hearing)
        server("""{"type":"phase","phase":"speaking"}""")
        // The person can interrupt.
        assertEquals(CallPhase.SPEAKING to true, state.phase to state.hearing)
        server("""{"type":"audio","payload":"AQI=","seq":1}""")
        server("""{"type":"speech_started","seq":2}""")
        server("""{"type":"caption","speaker":"user","text":"He","seq":3}""")
        server("""{"type":"caption","speaker":"user","text":"Hello","seq":4}""")
        server("""{"type":"transcript","speaker":"user","text":"Hello there.","seq":5}""")
        server("""{"type":"transcript","speaker":"bot","text":"Hi.","seq":6}""")
        assertEquals(listOf("2", "flush"), played)
        assertEquals(listOf(CallLine(true, "Hello there."), CallLine(false, "Hi.")), state.lines)
        clock += 7_500.milliseconds
        hangUp()
        // The server saves and speaks the words of a live call itself.
        assertEquals(listOf("end 7") to emptyList<String>(), work.sent to voice.played)
        assertEquals(7, state.seconds)
        assertEquals("end", sockets.single().sent.last().getValue("type").jsonPrimitive.content)
    }

    @Test
    fun nothingIsSentWhileMutedOrWhileACodeIsAskedFor() = runTest {
        begin()
        call.heard(byteArrayOf(1))
        server(READY)
        call.heard(byteArrayOf(2))
        runCurrent()
        assertEquals(1, audioSent())
        call.mute(true)
        runCurrent()
        call.heard(byteArrayOf(3))
        call.mute(false)
        runCurrent()
        chat.value = ThreadState(
            loading = false, runs = listOf(LiveRun("run-9", waiting = true)),
            messages = listOf(ChatMessage("code", 1, MessageRole.BOT, listOf(MessagePart.Secret(SecretKind.CODE, "Code?")), null, runId = "run-9")),
        )
        runCurrent()
        assertEquals(CallNote.EnterCode to false, state.note to state.hearing)
        call.heard(byteArrayOf(4))
        chat.value = ThreadState(loading = false)
        runCurrent()
        assertNull(state.note)
        call.heard(byteArrayOf(5))
        runCurrent()
        assertEquals(2, audioSent())
        hangUp()
    }

    @Test
    fun aDroppedConnectionIsShownAndWhatIsSaidMeanwhileIsKept() = runTest {
        begin(READY)
        sockets.last().drop()
        runCurrent()
        assertEquals(CallPhase.RECONNECTING to true, state.phase to state.hearing)
        call.heard(byteArrayOf(1))
        runCurrent()
        server("""{"type":"returned","received":0}""")
        assertEquals(CallPhase.LISTENING to 1, state.phase to audioSent())
        hangUp()
    }

    @Test
    fun aLineThatDoesNotOpenGoesOnTurnByTurn() = runTest {
        val reasons = listOf(
            Nadi2Error.Network("offline") to null,
            Nadi2Error.Http(402, "Plan", "SUBSCRIPTION_REQUIRED") to null,
            Nadi2Error.Http(503, "Busy") to null,
            Nadi2Error.Http(429, "", LiveLine.TWO_CALLS) to Why.TWO_CALLS,
            Nadi2Error.Http(503, "", LiveLine.NO_LINE) to Why.NO_LINE,
            Nadi2Error.Http(429, "Slow down", "RATE_LIMITED") to Why.TOO_MANY_REQUESTS,
            Nadi2Error.Http(402, "OpenAI says this account is out of credit.", "VOICE_OUT_OF_CREDIT") to Why.OUT_OF_CREDIT,
        )
        for ((error, why) in reasons) {
            val call = CallSession("call-0001", chat, work, voice, ears, { "" }, LiveLine({ Nadi2Result.Failure(error) }, clock), sound, greeting = "Hello.", microphone = microphone, time = clock)
            val job = launch { call.run() }
            runCurrent()
            assertEquals(CallPhase.LISTENING to true, call.state.value.phase to ears.open)
            // The person may have begun to speak, so it does not start over with a greeting.
            assertEquals(emptyList(), voice.played)
            assertEquals(why?.let { CallNote.TurnByTurn(it) }, call.state.value.note)
            ears.hear("Hello")
            runCurrent()
            assertNull(call.state.value.note)
            call.hangUp()
            runCurrent()
            assertTrue(job.isCompleted)
        }
    }

    @Test
    fun aLineThatClosesBeforeItIsReadyGoesOnTurnByTurn() = runTest {
        begin("""{"type":"closed","error":"Could not start live voice."}""")
        ears.hear("Repeat this")
        runCurrent()
        assertEquals(listOf("send Repeat this"), work.sent)
        // The microphone feeds the line no more.
        call.heard(byteArrayOf(1))
        assertEquals(0, audioSent())
        hangUp()
    }

    private fun said(id: String, text: String, run: String, by: MessageRole = MessageRole.BOT) = ChatMessage(id, 1, by, listOf(MessagePart.Text(text)), null, runId = run, callId = "call-0001")

    @Test
    fun aVoiceThatRunsOutOfCreditInTheMiddleGoesOnTurnByTurnAndSaysNothingTwice() = runTest {
        begin(READY, """{"type":"transcript","speaker":"user","text":"Hello there."}""", """{"type":"transcript","speaker":"bot","text":"Hi."}""")
        chat.value = ThreadState(loading = false, messages = listOf(said("m1", "Hello there.", "run-1", MessageRole.USER), said("m2", "Hi.", "run-1")))
        runCurrent()
        clock += 5_000.milliseconds
        server("""{"type":"closed","error":"OpenAI says this account is out of credit."}""")
        assertEquals(CallNote.TurnByTurn(Why.OUT_OF_CREDIT), state.note)
        assertEquals(CallPhase.LISTENING to true, state.phase to ears.open)
        assertEquals(emptyList<String>() to emptyList<String>(), work.sent to voice.played)
        ears.hear("And now?")
        runCurrent()
        chat.value = chat.value.copy(messages = chat.value.messages + said("m3", "Still here.", "run-1"))
        runCurrent()
        assertEquals(listOf("Still here."), voice.played)
        assertEquals(listOf("Hello there.", "Hi.", "And now?", "Still here."), state.lines.map { it.text })
        hangUp()
        assertEquals(listOf("send And now?", "end 5"), work.sent)
    }

    @Test
    fun lastWordsOfTheLineThatTheChatShowsLaterAreNotSaidAgain() = runTest {
        begin(READY, """{"type":"transcript","speaker":"bot","text":"One moment."}""", """{"type":"closed","error":"You exceeded your current quota."}""")
        chat.value = ThreadState(loading = false, messages = listOf(said("m1", "One moment.", "run-1")))
        runCurrent()
        assertEquals(emptyList(), voice.played)
        assertEquals(1, state.lines.size)
        ears.hear("Well?")
        runCurrent()
        // The same words in an answer are an answer.
        chat.value = chat.value.copy(messages = chat.value.messages + said("m2", "One moment.", "run-1"))
        runCurrent()
        assertEquals(listOf("One moment."), voice.played)
        hangUp()
    }

    /** A device that opens and tells only when the test says so. */
    private class FakeDevice : CallDevice {
        var ear: AudioListener? = null
        val asked = mutableListOf<String>()

        override suspend fun run(listener: AudioListener): AudioEnd {
            ear = listener
            try {
                awaitCancellation()
            } finally {
                ear = null
                asked += "closed"
            }
        }

        override fun mute(muted: Boolean) {
            asked += "mute $muted"
        }

        override fun ring(on: Boolean) {
            asked += "ring $on"
        }
    }

    private val device = FakeDevice()

    private fun TestScope.withDevice(): CallSession {
        val call = CallSession("call-0001", chat, work, voice, ears, { "" }, LiveLine({ door(it) }, clock), sound, device, microphone = microphone, time = clock)
        launch { call.run() }
        runCurrent()
        return call
    }

    private fun TestScope.told(vararg news: AudioNews) {
        news.forEach { device.ear!!.told(it) }
        runCurrent()
    }

    private fun TestScope.pass(time: Duration) {
        clock += time
        advanceTimeBy(time)
        runCurrent()
    }

    @Test
    fun itRingsForAMomentAndIsHeardOnlyOnceTheBotPickedUp() = runTest {
        val call = withDevice()
        assertEquals(listOf("ring true"), device.asked)
        server(READY)
        told(AudioNews.Open)
        pass(CallSession.SHORTEST_RING - 1.milliseconds)
        device.ear!!.heard(byteArrayOf(1))
        assertEquals(CallPhase.CONNECTING to false, call.state.value.phase to call.state.value.hearing)
        assertNull(call.state.value.began)
        pass(1.milliseconds)
        assertEquals(listOf("ring true", "ring false"), device.asked)
        assertEquals(CallPhase.LISTENING to true, call.state.value.phase to call.state.value.hearing)
        device.ear!!.heard(byteArrayOf(2))
        runCurrent()
        assertEquals(1, audioSent())
        assertTrue(sockets.single().sent.any { it["type"]?.jsonPrimitive?.content == "playback_ready" })
        // Siri has the sound for a moment.
        told(AudioNews.Held)
        device.ear!!.heard(byteArrayOf(3))
        assertFalse(call.state.value.hearing)
        told(AudioNews.Open)
        assertTrue(call.state.value.hearing)
        runCurrent()
        assertEquals(1, audioSent())
        call.hangUp()
        runCurrent()
        assertNull(device.ear)
    }

    @Test
    fun theBotsLastWordsAreHeardToTheirEnd() = runTest {
        for (howItEnds in listOf<TestScope.() -> Unit>({ told(AudioNews.Playing(false), AudioNews.Finished) }, { pass(15_000.milliseconds) })) {
            work.sent.clear()
            val call = withDevice()
            told(AudioNews.Open)
            server(READY)
            pass(CallSession.SHORTEST_RING)
            server("""{"type":"audio","payload":"AQI=","seq":1}""")
            // An earlier sound ends only now, and this one goes on.
            told(AudioNews.Finished, AudioNews.Playing(true))
            server("""{"type":"closed","farewell":"Talk soon."}""")
            assertNull(call.state.value.end)
            assertEquals(CallPhase.SPEAKING to false, call.state.value.phase to call.state.value.hearing)
            howItEnds()
            assertEquals(CallEnd.ByBot, call.state.value.end)
            assertNull(device.ear)
            assertEquals(emptyList(), work.sent, "the server ended the call itself")
        }
    }

    @Test
    fun tonesTellThatTheConnectionIsAwayAndBack() = runTest {
        begin(READY)
        sockets.last().drop()
        runCurrent()
        server("""{"type":"returned","received":0}""")
        assertEquals(listOf(CallTones.away, CallTones.back).map { "${it.pcm.size}" }, played)
        for (tone in listOf(CallTones.away, CallTones.back)) {
            val samples = tone.pcm.toList().chunked(2) { (it[0].toInt() and 0xff) or (it[1].toInt() shl 8) }
            assertTrue(samples.max() in 4_000..6_000 && samples.min() in -6_000..-4_000)
            // No step a person would hear as a click.
            assertTrue(samples.zipWithNext { a, b -> kotlin.math.abs(a - b) }.max() < 1_000 && samples.first() == 0)
        }
        assertFalse(CallTones.away.pcm.contentEquals(CallTones.back.pcm))
        hangUp()
    }

    @Test
    fun theTenMinutesCountFromTheWordsTheLineReports() = runTest {
        begin(READY)
        pass(9.minutes)
        // A noise is no word, and what was begun may still become one.
        server("""{"type":"speech_started"}""")
        pass(CallSession.LONGEST_SILENCE - 9.minutes - 1.milliseconds)
        server("""{"type":"speech_started"}""")
        pass(1.milliseconds)
        assertNull(state.end)
        server("""{"type":"caption","speaker":"user","text":"Wait"}""")
        pass(CallSession.LONGEST_SILENCE - 1.milliseconds)
        assertNull(state.end)
        pass(1.milliseconds)
        assertEquals(CallEnd.Silence(10), state.end)
        assertEquals(1, work.sent.count { it.startsWith("end") })
    }

    @Test
    fun aNoiseDoesNotKeepASilentCallOpen() = runTest {
        begin(READY)
        pass(CallSession.LONGEST_SILENCE - 1.milliseconds)
        server("""{"type":"speech_started"}""")
        pass(1.milliseconds)
        assertNull(state.end)
        pass(15_000.milliseconds)
        assertEquals(CallEnd.Silence(10), state.end)
    }

    @Test
    fun theServersReasonsAreKnownByTheirSentences() = runTest {
        val sentences = listOf(
            "Call duration limit reached." to CallEnd.LineClosed(LineReason.TIME_LIMIT),
            "Your voice settings changed during the call. Start a new call to use them." to CallEnd.LineClosed(LineReason.VOICE_CHANGED),
            "Server is restarting." to CallEnd.LineClosed(LineReason.SERVER_RESTARTS),
            "The voice service ended the call." to CallEnd.LineClosed(LineReason.VOICE_ENDED),
            "The call ended while you were disconnected. Anything still being worked on will appear in the chat." to CallEnd.ConnectionLost,
            "Something new." to CallEnd.Failed(Nadi2Error.Unexpected("Something new.")),
        )
        for ((sentence, end) in sentences) {
            val call = CallSession("call-0001", chat, work, voice, ears, { "" }, LiveLine({ door(it) }, clock), sound, microphone = microphone, time = clock)
            launch { call.run() }
            runCurrent()
            server(READY)
            server("""{"type":"closed","error":"$sentence"}""")
            assertEquals(end, call.state.value.end)
        }
        assertEquals(0, ears.opened)
    }

    @Test
    fun aCallThatMayNotStartEnds() = runTest {
        for (error in listOf(Nadi2Error.Unauthorized(), Nadi2Error.Http(403, "Review AI data sharing.", "AI_CONSENT_REQUIRED"), Nadi2Error.Http(404, "No such bot"))) {
            val call = CallSession("call-0001", chat, work, voice, ears, { "" }, LiveLine({ Nadi2Result.Failure(error) }, clock), sound, microphone = microphone, time = clock)
            call.run()
            assertEquals(CallEnd.Failed(error), call.state.value.end)
        }
        assertEquals(emptyList<String>() to 0, work.sent to ears.opened)
        assertNull(microphone.user.value)
    }

    @Test
    fun theLinesEndIsTheCalls() = runTest {
        begin(READY, """{"type":"closed","farewell":"Talk soon."}""")
        assertEquals(CallEnd.ByBot, state.end)
        assertEquals(emptyList(), work.sent)
        val lost = CallSession("call-0001", chat, work, voice, ears, { "" }, LiveLine({ door(it) }, clock), sound, microphone = microphone, time = clock)
        launch { lost.run() }
        runCurrent()
        server("""{"type":"ready","callId":"c","provider":"p"}""")
        sockets.last().drop()
        runCurrent()
        assertEquals(CallEnd.ConnectionLost, lost.state.value.end)
        assertEquals(listOf("end 0"), work.sent)
        val closed = CallSession("call-0001", chat, work, voice, ears, { "" }, LiveLine({ door(it) }, clock), sound, microphone = microphone, time = clock)
        launch { closed.run() }
        runCurrent()
        server(READY)
        server("""{"type":"closed","error":"The call reached its time limit."}""")
        assertEquals("The call reached its time limit.", (closed.state.value.end as CallEnd.Failed).error.message)
        assertEquals(0, ears.opened)
    }

    private companion object {
        const val READY = """{"type":"ready","callId":"c","provider":"p","resume":{"token":"made-up-code","holdMs":30000}}"""
    }
}
