package com.nadi2.client.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nadi2.client.ui.computers.BotComputerTest
import com.nadi2.client.ui.theme.Nadi2FormFactor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    private companion object {
        const val ON_THE_WEB = "Open Nadi Bot on the web to use this."
    }
}
