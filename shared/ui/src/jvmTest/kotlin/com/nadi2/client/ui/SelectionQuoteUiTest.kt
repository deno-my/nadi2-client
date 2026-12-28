package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.tripleClick
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.LocalOnQuote
import com.nadi2.client.ui.components.SELECTION_QUOTE_TAG
import com.nadi2.client.ui.components.SelectedLines
import com.nadi2.client.ui.components.SelectionQuotePosition
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.quotes.passagesOf
import com.nadi2.client.ui.theme.BubbleColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** The Quote button beside text selected with the mouse. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class SelectionQuoteUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val quoted = mutableListOf<List<AnnotatedString>>()
    private val clipboard = object : Clipboard {
        var copied: String? = null
        override val nativeClipboard: NativeClipboard get() = error("not used")
        override suspend fun getClipEntry(): ClipEntry? = null
        override suspend fun setClipEntry(clipEntry: ClipEntry?) {
            copied = (clipEntry?.nativeClipEntry as? Transferable)?.getTransferData(DataFlavor.stringFlavor) as String?
        }
    }

    @AfterTest
    fun stop() = scope.cancel()

    private fun ComposeUiTest.bubble(source: String, top: Dp = 100.dp, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, quotes: Boolean = true, width: Dp = 600.dp) = setContent {
        CompositionLocalProvider(LocalClipboard provides clipboard, LocalOnQuote provides if (quotes) ({ quoted += it }) else null) {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                Box(Modifier.width(width).padding(top = top)) { BotBubble(copyText = source) { MarkdownContent(source) } }
            }
        }
    }

    private fun ComposeUiTest.popup() = onNodeWithTag(SELECTION_QUOTE_TAG)

    private fun ComposeUiTest.message() = onNodeWithTag(BUBBLE_TAG)

    private fun passages(source: String) = quoted.flatMap { passagesOf(it) { markdownServerTexts(source) } }

    /** Drags over the bubble between two places in points, and lets go. */
    private fun SemanticsNodeInteraction.select(from: Pair<Int, Int>, to: Pair<Int, Int>) = performMouseInput {
        fun at(p: Pair<Int, Int>) = Offset(p.first.dp.toPx(), p.second.dp.toPx())
        moveTo(at(from))
        press()
        for (i in 1..5) moveTo(at(from) + (at(to) - at(from)) * (i / 5f))
        release()
    }

    @Test
    fun theButtonComesWhenTheMouseLetsGoAndQuotesOnlyTheSelectedWords() = runComposeUiTest {
        val source = "Take the early ferry"
        bubble(source)
        message().performMouseInput {
            moveTo(Offset(15.dp.toPx(), 20.dp.toPx()))
            press()
            moveTo(Offset(40.dp.toPx(), 20.dp.toPx()))
            moveTo(Offset(width - 15.dp.toPx(), 20.dp.toPx()))
        }
        waitForIdle()
        popup().assertDoesNotExist()
        message().performMouseInput { release() }
        val button = popup().getUnclippedBoundsInRoot()
        val line = onNodeWithText(source).getUnclippedBoundsInRoot()
        assertTrue(button.bottom <= line.top && button.bottom >= line.top - 12.dp, "button $button, line $line")

        popup().performClick()
        assertEquals(listOf(source), passages(source))
        waitForIdle()
        popup().assertDoesNotExist()
        // The selection is gone too: a right-click now copies the whole message.
        assertEquals(1, quoted.size)
    }

    @Test
    fun aDoubleClickQuotesTheWordItIsOnAndATripleClickTheParagraph() = runComposeUiTest {
        val source = "the ferry and the island and the town"
        bubble(source)
        val text = onNodeWithText(source)
        val at = text.getUnclippedBoundsInRoot()
        // Over the word clicked, although it is in the text three times.
        text.performMouseInput { doubleClick(Offset(width - 45.dp.toPx(), centerY)) }
        val last = popup().getUnclippedBoundsInRoot().let { (it.left + it.right) / 2 }
        assertTrue(last > at.left + (at.right - at.left) * 0.7f, "button at $last, text $at")
        mainClock.advanceTimeBy(1_000)
        text.performMouseInput { doubleClick(Offset(8.dp.toPx(), centerY)) }
        val first = popup().getUnclippedBoundsInRoot().let { (it.left + it.right) / 2 }
        assertTrue(first < at.left + 50.dp, "button at $first, text $at")
        popup().performClick()
        assertEquals(listOf("the"), passages(source))

        quoted.clear()
        mainClock.advanceTimeBy(1_000)
        text.performMouseInput { tripleClick(center) }
        popup().performClick()
        assertEquals(listOf(source), passages(source))
    }

    @Test
    fun aSelectionOverListItemsAndFormattedTextIsQuotedAsBefore() = runComposeUiTest {
        val source = "Bring **these** things:\n\n- a `hat` for the sun\n- *two* bottles\n- shoes"
        bubble(source)
        val size = message().getUnclippedBoundsInRoot()
        message().select(15 to 20, (size.right - size.left).value.toInt() - 2 to (size.bottom - size.top).value.toInt() - 2)
        popup().performClick()
        assertEquals(listOf("Bring these things:\na hat for the sun\ntwo bottles\nshoes"), passages(source))
    }

    @Test
    fun theButtonIsWhereTheSelectionStartsAlsoWhenItIsDraggedUpwards() = runComposeUiTest {
        bubble("First line\n\nSecond line\n\nThird line")
        message().select(70 to 80, 20 to 48)
        val second = onNodeWithText("Second line").getUnclippedBoundsInRoot()
        val button = popup().getUnclippedBoundsInRoot()
        assertTrue(button.bottom <= second.top && button.bottom >= second.top - 12.dp, "button $button, line $second")
    }

    @Test
    fun withNoRoomAboveItIsUnderTheSelection() = runComposeUiTest {
        bubble("Take the early ferry", top = 0.dp)
        onNodeWithText("Take the early ferry").performMouseInput { doubleClick(Offset(8f, centerY)) }
        val button = popup().getUnclippedBoundsInRoot()
        assertTrue(button.top >= onNodeWithText("Take the early ferry").getUnclippedBoundsInRoot().bottom, "$button")
        assertTrue(button.left >= 8.dp, "$button")
    }

    @Test
    fun itStaysInsideTheWindowAndTheMessages() {
        val word = Rect(390f, 200f, 398f, 222f)
        fun place(line: Rect, last: Rect = line, area: Rect? = null) =
            SelectionQuotePosition(SelectedLines(line, last), area, gap = 6, margin = 8).calculatePosition(IntRect.Zero, IntSize(400, 600), LayoutDirection.Ltr, IntSize(80, 34))
        assertEquals(312 to 160, place(word).let { it.x to it.y })
        assertEquals(8, place(word.translate(-390f, 0f)).x)
        // Under a header that ends at 180 there is no room above.
        assertEquals(228, place(word, area = Rect(0f, 180f, 400f, 500f)).y)
        // A selection taller than what shows.
        assertEquals(466, place(word.translate(0f, -190f), word.translate(0f, 390f), Rect(0f, 40f, 400f, 500f)).y)
    }

    @Test
    fun copyStillCopiesTheSelectionWhileTheButtonShows() = runComposeUiTest {
        bubble("Take the early ferry")
        onNodeWithText("Take the early ferry").performMouseInput { doubleClick(Offset(8f, centerY)) }
        popup().assertExists()
        message().performKeyInput { withKeyDown(if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft) { pressKey(Key.C) } }
        waitForIdle()
        assertEquals("Take", clipboard.copied)
        popup().assertExists()
    }

    @Test
    fun escapeAClickElsewhereAndTheMenuTakeItAway() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalOnQuote provides { quoted += it }) {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    Column(Modifier.width(600.dp).padding(top = 100.dp)) {
                        BotBubble(copyText = "Take the early ferry") { MarkdownContent("Take the early ferry") }
                        UserBubble("Which one?", BubbleColors(Color.Black, Color.White), copyText = "Which one?")
                    }
                }
            }
        }
        val text = onNodeWithText("Take the early ferry")
        val leave = listOf<ComposeUiTest.() -> Unit>(
            { onAllNodes(hasTestTag(BUBBLE_TAG))[0].performKeyInput { pressKey(Key.Escape) } },
            { onAllNodes(isRoot())[0].performMouseInput { click(Offset(590.dp.toPx(), 30.dp.toPx())) } },
            { onNodeWithText("Which one?").performMouseInput { click() } },
            { text.performMouseInput { click(centerRight - Offset(3f, 0f)) } },
            { text.performMouseInput { rightClick() } },
        )
        for ((i, act) in leave.withIndex()) {
            mainClock.advanceTimeBy(1_000)
            text.performMouseInput { doubleClick(Offset(8f, centerY)) }
            popup().assertExists()
            mainClock.advanceTimeBy(1_000)
            act()
            waitForIdle()
            assertTrue(onAllNodes(hasTestTag(SELECTION_QUOTE_TAG)).fetchSemanticsNodes().isEmpty(), "way $i")
        }
        assertEquals(0, quoted.size)
    }

    @Test
    fun nothingShowsWhereTheMessageOrItsTextCannotBeQuoted() {
        runComposeUiTest {
            bubble("Take the early ferry", quotes = false)
            onNodeWithText("Take the early ferry").performMouseInput { doubleClick(Offset(8f, centerY)) }
            popup().assertDoesNotExist()
        }
        // The server cannot find a notice's words.
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalOnQuote provides { quoted += it }) {
                    Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { Box(Modifier.width(600.dp).padding(top = 100.dp)) { BotParts(listOf(MessagePart.Notice("Stopped by you"))) } }
                }
            }
            onNodeWithText("Stopped by you").performMouseInput { doubleClick(Offset(8f, centerY)) }
            popup().assertDoesNotExist()
        }
    }

    @Test
    fun aPhoneHasNoSuchButton() = runComposeUiTest {
        bubble("Take the early ferry", form = Nadi2FormFactor.TOUCH)
        onNodeWithText("Take the early ferry").performTouchInput { longClick() }
        popup().assertDoesNotExist()
        onNodeWithText("Quote").assertExists()
    }

    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    private fun ComposeUiTest.chat() {
        val store = FakeChat((1..40).map { FakeChat.message("j$it", it, if (it % 2 == 0) "bot" else "user", "Line number $it") }).store(scope).also { it.start() }
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { ChatScreen(store, row.header(), wide = true, onBack = {}) } }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Line number 40").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun inAChatItFollowsTheTextAndGoesWithItOutOfSight() = runComposeUiTest {
        chat()
        val text = onNodeWithText("Line number 36")
        text.performMouseInput { doubleClick(Offset(8f, centerY)) }
        fun apart() = (text.getUnclippedBoundsInRoot().top - popup().getUnclippedBoundsInRoot().bottom).value
        val before = apart()
        val top = text.getUnclippedBoundsInRoot().top
        val list = onNode(hasScrollToIndexAction())
        list.performMouseInput { scroll(-6f, ScrollWheel.Vertical) }
        waitForIdle()
        assertTrue(text.getUnclippedBoundsInRoot().top > top, "the chat scrolled")
        assertTrue(abs(before - apart()) < 1f, "$before, then ${apart()}")

        // Behind the message box it cannot be seen, although it is still in the list.
        list.performMouseInput { repeat(8) { scroll(-10f, ScrollWheel.Vertical) } }
        waitForIdle()
        popup().assertDoesNotExist()
        list.performMouseInput { repeat(12) { scroll(10f, ScrollWheel.Vertical) } }
        waitForIdle()
        popup().assertExists()
    }

    @Test
    fun inAChatAPressQuotesAndGoesToTheMessageBox() = runComposeUiTest {
        chat()
        onNodeWithText("Line number 36").performMouseInput { doubleClick(Offset(8f, centerY)) }
        onNode(hasText("Quote") and hasAnyAncestor(isRoot())).performClick()
        onNodeWithContentDescription("Quote: Line").assertExists()
        onNode(hasSetTextAction()).assertIsFocused()
        popup().assertDoesNotExist()
    }
}
