package com.nadi2.client.ui.speech

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.nadi2.client.data.voice.VoiceRecording
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.FakeVoices
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Whose voice writes down what is dictated in a chat, where the system does not do it itself. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class DictationVoiceUiTest {
    private val home = FakeHome().apply { answer("/voice/transcribe", """{"text":"the train is late"}""") }

    private val recorder = object : VoiceRecorder {
        override suspend fun allowed() = true

        override suspend fun record(stop: Deferred<Unit>, onLevel: (Float) -> Unit): VoiceRecording {
            onLevel(0.5f)
            stop.await()
            return VoiceRecording(ByteArray(4), "audio/m4a")
        }
    }

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun dictate(then: androidx.compose.ui.test.ComposeUiTest.() -> Unit) {
        // Only there does the app record on a computer.
        if (!recordingAvailable) return
        home.open(Nadi2FormFactor.DESKTOP, around = { content -> CompositionLocalProvider(LocalVoiceRecorder provides recorder, content = content) }) {
            waitFor("Dictate")
            onNodeWithContentDescription("Dictate").performClick()
            then()
        }
    }

    private fun isWrittenDown() = dictate {
        waitFor("Stop dictating")
        onNodeWithContentDescription("Stop dictating").performClick()
        waitFor("the train is late")
    }

    @Test
    fun theAccountsWhereTheSpaceFollowsIt() {
        home.voices.account = FakeVoices.INCLUDED
        isWrittenDown()
    }

    @Test
    fun theSpacesOwn() {
        home.voices.ofSpaces["home"] = FakeVoices.own("openai")
        isWrittenDown()
    }

    @Test
    fun notTheAccountsWhereTheSpaceHasItsOwnSettingAndNoVoice() {
        home.voices.account = FakeVoices.INCLUDED
        home.voices.ofSpaces["home"] = FakeVoices.NONE
        dictate {
            waitFor("Could not dictate")
            assertFalse(shows("Stop dictating"))
            assertEquals(emptyList(), home.sentTo("/voice/transcribe"))
        }
    }
}
