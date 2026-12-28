package com.nadi2.client.ui.cards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.approvals.AppApiApprovals
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.ChatScreen
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.header
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** "Always allow..." on a permission, from the card to the line it becomes. */
@OptIn(ExperimentalTestApi::class)
class CardRulesUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    @AfterTest
    fun stop() = scope.cancel()

    private val draft = """"standingAllowed":true,"ruleDraft":{"toolName":"bash","command":"pnpm test","deviceId":"d1"}"""

    private fun card(id: String, more: String, text: String = "Allow this command?") =
        """{"id":"$id","threadId":"t","seq":${id.drop(1)},"role":"bot","runId":"r1","botId":"${FakeChat.BOT}","createdAt":"2026-12-09T10:02:00.000Z","blocks":[""" +
            """{"kind":"ask","text":"$text","detail":"pnpm test","detailFormat":"code","approvalEffectId":"e$id","actions":[{"id":"allow","label":"Allow"},{"id":"deny","label":"Deny"}]$more}]}"""

    private val messages = CopyOnWriteArrayList(listOf(card("m1", ",$draft")))

    private val chat = FakeChat(
        messages,
        ""","activeRuns":[{"id":"r1","userId":"u1","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"waiting_input","trigger":"user","createdAt":"2026-12-09T10:00:00.000Z"}]""",
    ).also {
        it.answers["/api/app/me"] = HttpStatusCode.OK to
            """{"ticketBoardEnabled":false,"userId":"u1","email":"a@example.test","name":"A","spaceId":"s","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"x","avatarStyle":"organic","billingEnabled":false}"""
        it.answers[DRAFT] = HttpStatusCode.OK to """{"sentence":"Always allow pnpm test"}"""
        it.answers[PREVIEW] = reading("")
        it.answers[SAVE] = saved("")
    }

    private fun reading(more: String) = HttpStatusCode.OK to """{"checked":true,"interpretation":"Runs the tests","effect":"always_allow"$more}"""

    private fun saved(more: String) = HttpStatusCode.OK to """{"ok":true,"rule":{"id":"k1","sentence":"x"$more}}"""

    private fun ComposeUiTest.show(desktop: Boolean = true, routes: Set<ServerRoute> = ServerRoute.entries.toSet(), width: Int = if (desktop) 900 else 390): ChatCards {
        val store = chat.store(scope).also { it.start() }
        val cards = ChatCards(chat.chatApi(), store, scope, routes, approvals = AppApiApprovals(chat.transport))
        setContent {
            Nadi2Theme(darkTheme = true, formFactor = if (desktop) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) {
                CompositionLocalProvider(LocalRemoteImages provides null) {
                    Box(Modifier.size(width.dp, 700.dp)) { ChatScreen(store, row.header(), wide = desktop, onBack = {}, cards = cards) }
                }
            }
        }
        waitUntilExactlyOneExists(hasText("Allow once"), 5_000)
        return cards
    }

    private fun ComposeUiTest.openEditor() {
        onNodeWithText(BUTTON).performClick()
        waitUntilExactlyOneExists(hasText("Always allow this?"), 5_000)
    }

    /** The answer as the server keeps it: an ordinary one. */
    private fun answered() = messages.set(0, card("m1", ""","status":"answered","answer":"allow""""))

    private fun posted(path: String) = chat.posted.filter { it.first == path }.map { it.second }

    private fun ComposeUiTest.waitForSaves(count: Int) = waitUntil(timeoutMillis = 5_000) { posted(SAVE).size == count }

    private val ComposeUiTest.field: SemanticsNodeInteraction get() = onNodeWithContentDescription("Rule")

    @Test
    fun aRuleIsEditedSavedAndTheCardAllowed() = runComposeUiTest {
        show()
        val (once, always, deny) = listOf("Allow once", BUTTON, "Deny").map { onNodeWithText(it).getUnclippedBoundsInRoot() }
        assertTrue(once.top == always.top && always.top == deny.top && once.right < always.left && always.right < deny.left, "one line, in this order")
        openEditor()
        assertEquals(listOf("""{"toolName":"bash","command":"pnpm test","deviceId":"d1"}"""), posted(DRAFT))
        onNodeWithText("I drafted a rule from the command. Edit it if you like.").assertExists()
        field.assertTextContains("Always allow pnpm test")
        waitUntilExactlyOneExists(hasText("Runs the tests", substring = true), 5_000)
        assertEquals("""{"sentence":"Always allow pnpm test","deviceId":"d1"}""", posted(PREVIEW).single())
        field.performTextReplacement(" Always allow pnpm test in this project ")
        answered()
        onNodeWithText("Save and allow").performClick()
        waitUntilExactlyOneExists(hasText("Allowed, and your rule is saved"), 5_000)
        waitUntilDoesNotExist(hasText("Always allow this?"), 5_000)
        assertEquals(listOf("""{"botId":"${FakeChat.BOT}","runId":"r1","messageId":"m1","sentence":"Always allow pnpm test in this project","deviceId":"d1"}"""), posted(SAVE))
        assertTrue(posted("/api/app/thread/answer").isEmpty())
    }

    @Test
    fun aPhoneHasTheButtonsUnderEachOtherAndTheRuleInASheet() = runComposeUiTest {
        chat.answers[SAVE] = saved(""","alreadySaved":true""")
        show(desktop = false)
        val (once, always, deny) = listOf("Allow once", BUTTON, "Deny").map { onNodeWithText(it).getUnclippedBoundsInRoot() }
        assertTrue(once.bottom <= always.top && always.bottom <= deny.top)
        openEditor()
        field.assertTextContains("Always allow pnpm test")
        answered()
        onNodeWithText("Save and allow").performClick()
        waitUntilExactlyOneExists(hasText("Allowed. This rule was already saved"), 5_000)
        waitUntilDoesNotExist(hasText("Always allow this?"), 5_000)
    }

    @Test
    fun aRuleThatIsNotSavedSaysWhyInTheEditorAndTheCardStays() = runComposeUiTest {
        chat.answers[SAVE] = HttpStatusCode.BadRequest to """{"defined":false,"code":"BAD_REQUEST","status":400,"message":"This always asks."}"""
        show()
        openEditor()
        onNodeWithText("Save and allow").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("This always asks.", substring = true).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Always allow this?").assertExists()
        // Said once: the card under the editor does not repeat it.
        onNodeWithText("This always asks.", substring = true).assertExists()
        // It is about these words, so it goes once they change.
        field.performTextReplacement("Always allow pnpm test, please")
        onNodeWithText("This always asks.", substring = true).assertDoesNotExist()
        // It can be tried again, and closing the editor leaves the card as it was.
        onNodeWithText("Save and allow").assertIsEnabled().performClick()
        waitForSaves(2)
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("This always asks.", substring = true).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Cancel").performClick()
        waitUntilDoesNotExist(hasText("Always allow this?"), 5_000)
        onNodeWithText("This always asks.", substring = true).assertDoesNotExist()
        for (button in listOf("Allow once", BUTTON, "Deny")) onNodeWithText(button).assertIsEnabled()
    }

    @Test
    fun aSecondPressAndTheOtherButtonsDoNothingWhileItSaves() = runComposeUiTest {
        chat.silent += SAVE
        show()
        openEditor()
        // Two presses before the screen is drawn again.
        val save = onNodeWithText("Save and allow")
        mainClock.autoAdvance = false
        save.performClick()
        save.performClick()
        mainClock.autoAdvance = true
        waitForSaves(1)
        for (button in listOf("Allow once", BUTTON, "Deny")) onNodeWithText(button).assertIsNotEnabled()
        Thread.sleep(300)
        assertEquals(1, posted(SAVE).size)
        assertTrue(posted("/api/app/thread/answer").isEmpty())
    }

    @Test
    fun aRuleThatCannotAllowIsNotSavedAndABroadOneOnlyKnowingly() = runComposeUiTest {
        chat.answers[PREVIEW] = reading(""","tooBroad":true""")
        show()
        openEditor()
        waitUntilExactlyOneExists(hasText("Save anyway"), 5_000)
        onNodeWithText("Save anyway").assertIsEnabled()
        chat.answers[PREVIEW] = reading(""","alwaysAsks":["rm -rf"]""")
        field.performTextReplacement("Always allow rm -rf")
        waitUntil(timeoutMillis = 5_000) { posted(PREVIEW).size == 2 }
        waitUntilExactlyOneExists(hasText("rm -rf", substring = true) and hasText("ask", substring = true), 5_000)
        onNodeWithText("Save and allow").assertIsNotEnabled()
    }

    @Test
    fun aRuleNobodyCouldDraftStartsEmpty() = runComposeUiTest {
        chat.answers[DRAFT] = HttpStatusCode.OK to """{"sentence":""}"""
        show()
        openEditor()
        onNodeWithText("I drafted a rule", substring = true).assertDoesNotExist()
        onNodeWithText("Save and allow").assertIsNotEnabled()
        field.performTextReplacement("Always allow tests")
        onNodeWithText("Save and allow").assertIsEnabled()
    }

    @Test
    fun aCardAnsweredElsewhereClosesItsEditorAndTheNextOneCanOpen() = runComposeUiTest {
        messages += card("m2", ",$draft", "Allow the other command?")
        val store = chat.store(scope).also { it.start() }
        val rules = CardRules(AppApiApprovals(chat.transport), store, scope)
        waitUntil(timeoutMillis = 5_000) { store.state.value.messages.size == 2 }
        val asked = store.state.value.messages.map { (it.parts.single() as MessagePart.Ask).ruleDraft!! }
        rules.start("m1", asked[0])
        rules.start("m2", asked[1])
        waitUntil(timeoutMillis = 5_000) { rules.open != null }
        assertEquals("m1", rules.open?.messageId, "one at a time")
        answered()
        runBlocking { store.load() }
        assertTrue(!rules.waits("m1"))
        rules.close()
        rules.start("m1", asked[0])
        waitUntil(timeoutMillis = 5_000) { rules.drafting == null }
        assertEquals(null, rules.open, "an answered card takes no rule")
        rules.start("m2", asked[1])
        waitUntil(timeoutMillis = 5_000) { rules.open?.messageId == "m2" }
    }

    @Test
    fun aServerThatSaysLateThatItCanGetsTheButtonAndTheEditorStays() = runComposeUiTest {
        val cards = show(routes = emptySet())
        onNodeWithText(BUTTON).assertDoesNotExist()
        cards.routes = setOf(ServerRoute.RULE_FROM_CARD)
        waitUntilExactlyOneExists(hasText(BUTTON), 5_000)
        openEditor()
        field.performTextReplacement("Mine")
        cards.routes = ServerRoute.entries.toSet()
        waitForIdle()
        field.assertTextContains("Mine")
    }

    @Test
    fun withoutADraftThereIsNoButton() = runComposeUiTest {
        messages[0] = card("m1", ""","standingAllowed":true,"existingRule":"Always allow pnpm test"""")
        show()
        onNodeWithText(BUTTON).assertDoesNotExist()
    }

    @Test
    fun anOlderServerHasNoButton() = runComposeUiTest {
        show(routes = ServerRoute.entries.toSet() - ServerRoute.RULE_FROM_CARD)
        onNodeWithText(BUTTON).assertDoesNotExist()
    }

    private companion object {
        const val BUTTON = "Always allow..."
        const val DRAFT = "/api/app/approvals/rules/draft"
        const val PREVIEW = "/api/app/approvals/rules/preview"
        const val SAVE = "/api/app/approvals/rules/save-and-allow"
    }
}
