package com.nadi2.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.components.SELECTION_QUOTE_TAG
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Two fingers to the right on a Mac's trackpad, as scroll events. Nothing else on a computer swipes. */
@OptIn(ExperimentalTestApi::class)
class TrackpadSwipeUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val mine = "Plan a day in Penang"
    private val reply = "Take the early ferry"

    @AfterTest
    fun stop() = scope.cancel()

    private fun ComposeUiTest.show(device: ScrollDevice = ScrollDevice.TRACKPAD, last: String = reply, still: Boolean = false, readOnly: Boolean = false) {
        val chat = FakeChat(listOf(FakeChat.message("m1", 1, "user", mine), FakeChat.message("m2", 2, "bot", last, "\"botId\":\"${FakeChat.BOT}\",")))
        val store = chat.store(scope).also { it.start() }
        setContent {
            CompositionLocalProvider(LocalScrollDevice provides { device }) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    CompositionLocalProvider(LocalReduceMotion provides still) {
                        ChatScreen(store, row.header(), wide = true, onBack = {}, readOnlyBanner = if (readOnly) ({}) else null)
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(mine).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun ComposeUiTest.bubble(text: String) = onNode(hasText(text) and hasAnyAncestor(hasTestTag(BUBBLE_TAG)), useUnmergedTree = true)

    private fun ComposeUiTest.left(text: String) = bubble(text).getUnclippedBoundsInRoot().left

    /** Two fingers over [text], [points] to the right in all: a scroll of a negative amount, 16 ms a step. */
    private fun ComposeUiTest.swipe(text: String, points: Int, steps: Int = 10) = bubble(text).performMouseInput {
        moveTo(center)
        repeat(steps) {
            advanceEventTime(16)
            scroll(-points / 10f / steps, ScrollWheel.Horizontal)
        }
    }

    @Test
    fun aSwipeToTheRightAnswersTheMessageOnce() = runComposeUiTest {
        show()
        for (text in listOf(reply, mine)) {
            val at = left(text)
            swipe(text, 80)
            // The rest of the same movement.
            swipe(text, 300, steps = 60)
            waitForIdle()
            onNodeWithTag(QUOTE_TAG).assertTextContains(text)
            onNode(hasSetTextAction()).assertIsFocused()
            assertEquals(at, left(text))
            onNodeWithTag(REPLY_ARROW_TAG).assertDoesNotExist()
            // Taken off, it does not come back by itself.
            onNodeWithContentDescription("Remove quote").performClick()
            swipe(text, 0, steps = 1)
            onNodeWithTag(QUOTE_TAG).assertDoesNotExist()
            mainClock.advanceTimeBy(1_000)
        }
    }

    @Test
    fun theMessageFollowsWithItsArrowAndSpringsBack() = runComposeUiTest {
        show()
        mainClock.autoAdvance = false
        for (text in listOf(reply, mine)) {
            val at = left(text)
            val other = if (text == reply) mine else reply
            val still = left(other)
            swipe(text, 48)
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeByFrame()
            // 18 to find the direction, as with a finger.
            assertEquals(30f, (left(text) - at).value, 1f)
            assertEquals(still, left(other))
            assertTrue(onNodeWithTag(REPLY_ARROW_TAG).getUnclippedBoundsInRoot().right < left(text))
            mainClock.advanceTimeBy(2_000)
            assertEquals(at, left(text))
            onNodeWithTag(REPLY_ARROW_TAG).assertDoesNotExist()
            onNodeWithTag(QUOTE_TAG).assertDoesNotExist()
        }
    }

    @Test
    fun withReducedMotionItGoesBackAtOnce() = runComposeUiTest {
        show(still = true)
        mainClock.autoAdvance = false
        val at = left(reply)
        swipe(reply, 48)
        mainClock.advanceTimeBy(64)
        assertTrue(left(reply) > at)
        mainClock.advanceTimeBy(150)
        assertEquals(at, left(reply))
    }

    @Test
    fun toTheLeftNothingMovesAndNoTimeComes() = runComposeUiTest {
        show()
        mainClock.autoAdvance = false
        val at = left(reply)
        swipe(reply, -200)
        mainClock.advanceTimeBy(48)
        assertEquals(at, left(reply))
        onAllNodesWithTag(MESSAGE_TIME_TAG).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    @Test
    fun aMouseNeitherSwipesWithItsWheelNorByDragging() {
        for (device in listOf(ScrollDevice.MAC, ScrollDevice.OTHER)) runComposeUiTest {
            show(device)
            val at = left(reply)
            swipe(reply, 400, steps = 40)
            waitForIdle()
            onNodeWithTag(QUOTE_TAG).assertDoesNotExist()
            assertEquals(at, left(reply))
        }
        runComposeUiTest {
            show()
            val at = left(reply)
            // Over the words it selects them.
            bubble(reply).performMouseInput {
                moveTo(Offset(2f, centerY))
                press()
                repeat(20) { moveBy(Offset(6.dp.toPx(), 0f)) }
            }
            assertEquals(at, left(reply))
            bubble(reply).performMouseInput { release() }
            onNodeWithTag(SELECTION_QUOTE_TAG).assertExists()
            onNodeWithTag(QUOTE_TAG).assertDoesNotExist()
            // Beside the bubble it does nothing.
            bubble(mine).performMouseInput {
                moveTo(Offset(-300.dp.toPx(), centerY))
                press()
                repeat(20) { moveBy(Offset(6.dp.toPx(), 0f)) }
                release()
            }
            waitForIdle()
            onNodeWithTag(QUOTE_TAG).assertDoesNotExist()
            onNodeWithTag(REPLY_ARROW_TAG).assertDoesNotExist()
        }
    }

    @Test
    fun aWideTableScrollsAndIsNotSwiped() = runComposeUiTest {
        val columns = (1..14).joinToString("|", "|", "|") { "A long column $it" }
        show(last = "$columns\\n${"|---".repeat(14)}|\\n$columns")
        val cell = { onAllNodesWithText("A long column 1")[0].getUnclippedBoundsInRoot().left }
        val start = cell()
        fun scroll(points: Int) = onAllNodesWithText("A long column 3")[0].performMouseInput {
            moveTo(center)
            repeat(10) {
                advanceEventTime(16)
                scroll(-points / 100f, ScrollWheel.Horizontal)
            }
        }
        scroll(-60)
        waitForIdle()
        assertTrue(cell() < start - 30.dp, "scrolled ${start - cell()}")
        mainClock.advanceTimeBy(1_000)
        onAllNodesWithText("A long column 3")[0].performMouseInput { advanceEventTime(1_000) }
        // Back to its start, and on: all one movement.
        scroll(200)
        waitForIdle()
        assertEquals(start.value.roundToInt(), cell().value.roundToInt())
        onNodeWithTag(QUOTE_TAG).assertDoesNotExist()
        // A new one from there answers.
        onAllNodesWithText("A long column 3")[0].performMouseInput { advanceEventTime(1_000) }
        scroll(100)
        waitForIdle()
        onNodeWithTag(QUOTE_TAG).assertExists()
    }

    @Test
    fun aChatThatIsOnlyReadIsNotSwiped() = runComposeUiTest {
        show(readOnly = true)
        val at = left(reply)
        mainClock.autoAdvance = false
        swipe(reply, 48)
        mainClock.advanceTimeBy(48)
        assertEquals(at, left(reply))
    }

    /** What Java makes of a trackpad's small steps and of a wheel's notches. */
    @Test
    fun aTrackpadIsKnownByTheTurnsItAddsUp() {
        fun events(deltas: List<Double>): List<Boolean> {
            var left = 0.0
            return deltas.map { delta ->
                left += delta
                val rounded = Math.round(left).toInt()
                left -= rounded
                isTrackpad(-rounded, -delta)
            }
        }
        assertTrue(events(listOf(0.1, 0.2, 0.3)).first())
        assertTrue(events(List(5) { 1.2 }).any { it })
        assertTrue(events(List(5) { -0.7 }).any { it })
        // A wheel, slow and fast: rounded by itself, one notch at least.
        for (delta in listOf(0.1, 0.4, 1.0, 2.3, 7.6, -0.1, -0.5, -1.0, -3.7)) {
            val rounded = Math.round(delta).toInt().let { if (it == 0) (if (delta > 0) 1 else -1) else it }
            assertFalse(isTrackpad(-rounded, -delta), "$delta")
        }
    }
}
