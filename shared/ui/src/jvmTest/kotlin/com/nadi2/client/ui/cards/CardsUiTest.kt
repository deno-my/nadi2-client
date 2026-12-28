package com.nadi2.client.ui.cards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.nadi2.client.data.thread.AskAction
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.ChoiceOption
import com.nadi2.client.data.thread.DraftEdit
import com.nadi2.client.data.thread.DraftKind
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.OutgoingDraft
import com.nadi2.client.data.thread.ToolField
import com.nadi2.client.data.thread.ToolQuestionStatus
import com.nadi2.client.ui.ChatTimeLabels
import com.nadi2.client.ui.FixedDates
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Colors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.withSystemDates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonObject

@OptIn(ExperimentalTestApi::class)
class CardsUiTest {
    private val approval = MessagePart.Ask(
        "Allow Gmail send email?", approval = true, detail = "To: team@example.com", detailIsCode = true,
        actions = listOf(AskAction("allow", "Allow"), AskAction("always", "Always allow"), AskAction("deny", "Deny")),
    )
    private val question = MessagePart.Ask("Which hotel?", actions = listOf(AskAction("a1", "Areca"), AskAction("b1", "Seven Terraces")))

    private fun ComposeUiTest.show(content: @Composable () -> Unit) =
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { content() } }

    private fun ComposeUiTest.ask(ask: MessagePart.Ask, access: CardAccess = CardAccess.OPEN, sent: CardSend? = null): List<String> {
        val answers = mutableListOf<String>()
        show { AskCard(ask, access, sent, { answers += it }, { answers += "dismissed" }) }
        return answers
    }

    @Test
    fun anApprovalSendsTheActionPressed() = runComposeUiTest {
        val answers = ask(approval)
        onNodeWithText("To: team@example.com").assertExists()
        onNodeWithText("Always allow this tool").performClick()
        onNodeWithText("Deny").performClick()
        onNodeWithText("Allow once").performClick()
        assertEquals(listOf("always", "deny", "allow"), answers)
    }

    @Test
    fun aWaitingApprovalSaysWhyTheRuleDidNotApply() {
        val why = "You already have this rule, but the check wasn't sure it covers this."
        runComposeUiTest {
            ask(approval.copy(existingRule = "check_unsure"))
            onNodeWithText(why).assertExists()
        }
        runComposeUiTest {
            ask(approval.copy(existingRule = "check_unsure", answered = true, answer = "allow"))
            onNodeWithText(why).assertDoesNotExist()
        }
        // A reason a later server names says nothing here.
        runComposeUiTest {
            ask(approval.copy(existingRule = "moon_phase"))
            onNodeWithText("You already have this rule", substring = true).assertDoesNotExist()
        }
    }

    private val email = OutgoingDraft("Gmail", DraftKind.EMAIL, DraftEdit("team@example.com", "Penang trip plan", "Hi all"), allowChoices = listOf("team@example.com"))

    @Test
    fun aDraftIsChangedBeforeItIsSent() = runComposeUiTest {
        val answers = mutableListOf<String>()
        val ask = MessagePart.Ask("Send it?", approval = true, actions = approval.actions, draft = email)
        show { DraftCard(ask, email, CardAccess.OPEN, null, { DraftFormState(email) }, { answers += it }) }
        onNodeWithText("Gmail draft").assertExists()
        onNodeWithContentDescription("To").performTextReplacement("team@")
        onNodeWithText("Send").assertIsNotEnabled()
        onNodeWithContentDescription("To").performTextReplacement("aina@example.com")
        onNodeWithContentDescription("Message").performTextReplacement("Hi Aina")
        onNodeWithText("Always allow sending to team@example.com").performClick()
        onNodeWithText("Send").performClick()
        assertEquals(
            """{"outgoingDraft":{"kind":"email","to":"aina@example.com","subject":"Penang trip plan","body":"Hi Aina"},"alwaysAllow":["team@example.com"]}""",
            answers.single(),
        )
        onNodeWithText("Discard").performClick()
        assertEquals("deny", answers.last())
    }

    @Test
    fun anAnsweredDraftShowsWhatWentAndTakesNoChange() = runComposeUiTest {
        show { DraftCard(MessagePart.Ask("Send it?", approval = true, answered = true, answer = "allow", draft = email), email, CardAccess.CLOSED, null, { DraftFormState(email) }, {}) }
        onNodeWithText("Hi all").assertExists()
        onNodeWithText("Approved").assertExists()
        onNodeWithText("Send").assertDoesNotExist()
        onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun aQuestionSendsTheOptionAndPointsToTheComposer() = runComposeUiTest {
        val answers = ask(question)
        onNodeWithText("Or type your own answer below.").assertExists()
        onNodeWithText("Seven Terraces").performClick()
        assertEquals(listOf("b1"), answers)
    }

    /** The size, line height and colour the words [text] are drawn with. */
    private fun ComposeUiTest.drawn(text: String): Triple<Float, Float, Color> {
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        return with(layouts.single().layoutInput.style) { Triple(fontSize.value, lineHeight.value, color) }
    }

    private fun ComposeUiTest.on(form: Nadi2FormFactor, width: Dp = 390.dp, content: @Composable () -> Unit): Nadi2Colors {
        lateinit var colors: Nadi2Colors
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                colors = Nadi2Theme.colors
                Box(Modifier.width(width)) { content() }
            }
        }
        waitForIdle()
        return colors
    }

    private val noted = question.copy(detail = "Both are by the sea.")

    @Test
    fun aQuestionIsReadAtOneSizeOnAComputer() = runComposeUiTest {
        val colors = on(Nadi2FormFactor.DESKTOP) { AskCard(noted, CardAccess.OPEN, null, {}, {}) }
        for (words in listOf("Which hotel?", "Both are by the sea.", "Areca")) assertEquals(Triple(15f, 22f, colors.foreground), drawn(words), words)
        assertEquals(Triple(13f, 18f, colors.mutedForeground), drawn("Or type your own answer below."))
    }

    @Test
    fun aQuestionIsReadAtOneSizeOnAPhone() = runComposeUiTest {
        val colors = on(Nadi2FormFactor.TOUCH) { AskCard(noted, CardAccess.OPEN, null, {}, {}) }
        for (words in listOf("Which hotel?", "Both are by the sea.", "Areca")) assertEquals(Triple(16f, 21f, colors.foreground), drawn(words), words)
        assertEquals(Triple(14f, 18f, colors.mutedForeground), drawn("Or type your own answer below."))
    }

    @Test
    fun anApprovalReadsAsAQuestionAndItsCommandStaysCode() = runComposeUiTest {
        val colors = on(Nadi2FormFactor.DESKTOP) { AskCard(approval.copy(readOutsideContent = true), CardAccess.OPEN, null, {}, {}) }
        assertEquals(Triple(15f, 22f, colors.foreground), drawn("Allow Gmail send email?"))
        assertEquals(Triple(12f, 18f, colors.foreground), drawn("To: team@example.com"))
    }

    @Test
    fun otherCardsKeepTheirShortQuietLine() = runComposeUiTest {
        val colors = on(Nadi2FormFactor.DESKTOP) { CardShell(Nadi2Icons.Plug, "Trip docs", "docs.example.com") {} }
        assertEquals(Triple(14f, 20f, colors.foreground), drawn("Trip docs"))
        assertEquals(Triple(12f, 16f, colors.mutedForeground), drawn("docs.example.com"))
    }

    @Test
    fun aLongQuestionShowsAllOfItsWords() = runComposeUiTest {
        val long = (1..60).joinToString("\n") { "Line $it of what there is to know" }
        on(Nadi2FormFactor.DESKTOP) { Box(Modifier.verticalScroll(rememberScrollState())) { AskCard(question.copy(detail = long), CardAccess.OPEN, null, {}, {}) } }
        assertTrue(onNodeWithText(long).getUnclippedBoundsInRoot().height >= 22.dp * 60)
    }

    @Test
    fun aLetterStaysBesideTheFirstLineOfAWrappedOption() {
        val long = "Merge all of them once the checks have passed, and tell the team in the group chat when it is done"
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            on(form, 320.dp) { AskCard(question.copy(actions = listOf(AskAction("a1", long), AskAction("b1", "Not now"))), CardAccess.OPEN, null, {}, {}) }
            val line = if (form == Nadi2FormFactor.DESKTOP) 22.dp else 21.dp
            for ((n, words) in listOf(long, "Not now").withIndex()) {
                val option = onNodeWithText(words, useUnmergedTree = true).getUnclippedBoundsInRoot()
                val letter = onAllNodesWithTag(OPTION_LETTER_TAG, useUnmergedTree = true)[n].getUnclippedBoundsInRoot()
                assertEquals((option.top + line / 2).value, (letter.top + letter.height / 2).value, 0.6f, "$form $words")
                if (words == long) assertTrue(option.height >= line * 2, "wraps")
            }
        }
    }

    private val focus = MessagePart.Choice("What do you want me on first?", listOf(ChoiceOption("day", "A", "Day-to-day work"), ChoiceOption("inbox", "B", "Inbox & email")))

    @Test
    fun aChoiceIsMadeWithATap() = runComposeUiTest {
        val chosen = mutableListOf<String>()
        show { ChoiceCard(focus, CardAccess.OPEN, null, { chosen += it }, { chosen += "dismissed" }) }
        onNodeWithText("What do you want me on first?").assertExists()
        onNodeWithText("Inbox & email").performClick()
        onNodeWithContentDescription("Dismiss").performClick()
        assertEquals(listOf("inbox", "dismissed"), chosen)
    }

    @Test
    fun aChoiceBeingSentTakesNoOther() = runComposeUiTest {
        show { ChoiceCard(focus, CardAccess.OPEN, CardSend("inbox"), {}, {}) }
        onNodeWithText("Sending", substring = true).assertExists()
        onNodeWithText("Day-to-day work").assertIsNotEnabled()
        onNodeWithContentDescription("Dismiss").assertDoesNotExist()
    }

    @Test
    fun aFailedChoiceSaysSoUntilTheServerHasTheAnswer() = runComposeUiTest {
        val failed = CardSend("inbox", CardError.Offline)
        var choice by mutableStateOf(focus)
        show { ChoiceCard(choice, CardAccess.OPEN, failed, {}, {}) }
        onNodeWithText("Not sent. Check your connection and try again.").assertExists()
        choice = focus.copy(answerId = "inbox")
        onNodeWithText("Not sent. Check your connection and try again.").assertDoesNotExist()
    }

    @Test
    fun anAppToConnectOffersItUntilConnected() = runComposeUiTest {
        var opened = 0
        var app by mutableStateOf(MessagePart.AppConnect("Notion", appId = "notion"))
        show { AppConnectCard(app, { opened++ }) }
        onNodeWithText("Docs, wikis and databases").assertExists()
        onNodeWithText("Connect").performClick()
        assertEquals(1, opened)
        app = MessagePart.AppConnect("Gmail", "Read and send email.", connected = true)
        onNodeWithText("Read and send email.").assertExists()
        onNodeWithText("Connected").assertExists()
        onNodeWithText("Connect").assertDoesNotExist()
    }

    @Test
    fun anAnsweredChoiceIsMarkedAndTakesNoOther() = runComposeUiTest {
        val chosen = mutableListOf<String>()
        show { ChoiceCard(focus.copy(answerId = "inbox"), CardAccess.OPEN, null, { chosen += it }, {}) }
        onNodeWithText("Inbox & email").assertIsSelected().assertIsNotEnabled()
        onNodeWithText("Day-to-day work").assertIsNotSelected().assertIsNotEnabled().performClick()
        onNodeWithContentDescription("Dismiss").assertDoesNotExist()
        assertEquals(emptyList(), chosen)
    }

    @Test
    fun aTextQuestionIsAnsweredInTheComposerOrDismissed() = runComposeUiTest {
        val answers = ask(MessagePart.Ask("What is her name?"))
        onNodeWithText("Answer in the message box below.").assertExists()
        onNodeWithContentDescription("Dismiss").performClick()
        assertEquals(listOf("dismissed"), answers)
    }

    @Test
    fun aQuestionWithOptionsCanBeDismissed() = runComposeUiTest {
        val answers = ask(question)
        onNodeWithText("Or type your own answer below.").assertExists()
        onNodeWithContentDescription("Dismiss").performClick()
        assertEquals(listOf("dismissed"), answers)
    }

    @Test
    fun onlyAnOpenQuestionCanBeDismissed() {
        val typed = MessagePart.Ask("What is her name?")
        for (ask in listOf(question, typed)) {
            val closed = listOf(
                Triple(ask.copy(answered = true, answer = "a1"), CardAccess.OPEN, null),
                Triple(ask.copy(answered = true, dismissed = true), CardAccess.OPEN, null),
                Triple(ask.copy(answered = true, expired = true), CardAccess.OPEN, null),
                Triple(ask, CardAccess.OPEN, CardSend("")),
            ) + (CardAccess.entries - CardAccess.OPEN).map { Triple(ask, it, null) }
            for ((card, access, sent) in closed) runComposeUiTest {
                ask(card, access, sent)
                onNodeWithText(card.text).assertExists()
                onNodeWithContentDescription("Dismiss").assertDoesNotExist()
            }
        }
        for (permission in listOf(approval, approval.copy(instructionUpdate = true, newInstructions = "Be brief."))) runComposeUiTest {
            ask(permission)
            onNodeWithContentDescription("Dismiss").assertDoesNotExist()
        }
    }

    @Test
    fun aDismissalThatFailedSaysSoAndCanBePressedAgain() = runComposeUiTest {
        val answers = ask(question, sent = CardSend("", CardError.Offline))
        onNodeWithText("Not sent. Check your connection and try again.").assertExists()
        onNodeWithContentDescription("Dismiss").performClick()
        assertEquals(listOf("dismissed"), answers)
    }

    @Test
    fun whileSendingNothingElseCanBePressed() = runComposeUiTest {
        ask(approval, sent = CardSend("allow"))
        onNodeWithText("Allow once").assertIsNotEnabled()
        onNodeWithText("Sending").assertExists()
    }

    @Test
    fun aFailedAnswerSaysSoAndCanBePressedAgain() = runComposeUiTest {
        val answers = ask(approval, sent = CardSend("allow", CardError.Offline))
        onNodeWithText("Not sent. Check your connection and try again.").assertExists()
        onNodeWithText("Allow once").performClick()
        assertEquals(listOf("allow"), answers)
    }

    @Test
    fun anAnsweredApprovalShowsOnlyHowItEnded() = runComposeUiTest {
        ask(approval.copy(answered = true, answer = "allow"), access = CardAccess.CLOSED)
        onNodeWithText("Allowed once").assertExists()
        onNodeWithText("Deny").assertDoesNotExist()
        onNodeWithText("No longer active").assertDoesNotExist()
    }

    @Test
    fun aCardWhoseReplyEndedHasNoButtons() = runComposeUiTest {
        ask(approval, access = CardAccess.CLOSED)
        onNodeWithText("No longer active").assertExists()
        onNodeWithText("Allow once").assertDoesNotExist()
    }

    private val fields = listOf(
        ToolField.Text("title", "Title", null, true, null, 80, null),
        ToolField.Choice("remind", "Reminder", null, true, listOf("30" to "30 minutes before", "60" to "1 hour before"), null),
        ToolField.YesNo("call", "Add a video call", null, true, null),
    )

    private fun tool(status: ToolQuestionStatus = ToolQuestionStatus.PENDING, left: Int = 10) =
        MessagePart.ToolQuestion("Google Calendar", "Fill in the details.", fields, status, Clock.System.now() + left.minutes - 5.seconds)

    @Test
    fun aToolFormChecksThenSendsItsValues() = runComposeUiTest {
        val sent = mutableListOf<JsonObject?>()
        val form = ToolFormState(fields, TimeZone.UTC)
        show { ToolQuestionCard(tool(), CardAccess.OPEN, null, { form }, { sent += it }) }
        onNodeWithText("Google Calendar needs a few details").assertExists()
        onNodeWithText("Expires in 10 minutes").assertExists()

        onNodeWithText("Accept").performClick()
        onNodeWithText("Fill this in.").assertExists()
        assertEquals(0, sent.size)

        onNode(hasSetTextAction() and hasContentDescription("Title")).performTextReplacement("Dinner")
        onNodeWithText("Fill this in.").assertDoesNotExist()
        onNodeWithContentDescription("Reminder").performClick()
        onNodeWithText("1 hour before").performClick()
        onNodeWithText("Add a video call").performClick()
        onNodeWithText("Accept").performClick()
        assertEquals("""{"title":"Dinner","remind":"60","call":true}""", sent.single().toString())
        onNodeWithText("Fill this in.").assertDoesNotExist()
    }

    @Test
    fun aToolsQuestionIsAsLargeAsABots() = runComposeUiTest {
        val card = tool()
        val colors = on(Nadi2FormFactor.DESKTOP) { ToolQuestionCard(card, CardAccess.OPEN, null, { ToolFormState(card.fields, it) }, {}) }
        assertEquals(Triple(15f, 22f, colors.foreground), drawn(card.message))
    }

    @Test
    fun aToolFormCanBeDeclinedUnfilled() = runComposeUiTest {
        val sent = mutableListOf<JsonObject?>()
        show { ToolQuestionCard(tool(), CardAccess.OPEN, null, { ToolFormState(fields, it) }, { sent += it }) }
        onNodeWithText("Decline").performClick()
        assertEquals(listOf<JsonObject?>(null), sent)
    }

    /** Picks New Year's Day on a computer that writes dates as [localeTag] does. */
    private fun pickADate(localeTag: String, shown: String, picked: String) = withSystemDates(localeTag) {
        runComposeUiTest {
            val date = listOf(ToolField.Text("day", "Day", null, true, "date", 2000, "2026-12-13"))
            val form = ToolFormState(date, TimeZone.UTC)
            show { FixedDates { ToolQuestionCard(tool().copy(fields = date), CardAccess.OPEN, null, { form }, {}) } }
            onNodeWithText(shown).assertExists()
            onNodeWithContentDescription("Day").performClick()
            onNodeWithContentDescription("Next month").performClick()
            onNode(hasContentDescription(picked)).performClick()
            assertEquals("""{"day":"2027-01-01"}""", form.submit().toString())
        }
    }

    @Test
    fun aDateIsPickedFromTheCalendar() = pickADate("en-MY", shown = "Sun 13 Dec 2026", picked = "Fri 1 Jan 2027")

    @Test
    fun aDateIsWrittenTheAmericanWayOnAnAmericanComputer() = pickADate("en-US", shown = "Sun Dec 13, 2026", picked = "Fri Jan 1, 2027")

    @Test
    fun anExpiredOrDeclinedFormIsClosed() = runComposeUiTest {
        show {
            androidx.compose.foundation.layout.Column {
                ToolQuestionCard(tool(left = -1), CardAccess.OPEN, null, { ToolFormState(fields, it) }, {})
                ToolQuestionCard(tool(ToolQuestionStatus.DECLINED), CardAccess.CLOSED, null, { ToolFormState(fields, it) }, {})
            }
        }
        onNodeWithText("Expired").assertExists()
        onNodeWithText("Declined").assertExists()
        onNodeWithText("Accept").assertDoesNotExist()
    }

    @Test
    fun smallRules() {
        val now = Clock.System.now()
        assertEquals(1, minutesLeft(now + 5.seconds, now))
        assertEquals(10, minutesLeft(now + 10.minutes, now))
        assertEquals("b1", chosenOption(question.copy(answer = " seven terraces "))?.id)
        assertEquals(null, chosenOption(question.copy(answer = "somewhere else")))
        assertEquals("Sat 12 Dec 2026", formatDay(LocalDate(2026, 12, 12), ChatTimeLabels()))
    }
}
