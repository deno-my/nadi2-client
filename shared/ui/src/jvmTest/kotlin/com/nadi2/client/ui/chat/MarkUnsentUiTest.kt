package com.nadi2.client.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.data.thread.AttachmentLimits
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.FileUploader
import com.nadi2.client.ui.ChatHeader
import com.nadi2.client.ui.ChatScreen
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.files.ImageViewerHost
import com.nadi2.client.ui.files.ImageViewerLayer
import com.nadi2.client.ui.files.LocalImageViewerHost
import com.nadi2.client.ui.files.blackScreens
import com.nadi2.client.ui.photo.decodePhoto
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/** Marks on a picture that waits in the message box. */
@OptIn(ExperimentalTestApi::class)
class MarkUnsentUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private fun png(width: Int, height: Int) = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    private fun composer(type: String = "image/png", max: Int = 10) =
        ComposerFiles(ChatTarget(botId = FakeChat.BOT), scope, FileUploader { _, _, _, _, _ -> awaitCancellation() }, { AttachmentLimits(maxCount = max) })
            .also { it.add(listOf(AttachmentFile("one.png", type, BytesUploadBody(png(600, 450)), png(60, 45)))) }

    private val viewer = ImageViewerHost()
    private val marking = MarkHost()

    private fun ComposeUiTest.chat(files: ComposerFiles) {
        val store = FakeChat(listOf(FakeChat.message("m1", 1, "user", "Plan a day"))).store(scope, files = files).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                CompositionLocalProvider(LocalImageViewerHost provides viewer, LocalMarkHost provides marking) {
                    Box {
                        ChatScreen(store, ChatHeader("Nadi", "#2A92FE", group = false) {}, wide = false, onBack = {})
                        ImageViewerLayer(viewer)
                        MarkPictureLayer(marking)
                    }
                }
            }
        }
        waitFor("View one.png")
        onNodeWithContentDescription("View one.png").performClick()
        waitFor("one.png")
    }

    private fun ComposeUiTest.pin(note: String) {
        onNodeWithContentDescription("Mark picture").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag(MARK_CANVAS_TAG)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(shows("Mark picture"))
        onNodeWithText("Pin").performClick()
        onNodeWithTag(MARK_CANVAS_TAG).performTouchInput { click(Offset(width * 0.5f, height * 0.5f)) }
        waitFor("Note 1, Add a note")
        onNodeWithContentDescription("Note 1, Add a note").performTextInput(note)
        onNodeWithText("Done").performClick()
    }

    @Test
    fun theMarksWaitWithTheirPicture() = runComposeUiTest {
        val files = composer()
        chat(files)
        pin("Blue instead")
        waitGone("Done")
        assertEquals(null, viewer.request, "it goes back to the message")
        val file = files.state.value.files.single()
        assertEquals("Blue instead", file.marks.all.single().note)
        assertTrue("Blue instead" in files.notes())
        val (before, after) = runBlocking { files.read(file.id) to files.readShown(file.id) }
        assertNotEquals(before?.toList(), after?.toList())
        val shown = assertNotNull(decodePhoto(assertNotNull(after)))
        assertEquals(600 to 450, shown.width to shown.height)
        val pixel = IntArray(1).also { shown.readPixels(it, startX = 300 - 9, startY = 225, width = 1, height = 1) }.single()
        assertTrue((pixel shr 16 and 0xff) > 180 && (pixel and 0xff) < 120, "the badge is red, not ${pixel.toUInt().toString(16)}")

        // They are still there to change.
        onNodeWithContentDescription("View one.png").performClick()
        waitFor("one.png")
        onNodeWithContentDescription("Mark picture").performClick()
        waitFor("Blue instead")
        onNodeWithContentDescription("Undo").performClick()
        onNodeWithText("Done").performClick()
        waitGone("Done")
        assertTrue(files.state.value.files.single().marks.isEmpty)
    }

    @Test
    fun theStatusBarStaysWhiteUntilTheLastBlackScreenCloses() = runComposeUiTest {
        chat(composer())
        assertTrue(blackScreens.open, "the viewer")
        onNodeWithContentDescription("Mark picture").performClick()
        waitFor("Done")
        assertTrue(blackScreens.open, "marking, over the viewer")
        onNodeWithText("Cancel").performClick()
        waitGone("Done")
        assertTrue(blackScreens.open, "the viewer again")
        onNodeWithContentDescription("Close").performClick()
        waitForIdle()
        assertFalse(blackScreens.open)

        // Done closes both at once.
        onNodeWithContentDescription("View one.png").performClick()
        waitFor("one.png")
        assertTrue(blackScreens.open)
        pin("Blue instead")
        waitGone("Done")
        assertFalse(blackScreens.open)
    }

    @Test
    fun aMessageWithNoRoomForTheCopySaysSo() = runComposeUiTest {
        val files = composer(max = 1)
        chat(files)
        pin("Blue instead")
        waitFor("There is no room for the marked picture. Remove a file first.")
        assertTrue(files.state.value.files.single().marks.isEmpty)
    }

    @Test
    fun aMovingPictureTakesNoMarks() = runComposeUiTest {
        chat(composer("image/gif"))
        waitForIdle()
        assertFalse(shows("Mark picture"))
    }
}
