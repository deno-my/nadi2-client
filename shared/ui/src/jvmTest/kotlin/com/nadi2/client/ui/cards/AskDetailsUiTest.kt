package com.nadi2.client.ui.cards

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.thread.ANSWER_ALLOW_ANY_SITE
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.BotParts
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonArray
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** What a permission says beyond its question, and the small cards that lead out of a chat. */
@OptIn(ExperimentalTestApi::class)
class AskDetailsUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val places = mutableListOf<Pair<String, CardPlace>>()
    private val answers = mutableListOf<String>()

    @AfterTest
    fun stop() = scope.cancel()

    private fun cards(chat: FakeChat) =
        ChatCards(chat.chatApi(), chat.store(scope).also { it.start() }, scope, ServerRoute.entries.toSet(), onOpenPlace = { bot, place -> places += bot to place })

    private fun ComposeUiTest.show(chat: FakeChat = FakeChat(emptyList()), desktop: Boolean = true, content: @Composable () -> Unit) {
        val cards = cards(chat)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = if (desktop) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) {
                CompositionLocalProvider(LocalChatCards provides cards, LocalChatBot provides "b1") { content() }
            }
        }
    }

    private fun blocks(json: String) = (Nadi2Json.parseToJsonElement(json) as JsonArray).mapNotNull { ChatMessage.partOf(it) }

    private fun ComposeUiTest.ask(more: String, desktop: Boolean = true) {
        val part = blocks("""[{"kind":"ask","text":"Allow this?","approvalEffectId":"e","actions":[{"id":"allow","label":"Allow"},{"id":"always","label":"Always"},{"id":"deny","label":"Deny"}],$more}]""").single() as MessagePart.Ask
        show(desktop = desktop) { AskCard(part, CardAccess.OPEN, null, { answers += it }, {}) }
    }

    @Test
    fun aCommandShowsItsPurposeAndTheCommandOnRequest() = runComposeUiTest {
        ask(""""detail":"ls -la","detailFormat":"code","commandPurpose":"Lists the files","alwaysAsks":true""")
        onNodeWithText("Lists the files").assertExists()
        onNodeWithText("ls -la").assertDoesNotExist()
        onNodeWithText("This kind of command always asks, whatever your rules say.").assertExists()
        onNodeWithText("Show command").performClick()
        onNodeWithText("ls -la").assertExists()
        onNodeWithText("Hide command").assertExists()
    }

    @Test
    fun aPurchaseReadsAsThePageDoes() = runComposeUiTest {
        ask(""""receipt":{"button":"Pay now","amount":"RM 90","amountSource":"button","total":"RM 120","more":{"count":3,"atLeast":true},"items":[{"name":"Lamp","amount":"RM 40"}]}""")
        for (text in listOf("Lamp", "RM 40", "And 3+ more", "Total", "RM 120", "On the button", "RM 90", "Button “Pay now”. Read from the page, not checked")) onNodeWithText(text).assertExists(text)
    }

    @Test
    fun aQuotedJobSaysWhatItCostsAndWhoSaidSo() = runComposeUiTest {
        ask(""""receipt":{"amountSource":"quote","quotedBy":"Video Lab","credits":1200,"items":[{"name":"m","key":"model","amount":"Fast","cheapest":true}]}""")
        for (text in listOf("Model", "Fast (cheapest)", "Cost", "1,200 credits", "Quoted by Video Lab. This covers this one job only; a retry asks again.")) onNodeWithText(text).assertExists(text)
    }

    @Test
    fun aRoutineToApproveOpensFromItsCard() = runComposeUiTest {
        ask(""""unapprovedRoutine":{"approval":"changed","routines":[{"id":"r1","name":"Digest"}]}""")
        onNodeWithText("Needs routine approval").assertExists()
        onNodeWithText("Review in Routines").performClick()
        assertEquals(listOf<Pair<String, CardPlace>>("b1" to CardPlace.Routine("r1")), places)
    }

    @Test
    fun everySiteIsAllowedFromTheMenuOnly() = runComposeUiTest {
        ask(""""anySite":true,"outsideContent":{"reason":"It came from a page"}""")
        onNodeWithText("Asking because this reply read outside content. The approval check said: It came from a page").assertExists()
        onNodeWithText("Allow every site").assertDoesNotExist()
        onNodeWithContentDescription("More approval options").performClick()
        onNodeWithText("Allow every site").performClick()
        assertEquals(listOf(ANSWER_ALLOW_ANY_SITE), answers)
    }

    @Test
    fun newInstructionsApplyAsChanged() = runComposeUiTest {
        ask(""""detail":"Be brief.","instructionUpdate":{"botId":"b1","before":"","after":"Be brief.","reason":""}""")
        onNodeWithText("Edit").performClick()
        onNodeWithContentDescription("Instructions").performTextReplacement("Be kind.")
        onNodeWithText("Apply").performClick()
        assertEquals(listOf("""{"instructions":"Be kind."}"""), answers)
    }

    @Test
    fun newInstructionsApplyAsTheyAreOrNotAtAll() = runComposeUiTest {
        ask(""""detail":"Be brief.","instructionUpdate":{"botId":"b1","before":"","after":"Be brief.","reason":""}""", desktop = false)
        onNodeWithText("Apply").performClick()
        onNodeWithText("Dismiss").performClick()
        assertEquals(listOf("allow", "deny"), answers)
    }

    @Test
    fun aChangeToTheBotIsUndoneOnce() = runComposeUiTest {
        val chat = FakeChat(emptyList())
        val part = blocks("""[{"kind":"ask","text":"Instructions updated","instructionUpdate":{"botId":"b1","before":"Old","after":"New","reason":"","undoVersionId":"v3"}}]""")
        show(chat) { BotParts(part, messageId = "m7") }
        onNodeWithText("Instructions updated").assertExists()
        chat.answers["/api/app/bots/b1/instructions/restore"] = HttpStatusCode.Conflict to """{"defined":false,"code":"CONFLICT","status":409,"message":"The instructions changed since."}"""
        onNodeWithText("Undo").performClick()
        waitUntilExactlyOneExists(hasText("The instructions changed since.", substring = true))
        chat.answers["/api/app/bots/b1/instructions/restore"] = HttpStatusCode.OK to "{}"
        onNodeWithText("Undo").performClick()
        waitUntilExactlyOneExists(hasText("Restored"))
        onNodeWithText("Undo").assertDoesNotExist()
        assertEquals("""{"versionId":"v3","expectedInstructions":"New","undo":true}""", chat.posted.last { it.first == "/api/app/bots/b1/instructions/restore" }.second)
    }

    @Test
    fun settingsGoBackOnlyWhileNothingChangedThem() = runComposeUiTest {
        val chat = FakeChat(emptyList())
        chat.answers["/api/app/bots/b1"] = HttpStatusCode.OK to "{}"
        show(chat) { BotParts(blocks("""[{"kind":"ask","text":"x","settingsUpdate":{"botId":"b1","before":{"modelId":"a"},"after":{"modelId":"b"}}}]"""), messageId = "m7") }
        onNodeWithText("Settings updated").assertExists()
        onNodeWithText("Undo").performClick()
        waitUntilExactlyOneExists(hasText("Restored"))
        assertEquals("""{"modelId":"a","expectedSettings":{"modelId":"b"}}""", chat.posted.last { it.first == "/api/app/bots/b1" }.second)
    }

    @Test
    fun eachThingToSetUpOpensWhereItIsDone() = runComposeUiTest {
        show {
            BotParts(
                blocks(
                    """[{"kind":"import_setup","items":[
                      {"kind":"model","title":"DeepSeek V4","provider":"deepseek","providerName":"DeepSeek"},
                      {"kind":"mcp","serverId":"s1","name":"Files","needs":[{"kind":"program","name":"uvx"}]},
                      {"kind":"routine","routineId":"r1","name":"Digest"},
                      {"kind":"skill","name":"pdf","needs":[{"kind":"requires","names":["qpdf"]}]}
                    ]}]""",
                ),
                messageId = "m7",
            )
        }
        for (text in listOf("API key for DeepSeek", "Program: uvx", "Paused", "Needs: qpdf")) onNodeWithText(text).assertExists(text)
        for (name in listOf("DeepSeek V4", "Files", "Digest")) onNodeWithContentDescription("Open $name").performClick()
        onNodeWithContentDescription("Open pdf").assertDoesNotExist()
        assertEquals(listOf(CardPlace.Models, CardPlace.Server("s1"), CardPlace.Routine("r1")), places.map { it.second })
    }

    @Test
    fun aRoutineOfAWebhookLeadsToItsKey() = runComposeUiTest {
        show { BotParts(blocks("""[{"kind":"routine_event","change":"created","name":"Orders","webhook":true,"needsApproval":true}]"""), messageId = "m7") }
        onNodeWithText("Created routine \"Orders\" (needs your approval)").assertExists()
        onNodeWithContentDescription("Show webhook address and key").performClick()
        assertEquals(listOf<Pair<String, CardPlace>>("b1" to CardPlace.Routines), places)
    }

    @Test
    fun aMessageFromAChatAppSaysWhereItCameFrom() = runComposeUiTest {
        show { BotParts(blocks("""[{"kind":"channel_message","provider":"telegram","fromLabel":"Mei","text":"Is it done?"}]"""), messageId = "m7") }
        onNodeWithText("Telegram").assertExists()
        onNodeWithText("Mei: Is it done?").assertExists()
    }

    @Test
    fun whatWasPointedAtOpensToItsDetails() = runComposeUiTest {
        show { PointedAtCard(MessagePart.PointedAt("Safari", "Button", listOf("Pay now", "Checkout")), key = "k") }
        onNodeWithText("Safari").assertExists()
        onNodeWithText("Checkout").assertDoesNotExist()
        onNodeWithText("Button").performClick()
        onNodeWithText("Checkout").assertExists()
    }
}
