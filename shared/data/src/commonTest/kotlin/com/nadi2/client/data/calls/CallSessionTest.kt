package com.nadi2.client.data.calls

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.RunFailure
import com.nadi2.client.data.thread.SecretKind
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.data.voice.VoiceRecording
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private val NOT_ALLOWED = Nadi2Error.Http(403, "Review AI data sharing.", "AI_CONSENT_REQUIRED")
private val OFFLINE = Nadi2Error.Network("offline")

/** What the call sends, as lines such as `send hello`. An answer waits when the test holds it. */
class FakeWork : CallWork {
    val sent = mutableListOf<String>()
    var run = "run-1"
    var error: Nadi2Error? = null
    var hold: CompletableDeferred<Unit>? = null

    private suspend fun <T> answer(line: String, value: T): Nadi2Result<T> {
        sent += line
        val error = error.also { error = null }
        val run = value
        hold.also { hold = null }?.await()
        return if (error == null) Nadi2Result.Success(run) else Nadi2Result.Failure(error)
    }

    override suspend fun send(text: String) = answer("send $text", run)
    override suspend fun answer(runId: String, messageId: String, text: String) = answer("answer $runId $messageId $text", Unit)
    override suspend fun followUp(text: String) = answer("add $text", Unit)
    override suspend fun end(seconds: Int) = answer("end $seconds", Unit)
}

/** Hears what the test says. The recording holds the words themselves. */
class FakeEars : CallEars {
    private var turn: CompletableDeferred<Nadi2Result<VoiceRecording?>>? = null
    var opened = 0
    val open: Boolean get() = turn != null

    /** Holds the words of the next recording back. */
    var slow: CompletableDeferred<Nadi2Result<String>>? = null
    val broken = ArrayDeque<Nadi2Error>()

    private var began = {}

    /** The person starts to speak. */
    fun speaks() = began()

    override suspend fun listen(began: () -> Unit): Nadi2Result<VoiceRecording?> {
        this.began = began
        opened++
        broken.removeFirstOrNull()?.let { return Nadi2Result.Failure(it) }
        val now = CompletableDeferred<Nadi2Result<VoiceRecording?>>().also { turn = it }
        try {
            return now.await()
        } finally {
            if (turn === now) turn = null
        }
    }

    override suspend fun words(recording: VoiceRecording): Nadi2Result<String> =
        slow.also { slow = null }?.await() ?: Nadi2Result.Success(recording.bytes.decodeToString())

    /** [words] is null for a turn without a sound. */
    fun hear(words: String?) {
        turn?.complete(Nadi2Result.Success(words?.let { VoiceRecording(it.encodeToByteArray(), "audio/wav") }))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CallSessionTest {
    private val clock = TestTimeSource()
    private val work = FakeWork()
    private val ears = FakeEars()
    private val voice = FakeVoice()
    private val microphone = MicrophoneTurn()
    private val chat = MutableStateFlow(ThreadState(loading = false))
    private lateinit var call: CallSession
    private lateinit var job: Job

    private val state get() = call.state.value
    private val spoken get() = voice.played

    private fun session(greeting: String = "", ears: CallEars? = this.ears, id: String = CALL) =
        CallSession(id, chat, work, voice, ears, { "You have no credits left." }, greeting = greeting, microphone = microphone, time = clock)

    private fun TestScope.begin(call: CallSession = session()) {
        this@CallSessionTest.call = call
        job = launch { call.run() }
        runCurrent()
    }

    private fun TestScope.pass(time: Duration) {
        clock += time
        advanceTimeBy(time)
        runCurrent()
    }

    private fun TestScope.say(words: String?) {
        ears.hear(words)
        runCurrent()
    }

    private fun TestScope.show(change: (ThreadState) -> ThreadState) {
        chat.update(change)
        runCurrent()
    }

    private fun message(id: String, run: String?, vararg parts: MessagePart, role: MessageRole = MessageRole.BOT, callId: String? = null) =
        ChatMessage(id = id, seq = 1, role = role, parts = parts.toList(), createdAt = null, runId = run, callId = callId)

    private fun TestScope.works(run: String = "run-1") = show { it.copy(runs = it.runs.filter { r -> r.runId != run } + LiveRun(run)) }

    private fun TestScope.writes(text: String, run: String = "run-1", shown: Boolean = true) =
        show { it.copy(runs = it.runs.filter { r -> r.runId != run } + LiveRun(run, text = text, shown = shown)) }

    /** The bot's message is saved and its reply ends. */
    private fun TestScope.replies(id: String, text: String, run: String = "run-1") =
        show { it.copy(messages = it.messages + message(id, run, MessagePart.Text(text)), runs = it.runs.filter { r -> r.runId != run }) }

    private fun TestScope.asks(id: String, vararg parts: MessagePart, run: String = "run-1") =
        show { it.copy(messages = it.messages + message(id, run, *parts), runs = it.runs.filter { r -> r.runId != run } + LiveRun(run, waiting = true)) }

    private fun TestScope.botHangsUp(farewell: String, id: String = CALL) =
        show { it.copy(messages = it.messages + message("end", "run-1", MessagePart.VoiceCall(id, "A call", null, farewell))) }

    /** The clip that plays ends. */
    private fun TestScope.played(error: Nadi2Error? = null) {
        voice.ends(error)
        runCurrent()
    }

    private fun TestScope.playedAndQuiet() {
        played()
        pass(CallSession.ECHO_WAIT)
    }

    private fun TestScope.finish() {
        call.hangUp()
        runCurrent()
        assertTrue(job.isCompleted)
        assertNull(microphone.user.value)
    }

    // Turns

    @Test
    fun aTurnIsSentAnsweredAndThenTheCallListensAgain() = runTest {
        begin()
        assertEquals(CallPhase.LISTENING to true, state.phase to state.hearing)
        assertEquals(MicrophoneUser.CALL, microphone.user.value)
        say("status please")
        assertEquals(listOf("send status please"), work.sent)
        assertEquals(CallPhase.THINKING to false, state.phase to state.hearing)
        works()
        replies("m1", "It is green.")
        assertEquals(CallPhase.SPEAKING to listOf("It is green."), state.phase to spoken)
        assertFalse(ears.open)
        assertEquals(listOf(CallLine(true, "status please"), CallLine(false, "It is green.")), state.lines)
        played()
        pass(CallSession.ECHO_WAIT - 1.milliseconds)
        assertEquals(CallPhase.SPEAKING to false, state.phase to ears.open)
        pass(1.milliseconds)
        assertEquals(CallPhase.LISTENING to true, state.phase to ears.open)
        assertEquals(1, spoken.size)
        finish()
    }

    @Test
    fun theGreetingComesBeforeTheFirstTurn() = runTest {
        begin(session(greeting = "Hello, Ada here."))
        assertEquals(listOf("Hello, Ada here.") to 0, spoken to ears.opened)
        call.mute(true)
        call.mute(false)
        runCurrent()
        assertEquals(0, ears.opened)
        playedAndQuiet()
        assertTrue(ears.open)
        finish()
    }

    @Test
    fun theMicrophoneWaitsForTheChatAsItIsNow() = runTest {
        chat.value = ThreadState(messages = listOf(message("old", "run-0", MessagePart.Text("Old news."))))
        begin()
        assertEquals(0, ears.opened)
        // The device shows what it keeps while the server is not reached.
        show { it.copy(loading = false, unreachable = true) }
        assertEquals(0, ears.opened)
        show { it.copy(unreachable = false, messages = it.messages + message("newer", "run-0", MessagePart.Text("Also before the call."))) }
        assertTrue(ears.open)
        assertEquals(emptyList(), spoken)
        finish()
    }

    @Test
    fun aQuestionIsAnsweredAndItsReplyIsSaid() = runTest {
        begin()
        asks("ask", MessagePart.Text("The build is green."), MessagePart.Ask("Ship it?"))
        assertEquals(listOf("The build is green.\nShip it?"), spoken)
        playedAndQuiet()
        work.hold = CompletableDeferred()
        val held = work.hold!!
        say("yes, but only tomorrow")
        assertEquals(listOf("answer run-1 ask yes, but only tomorrow"), work.sent)
        replies("other", "Something else", run = "run-2")
        replies("m1", "Shipped.")
        // Before the server has said that it took the answer.
        assertEquals("Shipped.", spoken.last())
        assertEquals(2, spoken.size)
        held.complete(Unit)
        runCurrent()
        finish()
    }

    @Test
    fun anAnsweredBotIsWaitedFor() = runTest {
        begin()
        asks("ask", MessagePart.Ask("Ship it?"))
        // Without a text beside it the question is on its card only.
        assertEquals(emptyList(), spoken)
        say("yes")
        // The chat still shows the question for a moment.
        assertEquals(CallPhase.THINKING, state.phase)
        works()
        assertEquals(CallPhase.THINKING, state.phase)
        replies("m1", "Shipped.")
        assertEquals(CallPhase.SPEAKING, state.phase)
        finish()
    }

    @Test
    fun wordsForABotAtWorkAreAnAddition() = runTest {
        begin()
        works("run-0")
        say("also check the tests")
        assertEquals(listOf("add also check the tests"), work.sent)
        // The server can take them up in a reply of their own.
        show { it.copy(runTriggers = mapOf("run-5" to "follow_up")) }
        replies("m1", "Tests pass.", run = "run-5")
        replies("typed", "A list.", run = "run-9")
        assertEquals(listOf("Tests pass."), spoken)
        finish()
    }

    @Test
    fun aPermissionIsLeftToTheScreen() = runTest {
        begin()
        asks("ask", MessagePart.Ask("Send the email?", approval = true))
        say("yes")
        assertEquals(emptyList(), work.sent)
        assertEquals(CallNote.ApproveOnScreen to CallPhase.LISTENING, state.note to state.phase)
        assertTrue(ears.open)
        finish()
    }

    @Test
    fun aPermissionIsShownForAsLongAsItWaits() = runTest {
        begin()
        // Nobody has to speak first.
        asks("ask", MessagePart.Ask("Send the email?", approval = true))
        assertEquals(CallNote.ApproveOnScreen to true, state.note to state.hearing)
        say(null)
        say(null)
        assertEquals(CallNote.ApproveOnScreen, state.note)
        asks("code", MessagePart.Secret(SecretKind.CODE, "Code?"), run = "run-2")
        assertEquals(CallNote.EnterCode, state.note)
        show { it.copy(runs = it.runs.filter { r -> r.runId != "run-2" }) }
        assertEquals(CallNote.ApproveOnScreen, state.note)
        works()
        assertNull(state.note)
        finish()
    }

    @Test
    fun theStateHasWhatTheClockNeeds() = runTest {
        begin()
        pass(42.seconds)
        assertEquals(42.seconds to 0, state.began?.elapsedNow() to state.seconds)
        finish()
        pass(9.seconds)
        // The clock of a call that is over stands still.
        assertEquals(42, state.seconds)
    }

    @Test
    fun nothingIsHeardWhileACodeIsAskedFor() = runTest {
        begin()
        works("run-0")
        assertTrue(ears.open)
        // Of any reply, not only the call's own.
        show { it.copy(messages = listOf(message("code", "run-2", MessagePart.Secret(SecretKind.CODE, "Code?"))), runs = it.runs + LiveRun("run-2", waiting = true)) }
        assertEquals(CallNote.EnterCode to false, state.note to state.hearing)
        assertFalse(ears.open)
        call.mute(true)
        call.mute(false)
        runCurrent()
        assertFalse(ears.open)
        show { it.copy(runs = emptyList(), messages = emptyList()) }
        assertTrue(ears.open)
        assertNull(state.note)
        assertEquals(emptyList(), work.sent)
        finish()
    }

    @Test
    fun aCodeThatWaitsBeforeTheCallKeepsTheMicrophoneShut() = runTest {
        chat.value = ThreadState(loading = false, messages = listOf(message("code", "run-1", MessagePart.Secret(SecretKind.PASSWORD, "Password?"))), runs = listOf(LiveRun("run-1", waiting = true)))
        begin()
        assertEquals(CallNote.EnterCode to 0, state.note to ears.opened)
        finish()
    }

    @Test
    fun wordsThatAreUnderstoodAfterACodeIsAskedForGoNowhere() = runTest {
        begin()
        val words = CompletableDeferred<Nadi2Result<String>>().also { ears.slow = it }
        say("one two three")
        asks("code", MessagePart.Secret(SecretKind.CODE, "Code?"))
        words.complete(Nadi2Result.Success("one two three"))
        runCurrent()
        assertEquals(emptyList<String>() to emptyList<CallLine>(), work.sent to state.lines.filter { it.mine })
        finish()
    }

    @Test
    fun onlyRepliesToTheCallAreSaidAndEachOnce() = runTest {
        begin()
        say("status please")
        replies("typed", "Here is that list.", run = "run-typed")
        assertEquals(emptyList<String>() to CallPhase.THINKING, spoken to state.phase)
        replies("m1", "It is green.")
        show { it.copy(messages = it.messages.map { m -> if (m.id == "m1") m.copy(parts = listOf(MessagePart.Text("It is green!"))) else m }) }
        playedAndQuiet()
        assertEquals(listOf("It is green."), spoken)
        finish()
    }

    @Test
    fun aReplyWithoutWordsEndsTheTurn() = runTest {
        begin()
        say("clean the build folder")
        works()
        show { it.copy(messages = listOf(message("m1", "run-1")), runs = emptyList()) }
        pass(CallSession.ECHO_WAIT)
        assertEquals(emptyList<String>() to CallPhase.LISTENING, spoken to state.phase)
        finish()
    }

    @Test
    fun aReplyThatFailsIsToldOnceAndNeverInTheServersWords() = runTest {
        begin()
        val receipt = CompletableDeferred<Unit>().also { work.hold = it }
        say("hello")
        show { it.copy(failures = listOf(RunFailure("run-1", null, "402 private diagnostic"))) }
        assertEquals(emptyList(), spoken)
        receipt.complete(Unit)
        runCurrent()
        assertEquals(listOf("You have no credits left."), spoken)
        assertIs<CallNote.NoAnswer>(state.note)
        show { it.copy(live = true) }
        playedAndQuiet()
        assertEquals(1 to CallPhase.LISTENING, spoken.size to state.phase)
        finish()
    }

    @Test
    fun theBotsVoiceInTheMicrophoneIsNotATurn() = runTest {
        begin()
        say("how is the deploy going")
        replies("m1", "The deploy is green and the tests pass.")
        playedAndQuiet()
        say("the deploy is green and the tests pass")
        assertEquals(1, work.sent.size)
        assertEquals(2, state.lines.size)
        assertTrue(ears.open)
        finish()
    }

    @Test
    fun aTurnThatWasNotCaughtIsSaidSoTheSecondTime() = runTest {
        begin()
        say(null)
        assertNull(state.note)
        say(" ")
        assertEquals(CallNote.DidNotCatch, state.note)
        say(null)
        assertEquals(CallNote.DidNotCatch to true, state.note to ears.open)
        say("status please")
        assertNull(state.note)
        replies("m1", "It is green.")
        playedAndQuiet()
        say(null)
        assertNull(state.note)
        finish()
    }

    // Problems

    @Test
    fun aFailedTurnIsShownAndTheThirdInARowEndsTheCall() = runTest {
        begin()
        ears.broken += listOf(OFFLINE)
        say(null)
        assertEquals(CallNote.Problem(OFFLINE) to true, state.note to ears.open)
        work.error = OFFLINE
        say("hello")
        assertEquals(CallPhase.LISTENING to null, state.phase to state.end)
        work.error = OFFLINE
        say("hello")
        assertEquals(CallEnd.Failed(OFFLINE), state.end)
        runCurrent()
        assertTrue(job.isCompleted)
    }

    @Test
    fun aTurnThatWorksStartsTheCountAnew() = runTest {
        begin()
        repeat(4) { turn ->
            work.error = OFFLINE
            say("hello")
            say("hello")
            replies("m$turn", "Yes?")
            playedAndQuiet()
        }
        assertNull(state.end)
        finish()
    }

    @Test
    fun aVoiceThatFailsLeavesTheCallOpen() = runTest {
        begin()
        say("status please")
        replies("m1", "It is green.")
        played(OFFLINE)
        pass(CallSession.ECHO_WAIT)
        assertEquals(CallPhase.LISTENING to false, state.phase to state.muted)
        assertTrue(ears.open)
        finish()
    }

    @Test
    fun aRefusedSessionOrAChatThatMovedEndsTheCall() = runTest {
        for (error in listOf(Nadi2Error.Unauthorized(), Nadi2Error.Http(409, "This chat changed.", "CHAT_MOVED"))) {
            work.sent.clear()
            begin()
            work.error = error
            say("hello")
            assertEquals(CallEnd.Failed(error), state.end)
            assertTrue(job.isCompleted)
            assertFalse(ears.open)
            assertEquals(error is Nadi2Error.Http, work.sent.any { it.startsWith("end") })
        }
        begin()
        show { it.copy(error = Nadi2Error.Http(403, "No access")) }
        assertIs<CallEnd.Failed>(state.end)
    }

    @Test
    fun aCallWithoutEarsSaysSo() = runTest {
        begin(session(ears = null))
        assertEquals(CallNote.CannotHear to false, state.note to state.hearing)
        finish()
    }

    // Sharing that the person did not allow

    @Test
    fun aRefusedServiceMutesTheCallUntilThePersonUnmutes() = runTest {
        begin()
        work.error = NOT_ALLOWED
        say("goodbye")
        assertEquals(Triple(CallPhase.LISTENING, true, CallNote.Problem(NOT_ALLOWED)), Triple(state.phase, state.muted, state.note))
        assertEquals(1, ears.opened)
        // It was not sent, so nothing answers it and the call does not hang up.
        pass(CallSession.GOODBYE_WAIT * 2)
        assertNull(state.end)
        call.mute(false)
        runCurrent()
        assertEquals(false to true, state.muted to ears.open)
        assertNull(state.end)
        finish()
    }

    @Test
    fun aRefusedVoiceSaysNothingMoreUntilThePersonUnmutes() = runTest {
        begin()
        say("status please")
        replies("m1", "It is green.")
        played(NOT_ALLOWED)
        assertEquals(true to CallPhase.LISTENING, state.muted to state.phase.also { pass(CallSession.ECHO_WAIT) }.let { state.phase })
        replies("m2", "And the tests pass.")
        assertEquals(1, spoken.size)
        assertFalse(ears.open)
        finish()
    }

    @Test
    fun aRefusedRecordingIsNotTriedAgainByItself() = runTest {
        ears.broken += NOT_ALLOWED
        begin()
        pass(20.seconds)
        assertEquals(true to 1, state.muted to ears.opened)
        call.mute(false)
        runCurrent()
        assertTrue(ears.open)
        finish()
    }

    @Test
    fun aMutedCallDoesNotListenButGoesOn() = runTest {
        begin()
        call.mute(true)
        runCurrent()
        assertEquals(Triple(true, false, false), Triple(state.muted, state.hearing, ears.open))
        replies("m1", "The build is done.")
        assertEquals(listOf("The build is done."), spoken)
        playedAndQuiet()
        assertFalse(ears.open)
        finish()
    }

    // Quiet after speech

    @Test
    fun wordsThatComeWhileTheBotSpeaksWaitForItsEnd() = runTest {
        begin()
        val words = CompletableDeferred<Nadi2Result<String>>().also { ears.slow = it }
        say("sim")
        replies("m1", "The tests are green.", run = "run-0")
        words.complete(Nadi2Result.Success("sim"))
        runCurrent()
        played()
        pass(CallSession.ECHO_WAIT - 1.milliseconds)
        assertEquals(emptyList(), work.sent)
        pass(1.milliseconds)
        assertEquals(listOf("send sim"), work.sent)
        finish()
    }

    @Test
    fun aSecondReplyStartsTheQuietAnew() = runTest {
        begin()
        say("hello")
        works()
        show { it.copy(messages = listOf(message("m1", "run-1", MessagePart.Text("First part.")))) }
        played()
        pass(200.milliseconds)
        replies("m2", "Second part.")
        pass(CallSession.ECHO_WAIT)
        assertEquals(CallPhase.SPEAKING to false, state.phase to ears.open)
        played()
        pass(200.milliseconds)
        finish()
        pass(CallSession.ECHO_WAIT)
        assertEquals(1, ears.opened)
    }

    // A reply said while it is written

    @Test
    fun sentencesAreSaidAsTheyAreWritten() = runTest {
        begin()
        say("book the flight")
        writes("Booked for Friday. The ho")
        assertEquals(CallPhase.SPEAKING to listOf("Booked for Friday."), state.phase to spoken)
        played()
        pass(CallSession.ECHO_WAIT * 2)
        // More comes, so the person is not listened to between two sentences.
        assertEquals(CallPhase.THINKING to 1, state.phase to ears.opened)
        writes("Booked for Friday. The hotel is close. Any")
        assertEquals(CallPhase.SPEAKING, state.phase)
        replies("m1", "Booked for Friday. The hotel is close. Anything else?")
        assertEquals("Booked for Friday. The hotel is close. Anything else?", state.lines.last().text)
        played()
        assertEquals(CallPhase.SPEAKING, state.phase)
        playedAndQuiet()
        assertEquals(listOf("Booked for Friday.", "The hotel is close.", "Anything else?"), spoken)
        assertEquals(CallPhase.LISTENING, state.phase)
        finish()
    }

    @Test
    fun textThatCanStillChangeWaitsForTheWholeReply() = runTest {
        begin()
        say("book the flight")
        writes("Booked for Friday. The ho", shown = false)
        assertEquals(emptyList(), spoken)
        replies("m1", "Booked for Friday. The hotel is close.")
        assertEquals(listOf("Booked for Friday. The hotel is close."), spoken)
        finish()
    }

    @Test
    fun aReplyThatAddsNothingOrIsCancelledEndsTheTurn() = runTest {
        begin()
        for ((run, ending) in listOf<Pair<String, TestScope.() -> Unit>>(
            "run-1" to { replies("m1", "Booked for Friday.") },
            "run-2" to { show { it.copy(runs = emptyList(), runTriggers = mapOf("run-2" to "user")) } },
        )) {
            work.run = run
            say("book the flight")
            writes("Booked for Friday. Bye", run)
            played()
            assertEquals(CallPhase.THINKING, state.phase)
            ending()
            pass(CallSession.ECHO_WAIT - 1.milliseconds)
            assertFalse(ears.open)
            pass(1.milliseconds)
            assertTrue(ears.open)
        }
        finish()
    }

    @Test
    fun aReplyWhoseVoiceFailedIsSaidWholeAtItsEnd() = runTest {
        begin()
        say("book the flight")
        writes("Booked for Friday. The ho")
        played(OFFLINE)
        writes("Booked for Friday. The hotel is close. Any")
        assertEquals(1, spoken.size)
        replies("m1", "Booked for Friday. The hotel is close. Anything else?")
        assertEquals(listOf("Booked for Friday.", "Booked for Friday. The hotel is close. Anything else?"), spoken)
        finish()
    }

    // The end

    @Test
    fun aGoodbyeIsAnsweredAndThenTheCallEnds() = runTest {
        begin()
        pass(7_500.milliseconds)
        say("that's all, bye")
        assertEquals("send that's all, bye", work.sent.single())
        works()
        replies("m1", "Talk soon.")
        assertEquals(CallPhase.SPEAKING, state.phase)
        // Right after the last word: nothing listens any more, so no echo can come.
        played()
        assertEquals(CallEnd.HungUp, state.end)
        assertEquals(listOf("send that's all, bye", "end 7"), work.sent)
        assertTrue(job.isCompleted)
    }

    @Test
    fun aGoodbyeNobodyAnswersEndsTheCallAfterAWhile() = runTest {
        begin()
        say("goodbye")
        works()
        pass(CallSession.GOODBYE_WAIT - 1.milliseconds)
        assertNull(state.end)
        pass(1.milliseconds)
        assertEquals(CallEnd.HungUp to "end 20", state.end to work.sent.last())
    }

    @Test
    fun aGoodbyeWhoseAnswerMayNotBeSpokenEndsTheCall() = runTest {
        begin()
        say("goodbye")
        replies("m1", "Talk soon.")
        played(NOT_ALLOWED)
        assertEquals(CallEnd.HungUp, state.end)
        assertEquals(1, work.sent.count { it.startsWith("end") })
    }

    @Test
    fun theBotSaysItsGoodbyeAfterWhatItWasSayingAndHangsUp() = runTest {
        begin()
        say("book it and hang up")
        writes("Booked for Friday. The ho")
        botHangsUp("Talk soon.")
        writes("Booked for Friday. The hotel is close. Bye")
        replies("list", "Here is the list.")
        played()
        assertEquals(listOf("Booked for Friday.", "Talk soon."), spoken)
        assertNull(state.end)
        played()
        assertEquals(CallEnd.ByBot, state.end)
        // The server ended the call itself.
        assertEquals(listOf("send book it and hang up"), work.sent)
    }

    @Test
    fun theBotCanHangUpWithoutAWordAndWithoutAVoice() = runTest {
        begin()
        botHangsUp("")
        assertEquals(CallEnd.ByBot, state.end)
        chat.value = ThreadState(loading = false)
        begin()
        botHangsUp("Talk soon.")
        played(NOT_ALLOWED)
        assertEquals(CallEnd.ByBot, state.end)
        assertEquals(emptyList(), work.sent)
    }

    @Test
    fun theEndOfAnotherCallIsNotThisOnes() = runTest {
        begin()
        say("status please")
        botHangsUp("Talk soon.", id = "someone-elses-call")
        assertNull(state.end)
        assertEquals(emptyList<String>(), spoken)
        finish()
    }

    @Test
    fun hangingUpIsSilentAndWaitsForTheLastWordsToArrive() = runTest {
        begin()
        val receipt = CompletableDeferred<Unit>().also { work.hold = it }
        replies("m0", "A long story.", run = "run-0")
        playedAndQuiet()
        pass(6_900.milliseconds)
        say("status please")
        call.hangUp()
        runCurrent()
        assertEquals(CallEnd.HungUp, state.end)
        assertNull(microphone.user.value)
        assertEquals(listOf("send status please"), work.sent)
        pass(5.seconds)
        receipt.complete(Unit)
        runCurrent()
        assertEquals("end 7", work.sent.last())
        call.hangUp()
        assertTrue(job.isCompleted)
    }

    @Test
    fun hangingUpStopsTheVoice() = runTest {
        begin()
        replies("m1", "A long story.")
        finish()
        assertEquals(1, voice.silenced)
    }

    @Test
    fun aCallWhoseSessionEndedSaysNothingToTheServer() = runTest {
        begin()
        say("hello")
        job.cancelAndJoin()
        assertEquals(listOf("send hello"), work.sent)
        assertEquals(false to null, ears.open to microphone.user.value)
        assertEquals(CallEnd.HungUp, state.end)
    }

    @Test
    fun aTakenMicrophoneIsLeftAlone() = runTest {
        microphone.take(MicrophoneUser.MEETING)
        begin()
        assertEquals(CallEnd.MicrophoneTaken, state.end)
        assertEquals(MicrophoneUser.MEETING, microphone.user.value)
        assertEquals(emptyList<String>() to 0, work.sent to ears.opened)
    }

    // Silence

    /** Just before the end of a call in which nothing more is said. */
    private val almost = CallSession.LONGEST_SILENCE - 1.seconds

    @Test
    fun tenMinutesWithoutAWordEndTheCall() = runTest {
        assertEquals(10.minutes, CallSession.LONGEST_SILENCE)
        begin()
        say("hello")
        works()
        replies("m1", "Hi.")
        playedAndQuiet()
        // What the microphone gives without words in it is no word of the person's.
        pass(5.minutes)
        say(null)
        say("")
        pass(5.minutes - 1.seconds)
        assertNull(state.end)
        assertTrue(ears.open)
        pass(1.seconds)
        assertEquals(CallEnd.Silence(10), state.end)
        assertFalse(ears.open)
        assertNull(microphone.user.value)
        assertTrue(job.isCompleted)
        assertEquals("end 600", work.sent.last())
    }

    @Test
    fun eachThingThePersonSaysCountsAnew() = runTest {
        begin()
        repeat(3) { i ->
            pass(almost)
            say("still here $i")
            works("run-1")
            replies("m$i", "Good.")
            playedAndQuiet()
            assertNull(state.end)
        }
        // Also words the call does not send: a permission is given on the screen.
        asks("ask", MessagePart.Ask("Send it?", approval = true), run = "run-9")
        pass(almost)
        say("yes")
        pass(almost)
        assertNull(state.end)
        pass(1.seconds)
        assertEquals(CallEnd.Silence(10), state.end)
    }

    @Test
    fun aBotAtWorkOrSpeakingIsWaitedFor() = runTest {
        begin()
        say("write the report")
        works()
        pass(25.minutes)
        assertNull(state.end)
        replies("m1", "It is done.")
        pass(25.minutes)
        assertEquals(CallPhase.SPEAKING to null, state.phase to state.end)
        playedAndQuiet()
        // The person has all of the time to answer.
        pass(almost)
        assertNull(state.end)
        pass(1.seconds)
        assertEquals(CallEnd.Silence(10), state.end)
    }

    @Test
    fun aSentenceThatGoesOnIsHeardToItsEnd() = runTest {
        begin()
        pass(almost)
        ears.speaks()
        pass(5.seconds)
        assertNull(state.end)
        say("I was away for a moment")
        assertEquals("send I was away for a moment", work.sent.last())
        assertNull(state.end)
        finish()
    }

    @Test
    fun aNoiseAtTheLastMomentKeepsNoCallOpen() = runTest {
        begin()
        pass(almost)
        ears.speaks()
        pass(5.seconds)
        assertNull(state.end)
        say("")
        assertEquals(CallEnd.Silence(10), state.end)
    }

    @Test
    fun aMutedCallEndsToo() = runTest {
        begin()
        call.mute(true)
        pass(CallSession.LONGEST_SILENCE)
        assertEquals(CallEnd.Silence(10), state.end)
        assertNull(microphone.user.value)
    }

    @Test
    fun aNewCallEndsTheOneBeforeIt() = runTest {
        val calls = Calls(backgroundScope)
        val first = session()
        call = session(id = "call-0002")
        calls.start(first)
        runCurrent()
        val receipt = CompletableDeferred<Unit>().also { work.hold = it }
        say("goodbye")
        calls.start(call)
        runCurrent()
        assertEquals(CallEnd.HungUp, first.state.value.end)
        assertEquals(MicrophoneUser.CALL to true, microphone.user.value to ears.open)
        receipt.complete(Unit)
        pass(CallSession.GOODBYE_WAIT)
        // The first call's goodbye is not this one's.
        assertNull(state.end)
        assertEquals(call, calls.current.value)
        calls.hangUpFirst()
        assertEquals(2, work.sent.count { it.startsWith("end") })
        assertNull(microphone.user.value)
    }

    @Test
    fun signingOutWaitsOnlyAMoment() = runTest {
        val calls = Calls(backgroundScope)
        call = session()
        calls.start(call)
        runCurrent()
        work.hold = CompletableDeferred()
        say("hello")
        val before = testScheduler.currentTime
        calls.hangUpFirst()
        assertEquals(3_000, testScheduler.currentTime - before)
        assertEquals(listOf("send hello"), work.sent)
    }

    private companion object {
        const val CALL = "call-0001"
    }
}
