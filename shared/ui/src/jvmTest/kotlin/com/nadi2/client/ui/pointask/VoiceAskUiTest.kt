package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointChat
import com.nadi2.client.data.point.PointSending
import com.nadi2.client.data.point.PointingState
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.thread.ThreadStores
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.speech.FakeVoiceTyping
import com.nadi2.client.ui.speech.microphoneSettings
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** The microphone in the question box and in the answer panel: what shows, and where its questions are. */
@OptIn(ExperimentalTestApi::class)
class VoiceAskUiTest {
    private val language = Locale.getDefault()
    private val voice = FakeVoiceTyping()
    private val bot = PointBot(FakeChat.BOT, "Shop helper", "s", "#A97EFE")
    private val server = FakeChat()
    private val visited = mutableListOf<String>()
    private lateinit var writing: PointWriting
    private var sends = 0

    @AfterTest
    fun setLanguage() = Locale.setDefault(language)

    private fun shown(language: String, content: @Composable () -> Unit, check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            val browser = remember { object : UriHandler { override fun openUri(uri: String) { visited += uri } } }
            ProvideAppLanguage(language) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { CompositionLocalProvider(LocalUriHandler provides browser) { Box(Modifier.size(900.dp, 600.dp)) { content() } } }
            }
        }
        check()
    }

    private fun box(language: String = "en", voiced: Boolean = true, check: ComposeUiTest.() -> Unit) = shown(language, {
        val scope = rememberCoroutineScope()
        val box = remember {
            writing = PointWriting().also {
                it.open = true
                it.text.setTextAndPlaceCursorAtEnd("And")
                if (voiced) it.voice = voice.typing(scope)
            }
            PointBox(writing, { null }, onType = {}, onSend = { writing.sendSaid { sends++ } })
        }
        PointLayer(PointingState(bot), ScreenBox(0, 0, 900, 600), { DpOffset(200.dp, 200.dp) }, here = true, manyBots = true, { null }, box)
    }, check)

    private fun panel(check: ComposeUiTest.() -> Unit) = shown("en", {
        val scope = rememberCoroutineScope()
        val panel = remember {
            val chat = PointChat.of(ThreadStores(scope), "a", MutableStateFlow(false)) { server.store(it) }
            chat.message().send("Why?", emptyList())
            AnswerPanel(scope, bot, chat, MutableStateFlow(listOf(bot)), { null }, { null }, {}, {}, voiceOf = { voice.typing(scope) }).also {
                writing = it.writing
                it.writing.text.setTextAndPlaceCursorAtEnd("And")
            }
        }
        AnswerView(panel)
    }, check)

    private fun ComposeUiTest.has(name: String) = onAllNodesWithContentDescription(name, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.press(name: String) = onNodeWithContentDescription(name).performClick()
    private fun ComposeUiTest.waitFor(text: String) = waitUntil("“$text” shows", 10_000) { onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    private fun ComposeUiTest.waitGone(text: String) = waitUntil("“$text” is gone", 10_000) { onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
    private val words get() = writing.text.text.toString()

    private fun ComposeUiTest.listens() {
        press("Dictate")
        waitUntil { has("Stop dictating") }
        assertTrue(has("Cancel dictation") && !has("Dictate") && voice.listening)
    }

    /** Both places have the same microphone, and the field of each is [named]. */
    private fun both(check: ComposeUiTest.(named: String) -> Unit) {
        box { check("Message Shop helper") }
        panel { check("Ask more") }
    }

    @Test
    fun thereIsAMicrophoneOnlyWhereTheChatHasOne() {
        box(voiced = false) { assertFalse(has("Dictate")) }
        box { assertTrue(has("Dictate")) }
        box("ms") {
            press("Imlak")
            waitUntil { voice.listening }
        }
    }

    @Test
    fun whileItListensTheWordsAreKeptAndNoLetterIsAddedUnseen() = both { named ->
        onNodeWithContentDescription("Send").assertIsEnabled()
        listens()
        onNodeWithContentDescription(named, useUnmergedTree = true).assertIsFocused()
        onNodeWithContentDescription(named, useUnmergedTree = true).performTextInput("x")
        assertEquals("And", words)
        press("Cancel dictation")
        waitUntil { has("Dictate") }
        assertFalse(voice.listening)
        onNodeWithContentDescription(named, useUnmergedTree = true).assertIsFocused()
        onNodeWithContentDescription(named, useUnmergedTree = true).performTextInput(" in June?")
        assertEquals("And in June?", words)
    }

    @Test
    fun stopPutsTheWordsInTheField() = both { named ->
        val late = CompletableDeferred<Unit>().also { voice.late = it }
        listens()
        press("Stop dictating")
        waitUntil { has("Transcribing…") }
        late.complete(Unit)
        waitUntil { has("Dictate") }
        assertEquals("And in May?", words)
        onNodeWithContentDescription(named, useUnmergedTree = true).assertIsFocused()
    }

    @Test
    fun sendStopsAndSendsTheWords() {
        box {
            runOnIdle { writing.text.setTextAndPlaceCursorAtEnd("") }
            onNodeWithContentDescription("Send").assertIsNotEnabled()
            listens()
            press("Send")
            waitUntil { sends == 1 }
            assertEquals("in May?", words)
        }
        panel {
            waitUntil(timeoutMillis = 10_000) { server.sent.size == 1 }
            listens()
            onNodeWithContentDescription("Ask more", useUnmergedTree = true).performKeyInput { pressKey(Key.Enter) }
            waitUntil(timeoutMillis = 10_000) { server.sent.size == 2 }
            assertEquals(""""And in May?"""", server.sent[1]["text"].toString())
            waitUntil(timeoutMillis = 10_000) { words.isEmpty() && has("Dictate") }
        }
    }

    @Test
    fun whileTheQuestionIsOnItsWayThereIsNoMicrophone() = box {
        runOnIdle { writing.sending = PointSending.Sending }
        assertFalse(has("Dictate"))
        runOnIdle { writing.sending = PointSending.Failed(Nadi2Error.Network(""), mayHaveIt = true) }
        assertFalse(has("Dictate"), "its words cannot change")
        runOnIdle { writing.sending = PointSending.Failed(Nadi2Error.Http(400, ""), mayHaveIt = false) }
        assertTrue(has("Dictate"))
    }

    @Test
    fun aRefusedMicrophoneIsSaidOverItAndLeadsToTheSettings() {
        voice.allowed = false
        both {
            press("Dictate")
            if (microphoneSettings != null) {
                waitFor("Could not dictate")
                waitFor("Allow microphone access to dictate.")
                assertTrue(writing.asks)
                onNodeWithText("Settings").performClick()
                waitGone("Could not dictate")
            } else {
                // Without settings to open there is nothing to ask, so it is said under the words.
                waitFor("Allow microphone access to dictate.")
                onNodeWithText("Could not dictate").assertDoesNotExist()
            }
            assertEquals("And", words)
            assertFalse(writing.asks)
        }
        assertEquals(if (microphoneSettings != null) 2 else 0, visited.size)
        assertTrue(visited.all { it.endsWith("Privacy_Microphone") }, "$visited")
    }

    @Test
    fun whetherTheVoiceMayHaveItIsAskedOverIt() {
        voice.consents = false
        both {
            press("Dictate")
            waitFor("Example Voice")
            assertTrue(writing.asks && !voice.listening)
            onNodeWithText("Not now").performClick()
            waitGone("Example Voice")
            waitUntil { has("Dictate") }
            press("Dictate")
            waitFor("Example Voice")
            onNodeWithText("Allow").performClick()
            waitUntil { voice.listening }
            press("Stop dictating")
            waitUntil { words == "And in May?" }
        }
    }

    @Test
    fun whatWentWrongIsSaidUnderTheWords() = both {
        for ((error, text) in listOf(Nadi2Error.Http(402, "No", "VOICE_OUT_OF_CREDIT") to "Your voice provider is out of credit.", Nadi2Error.Http(408, "No", "TRANSCRIPTION_TIMED_OUT") to "Transcription request timed out.")) {
            voice.answer = Nadi2Result.Failure(error)
            listens()
            press("Send")
            waitUntil { has("Dictate") }
            waitFor(text)
            assertEquals("And", words)
        }
        assertEquals(0, sends)
        voice.microphone.take(MicrophoneUser.CALL)
        press("Dictate")
        waitFor("Stop it to dictate.")
        assertFalse(voice.listening)
        assertEquals(MicrophoneUser.CALL, voice.microphone.user.value)
        voice.microphone.giveBack(MicrophoneUser.CALL)
        voice.answer = Nadi2Result.Success("in May?")
    }
}
