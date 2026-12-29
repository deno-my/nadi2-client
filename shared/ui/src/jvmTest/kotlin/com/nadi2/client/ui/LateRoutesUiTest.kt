package com.nadi2.client.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.offline.MemoryOfflineDisk
import com.nadi2.client.ui.computers.BotComputerTest
import com.nadi2.client.ui.theme.Nadi2FormFactor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.CompletableDeferred

/** A chat that opens before the app knows what the server can do gets the rest as soon as it does, without being opened again. */
@OptIn(ExperimentalTestApi::class)
internal class LateRoutesUiTest : BotComputerTest() {
    private val routes = CompletableDeferred<Unit>()

    private fun late() = server().apply { routesHeld = routes }

    @Test
    fun theCardOfItsComputerGetsTakeControl() {
        val server = late()
        server.asksInChat()
        server.openHome(Nadi2FormFactor.DESKTOP) {
            waitFor(ON_THE_WEB)
            assertFalse(shows("Take control"))
            routes.complete(Unit)
            waitFor("Take control")
            assertFalse(shows(ON_THE_WEB))
            onNodeWithText("Take control").performClick()
            waitFor("screen to use")
            assertEquals(1, server.sentTo("$base/takeover").size)
        }
    }

    @Test
    fun aCardsWorkGoesOnMeanwhile() {
        val server = late()
        val answered = CountDownLatch(1)
        server.answers["/bots/a/instructions/restore"] = {
            answered.await(10, TimeUnit.SECONDS)
            200 to "{}"
        }
        server.answer(
            "/thread",
            FakeHome.thread(
                """{"kind":"text","text":"Here is the plan"},{"kind":"ask","text":"Instructions updated","instructionUpdate":{"botId":"a","before":"Old","after":"New","reason":"","undoVersionId":"v3"}}""",
                FakeHome.message("m2", 2, "bot", """{"kind":"skill_install","name":"xlsx"}"""),
            ),
        )
        server.answer("/skills/curated", """[{"name":"xlsx","mark":"XL","line":"Work with spreadsheets","added":false}]""")
        server.openHome(Nadi2FormFactor.DESKTOP) {
            waitFor(ON_THE_WEB)
            onNodeWithText("Undo").performClick()
            waitUntil(timeoutMillis = 10_000) { server.sentTo("/bots/a/instructions/restore").isNotEmpty() }
            routes.complete(Unit)
            waitGone(ON_THE_WEB)
            answered.countDown()
            waitFor("Restored")
            assertFalse(shows("Undo"))
            assertEquals(1, server.sentTo("/bots/a/instructions/restore").size)
        }
    }

    @Test
    fun itsPinnedMessagesAndSideChatsShow() {
        for (form in Nadi2FormFactor.entries) {
            val held = CompletableDeferred<Unit>()
            val server = FakeHome().apply { routesHeld = held }
            server.answer("/thread/pins", """[{"messageId":"m1","text":"Here is the plan"}]""")
            server.answer("/thread/side-chats", """[{"id":"s1","messageId":"m1","question":"And on Sunday?"}]""")
            server.open(form) {
                waitForIdle()
                assertFalse(shows("Pinned messages") || shows("And on Sunday?"), "$form")
                held.complete(Unit)
                waitFor("Pinned messages")
                waitFor("And on Sunday?")
            }
        }
    }

    private val yours = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "You reacted")

    /** Its one message has your reaction. */
    private fun reacted(without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        answer("/me", """{"ticketBoardEnabled":false,"userId":"me","email":"aina@example.test","name":"Aina","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"x","avatarStyle":"organic","billingEnabled":false}""")
        answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"}""", """{"id":"x1","threadId":"t","seq":2,"role":"user","author":{"id":"me","name":"Aina"},"replyToMessageId":"m1","createdAt":"2026-12-24T01:12:00.000Z","blocks":[{"kind":"text","text":"👍"}]}"""))
        answer("/thread/side-chats", """[{"id":"s1","messageId":"m1","question":"And on Sunday?"}]""")
    }

    private fun ComposeUiTest.chips(which: SemanticsMatcher? = null) = onAllNodes(hasContentDescription("👍, 1 reaction").let { if (which == null) it else it and which }).fetchSemanticsNodes().size

    @Test
    fun yourReactionIsMarkedAsYours() {
        for (form in Nadi2FormFactor.entries) {
            val held = CompletableDeferred<Unit>()
            val server = reacted().apply { routesHeld = held }
            server.open(form) {
                waitFor("👍, 1 reaction")
                assertEquals(0, chips(yours), "$form")
                val loads = server.asked.count { it == "/thread" }
                held.complete(Unit)
                waitUntil(conditionDescription = "the reaction is yours, $form", timeoutMillis = 10_000) { chips(yours) == 1 }
                assertEquals(loads, server.asked.count { it == "/thread" }, "$form: the chat was loaded again")
            }
        }
    }

    /** A side chat opens early only with the routes kept from the last start, of a server that took no reactions then. */
    @Test
    fun yourReactionInASideChatIsMarkedAsYours() {
        val disk = MemoryOfflineDisk { Clock.System.now().toEpochMilliseconds() }
        reacted(without = setOf(ServerRoute.REACT)).open(Nadi2FormFactor.DESKTOP, offlineDisk = disk) {
            waitUntil(timeoutMillis = 10_000) { "SIDE_CHATS" in disk.text() }
        }
        val held = CompletableDeferred<Unit>()
        reacted().apply { routesHeld = held }.open(Nadi2FormFactor.DESKTOP, offlineDisk = disk) {
            waitFor("And on Sunday?")
            onNodeWithText("And on Sunday?").performClick()
            waitUntil(conditionDescription = "both chats show", timeoutMillis = 10_000) { chips() == 2 }
            assertTrue(chips(yours) < 2)
            held.complete(Unit)
            waitUntil(conditionDescription = "both reactions are yours", timeoutMillis = 10_000) { chips(yours) == 2 }
        }
    }

    private companion object {
        const val ON_THE_WEB = "Open Nadi Bot on the web to use this."
    }
}
