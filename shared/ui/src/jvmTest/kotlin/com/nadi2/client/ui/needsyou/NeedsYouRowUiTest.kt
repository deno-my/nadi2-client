package com.nadi2.client.ui.needsyou

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.DRAG_TAG
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.spaces.openSearch
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The "Needs you" row over the chat list, which stays while the list scrolls under it. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class, ExperimentalFoundationApi::class)
class NeedsYouRowUiTest {
    @BeforeTest
    fun mainThread() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun noMainThread() = Dispatchers.resetMain()

    /** A Mac's window, a narrow one and an iPhone. */
    private val windows = listOf(
        Nadi2FormFactor.DESKTOP to DpSize(1000.dp, 700.dp), Nadi2FormFactor.DESKTOP to DpSize(480.dp, 700.dp), Nadi2FormFactor.TOUCH to DpSize(390.dp, 700.dp),
    )

    private val sections = listOf("trips" to "Trips", "work" to "Work").mapIndexed { i, (id, name) -> """{"id":"$id","name":"$name","position":$i,"createdAt":"2026-12-10T01:00:00Z","updatedAt":"2026-12-10T01:00:00Z"}""" }.joinToString(",")

    /** A pinned bot, one in Trips, and 30 in Work, "Helper 30" the last of them. */
    private fun home(waiting: Int, unread: Int? = null) = FakeHome().apply {
        val pinned = FakeHome.bot("a", "Writer").replace("\"pinned\":false", "\"pinned\":true")
        val helpers = (1..30).map { i -> FakeHome.bot("h$i", "Helper $i", "work").replace("T01:00:00Z", "T00:${(59 - i).toString().padStart(2, '0')}:00Z").let { if (i == unread) it.replace("\"unread\":false", "\"unread\":true") else it } }
        answer("/spaces", FakeHome.spaces(listOf(pinned, FakeHome.bot("b", "Researcher", "trips")) + helpers, sections = sections))
        waits(waiting)
    }

    private fun FakeHome.waits(count: Int) = answer("home:/waiting-cards", """{"cards":[${(1..count).joinToString(",") { """{"kind":"question","messageId":"c$it","threadId":"t","runId":"r$it","botId":"a","botName":"Writer","groupId":null,"groupName":null,"sideThreadId":null,"externalConversationId":null,"waitingSince":"2026-12-24T01:0$it:00.000Z","message":{"id":"c$it","threadId":"t","seq":$it,"role":"bot","botId":"a","runId":"r$it","createdAt":"2026-12-24T01:0$it:00.000Z","blocks":[{"kind":"ask","text":"Which day?","status":"pending","actions":[{"id":"x","label":"Friday"}]}]}}""" }}],"total":$count}""")

    private val row = hasContentDescription("Needs you, 1 card")
    private val list = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)

    private fun ComposeUiTest.top(text: String) = onAllNodesWithText(text).onFirst().fetchSemanticsNode().positionInRoot.y
    private fun ComposeUiTest.place(matcher: SemanticsMatcher): Rect = onAllNodes(matcher).fetchSemanticsNodes().single().boundsInRoot
    private fun ComposeUiTest.toItem(index: Int) {
        onAllNodes(list).onFirst().performScrollToIndex(index)
        waitForIdle()
    }
    private fun ComposeUiTest.shown(text: String) = runCatching { onAllNodesWithText(text).onFirst().assertIsDisplayed() }.isSuccess

    private fun FakeHome.on(form: Nadi2FormFactor, size: DpSize, test: ComposeUiTest.() -> Unit) = open(form, chat = null, size = size, touchSize = size, test = test)

    @Test
    fun itStaysWhileALongListScrollsToItsEndAndOpensThePage() {
        for ((form, size) in windows) home(waiting = 1).on(form, size) {
            waitFor("Needs you, 1 card")
            val before = place(row)
            assertTrue(before.bottom <= top("Writer"), "over the pinned chats")
            toItem(30)
            waitUntil("the end", 5_000) { shown("Helper 30") }
            assertTrue(!shown("Writer"), "the pinned chats scroll away under it")
            onNode(row).assertIsDisplayed()
            assertEquals(before, place(row))
            assertTrue(place(list).top >= before.bottom, "no row of the list is behind it")
            onNode(row).performClick()
            waitFor("Friday")
        }
    }

    @Test
    fun nothingMovesWhenItComesAndGoes() {
        // In the middle, and at the very end, where the list has nothing left to scroll.
        for ((form, size) in windows) for ((index, name) in listOf(15 to "Helper 18", 35 to "Helper 30")) {
            val server = home(waiting = 0)
            server.on(form, size) {
                waitUntil("the first read", 10_000) { "/waiting-cards" in server.asked }
                toItem(index)
                assertTrue(shown(name))
                val before = top(name)
                server.waits(1)
                server.tell("runs")
                waitFor("Needs you, 1 card")
                waitForIdle()
                assertEquals(before, top(name), 1f, "$name when the row comes, $form $size")
                onNode(row).assertIsDisplayed()
                server.waits(0)
                server.tell("runs")
                waitGone("Needs you, 1 card")
                waitForIdle()
                assertEquals(before, top(name), 1f, "$name when the row goes, $form $size")
            }
        }
    }

    private fun assertEquals(expected: Float, actual: Float, within: Float, what: String) = assertTrue(abs(expected - actual) <= within, "$what: $expected, $actual")

    @Test
    fun atItsTopTheListMakesRoomAndLeavesNoGap() {
        for ((form, size) in windows) {
            val server = home(waiting = 0)
            server.on(form, size) {
                waitUntil("the first read", 10_000) { "/waiting-cards" in server.asked }
                waitForIdle()
                val before = top("Trips")
                server.waits(1)
                server.tell("runs")
                waitFor("Needs you, 1 card")
                waitForIdle()
                assertTrue(place(row).bottom <= top("Writer"))
                assertTrue(top("Trips") > before)
                server.waits(0)
                server.tell("runs")
                waitGone("Needs you, 1 card")
                waitForIdle()
                assertEquals(before, top("Trips"))
            }
        }
    }

    @Test
    fun theKeyboardGoesThroughItToAListItNeverCovers() = home(waiting = 1).on(Nadi2FormFactor.DESKTOP, DpSize(1000.dp, 700.dp)) {
        waitFor("Needs you, 1 card")
        toItem(20)
        fun focused() = onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull()
        onNode(row).requestFocus()
        waitForIdle()
        assertEquals(listOf("Needs you, 1 card"), focused()?.config?.get(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription))
        onNode(row).performKeyInput { pressKey(Key.Tab) }
        waitForIdle()
        val under = place(row).bottom
        assertTrue(focused()!!.boundsInRoot.top >= under, "the next one is in the list")
        // Backwards through rows that were scrolled away: each one comes into view under it.
        onAllNodesWithText("Helper 20").onFirst().requestFocus()
        repeat(12) {
            onAllNodes(isFocused()).onFirst().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
            waitForIdle()
            val at = focused()!!.boundsInRoot
            assertTrue(at.top >= under - 1 && at.height > 0, "$at is under $under")
        }
    }

    @Test
    fun aScreenReaderMeetsItBeforeTheList() {
        for ((form, size) in windows) home(waiting = 1).on(form, size) {
            waitFor("Needs you, 1 card")
            toItem(20)
            val button = onNode(row).fetchSemanticsNode()
            val chats = onAllNodes(list).onFirst().fetchSemanticsNode()
            assertTrue(button.boundsInRoot.bottom <= chats.boundsInRoot.top)
            assertTrue(generateSequence(button) { it.parent }.none { it.id == chats.id }, "it is not a row of the list")
        }
    }

    @Test
    fun aBotIsStillDraggedIntoAnotherSection() {
        val server = home(waiting = 1)
        server.on(Nadi2FormFactor.DESKTOP, DpSize(1000.dp, 700.dp)) {
            waitFor("Needs you, 1 card")
            fun middle(text: String) = onAllNodesWithText(text).onFirst().fetchSemanticsNode().boundsInRoot.center
            onRoot().performMouseInput {
                moveTo(middle("Helper 1"))
                press()
                moveBy(Offset(6f, 12f))
                moveBy(Offset(6f, 12f))
            }
            waitForIdle()
            assertEquals(1, onAllNodes(hasTestTag(DRAG_TAG)).fetchSemanticsNodes().size)
            val to = middle("Trips")
            onRoot().performMouseInput { moveTo(to) }
            waitFor("Move to Trips")
            onRoot().performMouseInput { release() }
            waitUntil("the move", 5_000) { server.sentTo("/bots/h1").isNotEmpty() || server.posted.any { "/bots/h1" in it.first } || "/bots/h1" in server.asked }
        }
    }

    @Test
    fun thePhonesSearchHidesItAndBringsItBack() = home(waiting = 1).on(Nadi2FormFactor.TOUCH, DpSize(390.dp, 700.dp)) {
        waitFor("Needs you, 1 card")
        val before = place(row)
        toItem(20)
        val scrolled = top("Helper 20")
        openSearch("Search")
        assertEquals(before, place(row), "nothing is searched yet")
        onNode(hasSetTextAction()).performTextInput("Helper")
        waitGone("Needs you, 1 card")
        onNodeWithContentDescription("Close search").performClick()
        waitFor("Needs you, 1 card")
        assertEquals(before, place(row))
        assertEquals(scrolled, top("Helper 20"), "the list is where it was")
    }

    @Test
    fun thePillToAnUnreadChatAboveIsUnderIt() = home(waiting = 1, unread = 1).on(Nadi2FormFactor.TOUCH, DpSize(390.dp, 700.dp)) {
        waitFor("Needs you, 1 card")
        toItem(30)
        waitFor("1 unread, above")
        assertTrue(place(hasContentDescription("1 unread, above")).top >= place(row).bottom)
        onNode(hasContentDescription("1 unread, above")).performClick()
        waitUntil("the chat", 5_000) { shown("Helper 1") }
        waitForIdle()
        assertTrue(top("Helper 1") >= place(row).bottom)
    }
}
