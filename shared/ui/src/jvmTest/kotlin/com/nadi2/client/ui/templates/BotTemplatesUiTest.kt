package com.nadi2.client.ui.templates

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.data.bots.TemplateBot
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class BotTemplatesUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    /** The bots the flow asked to open; [opens] says whether each could. */
    private val opened: MutableList<TemplateBot> = Collections.synchronizedList(mutableListOf())
    private var opens = true

    private fun ComposeUiTest.showDialog(server: FakeTemplateServer): BotTemplatesViewModel {
        val viewModel = BotTemplatesViewModel(server.store(), scope)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                BotTemplatesFlow(viewModel, wide = true, onDismiss = {}, openBot = { opened += it; opens })
            }
        }
        return viewModel
    }

    private fun ComposeUiTest.openMorningBriefing() {
        waitUntilExactlyOneExists(hasText("Morning briefing") and hasClickAction())
        onNode(hasText("Morning briefing") and hasClickAction()).performClick()
    }

    @Test
    fun theDialogShowsACardForEachTemplate() = runComposeUiTest {
        showDialog(FakeTemplateServer(FakeTemplateServer.FOUR))
        waitUntilExactlyOneExists(hasText("Topic watch"))
        onNodeWithText("Bot templates").assertExists()
        onNodeWithText("Start with a bot that already knows its job. It comes with its instructions, a skill and a routine.").assertExists()
        onNodeWithText("Sorts new email and drafts the replies").assertExists()
        onNodeWithText("Reviews pull requests waiting on you").assertExists()
    }

    @Test
    fun aTemplateShowsWhatItAddsAndTheAppsItUses() = runComposeUiTest {
        showDialog(FakeTemplateServer())
        openMorningBriefing()
        waitUntilExactlyOneExists(hasText("Create bot"))
        onNodeWithText("Adds").assertExists()
        onNodeWithText("Works with").assertExists()
        onNodeWithText("Thursday").assertExists()
        onNodeWithText("Morning briefing Weekdays at 7:30 AM, paused until you turn it on").assertExists()
        onNodeWithText("Connected").assertExists()
        onNodeWithText("Not connected").assertExists()
        onNodeWithText("Each weekday morning, brief me on the day.").assertDoesNotExist()
        onNodeWithText("Morning briefing Instructions").performClick()
        onNodeWithText("Each weekday morning, brief me on the day.").assertExists()
    }

    @Test
    fun createSendsTheVersionAndNameAndOpensTheNewBot() = runComposeUiTest {
        val server = FakeTemplateServer(listOf(FakeTemplateServer.template(version = 4)))
        server.json("/api/app/bot-templates/morning-briefing/create", FakeTemplateServer.created("b9", "Morning briefing", created = true))
        showDialog(server)
        openMorningBriefing()
        waitUntilExactlyOneExists(hasText("Create bot"))
        onNodeWithText("Create bot").performClick()
        waitUntil(timeoutMillis = 5_000) { opened.isNotEmpty() }
        assertEquals(listOf("""{"version":4,"name":"Morning briefing"}"""), server.sent("/api/app/bot-templates/morning-briefing/create"))
        assertEquals("b9", opened.single().id)
        // The account had a time zone, so none was sent.
        assertTrue(server.sent("/api/app/me/preferences").isEmpty())
    }

    @Test
    fun aBotMadeBeforeIsOpenedWhenTheServerSaysSo() = runComposeUiTest {
        val server = FakeTemplateServer()
        server.json("/api/app/bot-templates/morning-briefing/create", FakeTemplateServer.created("b1", "Morning briefing", created = false))
        showDialog(server)
        openMorningBriefing()
        waitUntilExactlyOneExists(hasText("Create bot"))
        onNodeWithText("Create bot").performClick()
        waitUntil(timeoutMillis = 5_000) { opened.isNotEmpty() }
        assertEquals("b1", opened.single().id)
    }

    @Test
    fun aChangedTemplateSaysSoAndIsReadAgain() = runComposeUiTest {
        val server = FakeTemplateServer()
        server.json(
            "/api/app/bot-templates/morning-briefing/create",
            """{"code":"PRECONDITION_FAILED","status":412,"message":"Template changed","data":{"reason":"template_changed"}}""",
            HttpStatusCode.PreconditionFailed,
        )
        showDialog(server)
        openMorningBriefing()
        waitUntilExactlyOneExists(hasText("Create bot"))
        onNodeWithText("Create bot").performClick()
        waitUntilExactlyOneExists(hasText("This template was just updated. Check it again."), timeoutMillis = 5_000)
        assertEquals(2, server.reads("/api/app/bot-templates"))
        assertTrue(opened.isEmpty())
    }

    @Test
    fun aFailedCreateSaysSo() = runComposeUiTest {
        val server = FakeTemplateServer()
        server.json("/api/app/bot-templates/morning-briefing/create", """{"code":"INTERNAL","status":500,"message":"Boom"}""", HttpStatusCode.InternalServerError)
        showDialog(server)
        openMorningBriefing()
        waitUntilExactlyOneExists(hasText("Create bot"))
        onNodeWithText("Create bot").performClick()
        waitUntilExactlyOneExists(hasText("Could not create the bot"), timeoutMillis = 5_000)
    }

    @Test
    fun aTemplateAlreadyMadeOffersOpen() = runComposeUiTest {
        val server = FakeTemplateServer(listOf(FakeTemplateServer.template(botId = "b1")))
        opens = false
        showDialog(server)
        openMorningBriefing()
        waitUntilExactlyOneExists(hasText("Open") and hasClickAction())
        onNodeWithText("You already have this bot. Open it to pick up where you left off.").assertExists()
        onNodeWithText("Create bot").assertDoesNotExist()
        onNode(hasText("Open") and hasClickAction()).performClick()
        waitUntilExactlyOneExists(hasText("Could not open the bot"), timeoutMillis = 5_000)
        assertEquals("b1", opened.single().id)
        assertTrue(server.sent("/api/app/bot-templates/morning-briefing/create").isEmpty())
    }

    @Test
    fun thePhoneListOpensATemplate() = runComposeUiTest {
        val viewModel = BotTemplatesViewModel(FakeTemplateServer(FakeTemplateServer.FOUR).store(), scope)
        viewModel.refresh()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                Box { TemplateListPhone(viewModel) }
            }
        }
        waitUntilExactlyOneExists(hasText("Topic watch"))
        onNodeWithText("A weekly digest of what changed on topics you follow").assertExists()
        onNode(hasText("Inbox triage") and hasClickAction()).performClick()
        waitUntil(timeoutMillis = 5_000) { viewModel.open.value == "inbox-triage" }
    }

    @Test
    fun thePhonePageShowsTheButtonAndTheParts() = runComposeUiTest {
        val viewModel = BotTemplatesViewModel(FakeTemplateServer().store(), scope)
        viewModel.refresh()
        waitUntil(timeoutMillis = 5_000) { viewModel.state.value.loaded }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                Box { TemplateDetailPhone(viewModel, viewModel.state.value.templates.single(), openBot = { true }) }
            }
        }
        waitUntilExactlyOneExists(hasText("Create bot"))
        onNodeWithText("Weekdays at 7:30 AM, paused until you turn it on").assertExists()
        onNodeWithText("Instructions").assertExists()
        onNodeWithText("Skill").assertExists()
        onNodeWithText("Gmail").assertExists()
    }
}
