package com.nadi2.client.ui.openwork

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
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

@OptIn(ExperimentalTestApi::class)
class OpenWorkUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private val four = listOf(
        FakeOpenWorkServer.item("i1", "Compare three flights to Penang", notes = "Friday evening, under RM 400"),
        FakeOpenWorkServer.item("i2", "Follow up on the two past due invoices"),
        FakeOpenWorkServer.item("i3", "Book the dentist for early January", notes = "Dr. Lim, Bangsar"),
        FakeOpenWorkServer.item("i4", "Renew the car insurance", status = "parked"),
    )

    private fun ComposeUiTest.show(server: FakeOpenWorkServer, wide: Boolean = true, full: Boolean = false): OpenWorkViewModel {
        val viewModel = OpenWorkViewModel(server.api, "b1", scope)
        viewModel.refresh()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = if (wide) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) {
                val nav = rememberOpenWorkNav("b1", wide)
                Column {
                    if (nav.pages.lastOrNull() is OpenWorkStep.Edit) {
                        OpenWorkPages(viewModel, nav, "Nadi", wide, onClose = {})
                    } else if (full) {
                        OpenWorkListContent(viewModel, nav, "Nadi")
                    } else {
                        OpenWorkSection(viewModel, nav, "Nadi")
                    }
                    OpenWorkUndoToast(viewModel)
                }
                OpenWorkSheets(viewModel, nav, "Nadi")
            }
        }
        return viewModel
    }

    @Test
    fun theProfileShowsThreeRowsAndShowMore() = runComposeUiTest {
        show(FakeOpenWorkServer(four))
        waitUntilExactlyOneExists(hasText("Compare three flights to Penang"))
        onNodeWithText("Friday evening, under RM 400").assertExists()
        onNodeWithText("Book the dentist for early January").assertExists()
        onNodeWithText("Renew the car insurance").assertDoesNotExist()
        onNodeWithText("Show more (4)").assertExists()
    }

    @Test
    fun theFullListPutsParkedLastWithReopen() = runComposeUiTest {
        val server = FakeOpenWorkServer(listOf(four[3]) + four.take(3))
        server.json("/api/app/scratchpad/i4", FakeOpenWorkServer.item("i4", "Renew the car insurance"))
        show(server, full = true)
        waitUntilExactlyOneExists(hasText("Renew the car insurance"))
        onNodeWithText("Parked").assertExists()
        onNodeWithText("Nadi keeps this list while it works. Tick an item when it is done.").assertExists()
        onNodeWithText("Reopen").performClick()
        waitUntil(timeoutMillis = 5_000) { server.sent("/api/app/scratchpad/i4").isNotEmpty() }
        assertEquals("""{"status":"open"}""", server.sent("/api/app/scratchpad/i4").single())
    }

    @Test
    fun addingOnAComputerUsesTheInlineRow() = runComposeUiTest {
        val server = FakeOpenWorkServer(four.take(1))
        server.routes["/api/app/bots/b1/scratchpad"] = { request ->
            if (request.method.value == "POST") {
                respond(FakeOpenWorkServer.item("i9", "Ask the bank about the card fee"), HttpStatusCode.OK, FakeOpenWorkServer.JSON)
            } else {
                respond("""{"items":[${four[0]}],"canEdit":true}""", HttpStatusCode.OK, FakeOpenWorkServer.JSON)
            }
        }
        show(server)
        waitUntilExactlyOneExists(hasText("Compare three flights to Penang"))
        onNodeWithContentDescription("Add item").performClick()
        onNode(hasContentDescription("Add item") and androidx.compose.ui.test.hasSetTextAction()).performTextInput("Ask the bank about the card fee")
        onNodeWithText("Add").performClick()
        waitUntilExactlyOneExists(hasText("Ask the bank about the card fee"))
        assertEquals("""{"title":"Ask the bank about the card fee"}""", server.sent("/api/app/bots/b1/scratchpad").single())
    }

    @Test
    fun addingOnAPhoneUsesTheSheetWithACounter() = runComposeUiTest {
        val server = FakeOpenWorkServer(emptyList())
        server.routes["/api/app/bots/b1/scratchpad"] = { request ->
            if (request.method.value == "POST") {
                respond(FakeOpenWorkServer.item("i9", "Ask the bank about the card fee", notes = "Visa"), HttpStatusCode.OK, FakeOpenWorkServer.JSON)
            } else {
                respond("""{"items":[],"canEdit":true}""", HttpStatusCode.OK, FakeOpenWorkServer.JSON)
            }
        }
        show(server, wide = false)
        waitUntilExactlyOneExists(hasText("Nothing open.", substring = true))
        onNodeWithContentDescription("Add item").performClick()
        waitUntilExactlyOneExists(hasText("Add open work"))
        onNodeWithText("0 / 200").assertExists()
        onNode(hasContentDescription("What needs doing")).performTextInput("Ask the bank about the card fee")
        onNodeWithText("31 / 200").assertExists()
        onNode(hasContentDescription("Notes")).performTextInput("Visa")
        onNodeWithText("Add").performClick()
        waitUntil(timeoutMillis = 5_000) { server.sent("/api/app/bots/b1/scratchpad").isNotEmpty() }
        assertEquals("""{"title":"Ask the bank about the card fee","notes":"Visa"}""", server.sent("/api/app/bots/b1/scratchpad").single())
        waitUntilExactlyOneExists(hasText("Visa"))
    }

    @Test
    fun editingSavesTheChangesAndShowsWhen() = runComposeUiTest {
        val server = FakeOpenWorkServer(listOf(FakeOpenWorkServer.item("i1", "Compare three flights to Penang", notes = "Friday evening", created = "2026-12-01T01:00:00.000Z", updated = "2026-12-02T01:12:00.000Z")))
        server.json("/api/app/scratchpad/i1", FakeOpenWorkServer.item("i1", "Compare three flights to Penang", "parked", "Friday evening, under RM 400"))
        show(server)
        waitUntilExactlyOneExists(hasText("Compare three flights to Penang"))
        onNodeWithText("Compare three flights to Penang").performClick()
        waitUntilExactlyOneExists(hasText("What needs doing"))
        onNode(hasText("Added on ", substring = true) and hasText(", changed on ", substring = true)).assertExists()
        onNode(hasContentDescription("Notes")).performTextClearance()
        onNode(hasContentDescription("Notes")).performTextInput("Friday evening, under RM 400")
        onNodeWithText("Parked").performClick()
        onNodeWithText("Save").performClick()
        waitUntil(timeoutMillis = 5_000) { server.sent("/api/app/scratchpad/i1").isNotEmpty() }
        assertEquals("""{"status":"parked","notes":"Friday evening, under RM 400"}""", server.sent("/api/app/scratchpad/i1").single())
        // Back on the profile, the parked item shows as such.
        waitUntilExactlyOneExists(hasText("Parked"))
    }

    @Test
    fun tickingShowsMarkedDoneAndUndoOpensItAgain() = runComposeUiTest {
        val server = FakeOpenWorkServer(four.take(2))
        server.routes["/api/app/scratchpad/i1"] = { request ->
            val body = (request.body as io.ktor.http.content.OutgoingContent.ByteArrayContent).bytes().decodeToString()
            val status = if (body.contains("done")) "done" else "open"
            respond(FakeOpenWorkServer.item("i1", "Compare three flights to Penang", status), HttpStatusCode.OK, FakeOpenWorkServer.JSON)
        }
        show(server)
        waitUntilExactlyOneExists(hasText("Compare three flights to Penang"))
        onAllNodesWithContentDescription("Mark done")[0].performClick()
        waitUntilExactlyOneExists(hasText("Marked done"))
        onNodeWithText("Compare three flights to Penang").assertDoesNotExist()
        onNodeWithText("Undo").performClick()
        waitUntilExactlyOneExists(hasText("Compare three flights to Penang"))
        waitUntil(timeoutMillis = 5_000) { server.sent("/api/app/scratchpad/i1").size == 2 }
        assertEquals(listOf("""{"status":"done"}""", """{"status":"open"}"""), server.sent("/api/app/scratchpad/i1"))
    }

    @Test
    fun someoneWhoCannotEditSeesDimmedBoxesAndCanStillAdd() = runComposeUiTest {
        show(FakeOpenWorkServer(four.take(3), canEdit = false))
        waitUntilExactlyOneExists(hasText("Only people who can edit Nadi can tick or remove items."))
        onAllNodesWithContentDescription("Mark done").fetchSemanticsNodes().forEachIndexed { index, _ ->
            onAllNodesWithContentDescription("Mark done")[index].assertIsNotEnabled()
        }
        onNodeWithContentDescription("Add item").assertIsEnabled()
    }

    @Test
    fun anEmptyListKeepsTheSectionWithALine() = runComposeUiTest {
        show(FakeOpenWorkServer(emptyList()))
        waitUntilExactlyOneExists(hasText("Nothing open. When Nadi takes on something that needs more than one step, it shows here."))
        onNodeWithText("Open work").assertExists()
        onNodeWithContentDescription("Add item").assertExists()
    }
}
