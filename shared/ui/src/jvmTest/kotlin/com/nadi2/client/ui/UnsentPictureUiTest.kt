package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeLeft
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.api.UploadedFile
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.FileUploader
import com.nadi2.client.ui.files.ImageViewerHost
import com.nadi2.client.ui.files.ImageViewerLayer
import com.nadi2.client.ui.files.LocalImageViewerHost
import com.nadi2.client.ui.files.UnsentPictures
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/** A picture that waits in the composer, opened from its chip. */
@OptIn(ExperimentalTestApi::class)
class UnsentPictureUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private fun png(width: Int, height: Int = width) = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    /** Each picture is 1,200 points wide, and its thumbnail 60. */
    private fun picture(name: String) = AttachmentFile(name, "image/png", BytesUploadBody(png(1_200, 900)), png(60, 45))

    /** Uploads never end. */
    private val waiting = FileUploader { _, _, _, _, _ -> awaitCancellation() }

    private fun composer(vararg names: String, uploader: FileUploader = waiting) =
        ComposerFiles(ChatTarget(botId = FakeChat.BOT), scope, uploader).also { files -> files.add(names.map(::picture)) }

    private val host = ImageViewerHost()

    private fun ComposeUiTest.window(form: Nadi2FormFactor, content: @Composable () -> Unit) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = form) {
            CompositionLocalProvider(LocalImageViewerHost provides host) {
                Box {
                    content()
                    ImageViewerLayer(host)
                }
            }
        }
    }

    private fun ComposeUiTest.chat(files: ComposerFiles, form: Nadi2FormFactor = Nadi2FormFactor.TOUCH) {
        val store = FakeChat(listOf(FakeChat.message("m1", 1, "user", "Plan a day"))).store(scope, files = files).also { it.start() }
        window(form) { ChatScreen(store, ChatHeader("Nadi", "#2A92FE", group = false) {}, wide = form == Nadi2FormFactor.DESKTOP, onBack = {}) }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithContentDescription("View one.png").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun ComposeUiTest.waitForPicture(name: String) = waitUntil(timeoutMillis = 10_000) { onAllNodesWithContentDescription(name).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun aPictureOpensWhileItUploadsAndClosingKeepsTheTextAndTheFiles() = runComposeUiTest {
        val files = composer("one.png", "two.png", "notes.png")
        chat(files)
        onNode(hasSetTextAction()).performTextInput("Look at these")
        onNodeWithContentDescription("View two.png").assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Uploading"))
            .performClick()
        waitForPicture("two.png")
        onNodeWithText("2 of 3").assertExists()
        // They need a file the server has.
        for (action in listOf("Copy image", "Download", "Share", "Open")) onNodeWithContentDescription(action).assertDoesNotExist()

        onNodeWithContentDescription("two.png").performTouchInput { swipeLeft() }
        waitForPicture("notes.png")
        onNodeWithText("3 of 3").assertExists()

        onNodeWithContentDescription("Close").performClick()
        assertNull(host.request)
        onNodeWithText("Look at these").assertExists()
        assertEquals(3, files.state.value.files.size)
    }

    @Test
    fun onAComputerTheBarHasNoSaveShareOrOpenAndThePictureZooms() = runComposeUiTest {
        chat(composer("one.png"), Nadi2FormFactor.DESKTOP)
        onNodeWithContentDescription("View one.png").performClick()
        waitForPicture("one.png")
        for (action in listOf("Copy image", "Download", "Share", "Open")) onNodeWithText(action).assertDoesNotExist()
        onNodeWithContentDescription("Zoom in").performClick()
        // It opened fitted, at less than its own size.
        onNodeWithText("75%").assertExists()
    }

    @Test
    fun aClickBesideThePictureClosesOnAComputerAndASwipeDownOnAPhone() {
        for (form in listOf(Nadi2FormFactor.DESKTOP, Nadi2FormFactor.TOUCH)) runComposeUiTest {
            val files = composer("one.png")
            chat(files, form)
            onNodeWithContentDescription("View one.png").performClick()
            waitForPicture("one.png")
            val picture = onNodeWithContentDescription("one.png")
            if (form == Nadi2FormFactor.DESKTOP) {
                picture.performMouseInput { click(center) }
                waitForIdle()
                assertNotNull(host.request, "a click on the picture")
                picture.performMouseInput { click(Offset(60f, 200f)) }
            } else {
                picture.performTouchInput { swipeDown(startY = centerY, endY = centerY + 250f) }
            }
            waitForIdle()
            assertNull(host.request, "$form")
            assertEquals(1, files.state.value.files.size)
        }
    }

    @Test
    fun theCrossOnlyRemovesAndSharesNoPlaceWithThePicture() = runComposeUiTest {
        val files = composer("one.png", "two.png")
        chat(files)
        val open = onNodeWithContentDescription("View one.png").fetchSemanticsNode().boundsInRoot
        val remove = onNodeWithContentDescription("Remove one.png").fetchSemanticsNode().boundsInRoot
        assertTrue(!open.overlaps(remove), "the picture is at $open and the cross at $remove")
        // Along the shared edge each press is for the one it is on.
        onNodeWithContentDescription("Remove one.png").performTouchInput { click(bottomLeft.copy(x = 1f, y = bottomLeft.y - 1f)) }
        waitForIdle()
        assertNull(host.request)
        assertEquals(listOf("two.png"), files.state.value.files.map { it.name })
    }

    @Test
    fun takingOutThePictureThatIsOpenMovesOnAndTheLastOneCloses() = runComposeUiTest {
        val files = composer("one.png", "two.png", "three.png")
        chat(files)
        onNodeWithContentDescription("View two.png").performClick()
        waitForPicture("two.png")
        fun remove(name: String) = runOnIdle { files.remove(files.state.value.files.single { it.name == name }.id) }
        remove("two.png")
        waitForPicture("three.png")
        onNodeWithText("2 of 2").assertExists()
        // One before it goes: the same picture stays.
        remove("one.png")
        waitForIdle()
        onNodeWithText("1 of 1").assertExists()
        onNodeWithContentDescription("three.png").assertExists()
        remove("three.png")
        waitForIdle()
        assertNull(host.request)
    }

    @Test
    fun aPictureThatFailedToUploadStillShowsBetweenTheOthers() = runComposeUiTest {
        val files = composer("one.png", "two.png", uploader = { _, file, _, _, _ ->
            if (file.name == "two.png") Nadi2Result.Failure(Nadi2Error.Network("offline")) else Nadi2Result.Success(UploadedFile("a1", "", "", 0))
        })
        chat(files)
        onNodeWithContentDescription("View one.png").performClick()
        waitForPicture("one.png")
        onNodeWithContentDescription("one.png").performTouchInput { swipeLeft() }
        waitForPicture("two.png")
    }

    @Test
    fun withNoNetworkAPictureStillOpensAndTheRestOfItsChipTriesAgain() = runComposeUiTest {
        var tries = 0
        val files = composer("one.png", uploader = { _, _, _, _, _ ->
            tries++
            Nadi2Result.Failure(Nadi2Error.Network("offline"))
        })
        chat(files)
        waitUntil { onAllNodesWithText("Upload failed. Retry", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val before = tries
        onNodeWithContentDescription("View one.png").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).performClick()
        waitForPicture("one.png")
        assertEquals(before, tries)
        onNodeWithContentDescription("Close").performClick()
        onNodeWithContentDescription("Upload one.png again").performClick()
        waitUntil { tries > before }
        assertNull(host.request)
    }

    @Test
    fun picturesAreReadInFullAndOnlyAFewAreKept() = runBlocking {
        val files = composer(*Array(8) { "$it.png" })
        val pictures = UnsentPictures(files)
        for (file in files.state.value.files) {
            val shown = assertNotNull(pictures.image(file.id))
            assertEquals(1_200, shown.value.width)
            assertEquals(1, pictures.held)
            shown.letGo()
        }
        assertEquals(0, pictures.held)
        assertEquals(60, assertNotNull(pictures.thumbnail(files.state.value.files.first().id)).value.width)
        assertNull(pictures.image("gone"))
    }
}
