package com.nadi2.client.ui.files

import kotlin.test.assertTrue
import kotlin.test.assertNotEquals
import kotlin.math.abs
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.unit.height
import androidx.compose.ui.test.getBoundsInRoot
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ChatFilesUiTest {
    private val target = ChatTarget(botId = "b1")

    private fun png(width: Int, height: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until width) for (y in 0 until height) image.setRGB(x, y, (x * 255 / width) shl 16 or (y * 255 / height))
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun files(fetched: MutableList<String> = mutableListOf(), size: IntSize = IntSize(400, 300)): ChatFiles {
        // Smaller than the window, so the viewer opens it at 100%.
        val bytes = png(size.width, size.height)
        return ChatFiles(
            ChatFileCache(MemoryFileCacheDisk(), { id, _, onChunk ->
                fetched += id
                onChunk(bytes, bytes.size)
                Nadi2Result.Success("image/png")
            }),
        )
    }

    @Test
    fun sixPicturesShowAsFourTilesWithTheRestCountedAndOpenTheViewer() = runComposeUiTest {
        val opened = mutableListOf<String>()
        val images = (1..6).map { MessagePart.Image("art_$it", "IMG_$it.jpg", "image/jpeg") }
        val fetched = mutableListOf<String>()
        val chatFiles = files(fetched)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalChatFiles provides chatFiles) {
                    PictureGrid(images, target, onOpen = { opened += it })
                }
            }
        }
        // Pictures decode off the UI thread; a tile can be opened once its picture is in.
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription("IMG_1.jpg") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("+2").assertExists()
        onNodeWithContentDescription("IMG_1.jpg").performClick()
        assertEquals(listOf("art_1"), opened)
        // Only the four shown are read.
        assertEquals(setOf("art_1", "art_2", "art_3", "art_4"), fetched.toSet())
    }

    /** The size is that of the picture as sent: a tile draws a copy of at most 640 pixels. */
    @Test
    fun aSmallPictureIsNotStretchedInTheChatAndALargeOneFillsItsTile() {
        for ((size, shown) in listOf(IntSize(64, 64) to (64f to 64f), IntSize(1200, 800) to (288f to 192f))) runComposeUiTest {
            val chatFiles = files(size = size)
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                    CompositionLocalProvider(LocalChatFiles provides chatFiles) { PictureGrid(listOf(MessagePart.Image("art_1", "One.png", "image/png")), target, onOpen = {}) }
                }
            }
            waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription("One.png") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(size, chatFiles.ownSize("art_1"))
            val tile = onNodeWithContentDescription("One.png").getBoundsInRoot()
            assertEquals(shown.first, tile.width.value, 1f)
            assertEquals(shown.second, tile.height.value, 1f)
        }
    }

    @Test
    fun aLargePictureOpensFittedAndSaysAtWhichPartOfItsSize() = runComposeUiTest {
        val chatFiles = files(size = IntSize(2000, 1000))
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalChatFiles provides chatFiles) {
                    ImageViewer(ViewerRequest(listOf(ViewerImage("art_1", "IMG_2041.jpg")), 0, target), onClose = {})
                }
            }
        }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription("IMG_2041.jpg")).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
        onNodeWithText("100%").assertDoesNotExist()
        onNodeWithContentDescription("Zoom out").assertIsNotEnabled()
        onNodeWithContentDescription("Zoom in").performClick()
        onNodeWithText("50%").assertExists()
        onNodeWithContentDescription("Zoom in").performClick()
        onNodeWithContentDescription("Zoom in").performClick()
        onNodeWithText("100%").assertExists()
    }

    @Test
    fun aFileCardNamesTheFileAndOffersDownload() = runComposeUiTest {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalChatFiles provides files()) {
                    FileCard(MessagePart.File("art_9", "Penang itinerary.pdf", "application/pdf", 245_760), "PDF, 240 KB", target)
                }
            }
        }
        onNodeWithText("Penang itinerary.pdf").assertExists()
        onNodeWithText("PDF, 240 KB").assertExists()
        onNodeWithContentDescription("Download Penang itinerary.pdf").assertExists()
        assertEquals(Color.White, onNodeWithText("PDF, 240 KB", useUnmergedTree = true).captureToImage().toPixelMap()[0, 0], "white on a light computer's page")
    }

    @Test
    fun theViewerCountsZoomsMovesAndCloses() = runComposeUiTest {
        var closed = false
        val request = ViewerRequest(
            listOf(ViewerImage("art_1", "IMG_2040.jpg"), ViewerImage("art_2", "IMG_2041.jpg"), ViewerImage("art_3", "IMG_2042.jpg")),
            start = 1,
            source = target,
        )
        val chatFiles = files()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalChatFiles provides chatFiles) {
                    ImageViewer(request, onClose = { closed = true })
                }
            }
        }
        // The zoom works once the picture is in.
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription("IMG_2041.jpg")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("2 of 3").assertExists()
        onNodeWithText("IMG_2041.jpg").assertExists()
        onNodeWithText("100%").assertExists()
        // The bar has Copy image, Download and Share; Open only stands in where there is no share menu.
        onNodeWithText("Copy image").assertExists()
        onNodeWithText("Download").assertExists()
        if (MacSharePicker.available) {
            onNodeWithText("Share").assertExists()
            onNodeWithText("Open").assertDoesNotExist()
        } else {
            onNodeWithText("Open").assertExists()
        }

        onNodeWithContentDescription("Zoom in").performClick()
        onNodeWithText("150%").assertExists()
        onNodeWithContentDescription("Zoom out").performClick()
        onNodeWithText("100%").assertExists()

        onNodeWithContentDescription("Next picture").performClick()
        waitForIdle()
        onNodeWithText("3 of 3").assertExists()
        onNodeWithContentDescription("Show picture 1").performClick()
        waitForIdle()
        onNodeWithText("1 of 3").assertExists()

        onNodeWithContentDescription("Close").performClick()
        assertEquals(true, closed)
    }

    @Test
    fun aDoubleClickZoomsInAndAnotherFits() = runComposeUiTest {
        val chatFiles = files()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalChatFiles provides chatFiles) {
                    ImageViewer(ViewerRequest(listOf(ViewerImage("art_1", "IMG_2041.jpg")), 0, target), onClose = {})
                }
            }
        }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription("IMG_2041.jpg")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithContentDescription("IMG_2041.jpg").performMouseInput { doubleClick(center) }
        waitForIdle()
        onNodeWithText("250%").assertExists()
        onNodeWithContentDescription("IMG_2041.jpg").performMouseInput { doubleClick(center) }
        waitForIdle()
        onNodeWithText("100%").assertExists()
    }

    @Test
    fun keysZoomResetAndClose() = runComposeUiTest {
        val chatFiles = files()
        var closed = false
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalChatFiles provides chatFiles) {
                    ImageViewer(ViewerRequest(listOf(ViewerImage("art_1", "IMG_2041.jpg")), 0, target), onClose = { closed = true })
                }
            }
        }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription("IMG_2041.jpg")).fetchSemanticsNodes().isNotEmpty() }
        val viewer = onNodeWithText("1 of 1")
        viewer.performKeyInput { pressKey(Key.Equals) }
        onNodeWithText("150%").assertExists()
        viewer.performKeyInput { pressKey(Key.Equals) }
        onNodeWithText("200%").assertExists()
        viewer.performKeyInput { pressKey(Key.Minus) }
        onNodeWithText("150%").assertExists()
        viewer.performKeyInput { pressKey(Key.Zero) }
        onNodeWithText("100%").assertExists()
        viewer.performKeyInput { pressKey(Key.Escape) }
        assertEquals(true, closed)
    }

    private val pinch = TrackpadPinch()

    private fun ComposeUiTest.picture(): SemanticsNodeInteraction {
        val chatFiles = files()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalChatFiles provides chatFiles, LocalTrackpadPinch provides pinch) {
                    ImageViewer(ViewerRequest(listOf(ViewerImage("art_1", "IMG_2041.jpg"), ViewerImage("art_2", "IMG_2042.jpg")), 0, target), onClose = {})
                }
            }
        }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription("IMG_2041.jpg")).fetchSemanticsNodes().isNotEmpty() }
        return onNodeWithContentDescription("IMG_2041.jpg")
    }

    /** The picture's colour says which point of it shows at [at]: red from left to right, blue from top to bottom. */
    private fun SemanticsNodeInteraction.colorAt(at: Offset) = captureToImage().toPixelMap()[at.x.toInt(), at.y.toInt()]

    private fun near(a: Color, b: Color) = assertTrue(abs(a.red - b.red) < 0.02f && abs(a.blue - b.blue) < 0.02f, "$a is not $b")

    /** Near enough to the middle that the zoomed picture covers the window without being moved. */
    private val pointer = Offset(480f, 360f)

    @Test
    fun scrollingZoomsAroundThePointerAndADragMovesThePicture() = runComposeUiTest {
        val picture = picture()
        val before = picture.colorAt(pointer)
        picture.performMouseInput {
            moveTo(pointer)
            repeat(12) { scroll(-1f) }
        }
        waitForIdle()
        onNodeWithText("100%").assertDoesNotExist()
        near(before, picture.colorAt(pointer))
        // Zoomed in, the picture reaches every edge of the window, under the bars too.
        val shown = picture.captureToImage().toPixelMap()
        assertNotEquals(Color.Black, shown[0, shown.height / 2])
        assertNotEquals(Color.Black, shown[shown.width - 1, shown.height / 2])

        picture.performMouseInput {
            press()
            moveBy(Offset(30f, 0f))
            moveBy(Offset(30f, 0f))
            release()
        }
        waitForIdle()
        near(before, picture.colorAt(pointer + Offset(60f, 0f)))

        picture.performMouseInput { repeat(20) { scroll(1f) } }
        waitForIdle()
        onNodeWithText("100%").assertExists()
    }

    @Test
    fun aTrackpadPinchZoomsAroundThePointer() = runComposeUiTest {
        val picture = picture()
        val before = picture.colorAt(pointer)
        picture.performMouseInput { moveTo(pointer) }
        runOnIdle {
            pinch.zoomBy(1.5f)
            pinch.zoomBy(2f)
        }
        waitForIdle()
        onNodeWithText("300%").assertExists()
        near(before, picture.colorAt(pointer))
    }

    @Test
    fun aSidewaysScrollStillGoesToTheNextPicture() = runComposeUiTest {
        picture().performMouseInput {
            moveTo(pointer)
            repeat(20) { scroll(3f, ScrollWheel.Horizontal) }
        }
        waitForIdle()
        onNodeWithText("2 of 2").assertExists()
        onNodeWithText("100%").assertExists()
    }
}
