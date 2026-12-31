package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.namedBots
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.spaces.OneMainThread
import com.nadi2.client.ui.spaces.chooseSpace
import com.nadi2.client.ui.spaces.hasSpaces
import com.nadi2.client.ui.theme.BubbleColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A page a message links to by its title opens in the app, and never in the browser. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
@Suppress("DEPRECATION")
class PageLinksUiTest {
    private val opened = mutableListOf<String>()
    private val browsed = mutableListOf<String>()
    private val clipboard = object : ClipboardManager {
        var copied: String? = null
        override fun setText(annotatedString: AnnotatedString) { copied = annotatedString.text }
        override fun getText(): AnnotatedString? = null
    }

    @BeforeTest
    fun setMain() = Dispatchers.setMain(OneMainThread)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun ComposeUiTest.show(form: Nadi2FormFactor, canOpen: Boolean = true, content: @Composable () -> Unit) {
        opened.clear()
        browsed.clear()
        val browser = object : UriHandler { override fun openUri(uri: String) { browsed += uri } }
        val open: ((String, String) -> Unit)? = if (canOpen) ({ id, title -> opened += "$id $title" }) else null
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = true) {
                CompositionLocalProvider(LocalUriHandler provides browser, LocalClipboardManager provides clipboard, LocalOpenPage provides open) { Box(Modifier.width(600.dp)) { content() } }
            }
        }
        waitForIdle()
    }

    private val reply = "The [Weekly plan](page:p1) is ready"

    @Composable
    private fun Reply(source: String = reply) = BotBubble(copyText = source) { MarkdownContent(source) }

    private fun ComposeUiTest.pressLink() {
        onNode(hasText("Weekly plan", substring = true)).performFirstLinkClick()
        waitForIdle()
    }

    @Test
    fun aPressOpensThePageWhereverTheReplyHasIt() {
        for (form in Nadi2FormFactor.entries) for (source in listOf(reply, "# $reply", "> $reply", "- $reply", "1. $reply\n   - more", "| a |\n|---|\n| $reply |", "**$reply**")) runComposeUiTest {
            show(form) { Reply(source) }
            pressLink()
            assertEquals(listOf("p1 Weekly plan"), opened, "$form $source")
            assertEquals(emptyList(), browsed)
        }
    }

    @Test
    fun withoutAWayToOpenPagesItIsOnlyWords() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            show(form, canOpen = false) { Reply() }
            onNodeWithText("The Weekly plan is ready").performClick()
            assertTrue(runCatching { pressLink() }.isFailure, "no link")
            assertEquals(emptyList(), opened + browsed)
        }
    }

    @Test
    fun aBadIdIsOnlyWordsAndAWebLinkStillLeadsToTheWeb() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { Reply("The [Weekly plan](page:a/b) and [the docs](https://example.com/a)") }
        pressLink()
        assertEquals(listOf("https://example.com/a"), browsed)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun aLongPressOpensTheMenuAndNotThePage() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH) { Reply("[Weekly plan for all of the family](page:p1)") }
        onNodeWithTag(BUBBLE_TAG).performTouchInput { longClick() }
        // Copy takes the Markdown, as in the web app.
        onNodeWithText("Copy").performClick()
        assertEquals("[Weekly plan for all of the family](page:p1)", clipboard.copied)
        assertEquals(emptyList(), opened + browsed)
    }

    @Test
    fun theKeyboardReachesIt() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { MarkdownContent(reply) }
        onAllNodes(isRoot())[0].performKeyInput { pressKey(Key.Tab); pressKey(Key.Enter) }
        waitForIdle()
        assertEquals(listOf("p1 Weekly plan"), opened)
    }

    @Test
    fun aScreenReaderHasAnActionForEachPage() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            show(form) { Reply("$reply, and so is [the menu](page:p2)") }
            val actions = onNode(hasText("Weekly plan", substring = true)).fetchSemanticsNode().config[SemanticsActions.CustomActions]
            assertEquals(listOf("Open the page Weekly plan", "Open the page the menu"), actions.map { it.label })
            runOnIdle { actions[1].action() }
            assertEquals(listOf("p2 the menu"), opened)
        }
    }

    @Test
    fun aReplyStillBeingWrittenNeverBreaks() = runComposeUiTest {
        var shown by mutableStateOf("")
        show(Nadi2FormFactor.TOUCH) { Reply(shown) }
        val whole = "$reply, see [the menu](page:p2)."
        for (length in 1..whole.length) {
            shown = whole.take(length)
            waitForIdle()
            onAllNodes(hasText("The", substring = true)).assertCountEquals(if (length >= 3) 1 else 0)
        }
        pressLink()
        assertEquals(listOf("p1 Weekly plan"), opened)
    }

    /** The name is not where it was written, as the link before it is shorter now. */
    @Test
    fun yourOwnMessageHasItTooAndTheBotNamedAfterItStaysRight() {
        val bots = listOf(ChatMember("w", "Writer", "#2A92FE"))
        val text = "> [Weekly plan](page:p1)\n\nAsk @Writer"
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            show(form) { UserBubble(text, BubbleColors(Color.Black, Color.White), copyText = text, tags = namedBots(text, bots, false), onOpenBot = { opened += it }) }
            pressLink()
            onNodeWithContentDescription("@Writer").performClick()
            assertEquals(listOf("p1 Weekly plan", "w"), opened, "$form")
        }
    }

    @Test
    fun aPageInATableShownLargeClosesTheTable() = runComposeUiTest {
        val table = parseMarkdown("| a |\n|---|\n| $reply |").single() as MdBlock.Table
        show(Nadi2FormFactor.DESKTOP) { TableViewer(table, onClose = { opened += "closed" }) }
        pressLink()
        assertEquals(listOf("closed", "p1 Weekly plan"), opened)
    }

    @Test
    fun aGroupHasItInEachBotsWordsAndInYours() {
        val bots = listOf(ChatMember("w", "Writer", "#2A92FE"), ChatMember("p", "Planner", "#A97EFE"))
        val said = listOf(
            FakeChat.message("m1", 1, "user", "See [your list](page:p1)"),
            FakeChat.message("m2", 2, "bot", "See [the plan](page:p2)", "\"botId\":\"w\","),
            FakeChat.message("m3", 3, "bot", "See [the menu](page:p3)", "\"botId\":\"p\","),
        )
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            val store = FakeChat(said).store(scope).also { it.start() }
            show(form) { ChatScreen(store, ChatHeader(title = "Trip", botColor = null, group = true, members = bots, avatar = {}), wide = form == Nadi2FormFactor.DESKTOP, onBack = {}, knownBots = bots) }
            for (title in listOf("your list", "the plan", "the menu")) {
                val words = hasText(title, substring = true)
                waitUntil(title, 5_000) { onAllNodes(words).fetchSemanticsNodes().isNotEmpty() }
                onNode(words).performFirstLinkClick()
            }
            assertEquals(listOf("p1 your list", "p2 the plan", "p3 the menu"), opened, "$form")
            assertEquals(emptyList(), browsed)
            scope.cancel()
        }
    }

    /** In the Space of the chat, whichever is the first. */
    @Test
    fun aBotsChatOpensItInItsOwnSpace() {
        for (form in Nadi2FormFactor.entries) {
            val home = FakeHome()
            home.hasSpaces("Personal", "Work", "School")
            home.answer("work:/thread", """{"threadId":"t","cursor":1,"messages":[{"id":"m1","threadId":"t","seq":1,"role":"bot","blocks":[{"kind":"text","text":"$reply"}],"createdAt":"2026-12-09T10:00:00.000Z"}],"activeRuns":[]}""")
            home.open(form, chat = null, shown = "Personal bot") {
                if (form == Nadi2FormFactor.TOUCH) chooseSpace("Work") else onAllNodes((hasContentDescription("Work") or hasText("Work")) and hasClickAction())[0].performClick()
                waitFor("Work bot")
                onAllNodesWithText("Work bot")[0].performClick()
                waitUntil("the reply", 8_000) { onAllNodes(hasText("Weekly plan", substring = true)).fetchSemanticsNodes().isNotEmpty() }
                pressLink()
                waitUntil("the page is read", 8_000) { home.askedIn("/pages/p1").isNotEmpty() }
                assertEquals(setOf<String?>("work"), home.askedIn("/pages/p1").toSet(), "$form")
            }
        }
    }
}
