package com.nadi2.client.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.nadi2.client.data.offline.MemoryOfflineDisk
import com.nadi2.client.ui.theme.Nadi2FormFactor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A payment card and a contact that a bot asks for, in the whole app: in a chat, and in the questions of a team chat. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SecretFormHostsUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun ask(type: String, title: String, end: String = "") =
        """{"kind":"ask","text":"$title","input":"secret","purpose":"password","credential":{"name":"x","origin":"","auth":{"type":"$type"}}$end}"""

    private val card = "Payment card for Penang Hotels"
    private val contact = "Contact details for the booking"
    private val refused = """{"code":"X","status":500,"message":"Rejected 4242424242424242"}"""

    private fun chatOf(block: String, waits: Boolean = true) =
        """{"threadId":"t","botId":"a","userId":"me","cursor":5,"olderCursor":null,"messages":[${FakeHome.message("m1", 1, "bot", block)}],"activeRuns":[${
            if (waits) """{"id":"r","userId":"me","botId":"a","threadId":"t","taskId":"k","status":"waiting_input","trigger":"user","createdAt":"2026-12-24T01:10:00.000Z"}""" else ""
        }]}"""

    /** [path] refuses what it is sent, but only once the returned latch opens. Until then it is on its way. */
    private fun FakeHome.refuseLater(path: String) = CountDownLatch(1).also { latch ->
        answers[path] = {
            latch.await(20, TimeUnit.SECONDS)
            500 to refused
        }
    }

    /** Presses Save twice while the first is still on its way, then lets it be refused. */
    private fun ComposeUiTest.saveTwice(server: FakeHome, path: String, latch: CountDownLatch) {
        repeat(2) { onNodeWithText("Save").performClick() }
        waitUntil(timeoutMillis = 10_000) { server.sentTo(path).isNotEmpty() }
        onNodeWithText("Save").performClick()
        latch.countDown()
        waitFor("Not sent. Try again.")
        assertEquals(1, server.sentTo(path).size)
    }

    private fun FakeHome.withVault() = apply {
        answer("/space-settings", "[]")
        answer("/vault", """[{"name":"home","title":"Home","origin":"","auth":{"type":"contact"}},{"name":"visa","title":"Office card","origin":"","auth":{"type":"card"}}]""")
    }

    private fun ComposeUiTest.field(label: String) = onNode(hasSetTextAction() and hasContentDescription(label))

    private fun ComposeUiTest.type(label: String, text: String) = field(label).performScrollTo().performTextInput(text)

    private fun ComposeUiTest.typed(label: String) = field(label).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    @Test
    fun aCardIsSentFromAChat() {
        for (form in Nadi2FormFactor.entries) {
            val disk = MemoryOfflineDisk { Clock.System.now().toEpochMilliseconds() }
            val yesterday = (Clock.System.now() - 1.days).toString()
            fun today(json: String) = json.replace(Regex("2026-12-24T[0-9:.]+Z"), yesterday)
            val server = FakeHome().withVault().apply {
                answer("/me", """{"ticketBoardEnabled":false,"userId":"me","email":"aina@example.com","name":"Aina","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"","avatarStyle":"robot","billingEnabled":false}""")
                answer("/spaces", today(FakeHome.spaces(bots = listOf(FakeHome.bot("a", "Writer")))))
                answer("/thread", today(chatOf(ask("card", card))))
            }
            val latch = server.refuseLater("/thread/answer")
            server.open(form, shown = card, offlineDisk = disk) {
                onNodeWithText("Continue").performClick()
                waitFor("Billing address")
                type("Card number", "4242 4242 4242 4242")
                type("Expiry", "08/30")
                onNodeWithContentDescription("Billing address").performScrollTo().performClick()
                waitFor("Home")
                assertFalse(shows("Office card"), "only contacts")
                onNodeWithText("Home").performClick()
                saveTwice(server, "/thread/answer", latch)
                assertEquals("4242 4242 4242 4242", typed("Card number"))
                assertFalse(shows("Rejected", part = true), "the server's words can repeat what was typed")

                server.answer("/thread/answer", """{"ok":true}""")
                server.answer("/thread", today(chatOf(ask("card", card, ""","status":"answered","answer":"" """), waits = false)))
                onNodeWithText("Save").performClick()
                waitFor("Saved")
                waitGone("Card number")
                assertFalse(shows("4242", part = true))
                val value = """{\"number\":\"4242424242424242\",\"expMonth\":8,\"expYear\":2030,\"billing\":\"home\"}"""
                assertEquals("""{"botId":"a","runId":"r","messageId":"m1","answer":"$value"}""", server.sentTo("/thread/answer").last())
                assertEquals(2, server.sentTo("/thread/answer").size)
                // Only the answer had it, and never the message box or another request.
                assertEquals(setOf("/thread/answer"), server.posted.filter { "4242" in it.second }.map { it.first }.toSet())
                waitUntil(conditionDescription = "the chat is kept on the device", timeoutMillis = 10_000) { card in disk.text() }
                assertFalse("4242" in disk.text() || "08/30" in disk.text())
            }
        }
    }

    @Test
    fun aFormOpenedAgainIsBlankAndCanDismissTheRequest() {
        for (form in Nadi2FormFactor.entries) {
            val server = FakeHome().withVault().apply {
                answer("/thread", chatOf(ask("contact", contact)))
                answer("/thread/answer", """{"ok":true}""")
            }
            server.open(form, shown = contact) {
                onNodeWithText("Continue").performClick()
                waitFor("Full name")
                type("Full name", "Aina Rahman")
                onNodeWithText("Cancel").performClick()
                waitGone("Full name")
                onNodeWithText("Continue").performClick()
                waitFor("Full name")
                assertEquals("", typed("Full name"))
                assertFalse("/vault" in server.asked, "a contact has no billing address")
                server.answer("/thread", chatOf(ask("contact", contact, ""","status":"answered","answer":"","dismissed":true"""), waits = false))
                onNodeWithText("Dismiss request").run { if (form == Nadi2FormFactor.TOUCH) performScrollTo() else this }.performClick()
                waitFor("Dismissed")
                waitGone("Full name")
                assertEquals("""{"botId":"a","runId":"r","messageId":"m1","answer":"","dismiss":true}""", server.sentTo("/thread/answer").single())
            }
        }
    }

    @Test
    fun theQuestionsOfATeamChatHaveTheSameForms() {
        val chat = """{"id":"c1","spaceId":"home","botId":"a","provider":"slack","connected":true,"owned":true,"displayName":"#launch","participantNames":["Aina"],
            "teamChatAmbientEnabled":null,"teamChatRules":null,"automatedSenderPolicies":{},"automatedSenders":[],"threadId":"t9","preview":"","unread":false,"updatedAt":"2026-12-20T10:00:00.000Z"}"""
        val asks = "/channels/conversations/c1/asks"
        val answer = "/channels/conversations/c1/answer"
        val first = FakeHome.message("m1", 1, "bot", ask("card", card))
        val second = FakeHome.message("m2", 2, "bot", ask("contact", contact))
        val server = FakeHome().withVault().apply {
            answer("/spaces", FakeHome.spaces(listOf(FakeHome.bot("a", "Writer")), chats = chat))
            answer(asks, """{"title":"#launch","messages":[$first]}""")
        }
        val latch = server.refuseLater(answer)
        server.open(Nadi2FormFactor.DESKTOP) {
            waitFor("Team chats that need you")
            onNodeWithText("#launch").performClick()
            waitFor(card)
            onNodeWithText("Continue").performClick()
            waitFor("Billing address")
            type("Card number", "4242 4242 4242 4242")
            type("Expiry", "0830")
            saveTwice(server, answer, latch)
            assertEquals("4242 4242 4242 4242", typed("Card number"))

            server.answer(answer, """{"ok":true}""")
            server.answer(asks, """{"title":"#launch","messages":[$second]}""")
            onNodeWithText("Save").performClick()
            waitFor(contact)
            waitGone("Card number")
            assertContains(server.sentTo(answer).last(), """{\"number\":\"4242424242424242\",\"expMonth\":8,\"expYear\":2030}""")

            onNodeWithText("Continue").performClick()
            waitFor("Full name")
            server.answer(asks, """{"title":"#launch","messages":[]}""")
            onNodeWithText("Dismiss request").performClick()
            waitFor("Nothing is waiting on you here.")
            assertFalse(shows("Full name"))
        }
    }

    private fun ComposeUiTest.shows(text: String, part: Boolean) = onAllNodes(androidx.compose.ui.test.hasText(text, substring = part)).fetchSemanticsNodes().isNotEmpty()
}
