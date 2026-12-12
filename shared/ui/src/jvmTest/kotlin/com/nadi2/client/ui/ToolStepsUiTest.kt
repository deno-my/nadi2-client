package com.nadi2.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ToolStep
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ToolStepsUiTest {
    private val done = listOf(
        ToolStep("Web search", 1, succeeded = 1),
        ToolStep("Web fetch", 2, succeeded = 2),
        ToolStep("Browser navigate", 1, failed = 1),
        ToolStep("Save page", 1, succeeded = 1),
    )
    private val live = listOf(ToolStep("Web search", 1, succeeded = 1), ToolStep("Web fetch", 2, failed = 2), ToolStep("Browser navigate", 1, running = 1))

    private fun ComposeUiTest.show(form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, content: @Composable () -> Unit) =
        setContent { Nadi2Theme(darkTheme = false, formFactor = form) { Column { content() } } }

    @Test
    fun finishedStepsAreFoldedUntilPressed() = runComposeUiTest {
        show { ToolSteps(done, durationMillis = 12_000, running = false, messageId = "m1", runId = "r1") }
        onNodeWithText("Web search").assertDoesNotExist()

        onNodeWithContentDescription("5 steps, 1 failed, 12s").performClick()
        onNodeWithText("Web search").assertExists()
        onNodeWithText("2 times").assertExists()
        onAllNodesWithText("Done").assertCountEquals(3)
        onNodeWithText("Failed").assertExists()

        onNodeWithContentDescription("5 steps, 1 failed, 12s").performClick()
        onNodeWithText("Web search").assertDoesNotExist()
    }

    @Test
    fun aSingleStepReadsAsOne() = runComposeUiTest {
        show { ToolSteps(listOf(ToolStep("Web search", 1, succeeded = 1)), durationMillis = 65_000, running = false, messageId = "m1", runId = "r1") }
        onNodeWithContentDescription("1 step, 1m 5s").assertExists()
    }

    @Test
    fun whileRunningEachStepSaysHowItStands() = runComposeUiTest {
        var steps by mutableStateOf(live)
        show { ToolSteps(steps, durationMillis = null, running = true, messageId = null, runId = "r1") }
        // Opened, the list itself shows which step is running.
        onNodeWithContentDescription("4 steps, 2 failed, Browser navigate, Running").performClick()
        onNodeWithText("Done").assertExists()
        onNodeWithText("Failed").assertExists()
        onNodeWithText("Running").assertExists()

        steps = live.dropLast(1) + ToolStep("Browser navigate", 1, succeeded = 1)
        onNodeWithText("Running").assertDoesNotExist()
        onAllNodesWithText("Done").assertCountEquals(2)
        onNodeWithContentDescription("4 steps, 2 failed").assertExists()
    }

    @Test
    fun partlyFailedAndStoppedStepsSaySo() = runComposeUiTest {
        show {
            ToolSteps(
                listOf(ToolStep("Web fetch", 3, succeeded = 2, failed = 1), ToolStep("Save page", 1, stopped = 1)),
                durationMillis = null, running = false, messageId = "m1", runId = "r1",
            )
        }
        onNodeWithContentDescription("4 steps, 1 failed").performClick()
        onNodeWithText("1 of 3 failed").assertExists()
        onNodeWithText("Stopped").assertExists()
    }

    @Test
    fun stepsOpenedWhileRunningStayOpenInTheFinishedReply() = runComposeUiTest {
        var finished by mutableStateOf(false)
        show {
            CompositionLocalProvider(LocalOpenSteps provides remember { OpenSteps() }) {
                if (finished) {
                    ToolSteps(done, durationMillis = 12_000, running = false, messageId = "m1", runId = "r1")
                } else {
                    ToolSteps(live, durationMillis = null, running = true, messageId = null, runId = "r1")
                }
            }
        }
        onNodeWithContentDescription("4 steps, 2 failed, Browser navigate, Running").performClick()
        finished = true
        onNodeWithText("Save page").assertExists()
        onNodeWithContentDescription("5 steps, 1 failed, 12s").performClick()
        onNodeWithText("Save page").assertDoesNotExist()
    }

    @Test
    fun theLineIsEasyToTapOnAPhone() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH) { ToolSteps(done, durationMillis = 12_000, running = false, messageId = "m1", runId = "r1") }
        onNodeWithContentDescription("5 steps, 1 failed, 12s").assertHeightIsEqualTo(44.dp)
    }
}
