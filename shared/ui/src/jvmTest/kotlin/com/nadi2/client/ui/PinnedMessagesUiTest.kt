package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.PinsStore
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PinnedMessagesUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Travel planner", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    @AfterTest
    fun stop() = scope.cancel()

    private val long = (1..30).map { FakeChat.message("j$it", it, if (it % 2 == 0) "bot" else "user", "Line number $it") }

    /** The chat, with the pin button where a computer's top strip puts it. */
    private fun ComposeUiTest.show(chat: FakeChat, wide: Boolean = true): PinsStore {
        val store = chat.store(scope).also { it.start() }
        val pins = chat.pinsStore()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = if (wide) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) {
                Column {
                    if (wide) Box { PinnedMessagesButton(pins) }
                    ChatScreen(store, row.header(), wide = wide, onBack = {}, showHeader = !wide, pins = pins)
                }
            }
        }
        return pins
    }

    @Test
    fun pickingAPinShowsItsMessageInTheChat() = runComposeUiTest {
        val chat = FakeChat(long, pins = """[{"messageId":"j3","text":"Line number 3"}]""")
        show(chat)
        waitUntilExactlyOneExists(hasText("Line number 30"))
        onNodeWithText("Line number 3").assertDoesNotExist()
        onNodeWithContentDescription("Pinned messages").performClick()
        waitUntilExactlyOneExists(hasText("Line number 3") and hasAnyAncestor(hasTestTag(PINS_LIST_TAG)))
        onNode(hasText("Line number 3") and hasAnyAncestor(hasTestTag(PINS_LIST_TAG))).performClick()
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithText("Line number 3").assertIsDisplayed() }.isSuccess }
    }

    @Test
    fun withNoPinsThereIsNoButton() = runComposeUiTest {
        show(FakeChat(long))
        waitUntilExactlyOneExists(hasText("Line number 30"))
        onNodeWithContentDescription("Pinned messages").assertDoesNotExist()
    }

    @Test
    fun theMessageMenuPinsAndTheButtonComes() = runComposeUiTest {
        val chat = FakeChat(long)
        show(chat)
        waitUntilExactlyOneExists(hasText("Line number 30"))
        chat.pins = """[{"messageId":"j30","text":"Line number 30"}]"""
        onNodeWithText("Line number 30").performMouseInput { rightClick() }
        onNodeWithText("Pin message").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.pinCalls.isNotEmpty() }
        assertEquals("j30", chat.pinCalls.single()["messageId"]!!.jsonPrimitive.content)
        assertEquals("true", chat.pinCalls.single()["pinned"]!!.jsonPrimitive.content)
        waitUntilExactlyOneExists(hasText("Line number 30"))
        onNodeWithContentDescription("Pinned messages").assertExists()
        onNodeWithText("Line number 30").performMouseInput { rightClick() }
        onNodeWithText("Unpin message").assertExists()
    }

    @Test
    fun aFullListSaysWhyWithTheServersWords() = runComposeUiTest {
        val chat = FakeChat(long, pinAnswer = HttpStatusCode.Conflict to """{"code":"CONFLICT","status":409,"message":"Unpin a message before adding another."}""")
        show(chat)
        waitUntilExactlyOneExists(hasText("Line number 30"))
        onNodeWithText("Line number 30").performMouseInput { rightClick() }
        onNodeWithText("Pin message").performClick()
        waitUntilExactlyOneExists(hasText("Unpin a message before adding another."))
        onNodeWithContentDescription("Pinned messages").assertDoesNotExist()
    }

    @Test
    fun onAPhoneTheListIsASheetThatSaysWhoAndWhen() = runComposeUiTest {
        val chat = FakeChat(long, pins = """[{"messageId":"j30","text":"Line number 30"},{"messageId":"old","text":"","image":true}]""")
        show(chat, wide = false)
        waitUntilExactlyOneExists(hasText("Line number 30"))
        waitUntilExactlyOneExists(androidx.compose.ui.test.hasContentDescription("Pinned messages"))
        onNodeWithContentDescription("Pinned messages").performClick()
        waitUntilExactlyOneExists(hasText("Tap one to see it in the chat. To unpin, press and hold the message."))
        onNode(hasText("Picture") and hasAnyAncestor(hasTestTag(PINS_LIST_TAG))).assertExists()
        onNode(hasText("Travel planner", substring = true) and hasAnyAncestor(hasTestTag(PINS_LIST_TAG))).assertExists()
    }
}
