package com.nadi2.client.ui.routines

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class RoutineListUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private fun ComposeUiTest.show(
        server: FakeRoutineServer,
        full: Boolean,
        onShowAll: () -> Unit = {},
        onOpen: (String) -> Unit = {},
        formFactor: Nadi2FormFactor = Nadi2FormFactor.DESKTOP,
    ): RoutinesViewModel {
        val viewModel = RoutinesViewModel(server.api, "b1", scope)
        viewModel.refresh()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = formFactor) {
                Column {
                    if (full) {
                        RoutineListContent(viewModel, "Nadi", onNew = {}, onOpen = { onOpen(it.id) })
                    } else {
                        RoutinesSection(viewModel, onNew = {}, onOpen = { onOpen(it.id) }, onShowAll = onShowAll, label = { _, action -> action() })
                    }
                }
            }
        }
        return viewModel
    }

    private val five = listOf(
        FakeRoutineServer.routine("r1", "Weekly review", active = false, crons = "[\"0 9 * * 1\"]"),
        FakeRoutineServer.routine("r2", "Morning briefing", next = "2026-12-20T23:00:00.000Z"),
        FakeRoutineServer.routine("r3", "Price check", next = "2026-12-21T01:00:00.000Z", extra = ",\"activeRunId\":\"run9\""),
        FakeRoutineServer.routine("r4", "Invoice emails", crons = "[]", extra = ",\"emailSenders\":\"owner\",\"eventFilters\":{\"email\":{\"contains\":[\"invoice\",\"past due\"]}}"),
        FakeRoutineServer.routine("r5", "Site uptime", active = false, extra = ",\"failurePaused\":true"),
    )

    @Test
    fun theProfileShowsTheThreeSoonestAndShowAll() = runComposeUiTest {
        var all = 0
        show(FakeRoutineServer(five), full = false, onShowAll = { all++ })
        waitUntilExactlyOneExists(hasText("Morning briefing"))
        onNodeWithText("Price check").assertExists()
        onNodeWithText("Invoice emails").assertExists()
        onNodeWithText("Site uptime").assertDoesNotExist()
        onNodeWithText("Show all (5)").performClick()
        assertEquals(1, all)
    }

    @Test
    fun theListSaysWhyARoutineIsOffAndWhatIsRunning() = runComposeUiTest {
        show(FakeRoutineServer(five), full = true)
        waitUntilExactlyOneExists(hasText("Site uptime"))
        onNodeWithText("Paused after 5 failed runs").assertExists()
        onNodeWithText("Paused").assertExists()
        onNodeWithText("Running").assertExists()
        onNodeWithText("Email with invoice, past due").assertExists()
        onNodeWithText("Ask Nadi in the chat to set one up, or click + to make one.").assertExists()
    }

    @Test
    fun theSwitchAndStopReachTheServer() = runComposeUiTest {
        val server = FakeRoutineServer(listOf(five[0], five[2]))
        server.json("/api/app/routines/r1", FakeRoutineServer.routine("r1", "Weekly review", active = true))
        show(server, full = true)
        waitUntilExactlyOneExists(hasText("Weekly review"))
        onNode(isToggleable()).performClick()
        waitUntil(timeoutMillis = 5_000) { server.sent("/api/app/routines/r1").isNotEmpty() }
        assertEquals("""{"active":true}""", server.sent("/api/app/routines/r1").single())
        onNodeWithText("Stop").performClick()
        waitUntil(timeoutMillis = 5_000) { server.sent("/api/app/routines/r3/stop").isNotEmpty() }
        assertEquals("""{"botId":"b1","runId":"run9"}""", server.sent("/api/app/routines/r3/stop").single())
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Running")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun aScreenReaderReachesThePhoneSwipeActions() = runComposeUiTest {
        val server = FakeRoutineServer(listOf(five[1]))
        server.json("/api/app/routines/r2", FakeRoutineServer.routine("r2", "Morning briefing", active = false))
        show(server, full = true, formFactor = Nadi2FormFactor.TOUCH)
        waitUntilExactlyOneExists(hasText("Morning briefing"))
        // On the row a screen reader focuses, the one that opens the routine, not a wrapper around it.
        val row = onNode(hasCustomAction("Pause") and hasClickAction() and hasText("Morning briefing"))
        val actions = row.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Pause", "Delete"), actions.map { it.label })
        runOnIdle { actions.first().action() }
        waitUntil(timeoutMillis = 5_000) { server.sent("/api/app/routines/r2").isNotEmpty() }
        assertEquals("""{"active":false}""", server.sent("/api/app/routines/r2").single())
        runOnIdle { onNode(hasCustomAction("Resume")).fetchSemanticsNode().config[SemanticsActions.CustomActions].last().action() }
        onNodeWithText("Delete Morning briefing?").assertExists()
    }

    private fun hasCustomAction(label: String): SemanticsMatcher =
        SemanticsMatcher("has the action $label") { node -> node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { action -> action.label == label } }

    @Test
    fun withNoRoutinesTheListOffersToMakeOne() = runComposeUiTest {
        show(FakeRoutineServer(emptyList()), full = true)
        waitUntilExactlyOneExists(hasText("No routines yet"))
        onNodeWithText("New routine").assertExists()
    }

    @Test
    fun anOldServerShowsNoSection() = runComposeUiTest {
        val server = FakeRoutineServer()
        server.json("/api/app/bots/b1/routines", """{"code":"NOT_FOUND","status":404,"message":"Not found"}""", io.ktor.http.HttpStatusCode.NotFound)
        val viewModel = show(server, full = false)
        waitUntil(timeoutMillis = 5_000) { server.requests.isNotEmpty() }
        waitForIdle()
        assertEquals(false, viewModel.state.value.loaded)
        onNodeWithText("Add a routine").assertDoesNotExist()
    }
}
