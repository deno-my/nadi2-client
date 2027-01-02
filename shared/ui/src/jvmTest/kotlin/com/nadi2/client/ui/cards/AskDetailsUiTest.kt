package com.nadi2.client.ui.cards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.thread.ANSWER_ALLOW_ANY_SITE
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.BotParts
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.needsyou.OnlyInChat
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonArray
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
        for (text in listOf("Model", "Fast (cheapest)", "Cost", "1,200 credits", "Quoted by Video Lab. For this one job only, a retry asks again.")) onNodeWithText(text).assertExists(text)
    }

    private val code = "quote:hf_9f8e7d6c-5b4a.3210"
    private val earlier = """{"name":"From an earlier quote","key":"earlierQuote","amount":"$code"}"""
    private val model = """{"name":"Model","key":"model","amount":"Kling 3.0"}"""

    private fun paid(items: String, credits: String = ""","credits":12.5""", service: String = "Higgsfield", more: String = "") = blocks(
        """[{"kind":"ask","text":"Make a video with **$service**?","approvalEffectId":"e","actions":[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}],""" +
            """"detail":"From an earlier quote: $code","detailFormat":"text","receipt":{"amountSource":"quote","quotedBy":"$service"$credits,"items":[$items]}$more}]""",
    ).single() as MessagePart.Ask

    private fun ComposeUiTest.card(part: MessagePart.Ask, desktop: Boolean = true, width: Dp = 390.dp, text: Float = 1f) = show(desktop = desktop) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, text)) {
            Box(Modifier.width(width).verticalScroll(rememberScrollState())) { AskCard(part, CardAccess.OPEN, null, { answers += it }, {}) }
        }
    }

    @Test
    fun aPaidJobsTitleHasNoStars() = runComposeUiTest {
        card(paid(model))
        onNodeWithText("Make a video with Higgsfield?").assertExists()
        onNodeWithText("**", substring = true).assertDoesNotExist()
    }

    @Test
    fun anEarlierQuoteIsSaidInWordsAndNotByItsCode() = runComposeUiTest {
        card(paid(earlier))
        onNodeWithText("From an earlier quote").assertExists()
        onNodeWithText("quote:", substring = true).assertDoesNotExist()
        onNodeWithText("12.5 credits").assertExists()
        // Nothing is over the cost, so no line is drawn there.
        onNodeWithTag(QUOTE_RULE_TAG).assertDoesNotExist()
    }

    @Test
    fun whatTheCodeWasForIsNotSaidInTheChatElsewhereEither() = runComposeUiTest {
        show { OnlyInChat("m1", paid(earlier), "", {}) }
        onNodeWithText("Make a video with Higgsfield?").assertExists()
        onNodeWithText("quote:", substring = true).assertDoesNotExist()
    }

    @Test
    fun theDetailsOfAPaidJobStandOverItsCost() = runComposeUiTest {
        card(paid("""$model,{"name":"Videos","key":"videos","amount":"2"}"""))
        for (text in listOf("Model", "Kling 3.0", "Videos", "2", "Cost", "12.5 credits")) onNodeWithText(text).assertExists(text)
        onNodeWithText("From an earlier quote").assertDoesNotExist()
        val rule = onNodeWithTag(QUOTE_RULE_TAG).getUnclippedBoundsInRoot()
        assertTrue(onNodeWithText("Videos").getUnclippedBoundsInRoot().bottom <= rule.top)
        assertTrue(onNodeWithText("Cost").getUnclippedBoundsInRoot().top >= rule.bottom)
    }

    @Test
    fun aJobWithoutAQuoteSaysItsCostIsUnknown() = runComposeUiTest {
        card(paid(model, credits = ""))
        onNodeWithText("Higgsfield gave no quote, so the cost is unknown. For this one job only.").assertExists()
        assertEquals(DesktopLightColors.warning, onNodeWithText("Unknown").layout().layoutInput.style.color)
    }

    @Test
    fun aPaidJobIsAllowedOnceOrDenied() {
        for (desktop in listOf(true, false)) runComposeUiTest {
            answers.clear()
            card(paid(earlier), desktop)
            onNodeWithText("Allow once").performClick()
            onNodeWithText("Deny").performClick()
            assertEquals(listOf("allow", "deny"), answers)
        }
    }

    @Test
    fun onAPhoneTheAnswersToACostAreEquallyWide() = runComposeUiTest {
        card(paid(earlier), desktop = false)
        val (allow, deny) = listOf("Allow once", "Deny").map { onNodeWithText(it).getUnclippedBoundsInRoot() }
        assertEquals(allow.width.value, deny.width.value, 0.6f)
        assertEquals(allow.top, deny.top)
        for (button in listOf(allow, deny)) assertTrue(button.height >= 44.dp, "${button.height}")
    }

    @Test
    fun longWordsOfAPaidJobWrapInBothLanguages() {
        val before = Locale.getDefault()
        try {
            for (language in listOf("en", "ms")) for (desktop in listOf(true, false)) runComposeUiTest {
                Locale.setDefault(Locale.forLanguageTag(language))
                val service = "The Long Name of a Service That Makes Videos and Images"
                val long = "kling-3.0-professional-with-camera-control-and-sound-2027-01-preview"
                card(paid("""$earlier,{"name":"Model","key":"model","amount":"$long"},{"name":"Aspect ratio","key":"aspectRatio","amount":"16:9"}""", credits = "", service = service), desktop, width = 320.dp, text = 1.35f)
                for (node in onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
                    val laid = mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
                    // Its own overflow mark also counts the part of a pixel a line height is rounded by.
                    for (line in 0 until laid.lineCount) {
                        assertFalse(laid.isLineEllipsized(line), "$language $desktop: ${laid.layoutInput.text}")
                        assertTrue(laid.getLineRight(line) - laid.getLineLeft(line) <= laid.size.width + 1 && laid.getLineBottom(line) <= laid.size.height + 1, "$language $desktop: ${laid.layoutInput.text}")
                    }
                    assertTrue(node.boundsInRoot.right <= with(density) { 320.dp.toPx() } + 1, "$language $desktop: ${laid.layoutInput.text}")
                }
                onNodeWithText(if (language == "ms") "Tidak diketahui" else "Unknown").assertExists()
                onNodeWithText(long, substring = true).assertExists()
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun anAnsweredPaidJobKeepsItsShortLook() = runComposeUiTest {
        card(paid(earlier, more = ""","status":"answered","answer":"allow""""))
        onNodeWithText("Make a video with Higgsfield?").assertExists()
        onNodeWithText("Allowed once").assertExists()
        for (gone in listOf("Cost", "From an earlier quote", "Deny")) onNodeWithText(gone).assertDoesNotExist()
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult =
        mutableListOf<TextLayoutResult>().also { fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()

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
