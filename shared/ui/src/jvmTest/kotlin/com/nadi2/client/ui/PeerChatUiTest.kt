package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.FakeFileActions
import com.nadi2.client.ui.files.FakePictureClipboard
import com.nadi2.client.ui.files.FileActions
import com.nadi2.client.ui.files.ImageViewerHost
import com.nadi2.client.ui.files.ImageViewerLayer
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.LocalFileActions
import com.nadi2.client.ui.files.LocalImageViewerHost
import com.nadi2.client.ui.files.LocalPictureClipboard
import com.nadi2.client.ui.files.PictureClipboard
import com.nadi2.client.ui.files.SaveOutcome
import com.nadi2.client.ui.files.rememberPlatformPictureClipboard
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MENU_LAYER_TAG
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import io.ktor.http.HttpStatusCode
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonPrimitive

/** The conversation between two bots that "Messaged X", "Message from X" and "N messages with X" open. */
@OptIn(ExperimentalTestApi::class)
class PeerChatUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Ops", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val otto = ChatMember("otto", "Otto", "#FF781C")

    @AfterTest
    fun stop() = scope.cancel()

    private var seq = 0

    private fun message(role: String, vararg blocks: String, runId: String? = null): String {
        val id = "m${++seq}"
        val at = "2026-12-09T%02d:%02d:00.000Z".format(10 + seq / 60, seq % 60)
        return """{"id":"$id","threadId":"t","seq":$seq,"role":"$role","blocks":[${blocks.joinToString(",")}],${runId?.let { "\"runId\":\"$it\"," }.orEmpty()}"createdAt":"$at"}"""
    }

    private fun text(value: String) = """{"kind":"text","text":${JsonPrimitive(value)}}"""
    private fun sent(to: String, value: String) = """{"kind":"bot_message_sent","toBotId":"${to.lowercase()}","toBotName":"$to","text":${JsonPrimitive(value)}}"""
    private fun received(from: String, value: String, intent: String = "result") =
        """{"kind":"bot_message_received","fromBotId":"${from.lowercase()}","fromBotName":"$from","text":${JsonPrimitive(value)},"intent":"$intent"}"""

    private fun page(messages: List<String>) = HttpStatusCode.OK to """{"threadId":"t","olderCursor":null,"messages":[${messages.joinToString(",")}]}"""

    private val lines = listOf(
        message("user", text("Ask Otto for the report.")),
        message("bot", sent("Otto", "How full is the **disk**?"), runId = "r1"),
        message("bot", text("Asked Otto."), runId = "r1"),
        message("user", received("Otto", "It is 62% full."), runId = "r2"),
        message("bot", text("Otto says the disk is 62% full."), runId = "r2"),
        message("bot", sent("Copier", "Copy report.txt."), runId = "r3"),
        message("bot", sent("Copier", "Also to Archive."), runId = "r4"),
        message("bot", sent("Copier", "Tell me when done."), runId = "r5"),
    )

    private fun chat(messages: List<String> = lines, history: Pair<HttpStatusCode, String>? = page(messages)) = FakeChat(messages).also { fake ->
        if (history == null) fake.silent += HISTORY else fake.answers[HISTORY] = history
    }

    private val viewer = ImageViewerHost()
    private val menus = MenuHost()
    private val openedPages = mutableListOf<String>()

    private fun files(): ChatFiles {
        val bytes = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(80, 60, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        return ChatFiles(ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk -> onChunk(bytes, bytes.size); Nadi2Result.Success("image/png") }))
    }

    private fun ComposeUiTest.show(fake: FakeChat, phone: Boolean, size: DpSize = if (phone) DpSize(390.dp, 760.dp) else DpSize(900.dp, 700.dp), fontScale: Float = 1f, clipboard: PictureClipboard? = null, saves: FileActions? = null): ThreadStore {
        val store = fake.store(scope).also { it.start() }
        val files = files()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP, reduceMotion = true) {
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalChatFiles provides files, LocalImageViewerHost provides viewer, LocalMenuHost provides menus,
                    LocalOpenPage provides { id, _ -> openedPages += id },
                    LocalPictureClipboard provides { clipboard ?: rememberPlatformPictureClipboard() }, LocalFileActions provides saves,
                ) {
                    Box(Modifier.size(size)) {
                        ChatScreen(store, row.header(), wide = !phone, onBack = {}, knownBots = listOf(otto))
                        ImageViewerLayer(viewer)
                        MenuLayer(menus)
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { !store.state.value.loading }
        waitForIdle()
        return store
    }

    private val inside = hasAnyAncestor(hasTestTag(PEER_CHAT_TAG))

    private fun ComposeUiTest.wait(matcher: SemanticsMatcher) = waitUntil("$matcher", 5_000) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.open(line: String) {
        onNodeWithContentDescription(line).performClick()
        wait(hasTestTag(PEER_CHAT_TAG))
    }

    private fun ComposeUiTest.closed() = waitUntil("closed", 5_000) { onAllNodesWithTag(PEER_CHAT_TAG).fetchSemanticsNodes().isEmpty() }

    @Test
    fun everyKindOfLineOpensTheConversationWithOneTap() {
        for (phone in listOf(false, true)) for ((line, other, said) in listOf(
            Triple("Messaged Otto", "Otto", "It is 62% full."), Triple("Message from Otto", "Otto", "It is 62% full."), Triple("3 messages with Copier", "Copier", "Also to Archive."),
        )) runComposeUiTest {
            show(chat(), phone)
            open(line)
            wait(inside and hasText(said))
            onNodeWithContentDescription("Messages between Ops and $other").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            // The lines do not unfold in the chat.
            onAllNodesWithContentDescription("Messaged Copier").assertCountEquals(0)
            onNode(inside and hasContentDescription("Close") and hasClickAction()).performClick()
            closed()
            onNodeWithContentDescription(line).assertExists()
        }
    }

    @Test
    fun theChatsBotIsOnTheRightAndTheOtherOnTheLeftWithTheirNamesOnTop() {
        for (phone in listOf(false, true)) runComposeUiTest {
            show(chat(), phone)
            open("Messaged Otto")
            wait(inside and hasText("It is 62% full."))
            // Markdown, without its marks.
            val mine = onNode(inside and hasText("How full is the disk?")).getUnclippedBoundsInRoot()
            val theirs = onNode(inside and hasText("It is 62% full.")).getUnclippedBoundsInRoot()
            assertTrue(mine.left > theirs.left && mine.right > theirs.right, "mine $mine, theirs $theirs")
            assertTrue(mine.bottom < theirs.top)
            assertTrue(onNode(inside and hasText("Ops")).getUnclippedBoundsInRoot().bottom <= mine.top)
            val name = onNode(inside and hasText("Otto")).getUnclippedBoundsInRoot()
            assertTrue(name.bottom <= theirs.top && name.top >= mine.bottom)
            // What the bot told the person is not part of it, and nothing can be written.
            onAllNodes(inside and hasText("Otto says the disk is 62% full.")).assertCountEquals(0)
            onAllNodes(inside and SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).assertCountEquals(0)
        }
    }

    @Test
    fun escapeClosesItOnAMacAndTheChatIsWhereItWas() = runComposeUiTest {
        val many = (1..40).map { message("bot", text("Older message $it")) } + message("bot", sent("Otto", "Ping"), runId = "p") + (41..60).map { message("bot", text("Newer message $it")) }
        show(chat(many), phone = false)
        onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        waitForIdle()
        val before = onNodeWithContentDescription("Messaged Otto").getUnclippedBoundsInRoot()
        open("Messaged Otto")
        wait(inside and hasText("Ping"))
        // The chat under it is out of a screen reader's reach.
        onAllNodes(hasText("Newer message 41")).assertCountEquals(0)
        onNodeWithTag(PEER_CHAT_TAG).performKeyInput { pressKey(Key.Escape) }
        closed()
        assertEquals(before, onNodeWithContentDescription("Messaged Otto").getUnclippedBoundsInRoot())
    }

    @Test
    fun itSaysThatItIsLoading() {
        for (phone in listOf(false, true)) runComposeUiTest {
            // The spinner never rests.
            mainClock.autoAdvance = false
            val store = chat(history = null).store(scope).also { it.start() }
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP, reduceMotion = true) {
                    ChatScreen(store, row.header(), wide = !phone, onBack = {})
                }
            }
            fun until(what: String, matcher: SemanticsMatcher) = waitUntil(what, 5_000) {
                mainClock.advanceTimeByFrame()
                onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
            }
            until("line", hasContentDescription("Messaged Otto"))
            onNodeWithContentDescription("Messaged Otto").performClick()
            until("loading", inside and hasContentDescription("Loading"))
            // It is named from the line until the conversation is there.
            onNodeWithContentDescription("Messages between Ops and Otto").assertExists()
        }
    }

    @Test
    fun aFailedLoadCanBeTriedAgain() {
        for (phone in listOf(false, true)) runComposeUiTest {
            val fake = chat(history = HttpStatusCode.InternalServerError to """{"error":{"code":"INTERNAL","message":"No"}}""")
            show(fake, phone)
            open("Messaged Otto")
            wait(inside and hasText("Could not load this chat."))
            fake.answers[HISTORY] = page(lines)
            onNode(inside and hasText("Try again")).performClick()
            wait(inside and hasText("It is 62% full."))
            onAllNodes(hasText("Could not load this chat.")).assertCountEquals(0)
        }
    }

    @Test
    fun withNothingSaidItSaysSo() {
        for (phone in listOf(false, true)) runComposeUiTest {
            show(chat(history = page(lines.take(1))), phone)
            open("Messaged Otto")
            wait(inside and hasText("No messages with Otto yet."))
        }
    }

    @Test
    fun aNewMessageShowsAndAFailedRefreshKeepsWhatWasThere() = runComposeUiTest {
        val fake = chat()
        show(fake, phone = false)
        open("Messaged Otto")
        wait(inside and hasText("It is 62% full."))
        fake.answers[HISTORY] = page(lines + message("user", received("Otto", "Now 63%."), runId = "r9"))
        fun arrives(at: Int, id: String) = fake.event(at, "thread.message.created", """{"seq":$at,"role":"user","messageId":"$id","blocks":[${received("Otto", "Now")}]}""", runId = "r$at")
        arrives(30, "live-1")
        wait(inside and hasText("Now 63%."))

        fake.answers[HISTORY] = HttpStatusCode.InternalServerError to "{}"
        arrives(31, "live-2")
        wait(inside and hasText("Could not load this chat."))
        onNode(inside and hasText("Now 63%.")).assertExists()
        fake.answers[HISTORY] = page(lines + message("user", received("Otto", "Now 64%."), runId = "r10"))
        onNode(inside and hasText("Try again")).performClick()
        wait(inside and hasText("Now 64%."))
        onAllNodes(hasText("Could not load this chat.")).assertCountEquals(0)
    }

    @Test
    fun itOpensAtTheNewestAndFollowsTheEndOnlyForAReaderWhoIsThere() = runComposeUiTest {
        val said = (1..40).map { if (it % 2 == 0) message("user", received("Otto", "Turn $it"), runId = "t$it") else message("bot", sent("Otto", "Turn $it"), runId = "t$it") }
        val fake = chat(said)
        show(fake, phone = false)
        open("40 messages with Otto")
        wait(inside and hasText("Turn 40"))
        onNode(inside and hasText("Turn 40")).assertIsDisplayed()
        fun arrive(vararg new: String, at: Int) {
            fake.answers[HISTORY] = page(said + new)
            fake.event(at, "thread.message.created", """{"seq":$at,"role":"user","messageId":"live-$at","blocks":[${received("Otto", "Now")}]}""", runId = "l$at")
        }
        val a = message("user", received("Otto", "Turn 41"), runId = "n1")
        val b = message("bot", sent("Otto", "Turn 42"), runId = "n2")
        arrive(a, b, at = 90)
        wait(inside and hasText("Turn 42"))
        waitForIdle()
        onNode(inside and hasText("Turn 42")).assertIsDisplayed()

        onNode(inside and hasScrollToIndexAction()).performScrollToIndex(25)
        waitForIdle()
        val place = onNode(inside and hasText("Turn 17")).getUnclippedBoundsInRoot()
        arrive(a, b, message("user", received("Otto", "Turn 43"), runId = "n3"), at = 91)
        waitUntil(timeoutMillis = 5_000) { onNode(inside and hasScrollToIndexAction()).fetchSemanticsNode().config[SemanticsProperties.CollectionInfo].rowCount == 43 }
        waitForIdle()
        assertEquals(place, onNode(inside and hasText("Turn 17")).getUnclippedBoundsInRoot())
        onNode(inside and hasContentDescription("Jump to the newest message")).performClick()
        wait(inside and hasText("Turn 43"))
    }

    private val rich = listOf(
        message("user", received("Otto", "Compare the kettles", "request"), """{"kind":"file","artifactId":"f1","name":"kettles.csv","mimeType":"text/csv","size":4096}""", """{"kind":"image","artifactId":"i1","name":"shelf.png","mimeType":"image/png"}""", runId = "k1"),
        message(
            "bot", text("| Kettle | Price |\n|---|---|\n| Small | RM 90 |"),
            """{"kind":"chart","name":"Prices","spec":{"mark":"bar","encoding":{"x":{"field":"k"},"y":{"field":"v"}}},"data":[{"k":"a","v":1},{"k":"b","v":2}]}""",
            """{"kind":"products","items":[{"title":"Small kettle","price":"RM 90"}]}""", """{"kind":"page","pageId":"p1","title":"Kettle notes","version":1}""", runId = "k1",
        ),
    )

    @Test
    fun everythingTheBotsSentIsThere() {
        for (phone in listOf(false, true)) runComposeUiTest {
            // Tall enough for all of it.
            show(chat(rich), phone, size = if (phone) DpSize(390.dp, 760.dp) else DpSize(900.dp, 1600.dp))
            open("2 messages with Otto")
            wait(inside and hasText("Kettle notes"))
            val all = listOf(hasText("kettles.csv"), hasContentDescription("shelf.png"), hasText("RM 90"), hasText("Prices"), hasText("Small kettle"), hasText("Kettle notes"))
            if (!phone) for (part in all) onAllNodes(inside and part).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty(), part.description) }
        }
    }

    /** Neither can be answered, so there is nothing else to do with them. */
    @Test
    fun aPictureTheBotsSentIsCopiedAndDownloadedOnly() = runComposeUiTest {
        show(chat(rich), phone = false, size = DpSize(900.dp, 1600.dp))
        open("2 messages with Otto")
        wait(inside and hasContentDescription("shelf.png") and hasClickAction())
        onNode(inside and hasContentDescription("shelf.png")).performMouseInput { rightClick(center) }
        wait(hasText("Copy image"))
        val menu = hasClickAction() and hasAnyAncestor(hasTestTag(MENU_TAG))
        onAllNodes(menu).assertCountEquals(2)
        onNode(menu and hasText("Download")).assertExists()
    }

    private fun ComposeUiTest.longPressThePicture() {
        onNode(inside and hasContentDescription("shelf.png")).performTouchInput { longClick(center) }
        wait(hasText("Copy image"))
    }

    /** The presses go where a finger would: they reach nothing while the sheet lies over the menu. */
    @Test
    fun aLongPressOnAPictureInTheSheetOpensItsMenuOverTheSheet() = runComposeUiTest {
        val clipboard = FakePictureClipboard(scope)
        val saves = FakeFileActions(SaveOutcome.SAVED)
        show(chat(rich), phone = true, clipboard = clipboard, saves = saves)
        open("2 messages with Otto")
        onAllNodes(inside and hasScrollToIndexAction())[0].performScrollToIndex(1)
        wait(inside and hasContentDescription("shelf.png") and hasClickAction())
        longPressThePicture()
        onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(MENU_TAG))).assertCountEquals(2)
        onNodeWithText("Copy image").assertIsDisplayed()
        onNodeWithText("Download").assertIsDisplayed()

        onNodeWithText("Copy image").performClick()
        waitUntil("the picture is copied", 5_000) { clipboard.copied?.name == "shelf.png" }
        waitUntil("the menu closed", 5_000) { onAllNodesWithTag(MENU_TAG).fetchSemanticsNodes().isEmpty() }

        longPressThePicture()
        onNodeWithText("Download").performClick()
        waitUntil("the picture is saved", 5_000) { saves.saved == listOf("shelf.png") }

        // A press beside the menu closes it alone.
        longPressThePicture()
        onNodeWithTag(MENU_LAYER_TAG).performTouchInput { click(Offset(4f, 4f)) }
        waitUntil("the menu closed", 5_000) { onAllNodesWithTag(MENU_TAG).fetchSemanticsNodes().isEmpty() }
        onNodeWithTag(PEER_CHAT_TAG).assertExists()
    }

    /** What a text stands on: the first pixel of its box. */
    private fun ComposeUiTest.under(text: String) = onNode(inside and hasText(text), useUnmergedTree = true).captureToImage().toPixelMap()[0, 0]

    @Test
    fun aFileInABubbleStandsOutFromIt() {
        for ((phone, bubble) in listOf(false to Color.White, true to LightColors.muted)) runComposeUiTest {
            show(chat(rich.take(1)), phone)
            open("Message from Otto")
            wait(inside and hasText("kettles.csv"))
            assertEquals(bubble, under("Compare the kettles"))
            assertEquals((if (phone) LightColors else DesktopLightColors).background, under("kettles.csv"))
        }
    }

    @Test
    fun aPageOpensInTheChatAndTheConversationMakesRoom() {
        for (phone in listOf(false, true)) runComposeUiTest {
            openedPages.clear()
            show(chat(rich), phone)
            open("2 messages with Otto")
            wait(inside and hasText("Kettle notes"))
            onNode(inside and hasText("Kettle notes")).performClick()
            closed()
            assertEquals(listOf("p1"), openedPages)
        }
    }

    @Test
    fun aPictureOpensOverItAndLeadsBack() {
        for (phone in listOf(false, true)) runComposeUiTest {
            show(chat(rich.take(1)), phone)
            open("Message from Otto")
            wait(inside and hasContentDescription("shelf.png") and hasClickAction())
            onNode(inside and hasContentDescription("shelf.png") and hasClickAction()).performClick()
            waitForIdle()
            assertEquals("i1", viewer.request?.images?.single()?.artifactId)
            assertTrue(viewer.request?.images?.single()?.caption.orEmpty().startsWith("Otto, "), "${viewer.request}")
            // A sheet would lie over the picture.
            onAllNodesWithTag(PEER_CHAT_TAG).assertCountEquals(if (phone) 0 else 1)
            viewer.close()
            wait(inside and hasText("Compare the kettles"))
            if (!phone) {
                onNodeWithTag(PEER_CHAT_TAG).performKeyInput { pressKey(Key.Escape) }
                closed()
            }
        }
    }

    @Test
    fun withLargeTextOnANarrowPhoneTheNamesShortenAndTheCrossStays() = runComposeUiTest {
        show(chat(listOf(message("bot", sent("Quarterly numbers helper", "Please send the whole report today")))), phone = true, size = DpSize(320.dp, 640.dp), fontScale = 2f)
        open("Messaged Quarterly numbers helper")
        wait(inside and hasText("Please send the whole report today"))
        val pill = onNodeWithContentDescription("Messages between Ops and Quarterly numbers helper").getUnclippedBoundsInRoot()
        val cross = onNode(inside and hasContentDescription("Close") and hasClickAction()).getUnclippedBoundsInRoot()
        assertTrue(pill.right <= cross.left, "pill $pill, cross $cross")
        assertTrue(cross.right - cross.left >= 44.dp && cross.bottom - cross.top >= 44.dp)
        val said = onNode(inside and hasText("Please send the whole report today")).getUnclippedBoundsInRoot()
        assertTrue(said.top >= pill.bottom, "pill $pill, message $said")
    }

    private companion object {
        const val HISTORY = "/api/app/thread/messages"
    }
}
