package com.nadi2.client.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class FindInChatUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val commands = AppCommands()

    @AfterTest
    fun stop() = scope.cancel()

    private val bot = "\"botId\":\"${FakeChat.BOT}\","
    private val chat = FakeChat(
        listOf(
            FakeChat.message("m1", 1, "user", "Where should we stay?"),
            FakeChat.message("m2", 2, "bot", "George Town, and the **ferry** is close.", bot),
            FakeChat.message("m3", 3, "user", "Is the ferry running today?"),
            FakeChat.message("m4", 4, "bot", "Yes. The first ferry leaves at 6:30.", bot),
        ),
    )

    private fun ComposeUiTest.show() {
        val store = chat.store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                ChatScreen(store, row.header(), wide = true, onBack = {}, commands = commands)
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Where should we stay?").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun ComposeUiTest.field() = onNode(hasSetTextAction() and hasContentDescription("Find in chat"))

    private fun ComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun commandFOpensTheBarAndReturnStepsThroughTheMatches() = runComposeUiTest {
        show()
        field().assertDoesNotExist()
        commands.send(AppCommand.FindInChat)
        waitUntil(timeoutMillis = 5_000) { runCatching { field().assertExists() }.isSuccess }
        field().performTextInput("FERRY")
        waitForText("1/3")
        field().performKeyInput { pressKey(Key.Enter) }
        waitForText("2/3")
        field().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }
        waitForText("1/3")
        field().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }
        waitForText("3/3")
        onNodeWithContentDescription("Next match").performClick()
        waitForText("1/3")
    }

    @Test
    fun noMatchesIsSaidAndEscapeCloses() = runComposeUiTest {
        show()
        commands.send(AppCommand.FindInChat)
        waitUntil(timeoutMillis = 5_000) { runCatching { field().assertExists() }.isSuccess }
        field().performTextInput("bus")
        waitForText("No matches")
        field().performTextReplacement("first   ferry")
        waitForText("1/1")
        field().performKeyInput { pressKey(Key.Escape) }
        waitUntil(timeoutMillis = 5_000) { runCatching { field().assertDoesNotExist() }.isSuccess }
        onNodeWithText("Yes. The first ferry leaves at 6:30.").assertExists()
    }
}
