package com.nadi2.client.ui.routines

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RoutineEditorUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val language = Locale.getDefault()

    /** A language is set for the whole process. */
    @AfterTest
    fun stop() {
        scope.cancel()
        Locale.setDefault(language)
    }

    private class Seen {
        var backs = 0
        val opened = mutableListOf<ProfileStep>()
    }

    private fun ComposeUiTest.show(server: FakeRoutineServer, step: ProfileStep.Editor, wide: Boolean = true): Seen {
        val seen = Seen()
        val viewModel = RoutinesViewModel(server.api, "b1", scope)
        viewModel.refresh()
        waitUntil(timeoutMillis = 5_000) { viewModel.state.value.loaded }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = if (wide) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) {
                RoutineEditorPage(
                    viewModel, step, "Nadi", wide, ModelCatalog.EMPTY, onClose = {}, onBack = { seen.backs++ }, open = { seen.opened += it },
                    history = {}, lastRun = { null },
                )
            }
        }
        return seen
    }

    private val morning = FakeRoutineServer.routine("r1", "Morning briefing")

    @Test
    fun aNewRoutineNeedsANameAndAnInstruction() = runComposeUiTest {
        val server = FakeRoutineServer()
        server.json("/api/app/bots/b1/routines", "[]")
        val seen = show(server, ProfileStep.Editor(null))
        onNodeWithText("Every day at 9:00 AM").assertExists()
        onNodeWithText("Save").performClick()
        waitUntilExactlyOneExists(hasText("Name this routine."))
        onNode(hasSetTextAction() and hasContentDescription("Name")).performTextInput("Morning briefing")
        onNodeWithText("Save").performClick()
        waitUntilExactlyOneExists(hasText("Write what this routine should do."))
        onNode(hasSetTextAction() and hasContentDescription("Instruction")).performTextInput("Summarise my day.")
        server.routes["/api/app/bots/b1/routines"] = { request ->
            if (request.method.value == "POST") respond(morning, HttpStatusCode.OK, FakeRoutineServer.JSON)
            else respond("[]", HttpStatusCode.OK, FakeRoutineServer.JSON)
        }
        onNodeWithText("Save").performClick()
        waitUntil(timeoutMillis = 5_000) { seen.backs == 1 }
        val body = server.sent("/api/app/bots/b1/routines").single()
        assertTrue(body.contains("\"name\":\"Morning briefing\"") && body.contains("\"prompt\":\"Summarise my day.\"") && body.contains("\"crons\":[\"0 9 * * *\"]"), body)
    }

    @Test
    fun aSaveSendsOnlyWhatChanged() = runComposeUiTest {
        val server = FakeRoutineServer(listOf(morning))
        server.json("/api/app/routines/r1", FakeRoutineServer.routine("r1", "Morning news"))
        val seen = show(server, ProfileStep.Editor("r1"))
        waitUntilExactlyOneExists(hasText("Every day at 7:00 AM"))
        val name = onNode(hasSetTextAction() and hasContentDescription("Name"))
        name.performTextClearance()
        name.performTextInput("Morning news")
        onNodeWithText("Save").performClick()
        waitUntil(timeoutMillis = 5_000) { seen.backs == 1 }
        assertEquals("""{"name":"Morning news"}""", server.sent("/api/app/routines/r1").single())
    }

    @Test
    fun aChangeMadeElsewhereKeepsTheEdits() = runComposeUiTest {
        val server = FakeRoutineServer(listOf(morning))
        server.json("/api/app/routines/r1", """{"code":"CONFLICT","status":409,"message":"Routine changed; retry."}""", HttpStatusCode.Conflict)
        val seen = show(server, ProfileStep.Editor("r1"))
        onNode(hasSetTextAction() and hasContentDescription("Instruction")).performTextInput(" Then rest.")
        onNodeWithText("Save").performClick()
        waitUntilExactlyOneExists(hasText("This routine changed elsewhere. Your edits are kept, so save again."))
        assertEquals(0, seen.backs)
        onNodeWithText("Do it. Then rest.").assertExists()
    }

    @Test
    fun leavingWithEditsAsksFirst() = runComposeUiTest {
        val server = FakeRoutineServer(listOf(morning))
        val seen = show(server, ProfileStep.Editor("r1"))
        onNode(hasSetTextAction() and hasContentDescription("Name")).performTextInput("!")
        onNodeWithContentDescription("Back").performClick()
        waitUntilExactlyOneExists(hasText("Discard unsaved changes?"))
        assertEquals(0, seen.backs)
        onNodeWithText("Discard").performClick()
        assertEquals(1, seen.backs)
    }

    @Test
    fun deleteAsksAndRemovesIt() = runComposeUiTest {
        val server = FakeRoutineServer(listOf(morning))
        val seen = show(server, ProfileStep.Editor("r1"))
        onNodeWithText("Delete").performClick()
        waitUntilExactlyOneExists(hasText("Delete Morning briefing?"))
        onNodeWithText("This deletes the routine and its run history. You can't undo this.").assertExists()
        onAllNodes(hasText("Delete"))[1].performClick()
        waitUntil(timeoutMillis = 5_000) { seen.backs == 1 }
        assertEquals(1, server.sent("/api/app/routines/r1/remove").size)
    }

    @Test
    fun someoneElsesRoutineIsReadOnlyWithMakeACopy() = runComposeUiTest {
        val theirs = FakeRoutineServer.routine("r2", "Team stand-up notes", extra = ",\"editable\":false,\"canUseInboundTriggers\":false,\"runsAs\":{\"name\":\"Farid\",\"isViewer\":false}")
        val server = FakeRoutineServer(listOf(theirs))
        val seen = show(server, ProfileStep.Editor("r2"), wide = false)
        waitUntilExactlyOneExists(hasText("Only Farid can change this routine."))
        onNodeWithText("Save").assertDoesNotExist()
        onNodeWithText("Add trigger").assertDoesNotExist()
        onNodeWithText("Make a copy").performClick()
        assertEquals(listOf<ProfileStep>(ProfileStep.Editor(null, copyOf = "r2")), seen.opened)
    }

    @Test
    fun aWebhookTriggerShowsItsNewKeyOnce() = runComposeUiTest {
        val server = FakeRoutineServer(listOf(morning))
        server.json("/api/app/bots/b1/webhook", """{"path":"/api/v1/bots/b1/webhook","secret":"whsec_first"}""")
        show(server, ProfileStep.Editor("r1"))
        onNodeWithText("Add trigger").performClick()
        waitUntilExactlyOneExists(hasText("When a webhook fires"))
        onNodeWithText("Slack message").assertExists()
        onNodeWithText("When a webhook fires").performClick()
        waitUntilExactlyOneExists(hasText("whsec_first"))
        onNodeWithText("Copy it now. It will not be shown again.").assertExists()
        onNodeWithText("Done").performClick()
        waitUntilExactlyOneExists(hasText("https://app.nadi2.example/api/v1/bots/b1/webhook"))
        onNodeWithText("••••••").assertExists()
    }

    @Test
    fun anEmailTriggerSaysWhoCanStartIt() = runComposeUiTest {
        val invoices = FakeRoutineServer.routine("r4", "Invoice emails", crons = "[]", extra = ",\"emailSenders\":\"owner\"")
        val server = FakeRoutineServer(listOf(invoices))
        server.json("/api/app/routines/r4", invoices)
        show(server, ProfileStep.Editor("r4"))
        waitUntilExactlyOneExists(hasText("Anyone at @rahman.my"))
        onNodeWithText("nadi.aina@nadi2.example").assertExists()
        onNodeWithText("Only me").assertExists()
        onNodeWithText("Anyone at @rahman.my").performClick()
        onNodeWithText("Save").performClick()
        waitUntil(timeoutMillis = 5_000) { server.sent("/api/app/routines/r4").isNotEmpty() }
        assertEquals("""{"emailSenders":"domain"}""", server.sent("/api/app/routines/r4").single())
    }

    @Test
    fun anEmailTriggerOfABotWithoutAnAddressSaysToAskInChat() = runComposeUiTest {
        val invoices = FakeRoutineServer.routine("r4", "Invoice emails", crons = "[]", extra = ",\"emailSenders\":\"owner\"")
        val server = FakeRoutineServer(listOf(invoices))
        server.json("/api/app/bots/b1/email", """{"domain":"nadi2.example","address":null}""")
        show(server, ProfileStep.Editor("r4"))
        waitUntilExactlyOneExists(hasText("This bot has no email address yet. Ask it in chat to set one up."))
    }

    @Test
    fun aRoutineWithOnlyASpaceEventSavesWithoutTouchingIt() = runComposeUiTest {
        val alerts = FakeRoutineServer.routine("r5", "CPU alerts", crons = "[]", extra = ",\"subscriptions\":[{\"kind\":\"event\",\"topic\":\"server.cpu.high\"}]")
        val server = FakeRoutineServer(listOf(alerts))
        server.json("/api/app/routines/r5", alerts)
        val seen = show(server, ProfileStep.Editor("r5"))
        val name = onNode(hasSetTextAction() and hasContentDescription("Name"))
        name.performTextClearance()
        name.performTextInput("CPU news")
        onNodeWithText("Save").performClick()
        waitUntil(timeoutMillis = 5_000) { seen.backs == 1 }
        assertEquals("""{"name":"CPU news"}""", server.sent("/api/app/routines/r5").single())
    }

    /** Opens a restock routine whose last check said [availability], and checks that its card says [shown] and no other stock. */
    private fun checkStock(availability: String, shown: String, outcome: String = "unchanged", tag: String = "en") {
        Locale.setDefault(Locale.forLanguageTag(tag))
        runComposeUiTest {
            val server = FakeRoutineServer(listOf(FakeRoutineServer.restock(availability, outcome)))
            show(server, ProfileStep.Editor("r6"))
            waitUntilExactlyOneExists(hasText(shown, substring = true), timeoutMillis = 10_000)
            for (other in STOCK_WORDS - shown) onNodeWithText(other, substring = true).assertDoesNotExist()
        }
    }

    @Test
    fun aRestockCardSaysWhatTheLastCheckSaw() {
        checkStock("available", "In stock")
        checkStock("unavailable", "Out of stock")
        checkStock("unknown", "Stock unknown")
        checkStock("backorder", "Stock unknown")
    }

    @Test
    fun aRestockCardSaysItInMalay() {
        checkStock("available", "Ada stok", tag = "ms")
        checkStock("unavailable", "Habis stok", tag = "ms")
        checkStock("unknown", "Stok tidak diketahui", tag = "ms")
    }

    /** The server keeps the stock it saw before on a check that failed. */
    @Test
    fun aFailedRestockCheckDoesNotSayTheOldStock() = checkStock("available", "Could not check", outcome = "failed")

    @Test
    fun aRunGoingToAGroupOffersItsChat() = runComposeUiTest {
        val server = FakeRoutineServer(listOf(morning))
        server.json("/api/app/routines/r1/run", """{"runId":"run1","groupId":"g1"}""")
        show(server, ProfileStep.Editor("r1"))
        onNodeWithText("Run now").performClick()
        waitUntil(timeoutMillis = 5_000) { server.sent("/api/app/routines/r1/run").isNotEmpty() }
        assertTrue(server.sent("/api/app/routines/r1/run").single().startsWith("{\"clientNonce\":\"app-run-"))
    }

    /** The lines [text] is drawn on. */
    private fun ComposeUiTest.lines(text: String): List<String> {
        val drawn = mutableListOf<TextLayoutResult>()
        onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(drawn)
        val layout = drawn.single()
        return (0 until layout.lineCount).map { text.substring(layout.getLineStart(it), layout.getLineEnd(it)).trim() }
    }

    /** On an iPhone 393 wide the switch's label is one line, and the button beside it breaks only between words. */
    @Test
    fun activeStaysOnOneLineOnAPhone() {
        for ((tag, active, run) in listOf(Triple("ms", "Aktif", "Jalankan sekarang"), Triple("en", "Active", "Run now"))) for (text in listOf(1f, 1.2f, 1.35f, 2f, 3f)) {
            Locale.setDefault(Locale.forLanguageTag(tag))
            runDesktopComposeUiTest(393 * 2, 852 * 2) {
                val viewModel = RoutinesViewModel(FakeRoutineServer(listOf(morning)).api, "b1", scope)
                viewModel.refresh()
                waitUntil(timeoutMillis = 5_000) { viewModel.state.value.loaded }
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(2f, text)) {
                        Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                            Box(Modifier.requiredWidth(393.dp)) {
                                RoutineEditorPage(viewModel, ProfileStep.Editor("r1"), "Nadi", wide = false, ModelCatalog.EMPTY, onClose = {}, onBack = {}, open = {}, history = {}, lastRun = { null })
                            }
                        }
                    }
                }
                waitUntilExactlyOneExists(hasText(run), timeoutMillis = 10_000)
                assertEquals(listOf(active), lines(active), "$tag at $text")
                val words = lines(run)
                assertEquals(run, words.joinToString(" "), "$tag at $text")
            }
        }
    }

    private companion object {
        val STOCK_WORDS = listOf("In stock", "Out of stock", "Stock unknown", "Ada stok", "Habis stok", "Stok tidak diketahui")
    }
}
