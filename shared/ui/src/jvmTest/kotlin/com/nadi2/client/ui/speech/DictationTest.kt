package com.nadi2.client.ui.speech

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.data.voice.VoiceRecording
import com.nadi2.client.ui.ChatScreen
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.cards.LocalRemoteImages
import com.nadi2.client.ui.header
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext

/** A microphone that hears [level] until it is stopped. */
internal class FakeRecorder(private val allowed: Boolean = true, private val level: Float = 0.5f) : VoiceRecorder {
    var open = false
    var asked = 0

    override suspend fun allowed() = allowed.also { asked++ }

    override suspend fun record(stop: Deferred<Unit>, onLevel: (Float) -> Unit): VoiceRecording? {
        open = true
        try {
            onLevel(level)
            stop.await()
            return VoiceRecording(ByteArray(4), "audio/m4a")
        } finally {
            open = false
        }
    }
}

/** The system's recognition: it understands [words] once stopped, or ends at once with [problem]. */
private class FakeSpeech(private val words: String = "", private val problem: SpeechProblem? = null) : SystemSpeech {
    override val settings = "settings:speech"
    var languages = mutableListOf<String>()

    override suspend fun listen(language: String, stop: Deferred<Unit>, onLevel: (Float) -> Unit): HeardSpeech {
        languages += language
        if (problem != null) return HeardSpeech(words, problem)
        onLevel(0.4f)
        stop.await()
        return HeardSpeech(words)
    }
}

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class DictationTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val words = mutableListOf<String>()

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun stop() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun dictation(
        recorder: VoiceRecorder, ready: Boolean = true, consent: Nadi2Error? = null, answer: suspend () -> Nadi2Result<String> = { Nadi2Result.Success("Hello there.") },
    ) = Dictation(scope, { Nadi2Result.Success(ready) }, { consent }, { answer() }, recorder)

    @Test
    fun whatIsSaidIsWrittenOnceStopped() {
        val recorder = FakeRecorder()
        val dictation = dictation(recorder)
        dictation.start { words += it }
        assertEquals(Dictation.Status.LISTENING, dictation.status)
        assertEquals(listOf(0.5f), dictation.levels.toList())
        var sent = 0
        dictation.finish { sent++ }
        assertEquals(listOf("Hello there."), words)
        assertEquals(1, sent)
        assertFalse(dictation.active || recorder.open)
    }

    @Test
    fun theMicrophoneStaysClosedUntilEverythingAllowsIt() {
        val recorder = FakeRecorder()
        val noVoice = dictation(recorder, ready = false)
        noVoice.start { words += it }
        assertEquals(DictationProblem.NoVoice, noVoice.problem)
        val declined = dictation(recorder, consent = Nadi2Error.Http(403, AiConsent.NEEDED, AiConsent.CODE))
        declined.start { words += it }
        // The person just said no, so there is nothing to tell them.
        assertNull(declined.problem)
        assertEquals(0, recorder.asked)
        val refused = dictation(FakeRecorder(allowed = false))
        refused.start { words += it }
        assertEquals(DictationProblem.NotAllowed, refused.problem)
        assertTrue(words.isEmpty())
    }

    @Test
    fun aMeetingKeepsTheMicrophoneAndDictationGivesItBack() {
        val turn = MicrophoneTurn()
        val recorder = FakeRecorder()
        val dictation = Dictation(scope, { Nadi2Result.Success(true) }, { null }, { Nadi2Result.Success("Hello there.") }, recorder, turn = turn)
        turn.take(MicrophoneUser.MEETING)
        dictation.start { words += it }
        assertEquals(DictationProblem.InUse, dictation.problem)
        assertFalse(dictation.active || recorder.open)
        assertEquals(MicrophoneUser.MEETING, turn.user.value)
        turn.giveBack(MicrophoneUser.MEETING)
        dictation.start { words += it }
        assertEquals(MicrophoneUser.DICTATION, turn.user.value)
        dictation.cancel()
        assertNull(turn.user.value)
        dictation.start { words += it }
        dictation.finish()
        assertEquals(listOf("Hello there."), words)
        assertNull(turn.user.value)
    }

    @Test
    fun onlyOneOfTwoPlacesListens() {
        val turn = MicrophoneTurn()
        val recorders = List(2) { FakeRecorder() }
        val (chat, box) = recorders.map { Dictation(scope, { Nadi2Result.Success(true) }, { null }, { Nadi2Result.Success("Hello there.") }, it, turn = turn) }
        chat.start { words += it }
        box.start { words += it }
        assertEquals(DictationProblem.InUse, box.problem)
        assertFalse(box.active || recorders[1].open)
        assertTrue(chat.active && recorders[0].open, "the first goes on")
        chat.cancel()
        box.start { words += it }
        assertTrue(box.active && recorders[1].open)
        chat.cancel()
        assertEquals(MicrophoneUser.DICTATION, turn.user.value, "it still has it")
        box.finish()
        assertEquals(listOf("Hello there."), words)
        assertNull(turn.user.value)
    }

    @Test
    fun wordsThatComeAfterItWasThrownAwayGoNowhere() {
        val first = CompletableDeferred<Unit>()
        var asked = 0
        val dictation = dictation(FakeRecorder()) {
            val number = ++asked
            if (number == 1) withContext(NonCancellable) { first.await() }
            Nadi2Result.Success("number $number")
        }
        dictation.start { words += it }
        dictation.finish { words += "sent" }
        dictation.cancel()
        dictation.start { words += it }
        first.complete(Unit)
        assertEquals(emptyList(), words)
        assertEquals(Dictation.Status.LISTENING, dictation.status, "the next one goes on")
        dictation.finish()
        assertEquals(listOf("number 2"), words)
    }

    @Test
    fun silenceIsNotSent() {
        var asked = 0
        val dictation = dictation(FakeRecorder(level = 0f)) { asked++; Nadi2Result.Success("x") }
        dictation.start { words += it }
        dictation.finish()
        assertEquals(DictationProblem.NothingHeard, dictation.problem)
        assertEquals(0, asked)
    }

    @Test
    fun leavingClosesTheMicrophoneButWordsOnTheirWayArrive() {
        val recorder = FakeRecorder()
        val answer = CompletableDeferred<String>()
        val dictation = dictation(recorder) { Nadi2Result.Success(answer.await()) }
        dictation.start { words += it }
        dictation.leave()
        assertFalse(dictation.active || recorder.open)
        dictation.start { words += it }
        dictation.finish()
        assertEquals(Dictation.Status.TRANSCRIBING, dictation.status)
        dictation.leave()
        answer.complete("Still here.")
        assertEquals(listOf("Still here."), words)
    }

    @Test
    fun theMessageBoxListensAndSendsWhatWasSaid() = runComposeUiTest {
        val chat = FakeChat(emptyList())
        val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val store = chat.store(scope).also { it.start() }
        val dictation = Dictation(main, { Nadi2Result.Success(true) }, { null }, { Nadi2Result.Success("the train is late") }, FakeRecorder())
        val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalRemoteImages provides null) { ChatScreen(store, row.header(), wide = true, onBack = {}, dictation = dictation) }
            }
        }
        onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("Tell Aina")
        onNodeWithContentDescription("Dictate").performClick()
        waitUntil { dictation.status == Dictation.Status.LISTENING }
        onNodeWithContentDescription("Dictate").assertDoesNotExist()
        onNodeWithContentDescription("Stop dictating").performClick()
        waitUntil { !dictation.active }
        onNodeWithText("Tell Aina the train is late").assertExists()
        onNodeWithContentDescription("Dictate").performClick()
        waitUntil { dictation.status == Dictation.Status.LISTENING }
        onNodeWithContentDescription("Send").performClick()
        waitUntil { chat.sent.size == 1 }
        assertTrue("Tell Aina the train is late the train is late" in chat.sent.single().toString())
        main.cancel()
    }

    @Test
    fun aRefusedMicrophoneLeadsToTheSystemsSettings() = runComposeUiTest {
        val chat = FakeChat(emptyList())
        val store = chat.store(scope).also { it.start() }
        val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val dictation = Dictation(main, { Nadi2Result.Success(false) }, { null }, { Nadi2Result.Success("") }, FakeRecorder())
        var opened = 0
        val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalRemoteImages provides null) { ChatScreen(store, row.header(), wide = true, onBack = {}, dictation = dictation, onVoiceSettings = { opened++ }) }
            }
        }
        onNodeWithContentDescription("Dictate").performClick()
        waitUntilExactlyOneExists(hasText("Could not dictate"))
        onNodeWithText("Open Voice").performClick()
        waitUntil { opened == 1 }
        onNodeWithText("Could not dictate").assertDoesNotExist()
        main.cancel()
    }

    private fun spoken(system: SystemSpeech, recorder: FakeRecorder, ready: Boolean = true, consent: () -> Nadi2Error? = { null }) =
        Dictation(scope, { Nadi2Result.Success(ready) }, { consent() }, { Nadi2Result.Success("from the server") }, recorder, system, { "ms" })

    @Test
    fun theSystemsRecognitionIsUsedFirstAndNothingIsRecorded() {
        val recorder = FakeRecorder()
        val speech = FakeSpeech(" Selamat pagi ")
        // Also without a server that transcribes, and with no consent asked, as nothing is sent.
        val dictation = spoken(speech, recorder, ready = false) { error("asked for consent") }
        dictation.start { words += it }
        assertEquals(Dictation.Status.LISTENING, dictation.status)
        assertEquals(listOf(0.4f), dictation.levels.toList())
        dictation.finish()
        assertEquals(listOf("Selamat pagi"), words)
        assertEquals(listOf("ms"), speech.languages)
        assertEquals(0, recorder.asked)
        assertNull(dictation.problem)
    }

    @Test
    fun whereTheSystemCannotTheRecordingTakesOver() {
        for (problem in listOf(SpeechProblem.UNAVAILABLE, SpeechProblem.SPEECH_REFUSED)) {
            words.clear()
            val dictation = spoken(FakeSpeech("so far", problem), FakeRecorder())
            dictation.start { words += it }
            assertEquals(Dictation.Status.LISTENING, dictation.status)
            dictation.finish()
            assertEquals(listOf("so far from the server"), words)
        }
        // Nothing transcribes: what was understood is not lost, and else the person hears why.
        words.clear()
        val kept = spoken(FakeSpeech("so far", SpeechProblem.UNAVAILABLE), FakeRecorder(), ready = false)
        kept.start { words += it }
        assertEquals(listOf("so far"), words)
        for ((problem, shown) in mapOf(SpeechProblem.UNAVAILABLE to DictationProblem.NoVoice, SpeechProblem.SPEECH_REFUSED to DictationProblem.SpeechNotAllowed)) {
            val recorder = FakeRecorder()
            val dictation = spoken(FakeSpeech("", problem), recorder, ready = false)
            dictation.start { words += it }
            assertEquals(shown, dictation.problem)
            assertEquals(0, recorder.asked)
        }
    }

    @Test
    fun aMicrophoneTheSystemMayNotUseIsNotAskedForAgain() {
        for ((problem, shown) in mapOf(SpeechProblem.MICROPHONE_REFUSED to DictationProblem.NotAllowed, SpeechProblem.NO_MICROPHONE to DictationProblem.NoMicrophone)) {
            val recorder = FakeRecorder()
            val dictation = spoken(FakeSpeech("", problem), recorder)
            dictation.start { words += it }
            assertEquals(shown, dictation.problem)
            assertEquals(0, recorder.asked)
        }
        val silent = spoken(FakeSpeech(""), FakeRecorder())
        silent.start { words += it }
        silent.finish()
        assertEquals(DictationProblem.NothingHeard, silent.problem)
        assertTrue(words.isEmpty())
    }

    /** The Mac's helper, played by a shell script. */
    private fun helper(script: String) = MacSpeech(listOf("/bin/sh", "-c", script, "speech"), 1.seconds)

    @Test
    fun theHelpersLinesAreRead() = kotlinx.coroutines.runBlocking {
        val levels = mutableListOf<Float>()
        val stop = CompletableDeferred<Unit>()
        val works = helper("""echo '{"type":"level","level":0.5}'; read said; echo "{\"type\":\"words\",\"text\":\"${'$'}1 ${'$'}said\"}"; echo '{"type":"end"}'""")
        assertEquals(HeardSpeech("ms stop"), works.listen("ms", stop) { levels += it; stop.complete(Unit) })
        assertEquals(listOf(0.5f), levels)
        val done = CompletableDeferred(Unit)
        val never = CompletableDeferred<Unit>()
        assertEquals(HeardSpeech("", SpeechProblem.SPEECH_REFUSED), helper("""echo '{"type":"error","error":"speech_refused"}'; echo '{"type":"end"}'""").listen("en", never) {})
        assertEquals(HeardSpeech("", SpeechProblem.UNAVAILABLE), helper("""echo '{"type":"error","error":"no_language"}'; echo '{"type":"end"}'""").listen("en", never) {})
        assertEquals(HeardSpeech("", SpeechProblem.UNAVAILABLE), helper("echo nonsense").listen("en", never) {})
        // One that hangs is ended, with what it had understood.
        assertEquals(HeardSpeech("a", SpeechProblem.UNAVAILABLE), helper("""echo '{"type":"words","text":"a"}'; exec sleep 30""").listen("en", done) {})
        assertEquals(HeardSpeech("", SpeechProblem.UNAVAILABLE), MacSpeech(java.nio.file.Path.of("/none")).listen("en", never) {})
    }

    @Test
    fun refusedSpeechLeadsToItsPageInTheSystemsSettings() = runComposeUiTest {
        val chat = FakeChat(emptyList())
        val store = chat.store(scope).also { it.start() }
        val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val speech = FakeSpeech("", SpeechProblem.SPEECH_REFUSED)
        val dictation = Dictation(main, { Nadi2Result.Success(false) }, { null }, { Nadi2Result.Success("") }, FakeRecorder(), speech)
        val opened = mutableListOf<String>()
        val browser = object : androidx.compose.ui.platform.UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalRemoteImages provides null, LocalSystemSpeech provides speech, androidx.compose.ui.platform.LocalUriHandler provides browser) {
                    ChatScreen(store, row.header(), wide = true, onBack = {}, dictation = dictation)
                }
            }
        }
        onNodeWithContentDescription("Dictate").performClick()
        waitUntilExactlyOneExists(hasText("Allow Speech Recognition to dictate."))
        onNodeWithText("Settings").performClick()
        waitUntil { opened == listOf("settings:speech") }
        main.cancel()
    }

    @Test
    fun loudnessIsMeasuredFromTheSamples() {
        assertEquals(0f, shownLevel(decibels(ByteArray(200), 200)))
        val loud = ByteArray(200) { if (it % 2 == 1) 0x7f else 0xff.toByte() }
        assertTrue(shownLevel(decibels(loud, 200)) > 0.99f)
    }
}
