package com.nadi2.client.ui.pointask

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointChat
import com.nadi2.client.data.point.PointPick
import com.nadi2.client.data.point.PointRole
import com.nadi2.client.data.point.PointSource
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.thread.ThreadStores
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow

/** What the answer panel shows of a chat, and what can be done in it. The chat's server is made up. */
@OptIn(ExperimentalTestApi::class)
class AnswerUiTest {
    private val language = Locale.getDefault()
    private val row = PointPick(PointSource("Numbers", PointRole.ROW, "Electricity", "Electricity RM 1,310"), ScreenBox(0, 0, 10, 10), 1)
    private val bot = PointBot(FakeChat.BOT, "Shop helper", "s", "#A97EFE")
    private val bots = MutableStateFlow<List<PointBot>?>(listOf(bot, PointBot("b", "Rexi", "s")))
    private var opened = 0
    private var closed = 0
    private lateinit var panel: AnswerPanel

    @AfterTest
    fun setLanguage() = Locale.setDefault(language)

    /** The panel after "Why?" was asked about a row of a chat that has [server]'s messages. */
    private fun panel(server: FakeChat, language: String = "en", check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            val scope = rememberCoroutineScope()
            panel = remember {
                val stores = ThreadStores(scope)
                val chat = PointChat.of(stores, "a", MutableStateFlow(false)) { server.store(it) }
                chat.message().send("Why?", listOf(row))
                AnswerPanel(scope, bot, chat, bots, { other -> PointChat.of(stores, other.id, MutableStateFlow(false)) { FakeChat().store(it, other.id) } }, { null }, { opened++ }, { closed++ })
            }
            ProvideAppLanguage(language) { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                AnswerView(panel)
            } }
        }
        waitFor("Why?")
        check()
    }

    private fun ComposeUiTest.shows(text: String) = onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.waitFor(text: String) = waitUntil("“$text” shows", 10_000) { shows(text) }
    private fun ComposeUiTest.waitGone(text: String) = waitUntil("“$text” is gone", 10_000) { !shows(text) }

    private fun FakeChat.says(seq: Int, blocks: String, run: String = "r1") = event(seq, "thread.message.created", """{"messageId":"m$seq","seq":$seq,"role":"bot","blocks":[$blocks]}""", run)
    private fun FakeChat.begins() = event(30, "run.started", """{"trigger":"user"}""")

    @Test
    fun theAnswerComesUnderTheQuestionAsItIsWritten() {
        val server = FakeChat(listOf(FakeChat.message("m1", 1, "bot", "Good morning")))
        panel(server) {
            waitFor("Electricity")
            server.begins()
            waitFor("Thinking")
            assertTrue(!shows("Good morning"), "what was said before is in the chat only")
            server.event(31, "thread.progress", """{"delta":"It doubled","streaming":true}""")
            waitFor("It doubled")
            server.says(32, """{"kind":"text","text":"It doubled in December."}""")
            server.event(33, "run.completed", "{}")
            waitFor("It doubled in December.")
            waitGone("Thinking")
        }
    }

    @Test
    fun aPageNamedInTheAnswerOpensTheChatAlsoWhileItIsWritten() {
        val server = FakeChat()
        panel(server) {
            server.begins()
            server.event(31, "thread.progress", """{"delta":"See [the bill](page:p1) and [the","streaming":true}""")
            waitFor("the bill")
            onNodeWithText("the bill", substring = true, useUnmergedTree = true).performFirstLinkClick()
            assertEquals(1, opened)
        }
    }

    @Test
    fun aCallMadeAfterTheQuestionIsItsCard() {
        val server = FakeChat()
        panel(server) {
            server.event(30, "thread.message.created", """{"messageId":"m30","seq":30,"role":"user","callId":"c1","blocks":[{"kind":"text","text":"Is it the same in May?"}]}""", "r5")
            server.event(31, "thread.message.created", """{"messageId":"m31","seq":31,"role":"bot","callId":"c1","blocks":[{"kind":"voice_call","callId":"c1","title":"","farewell":"","durationSeconds":42}]}""", "r5")
            waitFor("Phone call")
            waitFor("0:42")
            waitFor("Is it the same in May?")
        }
    }

    @Test
    fun creditThatRanOutNamesTheBot() {
        val server = FakeChat()
        panel(server) {
            server.begins()
            server.event(31, "run.failed", """{"error":"Not enough model credits. Add credits in Billing or connect your own API key.","retryable":true}""")
            waitFor("Shop helper could not answer")
            waitFor("There is not enough model credit.")
        }
    }

    @Test
    fun enterAsksMoreAndShiftEnterStartsALine() {
        val server = FakeChat()
        panel(server) {
            val field = onNodeWithContentDescription("Ask more", useUnmergedTree = true)
            field.assertIsFocused()
            field.performTextInput("And in May?")
            field.performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }
            field.performTextInput("Or June?")
            field.performKeyInput { pressKey(Key.Enter) }
            waitUntil(timeoutMillis = 10_000) { server.sent.size == 2 }
            waitUntil(timeoutMillis = 10_000) { panel.writing.text.text.isEmpty() }
            assertEquals(""""And in May?\nOr June?"""", server.sent[1]["text"].toString())
            assertEquals(null, server.sent[1]["pointSources"])
            waitFor("Or June?")
        }
    }

    @Test
    fun aFollowUpThatDidNotGoOutSaysSoInTheBox() {
        val server = FakeChat()
        panel(server) {
            server.sends = false
            onNodeWithContentDescription("Ask more", useUnmergedTree = true).performTextInput("And in May?")
            onNodeWithContentDescription("Send").performClick()
            waitFor("Not sent.")
            assertEquals(1, onAllNodesWithText("And in May?", useUnmergedTree = true).fetchSemanticsNodes().size, "only in the box")
            server.sends = true
            onNodeWithContentDescription("Try again").performClick()
            waitGone("Not sent.")
            waitFor("And in May?")
        }
    }

    @Test
    fun aPermissionIsGivenOnTheChatsOwnCard() {
        val server = FakeChat()
        panel(server) {
            server.begins()
            server.says(31, """{"kind":"ask","text":"Open the bill?","detail":"bill.pdf","approvalEffectId":"e","status":"pending","actions":[{"id":"allow","label":"Allow"},{"id":"deny","label":"Deny"}]}""")
            server.event(32, "run.waiting_input", "{}")
            waitFor("Open the bill?")
            waitFor("Allow once")
            waitGone("Thinking")
            onNodeWithText("Allow once").performClick()
            waitUntil(timeoutMillis = 10_000) { server.posted.any { it.first == "/api/app/thread/answer" && """"answer":"allow"""" in it.second } }
        }
    }

    @Test
    fun aSecretIsAnsweredInTheChat() {
        val server = FakeChat()
        panel(server) {
            server.begins()
            server.says(31, """{"kind":"text","text":"I need the key."},{"kind":"ask","text":"API key for the shop","input":"secret","purpose":"password","status":"pending"}""")
            server.event(32, "run.waiting_input", "{}")
            waitFor("API key for the shop")
            waitFor("I need the key.")
            waitFor("You can only answer this in the chat.")
            assertEquals(0, opened)
            onNodeWithText("Open in chat").performClick()
            assertEquals(1, opened)
        }
    }

    @Test
    fun aBotThatWaitsForSomethingUnknownNeverOnlyWorks() {
        val server = FakeChat()
        panel(server) {
            server.begins()
            waitFor("Thinking")
            server.event(32, "run.waiting_input", "{}")
            waitFor("Needs you")
            waitFor("Open in chat")
            assertTrue(!shows("Thinking"))
            server.event(33, "thread.progress", """{"delta":"It doubled","streaming":true}""")
            waitGone("Needs you")
        }
    }

    @Test
    fun aCardFromBeforeTheQuestionIsSaidToo() {
        val ask = """{"id":"m1","threadId":"t","seq":1,"role":"bot","runId":"r0","blocks":[{"kind":"ask","text":"Send the order?","approvalEffectId":"e","status":"pending","actions":[{"id":"allow","label":"Allow"},{"id":"deny","label":"Deny"}]}],"createdAt":"2026-12-09T10:01:00.000Z"}"""
        val run = ""","activeRuns":[{"id":"r0","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"waiting_input","trigger":"user","routineId":null,"routineName":null,"createdAt":"2026-12-09T10:01:00.000Z"}]"""
        panel(FakeChat(listOf(ask), run)) {
            waitFor("Send the order?")
            waitFor("Open in chat")
        }
    }

    @Test
    fun aReplyThatFailedCanBeTriedAgain() {
        val server = FakeChat()
        panel(server) {
            server.begins()
            server.event(31, "run.failed", """{"error":"The model did not answer.","retryable":true}""")
            waitFor("The reply did not finish")
            onNodeWithText("Try again").performClick()
            waitUntil(timeoutMillis = 10_000) { server.posted.any { "retry" in it.first } }
        }
    }

    @Test
    fun theBotIsChangedFromItsName() = panel(FakeChat()) {
        onNodeWithText("Shop helper").performClick()
        onNodeWithText("Rexi").performClick()
        waitUntil(timeoutMillis = 10_000) { panel.talk.value.bot.id == "b" }
        waitGone("Why?")
        onNodeWithText("Rexi").assertExists()
        runOnIdle { bots.value = listOf(PointBot("b", "Rexi", "s")) }
        onNodeWithText("Rexi").assertIsNotEnabled()
    }

    @Test
    fun itCanBeClosedAndLeadsToTheChat() = panel(FakeChat(), "ms") {
        onNodeWithText("Buka chat").performClick()
        onNodeWithContentDescription("Tutup").performClick()
        assertEquals(1 to 1, opened to closed)
        onNodeWithContentDescription("Tanya lagi", useUnmergedTree = true).assertExists()
    }
}
