package com.nadi2.client.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalTestApi::class)
class CommandMenuUiTest {
    private val state = CommandMenuState().apply { open = true }
    private val done = mutableListOf<String>()
    private val bots = listOf("Writer" to "The note is ready.", "Researcher" to "Three sources.", "Travel planner" to "Your plan.")
        .map { (name, said) -> ChatRow(name, ChatRow.Kind.BOT, name, said, null, "#2A92FE", emptyList(), pinned = false, unread = false) }

    private fun ComposeUiTest.show() = setContent {
        Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
            CommandMenu(state, bots, listOf(MenuAction("Connect apps", Nadi2Icons.Blocks) { done += "connect" }, MenuAction("Settings: Models", Nadi2Icons.Settings) { done += "models" })) { done += it.id }
        }
    }

    private fun ComposeUiTest.field() = onNode(hasSetTextAction())

    @Test
    fun returnOpensWhatWasTypedAndClosesTheMenu() = runComposeUiTest {
        show()
        field().performTextInput("sources")
        onNodeWithText("Writer").assertDoesNotExist()
        field().performKeyInput { pressKey(Key.Enter) }
        assertEquals(listOf("Researcher"), done)
        assertFalse(state.open)
    }

    @Test
    fun theArrowsGoOnFromTheBotsToTheActionsAndRound() = runComposeUiTest {
        show()
        field().performClick()
        field().performKeyInput { repeat(3) { pressKey(Key.DirectionDown) } }
        field().performKeyInput { pressKey(Key.Enter) }
        state.open = true
        field().performClick()
        field().performKeyInput { pressKey(Key.DirectionUp) }
        field().performKeyInput { pressKey(Key.Enter) }
        assertEquals(listOf("connect", "models"), done)
    }

    @Test
    fun commandAndADigitPicksFromTheBotsListed() = runComposeUiTest {
        show()
        field().performTextInput("r")
        waitForIdle()
        state.pick(7)
        assertEquals(emptyList(), done)
        state.pick(1)
        assertEquals(listOf("Researcher"), done)
        assertFalse(state.open)
    }

    @Test
    fun theFieldHasTheCursorAsTheMenuOpens() = runComposeUiTest {
        show()
        waitForIdle()
        field().assertIsFocused()
    }

    @Test
    fun nothingFoundSaysSo() = runComposeUiTest {
        show()
        field().performTextInput("zzz")
        onNodeWithText("No results").assertExists()
        field().performKeyInput { pressKey(Key.Enter) }
        assertEquals(emptyList(), done)
    }

    @Test
    fun aClickRunsAnAction() = runComposeUiTest {
        show()
        onNodeWithText("Connect apps").performClick()
        assertEquals(listOf("connect"), done)
    }
}
