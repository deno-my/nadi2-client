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
import com.nadi2.client.data.voice.MicrophoneTurn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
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
        for (error in listOf(Nadi2Error.Network("offline"), Nadi2Error.Http(402, "Plan", "SUBSCRIPTION_REQUIRED"), Nadi2Error.Http(503, "Busy"))) {
            val call = CallSession("call-0001", chat, work, voice, ears, { "" }, LiveLine({ Nadi2Result.Failure(error) }, clock), sound, greeting = "Hello.", microphone = microphone, time = clock)
            val job = launch { call.run() }
            runCurrent()
            assertEquals(CallPhase.LISTENING to true, call.state.value.phase to ears.open)
            // The person may have begun to speak, so it does not start over with a greeting.
            assertEquals(emptyList(), voice.played)
            assertEquals(CallNote.DidNotCatch, call.state.value.note)
            call.hangUp()
            runCurrent()
            assertTrue(job.isCompleted)
        }
    }

    @Test
    fun aLineThatClosesBeforeItIsReadyGoesOnTurnByTurn() = runTest {
        begin("""{"type":"closed","error":"Too many calls."}""")
        ears.hear("Repeat this")
        runCurrent()
        assertEquals(listOf("send Repeat this"), work.sent)
        hangUp()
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
