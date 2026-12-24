package com.nadi2.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

@OptIn(ExperimentalTestApi::class)
class ChatSwipeUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val felt = mutableListOf<HapticFeedbackType>()
    private val haptics = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { felt += hapticFeedbackType }
    }
    private val mine = "Plan a day in Penang"
    private val reply = "Take the early ferry"

    @AfterTest
    fun stop() = scope.cancel()

    private fun ComposeUiTest.show(form: Nadi2FormFactor = Nadi2FormFactor.TOUCH, messages: List<String>? = null) {
        val chat = FakeChat(messages ?: listOf(FakeChat.message("m1", 1, "user", mine), FakeChat.message("m2", 2, "bot", reply, "\"botId\":\"${FakeChat.BOT}\",")))
        val store = chat.store(scope).also { it.start() }
        setContent {
            CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                Nadi2Theme(darkTheme = false, formFactor = form) {
                    ChatScreen(store, row.header(), wide = form == Nadi2FormFactor.DESKTOP, onBack = {})
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(if (messages == null) reply else "Line number 30").fetchSemanticsNodes().isNotEmpty() }
    }

    /** The text in its bubble, not in the quote over the composer. */
    private fun ComposeUiTest.bubble(text: String) = onNode(hasText(text) and hasAnyAncestor(hasTestTag(BUBBLE_TAG)), useUnmergedTree = true)

    /** Drags from the middle of [text] by ([dx], [dy]) points, a few at a time, and holds. */
    private fun ComposeUiTest.drag(text: String, dx: Int, dy: Int = 0) = bubble(text).performTouchInput {
        down(center)
        repeat(20) { moveBy(Offset(dx.dp.toPx() / 20, dy.dp.toPx() / 20)) }
    }

    private fun ComposeUiTest.release(text: String) = bubble(text).performTouchInput { up() }

    private fun ComposeUiTest.left(text: String) = bubble(text).getUnclippedBoundsInRoot().left

    @Test
    fun swipingRightPastTheThresholdFeelsOnceAndQuotesTheMessage() = runComposeUiTest {
        show()
        for (text in listOf(reply, mine)) {
            felt.clear()
            val at = left(text)
            val other = left(if (text == reply) mine else reply)
            drag(text, 80)
            waitForIdle()
            assertEquals(listOf(HapticFeedbackType.GestureThresholdActivate), felt)
            assertTrue(left(text) > at + 40.dp, "moved ${left(text) - at}")
            assertEquals(other, left(if (text == reply) mine else reply), "only the one message moves")
            assertTrue(onNodeWithTag(REPLY_ARROW_TAG).getUnclippedBoundsInRoot().right < left(text))
            onNodeWithTag(QUOTE_TAG).run { if (text == reply) assertDoesNotExist() }

            release(text)
            waitForIdle()
            onNodeWithTag(QUOTE_TAG).assertTextContains(text)
            onNode(hasSetTextAction()).assertIsFocused()
            assertEquals(at, left(text))
            onNodeWithTag(REPLY_ARROW_TAG).assertDoesNotExist()
        }
    }

    @Test
    fun lettingGoBeforeTheThresholdOrBackUnderItDoesNothing() = runComposeUiTest {
        show()
        val at = left(reply)
        drag(reply, 40)
        waitForIdle()
        assertEquals(emptyList(), felt)
        onNodeWithTag(REPLY_ARROW_TAG).assertExists()
        release(reply)
        waitForIdle()
        assertEquals(at, left(reply))

        drag(reply, 80)
        onNodeWithText(reply).performTouchInput { repeat(10) { moveBy(Offset(-5.dp.toPx(), 0f)) } }
        release(reply)
        waitForIdle()
        onNodeWithTag(QUOTE_TAG).assertDoesNotExist()
    }

    @Test
    fun swipingLeftMovesAllMessagesAndShowsTheirTimes() = runComposeUiTest {
        show()
        onAllNodesWithTag(MESSAGE_TIME_TAG).assertCountEquals(0)
        val before = left(mine) to left(reply)
        val separator = onNodeWithText("Dec", substring = true).getUnclippedBoundsInRoot()
        drag(reply, -120)
        waitForIdle()
        onAllNodesWithTag(MESSAGE_TIME_TAG).assertCountEquals(2)
        assertEquals(before.first - 76.dp, left(mine))
        assertEquals(before.second - 76.dp, left(reply))
        val times = onAllNodesWithTag(MESSAGE_TIME_TAG)
        val width = onRoot().getUnclippedBoundsInRoot().right
        for ((i, text) in listOf(reply, mine).withIndex()) {
            val time = times[i].getUnclippedBoundsInRoot()
            val bubble = bubble(text).getUnclippedBoundsInRoot()
            assertTrue(time.left >= bubble.right && time.right <= width, "time $time, bubble $bubble")
            assertEquals((bubble.top + bubble.bottom).value / 2, (time.top + time.bottom).value / 2, absoluteTolerance = 1f)
        }
        // The day line stays.
        assertEquals(separator, onNodeWithText("Dec", substring = true).getUnclippedBoundsInRoot())
        assertEquals(emptyList(), felt)

        release(reply)
        waitForIdle()
        assertEquals(before, left(mine) to left(reply))
        onAllNodesWithTag(MESSAGE_TIME_TAG).assertCountEquals(0)
        onNodeWithTag(QUOTE_TAG).assertDoesNotExist()
    }

    @Test
    fun aScrollStaysAScrollAndASwipeOpensNoMenu() = runComposeUiTest {
        show(messages = (1..30).map { FakeChat.message("j$it", it, if (it % 2 == 0) "bot" else "user", "Line number $it") })
        val list = onNode(hasScrollToIndexAction())
        list.performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(5f, 20f)) }
            repeat(20) { moveBy(Offset(20f, 0f)) }
            up()
        }
        waitForIdle()
        onNodeWithTag(QUOTE_TAG).assertDoesNotExist()
        assertEquals(emptyList(), felt)
        // It scrolled.
        assertTrue(onAllNodesWithText("Line number 30").fetchSemanticsNodes().none { it.boundsInRoot.height > 0 && it.boundsInRoot.bottom <= list.fetchSemanticsNode().boundsInRoot.bottom - 200 })

        // Held long after a swipe began: still the swipe.
        list.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(-10.dp.toPx(), 0f)) }
            advanceEventTime(2_000)
            moveBy(Offset(-1f, 0f))
        }
        mainClock.advanceTimeBy(2_000)
        onNodeWithTag(MENU_TAG).assertDoesNotExist()
        list.performTouchInput { up() }
    }

    @Test
    fun aComputerHasNoSwipes() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        val at = left(reply)
        drag(reply, -120)
        waitForIdle()
        assertEquals(at, left(reply))
        release(reply)
        onNodeWithText(reply).performMouseInput { moveTo(center) }
        onAllNodesWithTag(MESSAGE_TIME_TAG).assertCountEquals(0)
    }
}
