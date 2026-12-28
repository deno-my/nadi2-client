@file:OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)

package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.pages.LocalPageHost
import com.nadi2.client.ui.pages.PageHost
import com.nadi2.client.ui.pages.PageRequest
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** The messages run on behind the message box, and what must stay in sight keeps clear of it. */
class ChatBottomRoomUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val commands = AppCommands()

    /** The keyboard's height over the end of the screen, home indicator included, and the home indicator's. */
    private var keyboard by mutableIntStateOf(0)
    private var home by mutableIntStateOf(0)

    private val insets = object : PlatformWindowInsets {
        override val ime = PlatformInsets(getBottom = { keyboard })
        override val navigationBars = PlatformInsets(getBottom = { home })
    }

    @AfterTest
    fun stop() = scope.cancel()

    private val messages = (1..40).map { i ->
        FakeChat.message("m$i", 1, if (i % 2 == 0) "bot" else "user", if (i == 12) "Take the ferry $i" else "Message $i", if (i % 2 == 0) "\"botId\":\"${FakeChat.BOT}\"," else "").replace("\"seq\":1,", "\"seq\":$i,")
    }

    private val pages = PageHost { Nadi2Result.Failure(Nadi2Error.Network("down")) }

    private fun chat(wide: Boolean = false, extra: String = "", jumpTo: String? = null, test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val store = FakeChat(messages, extra).store(scope).also { it.start() }
        setContent {
            CompositionLocalProvider(LocalPlatformWindowInsets provides insets, LocalPageHost provides pages) {
                Nadi2Theme(darkTheme = false, formFactor = if (wide) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) {
                    Box(Modifier.requiredSize(if (wide) 900.dp else 390.dp, 700.dp)) {
                        ChatScreen(store, row.header(), wide = wide, onBack = {}, commands = commands, jumpRequest = jumpTo, onResubscribe = {})
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { if (pages.request != null) onAllNodesWithTag(OPEN_PAGE_TAG).fetchSemanticsNodes().isNotEmpty() else if (jumpTo == null) has("Message 40") else has("Message 13") }
        waitForIdle()
        test()
    }

    private fun ComposeUiTest.has(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.box(): Rect = onNodeWithTag(MESSAGE_BOX_TAG).fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.message(text: String): Rect = onNodeWithText(text).fetchSemanticsNode().let { Rect(it.positionInRoot, androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }

    private fun ComposeUiTest.end(): Float = onRoot().fetchSemanticsNode().boundsInRoot.let { (it.height + 700f) / 2 }

    private fun ComposeUiTest.list() = onNode(hasScrollToIndexAction())

    private fun ComposeUiTest.type(text: String) {
        onNode(hasSetTextAction() and !hasContentDescription("Find in chat")).performTextInput(text)
        waitForIdle()
    }

    private fun ComposeUiTest.readBack() {
        list().performTouchInput { swipeDownBy(400f) }
        waitForIdle()
    }

    private fun androidx.compose.ui.test.TouchInjectionScope.swipeDownBy(y: Float, from: Offset = Offset(centerX, 150f)) {
        down(from)
        repeat(20) { moveBy(Offset(0f, y / 20), delayMillis = 30) }
        repeat(3) { moveBy(Offset.Zero, delayMillis = 60) }
        up()
    }

    private fun near(expected: Float, actual: Float, what: String) = assertTrue(abs(expected - actual) <= 1.5f, "$what: expected $expected, got $actual")

    private val lines = "One\nTwo\nThree\nFour\nFive"

    /** A room made anew would know no box, and the messages would be behind it until it is measured again. */
    @Test
    fun theRoomStaysTheSameAsTheChatIsDrawnAgain() {
        val boxes = HashMap<String, Set<Int>>()
        for (wide in listOf(true, false)) runComposeUiTest {
            var drawn by mutableIntStateOf(0)
            val rooms = ArrayList<ChatBottomRoom>()
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = if (wide) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) {
                    // A page opened beside the chat changes the gap too.
                    val gap = if (!wide) null else if (drawn < 2) 18.dp else 12.dp
                    rooms += rememberChatBottomRoom(rememberLazyListState(), gap.takeIf { drawn >= 0 })
                    LaunchedEffect(Unit) { rooms.first().boxResized(82) }
                }
            }
            repeat(3) {
                waitForIdle()
                drawn++
            }
            waitForIdle()
            assertTrue(rooms.size > 3, "drawn again")
            boxes[if (wide) "computer" else "phone"] = rooms.map { it.box }.toSet()
        }
        assertEquals(mapOf("computer" to setOf(82), "phone" to setOf(82)), boxes.toMap())
    }

    @Test
    fun theListReachesTheEndOfTheScreenAndItsLastMessageStopsOverTheBox() = chat {
        near(end(), list().fetchSemanticsNode().boundsInRoot.bottom, "the list's end")
        assertTrue(message("Message 40").bottom < box().top)
    }

    private fun ComposeUiTest.lastBubble(): Float = onAllNodesWithTag(BUBBLE_TAG).fetchSemanticsNodes().maxOf { it.positionInRoot.y + it.size.height }

    /** Under the newest message: 6, the row for the bots at work, and 12, the same with a bot at work as without. */
    @Test
    fun theRoomUnderTheNewestMessageIsTheWorkingRowsAlsoWhenIdle() {
        val working = ""","activeRuns":[{"id":"r1","userId":"u1","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"running","trigger":"user","createdAt":"2026-12-09T10:05:00.000Z"}]"""
        for ((wide, row) in listOf(true to 26f, false to 30f)) for (atWork in listOf(false, true)) chat(wide, extra = if (atWork) working else "") {
            if (atWork) waitUntil(timeoutMillis = 5_000) { has("Thinking") }
            waitForIdle()
            assertEquals(atWork, has("Thinking"))
            val what = "${if (wide) "computer" else "phone"}, ${if (atWork) "at work" else "idle"}"
            assertEquals(6f + row + 12f, box().top - lastBubble(), 0.5f, what)
            if (atWork) assertEquals(12f + row / 2, box().top - message("Thinking").center.y, 1f, what)
        }
    }

    @Test
    fun atTheEndTheLastMessageStaysOverABoxThatGrowsAndShrinks() = chat {
        val space = box().top - message("Message 40").bottom
        val before = box().top
        type(lines)
        assertTrue(box().top < before - 50f)
        near(space, box().top - message("Message 40").bottom, "over a tall box")
        onNode(hasSetTextAction()).performTextClearance()
        waitForIdle()
        near(before, box().top, "the box again")
        near(space, box().top - message("Message 40").bottom, "over a low box")
    }

    @Test
    fun furtherUpNothingMovesWhileTheBoxGrowsAndShrinks() = chat {
        readBack()
        val read = "Message 34"
        val at = message(read).top
        val before = box().top
        type(lines)
        assertTrue(box().top < before - 50f)
        near(at, message(read).top, "while it grew")
        onNode(hasSetTextAction()).performTextClearance()
        waitForIdle()
        near(at, message(read).top, "while it shrank")
        // And the way back ends over the box.
        onNodeWithContentDescription("Jump to the newest message").performClick()
        waitForIdle()
        assertTrue(message("Message 40").bottom < box().top)
    }

    /** What is drawn between the change and rest: never the last message under the box for more than a frame, nor what is read out of its place. */
    @Test
    fun noFrameShowsWhatIsReadOutOfItsPlace() = chat {
        readBack()
        val at = message("Message 34").top
        mainClock.autoAdvance = false
        onNode(hasSetTextAction()).performTextInput(lines)
        repeat(8) {
            mainClock.advanceTimeByFrame()
            near(at, message("Message 34").top, "frame $it")
        }
        mainClock.autoAdvance = true
    }

    @Test
    fun theKeyboardMovesTheBoxAndTheMessagesTogether() = chat {
        home = 34
        waitForIdle()
        near(end() - 34, box().bottom, "over the home indicator")
        val space = box().top - message("Message 40").bottom
        for (height in listOf(20, 120, 300, 180, 10, 0)) {
            keyboard = height
            waitForIdle()
            near(end() - maxOf(height + 10, 34), box().bottom, "the box over a keyboard of $height")
            near(space, box().top - message("Message 40").bottom, "the last message over a keyboard of $height")
        }
        readBack()
        val apart = box().top - message("Message 34").top
        for (height in listOf(150, 300, 0)) {
            keyboard = height
            waitForIdle()
            near(apart, box().top - message("Message 34").top, "what is read over a keyboard of $height")
        }
    }

    @Test
    fun aMessageJumpedToShowsOverTheBoxAlsoWithTheKeyboardOpen() {
        for (height in listOf(0, 300)) {
            keyboard = height
            chat(jumpTo = "m12") {
                waitUntil(timeoutMillis = 5_000) { has("Take the ferry 12") }
                waitForIdle()
                val shown = message("Take the ferry 12")
                assertTrue(shown.bottom < box().top && shown.top > 60f, "at $shown over ${box()}")
                // A third of what shows is under it.
                assertTrue(shown.bottom < box().top - 60f, "keyboard $height: at $shown over ${box()}")
            }
        }
    }

    @Test
    fun aMatchShowsOverATallBox() = chat(wide = true) {
        type(lines)
        commands.send(AppCommand.FindInChat)
        val field = hasSetTextAction() and hasContentDescription("Find in chat")
        waitUntil(timeoutMillis = 5_000) { onAllNodes(field).fetchSemanticsNodes().isNotEmpty() }
        onNode(field).performTextInput("ferry")
        waitUntil(timeoutMillis = 5_000) { has("Take the ferry 12") }
        waitForIdle()
        assertTrue(message("Take the ferry 12").bottom < box().top - 60f)
    }

    @Test
    fun theFadedPartBesideTheBoxScrollsAndTheBoxDoesNot() = chat(wide = true) {
        fun drag(from: Offset): Float {
            val before = message("Message 38").top
            onRoot().performTouchInput { swipeDownBy(60f, from) }
            waitForIdle()
            return message("Message 38").top - before
        }
        val box = box()
        near(0f, drag(Offset(box.center.x, box.bottom - 12f)), "from the box")
        assertTrue(drag(Offset(box.left - 20f, box.center.y)) > 20f)
    }

    @Test
    fun aPageOpenOverTheChatEndsOverTheBox() {
        pages.open(PageRequest("p1", "Weekly plan", null))
        chat {
            home = 34
            for (height in listOf(0, 300)) {
                keyboard = height
                waitForIdle()
                near(box().top - 6, onNodeWithTag(OPEN_PAGE_TAG).fetchSemanticsNode().boundsInRoot.bottom, "the page's end over a keyboard of $height")
            }
        }
    }

    private val ended = ""","run":{"id":"r1","userId":"u1","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"failed","trigger":"user","createdAt":"2026-12-09T10:00:00.000Z","error":"Your subscription has ended, so your bots are paused. Resubscribe to keep running bots."}"""

    @Test
    fun theLastMessageStopsOverTheCardThatSaysTheBotsArePaused() = chat(extra = ended) {
        waitUntil(timeoutMillis = 5_000) { has("Resubscribe") }
        waitForIdle()
        assertTrue(message("Message 40").bottom < onNodeWithText("Your subscription has ended, so your bots are paused. Resubscribe to keep running bots.").fetchSemanticsNode().boundsInRoot.top)
        assertEquals(1, onAllNodesWithText("Resubscribe").fetchSemanticsNodes().size)
    }
}
