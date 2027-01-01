package com.nadi2.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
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
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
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

    /** [ProvideAppLanguage] sets the language of the whole process. */
    private val locale = Locale.getDefault()

    @AfterTest
    fun restore() {
        Dispatchers.resetMain()
        Locale.setDefault(locale)
    }

    private val base = "/api/app/voice"

    private fun provider(id: String, name: String, more: String = "") = """{"id":"$id","name":"$name","minKeyLength":8$more}"""

    private fun settings(provider: String?, vararg providers: String, included: Boolean = false, available: Boolean? = included) =
        HttpStatusCode.OK to """{"included":$included,${available?.let { "\"includedAvailable\":$it," }.orEmpty()}"transcribe":true,"provider":${provider?.let { "\"$it\"" }},"providers":[${providers.joinToString(",")}]}"""

    private val openAi = provider("openai", "OpenAI", ""","connected":true,"voiceId":"alloy"""")

    private fun page(language: String = "en", check: ComposeUiTest.(VoiceSettingsViewModel) -> Unit) = runComposeUiTest {
        server.answers["$base/voices"] = HttpStatusCode.OK to """[{"id":"alloy","label":"Alloy"},{"id":"echo","label":"Echo"}]"""
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val model = VoiceSettingsViewModel(VoiceApi(server.transport), { ReadAloud(server.chatApi(), it, play = { ClipEnd.PLAYED }, ended = {}) }, scope = scope)
        val area = VoiceArea(model, SpeechSpeed())
        area.open()
        setContent {
            ProvideAppLanguage(language) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { area.pages().last().content() }
                }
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
            waitUntilExactlyOneExists(hasText(FREE), timeoutMillis = 10_000)
            onNodeWithText(FREE_HELP).assertExists()
        }
    }

    @Test
    fun theFreeVoiceIsNamedAndListedWhileItIsInUse() {
        server.answers["$base/settings"] = settings(null, provider("openai", "OpenAI"), provider("xai", "xAI"), included = true)
        for ((language, name, help) in listOf(Triple("en", FREE, FREE_HELP), Triple("ms", "Nadi Bot - Percuma", "Percuma untuk setiap pelan. Panggilan dibuat secara bergilir."))) page(language) {
            waitUntilExactlyOneExists(hasText(name), timeoutMillis = 10_000)
            onNodeWithText(help).assertExists()
            onNodeWithText(name).performClick()
            waitUntilExactlyOneExists(hasText("xAI"))
            // The field and its row in the list.
            onAllNodes(hasText(name)).assertCountEquals(2)
            // Looking at another provider is not using it, but the line is about the free one.
            onNodeWithText("xAI").performClick()
            waitUntil { onAllNodes(hasText(help)).fetchSemanticsNodes().isEmpty() }
        }
    }

    /** Neither a server that has none for this person, nor one that does not say. */
    @Test
    fun theFreeVoiceIsNotListedBesideAConnectedOneUnlessTheServerSaysSo() {
        for (available in listOf(false, null)) {
            server.answers["$base/settings"] = settings("openai", openAi, provider("xai", "xAI"), available = available)
            page {
                waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
                onNodeWithText("OpenAI").performClick()
                waitUntilExactlyOneExists(hasText("xAI"))
                onNodeWithText(FREE).assertDoesNotExist()
                onNodeWithText("Not set").assertDoesNotExist()
                onNodeWithText(FREE_HELP).assertDoesNotExist()
            }
        }
    }

    private val xAi = provider("xai", "xAI", ""","connected":true,"voiceId":"sage"""")

    /** Opens the list of providers, where [now] is the one shown, and picks [next]. */
    private fun ComposeUiTest.pickProvider(now: String, next: String) {
        onNodeWithText(now).performClick()
        waitUntilExactlyOneExists(hasText(next))
        onNodeWithText(next).performClick()
    }

    private fun ComposeUiTest.nothingIsAsked() {
        onNodeWithText("Cancel").assertDoesNotExist()
        onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun pickingAnotherSwitchesAtOnceAndKeepsTheKeys() {
        server.answers["$base/settings"] = settings("openai", openAi, xAi, available = true)
        page("ms") {
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            onNodeWithText("OpenAI").performClick()
            waitUntilExactlyOneExists(hasText("Nadi Bot - Percuma"))
        }
        page {
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            // First, as while it is in use, once, and not also as "Not set". It is not in use yet, so nothing is said of it.
            onNodeWithText("OpenAI").performClick()
            waitUntilExactlyOneExists(hasText(FREE))
            val top = { name: String -> onAllNodes(hasText(name)).fetchSemanticsNodes().last().boundsInRoot.top }
            assertTrue(top(FREE) < top("OpenAI") && top("OpenAI") < top("xAI"))
            onNodeWithText("Not set").assertDoesNotExist()
            onNodeWithText(FREE_HELP).assertDoesNotExist()

            server.answers["$base/use"] = settings(null, openAi, xAi, included = true)
            onNodeWithText(FREE).performClick()
            waitUntilExactlyOneExists(hasText(FREE_HELP), timeoutMillis = 10_000)
            nothingIsAsked()
            onNodeWithText("Disconnect").assertDoesNotExist()

            // A saved one that is not the first, with the voice it was left with.
            server.answers["$base/use"] = settings("xai", openAi, xAi, available = true)
            pickProvider(FREE, "xAI")
            waitUntilExactlyOneExists(hasText("sage"), timeoutMillis = 10_000)
            nothingIsAsked()
            onNodeWithText("Disconnect").performScrollTo().assertExists()
            assertEquals(listOf("""{"provider":null,"scope":"account"}""", """{"provider":"xai","scope":"account"}"""), posted("use"))
            for (path in listOf("connect", "disconnect", "voice")) assertEquals(0, posted(path).size, path)
        }
    }

    @Test
    fun aProviderWithoutAChosenVoiceIsUsedToo() {
        server.answers["$base/settings"] = settings(null, provider("openai", "OpenAI", ""","connected":true"""), included = true)
        server.answers["$base/use"] = settings("openai", openAi, available = true)
        page {
            waitUntilExactlyOneExists(hasText(FREE), timeoutMillis = 10_000)
            pickProvider(FREE, "OpenAI")
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            assertEquals(listOf("""{"provider":"openai","scope":"account"}"""), posted("use"))
        }
    }

    @Test
    fun theFreeVoiceIsUsedAlsoWhileAnUnconnectedProviderIsLookedAt() {
        server.answers["$base/settings"] = settings("openai", openAi, provider("xai", "xAI"), available = true)
        server.answers["$base/use"] = settings(null, openAi, provider("xai", "xAI"), included = true)
        page {
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            pickProvider("OpenAI", "xAI")
            waitUntilExactlyOneExists(hasText("Paste your API key"))
            assertEquals(0, posted("use").size)
            pickProvider("xAI", FREE)
            waitUntilExactlyOneExists(hasText(FREE_HELP), timeoutMillis = 10_000)
            assertEquals(listOf("""{"provider":null,"scope":"account"}"""), posted("use"))
        }
    }

    @Test
    fun aSwitchThatFailsChangesNothing() {
        server.answers["$base/settings"] = settings("openai", openAi, xAi, available = true)
        server.answers["$base/use"] = HttpStatusCode.BadRequest to """{"code":"BAD_REQUEST","status":400,"message":"Not now."}"""
        for (next in listOf(FREE, "xAI")) page {
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            pickProvider("OpenAI", next)
            waitUntilExactlyOneExists(hasText("Not now."), timeoutMillis = 10_000)
            onNodeWithText("OpenAI").assertExists()
            onNodeWithText("Alloy").assertExists()
            onNodeWithText(next).assertDoesNotExist()
        }
        assertEquals(2, posted("use").size)
    }

    @Test
    fun aSecondPressWhileItSwitchesSendsNothing() {
        server.answers["$base/settings"] = settings("openai", openAi, xAi, available = true)
        server.silent += "$base/use"
        page { model ->
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            for (next in listOf(null, null, "xai")) model.pick(next)
            waitUntil { posted("use").isNotEmpty() }
            waitForIdle()
            assertEquals(1, posted("use").size)
            // The page stays as it was until the answer.
            onNodeWithText("OpenAI").assertExists()
            onNodeWithText("Disconnect").assertIsNotEnabled()
        }
    }

    /** It knows no switch but the voice, so one without a voice is shown, to choose one. */
    @Test
    fun anOlderServerIsToldTheVoice() {
        server.answers["$base/settings"] = settings("openai", openAi, xAi, provider("google", "Google Gemini", ""","connected":true"""), available = null)
        server.answers["$base/voice"] = settings("xai", openAi, xAi, available = null)
        page {
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            pickProvider("OpenAI", "Gemini")
            waitUntilExactlyOneExists(hasText("Gemini"))
            assertEquals(0, posted("voice").size)
            pickProvider("Gemini", "xAI")
            waitUntilExactlyOneExists(hasText("sage"), timeoutMillis = 10_000)
            assertEquals(listOf("""{"provider":"xai","voiceId":"sage","scope":"account"}"""), posted("voice"))
            assertEquals(0, posted("use").size)
        }
    }

    /** Settings that were asked for before the switch say what was in use then. */
    @Test
    fun aLateReadDoesNotUndoASwitch() {
        server.answers["$base/settings"] = settings("openai", openAi, xAi, available = true)
        server.answers["$base/use"] = settings("xai", openAi, xAi, available = true)
        page { model ->
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            val late = CompletableDeferred<Unit>()
            server.answering["$base/settings"] = {
                late.await()
                settings("openai", openAi, xAi, available = true)
            }
            model.load()
            model.pick("xai")
            waitUntilExactlyOneExists(hasText("sage"), timeoutMillis = 10_000)
            late.complete(Unit)
            waitForIdle()
            assertEquals("xai", model.state.value.settings?.provider)
        }
    }

    @Test
    fun withoutAnIncludedVoiceNothingIsCalledFree() {
        server.answers["$base/settings"] = settings(null, provider("openai", "OpenAI"))
        page {
            waitUntilExactlyOneExists(hasText("Not set"), timeoutMillis = 10_000)
            onNodeWithText(FREE).assertDoesNotExist()
            onNodeWithText(FREE_HELP).assertDoesNotExist()
        }
    }

    @Test
    fun cancellingOrFailingToDisconnectKeepsTheConnectedVoice() {
        server.answers["$base/settings"] = settings("openai", openAi)
        server.answers["$base/disconnect"] = HttpStatusCode.BadRequest to """{"code":"BAD_REQUEST","status":400,"message":"Not now."}"""
        page {
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            onNodeWithText("Disconnect").performScrollTo().performClick()
            waitUntilExactlyOneExists(hasText("Disconnect OpenAI?"))
            onNodeWithText("Cancel").performClick()
            waitUntil { onAllNodes(hasText("Disconnect OpenAI?")).fetchSemanticsNodes().isEmpty() }
            assertEquals(0, posted("disconnect").size)
            onNodeWithText("Alloy").assertExists()

            onNodeWithText("Disconnect").performScrollTo().performClick()
            waitUntilExactlyOneExists(hasText("Disconnect OpenAI?"))
            onAllNodes(hasText("Disconnect"))[1].performClick()
            waitUntilExactlyOneExists(hasText("Not now."), timeoutMillis = 10_000)
            assertEquals(listOf("""{"provider":"openai","scope":"account"}"""), posted("disconnect"))
            onNodeWithText("OpenAI").assertExists()
            onNodeWithText("Alloy").assertExists()
            onNodeWithText(FREE).assertDoesNotExist()
        }
    }

    /** It is the provider's credit that ran out. Nothing of Nadi Bot pays for a voice. */
    @Test
    fun aProviderOutOfCreditIsNamedAsTheProviders() {
        server.answers["$base/settings"] = settings("openai", openAi)
        server.answers["$base/voice"] = HttpStatusCode.PaymentRequired to """{"code":"VOICE_OUT_OF_CREDIT","status":402,"message":"OpenAI says this account is out of credit."}"""
        for ((language, words) in listOf("en" to "Your voice provider is out of credit.", "ms" to "Kredit penyedia suara anda sudah habis.")) page(language) { model ->
            waitUntilExactlyOneExists(hasText("Alloy"), timeoutMillis = 10_000)
            model.setVoice("echo")
            waitUntilExactlyOneExists(hasText(words), timeoutMillis = 10_000)
        }
    }

    private companion object {
        const val FREE = "Nadi Bot - Free"
        const val FREE_HELP = "Free on every plan. Calls are turn by turn."
    }
}
