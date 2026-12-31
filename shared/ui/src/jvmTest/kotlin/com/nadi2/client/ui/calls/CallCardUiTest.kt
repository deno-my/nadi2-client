package com.nadi2.client.ui.calls

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.ChatScreen
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.header
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** The card of a call the person made, in the chat. */
@OptIn(ExperimentalTestApi::class)
class CallCardUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val commands = AppCommands()
    private var jump by mutableStateOf<String?>(null)

    @AfterTest
    fun stop() = scope.cancel()

    private val bot = "\"botId\":\"${FakeChat.BOT}\","
    private val inCall = "\"callId\":\"c1\",\"runId\":\"r1\","
    private val typed = FakeChat.message("m1", 1, "user", "I will call you.")
    private fun end(title: String = "") =
        FakeChat.message("m4", 4, "bot", "", bot + "\"callId\":\"c1\",").replace("""{"kind":"text","text":""}""", """{"kind":"voice_call","callId":"c1","title":"$title","farewell":"","durationSeconds":252}""")
    private val said = listOf(FakeChat.message("m2", 2, "user", "Can we leave later?", inCall), FakeChat.message("m3", 3, "bot", "Yes. Check out is at **noon**.", bot + "\"runId\":\"r1\","))

    private fun ComposeUiTest.show(messages: List<String>, wide: Boolean = true) {
        val store = FakeChat(messages).store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = if (wide) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) {
                ChatScreen(store, row.header(), wide = wide, onBack = {}, commands = commands, jumpRequest = jump, onJumpHandled = { jump = null })
            }
        }
        waitFor("Phone call")
    }

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aCallIsACardThatOpensToItsWords() {
        for (wide in listOf(true, false)) runComposeUiTest {
            show(listOf(typed) + said + end(), wide)
            onNodeWithText("4:12", useUnmergedTree = true).assertExists()
            onNodeWithText("Can we leave later?", useUnmergedTree = true).assertExists()
            onNodeWithText("Yes. Check out is at noon.").assertDoesNotExist()
            onNodeWithText("Open Nadi Bot on the web to use this.").assertDoesNotExist()
            onNodeWithText("Call back").assertDoesNotExist()
            onNodeWithText("Phone call", substring = true).performClick()
            waitFor("Yes. Check out is at noon.")
            onNodeWithText("You").assertExists()
            onNodeWithText("Phone call", substring = true).performClick()
            onNodeWithText("Yes. Check out is at noon.").assertDoesNotExist()
        }
    }

    @Test
    fun theBotsTitleIsTheLineAndACallWithoutWordsDoesNotOpen() {
        runComposeUiTest {
            show(listOf(typed) + said + end("Late check out"))
            onNodeWithText("Late check out", useUnmergedTree = true).assertExists()
            onNodeWithText("Can we leave later?", useUnmergedTree = true).assertDoesNotExist()
            onNodeWithText("Phone call", substring = true).assertHasClickAction()
        }
        runComposeUiTest {
            show(listOf(typed, end()))
            onNodeWithText("Phone call").assertHasNoClickAction()
        }
    }

    @Test
    fun aJumpToWhatWasSaidOpensTheCard() = runComposeUiTest {
        show(listOf(typed) + said + end())
        jump = "m3"
        waitFor("Yes. Check out is at noon.")
    }

    @Test
    fun findingAWordOfTheCallOpensTheCard() = runComposeUiTest {
        show(listOf(typed) + said + end())
        commands.send(AppCommand.FindInChat)
        val field = hasSetTextAction() and hasContentDescription("Find in chat")
        waitUntil(timeoutMillis = 5_000) { onAllNodes(field).fetchSemanticsNodes().isNotEmpty() }
        onNode(field).performTextInput("noon")
        waitFor("Yes. Check out is at noon.")
        waitFor("1/1")
    }
}
