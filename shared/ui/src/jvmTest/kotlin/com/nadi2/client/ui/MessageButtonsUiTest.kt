package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.components.BUTTONS_TIME_TAG
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.components.REACTIONS_TAG
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.JsonPrimitive

/**
 * Where a message's buttons and its time stand in an open chat on a computer: at the bottom of its bubble.
 * NADI2_BUTTON_SHOTS=<folder> also writes a picture of each case there, at 2x.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class MessageButtonsUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Trip planner", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    @AfterTest
    fun stop() = scope.cancel()

    private var seq = 0

    /** A time of day where the test runs. The messages are from after ten: beside "2:14 am" the buttons of a narrow chat have room, beside "10:14 am" they do not. */
    private fun at(hour: Int, minute: Int) = LocalDateTime(2026, 12, 9, hour, minute).toInstant(TimeZone.currentSystemDefault())

    private fun message(role: String, vararg blocks: String, replyTo: String? = null): String {
        val id = "m${++seq}"
        val answers = replyTo?.let { "\"replyToMessageId\":\"$it\"," } ?: ""
        return """{"id":"$id","threadId":"t","seq":$seq,"role":"$role","blocks":[${blocks.joinToString(",")}],$answers"createdAt":"${at(10, 10 + seq)}"}"""
    }

    private fun text(value: String) = """{"kind":"text","text":${JsonPrimitive(value)}}"""

    private val plan = """
        Here is a plan for three days in Penang, with the walking kept short.

        **Day 1, George Town.** Arrive on the 10:15 ferry and leave the bags at the hotel. Lunch is at the Chulia Street stalls, then the clan houses while it is hot outside. The street art is best after 17:00, when the light is low and the tour groups have left.

        **Day 2, the hill.** Take the first train up at 06:30, before the queue. Breakfast at the top, then the Habitat walk, which takes about two hours. The afternoon is free, with a pool at the hotel if anyone is tired.

        **Day 3, the coast.** A car to Batu Ferringhi costs about RM 35. The spice garden opens at 09:00 and is ten minutes further on. Be back at the jetty by 16:30 for the ferry home.

        - Rain is likely after 15:00 on two of the days, so the indoor places are in the afternoons.
        - The hotel holds the room until Friday without a deposit.

        Shall I book the hotel and the first ferry?
    """.trimIndent()

    private val mine = "Keep the second day light, as my parents are coming along. They like gardens and a slow lunch, and they would rather not take more than one bus in a day."

    private val low = "The first ferry leaves at 06:20."

    /** One line, and too wide for a time beside its buttons in a chat 390 wide. */
    private val wideLine = "The last ferry is at 21:40 today."

    private val atWork = ""","activeRuns":[{"id":"r1","userId":"u1","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"running","trigger":"user","createdAt":"${at(18, 5)}"}]"""

    /** With these the menu is too high for the room under the newest message. */
    private val menuRows = object : ChatFeature {
        @Composable
        override fun messageActions(chat: ChatPlace, message: ChatMessage) = listOf(PlaceAction("Read aloud", Nadi2Icons.Volume) {}, PlaceAction("Make a page", Nadi2Icons.TextSelect) {}, PlaceAction("Leave out", Nadi2Icons.X) {})
    }

    /** Times are written with "am", whatever the computer that runs the tests is set to: they are part of the widths. */
    private fun chat(messages: List<String>, width: Int = 1000, height: Int = 760, dark: Boolean = true, extra: String = "", test: SkikoComposeUiTest.() -> Unit) = withSystemDates("en-MY") {
        runSkikoComposeUiTest(Size(width * 2f, height * 2f), Density(2f)) {
            val server = FakeChat(messages, extra)
            val store = server.store(scope).also { it.start() }
            val pins = server.pinsStore()
            val place = ChatPlace(row, store, listOf(menuRows))
            setContent {
                Nadi2Theme(darkTheme = dark, formFactor = Nadi2FormFactor.DESKTOP) {
                    FixedDates {
                        CompositionLocalProvider(LocalChatPlace provides place) {
                            Box(Modifier.fillMaxSize()) { ChatScreen(store, row.header(), wide = true, onBack = {}, canReact = true, pins = pins) }
                        }
                    }
                }
            }
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag(BUBBLE_TAG).fetchSemanticsNodes().isNotEmpty() && !store.state.value.loading }
            waitForIdle()
            test()
        }
    }

    private fun SkikoComposeUiTest.shoot(name: String) {
        val folder = System.getenv("NADI2_BUTTON_SHOTS")?.takeIf { it.isNotBlank() } ?: return
        File(folder).mkdirs()
        ImageIO.write(captureToImage().toAwtImage(), "png", File(folder, "$name.png"))
    }

    /** In points, also what is outside the window. */
    private fun SkikoComposeUiTest.box(node: SemanticsNode): DpRect = with(density) {
        DpRect(node.positionInRoot.x.toDp(), node.positionInRoot.y.toDp(), (node.positionInRoot.x + node.size.width).toDp(), (node.positionInRoot.y + node.size.height).toDp())
    }

    private fun SkikoComposeUiTest.bubbles() = onAllNodesWithTag(BUBBLE_TAG).fetchSemanticsNodes().map { box(it) }.sortedBy { it.top }

    private fun SkikoComposeUiTest.buttons(label: String) = onAllNodesWithContentDescription(label).fetchSemanticsNodes().map { box(it) }

    private class Shown(val bubble: DpRect, val reply: DpRect, val more: DpRect, val time: DpRect)

    /** Puts the pointer over the bubble that holds [words], and finds what shows beside it. */
    private fun SkikoComposeUiTest.hover(words: String): Shown {
        val at = box(onNodeWithText(words, substring = true).fetchSemanticsNode())
        onNodeWithText(words, substring = true).performMouseInput { moveTo(Offset(20f, 20f)) }
        waitForIdle()
        val bubble = bubbles().single { it.top <= at.top && it.bottom >= at.bottom }
        fun beside(label: String) = buttons(label).filter { it.bottom > bubble.top && it.top < bubble.bottom }.also { check(it.size == 1) { "$label: $it beside $bubble of ${bubbles()}" } }.single()
        return Shown(bubble, beside("Reply"), beside("Message options"), box(onNodeWithTag(BUTTONS_TIME_TAG).fetchSemanticsNode()))
    }

    private fun SkikoComposeUiTest.press(button: DpRect) {
        val at = with(density) { Offset(((button.left + button.right) / 2).toPx(), ((button.top + button.bottom) / 2).toPx()) }
        onAllNodes(isRoot())[0].performMouseInput { click(at) }
        waitForIdle()
    }

    private infix fun DpRect.over(other: DpRect) = left < other.right && other.left < right && top < other.bottom && other.top < bottom

    private fun near(expected: Dp, actual: Dp, what: String) = assertTrue(abs((expected - actual).value) <= 0.51f, "$what: expected $expected, got $actual")

    @Test
    fun aLongMessageHasItsButtonsAndItsTimeAtItsBottom() {
        for (dark in listOf(true, false)) chat(listOf(message("user", text(mine)), message("bot", text(plan)), message("user", text("Yes, please book both."))), dark = dark) {
            val before = bubbles()
            for (words in listOf("Here is a plan", "Keep the second day")) {
                val shown = hover(words)
                shoot("${if (dark) "1-long" else "7-long-light"}-${if (words.startsWith("Here")) "bot" else "own"}")
                near(shown.bubble.bottom - 7.dp, shown.more.bottom, words)
                near(shown.reply.bottom, shown.more.bottom, words)
                near((shown.more.top + shown.more.bottom) / 2, (shown.time.top + shown.time.bottom) / 2, "the time of $words")
                assertEquals(before, bubbles())
            }
        }
    }

    @Test
    fun besideOneLineNothingSticksOut() {
        val messages = listOf(message("bot", text(low)), message("user", text("Book it.")))
        for ((i, words) in listOf(low, "Book it.").withIndex()) chat(messages, height = 340) {
            val shown = hover(words)
            for (part in listOf(shown.reply, shown.more, shown.time)) assertTrue(part.top >= shown.bubble.top && part.bottom <= shown.bubble.bottom, "$words: $part beside ${shown.bubble}")
            near((shown.bubble.top + shown.bubble.bottom) / 2, (shown.more.top + shown.more.bottom) / 2, words)
            shoot("2-short-after-$i")
        }
    }

    /** Over the buttons, beside the bubble: nothing that follows the message is there. */
    @Test
    fun inANarrowChatTheTimeIsOverTheButtonsAndOnNothingElse() {
        val messages = listOf(
            message("user", text(mine)), message("bot", text(wideLine)), message("bot", text(wideLine.replace("last", "next"))),
            message("user", text("Then we take the next one, please.")), message("bot", text(mine.replace("my parents", "your parents").replace("Keep", "I will keep"))),
        )
        for ((i, words) in listOf("I will keep", "The next ferry", "The last ferry", "Then we take", "Keep the second").withIndex()) chat(messages, width = 390, height = 640, extra = atWork) {
            val before = bubbles()
            val shown = hover(words)
            assertEquals(before, bubbles())
            assertTrue(shown.time.bottom <= shown.more.top + 0.5.dp, "$words: ${shown.time} over ${shown.more}")
            assertTrue(shown.more.bottom <= shown.bubble.bottom, "$words: ${shown.more} beside ${shown.bubble}")
            assertTrue(shown.time.top >= shown.bubble.top - 4.5.dp, "$words: ${shown.time} beside ${shown.bubble}")
            assertTrue(shown.time.left >= 0.dp && shown.time.right <= 390.dp, "$words: ${shown.time}")
            for (other in bubbles()) for (part in listOf(shown.time, shown.reply, shown.more)) assertTrue(!(part over other), "$words: $part over $other")
            shoot("3-narrow-after-$i")
        }
    }

    @Test
    fun theNewestMessagesButtonsAreOverTheWorkingRowAndTheComposerAndCanBePressed() {
        for (width in listOf(1000, 390)) chat(listOf(message("user", text(mine)), message("bot", text(plan))), width = width, height = 560, extra = atWork) {
            val shown = hover("Shall I book")
            val composer = box(onNodeWithTag(MESSAGE_BOX_TAG).fetchSemanticsNode())
            val working = box(onAllNodesWithText("Thinking", substring = true).fetchSemanticsNodes().single())
            for (part in listOf(shown.reply, shown.more, shown.time)) assertTrue(part.bottom <= working.top && part.bottom <= composer.top, "$width: $part, working $working, composer $composer")
            if (width == 1000) shoot("4-newest-after")
            press(shown.more)
            waitForIdle()
            val menu = box(onNodeWithTag(MENU_TAG).fetchSemanticsNode())
            near(shown.more.top - 2.dp, menu.bottom, "the menu is over its button")
            assertTrue(menu.top >= 8.dp && menu.bottom <= composer.top, "$menu")
            if (width == 1000) shoot("6-menu-after")
        }
    }

    @Test
    fun aPressOnReplyAtTheBottomAnswersTheMessage() = chat(listOf(message("user", text(mine)), message("bot", text(plan)))) {
        val shown = hover("Shall I book")
        press(shown.reply)
        waitForIdle()
        assertTrue(onAllNodesWithText("Here is a plan", substring = true).fetchSemanticsNodes().size > 1, "the answered message is over the box")
    }

    /** What comes with a message, over its bubble or under it, is no part of the bubble: the buttons stay beside its words. */
    @Test
    fun whatStandsUnderTheBubbleKeepsClearOfTheButtons() {
        val file = """{"kind":"file","artifactId":"a1","name":"penang-budget.xlsx","mimeType":"application/vnd.ms-excel","size":24000}"""
        val picture = """{"kind":"image","artifactId":"a2","name":"jetty.png","mimeType":"image/png"}"""
        val page = """{"kind":"page","pageId":"p1","title":"Three days in Penang","version":1}"""
        val chart = """{"kind":"chart","name":"Visitors","spec":{"title":"Visitors to George Town","marks":[{"type":"barY","options":{"x":"m","y":"n"}}]},"data":[{"m":"Jan","n":42},{"m":"Feb","n":55}]}"""
        val steps = """{"kind":"steps","steps":[{"label":"Shell","count":1}]}"""
        for (width in listOf(1000, 390)) for ((name, block) in listOf("file" to file, "picture" to picture, "page" to page, "chart" to chart)) {
            seq = 0
            chat(listOf(message("bot", steps, text(wideLine), block), message("user", text("Thanks")), message("user", text("❤️"), replyTo = "m1")), width = width, height = 900) {
                val shown = hover("The last ferry")
                val under = onAllNodesWithTag(REACTIONS_TAG).fetchSemanticsNodes().map { box(it) }
                assertEquals(1, under.size, "$name, $width")
                assertTrue(under.single().top - shown.bubble.bottom > 20.dp, "$name, $width: something is between the bubble and its reactions")
                val tools = box(onNodeWithText("1 step", substring = true).fetchSemanticsNode())
                for (part in listOf(shown.reply, shown.more, shown.time)) {
                    assertTrue(part.bottom <= shown.bubble.bottom, "$name, $width: $part beside ${shown.bubble}")
                    assertTrue(part.top >= tools.bottom, "$name, $width: $part under $tools")
                }
            }
        }
    }

    @Test
    fun reactionsAreUnderTheBubbleAndItsButtons() {
        val messages = listOf(
            message("user", text(mine)), message("bot", text("Then the second day is the spice garden, a long lunch by the sea and one short bus ride back. The garden has seats in the shade, and a cart for whoever would rather not walk.")),
            message("user", text("❤️"), replyTo = "m2"), message("user", text("🎉"), replyTo = "m2"), message("user", text("👍"), replyTo = "m1"), message("bot", text(low)),
        )
        for ((i, words) in listOf("Then the second", "Keep the second").withIndex()) chat(messages, height = 460) {
            val shown = hover(words)
            for (chips in onAllNodesWithTag(REACTIONS_TAG).fetchSemanticsNodes().map { box(it) }) for (part in listOf(shown.reply, shown.more, shown.time)) assertTrue(!(part over chips), "$words: $part over $chips")
            shoot("5-reactions-after-$i")
        }
    }
}
