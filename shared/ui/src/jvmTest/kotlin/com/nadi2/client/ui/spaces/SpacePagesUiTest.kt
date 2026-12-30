package com.nadi2.client.ui.spaces

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/**
 * A space's own Voice, Models and Approvals pages show and change that space's settings, and those in Settings the
 * account's. The space is also the one the account's pages ask in, where the two are easiest to mix up.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
internal class SpacePagesUiTest {
    private val settings = FakeOwnSettings()
    // Answers come on the thread that asks. From others, a change of the screen was now and then not drawn.
    private val home = FakeHome(answersOn = Dispatchers.Unconfined).apply { ownSettings = settings }
    private val account get() = settings.account
    private val space = FakeOwnSettings.Copy()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        settings.own["home"] = setOf("voice", "models", "confirmations")
        settings.ofSpaces["home"] = space
        account.voiceProvider = "openai"
        account.voice = "alloy"
        space.voiceProvider = "openai"
        space.voice = "echo"
        account.main = "sonnet"
        space.main = "opus"
        account.image = "flux"
        space.image = "pixel"
        account.mode = "ask"
        space.mode = "auto"
        account.rules["a1"] = "Never post for the account"
        space.rules["s1"] = "Never post for the space"
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun ComposeUiTest.press(text: String) {
        waitFor(text)
        onAllNodesWithText(text).onLast().performClick()
        waitForIdle()
    }

    /** Opens the page [name] of the account in Settings. */
    private fun accountPage(name: String, test: ComposeUiTest.() -> Unit) = inSettings {
        settings.calls.clear()
        press(name)
        test()
    }

    /** Opens the page [name] of the space "Home". */
    private fun spacePage(name: String, test: ComposeUiTest.() -> Unit) = inSettings {
        press("Spaces")
        press("Home")
        waitFor("Settings for this Space")
        waitUntil("its own settings are read", 10_000) { onAllNodesWithText("Own settings").fetchSemanticsNodes().size == 3 }
        settings.calls.clear()
        onAllNodesWithText(name).onLast().performScrollTo()
        press(name)
        waitFor("Use account settings")
        test()
    }

    private fun inSettings(test: ComposeUiTest.() -> Unit) = home.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Spaces", destination = Destination.SETTINGS, test = test)

    /** All of [paths] were asked, and each for [scope] alone. */
    private fun assertAsked(scope: String, vararg paths: String) {
        val calls = settings.calls.toList()
        for (path in paths) assertEquals(setOf(scope), calls.filter { it.startsWith("$path ") }.map { it.substringAfterLast(' ') }.toSet(), "$path in $calls")
    }

    private fun ComposeUiTest.changesTheVoice(from: String) {
        press(from)
        press("Sage")
        waitUntil("the voice is saved", 10_000) { "sage" in listOf(account.voice, space.voice) }
        waitFor("Sage")
    }

    @Test
    fun aSpacesVoiceIsItsOwn() = spacePage("Voice") {
        waitFor("Echo")
        assertFalse(shows("Alloy"))
        changesTheVoice(from = "Echo")
        press("Default")
        press("TTS-2")
        waitUntil("the speech model is saved", 10_000) { "tts-2" in listOf(account.speechModel, space.speechModel) }
        assertEquals(listOf("sage", "tts-2"), listOf(space.voice, space.speechModel))
        assertEquals(listOf("alloy", ""), listOf(account.voice, account.speechModel))
        assertAsked("space", "GET /voice/settings", "GET /voice/voices", "GET /voice/speech-models", "POST /voice/voice", "POST /voice/speech-model")
    }

    @Test
    fun aSpaceConnectsAVoiceForItself() = spacePage("Voice") {
        press("OpenAI")
        press("xAI")
        waitFor("Paste your API key")
        onNode(hasSetTextAction()).performTextInput("key-12345")
        press("Connect")
        waitUntil("it is connected", 10_000) { "xai" in settings.voices }
        waitFor("Alloy")
        press("Or use a voice ID")
        onAllNodes(hasSetTextAction()).onFirst().performTextInput("custom")
        press("Use voice")
        waitUntil("the voice is saved", 10_000) { "custom" in listOf(account.voice, space.voice) }
        assertEquals(listOf<String?>("xai", "custom"), listOf(space.voiceProvider, space.voice))
        assertEquals(listOf<String?>("openai", "alloy"), listOf(account.voiceProvider, account.voice))
        assertAsked("space", "POST /voice/connect", "GET /voice/lookup", "POST /voice/voice")
    }

    @Test
    fun theAccountsVoiceIsTheAccounts() = accountPage("Voice") {
        waitFor("Alloy")
        assertFalse(shows("Echo"))
        changesTheVoice(from = "Alloy")
        assertEquals("sage", account.voice)
        assertEquals("echo", space.voice)
        assertAsked("account", "GET /voice/settings", "GET /voice/voices", "POST /voice/voice")
    }

    private fun ComposeUiTest.changesTheModels(main: String, image: String) {
        waitFor("$image OpenRouter")
        onAllNodesWithText("$image OpenRouter").onLast().performScrollTo()
        press("$image OpenRouter")
        press("Canvas OpenRouter")
        waitUntil("the image model is saved", 10_000) { "canvas" in listOf(account.image, space.image) }
        press(main)
        press("Haiku")
        waitUntil("the main model is saved", 10_000) { "haiku" in listOf(account.main, space.main) }
    }

    @Test
    fun aSpacesModelsAreItsOwn() = spacePage("Models") {
        waitFor("Opus")
        waitFor("Pixel OpenRouter")
        assertFalse(shows("Sonnet"))
        // Its approvals are its own too, and in Auto. The account's are not.
        waitFor("Approval model")
        changesTheModels("Opus", "Pixel")
        assertEquals(listOf<String?>("haiku", "canvas"), listOf(space.main, space.image))
        assertEquals(listOf<String?>("sonnet", "flux"), listOf(account.main, account.image))
        assertAsked("space", "GET /models/roles/main", "POST /models/roles/main", "GET /models/media", "POST /models/media/image")
    }

    /** The approval model matters by the mode that applies, which the space may not have of its own. */
    @Test
    fun aSpaceWithOnlyModelsOfItsOwnFollowsTheAccountsMode() {
        settings.own["home"] = setOf("models", "voice", "credentials")
        account.mode = "auto"
        space.mode = "ask"
        spacePage("Models") { waitFor("Approval model") }
    }

    @Test
    fun theAccountsModelsAreTheAccounts() = accountPage("Models") {
        waitFor("Sonnet")
        waitFor("Flux OpenRouter")
        assertFalse(shows("Opus"))
        assertFalse(shows("Approval model"))
        changesTheModels("Sonnet", "Flux")
        assertEquals(listOf<String?>("haiku", "canvas"), listOf(account.main, account.image))
        assertEquals(listOf<String?>("opus", "pixel"), listOf(space.main, space.image))
        assertAsked("account", "GET /models/roles/main", "POST /models/roles/main", "GET /models/media", "POST /models/media/image")
    }

    /** The first connection of someone without a model also becomes their main model. */
    private fun ComposeUiTest.connectsTheFirstProvider() {
        press("Connect provider")
        press("OpenRouter")
        waitFor("API key")
        onAllNodesWithContentDescription("API key").onLast().performTextInput("sk-made-up-key")
        press("Connect")
        waitUntil("it is connected", 10_000) { "openrouter" in settings.connections }
    }

    private fun withoutAModel() {
        home.answer("/me", """{"userId":"me","email":"me@example.test","name":"Me","spaceId":"home","needsModel":true,"ticketBoardEnabled":false,"canChooseHostComputer":false,"sandboxProvider":"docker","avatarStyle":"organic","billingEnabled":false,"defaultProvider":"openrouter","defaultModel":"haiku"}""")
        settings.connections.clear()
        account.main = null
        space.main = null
    }

    @Test
    fun theFirstProviderOfASpaceIsItsMainModel() {
        withoutAModel()
        spacePage("Models") {
            connectsTheFirstProvider()
            assertTrue(space.main != null)
            assertEquals(null, account.main)
            assertAsked("space", "POST /models/credentials")
        }
    }

    @Test
    fun theFirstProviderOfTheAccountIsItsMainModel() {
        withoutAModel()
        accountPage("Models") {
            connectsTheFirstProvider()
            assertTrue(account.main != null)
            assertEquals(null, space.main)
            assertAsked("account", "POST /models/credentials")
        }
    }

    /** From a picker of the space's page, a provider is connected there and not on the account's page. */
    @Test
    fun aPickerOfASpaceConnectsForTheSpace() = spacePage("Models") {
        press("Opus")
        waitFor("Haiku")
        onAllNodesWithContentDescription("Add a provider").onLast().performClick()
        waitFor("Search providers")
        waitForIdle()
        assertFalse(shows("Sonnet"))
        onAllNodesWithContentDescription("Back").onLast().performClick()
        waitFor("Use account settings")
        assertTrue(shows("Opus"))
    }

    private fun ComposeUiTest.changesTheApprovals(rule: String) {
        press(rule)
        press("Delete")
        waitUntil("the rule is gone", 10_000) { account.rules.isEmpty() || space.rules.isEmpty() }
        press("Add rule")
        waitFor("Write what you want in your own words.")
        onNode(hasSetTextAction()).performTextInput("Never pay")
        press("Save rule")
        waitUntil("the rule is saved", 10_000) { "Never pay" in account.rules.values + space.rules.values }
        waitFor("Never pay")
        press("Never ask")
        waitUntil("the mode is saved", 10_000) { "never" in listOf(account.mode, space.mode) }
    }

    @Test
    fun aSpacesApprovalsAreItsOwn() = spacePage("Approvals") {
        waitFor("Never post for the space")
        assertFalse(shows("Never post for the account"))
        changesTheApprovals("Never post for the space")
        assertEquals("never" to listOf("Never pay"), space.mode to space.rules.values.toList())
        assertEquals("ask" to listOf("Never post for the account"), account.mode to account.rules.values.toList())
        assertAsked("space", "GET /approvals/mode", "POST /approvals/mode", "GET /approvals/rules", "POST /approvals/rules", "POST /approvals/rules/s1/remove")
    }

    @Test
    fun theAccountsApprovalsAreTheAccounts() = accountPage("Approvals") {
        waitFor("Never post for the account")
        assertFalse(shows("Never post for the space"))
        changesTheApprovals("Never post for the account")
        assertEquals("never" to listOf("Never pay"), account.mode to account.rules.values.toList())
        assertEquals("auto" to listOf("Never post for the space"), space.mode to space.rules.values.toList())
        assertAsked("account", "GET /approvals/mode", "POST /approvals/mode", "GET /approvals/rules", "POST /approvals/rules", "POST /approvals/rules/a1/remove")
    }

    /** A bot chooses among the voices of what speaks in its space. */
    @Test
    fun aBotsVoicesAreThoseOfItsSpace() {
        account.voiceProvider = null
        home.open(Nadi2FormFactor.DESKTOP, start = HomeStart(chatWithBot = "a", profileOfBot = "a")) {
            waitUntil("the voices are read", 10_000) { settings.calls.any { it.startsWith("GET /voice/voices") } }
            assertAsked("space", "GET /voice/voices")
            settings.own["home"] = emptySet()
        }
        settings.calls.clear()
        home.open(Nadi2FormFactor.DESKTOP, start = HomeStart(chatWithBot = "a", profileOfBot = "a")) {
            waitUntil("the voices are read", 10_000) { settings.calls.any { it.startsWith("GET /voice/voices") } }
            assertAsked("account", "GET /voice/voices")
        }
    }
}
