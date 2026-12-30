package com.nadi2.client.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import com.nadi2.client.ui.theme.Nadi2FormFactor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A bot dragged with the mouse into another section of the list. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SectionDragUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val trips = """{"id":"trips","name":"Trips","position":0,"createdAt":"2026-12-10T01:00:00Z","updatedAt":"2026-12-10T01:00:00Z"}"""
    private val work = """{"id":"work","name":"Work","position":1,"createdAt":"2026-12-10T01:00:00Z","updatedAt":"2026-12-10T01:00:00Z"}"""

    private fun server(writerIn: String? = "trips") = FakeHome().apply {
        fun list(section: String?) = answer("/spaces", FakeHome.spaces(listOf(FakeHome.bot("a", "Writer", section), FakeHome.bot("b", "Researcher", "work")), sections = "$trips,$work"))
        list(writerIn)
        answers["/bots/a"] = { body ->
            val section = Regex("\"sectionId\":\"(\\w+)\"").find(body)?.groupValues?.get(1)
            list(section)
            200 to FakeHome.bot("a", "Writer", section, extra = """,$PROFILE""")
        }
    }

    private fun ComposeUiTest.middle(text: String): Offset = onAllNodesWithText(text).onFirst().fetchSemanticsNode().boundsInRoot.center

    private fun ComposeUiTest.take(from: String) = onRoot().performMouseInput {
        moveTo(middle(from))
        press()
        moveBy(Offset(6f, 12f))
        moveBy(Offset(6f, 12f))
    }

    private fun ComposeUiTest.dragged() = onAllNodes(hasTestTag(DRAG_TAG)).fetchSemanticsNodes().isNotEmpty()

    private fun FakeHome.moves() = sentTo("/bots/a") + posted.filter { "/bots/a" in it.first && it.first != "/bots/a" }.map { it.second }

    @Test
    fun letGoOverAnotherSectionItMovesThere() {
        val server = server()
        server.open(Nadi2FormFactor.DESKTOP, chat = null) {
            waitFor("Work")
            take("Writer")
            waitForIdle()
            assertTrue(dragged())
            val to = middle("Work")
            onRoot().performMouseInput { moveTo(to) }
            waitFor("Move to Work")
            onRoot().performMouseInput { release() }
            waitForIdle()
            assertFalse(dragged())
            waitUntil(timeoutMillis = 5_000) { server.moves().isNotEmpty() }
            assertContains(server.moves().single(), """"sectionId":"work"""")
            // Rows glide to their new place.
            waitUntil(timeoutMillis = 5_000) { middle("Writer").y > middle("Work").y }
            assertFalse(shows("Here is the plan"), "a drag does not open the chat")
        }
    }

    @Test
    fun aGroupIsDraggedTooByItsOwnRoutes() {
        val server = server()
        fun list(section: String?) = server.answer("/spaces", FakeHome.spaces(listOf(FakeHome.bot("a", "Writer", "trips"), FakeHome.bot("b", "Researcher", "work")), sections = "$trips,$work", groups = listOf(FakeHome.group("g", "Penang", "a" to "Writer", "b" to "Researcher", section = section))))
        list("trips")
        server.answers["/bot-sections/work/members"] = {
            list("work")
            200 to """{"ok":true}"""
        }
        server.open(Nadi2FormFactor.DESKTOP, chat = null) {
            waitFor("Work")
            take("Penang")
            waitForIdle()
            val to = middle("Work")
            onRoot().performMouseInput { moveTo(to) }
            waitFor("Move to Work")
            onRoot().performMouseInput { release() }
            waitUntil(timeoutMillis = 5_000) { server.sentTo("/bot-sections/work/members").isNotEmpty() }
            assertEquals(listOf("""{"groupId":"g"}"""), server.sentTo("/bot-sections/work/members"))
            waitUntil(timeoutMillis = 5_000) { middle("Penang").y > middle("Work").y }
            assertTrue(server.posted.none { it.first.startsWith("/bots/") })
        }
    }

    @Test
    fun letGoInItsOwnSectionNothingChanges() {
        val server = server()
        server.open(Nadi2FormFactor.DESKTOP, chat = null) {
            waitFor("Work")
            take("Writer")
            val to = middle("Trips")
            onRoot().performMouseInput {
                moveTo(to)
                release()
            }
            waitForIdle()
            assertEquals(emptyList(), server.moves())
            assertFalse(shows("Here is the plan"))
        }
    }

    @Test
    fun outOfEverySectionThereIsAPlaceWhileItIsDragged() {
        val server = server()
        server.open(Nadi2FormFactor.DESKTOP, chat = null) {
            waitFor("Work")
            assertFalse(shows("Unassigned"))
            take("Writer")
            waitFor("Unassigned")
            val to = middle("Unassigned")
            onRoot().performMouseInput { moveTo(to) }
            waitFor("Move to Unassigned")
            onRoot().performMouseInput { release() }
            waitUntil(timeoutMillis = 5_000) { server.moves().isNotEmpty() }
            assertContains(server.moves().single(), """"sectionId":null""")
        }
    }

    @Test
    fun aRefusedMoveIsPutBack() {
        val server = server().apply { answer("/bots/a", """{"code":"INTERNAL","status":500,"message":"Boom"}""", 500) }
        server.open(Nadi2FormFactor.DESKTOP, chat = null) {
            waitFor("Work")
            take("Writer")
            val to = middle("Work")
            onRoot().performMouseInput {
                moveTo(to)
                release()
            }
            waitFor("Could not change the chat. Try again.")
            assertEquals(1, server.moves().size)
            waitUntil(timeoutMillis = 5_000) { middle("Writer").y < middle("Work").y }
        }
    }

    private companion object {
        /** What a bot's own answer has more than its row in the list. */
        const val PROFILE = """"description":"","instructions":"","archivedAt":null,"memoryScope":null,"threadId":"t","computerMode":"team","createdAt":"2026-12-01T08:15:00Z",
            "voiceId":null,"autoSpeak":false,"modelProvider":null,"modelId":null,"thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false"""
    }
}
