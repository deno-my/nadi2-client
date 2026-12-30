package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.ui.organization.press
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The bot's instructions: a card on its profile, and the page it opens, on a phone and a computer. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class BotInstructionsUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    /** [ProvideAppLanguage] sets the language of the whole process. */
    private val locale = Locale.getDefault()

    @AfterTest
    fun restoreLanguage() = Locale.setDefault(locale)

    private val warm = "Write in a warm voice."
    private val both = listOf(Nadi2FormFactor.DESKTOP, Nadi2FormFactor.TOUCH)

    /** What the server has of each bot. */
    private val bots = ConcurrentHashMap<String, Map<String, String>>()

    private fun bot(id: String): String {
        fun text(key: String) = JsonPrimitive(bots.getValue(id)[key].orEmpty())
        return """{"id":"$id","spaceId":"home","name":"${if (id == "a") "Writer" else "Researcher"}","title":"","description":${text("description")},"instructions":${text("instructions")},"color":"#2A92FE",
            "pinned":false,"sectionId":null,"archivedAt":null,"unread":false,"parentBotId":null,"memoryScope":null,"threadId":"t","preview":"","status":"idle","updatedAt":"2026-12-10T08:15:00Z",
            "createdAt":"2026-12-01T08:15:00Z","voiceId":null,"autoSpeak":false,"thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false,"modelProvider":null,"modelId":null,
            "notifyOnFinish":true,"computerMode":"team","canEdit":${bots.getValue(id)["canEdit"] ?: "true"},"instructionHistory":[{"id":"v1","instructions":"Be brief.","reason":"Manual edit","createdAt":"2026-12-02T08:15:00Z"}]}"""
    }

    private fun home(vararg texts: Pair<String, String>) = FakeHome().apply {
        bots["a"] = mapOf("instructions" to warm, "description" to "Drafts emails") + texts
        bots["b"] = mapOf("instructions" to "Name your sources.")
        for (id in listOf("a", "b")) {
            answers["/bots/$id"] = answer@{ body ->
                if (body.isNotEmpty()) {
                    val sent = Json.parseToJsonElement(body).jsonObject.mapValues { it.value.jsonPrimitive.content }
                    val expected = sent["expectedInstructions"]
                    if (expected != null && expected != bots.getValue(id)["instructions"]) return@answer 409 to """{"code":"CONFLICT","status":409,"message":"Instructions changed"}"""
                    bots[id] = bots.getValue(id) + sent
                }
                200 to bot(id)
            }
            answers["/bots/$id/instructions/restore"] = {
                bots[id] = bots.getValue(id) + ("instructions" to "Be brief.")
                200 to bot(id)
            }
        }
    }

    private fun FakeHome.profile(form: Nadi2FormFactor, test: ComposeUiTest.() -> Unit) = open(form, shown = "Notifications", start = HomeStart(chatWithBot = "a", profileOfBot = "a"), test = test)

    private fun field(label: String) = hasSetTextAction() and hasContentDescription(label)

    private fun ComposeUiTest.openPage(card: String = warm) {
        waitFor(card)
        press(card)
        waitUntil(timeoutMillis = 8_000) { onAllNodes(hasContentDescription("Instructions")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun ComposeUiTest.type(text: String, label: String = "Instructions") {
        onNode(field(label)).performTextReplacement(text)
        waitForIdle()
    }

    private fun ComposeUiTest.typed(label: String = "Instructions") = onNode(field(label)).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun ComposeUiTest.back() {
        onAllNodesWithContentDescription("Back").onLast().performClick()
        waitForIdle()
    }

    private fun FakeHome.sent(id: String = "a"): List<JsonObject> = sentTo("/bots/$id").map { Json.parseToJsonElement(it).jsonObject }

    private val question = "Discard unsaved changes?"

    @Test
    fun theCardShowsTheInstructionsAndSavingThemShowsTheNewOnes() {
        for (form in both) {
            val home = home()
            home.profile(form) {
                openPage()
                assertEquals(warm, typed())
                assertEquals("Drafts emails", typed("How other bots see it"))
                onNodeWithText("Save").assertIsNotEnabled()
                type("Keep it short.")
                onNodeWithText("Save").assertIsEnabled()
                type(warm)
                onNodeWithText("Save").assertIsNotEnabled()
                type("Keep it short.")
                press("Save")
                waitFor("Keep it short.")
                waitFor("Notifications")
                assertFalse(shows(warm))
            }
            assertEquals(setOf("botId", "instructions", "expectedInstructions"), home.sent().single().keys)
            assertEquals("Keep it short.", bots.getValue("a")["instructions"])
            assertEquals("Drafts emails", bots.getValue("a")["description"])
        }
    }

    @Test
    fun theCardSaysWhenThereAreNoneInBothLanguages() {
        for ((language, words) in listOf("en" to "No instructions yet", "ms" to "Belum ada arahan")) runComposeUiTest {
            var opened = 0
            setContent {
                ProvideAppLanguage(language) {
                    Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) { Box(Modifier.width(360.dp)) { InstructionsCard(" ") { opened++ } } }
                }
            }
            onNodeWithText(words).performClick()
            assertEquals(1, opened)
        }
    }

    @Test
    fun aBotWithoutInstructionsIsGivenItsFirst() {
        val home = home("instructions" to "")
        home.profile(Nadi2FormFactor.DESKTOP) {
            openPage("No instructions yet")
            onNodeWithText("Save").assertIsNotEnabled()
            type("Emails only")
            press("Save")
            waitFor("Emails only")
        }
        assertEquals("", home.sent().single().getValue("expectedInstructions").jsonPrimitive.content)
    }

    @Test
    fun instructionsChangedElsewhereAreNotWrittenOver() {
        for (form in both) {
            val home = home()
            home.profile(form) {
                openPage()
                bots["a"] = bots.getValue("a") + ("instructions" to "Changed on the web")
                type("Keep it short.")
                press("Save")
                waitFor("Reload")
                assertTrue(shows("Instructions changed"))
                assertEquals("Keep it short.", typed())
                assertEquals("Changed on the web", bots.getValue("a")["instructions"])
                press("Reload")
                waitGone("Reload")
                assertEquals("Changed on the web", typed())
                onNodeWithText("Save").assertIsNotEnabled()
                type("Keep it short.")
                press("Save")
                waitFor("Notifications")
            }
            assertEquals("Keep it short.", bots.getValue("a")["instructions"])
        }
    }

    @Test
    fun earlierOnesArePutBackFromTheHistory() {
        for (form in both) {
            val home = home()
            home.profile(form) {
                openPage()
                type("Writes the newsletter", "How other bots see it")
                press("Instruction history")
                waitFor("Restore")
                press("Restore")
                waitUntil(timeoutMillis = 8_000) { onAllNodes(field("Instructions")).fetchSemanticsNodes().isNotEmpty() && typed() == "Be brief." }
                assertEquals("Writes the newsletter", typed("How other bots see it"))
                press("Save")
                waitFor("Be brief.")
            }
            assertEquals(warm, Json.parseToJsonElement(home.sentTo("/bots/a/instructions/restore").single()).jsonObject.getValue("expectedInstructions").jsonPrimitive.content)
            assertEquals(setOf("botId", "description"), home.sent().single().keys)
        }
    }

    @Test
    fun someoneWhoMayNotChangeTheBotReadsAllOfIt() {
        for (form in both) {
            val home = home("canEdit" to "false")
            home.profile(form) {
                openPage()
                assertTrue(shows(warm))
                assertTrue(shows("Drafts emails"))
                onNodeWithText("Save").assertDoesNotExist()
                assertEquals(0, onAllNodes(field("Instructions")).fetchSemanticsNodes().size, "it takes no words")
                press("Instruction history")
                waitFor("Be brief.")
                onNodeWithText("Restore").assertDoesNotExist()
                back()
                back()
                waitFor("Notifications")
                assertFalse(shows(question))
            }
            assertEquals(emptyList(), home.sent())
        }
    }

    /** Text to read is as dark for someone who may not change it as for someone who may. */
    @Test
    fun textToReadIsNotGrey() {
        val profile = BotProfile(id = "a", name = "Writer", description = "Drafts emails", instructions = warm, color = "#2A92FE", modelProvider = null, modelId = null, notifyOnFinish = true)
        fun darkest(canEdit: Boolean): Float {
            var least = 1f
            runComposeUiTest {
                setContent {
                    Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                        Box(Modifier.width(400.dp).background(Color.White).testTag("page")) { BotInstructionsContent(InstructionsForm(profile), canEdit, InstructionsActions(), onHistory = {}) }
                    }
                }
                val pixels = onNodeWithTag("page").captureToImage().toPixelMap()
                // The first field only: Save, below it, is dark for whoever has it.
                for (y in 0 until pixels.height / 3) for (x in 0 until pixels.width) least = minOf(least, pixels[x, y].luminance())
            }
            return least
        }
        assertTrue(darkest(canEdit = true) < 0.1f, "the words are in the picture")
        assertEquals(darkest(canEdit = true), darkest(canEdit = false), 0.01f)
    }

    @Test
    fun leavingWithSomethingTypedAsksFirst() {
        for (form in both) {
            val home = home()
            home.profile(form) {
                openPage()
                back()
                waitFor("Notifications")
                assertFalse(shows(question), "nothing was typed")
                openPage()
                type("Keep it short.")
                back()
                waitFor(question)
                press("Cancel")
                assertEquals("Keep it short.", typed())
                back()
                press("Discard")
                waitFor("Notifications")
                openPage()
                assertEquals(warm, typed())
            }
            assertEquals(emptyList(), home.sent())
        }
    }

    @Test
    fun closingTheProfileWithSomethingTypedAsksFirst() = home().run {
        profile(Nadi2FormFactor.DESKTOP) {
            openPage()
            type("Keep it short.")
            for (page in listOf("Save", "Restore")) {
                if (page == "Restore") press("Instruction history")
                waitFor(page)
                onAllNodesWithContentDescription("Close").onLast().performClick()
                waitFor(question)
                press("Cancel")
                assertTrue(shows(page), "it stays open")
            }
            onAllNodesWithContentDescription("Close").onLast().performClick()
            press("Discard")
            waitGone("Restore")
            assertFalse(shows("Notifications"), "the profile closed")
        }
    }

    /** Opening another chat takes the profile along without a question, so what was typed waits for the bot it was typed for. */
    @Test
    fun anotherChatAndBackKeepsWhatWasTypedForThatBotAlone() = home().run {
        profile(Nadi2FormFactor.DESKTOP) {
            openPage()
            type("Keep it short.")
            press("Researcher")
            waitFor("Name your sources.")
            assertFalse(shows("Keep it short."))
            openPage("Name your sources.")
            assertEquals("Name your sources.", typed())
            back()
            press("Writer")
            openPage()
            assertEquals("Keep it short.", typed())
            press("Save")
            waitFor("Notifications")
        }
        assertEquals("Keep it short.", bots.getValue("a")["instructions"])
        assertEquals("Name your sources.", bots.getValue("b")["instructions"])
    }
}
