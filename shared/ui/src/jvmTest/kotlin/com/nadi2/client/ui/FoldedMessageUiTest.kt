package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.height
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.namedBots
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.userBubbleColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A long message of the person's own, such as a meeting's transcript, folds after twelve lines. */
@OptIn(ExperimentalTestApi::class)
class FoldedMessageUiTest {
    private fun lines(count: Int) = (1..count).joinToString("\n") { "Line $it" }

    private fun show(text: String, bots: List<ChatMember> = emptyList(), onOpenBot: (String) -> Unit = {}, test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) { UserBubble(text, userBubbleColors(Nadi2Theme.colors, "#2A92FE", false), tags = namedBots(text, bots, group = false), onOpenBot = onOpenBot) }
        }
        test()
    }

    @Test
    fun aLongOneFoldsAndOpens() = show(lines(26)) {
        val folded = onNodeWithText(lines(26)).getUnclippedBoundsInRoot().height
        onNodeWithText("Show more").performClick()
        val open = onNodeWithText(lines(26)).getUnclippedBoundsInRoot().height
        assertTrue(open > folded * 1.8f, "$folded then $open")
        onNodeWithText("Show less").performClick()
        assertTrue(onNodeWithText(lines(26)).getUnclippedBoundsInRoot().height == folded)
    }

    @Test
    fun twelveLinesDoNotFold() = show(lines(12)) { assertFalse(shows("Show more")) }

    @Test
    fun namesOfBotsInALongOneOpenThemFoldedAndNot() {
        val opened = mutableListOf<String>()
        val bots = listOf(ChatMember("w1", "Writer", "#2A92FE"), ChatMember("p", "Planner", "#2A92FE"))
        show("Ask @Writer\n" + lines(26) + "\nand @Planner", bots, { opened += it }) {
            onNodeWithContentDescription("@Writer").performClick()
            onNodeWithContentDescription("@Planner").assertIsNotDisplayed()
            onNodeWithText("Show more").performClick()
            onNodeWithContentDescription("@Writer").performClick()
            onNodeWithContentDescription("@Planner").performClick()
        }
        assertEquals(listOf("w1", "w1", "p"), opened)
    }
}
