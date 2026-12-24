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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A microphone that hears [level] until it is stopped. */
private class FakeRecorder(private val allowed: Boolean = true, private val level: Float = 0.5f) : VoiceRecorder {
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

    @Test
    fun loudnessIsMeasuredFromTheSamples() {
        assertEquals(0f, shownLevel(decibels(ByteArray(200), 200)))
        val loud = ByteArray(200) { if (it % 2 == 1) 0x7f else 0xff.toByte() }
        assertTrue(shownLevel(decibels(loud, 200)) > 0.99f)
    }
}
