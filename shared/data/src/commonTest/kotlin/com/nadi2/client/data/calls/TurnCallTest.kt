package com.nadi2.client.data.calls

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.thread.AudioClip
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.RunFailure
import com.nadi2.client.data.thread.SecretKind
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.VoiceApi
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertContentEquals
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The microphone and the speaker, which hear and play only what the test says. */
private class FakeAudio : CallAudio {
    var listener: AudioListener? = null
    val asked = mutableListOf<String>()
    var opens = true
    val end = CompletableDeferred<AudioEnd>()

    /** The microphone is open, as far as the device knows. */
    val isOpen: Boolean get() = listener != null

    override suspend fun allowed() = true

    override suspend fun run(listener: AudioListener): AudioEnd {
        this.listener = listener
        if (opens) listener.told(AudioNews.Open)
        try {
            return end.await()
        } finally {
            this.listener = null
        }
    }

    override fun close() {
        end.complete(AudioEnd.CLOSED)
    }

    override fun play(sound: LineEvent.Sound) = Unit

    override fun play(clip: AudioClip) {
        asked += "play ${clip.bytes.decodeToString()}"
    }

    override fun flush() {
        asked += "flush"
    }

    override fun mute(muted: Boolean) {
        asked += "mute $muted"
    }

    override fun speed(speed: Float) {
        asked += "speed $speed"
    }

    override fun ring(on: Boolean) = Unit
}

/** A whole call that goes turn by turn: made-up speech, the call's rules and a fake server. */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalEncodingApi::class)
class TurnCallTest {
    private val clock = TestTimeSource()
    private val made = MadeUpSound()
    private val audio = FakeAudio()
    private val speed = MutableStateFlow(1f)
    private val microphone = MicrophoneTurn()
    private val chat = MutableStateFlow(ThreadState(loading = false))

    /** Each request, as its path and what was sent with it. */
    private val sent = mutableListOf<Pair<String, JsonObject>>()

    /** What the next recordings say, in order. */
    private val words = ArrayDeque<String>()
    private val broken = ArrayDeque<HttpStatusCode>()
    private var hold: CompletableDeferred<Unit>? = null
    private var consent: AiConsent? = null
    private lateinit var call: CallSession
    private lateinit var job: Job

    private val state get() = call.state.value
    private val paths get() = sent.map { it.first }
    private val texts get() = sent.filter { it.first == "/thread/send" }.map { it.second.text("text") }

    private fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.contentOrNull

    private fun TestScope.transport() = AppApiTransport(
        Nadi2Config("https://example.test"), token = { "t" },
        engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                val path = request.url.encodedPath.removePrefix("/api/app")
                val body = Json.parseToJsonElement((request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
                sent += path to body
                hold.also { hold = null }?.await()
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                val problem = if (path == "/voice/transcribe") broken.removeFirstOrNull() else null
                if (problem != null) return@addHandler respond("""{"message":"No."}""", problem, json)
                when (path) {
                    "/voice/transcribe" -> respond("""{"text":"${words.removeFirst()}"}""", HttpStatusCode.OK, json)
                    "/voice/prepare" -> respond("""{"ready":true,"utterances":["${body.text("text")}"]}""", HttpStatusCode.OK, json)
                    "/voice/speak" -> respond(body.text("text")!!.encodeToByteArray(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "audio/mpeg"))
                    "/thread/send" -> respond("""{"ok":true,"taskId":"t","runId":"run-${texts.size}","seq":3}""", HttpStatusCode.OK, json)
                    "/ai-consent" -> respond("""{"scope":"s","version":"v","recipients":[{"key":"v1","name":"Example Voice","use":"voice","allowed":false}]}""", HttpStatusCode.OK, json)
                    else -> respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
            }
        },
        before = { method, path, body -> consent?.check(this, "home", method, path, body) },
    )

    private fun TestScope.begin(greeting: String = "") {
        val transport = transport()
        val turns = TurnCall(audio, VoiceApi(transport), ChatApi(transport), "bot", CALL, speed, { "ms" }, work = EmptyCoroutineContext)
        val work = ChatCallWork(Nadi2AppApi(transport), CallApi(transport), "bot", CALL) { "chat-1" }
        call = CallSession(CALL, chat, work, turns, turns, { "You have no credits left." }, device = turns, greeting = greeting, microphone = microphone, time = clock)
        job = launch { call.run() }
        runCurrent()
    }

    private fun TestScope.pass(time: Duration) {
        clock += time
        advanceTimeBy(time)
        runCurrent()
    }

    /** The microphone gives [sound], as fast as it is spoken. */
    private fun TestScope.hear(sound: FloatArray) {
        val pcm = sound.pcm()
        for (from in pcm.indices step PART) {
            audio.listener?.heard(pcm.copyOfRange(from, minOf(from + PART, pcm.size)))
            pass(40.milliseconds)
        }
    }

    /** The person says [text] and is silent for long enough. */
    private fun TestScope.say(text: String) {
        words += text
        hear(made.words(1.0) + made.silence(1.4))
    }

    private fun TestScope.show(change: (ThreadState) -> ThreadState) {
        chat.update(change)
        runCurrent()
    }

    private fun message(id: String, run: String?, vararg parts: MessagePart) =
        ChatMessage(id = id, seq = 1, role = MessageRole.BOT, parts = parts.toList(), createdAt = null, runId = run)

    private fun TestScope.writes(text: String, run: String = "run-1") = show { it.copy(runs = listOf(LiveRun(run, text = text, shown = text.isNotEmpty()))) }

    private fun TestScope.replies(text: String, run: String = "run-1") =
        show { it.copy(messages = it.messages + message("m-$run-${it.messages.size}", run, MessagePart.Text(text)), runs = emptyList()) }

    private fun TestScope.asks(vararg parts: MessagePart, run: String = "run-9") =
        show { it.copy(messages = it.messages + message("ask", run, *parts), runs = listOf(LiveRun(run, waiting = true))) }

    private fun TestScope.told(vararg news: AudioNews) {
        news.forEach { audio.listener?.told(it) }
        runCurrent()
    }

    private fun TestScope.played() = told(AudioNews.Playing(true), AudioNews.Playing(false), AudioNews.Finished)

    /** It hung up, and all of it is closed and given back. */
    private fun TestScope.finish() {
        call.hangUp()
        runCurrent()
        assertOver()
        assertEquals(CallEnd.HungUp, state.end)
    }

    private fun assertOver() {
        assertFalse(audio.isOpen, "the microphone is closed")
        assertNull(microphone.user.value)
        assertFalse(state.hearing)
        assertTrue(job.isCompleted)
    }

    @Test
    fun aTurnIsHeardWrittenDownSentAndAnsweredSentenceBySentence() = runTest {
        begin()
        assertEquals(CallPhase.LISTENING to true, state.phase to state.hearing)
        words += "Apa jadual saya?"
        hear(made.silence(2.0) + made.words(1.5) + made.silence(1.1))
        assertEquals(emptyList(), sent, "a pause is not the end")
        hear(made.silence(0.3))
        val (path, body) = sent.first()
        assertEquals("/voice/transcribe", path)
        assertEquals(listOf("audio/wav", "ms", CALL), listOf("mimeType", "language", "callId").map { body.text(it) })
        val wav = Base64.decode(body.text("audioBase64")!!)
        assertContentEquals("RIFF".encodeToByteArray(), wav.copyOf(4))
        // What was said, with a little around it, and neither the silence before it nor all of that after it.
        assertEquals(2.1, (wav.size - 44) / 32_000.0, 0.2)
        assertEquals(listOf<String?>("Apa jadual saya?"), texts)
        assertTrue(sent.last().second.text("clientNonce")!!.startsWith("call:$CALL:"))
        assertEquals(CallPhase.THINKING to false, state.phase to state.hearing)
        writes("Dua mesyuarat. Yang per")
        assertEquals(CallPhase.SPEAKING to listOf("play Dua mesyuarat."), state.phase to audio.asked.filter { it.startsWith("play") })
        assertEquals(CALL, sent.last { it.first == "/voice/speak" }.second.text("callId"))
        replies("Dua mesyuarat. Yang pertama pukul sembilan.")
        // The next sentence is fetched while this one plays.
        assertEquals(2, paths.count { it == "/voice/speak" })
        assertEquals(1, audio.asked.count { it.startsWith("play") })
        played()
        assertEquals("play Yang pertama pukul sembilan.", audio.asked.last())
        played()
        pass(CallSession.ECHO_WAIT)
        assertEquals(CallPhase.LISTENING to true, state.phase to state.hearing)
        say("Terima kasih.")
        assertEquals(listOf<String?>("Apa jadual saya?", "Terima kasih."), texts)
        finish()
        assertEquals("/calls/end", paths.last())
    }

    @Test
    fun nothingIsHeardWhileTheBotSpeaks() = runTest {
        begin(greeting = "Hello.")
        assertEquals(CallPhase.SPEAKING to false, state.phase to state.hearing)
        hear(made.words(3.0) + made.silence(2.0))
        assertFalse("/voice/transcribe" in paths)
        played()
        // What still sounds in the room is not heard either.
        hear(made.words(0.5))
        pass(CallSession.ECHO_WAIT)
        hear(made.silence(3.0))
        assertFalse("/voice/transcribe" in paths)
        say("hello")
        assertEquals(listOf<String?>("hello"), texts)
        finish()
    }

    @Test
    fun silenceAndNoiseAreNotSent() = runTest {
        begin()
        hear(made.silence(3.0) + made.cough(-15.0) + made.silence(3.0) + made.click(-10.0) + made.silence(3.0))
        assertNull(state.note)
        hear(made.silence(2.0))
        assertNull(state.note)
        hear(made.silence(10.0))
        assertEquals(CallNote.DidNotCatch to true, state.note to state.hearing)
        assertEquals(emptyList(), sent)
        say("I am here")
        assertNull(state.note)
        finish()
    }

    @Test
    fun wordsThatCannotBeMadeOutAreToldTheSecondTime() = runTest {
        begin()
        say("")
        assertNull(state.note)
        say("")
        assertEquals(CallNote.DidNotCatch to true, state.note to state.hearing)
        assertFalse("/thread/send" in paths)
        finish()
    }

    @Test
    fun threeFailedTurnsEndTheCall() = runTest {
        begin()
        broken += List(3) { HttpStatusCode.BadGateway }
        repeat(2) {
            hear(made.words(1.0) + made.silence(1.4))
            assertIs<CallNote.Problem>(state.note)
            assertEquals(CallPhase.LISTENING to null, state.phase to state.end)
        }
        hear(made.words(1.0) + made.silence(1.4))
        assertIs<CallEnd.Failed>(state.end)
        assertOver()
        assertEquals("/calls/end", paths.last())
    }

    @Test
    fun aSpokenYesAllowsNothing() = runTest {
        begin()
        asks(MessagePart.Ask("Send the email?", approval = true))
        assertEquals(CallNote.ApproveOnScreen, state.note)
        say("yes")
        assertTrue(paths.none { it.startsWith("/thread") }, "$paths")
        assertEquals(CallNote.ApproveOnScreen, state.note)
        // Allowed on the screen, the bot goes on and its answer is said.
        writes("", run = "run-9")
        assertNull(state.note)
        finish()
    }

    @Test
    fun aCodeSaidAloudIsHeardByNobody() = runTest {
        begin()
        // They have begun to say it already.
        hear(made.words(1.0))
        asks(MessagePart.Secret(SecretKind.CODE, "Code?"))
        assertEquals(CallNote.EnterCode to false, state.note to state.hearing)
        hear(made.words(2.0) + made.silence(2.0))
        assertEquals(emptyList(), sent)
        show { it.copy(runs = emptyList()) }
        assertTrue(state.hearing)
        hear(made.silence(3.0))
        assertEquals(emptyList(), sent, "nothing is left of it")
        finish()
    }

    @Test
    fun aBotAtWorkForLongCanBeSpokenTo() = runTest {
        begin()
        say("book a flight")
        writes("")
        hear(made.words(2.0) + made.silence(2.0))
        assertEquals(CallPhase.THINKING to 1, state.phase to paths.count { it == "/voice/transcribe" })
        pass(CallSession.LONG_WORK)
        assertEquals(CallPhase.THINKING to true, state.phase to state.hearing)
        // Silence is no reason to say that nothing was caught.
        hear(made.silence(25.0))
        assertNull(state.note)
        say("on Friday")
        assertEquals("on Friday", sent.last { it.first == "/calls/follow-up" }.second.text("text"))
        assertEquals(CallPhase.THINKING to false, state.phase to state.hearing)
        replies("Booked for Friday.")
        assertEquals("play Booked for Friday.", audio.asked.last())
        assertFalse(state.hearing)
        finish()
    }

    @Test
    fun anAnswerRefusedForLackOfCreditIsToldAndTheCallStaysOn() = runTest {
        begin()
        say("hello")
        show { it.copy(failures = listOf(RunFailure("run-1", null, "402 private diagnostic"))) }
        assertIs<CallNote.NoAnswer>(state.note)
        assertEquals("play You have no credits left.", audio.asked.last())
        played()
        pass(CallSession.ECHO_WAIT)
        assertEquals(CallPhase.LISTENING to true, state.phase to state.hearing)
        assertNull(state.end)
        say("and now?")
        assertEquals(2, texts.size)
        finish()
    }

    @Test
    fun mutingDropsWhatWasBeingSaid() = runTest {
        begin()
        hear(made.words(1.0))
        call.mute(true)
        runCurrent()
        assertEquals("mute true", audio.asked.last())
        hear(made.words(1.0) + made.silence(2.0))
        call.mute(false)
        runCurrent()
        assertEquals("mute false", audio.asked.last())
        hear(made.silence(3.0))
        assertEquals(emptyList(), sent)
        say("hello")
        assertEquals(listOf<String?>("hello"), texts)
        finish()
    }

    @Test
    fun theSpeedCanChangeInTheMiddle() = runTest {
        speed.value = 1.5f
        begin(greeting = "Hello.")
        speed.value = 2f
        runCurrent()
        assertEquals(listOf("speed 1.5", "speed 2.0"), audio.asked.filter { it.startsWith("speed") })
        finish()
        speed.value = 1f
        runCurrent()
        assertFalse("speed 1.0" in audio.asked)
    }

    @Test
    fun aGoodbyeIsAnsweredToItsLastWord() = runTest {
        begin()
        say("That's all, bye.")
        replies("Talk soon.")
        told(AudioNews.Playing(true))
        assertNull(state.end)
        assertTrue(audio.isOpen)
        told(AudioNews.Playing(false), AudioNews.Finished)
        assertEquals(CallEnd.HungUp, state.end)
        assertOver()
        assertFalse("flush" in audio.asked)
        assertEquals("/calls/end", paths.last())
    }

    @Test
    fun hangingUpClosesEverythingAtAnyMoment() {
        val moments = mapOf<String, TurnCallTest.(TestScope) -> Unit>(
            "while it opens" to { },
            "in the middle of a sentence" to { it.hear(made.words(1.0)) },
            "while it is written down" to {
                hold = CompletableDeferred()
                it.say("hello")
                assertEquals(listOf("/voice/transcribe"), paths)
            },
            "while the bot thinks" to { it.say("hello") },
            "while the voice is fetched" to {
                it.say("hello")
                hold = CompletableDeferred()
                it.replies("Hi.")
                assertEquals("/voice/prepare", paths.last())
            },
            "while the bot speaks" to {
                it.say("hello")
                it.replies("Hi.")
                it.told(AudioNews.Playing(true))
            },
            "right after its last word" to {
                it.say("hello")
                it.replies("Hi.")
                it.played()
            },
        )
        for ((name, moment) in moments) runTest {
            // Each call is one of its own.
            with(TurnCallTest()) {
                audio.opens = name != "while it opens"
                begin()
                moment(this@runTest)
                val before = sent.size
                finish()
                val began = name != "while it opens"
                assertEquals(if (began) listOf("/calls/end") else emptyList(), paths.drop(before), name)
                assertEquals(name == "while the bot speaks", "flush" in audio.asked, name)
                pass(30.seconds)
                assertEquals(before + if (began) 1 else 0, sent.size, name)
            }
        }
    }

    // The device

    @Test
    fun nobodyIsToldToSpeakBeforeTheyCanBeHeard() = runTest {
        audio.opens = false
        begin(greeting = "Hello.")
        assertEquals(Triple(CallPhase.CONNECTING, false, null), Triple(state.phase, state.hearing, state.began))
        assertEquals(emptyList(), sent)
        told(AudioNews.Open)
        assertEquals(CallPhase.SPEAKING, state.phase)
        assertEquals("play Hello.", audio.asked.last())
        finish()
    }

    @Test
    fun aPhoneCallInBetweenDropsTheHalfSentenceAndTheCallGoesOn() = runTest {
        begin()
        hear(made.words(1.0))
        told(AudioNews.Held)
        assertFalse(state.hearing)
        told(AudioNews.Open)
        assertTrue(state.hearing)
        hear(made.silence(3.0))
        assertEquals(emptyList(), sent)
        say("hello again")
        assertEquals(listOf<String?>("hello again"), texts)
        finish()
    }

    @Test
    fun theBotGoesOnAfterAnInterruption() = runTest {
        begin(greeting = "Hello.")
        // The headphones are taken off: it stops and says the rest from the loudspeaker.
        told(AudioNews.Playing(true), AudioNews.Playing(false))
        assertEquals(CallPhase.SPEAKING, state.phase)
        told(AudioNews.Playing(true), AudioNews.Playing(false), AudioNews.Finished)
        pass(CallSession.ECHO_WAIT)
        assertEquals(CallPhase.LISTENING, state.phase)
        finish()
    }

    @Test
    fun soundThatStopsWorkingEndsTheCall() = runTest {
        for (end in listOf(AudioEnd.INTERRUPTED, AudioEnd.MICROPHONE_REFUSED)) with(TurnCallTest()) {
            // Refused, it never opened.
            audio.opens = end == AudioEnd.INTERRUPTED
            begin()
            audio.end.complete(end)
            runCurrent()
            assertEquals(CallEnd.SoundLost(end), state.end)
            assertOver()
            assertEquals(if (audio.opens) listOf("/calls/end") else emptyList(), paths)
        }
    }

    @Test
    fun aCallThatIsCancelledClosesTheMicrophone() = runTest {
        begin()
        hear(made.words(1.0))
        job.cancelAndJoin()
        assertOver()
        assertEquals(emptyList(), sent)
    }

    @Test
    fun aClipThatCannotBePlayedLeavesTheCallOpen() = runTest {
        begin()
        say("hello")
        replies("Hi.")
        told(AudioNews.Unplayable)
        assertEquals(CallNote.Problem(Nadi2Error.Unexpected(AppMessages.VOICE_CANNOT_PLAY)), state.note)
        pass(CallSession.ECHO_WAIT)
        assertEquals(CallPhase.LISTENING to true, state.phase to state.hearing)
        finish()
    }

    @Test
    fun theEndOfAnEarlierClipIsNotTheEndOfThisOne() = runTest {
        begin(greeting = "Hello.")
        told(AudioNews.Playing(false), AudioNews.Finished)
        assertEquals(CallPhase.SPEAKING, state.phase)
        pass(CallSession.ECHO_WAIT * 2)
        assertFalse(state.hearing)
        played()
        pass(CallSession.ECHO_WAIT)
        assertTrue(state.hearing)
        finish()
    }

    @Test
    fun withoutAYesNoRecordingLeavesTheDevice() = runTest {
        val asks = AiConsent().also { consent = it }
        asks.shown(true)
        begin()
        hear(made.words(1.0) + made.silence(1.4))
        assertEquals("Example Voice", asks.questions.value.single().recipient.name)
        asks.questions.value.single().answer(false)
        runCurrent()
        assertEquals(listOf("/ai-consent"), paths)
        assertEquals(true to false, state.muted to state.hearing)
        assertEquals("mute true", audio.asked.last())
        finish()
    }

    private companion object {
        const val CALL = "call-0001"

        /** The bytes of 40 ms. */
        const val PART = 1_920
    }
}
