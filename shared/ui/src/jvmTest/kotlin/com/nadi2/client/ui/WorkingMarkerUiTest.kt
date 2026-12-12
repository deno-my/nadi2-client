package com.nadi2.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class WorkingMarkerUiTest {
    @Test
    fun workingStandsInForTheLastMessageUntilTheBotIsDone() = runComposeUiTest {
        var working by mutableStateOf(true)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                ChatRowItem("Nadi", "Your plan is ready", "09:40", unread = false, working = working) {}
            }
        }
        onNodeWithText("Working", useUnmergedTree = true).assertExists()
        onNodeWithText("Your plan is ready", useUnmergedTree = true).assertDoesNotExist()

        working = false
        onNodeWithText("Working", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Your plan is ready", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aPinnedBotSaysItIsWorkingToScreenReaders() = runComposeUiTest {
        fun row(id: String, name: String, unread: Boolean, working: Boolean) =
            ChatRow(id, ChatRow.Kind.BOT, name, "", null, "#2A92FE", emptyList(), pinned = true, unread = unread, working = working)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Column { PinnedChats(listOf(row("a", "Nadi", unread = false, working = true), row("b", "Writer", unread = true, working = true), row("c", "Travel", unread = false, working = false)), selected = null, onOpenChat = {}) }
            }
        }
        fun says(state: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)
        onNodeWithText("Nadi").assert(says("Pinned, working"))
        onNodeWithText("Writer").assert(says("Pinned, unread, working"))
        onNodeWithText("Travel").assert(says("Pinned"))
    }
}
