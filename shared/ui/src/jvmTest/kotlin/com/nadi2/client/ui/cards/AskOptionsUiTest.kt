package com.nadi2.client.ui.cards

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.AskAction
import com.nadi2.client.data.thread.AskPicks
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.waitFor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Questions with options: one answer or several, and the person's own words in "Something else". */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class, InternalComposeUiApi::class)
class AskOptionsUiTest {
    @BeforeTest
    fun mainThread() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun noMainThread() = Dispatchers.resetMain()

    private val several = MessagePart.Ask("What should I plan?", multiple = true, actions = listOf(AskAction("a", "Old town"), AskAction("b", "Penang Hill"), AskAction("c", "Hawker lunch")))
    private val single = several.copy(multiple = false)
    private val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)

    private var ask by mutableStateOf(several)
    private var sent by mutableStateOf<CardSend?>(null)
    private var access by mutableStateOf(CardAccess.OPEN)
    private val answers = mutableListOf<Any>()
    private val form = AskFormState()

    private fun card(question: MessagePart.Ask, device: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        ask = question
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = device) {
                AskCard(ask, access, sent, { answers += it }, { answers += "dismissed" }, formOf = { form }, onPicks = { answers += it })
            }
        }
        test()
    }

    private fun ComposeUiTest.keys(keys: List<Key>) = keys.forEach { key -> onRoot().performKeyInput { pressKey(key) }; waitForIdle() }

    @Test
    fun sendSendsWhatIsPickedInTheOrderOfTheOptions() = card(several) {
        onNodeWithText("Send").assertIsNotEnabled()
        onNodeWithText("Hawker lunch").performClick()
        onNodeWithText("Send").performClick()
        onNodeWithText("Old town").performClick()
        onNodeWithText("Send").performClick()
        onNodeWithText("Old town").performClick()
        onNodeWithText("Hawker lunch").performClick()
        onNodeWithText("Send").assertIsNotEnabled()
        assertEquals(listOf<Any>(AskPicks(listOf("c")), AskPicks(listOf("a", "c"))), answers)
    }

    @Test
    fun ownWordsGoWithThePicksOrAlone() = card(several) {
        onNodeWithText("Old town").performClick()
        onNodeWithText("Send").assertIsEnabled()
        onNodeWithText("Something else").performClick()
        onNodeWithText("Send").assertIsNotEnabled()
        onNodeWithContentDescription("Your answer").assertIsFocused().performTextInput("   ")
        onNodeWithText("Send").assertIsNotEnabled()
        onNodeWithContentDescription("Your answer").performTextReplacement(" Kites ")
        onNodeWithText("Send").performClick()
        onNodeWithText("Old town").performClick()
        onNodeWithText("Send").performClick()
        assertEquals(listOf<Any>(AskPicks(listOf("a"), "Kites"), AskPicks(emptyList(), "Kites")), answers)
    }

    @Test
    fun aScreenReaderHearsCheckboxes() = card(several) {
        for (words in listOf("Old town", "Penang Hill", "Hawker lunch", "Something else")) onNodeWithText(words).assert(checkbox).assertIsOff()
        onNodeWithText("Penang Hill").performClick()
        onNodeWithText("Penang Hill").assertIsOn()
        ask = several.copy(answered = true, answer = "Old town, Kites", selectedIds = listOf("a"), otherAnswer = "Kites")
        onNodeWithText("Old town").assert(checkbox).assertIsOn().assertIsNotEnabled()
        onNodeWithText("Penang Hill").assertIsOff()
        onNodeWithText("Kites").assert(checkbox).assertIsOn()
    }

    @Test
    fun theKeyboardPicksTypesAndSends() = card(several) {
        // The X comes first.
        keys(listOf(Key.Tab, Key.Tab, Key.Spacebar))
        onNodeWithText("Old town").assertIsFocused().assertIsOn()
        keys(listOf(Key.Tab, Key.Enter))
        onNodeWithText("Penang Hill").assertIsOn()
        keys(listOf(Key.Tab, Key.Tab, Key.Spacebar))
        onNodeWithContentDescription("Your answer").assertIsFocused().performTextInput("Kites")
        keys(listOf(Key.Enter))
        assertEquals(listOf<Any>(AskPicks(listOf("a", "b"), "Kites")), answers)
        keys(listOf(Key.Escape))
        onNodeWithContentDescription("Your answer").assertDoesNotExist()
        onNodeWithText("Something else").assertIsFocused().assertIsOff()
        keys(listOf(Key.Tab, Key.Enter))
        assertEquals(AskPicks(listOf("a", "b")), answers.last())
    }

    @Test
    fun aFailedSendKeepsThePicksAndTheWords() = card(several) {
        onNodeWithText("Penang Hill").performClick()
        onNodeWithText("Something else").performClick()
        onNodeWithContentDescription("Your answer").performTextInput("Kites")
        val words = AskPicks(listOf("b"), "Kites")
        sent = CardSend(words.json().toString())
        onNodeWithText("Sending").assertExists()
        onNodeWithText("Penang Hill").assertIsOn().assertIsNotEnabled()
        // The reply gets going before the chat has the answer.
        access = CardAccess.BUSY
        onNodeWithText("Penang Hill").assertIsOn()
        access = CardAccess.OPEN
        sent = CardSend(words.json().toString(), CardError.Offline)
        onNodeWithText("Not sent. Check your connection and try again.").assertExists()
        onNodeWithText("Penang Hill").assertIsOn()
        onNodeWithText("Send").performClick()
        assertEquals(listOf<Any>(words), answers)
    }

    @Test
    fun anAnswerFromAnotherDeviceTakesThePlaceOfWhatWasPicked() = card(several) {
        onNodeWithText("Penang Hill").performClick()
        onNodeWithText("Something else").performClick()
        ask = several.copy(answered = true, answer = "Hawker lunch", selectedIds = listOf("c"))
        onNodeWithText("Hawker lunch").assertIsOn()
        onNodeWithText("Penang Hill").assertIsOff()
        for (gone in listOf("Something else", "Send", "Answered", "Answered: Hawker lunch")) onNodeWithText(gone).assertDoesNotExist()
        onNodeWithContentDescription("Dismiss").assertDoesNotExist()
    }

    @Test
    fun aQuestionClosedWithoutAnAnswerTakesNone() {
        for (question in listOf(single, several)) for ((closed, says) in listOf(question.copy(answered = true, dismissed = true) to "Dismissed", question.copy(answered = true, expired = true) to "Expired")) card(closed) {
            onNodeWithText(says).assertExists()
            onNodeWithText("Something else").assertDoesNotExist()
            onNodeWithText("Send").assertDoesNotExist()
        }
        for (shut in CardAccess.entries - CardAccess.OPEN - CardAccess.BUSY) {
            access = shut
            card(several) {
                onNodeWithText("Old town").assertIsNotEnabled()
                onNodeWithText("Send").assertDoesNotExist()
            }
        }
    }

    @Test
    fun oneAnswerIsSentAsTextAtOnceAndOwnWordsFromTheirRow() = card(single) {
        onNodeWithText("Or type your own answer below.").assertDoesNotExist()
        onNodeWithText("Penang Hill").performClick()
        onNodeWithText("Something else").performClick()
        onNodeWithContentDescription("Send").assertIsNotEnabled()
        onNodeWithContentDescription("Something else").assertIsFocused().performTextInput(" The 3 PM one ")
        onNodeWithContentDescription("Dismiss").assertExists()
        onNodeWithContentDescription("Send").assertIsEnabled().performClick()
        onNodeWithContentDescription("Something else").performClick()
        keys(listOf(Key.Enter))
        assertEquals(listOf<Any>("b", "The 3 PM one", "The 3 PM one"), answers)

        sent = CardSend("The 3 PM one")
        onNodeWithText("Sending").assertExists()
        sent = CardSend("The 3 PM one", CardError.Offline)
        onNodeWithText("Not sent. Check your connection and try again.").assertExists()
        onNode(hasSetTextAction()).assertTextEquals(" The 3 PM one ", includeEditableText = true)

        ask = single.copy(answered = true, answer = "The 3 PM one")
        onNodeWithText("The 3 PM one").assertIsSelected()
        onNodeWithText("Old town").assertIsNotSelected()
        onNodeWithText("Answered: The 3 PM one").assertDoesNotExist()
    }

    @Test
    fun theFieldOfOneAnswerClosesWithEscapeAndWhenLeftEmpty() = card(single) {
        onNodeWithText("Something else").performClick()
        onNodeWithContentDescription("Something else").performTextInput("No")
        keys(listOf(Key.Escape))
        onNode(hasSetTextAction()).assertDoesNotExist()
        onNodeWithText("Something else").assertIsFocused()
        keys(listOf(Key.Spacebar))
        onNodeWithContentDescription("Something else").assertIsFocused()
        assertEquals("", form.words.text.toString())
        keys(listOf(Key.Tab))
        onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals(emptyList(), answers)
    }

    @Test
    fun aReplyInTheChatIsNotRepeatedOnTheCard() = card(single.copy(answered = true, answer = "Neither", answeredByMessage = true)) {
        onNodeWithText("Answered").assertExists()
        onNodeWithText("Neither").assertDoesNotExist()
    }

    /** On a phone the message box lies over the end of the chat, and with the keyboard open both are over where the field was. */
    @Test
    fun theFieldStaysInSightOverAPhonesKeyboardAndTheMessageBox() {
        for (multiple in listOf(true, false)) for (after in listOf(0, 1, 6)) {
            val keyboard = mutableIntStateOf(0)
            val insets = object : PlatformWindowInsets {
                override val ime = PlatformInsets(getBottom = { keyboard.intValue })
            }
            val block = """{"kind":"ask","text":"What should I plan?","status":"pending","multiple":$multiple,"actions":[{"id":"a","label":"Old town"},{"id":"b","label":"Penang Hill"}]}"""
            val lines = (1..after).joinToString("") { """,{"id":"n$it","threadId":"t","seq":${it + 1},"role":"bot","botId":"a","runId":"r0","createdAt":"2026-12-24T02:0$it:00.000Z","blocks":[{"kind":"text","text":"Line number $it"}]}""" }
            val home = FakeHome().apply {
                answer(
                    "/thread",
                    """{"threadId":"t","botId":"a","userId":"me","cursor":5,"olderCursor":null,"messages":[{"id":"m1","threadId":"t","seq":1,"role":"bot","botId":"a","runId":"r1","createdAt":"2026-12-24T01:00:00.000Z","blocks":[$block]}$lines],""" +
                        """"activeRuns":[{"id":"r1","userId":"me","botId":"a","threadId":"t","taskId":"k","status":"waiting_input","trigger":"user","createdAt":"2026-12-24T01:00:00.000Z"}]}""",
                )
            }
            home.open(Nadi2FormFactor.TOUCH, shown = "What should I plan?", around = { screen -> CompositionLocalProvider(LocalPlatformWindowInsets provides insets) { screen() } }) {
                waitFor("Something else")
                onNodeWithText("Something else").performClick()
                waitForIdle()
                keyboard.intValue = 300
                waitForIdle()
                val name = if (multiple) "Your answer" else "Something else"
                val field = onNode(hasSetTextAction() and hasContentDescription(name)).getUnclippedBoundsInRoot()
                val box = onNode(hasSetTextAction() and hasContentDescription("Message Writer")).getUnclippedBoundsInRoot()
                assertTrue(field.top > 65.dp && field.bottom < box.top, "several: $multiple, $after after it: $field is over $box")
                if (multiple) assertTrue(onNodeWithText("Send").getUnclippedBoundsInRoot().bottom < box.top, "Send is in sight, $after after it")
            }
        }
    }
}
