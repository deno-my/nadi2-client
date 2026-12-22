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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import kotlin.test.assertFalse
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

    private val trip = listOf(
        FakeChat.message("m1", 1, "user", "Plan a day in Penang"),
        FakeChat.message("m2", 2, "bot", "Take the **early** ferry", "\"botId\":\"${FakeChat.BOT}\","),
    )

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun selectedTextIsQuotedInTheReply() = runComposeUiTest {
        val chat = FakeChat(trip)
        show(chat)
        waitFor("Take the early ferry")
        onNodeWithText("Take the early ferry").performMouseInput { doubleClick(Offset(8f, centerY)) }
        onNodeWithText("Take the early ferry").performMouseInput { rightClick() }
        onNodeWithText("Quote").performClick()
        onNodeWithTag(QUOTE_TAG).assertTextContains("Take")

        composer().assertIsFocused()
        composer().performTextInput("When is it?")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        assertEquals("m2", chat.sent[0].getValue("replyToMessageId").jsonPrimitive.content)
        assertEquals("Take", chat.sent[0].getValue("replyQuote").jsonPrimitive.content)
        onNodeWithTag(QUOTE_TAG).assertDoesNotExist()
        // The sent message shows what it answers.
        onNodeWithText("Take").assertExists()
    }

    @Test
    fun aQuoteCanBeTakenOffAgain() = runComposeUiTest {
        val chat = FakeChat(trip)
        show(chat)
        waitFor("Plan a day in Penang")
        onNodeWithText("Plan a day in Penang").performMouseInput { rightClick() }
        onNodeWithText("Quote").performClick()
        onNodeWithTag(QUOTE_TAG).assertTextContains("Plan a day in Penang")
        onNodeWithContentDescription("Remove quote").performClick()
        composer().performTextInput("Hello")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        assertFalse("replyToMessageId" in chat.sent[0])
    }

    @Test
    fun onAPhoneTheTextIsSelectedFromTheMenuAndThenQuoted() = runComposeUiTest {
        val chat = FakeChat(trip)
        show(chat, wide = false)
        waitFor("Take the early ferry")
        onNodeWithText("Take the early ferry").performTouchInput { longClick() }
        onNodeWithText("Select text").performClick()
        // All of it is selected first; a tap clears that and a long press takes a word.
        onNodeWithText("Take the early ferry").performTouchInput {
            click(center)
            advanceEventTime(1_000)
            longClick(center)
        }
        onNodeWithText("Quote").performClick()
        onNodeWithTag(QUOTE_TAG).assertTextContains("early")
        onNodeWithText("Done").assertDoesNotExist()
    }

    /** A reply long enough to fill the screen, still being written. */
    private val longReply = (1..60).joinToString("\\n\\n") { "Line $it of the plan" }

    @Test
    fun aMessageSentWhileTheBotWritesShowsAtOnceUnderTheReply() = runComposeUiTest {
        val live = """{"id":"progress:r1","threadId":"t","seq":3,"role":"bot","runId":"r1","blocks":[{"kind":"text","text":"$longReply"}],"createdAt":"2026-12-09T10:03:00.000Z"}"""
        val chat = FakeChat(trip + live, threadExtra = ""","activeRuns":[{"id":"r1","taskId":"k1","botId":"${FakeChat.BOT}","threadId":"t","status":"running","trigger":"user","createdAt":"2026-12-09T10:02:30.000Z"}]""")
        show(chat, wide = false)
        waitFor("Line 60 of the plan")
        composer().performTextInput("Make it two days")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        waitForIdle()
        onNodeWithText("Make it two days").assertIsDisplayed()
    }

    @Test
    fun jumpToTheNewestShowsOnlyAwayFromTheBottomAndBringsItBack() = runComposeUiTest {
        val long = (1..30).map { FakeChat.message("j$it", it, if (it % 2 == 0) "bot" else "user", "Line number $it") }
        show(FakeChat(long))
        waitFor("Line number 30")
        onNodeWithContentDescription("Jump to the newest message").assertDoesNotExist()
        onNode(hasScrollToIndexAction()).performScrollToIndex(25)
        waitForIdle()
        onNodeWithContentDescription("Jump to the newest message").assertExists().performClick()
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithText("Line number 30").assertIsDisplayed() }.isSuccess }
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithContentDescription("Jump to the newest message").assertDoesNotExist() }.isSuccess }
    }
}
