package com.nadi2.client.ui

import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuComponent
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSeparator
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Selecting text in a message on a phone, with the menu beside the selection. */
@OptIn(ExperimentalTestApi::class, ExperimentalFoundationApi::class)
class TextSelectingUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** A computer still has Compose's older text menus; phones have the ones the app adds to. */
    @BeforeTest
    fun asOnAPhone() {
        ComposeFoundationFlags.isNewContextMenuEnabled = true
    }

    @AfterTest
    fun stop() {
        ComposeFoundationFlags.isNewContextMenuEnabled = false
        scope.cancel()
    }

    private val clipboard = object : ClipboardManager {
        var copied: String? = null
        override fun setText(annotatedString: AnnotatedString) { copied = annotatedString.text }
        override fun getText(): AnnotatedString? = null
    }

    /** Stands in for the system's menu beside selected text. */
    private val system = object : TextContextMenuProvider {
        var shown: TextContextMenuDataProvider? = null

        override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
            shown = dataProvider
            try {
                awaitCancellation()
            } finally {
                shown = null
            }
        }
    }

    /** Without the lines that part them. */
    private fun items(): List<TextContextMenuComponent> = system.shown?.data()?.components.orEmpty().filter { it !is TextContextMenuSeparator }

    /** Compose keeps the item's class to itself. */
    private fun TextContextMenuComponent.read(name: String): Any? = javaClass.methods.first { it.name.startsWith(name) }.invoke(this)
    private fun labels() = items().map { it.read("getLabel") }

    private fun ComposeUiTest.press(label: String) {
        waitUntil(timeoutMillis = 5_000) { label in labels() }
        runOnIdle {
            @Suppress("UNCHECKED_CAST")
            (items().single { it.read("getLabel") == label }.read("getOnClick") as (TextContextMenuSession) -> Unit)(object : TextContextMenuSession { override fun close() = Unit })
        }
        waitForIdle()
    }

    private val selecting = SemanticsMatcher("its text is being selected") { node ->
        node.config.getOrNull(SemanticsActions.CustomActions).orEmpty().any { it.label == "Stop selecting text" }
    }

    private fun ComposeUiTest.selects(): Boolean = onAllNodes(selecting).fetchSemanticsNodes().isNotEmpty()

    private val list = """{"id":"m2","threadId":"t","seq":2,"role":"bot","botId":"${FakeChat.BOT}","blocks":[{"kind":"text","text":"Please try:\n1. Take the **early** ferry\n2. Run `npm test` twice"},{"kind":"text","text":"And one more thing"}],"createdAt":"2026-12-09T10:02:00.000Z"}"""
    private val trip = listOf(
        FakeChat.message("m1", 1, "user", "Plan a day in Penang"),
        FakeChat.message("m2", 2, "bot", "Take the **early** ferry", "\"botId\":\"${FakeChat.BOT}\","),
    )

    private fun ComposeUiTest.show(chat: FakeChat) {
        val store = chat.store(scope).also { it.start() }
        val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
        phone { ChatScreen(store, row.header(), wide = false, onBack = {}) }
    }

    private fun ComposeUiTest.phone(content: @Composable () -> Unit) = setContent {
        CompositionLocalProvider(LocalClipboardManager provides clipboard, LocalTextContextMenuToolbarProvider provides system) {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) { Box { content() } }
        }
    }

    private fun ComposeUiTest.selectTextOf(text: String) {
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(text).performTouchInput { longClick() }
        onNodeWithText("Select text").performClick()
        waitUntil(timeoutMillis = 5_000) { labels().isNotEmpty() }
    }

    /** A long press opens the message's menu, and a swipe to the right answers it. */
    private fun ComposeUiTest.worksAsBefore(text: String) {
        assertFalse(selects())
        assertEquals(emptyList(), labels())
        onNodeWithText(text).performTouchInput { longClick() }
        onNodeWithTag(MENU_TAG).assertExists()
        onNodeWithText("Copy").performClick()
        onNodeWithText(text).performTouchInput { swipeRight(startX = centerX, endX = centerX + 300f) }
        waitForIdle()
        onNodeWithContentDescription("Remove quote").assertExists()
    }

    @Test
    fun theMenuBesideTheTextReadsQuoteCopySelectAll() = runComposeUiTest {
        show(FakeChat(trip))
        selectTextOf("Take the early ferry")
        assertEquals(listOf<Any?>("Quote", "Copy", "Select All"), labels())
        // No row of buttons under the message.
        for (label in listOf("Quote", "Copy", "Done")) onNodeWithText(label).assertDoesNotExist()
    }

    @Test
    fun quoteTakesTheWordsSelectedAtThePressAndEndsSelecting() = runComposeUiTest {
        show(FakeChat(trip))
        selectTextOf("Take the early ferry")
        // A long press selects the word under it in place of the whole message.
        onNodeWithText("Take the early ferry").performTouchInput { longClick(center) }
        assertTrue(selects())
        press("Quote")
        onNodeWithContentDescription("Quote: early").assertExists()
        assertFalse(selects())
    }

    @Test
    fun aQuoteOverAListLeavesOutItsNumbersAndEachPartIsAPassageOfItsOwn() = runComposeUiTest {
        val chat = FakeChat(trip.take(1) + list)
        show(chat)
        selectTextOf("Please try:")
        press("Quote")
        onNodeWithContentDescription("Send").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.sent.size == 1 }
        assertEquals(
            listOf("Please try:\nTake the early ferry\nRun npm test twice", "And one more thing"),
            chat.sent[0].getValue("replyQuotes").jsonArray.map { it.jsonObject.getValue("text").jsonPrimitive.content },
        )
    }

    @Test
    fun copyTakesTheSelectionAndEndsSelecting() = runComposeUiTest {
        show(FakeChat(trip.take(1) + list))
        selectTextOf("Please try:")
        press("Copy")
        assertEquals("Please try:\nTake the early ferry\nRun npm test twice\nAnd one more thing", clipboard.copied)
        assertFalse(selects())
        onNodeWithText("Copied").assertExists()
    }

    @Test
    fun selectAllAndAScrollDoNotEndSelecting() = runComposeUiTest {
        show(FakeChat(trip + FakeChat.message("m3", 3, "bot", (1..40).joinToString("\\n\\n") { "Line $it" }, "\"botId\":\"${FakeChat.BOT}\",")))
        selectTextOf("Line 38")
        onNodeWithText("Line 36").performTouchInput { longClick(center) }
        press("Select All")
        assertTrue(selects())
        onNodeWithText("Line 30").performTouchInput { swipeUp(startY = bottom, endY = bottom - 60f) }
        waitForIdle()
        assertTrue(selects())
        press("Copy")
        assertTrue(clipboard.copied!!.startsWith("Line 1\nLine 2\n") && clipboard.copied!!.endsWith("Line 40"))
    }

    @Test
    fun aTapOutsideTheMessageEndsSelecting() = runComposeUiTest {
        show(FakeChat(trip))
        selectTextOf("Take the early ferry")
        onNodeWithText("Plan a day in Penang").performTouchInput { click() }
        waitForIdle()
        worksAsBefore("Take the early ferry")
    }

    @Test
    fun aSwipeFromTheEdgeEndsSelecting() = runComposeUiTest {
        show(FakeChat(trip))
        selectTextOf("Take the early ferry")
        fun swipe(from: Float) = onAllNodes(isRoot()).onFirst().performTouchInput {
            down(Offset(from, height / 2f))
            repeat(10) { moveBy(Offset(width * 0.05f, 0f)) }
            up()
        }
        swipe(from = 200f)
        waitForIdle()
        assertTrue(selects())
        swipe(from = 4f)
        waitForIdle()
        worksAsBefore("Take the early ferry")
    }

    @Test
    fun aTapOnTheMessageBoxEndsSelectingToo() = runComposeUiTest {
        show(FakeChat(trip))
        selectTextOf("Take the early ferry")
        onNode(hasSetTextAction()).performTouchInput { click() }
        waitForIdle()
        assertFalse(selects())
    }

    @Test
    fun aTapThatLetsTheSelectionGoEndsSelecting() = runComposeUiTest {
        show(FakeChat(trip))
        selectTextOf("Take the early ferry")
        onNodeWithText("Take the early ferry").performTouchInput { click() }
        waitForIdle()
        worksAsBefore("Take the early ferry")
    }

    @Test
    fun selectingInAnotherMessageEndsTheFirst() = runComposeUiTest {
        show(FakeChat(trip))
        selectTextOf("Take the early ferry")
        selectTextOf("Plan a day in Penang")
        assertEquals(1, onAllNodes(selecting).fetchSemanticsNodes().size)
        press("Quote")
        onNodeWithContentDescription("Quote: Plan a day in Penang", substring = true).assertExists()
    }

    @Test
    fun aScreenReaderCanQuoteCopyAndStop() = runComposeUiTest {
        show(FakeChat(trip))
        selectTextOf("Take the early ferry")
        val actions = onNode(selecting).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Quote", "Copy", "Stop selecting text"), actions.map { it.label })
        runOnIdle { actions.last().action() }
        waitForIdle()
        worksAsBefore("Take the early ferry")
    }

    @Test
    fun whereNothingCanBeQuotedTheMenuHasNoQuote() = runComposeUiTest {
        phone { BotBubble(copyText = "Look at this") { MarkdownContent("Look at this") } }
        selectTextOf("Look at this")
        assertEquals(listOf<Any?>("Copy", "Select All"), labels())
        press("Copy")
        assertEquals("Look at this", clipboard.copied)
        assertFalse(selects())
    }
}
