package com.nadi2.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.ui.speech.ClipEnd
import com.nadi2.client.ui.speech.ReadAloud
import com.nadi2.client.ui.speech.SpeechSpeed
import com.nadi2.client.ui.speech.speechPlaybackAvailable
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class VoiceSettingsUiTest {
    private val server = FakeChat()

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val base = "/api/app/voice"

    private fun provider(id: String, name: String, more: String = "") = """{"id":"$id","name":"$name","minKeyLength":8$more}"""

    private fun settings(provider: String?, vararg providers: String, included: Boolean = false) =
        HttpStatusCode.OK to """{"included":$included,"transcribe":true,"provider":${provider?.let { "\"$it\"" }},"providers":[${providers.joinToString(",")}]}"""

    private val openAi = provider("openai", "OpenAI", ""","connected":true,"voiceId":"alloy"""")

    private fun page(check: ComposeUiTest.(VoiceSettingsViewModel) -> Unit) = runComposeUiTest {
        server.answers["$base/voices"] = HttpStatusCode.OK to """[{"id":"alloy","label":"Alloy"},{"id":"echo","label":"Echo"}]"""
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val model = VoiceSettingsViewModel(VoiceApi(server.transport), { ReadAloud(server.chatApi(), it, play = { ClipEnd.PLAYED }, ended = {}) }, scope = scope)
        val area = VoiceArea(model, SpeechSpeed())
        area.open()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Column(Modifier.verticalScroll(rememberScrollState())) { area.pages().last().content() }
            }
        }
        check(model)
    }

    private fun posted(path: String) = server.posted.filter { it.first == "$base/$path" }.map { it.second }

    @Test
    fun aKeyConnectsAProvider() {
        server.answers["$base/settings"] = settings(null, provider("openai", "OpenAI"), provider("google", "Google Gemini"), provider("xai", "xAI"))
        server.answers["$base/connect"] = settings("openai", openAi, provider("google", "Google Gemini"), provider("xai", "xAI"))
        page {
            waitUntilExactlyOneExists(hasText("Not set"))
            onNodeWithText("Not set").performClick()
            onNodeWithText("Gemini").assertExists()
            onNodeWithText("xAI").assertExists()
            onNodeWithText("OpenAI").performClick()
            waitUntilExactlyOneExists(hasText("Paste your API key"))
            onNodeWithText("Connect").assertIsNotEnabled()
            onNode(hasSetTextAction()).performTextInput("key-12345")
            onNodeWithText("Connect").performClick()
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            assertEquals(listOf("""{"provider":"openai","apiKey":"key-12345","scope":"account"}"""), posted("connect"))
        }
    }

    @Test
    fun aVoiceIsChosenHeardAndDisconnected() {
        server.answers["$base/settings"] = settings("openai", openAi, provider("google", "Google Gemini"))
        server.answers["$base/voice"] = settings("openai", provider("openai", "OpenAI", ""","connected":true,"voiceId":"echo""""), provider("google", "Google Gemini"))
        server.answers["$base/disconnect"] = settings(null, provider("openai", "OpenAI"), provider("google", "Google Gemini"), included = true)
        server.answers["$base/prepare"] = HttpStatusCode.OK to """{"ready":true,"utterances":["Hi"]}"""
        page {
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            onNodeWithText("Alloy").performClick()
            onNodeWithText("Echo").performClick()
            waitUntil { posted("voice").isNotEmpty() }
            assertEquals(listOf("""{"provider":"openai","voiceId":"echo","scope":"account"}"""), posted("voice"))
            waitUntilExactlyOneExists(hasText("Echo"), timeoutMillis = 10_000)
            if (speechPlaybackAvailable) {
                onNodeWithText("Hear a sample").performScrollTo().performClick()
                waitUntil { posted("prepare").isNotEmpty() }
            } else {
                // Of the computers only a Mac can play a clip, so the others have no sample to press.
                onNodeWithText("Hear a sample").assertDoesNotExist()
                assertEquals(emptyList(), posted("prepare"))
            }
            onNodeWithText("Disconnect").performScrollTo().performClick()
            waitUntilExactlyOneExists(hasText("Disconnect OpenAI?"))
            assertEquals(0, posted("disconnect").size)
            onAllNodes(hasText("Disconnect"))[1].performClick()
            waitUntilExactlyOneExists(hasText("Nadi Bot Credit"), timeoutMillis = 10_000)
        }
    }
}
