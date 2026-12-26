@file:Suppress("DEPRECATION") // The app copies through the text clipboard, which works on every target.

package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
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
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.LocalOnCopied
import com.nadi2.client.ui.components.LocalOnQuote
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.components.PointerMenuPosition
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.theme.BubbleColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class BubbleMenuUiTest {
    private val clipboard = object : ClipboardManager {
        var copied: String? = null
        override fun setText(annotatedString: AnnotatedString) { copied = annotatedString.text }
        override fun getText(): AnnotatedString? = copied?.let(::AnnotatedString)
    }
    private var notices = 0

    /** Where the text selection copies to. */
    private val selectionClipboard = object : Clipboard {
        var copied: String? = null
        override val nativeClipboard: NativeClipboard get() = error("not used")
        override suspend fun getClipEntry(): ClipEntry? = null
        override suspend fun setClipEntry(clipEntry: ClipEntry?) {
            copied = (clipEntry?.nativeClipEntry as? Transferable)?.getTransferData(DataFlavor.stringFlavor) as String?
        }
    }

    private fun ComposeUiTest.show(form: Nadi2FormFactor, content: @Composable () -> Unit) = setContent {
        CompositionLocalProvider(LocalClipboardManager provides clipboard, LocalClipboard provides selectionClipboard, LocalOnCopied provides { notices++ }) {
            Nadi2Theme(darkTheme = false, formFactor = form) { Box(Modifier.width(600.dp)) { content() } }
        }
    }

    private val reply = "Here is a **plan**"

    private fun ComposeUiTest.reply(form: Nadi2FormFactor) = show(form) { BotBubble(copyText = reply) { MarkdownContent(reply) } }

    private fun ComposeUiTest.copyFromTheMenu(expected: String) {
        // One menu only: the text selection's own menu must not open as well.
        onAllNodesWithText("Copy").assertCountEquals(1)
        onNodeWithText("Copy").performClick()
        assertEquals(expected, clipboard.copied)
        assertEquals(1, notices)
        onNodeWithText("Copy").assertDoesNotExist()
    }

    @Test
    fun rightClickOnAReplyCopiesItsMarkdown() = runComposeUiTest {
        reply(Nadi2FormFactor.DESKTOP)
        onNodeWithText("Here is a plan").performMouseInput { rightClick() }
        copyFromTheMenu(reply)
    }

    @Test
    fun yourMessageIsCopiedTooAndTheButtonsMenuLeavesItInView() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { UserBubble("Plan *my* week", BubbleColors(Color.Black, Color.White), copyText = "Plan *my* week") }
        onNodeWithText("Plan *my* week").performMouseInput { rightClick() }
        copyFromTheMenu("Plan *my* week")
        onNodeWithContentDescription("Message options").performClick()
        assertTrue(menu().right <= onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot().left)
    }

    @Test
    fun theMoreButtonOpensTheSameMenu() = runComposeUiTest {
        reply(Nadi2FormFactor.DESKTOP)
        onNodeWithContentDescription("Message options").performClick()
        copyFromTheMenu(reply)
    }

    @Test
    fun longPressOpensTheMenuOnAPhone() = runComposeUiTest {
        reply(Nadi2FormFactor.TOUCH)
        onNodeWithText("Here is a plan").performTouchInput { longClick() }
        copyFromTheMenu(reply)
    }

    @Test
    fun longPressOnALinkOpensTheMenuToo() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH) { BotBubble(copyText = "[the whole site](https://example.com)") { MarkdownContent("[the whole site](https://example.com)") } }
        onNodeWithText("the whole site").performTouchInput { longClick() }
        copyFromTheMenu("[the whole site](https://example.com)")
    }

    /** On a phone the message has no button: a long press is the way to its menu. */
    @Test
    fun aPhoneMessageHasNoMoreButton() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH) {
            Column {
                BotBubble(Modifier.testTag("slot"), copyText = reply) { MarkdownContent(reply) }
                UserBubble("Plan my week", BubbleColors(Color.Black, Color.White), copyText = "Plan my week")
            }
        }
        onNodeWithContentDescription("Message options").assertDoesNotExist()
        assertEquals(onAllNodesWithTag(BUBBLE_TAG)[0].getUnclippedBoundsInRoot().height, onNodeWithTag("slot").getUnclippedBoundsInRoot().height)
        onNodeWithText("Plan my week").performTouchInput { longClick() }
        copyFromTheMenu("Plan my week")
    }

    @Test
    fun aWideTableDoesNotWidenTheBubble() = runComposeUiTest {
        val columns = (1..12).joinToString("|", "|", "|") { "A long column $it" }
        val source = "$columns\n${"|---".repeat(12)}|\n$columns"
        show(Nadi2FormFactor.DESKTOP) { BotBubble(copyText = source) { MarkdownContent(source) } }
        val bubble = onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot()
        assertTrue(bubble.width <= 600.dp * 0.85f + 1.dp, "bubble is ${bubble.width}")
        // The last column is there, past the edge, to scroll to.
        assertTrue(onAllNodesWithText("A long column 12")[0].getUnclippedBoundsInRoot().left > bubble.right)
    }

    @Test
    fun aNarrowTableKeepsItsOwnWidth() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { BotBubble { MarkdownContent("| a | b |\n|---|--:|\n| **one** | 2 |") } }
        onNodeWithText("one").assertExists()
        assertTrue(onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot().width < 200.dp)
    }

    @Test
    fun textInABubbleIsSelectedWithTheMouse() = runComposeUiTest {
        val source = "First line\n\nSecond line\n\n| a | b |\n|---|---|\n| one | two |"
        show(Nadi2FormFactor.DESKTOP) { BotBubble(copyText = source) { MarkdownContent(source) } }
        onNodeWithTag(BUBBLE_TAG).performMouseInput {
            moveTo(Offset(15f, 12f))
            press()
            moveTo(Offset(60f, 30f))
            moveTo(Offset(width - 16f, height - 16f))
            release()
        }
        onNodeWithTag(BUBBLE_TAG).performKeyInput { withKeyDown(if (System.getProperty("os.name").startsWith("Mac")) Key.MetaLeft else Key.CtrlLeft) { pressKey(Key.C) } }
        waitForIdle()
        assertEquals("First line\nSecond line\na\nb\none\ntwo", selectionClipboard.copied)
    }

    private val long = "A long reply that fills its bubble to the edge. ".repeat(8).trim()

    /** A message of each side in a window that has no room beside a long one, [from] the top. */
    private fun ComposeUiTest.showLong(atEnd: Boolean, from: Dp = 100.dp) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
            Box(Modifier.fillMaxSize().padding(top = from).then(if (atEnd) Modifier.padding(end = 300.dp) else Modifier.padding(start = 300.dp))) {
                if (atEnd) UserBubble(long, BubbleColors(Color.Black, Color.White), copyText = long) else BotBubble(copyText = long) { MarkdownContent(long) }
            }
        }
    }

    private fun ComposeUiTest.menu() = onNodeWithTag(MENU_TAG).getUnclippedBoundsInRoot()

    private fun ComposeUiTest.openFromTheButton() = onNodeWithContentDescription("Message options").run {
        performClick()
        getUnclippedBoundsInRoot()
    }

    private fun ComposeUiTest.assertInWindow(menu: DpRect) {
        val window = onAllNodes(isRoot())[0].getUnclippedBoundsInRoot()
        assertTrue(menu.left >= 8.dp && menu.top >= 8.dp && menu.right <= window.right - 8.dp && menu.bottom <= window.bottom - 8.dp, "menu $menu in $window")
    }

    /** With no room beside the bubble it used to open under it, far from the button. */
    @Test
    fun theMenuOpensRightUnderItsButtonAlsoInANarrowWindow() {
        for (atEnd in listOf(false, true)) runComposeUiTest {
            showLong(atEnd)
            val button = openFromTheButton()
            val menu = menu()
            assertEquals(button.bottom + 2.dp, menu.top)
            assertTrue(menu.left < button.right && menu.right > button.left, "menu $menu, button $button")
            assertInWindow(menu)
        }
    }

    @Test
    fun nearTheBottomTheMenuOpensAboveItsButton() {
        for (atEnd in listOf(false, true)) runComposeUiTest {
            showLong(atEnd, from = 640.dp)
            val button = openFromTheButton()
            val menu = menu()
            assertEquals(button.top - 2.dp, menu.bottom)
            assertTrue(menu.left < button.right && menu.right > button.left, "menu $menu, button $button")
            assertInWindow(menu)
        }
    }

    @Test
    fun aRightClickOpensTheMenuAtThePointer() = runComposeUiTest {
        showLong(atEnd = false)
        onNodeWithTag(BUBBLE_TAG).performMouseInput { rightClick(Offset(40.dp.toPx(), 30.dp.toPx())) }
        val bubble = onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot()
        assertEquals(bubble.left + 40.dp to bubble.top + 30.dp, menu().let { it.left to it.top })
    }

    @Test
    fun theMenuGoesToTheSideWithRoom() {
        val place = { atEnd: Boolean, clicked: IntOffset?, button: IntRect ->
            PointerMenuPosition(atEnd, clicked, gap = 2, margin = 8).calculatePosition(button, IntSize(400, 300), LayoutDirection.Ltr, IntSize(200, 120))
        }
        val button = IntRect(IntOffset(100, 50), IntSize(28, 28))
        assertEquals(IntOffset(100, 80), place(false, null, button))
        assertEquals(IntOffset(192, 80), place(false, null, button.translate(200, 0)))
        // Your own message is on the button's right.
        assertEquals(IntOffset(128, 80), place(true, null, button.translate(200, 0)))
        assertEquals(IntOffset(8, 80), place(true, null, button))
        assertEquals(IntOffset(100, 78), place(false, null, button.translate(0, 150)))
        // A pointer has the menu at it, on whichever side has room.
        assertEquals(IntOffset(110, 60), place(false, IntOffset(10, 10), button))
        assertEquals(IntOffset(110, 100), place(false, IntOffset(210, 170), button))
        // A window too low for it shows its top.
        assertEquals(8, PointerMenuPosition(false, null, 2, 8).calculatePosition(button, IntSize(400, 100), LayoutDirection.Ltr, IntSize(200, 120)).y)
    }

    private val message = "First line\n\nSecond line"

    private fun ComposeUiTest.doubleClickTheFirstWord() = onNodeWithText("First line").performMouseInput { doubleClick(Offset(8f, centerY)) }

    @Test
    fun rightClickWithTextSelectedCopiesOnlyTheSelection() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { BotBubble(copyText = message) { MarkdownContent(message) } }
        doubleClickTheFirstWord()
        onNodeWithText("First line").performMouseInput { rightClick() }
        copyFromTheMenu("First")
    }

    @Test
    fun theMoreButtonCopiesTheSelectionToo() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { UserBubble(message, BubbleColors(Color.Black, Color.White), copyText = message) }
        onNodeWithText(message).performMouseInput { doubleClick(Offset(8f, 8f)) }
        onNodeWithContentDescription("Message options").performClick()
        copyFromTheMenu("First")
    }

    @Test
    fun aSelectionOverSeveralLinesIsCopiedAsTheKeyboardCopiesIt() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { BotBubble(copyText = "**First** line\n\nSecond line") { MarkdownContent("**First** line\n\nSecond line") } }
        onNodeWithTag(BUBBLE_TAG).performMouseInput {
            moveTo(Offset(15f, 12f))
            press()
            moveTo(Offset(60f, 30f))
            moveTo(Offset(width - 1f, height - 1f))
            release()
        }
        onNodeWithText("Second line").performMouseInput { rightClick() }
        copyFromTheMenu("First line\nSecond line")
    }

    @Test
    fun aClearedSelectionLeavesTheWholeMessageToCopy() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { BotBubble(copyText = message) { MarkdownContent(message) } }
        doubleClickTheFirstWord()
        // Long enough after that the next click does not count as a third one.
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("Second line").performMouseInput { click(centerRight) }
        onNodeWithText("First line").performMouseInput { rightClick() }
        copyFromTheMenu(message)
    }

    private fun ComposeUiTest.showOne(atEnd: Boolean, words: String) = show(Nadi2FormFactor.DESKTOP) {
        CompositionLocalProvider(LocalOnQuote provides {}) {
            if (atEnd) UserBubble(words, BubbleColors(Color.Black, Color.White), copyText = words) else BotBubble(copyText = words) { MarkdownContent(words) }
        }
    }

    /** Level with the last line, as far over the bubble's bottom edge as they once were under its top one. */
    @Test
    fun aComputersButtonsStandAtTheBottomOfALongMessage() {
        for (atEnd in listOf(false, true)) runComposeUiTest {
            showOne(atEnd, long)
            val bubble = onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot()
            assertTrue(bubble.height > 60.dp, "$bubble")
            for (label in listOf("Reply", "Message options")) {
                val button = onNodeWithContentDescription(label).assertWidthIsEqualTo(28.dp).assertHeightIsEqualTo(28.dp).getUnclippedBoundsInRoot()
                assertEquals(7.dp, bubble.bottom - button.bottom, "$label, own $atEnd")
            }
        }
    }

    @Test
    fun besideOneLineTheButtonsStandInTheMiddle() {
        for (atEnd in listOf(false, true)) runComposeUiTest {
            showOne(atEnd, "One line")
            val bubble = onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot()
            val button = onNodeWithContentDescription("Message options").getUnclippedBoundsInRoot()
            assertEquals((bubble.top + bubble.bottom) / 2, (button.top + button.bottom) / 2, "own $atEnd")
            assertTrue(button.top >= bubble.top && button.bottom <= bubble.bottom)
        }
    }

    /** The way from anywhere in a message to its buttons is over the message or the gap beside it. */
    @Test
    fun thePointerReachesTheButtonsWithoutLosingThem() {
        for (atEnd in listOf(false, true)) runComposeUiTest {
            showOne(atEnd, long)
            val bubble = onNodeWithTag(BUBBLE_TAG)
            val at = bubble.getUnclippedBoundsInRoot()
            val more = onNodeWithContentDescription("Message options").getUnclippedBoundsInRoot()
            val end = Offset(((more.left + more.right) / 2 - at.left).value, ((more.top + more.bottom) / 2 - at.top).value)
            for (start in listOf(Offset(at.width.value / 2, 4f), Offset(if (atEnd) 2f else at.width.value - 2f, 4f))) for (step in 0..20) {
                bubble.performMouseInput { moveTo((start + (end - start) * (step / 20f)) * density) }
                waitForIdle()
                assertTrue(buttonsShow(), "own $atEnd, step $step from $start")
            }
        }
    }

    /** Told by the pixels of the "...", as hidden buttons are there too, for the keyboard. */
    private fun ComposeUiTest.buttonsShow(): Boolean {
        val pixels = onNodeWithContentDescription("Message options").captureToImage().toPixelMap()
        val corner = pixels[0, 0]
        return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] != corner } }
    }

    @Test
    fun theButtonsAreHiddenWithoutThePointer() = runComposeUiTest {
        showOne(atEnd = false, long)
        assertTrue(!buttonsShow())
    }

    /** Reply is on the left of the menu's button on both sides, as large, and shows with it. */
    @Test
    fun replyStandsBesideTheMoreButton() {
        for (atEnd in listOf(false, true)) runComposeUiTest {
            var replies = 0
            show(Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalOnQuote provides { assertEquals(emptyList(), it); replies++ }) {
                    if (atEnd) UserBubble(message, BubbleColors(Color.Black, Color.White), copyText = message) else BotBubble(copyText = message) { MarkdownContent(message) }
                }
            }
            val reply = onNodeWithContentDescription("Reply").assertWidthIsEqualTo(28.dp).assertHeightIsEqualTo(28.dp).getUnclippedBoundsInRoot()
            val more = onNodeWithContentDescription("Message options").getUnclippedBoundsInRoot()
            assertEquals(more.left to more.top, reply.right to reply.top)
            val bubble = onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot()
            assertEquals(6.dp, if (atEnd) bubble.left - more.right else reply.left - bubble.right)
            onNodeWithContentDescription("Reply").performClick()
            assertEquals(1, replies)
        }
    }

    @Test
    fun withoutAReplyTheMoreButtonStandsAlone() = runComposeUiTest {
        reply(Nadi2FormFactor.DESKTOP)
        onNodeWithContentDescription("Reply").assertDoesNotExist()
    }

    /** As a macOS context menu: one 24-point row with 5 points around it, the icon before the word. */
    @Test
    fun aComputerMenuIsCompact() = runComposeUiTest {
        reply(Nadi2FormFactor.DESKTOP)
        onNodeWithText("Here is a plan").performMouseInput { rightClick() }
        onNodeWithTag(MENU_TAG).assertWidthIsEqualTo(120.dp).assertHeightIsEqualTo(34.dp)
        onNodeWithText("Copy").assertHeightIsEqualTo(24.dp)
        val row = onNodeWithText("Copy").getUnclippedBoundsInRoot()
        val word = onNodeWithText("Copy", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(26.dp, word.left - row.left, "6 of padding, a 14-point icon, 6 to the word")
    }

    /** As the iOS system menu: 44-point rows with nothing above or below them, the icon after the word. */
    @Test
    fun aPhoneMenuHasTouchRows() = runComposeUiTest {
        reply(Nadi2FormFactor.TOUCH)
        onNodeWithText("Here is a plan").performTouchInput { longClick() }
        onNodeWithTag(MENU_TAG).assertWidthIsEqualTo(180.dp).assertHeightIsEqualTo(88.dp)
        onNodeWithText("Copy").assertHeightIsEqualTo(44.dp)
        val row = onNodeWithText("Copy").getUnclippedBoundsInRoot()
        val word = onNodeWithText("Copy", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(16.dp, word.left - row.left)
    }

    @Test
    fun withNoRoomUnderTheMessageThePhoneMenuOpensAboveIt() = runComposeUiTest {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) { BotBubble(copyText = reply) { MarkdownContent(reply) } }
            }
        }
        onNodeWithText("Here is a plan").performTouchInput { longClick() }
        val menu = onNodeWithTag(MENU_TAG).getUnclippedBoundsInRoot()
        val bubble = onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot()
        assertTrue(menu.bottom <= bubble.top, "menu $menu, bubble $bubble")
    }

    @Test
    fun escapeClosesTheMenu() = runComposeUiTest {
        reply(Nadi2FormFactor.DESKTOP)
        onNodeWithText("Here is a plan").performMouseInput { rightClick() }
        onNodeWithTag(MENU_TAG).performKeyInput { pressKey(Key.Escape) }
        onNodeWithTag(MENU_TAG).assertDoesNotExist()
        assertEquals(null, clipboard.copied)
    }

    @Test
    fun theArrowKeysReachCopy() = runComposeUiTest {
        reply(Nadi2FormFactor.DESKTOP)
        onNodeWithText("Here is a plan").performMouseInput { rightClick() }
        onNodeWithTag(MENU_TAG).performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.Enter)
        }
        waitForIdle()
        assertEquals(reply, clipboard.copied)
    }
}
