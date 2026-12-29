package com.nadi2.client.ui

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.nadi2.client.ui.theme.Nadi2FormFactor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Pulling the chat list down to load it again, which is for fingers only. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PullToRefreshUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val home = FakeHome().apply {
        answer("/spaces", FakeHome.spaces((0 until 30).map { FakeHome.bot("b$it", "Bot $it") }))
    }

    private fun ComposeUiTest.list() = onAllNodes(hasScrollToIndexAction()).onFirst()

    /** The circle is partly out, or turns. */
    private fun ComposeUiTest.circleShows(): Boolean = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).fetchSemanticsNodes()
        .any { node -> node.config[SemanticsProperties.ProgressBarRangeInfo].let { it == ProgressBarRangeInfo.Indeterminate || it.current > 0f } }

    /** A wheel and a trackpad both arrive as scroll events; a trackpad's are many and small. */
    @Test
    fun onAComputerScrollingPastTheTopDoesNotPullTheList() {
        for ((ticks, amount) in listOf(3 to -1f, 40 to -0.2f, 40 to -3f)) home.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Bot 0") {
            list().performScrollToIndex(3)
            waitForIdle()
            val asked = home.listAsked
            list().performMouseInput {
                moveTo(center)
                repeat(ticks) {
                    advanceEventTime(16)
                    scroll(amount)
                }
            }
            mainClock.advanceTimeBy(2_000)
            waitForIdle()
            assertFalse(circleShows(), "$ticks times $amount")
            assertEquals(asked, home.listAsked, "$ticks times $amount")
        }
    }

    @Test
    fun onAPhonePullingTheListLoadsItAgain() = home.open(Nadi2FormFactor.TOUCH, chat = null, shown = "Bot 0") {
        val asked = home.listAsked
        list().performTouchInput { swipeDown(startY = top + 10f, endY = bottom - 10f) }
        waitUntil("the list is asked for again", 5_000) { home.listAsked > asked }
        waitUntil("the circle goes", 5_000) { !circleShows() }
    }
}
