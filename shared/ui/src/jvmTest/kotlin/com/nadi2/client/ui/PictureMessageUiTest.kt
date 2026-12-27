package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.components.PICTURES_TAG
import com.nadi2.client.ui.components.REACTION_ROW_TAG
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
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

/** What a message that is a picture, or has some, offers in an open chat. */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class PictureMessageUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Trip planner", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    @AfterTest
    fun stop() = scope.cancel()

    private fun image(n: Int) = """{"kind":"image","artifactId":"art_$n","name":"IMG_$n.png","mimeType":"image/png"}"""

    private fun message(id: String, seq: Int, role: String, vararg blocks: String) =
        """{"id":"$id","threadId":"t","seq":$seq,"role":"$role","blocks":[${blocks.joinToString(",")}],"createdAt":"2026-12-09T10:0$seq:00.000Z"}"""

    private fun text(value: String) = """{"kind":"text","text":"$value"}"""

    private val bytes = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(600, 400, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    /** [readable] pictures load; the others cannot be read. */
    private fun chat(vararg messages: String, touch: Boolean = false, readOnly: Boolean = false, readable: Boolean = true, server: FakeChat = FakeChat(messages.toList()), test: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(if (touch) Size(390f, 844f) else Size(1000f, 800f), Density(1f)) {
            val files = ChatFiles(ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
                if (readable) {
                    onChunk(bytes, bytes.size)
                    Nadi2Result.Success("image/png")
                } else {
                    Nadi2Result.Failure(com.nadi2.client.core.Nadi2Error.Network("Not found"))
                }
            }))
            val store = server.store(scope).also { it.start() }
            val menus = MenuHost()
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = if (touch) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                    CompositionLocalProvider(LocalChatFiles provides files, LocalMenuHost provides menus) {
                        Box(Modifier.fillMaxSize()) {
                            if (readOnly) ChatScreen(store, row.header(), wide = !touch, onBack = {}, readOnlyBanner = {})
                            else ChatScreen(store, row.header(), wide = !touch, onBack = {}, canReact = true, pins = server.pinsStore())
                            MenuLayer(menus)
                        }
                    }
                }
            }
            val shown = if (readable) hasContentDescription("IMG_1.png") and hasClickAction() else hasContentDescription("Picture did not load. Tap to try again")
            waitUntil(timeoutMillis = 10_000) { onAllNodes(shown).fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            test()
        }

    private fun SkikoComposeUiTest.choices(): List<String> {
        val all = listOf("Copy", "Copy image", "Download", "Download all", "Reply", "Quote", "Pin message", "Select text", "Delete")
        return all.filter { onAllNodes(hasText(it) and hasAnyAncestor(hasTestTag(MENU_TAG))).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun SkikoComposeUiTest.hover(name: String) {
        onNodeWithContentDescription(name).performMouseInput { moveTo(center) }
        waitForIdle()
    }

    private fun SkikoComposeUiTest.rightClickOn(name: String) {
        onNodeWithContentDescription(name).performMouseInput { rightClick(center) }
        waitForIdle()
    }

    @Test
    fun aPictureHasTheButtonsOfAMessageLevelWithItsBottom() {
        for (role in listOf("user", "bot")) chat(message("m1", 1, role, image(1))) {
            hover("IMG_1.png")
            val picture = onNodeWithTag(PICTURES_TAG).getBoundsInRoot()
            for (label in listOf("Reply", "Message options")) {
                val button = onNodeWithContentDescription(label).getBoundsInRoot()
                assertEquals(picture.bottom.value, button.bottom.value, 1f)
                assertTrue(if (role == "user") button.right < picture.left else button.left > picture.right, "$role: $button beside $picture")
            }
            onNodeWithContentDescription("Message options").performClick()
            waitForIdle()
            onNodeWithTag(REACTION_ROW_TAG).assertExists()
            assertEquals(listOf("Copy image", "Download", "Pin message"), choices())
        }
    }

    @Test
    fun aRightClickOnAPictureOpensTheSameMenuAndReacts() = chat(server = FakeChat(listOf(message("m1", 1, "bot", image(1)))).also { it.answers["/api/app/thread/react"] = HttpStatusCode.OK to """{"ok":true,"reacted":true}""" }) {
        rightClickOn("IMG_1.png")
        assertEquals(listOf("Copy image", "Download", "Pin message"), choices())
        onNodeWithContentDescription("React with 👍").performClick()
        waitForIdle()
        onNodeWithTag(MENU_TAG).assertDoesNotExist()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithContentDescription("👍, 1 reaction", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun replyingToAPictureNamesItAndSendsWhichMessageItIs() {
        val server = FakeChat(listOf(message("m1", 1, "bot", image(1))))
        chat(server = server) {
            hover("IMG_1.png")
            onNodeWithContentDescription("Reply").performClick()
            waitForIdle()
            onNodeWithTag(QUOTE_TAG, useUnmergedTree = true).assertExists()
            onNodeWithText("Picture").assertExists()
        }
    }

    @Test
    fun severalPicturesAreSavedTogetherFromTheMessageAndAloneFromEach() = chat(message("m1", 1, "user", image(1), image(2), image(3))) {
        hover("IMG_1.png")
        assertEquals(1, onAllNodesWithContentDescription("Message options").fetchSemanticsNodes().size)
        onNodeWithContentDescription("Message options").performClick()
        waitForIdle()
        assertEquals(listOf("Download all", "Pin message"), choices())
        onAllNodes(isRoot())[0].performMouseInput { click(Offset(5f, 5f)) }
        waitForIdle()
        rightClickOn("IMG_2.png")
        assertEquals(listOf("Copy image", "Download", "Pin message"), choices())
    }

    /** The bubble has them, and shows them while the pointer is over the picture too. */
    @Test
    fun aPictureWithWordsHasOneSetOfButtons() = chat(message("m1", 1, "user", image(1), text("Is this it?"))) {
        hover("IMG_1.png")
        onNodeWithTag(com.nadi2.client.ui.components.BUTTONS_TIME_TAG).assertExists()
        assertEquals(1, onAllNodesWithContentDescription("Message options").fetchSemanticsNodes().size)
        assertEquals(1, onAllNodesWithContentDescription("Reply").fetchSemanticsNodes().size)
        onNodeWithContentDescription("Message options").performClick()
        waitForIdle()
        assertEquals(listOf("Copy", "Pin message"), choices())
        onAllNodes(isRoot())[0].performMouseInput { click(Offset(5f, 5f)) }
        waitForIdle()
        rightClickOn("IMG_1.png")
        assertEquals(listOf("Copy image", "Download", "Pin message"), choices())
    }

    @Test
    fun aReadOnlyChatOnlyCopiesAndSaves() = chat(message("m1", 1, "bot", image(1)), readOnly = true) {
        hover("IMG_1.png")
        onNodeWithContentDescription("Reply").assertDoesNotExist()
        onNodeWithContentDescription("Message options").performClick()
        waitForIdle()
        onNodeWithTag(REACTION_ROW_TAG).assertDoesNotExist()
        assertEquals(listOf("Copy image", "Download"), choices())
    }

    @Test
    fun aPictureThatDidNotLoadCanStillBeAnswered() = chat(message("m1", 1, "bot", image(1)), readable = false) {
        rightClickOn("Picture did not load. Tap to try again")
        onNodeWithTag(REACTION_ROW_TAG).assertExists()
        assertEquals(listOf("Pin message"), choices())
    }

    @Test
    fun aLongPressOpensTheMenuUnderThePicture() = chat(message("m1", 1, "bot", image(1)), touch = true) {
        onNodeWithContentDescription("Message options").assertDoesNotExist()
        onNodeWithContentDescription("IMG_1.png").performTouchInput { longClick(center) }
        waitForIdle()
        onNodeWithTag(REACTION_ROW_TAG).assertExists()
        assertEquals(listOf("Copy image", "Download", "Reply", "Pin message"), choices())
        onNodeWithText("Reply").performClick()
        waitForIdle()
        onNodeWithTag(MENU_TAG).assertDoesNotExist()
        onNodeWithText("Picture").assertExists()
    }
}
