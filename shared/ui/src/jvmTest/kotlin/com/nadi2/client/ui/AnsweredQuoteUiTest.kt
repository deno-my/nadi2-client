package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.ReplyQuote
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.files.ChatFileHost
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.LocalChatFileHost
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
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

/** The line over a sent message that says what it answers, and the way from it to that message. */
@OptIn(ExperimentalTestApi::class)
class AnsweredQuoteUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val target = ChatTarget(botId = FakeChat.BOT)
    private val picture = ReplyQuote("m1", "", whole = true, picture = MessagePart.Image("art_1", "IMG_1.png", "image/png"))
    private val words = ReplyQuote("m2", "Take the early ferry")
    private val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    /** The button beside the bubble on a computer. */
    private val notItsMenu = !hasContentDescription("Message options")

    @AfterTest
    fun stop() = scope.cancel()

    private val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(60, 40, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    private fun files() = ChatFiles(ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
        onChunk(png, png.size)
        Nadi2Result.Success("image/png")
    }))

    private fun ComposeUiTest.message(reply: ReplyQuote, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, onShowInChat: ((String) -> Unit)?) {
        val files = files()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                CompositionLocalProvider(LocalChatFiles provides files, LocalChatFileHost provides ChatFileHost(target, onOpenImage = {}, onNotice = {}, onOpenTable = {})) {
                    Box(Modifier.size(390.dp, 300.dp)) {
                        UserMessage(ChatMessage("m9", 9, MessageRole.USER, listOf(MessagePart.Text("Yes")), createdAt = null, reply = reply), ChatHeader("Nadi", "#2A92FE", group = false) {}, emptyList(), onShowInChat)
                    }
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun aClickOnThePictureOrItsWordAsksForThatMessage() = runComposeUiTest {
        val asked = mutableListOf<String>()
        message(picture) { asked += it }
        val line = onNode(hasText("Picture") and hasClickAction())
        // The arrow is 14 wide and 4 from the edge, and the picture starts 6 past it.
        line.performMouseInput { click(Offset(24.dp.toPx() + 14.dp.toPx(), centerY)) }
        assertEquals(listOf("m1"), asked)
        line.performMouseInput { click(Offset(right - 8.dp.toPx(), centerY)) }
        line.performMouseInput { click(Offset(8.dp.toPx(), centerY)) }
        assertEquals(listOf("m1", "m1", "m1"), asked)
    }

    @Test
    fun aClickOnTheTextAsksForThatMessage() = runComposeUiTest {
        val asked = mutableListOf<String>()
        message(words) { asked += it }
        onNodeWithText("Take the early ferry").performMouseInput { click() }
        assertEquals(listOf("m2"), asked)
    }

    @Test
    fun itIsOneButtonWithAName() = runComposeUiTest {
        message(picture) {}
        onNode(button and hasContentDescription("Picture, Show in chat")).assertExists()
        assertEquals(1, onAllNodes(button and notItsMenu).fetchSemanticsNodes().size)
    }

    @Test
    fun withNoWayToTheMessageThereIsNoButton() {
        for ((reply, show) in listOf<Pair<ReplyQuote, ((String) -> Unit)?>>(picture to null, words to null, words.copy(messageId = "") to {})) runComposeUiTest {
            message(reply, onShowInChat = show)
            onNodeWithText(if (reply.picture == null) "Take the early ferry" else "Picture").assertExists()
            assertEquals(0, onAllNodes(hasClickAction() and notItsMenu).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun beingAButtonMovesNothing() {
        for (form in Nadi2FormFactor.entries) for (reply in listOf(picture, words)) {
            val places = listOf<((String) -> Unit)?>(null, {}).map { show ->
                var found = listOf<Any>()
                runComposeUiTest {
                    message(reply, form, show)
                    found = listOf(if (reply.picture == null) "Take the early ferry" else "Picture", "Yes").map { onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
                }
                found
            }
            assertEquals(places[0], places[1], "$form")
        }
    }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun page(from: Int, to: Int) = (from..to).joinToString(",") { said(it, "Message $it") }

    private fun said(n: Int, text: String, extra: String = "") =
        """{"id":"m$n","threadId":"t","seq":$n,"role":"${if (n % 2 == 0) "user" else "bot"}","blocks":[{"kind":"text","text":"$text"}],$extra"createdAt":"2026-12-09T10:00:00.000Z"}"""

    /** A chat of 60 messages, of which the first 30 are not loaded, that ends with an answer to message [answered]. */
    private fun store(answered: String, target: ChatTarget) = ThreadStore(
        Nadi2AppApi(
            AppApiTransport(
                Nadi2Config("https://example.test"), { "t" },
                engine = MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/api/app/thread" -> respond("""{"threadId":"t","cursor":99,"olderCursor":40,"messages":[${page(40, 69)},${said(70, "Yes", """"replyToMessageId":"$answered","replyPreview":{"role":"bot","text":"What it said"},""")}]}""", HttpStatusCode.OK, json)
                        "/api/app/thread/messages" -> respond("""{"threadId":"t","olderCursor":null,"messages":[${page(10, 39)}]}""", HttpStatusCode.OK, json)
                        "/api/app/thread/events" -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                        else -> respond("""{"ok":true}""", HttpStatusCode.OK, json)
                    }
                },
            ),
        ),
        target, scope,
    )

    private fun ComposeUiTest.chat(answered: String, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, group: Boolean = false, side: Boolean = false): ThreadStore {
        val store = store(answered, if (group) ChatTarget(groupId = "g1") else target).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                Box(Modifier.requiredSize(if (form == Nadi2FormFactor.TOUCH) 390.dp else 800.dp, 700.dp)) {
                    ChatScreen(store, ChatHeader("Trip", "#2A92FE".takeUnless { group }, group = group) {}, wide = form == Nadi2FormFactor.DESKTOP, onBack = {}, sidePane = if (side) SidePane({}, "side1") else null)
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { has("What it said") }
        waitForIdle()
        return store
    }

    private fun ComposeUiTest.has(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.line() = onNode(hasText("What it said") and button)

    @Test
    fun itLeadsToAMessageThatIsNotLoadedYetInEveryKindOfChat() {
        for ((group, side) in listOf(false to false, true to false, false to true)) runComposeUiTest {
            val store = chat("m12", group = group, side = side)
            assertTrue(store.state.value.messages.none { it.id == "m12" })
            line().performMouseInput { click() }
            waitUntil("group $group, side $side", timeoutMillis = 8_000) { runCatching { onNodeWithText("Message 12").assertIsDisplayed() }.isSuccess }
        }
    }

    @Test
    fun aMessageThatIsGoneIsSaid() = runComposeUiTest {
        chat("deleted")
        line().performMouseInput { click() }
        waitUntil(timeoutMillis = 8_000) { has("That message is no longer in the chat.") }
        onNodeWithText("What it said").assertIsDisplayed()
    }

    @Test
    fun aFingerNeedNotHitTheLineItself() = runComposeUiTest {
        val asked = mutableListOf<String>()
        message(words, Nadi2FormFactor.TOUCH) { asked += it }
        onNodeWithText("Take the early ferry").performTouchInput { click(Offset(centerX, bottom + 4.dp.toPx())) }
        assertEquals(listOf("m2"), asked)
        // What is under the line keeps its own touches.
        onNode(hasText("Yes") and hasAnyAncestor(hasTestTag(BUBBLE_TAG)), useUnmergedTree = true).performTouchInput { click(Offset(centerX, top + 1f)) }
        assertEquals(listOf("m2"), asked)
    }

    @Test
    fun holdingSwipingAndScrollingFromTheLineDoNotJump() = runComposeUiTest {
        val store = chat("m12", Nadi2FormFactor.TOUCH)
        line().performTouchInput { longClick() }
        waitForIdle()

        // To the right it answers the message under the line.
        line().performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(4.dp.toPx(), 0f)) }
            up()
        }
        waitForIdle()
        onNodeWithTag(QUOTE_TAG).assertExists()

        val before = line().fetchSemanticsNode().boundsInRoot.top
        line().performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(0f, 5.dp.toPx())) }
            // Held still at the end, so that the list does not go on by itself.
            advanceEventTime(300)
            move()
            up()
        }
        waitForIdle()
        assertTrue(line().fetchSemanticsNode().boundsInRoot.top > before + 50f, "the chat scrolled")
        assertTrue(store.state.value.messages.none { it.id == "m12" }, "nothing asked for the message")

        onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        line().performTouchInput { click() }
        waitUntil(timeoutMillis = 8_000) { runCatching { onNodeWithText("Message 12").assertIsDisplayed() }.isSuccess }
    }
}
