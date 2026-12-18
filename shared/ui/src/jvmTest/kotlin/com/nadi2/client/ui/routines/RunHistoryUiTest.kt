package com.nadi2.client.ui.routines

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RunHistoryUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private fun run(id: String, status: String = "completed", at: String = "2026-12-16T23:00:00.000Z", message: String? = "m$id", error: String? = null, late: Boolean = false) =
        """{"id":"$id","botId":"b1","groupId":null,"status":"$status","error":${error?.let { "\"$it\"" } ?: "null"},"createdAt":"$at",""" +
            """"startedAt":${if (late) "\"2026-12-17T23:02:00.000Z\"" else "null"},"lateSince":${if (late) "\"2026-12-17T23:00:00.000Z\"" else "null"},"completedAt":null,"messageId":${message?.let { "\"$it\"" } ?: "null"}}"""

    private fun server(): FakeRoutineServer {
        val server = FakeRoutineServer(listOf(FakeRoutineServer.routine("r1", "Morning briefing")))
        var page = 0
        server.routes["/api/app/routines/r1/runs"] = {
            page++
            val body = if (page == 1) {
                """{"runs":[${run("a")},${run("b", late = true)},${run("c", "failed", message = null, error = "The model provider could not be reached.\nprovider_unreachable: connect ETIMEDOUT")}],"nextCursor":{"id":"c","createdAt":"2026-12-16T23:00:00.000Z"}}"""
            } else {
                """{"runs":[${run("d", message = null)}],"nextCursor":null}"""
            }
            respond(body, HttpStatusCode.OK, FakeRoutineServer.JSON)
        }
        return server
    }

    private fun ComposeUiTest.viewModel(server: FakeRoutineServer): RoutinesViewModel {
        val viewModel = RoutinesViewModel(server.api, "b1", scope)
        viewModel.refresh()
        waitUntil(timeoutMillis = 5_000) { viewModel.state.value.loaded }
        return viewModel
    }

    @Test
    fun theEditorShowsTheLatestRunsAndOpensAReply() = runComposeUiTest {
        val server = server()
        val vm = viewModel(server)
        val opened = mutableListOf<Pair<String?, String>>()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Column { RunHistoryInline(vm, vm.state.value.routines.single()) { g, m -> opened += g to m } }
            }
        }
        waitUntilExactlyOneExists(hasText("Started 2 min late"))
        assertTrue(server.requests.any { it.first.endsWith("/runs") })
        onNodeWithText("The model provider could not be reached.").assertExists()
        onNodeWithText("provider_unreachable: connect ETIMEDOUT", substring = true).assertDoesNotExist()
        onNodeWithText("Details").performClick()
        onNodeWithText("provider_unreachable: connect ETIMEDOUT", substring = true).assertExists()
        onNodeWithText("Started 2 min late").performClick()
        assertEquals(listOf<Pair<String?, String>>(null to "mb"), opened)
        onNodeWithText("Load older runs").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Load older runs")).fetchSemanticsNodes().isEmpty() }
        assertEquals(2, server.requests.count { it.first.endsWith("/api/app/routines/r1/runs") })
        onNodeWithText("No reply").assertExists()
    }

    @Test
    fun aFailedRunOpensWhatWentWrongWithRunNow() = runComposeUiTest {
        val server = server()
        server.json("/api/app/routines/r1/run", """{"runId":"run2","groupId":null}""")
        val vm = viewModel(server)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                RunHistoryPage(vm, "r1", wide = false, onClose = {}, onBack = {}, onOpenRun = { _, _ -> })
            }
        }
        waitUntilExactlyOneExists(hasText("Failed: The model provider could not be reached."))
        onNodeWithText("Replied in the chat").assertExists()
        onNodeWithText("Tap a run to see its reply in the chat. Tap a failed run to see what went wrong.").assertExists()
        onNodeWithText("Failed: The model provider could not be reached.").performClick()
        waitUntilExactlyOneExists(hasText("Run failed"))
        onNodeWithText("Run now").performClick()
        waitUntil(timeoutMillis = 5_000) { server.sent("/api/app/routines/r1/run").isNotEmpty() }
    }
}
