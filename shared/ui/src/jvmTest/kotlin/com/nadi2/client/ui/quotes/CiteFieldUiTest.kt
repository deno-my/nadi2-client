package com.nadi2.client.ui.quotes

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.text.TextRange
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** SPIKE: the inline quote chips in a real BasicTextField, driven with key events. */
@OptIn(ExperimentalTestApi::class)
class CiteFieldUiTest {
    private val field = "Message Travel planner"
    private val mac = System.getProperty("os.name").startsWith("Mac")

    private fun ComposeUiTest.start(state: TextFieldState, draft: CiteDraft) {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { CiteSpikeScreen(state, draft) }
        }
    }

    private fun ComposeUiTest.input(): SemanticsNodeInteraction = onNodeWithContentDescription(field)

    private fun ComposeUiTest.clickCite(n: Int) {
        val buttons = onAllNodesWithText("Cite")
        buttons[n].performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.onAllNodesWithText(text: String) = onAllNodes(androidx.compose.ui.test.hasText(text, substring = false))

    @Test
    fun typedAnswersFollowTheirChipsAndSerialiseInTextOrder() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        input().performTextInput("Two things.")
        clickCite(0)
        input().performTextInput("Can we make it 9?")
        clickCite(1)
        input().performTextInput("Is there somewhere quieter?")
        val sent = draft.serialise(state.text)
        assertEquals("Two things.", sent.text)
        assertEquals(listOf(SpikePassages[0].second, SpikePassages[1].second), sent.quotes.map { it.passage })
        assertEquals(listOf("Can we make it 9?", "Is there somewhere quieter?"), sent.quotes.map { it.answer })
        // Both chips are drawn.
        assertEquals(2, onAllNodesWithContentDescription("Cite:", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun arrowKeysStepOverAChipAsOneCharacter() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        clickCite(0)
        input().performTextInput("ok")
        val chipAt = state.text.indexOfFirst(::isChipChar)
        input().performKeyInput { pressKey(Key.DirectionLeft); pressKey(Key.DirectionLeft) }
        assertEquals(TextRange(chipAt + 1), state.selection)
        input().performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(TextRange(chipAt), state.selection, "one Left crosses the whole chip")
        input().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.DirectionRight) } }
        assertEquals(TextRange(chipAt, chipAt + 1), state.selection, "Shift-Right selects the chip whole")
    }

    @Test
    fun backspaceRightAfterAChipRemovesIt() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        input().performTextInput("lead")
        clickCite(0)
        assertEquals(1, draft.chipCount(state.text))
        input().performKeyInput { pressKey(Key.Backspace) }
        assertEquals(0, draft.chipCount(state.text))
        assertEquals("lead ", state.text.toString())
        assertEquals(0, onAllNodesWithContentDescription("Cite:", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun theChipsXRemovesItAndKeepsTheAnswer() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        clickCite(0)
        input().performTextInput("answer")
        onNodeWithContentDescription("Remove cited passage").performClick()
        waitForIdle()
        assertEquals("answer", state.text.toString())
        assertEquals(0, draft.chipCount(state.text))
    }

    @Test
    fun tappingAChipOpensThePassageWithRemove() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        clickCite(1)
        input().performTextInput("answer")
        onNodeWithContentDescription("Cite:", substring = true).performTouchInput { click(center.copy(x = left + 30f)) }
        waitForIdle()
        // The chip's label and the popover both hold the passage.
        assertEquals(2, onAllNodesWithText(SpikePassages[1].second.text).fetchSemanticsNodes().size)
        onNodeWithText("Show in chat").assertExists()
        onNodeWithText("Remove").performClick()
        waitForIdle()
        assertEquals("answer", state.text.toString())
    }

    @Test
    fun selectAllAndDeleteClearsChipsAndText() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        input().performTextInput("a")
        clickCite(0)
        input().performTextInput("b")
        clickCite(2)
        input().performTextInput("c")
        input().performKeyInput {
            withKeyDown(if (mac) Key.MetaLeft else Key.CtrlLeft) { pressKey(Key.A) }
            pressKey(Key.Backspace)
        }
        assertEquals("", state.text.toString())
        assertEquals(CitedMessage("", emptyList()), draft.serialise(state.text))
    }

    @Test
    fun pastedTextWithForeignChipCharactersIsCleaned() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        clickCite(0)
        input().performTextInput("x\uE123y")
        assertEquals(1, draft.chipCount(state.text))
        assertEquals("xy", draft.serialise(state.text).quotes.single().answer)
    }

    @Test
    fun anAnswerStopsAt500WithACounter() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        clickCite(0)
        input().performTextInput("a".repeat(460))
        onNodeWithText("460/500").assertExists()
        input().performTextInput("a".repeat(40))
        onNodeWithText("500/500").assertExists()
        input().performTextInput("b")
        input().performKeyInput { pressKey(Key.Z) }
        assertEquals(500, draft.spans(state.text).single().answerLength, "typing past 500 is blocked")
        assertTrue('b' !in state.text && 'z' !in state.text)
    }
}
