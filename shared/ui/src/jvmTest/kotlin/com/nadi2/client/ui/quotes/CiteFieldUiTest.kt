package com.nadi2.client.ui.quotes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ComposeUiTest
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Quoted passages as chips in a real text field, driven with key events. */
@OptIn(ExperimentalTestApi::class)
class CiteFieldUiTest {
    private val field = "Message Travel planner"
    private val mac = System.getProperty("os.name").startsWith("Mac")
    private val passages = listOf(
        Passage("Start at the Clan Jetties at 8 AM, before the heat and the tour buses.", "m1", "Travel planner, 9:41 AM"),
        Passage("Nasi kandar at Line Clear on Penang Road. The queue moves fast after 1 PM.", "m1", "Travel planner, 9:41 AM"),
        Passage("Take the funicular up Penang Hill for sunset.", "m2", "Travel planner, 9:44 AM"),
    )
    private var refused = 0
    private var shown: Passage? = null
    private var shared: String? = null

    @Suppress("DEPRECATION")
    private val clipboard = object : ClipboardManager {
        override fun getText(): AnnotatedString? = shared?.let(::AnnotatedString)
        override fun setText(annotatedString: AnnotatedString) {
            shared = annotatedString.text
        }
    }

    @Suppress("DEPRECATION")
    private fun ComposeUiTest.start(state: TextFieldState, draft: CiteDraft) {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                val focus = remember { FocusRequester() }
                Column(Modifier.padding(top = 300.dp)) {
                    for (passage in passages) BasicText("Cite", Modifier.clickable { citeInto(state, draft, passage); focus.requestFocus() })
                    CompositionLocalProvider(LocalClipboardManager provides clipboard) {
                        CiteTextField(state, draft, field, Modifier.focusRequester(focus), onShowInChat = { shown = it }, onTooLong = { refused++ })
                    }
                }
            }
        }
    }

    private fun ComposeUiTest.input(): SemanticsNodeInteraction = onNode(androidx.compose.ui.test.hasSetTextAction())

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
        assertEquals(passages.take(2).map { it.text }, sent.quotes.map { it.text })
        assertEquals(listOf("Can we make it 9?", "Is there somewhere quieter?"), sent.quotes.map { it.comment })
        // Both chips are drawn.
        assertEquals(2, onAllNodesWithContentDescription("Quote:", substring = true).fetchSemanticsNodes().size)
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
        assertEquals(0, onAllNodesWithContentDescription("Quote:", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun theChipsXRemovesItAndKeepsTheAnswer() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        clickCite(0)
        input().performTextInput("answer")
        onNodeWithContentDescription("Remove quote").performClick()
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
        onNodeWithContentDescription("Quote:", substring = true).performTouchInput { click(center.copy(x = left + 30f)) }
        waitForIdle()
        // The chip's label and the popover both hold the passage.
        assertEquals(2, onAllNodesWithText(passages[1].text).fetchSemanticsNodes().size)
        onNodeWithText("Show in chat").performClick()
        assertEquals(passages[1], shown)
        onNodeWithContentDescription("Quote:", substring = true).performTouchInput { click(center.copy(x = left + 30f)) }
        waitForIdle()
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
        assertEquals("xy", draft.serialise(state.text).quotes.single().comment)
    }

    @Test
    fun anAnswerStopsAt500() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        clickCite(0)
        input().performTextInput("a".repeat(460))
        input().performTextInput("a".repeat(40))
        input().performTextInput("b")
        input().performKeyInput { pressKey(Key.Z) }
        assertEquals(500, draft.spans(state.text).single().answerLength, "typing past 500 is blocked")
        assertTrue('b' !in state.text && 'z' !in state.text)
        assertTrue(refused > 0)
    }

    @Test
    fun aScreenReaderIsToldHowManyQuotesTheFieldHolds() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        onNodeWithContentDescription(field).assertExists()
        clickCite(0)
        onNodeWithContentDescription("$field, 1 quote").assertExists()
        clickCite(1)
        onNodeWithContentDescription("$field, 2 quotes").assertExists()
    }

    @Test
    fun cuttingSharesQuotesAndPastingBackKeepsTheChip() = runDesktopComposeUiTest(1280, 800) {
        val state = TextFieldState()
        val draft = CiteDraft()
        start(state, draft)
        clickCite(2)
        input().performTextInput("late?")
        val before = state.text.toString()
        input().performKeyInput {
            withKeyDown(if (mac) Key.MetaLeft else Key.CtrlLeft) { pressKey(Key.A); pressKey(Key.X) }
        }
        waitForIdle()
        assertEquals("> ${passages[2].text}\n\nlate?", shared)
        assertEquals("", state.text.toString())
        // As the platform pastes it: the shared text, put in at once.
        input().performTextInput(shared!!)
        assertEquals(before, state.text.toString())
        // Again, with the chip still there, it goes in as words.
        input().performTextInput(shared!!)
        assertEquals(1, draft.chipCount(state.text))
        assertTrue("> ${passages[2].text}" in state.text)
    }
}
