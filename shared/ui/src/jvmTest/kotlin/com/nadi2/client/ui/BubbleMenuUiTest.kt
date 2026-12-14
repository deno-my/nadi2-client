@file:Suppress("DEPRECATION") // The app copies through the text clipboard, which works on every target.

package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.LocalOnCopied
import com.nadi2.client.ui.components.MENU_TAG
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
    fun rightClickOnYourMessageCopiesItAndLeavesItInView() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { UserBubble("Plan *my* week", BubbleColors(Color.Black, Color.White), copyText = "Plan *my* week") }
        onNodeWithText("Plan *my* week").performMouseInput { rightClick() }
        val menu = onNodeWithText("Copy").getUnclippedBoundsInRoot()
        assertTrue(menu.right <= onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot().left)
        copyFromTheMenu("Plan *my* week")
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

    @Test
    fun aPhoneReplyHasItsMoreButtonUnderTheBubble() = runComposeUiTest {
        reply(Nadi2FormFactor.TOUCH)
        onNodeWithContentDescription("Message options").performClick()
        copyFromTheMenu(reply)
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

    @Test
    fun withNoRoomBesideTheReplyTheMenuOpensUnderIt() = runComposeUiTest {
        val long = "A long reply that fills its bubble to the edge. ".repeat(8).trim()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.fillMaxWidth()) { BotBubble(copyText = long) { MarkdownContent(long) } }
            }
        }
        onNodeWithText(long).performMouseInput { rightClick() }
        val bubble = onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot()
        assertTrue(onNodeWithText("Copy").getUnclippedBoundsInRoot().top >= bubble.bottom)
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

    @Test
    fun aPhoneMessageOfYoursHasItsMoreButtonUnderTheBubble() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH) { UserBubble("Plan my week", BubbleColors(Color.Black, Color.White), copyText = "Plan my week") }
        val button = onNodeWithContentDescription("Message options").getUnclippedBoundsInRoot()
        val bubble = onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot()
        assertTrue((button.top + button.bottom) / 2 > bubble.bottom, "button $button, bubble $bubble")
        assertTrue((button.left + button.right) / 2 > (bubble.left + bubble.right) / 2, "button $button, bubble $bubble")
        onNodeWithContentDescription("Message options").performClick()
        copyFromTheMenu("Plan my week")
    }

    /** It adds 22 points under the bubble and no more, yet can be tapped over 44. */
    @Test
    fun aPhoneMoreButtonTakesOneLineAndAFingertipOfTaps() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH) { Column { BotBubble(Modifier.testTag("slot"), copyText = reply) { MarkdownContent(reply) } } }
        val button = onNodeWithContentDescription("Message options")
        button.assertWidthIsEqualTo(44.dp).assertHeightIsEqualTo(44.dp)
        val slot = onNodeWithTag("slot").getUnclippedBoundsInRoot()
        val bubble = onNodeWithTag(BUBBLE_TAG).getUnclippedBoundsInRoot()
        assertEquals(22.dp, slot.height - bubble.height)
        button.performTouchInput { click(bottomCenter - Offset(0f, 2f)) }
        onNodeWithText("Copy").assertExists()
    }

    @Test
    fun aComputerMoreButtonSitsBesideTheFirstLine() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { BotBubble(copyText = message) { MarkdownContent(message) } }
        val button = onNodeWithContentDescription("Message options")
        button.assertWidthIsEqualTo(28.dp).assertHeightIsEqualTo(28.dp)
        val bounds = button.getUnclippedBoundsInRoot()
        val line = onNodeWithText("First line").getUnclippedBoundsInRoot()
        assertEquals((line.top + line.bottom) / 2, (bounds.top + bounds.bottom) / 2)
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
        onNodeWithContentDescription("Message options").performClick()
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
