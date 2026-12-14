package com.nadi2.client.ui

import com.nadi2.client.data.thread.ToolStep
import kotlin.test.Test
import kotlin.test.assertEquals

class ToolStepsTest {
    private val done = listOf(
        ToolStep("Web search", 1, succeeded = 1),
        ToolStep("Web fetch", 2, succeeded = 2),
        ToolStep("Browser navigate", 1, failed = 1),
        ToolStep("Save page", 1, succeeded = 1),
    )
    private val live = listOf(ToolStep("Web search", 1, succeeded = 1), ToolStep("Web fetch", 2, succeeded = 1, failed = 1), ToolStep("Browser navigate", 1, running = 1))

    @Test
    fun aFinishedReplyCountsEveryCallAndEveryFailure() {
        assertEquals(StepsSummary(count = 5, failed = 1, seconds = 12, current = null), stepsSummary(done, 12_040, running = false))
    }

    @Test
    fun aReplyBeingWrittenCountsFailuresSoFarAndNamesTheStepInProgress() {
        assertEquals(StepsSummary(count = 4, failed = 1, seconds = null, current = "Browser navigate"), stepsSummary(live, null, running = true))
    }

    @Test
    fun betweenStepsNoneIsNamedAsInProgress() {
        assertEquals(null, stepsSummary(live.dropLast(1), null, running = true).current)
    }

    @Test
    fun aReplyBeingWrittenSaysHowEachStepStands() {
        assertEquals(listOf(StepState.DONE, StepState.SOME_FAILED, StepState.RUNNING), stepStates(live, running = true))
        // Calls made at once run side by side, and a step runs until its last call ends.
        assertEquals(
            listOf(StepState.RUNNING, StepState.RUNNING),
            stepStates(listOf(ToolStep("a", 2, failed = 1, running = 1), ToolStep("b", 1, running = 1)), running = true),
        )
    }

    @Test
    fun aStepWithACallOfUnknownResultIsNotCalledDoneWhileTheReplyIsWritten() {
        assertEquals(listOf(StepState.NONE, StepState.NONE), stepStates(listOf(ToolStep("a", 1), ToolStep("b", 2, succeeded = 1)), running = true))
    }

    @Test
    fun aFinishedReplySaysHowEachStepEnded() {
        assertEquals(listOf(StepState.DONE, StepState.DONE, StepState.FAILED, StepState.DONE), stepStates(done, running = false))
        assertEquals(
            listOf(StepState.SOME_FAILED, StepState.STOPPED, StepState.SOME_FAILED),
            stepStates(listOf(ToolStep("a", 3, succeeded = 2, failed = 1), ToolStep("b", 2, succeeded = 1, stopped = 1), ToolStep("c", 2, failed = 1, stopped = 1)), running = false),
        )
    }

    @Test
    fun aStepTheServerGaveNoResultForClaimsNone() {
        assertEquals(listOf(StepState.NONE), stepStates(listOf(ToolStep("Web search", 1)), running = false))
    }

    @Test
    fun timeIsInWholeSecondsAndNeverZero() {
        assertEquals(listOf(1L, 1L, 3L, 12L, 65L), listOf(0L, 400L, 3_400L, 11_800L, 65_000L).map { stepsSummary(done, it, running = false).seconds })
        assertEquals(null, stepsSummary(done, -1, running = false).seconds)
    }
}
