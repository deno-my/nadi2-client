package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.input.key.Key
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ChatScreenUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    @AfterTest
    fun stop() = scope.cancel()

    private fun ComposeUiTest.show(chat: FakeChat, wide: Boolean = true) {
        val store = chat.store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = if (wide) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) {
                ChatScreen(store, row.header(), wide = wide, onBack = {})
            }
        }
    }

    private fun ComposeUiTest.composer() = onNode(hasSetTextAction())

    private fun ComposeUiTest.startWork(chat: FakeChat) {
        composer().performTextInput("Plan my day")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithContentDescription("Stop").assertExists() }.isSuccess }
    }

    @Test
    fun sendAndStopAreBothThereWhileTheBotWorks() = runComposeUiTest {
        val chat = FakeChat()
        show(chat)
        startWork(chat)
        onNodeWithContentDescription("Send").assertIsNotEnabled()
        composer().performTextInput("And tomorrow")
        onNodeWithContentDescription("Send").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 2 }
        assertEquals("And tomorrow", chat.sent[1].getValue("text").jsonPrimitive.content)
        onNodeWithContentDescription("Stop").assertExists()
    }

    @Test
    fun returnSendsWhileTheBotWorks() = runComposeUiTest {
        val chat = FakeChat()
        show(chat)
        startWork(chat)
        composer().performTextInput("One more thing")
        composer().performKeyInput { pressKey(Key.Enter) }
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 2 }
        assertEquals("One more thing", chat.sent[1].getValue("text").jsonPrimitive.content)
    }

    @Test
    fun aReplyBeingMadeSaysWorking() = runComposeUiTest {
        val chat = FakeChat()
        show(chat)
        startWork(chat)
        onNodeWithText("Working").assertExists()
    }
}
