package com.nadi2.client.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SkillPlaybook
import com.nadi2.client.ui.cards.ChatCards
import com.nadi2.client.ui.cards.LocalRemoteImages
import com.nadi2.client.ui.cards.NewRoutine
import com.nadi2.client.ui.cards.SkillForm
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class WorkCardsUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    @AfterTest
    fun stop() = scope.cancel()

    private var routine: Pair<String, NewRoutine>? = null
    private var web: String? = null

    private fun chat(block: String, run: String = "") = FakeChat(
        listOf("""{"id":"m1","threadId":"t","seq":1,"role":"bot","runId":"r9","botId":"${FakeChat.BOT}","blocks":[$block],"createdAt":"2026-12-09T10:02:00.000Z"}"""), run,
    )

    private fun ComposeUiTest.show(chat: FakeChat, routes: Set<ServerRoute> = ServerRoute.entries.toSet()) {
        val store = chat.store(scope).also { it.start() }
        val cards = ChatCards(chat.chatApi(), store, scope, routes, onAddRoutine = { bot, new -> routine = bot to new }, onOpenWeb = { web = it })
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalRemoteImages provides null) {
                    ChatScreen(store, row.header(), wide = true, onBack = {}, cards = cards)
                }
            }
        }
    }

    private fun ComposeUiTest.sent(chat: FakeChat, path: String): String {
        waitUntil(timeoutMillis = 5_000) { chat.posted.any { it.first == path } }
        return chat.posted.first { it.first == path }.second
    }

    private val steps = (1..7).joinToString(",") { "\"Step $it\"" }
    private val skill =
        """{"kind":"skill_draft","skillId":"k1","name":"Weekly report","goal":"Send the report","playbook":{"whenToUse":"Mondays","inputs":[],"steps":[$steps],"howToCheck":"","whatToReturn":"","approvalBoundaries":"","failureHandling":""},"status":"draft"}"""

    @Test
    fun aTaughtSkillIsChangedSavedAndPutInARoutine() = runComposeUiTest {
        val chat = chat(skill)
        show(chat)
        waitUntilExactlyOneExists(hasText("Weekly report"))
        onNodeWithText("Step 5").assertExists()
        onNodeWithText("Step 6").assertDoesNotExist()
        onNodeWithText("and 2 more").assertExists()
        onNodeWithText("Use it when: Mondays").assertExists()

        onNodeWithText("Edit").performScrollTo().performClick()
        onNodeWithContentDescription("Name").performTextReplacement("Monday report")
        onNodeWithText("Done").performScrollTo().performClick()
        onNodeWithText("Monday report").assertExists()
        onNodeWithText("Add to routine").performClick()
        assertEquals(FakeChat.BOT, routine?.first)
        assertEquals("Monday report", routine?.second?.name)
        assertTrue(routine!!.second.prompt.startsWith("Run taught skill: Monday report\nWhen to use: Mondays\nSteps:\n1. Step 1\n"))

        onNodeWithText("Save skill").performClick()
        assertEquals("""{"name":"Monday report"}""", sent(chat, "/api/app/skill-drafts/k1/save"))
        assertEquals(
            """{"name":"Monday report","playbook":{"whenToUse":"Mondays","inputs":[],"steps":[$steps],"howToCheck":"","whatToReturn":"","approvalBoundaries":"","failureHandling":""}}""",
            sent(chat, "/api/app/skill-drafts/k1"),
        )
        waitUntilExactlyOneExists(hasText("Saved"))
    }

    @Test
    fun aSkillThatDoesNotSaveSaysWhyAndKeepsItsSaveButton() = runComposeUiTest {
        val chat = chat(skill)
        chat.answers["/api/app/skill-drafts/k1"] = HttpStatusCode.Conflict to """{"defined":false,"code":"CONFLICT","status":409,"message":"This skill was deleted."}"""
        show(chat)
        waitUntilExactlyOneExists(hasText("Save skill"))
        onNodeWithText("Try it").performClick()
        waitUntilExactlyOneExists(hasText("This skill was deleted."))
        onNodeWithText("Save skill").assertExists()
        assertTrue(chat.posted.none { it.first.endsWith("/try") })
    }

    @Test
    fun aNewerCopyOfASkillNeverReplacesWhatThePersonTyped() {
        fun draft(name: String, saved: Boolean = false) = MessagePart.SkillDraft("k", name, "", SkillPlaybook(), saved)
        val form = SkillForm(draft("One"))
        form.sync(draft("Two"))
        assertEquals("Two", form.name.text.toString())
        form.name.setTextAndPlaceCursorAtEnd("Mine")
        form.sync(draft("Three", saved = true))
        assertEquals("Mine", form.name.text.toString())
        assertNotNull(form.saved)
        assertNull(SkillForm(draft("One")).saved)
    }

    @Test
    fun aReadyMadeSkillIsInstalledFromItsCard() = runComposeUiTest {
        val chat = chat("""{"kind":"skill_install","name":"xlsx"},{"kind":"skill_install","name":"gone"}""")
        chat.answers["/api/app/skills/curated"] = HttpStatusCode.OK to """[{"name":"xlsx","mark":"XL","line":"Work with spreadsheets","added":false}]"""
        show(chat)
        waitUntilExactlyOneExists(hasText("Work with spreadsheets"))
        onNodeWithText("gone").assertDoesNotExist()
        onNodeWithText("Install").performClick()
        waitUntilExactlyOneExists(hasText("Installed"))
        assertTrue(chat.posted.any { it.first == "/api/app/skills/curated/xlsx/add" })
    }

    private fun server(status: String) =
        """{"kind":"mcp_approval","serverId":"s1","name":"Docs","transport":"http","endpoint":"https://docs.test/mcp","needsOAuth":false,"status":"$status"}"""

    @Test
    fun aServerIsApprovedForTheBotOfTheChat() = runComposeUiTest {
        val chat = chat(server("pending"))
        show(chat)
        waitUntilExactlyOneExists(hasText("Connect MCP server “Docs”"))
        onNodeWithText("https://docs.test/mcp").assertExists()
        onNodeWithText("Approve").performClick()
        assertEquals("""{"threadId":"t","messageId":"m1"}""", sent(chat, "/api/app/bots/${FakeChat.BOT}/apps/s1/use"))
    }

    @Test
    fun aServerIsTurnedDown() = runComposeUiTest {
        val chat = chat(server("pending"))
        show(chat)
        waitUntilExactlyOneExists(hasText("Not now"))
        onNodeWithText("Not now").performClick()
        assertEquals("""{"threadId":"t","messageId":"m1"}""", sent(chat, "/api/app/bots/${FakeChat.BOT}/apps/s1/dismiss"))
    }

    private val needsYou = """{"kind":"computer","state":"Needs you","text":"Sign in to the **hotel** site"}"""
    private fun run(user: String = "u1") =
        ""","activeRuns":[{"id":"r9","userId":"$user","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"waiting_takeover","trigger":"user","createdAt":"2026-12-09T10:02:00.000Z"}]"""

    private fun FakeChat.withScreen() = apply {
        answers["/api/app/me"] = HttpStatusCode.OK to 
            """{"userId":"u1","email":"a@example.test","name":"Aina","spaceId":"s1","needsModel":false,"ticketBoardEnabled":false,"canChooseHostComputer":false,"sandboxProvider":"docker","avatarStyle":"organic","billingEnabled":false}"""
        answers["/api/app/bots/${FakeChat.BOT}/computer/preview"] = HttpStatusCode.OK to
            """{"image":"data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="}"""
    }

    @Test
    fun aBotWaitingAtItsComputerShowsItsScreenAndTakesAnAnswer() = runComposeUiTest {
        val chat = chat(needsYou, run()).withScreen()
        show(chat)
        waitUntilExactlyOneExists(hasText("Needs you"))
        waitUntilExactlyOneExists(hasContentDescription("The bot’s screen"))
        onNodeWithText("Take control on the web").performScrollTo().performClick()
        assertEquals(FakeChat.BOT, web)
        onNodeWithText("I’m done").performScrollTo().performClick()
        assertEquals("""{"runId":"r9","reason":"done"}""", sent(chat, "/api/app/bots/${FakeChat.BOT}/computer/release"))
    }

    @Test
    fun someoneElsesComputerRequestTakesNoAnswer() = runComposeUiTest {
        show(chat(needsYou, run("u2")).withScreen())
        waitUntilExactlyOneExists(hasText("Waiting"))
        onNodeWithText("Skip").assertDoesNotExist()
        onNodeWithText("Take control on the web").assertDoesNotExist()
    }

    @Test
    fun aServerWithoutTheRoutesKeepsTheWebLine() = runComposeUiTest {
        show(chat(needsYou, run()), routes = emptySet())
        waitUntilExactlyOneExists(hasText("Open Nadi Bot on the web to use this."))
        onNodeWithText("Skip").assertDoesNotExist()
    }
}
