package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ReactionCount
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.LocalMessageActions
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.components.MessageActions
import com.nadi2.client.ui.components.REACTION_ROW_TAG
import com.nadi2.client.ui.components.ReactionChips
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ReactionsUiTest {
    private val sent = mutableListOf<String>()

    private fun ComposeUiTest.show(form: Nadi2FormFactor, content: @Composable () -> Unit) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = form) { Box(Modifier.width(700.dp)) { content() } }
    }

    private fun ComposeUiTest.reply(form: Nadi2FormFactor, actions: MessageActions) = show(form) {
        CompositionLocalProvider(LocalMessageActions provides actions) { BotBubble(copyText = "Take the early ferry") { MarkdownContent("Take the early ferry") } }
    }

    @Test
    fun theMenuOffersTheSixEmojiAndSendsThePickedOne() = runComposeUiTest {
        reply(Nadi2FormFactor.DESKTOP, MessageActions(onReact = { sent += it }))
        onNodeWithText("Take the early ferry").performMouseInput { rightClick() }
        onNodeWithTag(REACTION_ROW_TAG).assertExists()
        for (emoji in listOf("👍", "👎", "❤️", "😂", "🎉", "😮")) onNodeWithContentDescription("React with $emoji").assertExists()
        onNodeWithContentDescription("React with 🎉").performClick()
        assertEquals(listOf("🎉"), sent)
        onNodeWithTag(MENU_TAG).assertDoesNotExist()
    }

    @Test
    fun anEmojiThePersonHasIsLitAndTakesItBack() = runComposeUiTest {
        reply(Nadi2FormFactor.TOUCH, MessageActions(onReact = { sent += it }, reacted = setOf("👍")))
        onNodeWithText("Take the early ferry").performTouchInput { longClick() }
        onNodeWithContentDescription("Take back your 👍").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).performClick()
        assertEquals(listOf("👍"), sent)
    }

    @Test
    fun withoutReactionsTheMenuHasNoEmoji() = runComposeUiTest {
        reply(Nadi2FormFactor.DESKTOP, MessageActions())
        onNodeWithText("Take the early ferry").performMouseInput { rightClick() }
        onNodeWithText("Copy").assertExists()
        onNodeWithTag(REACTION_ROW_TAG).assertDoesNotExist()
    }

    @Test
    fun aChipTogglesThePersonsOwnEmoji() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH) {
            ReactionChips(listOf(ReactionCount("👍", 2, mine = true), ReactionCount("🎉", 1)), end = false, onReact = { sent += it })
        }
        onNodeWithContentDescription("👍, 2 reactions").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "You reacted")).performClick()
        onNodeWithContentDescription("🎉, 1 reaction").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false)).performClick()
        assertEquals(listOf("👍", "🎉"), sent)
    }
}
