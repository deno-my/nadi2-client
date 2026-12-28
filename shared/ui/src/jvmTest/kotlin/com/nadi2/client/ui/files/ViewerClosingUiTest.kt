package com.nadi2.client.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.ui.PlaceAction
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation

/**
 * Closing the viewer from the empty space on a computer and with a swipe up or down on a phone. The
 * window is 1024 by 768 at one pixel a point, and the red pictures are four times as wide as high.
 */
@OptIn(ExperimentalTestApi::class)
class ViewerClosingUiTest {
    private enum class Load { DONE, NEVER, FAILS }

    private var open by mutableStateOf(true)
    private var closes = 0
    private var clicksUnder by mutableIntStateOf(0)

    private val png = ByteArrayOutputStream().also {
        val image = BufferedImage(800, 200, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 800) for (y in 0 until 200) image.setRGB(x, y, 0xFF0000)
        ImageIO.write(image, "png", it)
    }.toByteArray()

    private fun files(load: Load) = ChatFiles(
        ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
            when (load) {
                Load.NEVER -> awaitCancellation()
                Load.FAILS -> Nadi2Result.Failure(Nadi2Error.Unexpected("no"))
                Load.DONE -> {
                    onChunk(png, png.size)
                    Nadi2Result.Success("image/png")
                }
            }
        }),
    )

    private fun ComposeUiTest.viewer(form: Nadi2FormFactor, load: Load = Load.DONE, still: Boolean = false, start: Int = 1) {
        val chatFiles = files(load)
        val images = (1..3).map { ViewerImage("art_$it", "p$it.png", "Aina, today 09:30") }
        val request = ViewerRequest(images, start, ChatTarget(botId = "b1"), more = { listOf(PlaceAction("Mark", Nadi2Icons.Pencil) {}) })
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = still) {
                CompositionLocalProvider(LocalChatFiles provides chatFiles) {
                    Box(Modifier.fillMaxSize().background(Color.White).clickable { clicksUnder++ })
                    if (open) {
                        ImageViewer(request, onClose = {
                            closes++
                            open = false
                        })
                    }
                }
            }
        }
        val awaited = when (load) {
            Load.DONE -> "p${start + 1}.png"
            Load.FAILS -> RETRY
            Load.NEVER -> return waitForIdle()
        }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription(awaited)).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun ComposeUiTest.clickAt(x: Float, y: Float) {
        onRoot().performMouseInput { click(Offset(x, y)) }
        waitForIdle()
    }

    private fun ComposeUiTest.touch(block: TouchInjectionScope.() -> Unit) {
        onNodeWithContentDescription("p2.png").performTouchInput(block)
        waitForIdle()
    }

    /** The retry of the picture that shows, between those of the pages beside it. */
    private fun ComposeUiTest.retry() = onAllNodes(hasContentDescription(RETRY))[1]

    private fun assertOpen(why: String? = null) = assertEquals(0, closes, why)

    private fun assertClosedOnce() {
        assertEquals(1, closes)
        assertEquals(0, clicksUnder, "nothing under the viewer is pressed")
    }

    // A computer. The picture shows at its own size, from 112 to 912 across and from 274 to 474 down.

    private fun closesFrom(x: Float, y: Float) = runComposeUiTest {
        viewer(Nadi2FormFactor.DESKTOP)
        clickAt(x, y)
        assertClosedOnce()
    }

    @Test
    fun aClickAboveThePictureCloses() = closesFrom(500f, 200f)

    @Test
    fun aClickBelowThePictureCloses() = closesFrom(500f, 560f)

    @Test
    fun aClickBesideThePictureCloses() = closesFrom(80f, 300f)

    @Test
    fun aClickJustOutsideThePictureCloses() = closesFrom(500f, 267f)

    @Test
    fun aClickBesideTheStripCloses() = closesFrom(100f, 730f)

    @Test
    fun theCloseDoesNotWaitForASecondClick() = runComposeUiTest {
        viewer(Nadi2FormFactor.DESKTOP)
        mainClock.autoAdvance = false
        onRoot().performMouseInput {
            moveTo(Offset(500f, 200f))
            press()
        }
        assertOpen("a press alone")
        onRoot().performMouseInput { release() }
        assertEquals(1, closes)
    }

    @Test
    fun aClickOnThePictureDoesNotCloseAndADoubleClickZooms() = runComposeUiTest {
        viewer(Nadi2FormFactor.DESKTOP)
        clickAt(500f, 370f)
        clickAt(116f, 277f)
        mainClock.advanceTimeBy(1_000)
        assertOpen()
        onRoot().performMouseInput { doubleClick(Offset(500f, 370f)) }
        waitForIdle()
        onNodeWithText("250%").assertExists()
        assertOpen()
    }

    @Test
    fun zoomedInAClickOnEmptySpaceDoesNotClose() = runComposeUiTest {
        viewer(Nadi2FormFactor.DESKTOP)
        onNodeWithContentDescription("Zoom in").performClick()
        clickAt(500f, 150f)
        clickAt(500f, 370f)
        mainClock.advanceTimeBy(1_000)
        assertOpen()
        onNodeWithText("150%").assertExists()
        // A double click there fits the picture, and its second click does not close either.
        onRoot().performMouseInput { doubleClick(Offset(500f, 150f)) }
        waitForIdle()
        onNodeWithText("100%").assertExists()
        assertOpen()
    }

    @Test
    fun aDragDoesNotClose() = runComposeUiTest {
        viewer(Nadi2FormFactor.DESKTOP)
        fun drag(from: Offset, to: Offset) {
            onRoot().performMouseInput {
                moveTo(from)
                press()
                moveTo((from + to) / 2f)
                moveTo(to)
                release()
            }
            // Long enough that the next press is no double click.
            mainClock.advanceTimeBy(1_000)
            waitForIdle()
            assertOpen("from $from to $to")
        }
        drag(Offset(500f, 300f), Offset(500f, 200f))
        drag(Offset(500f, 200f), Offset(500f, 300f))
        drag(Offset(300f, 200f), Offset(500f, 200f))
        onNodeWithContentDescription("Zoom in").performClick()
        drag(Offset(500f, 370f), Offset(500f, 100f))
        onNodeWithText("150%").assertExists()
    }

    @Test
    fun anotherMouseButtonDoesNotClose() = runComposeUiTest {
        viewer(Nadi2FormFactor.DESKTOP)
        onRoot().performMouseInput { click(Offset(500f, 200f), MouseButton.Secondary) }
        waitForIdle()
        assertOpen()
    }

    @Test
    fun theBarTheArrowsAndTheStripDoNotClose() = runComposeUiTest {
        viewer(Nadi2FormFactor.DESKTOP)
        fun bounds(name: String) = onNodeWithContentDescription(name).fetchSemanticsNode().boundsInRoot
        // Off while the picture fits.
        bounds("Zoom out").center.let { clickAt(it.x, it.y) }
        assertOpen("zoom out")
        for (text in listOf("p2.png", "2 of 3", "100%", "Mark")) {
            onNodeWithText(text).fetchSemanticsNode().boundsInRoot.center.let { clickAt(it.x, it.y) }
            assertOpen(text)
        }
        // The gaps between the buttons and right around them.
        val mark = onNodeWithText("Mark").fetchSemanticsNode().boundsInRoot
        val copy = onNodeWithText("Copy image").fetchSemanticsNode().boundsInRoot
        val save = onNodeWithText("Download").fetchSemanticsNode().boundsInRoot
        val close = bounds("Close")
        for ((what, x, y) in listOf(
            Triple("after Zoom in", bounds("Zoom in").right + 8f, close.center.y),
            Triple("between Mark and Copy image", (mark.right + copy.left) / 2f, close.center.y),
            Triple("before Close", close.left - 8f, close.center.y),
            Triple("after Close", close.right + 8f, close.center.y),
            Triple("over Close", close.center.x, close.top - 6f),
            Triple("under Download", save.center.x, close.bottom + 6f),
        )) {
            clickAt(x, y)
            assertOpen(what)
        }

        onNodeWithContentDescription("Previous picture").performClick()
        waitForIdle()
        onNodeWithText("1 of 3").assertExists()
        onNodeWithContentDescription("Next picture").performClick()
        waitForIdle()
        onNodeWithText("2 of 3").assertExists()
        onNodeWithContentDescription("Show picture 3").performClick()
        waitForIdle()
        onNodeWithText("3 of 3").assertExists()
        // Between two pictures of the strip.
        val first = bounds("Show picture 1")
        clickAt((first.right + bounds("Show picture 2").left) / 2f, first.center.y)
        assertOpen()
        onNodeWithText("3 of 3").assertExists()
    }

    @Test
    fun saveAndItsNoticeDoNotClose() = runComposeUiTest {
        // What Download does with a picture it cannot read: a notice, and no window of the system.
        viewer(Nadi2FormFactor.DESKTOP, Load.FAILS)
        onNodeWithText("Download").performClick()
        val notice = "p2.png"
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(notice, substring = true)).fetchSemanticsNodes().size == 2 }
        val box = onAllNodes(hasText(notice, substring = true)).fetchSemanticsNodes().maxBy { it.boundsInRoot.top }.boundsInRoot
        clickAt(box.center.x, box.center.y)
        assertOpen()
    }

    @Test
    fun aPictureThatIsLoadingClosesFromAnywhere() = runComposeUiTest {
        viewer(Nadi2FormFactor.DESKTOP, Load.NEVER)
        clickAt(500f, 300f)
        assertClosedOnce()
    }

    @Test
    fun aPictureThatFailedClosesButNotFromItsRetry() = runComposeUiTest {
        viewer(Nadi2FormFactor.DESKTOP, Load.FAILS)
        retry().performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasContentDescription(RETRY)).fetchSemanticsNodes().isNotEmpty() }
        assertOpen()
        clickAt(500f, 200f)
        assertClosedOnce()
    }

    @Test
    fun escapeAndTheCloseButtonStillClose() = runComposeUiTest {
        viewer(Nadi2FormFactor.DESKTOP)
        onNodeWithText("2 of 3").performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertClosedOnce()
        open = true
        waitForIdle()
        onNodeWithContentDescription("Close").performClick()
        assertEquals(2, closes)
    }

    // A phone

    private fun TouchInjectionScope.drag(by: Offset, steps: Int = 20, lift: Boolean = true) {
        down(center)
        repeat(steps) { moveBy(by / steps.toFloat()) }
        if (lift) {
            // Held still, so it is no flick.
            repeat(10) { moveBy(Offset.Zero, delayMillis = 30) }
            up()
        }
    }

    @Test
    fun aSwipeDownCloses() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        touch { drag(Offset(0f, 200f)) }
        assertClosedOnce()
    }

    @Test
    fun aSwipeUpCloses() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        touch { drag(Offset(0f, -200f)) }
        assertClosedOnce()
    }

    @Test
    fun aQuickFlickClosesFromAShortWay() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        touch { swipe(center, center + Offset(0f, 90f), durationMillis = 50) }
        assertClosedOnce()
    }

    @Test
    fun aShortSwipeSpringsBack() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        val before = onRoot().captureToImage().toPixelMap()
        touch { drag(Offset(0f, 100f)) }
        assertOpen()
        assertTrue(before.buffer.contentEquals(onRoot().captureToImage().toPixelMap().buffer), "all is as it was")
    }

    @Test
    fun aFlickBackKeepsItOpen() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        touch {
            drag(Offset(0f, 220f), lift = false)
            repeat(5) { moveBy(Offset(0f, -16f), delayMillis = 10) }
            up()
        }
        assertOpen()
    }

    @Test
    fun thePictureFollowsTheFingerAndTheBlackAndTheControlsFade() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        val before = onRoot().captureToImage().toPixelMap()
        fun top(pixels: PixelMap) = (0 until pixels.height).first { y -> pixels[600, y].let { it.red > 0.9f && it.green < 0.1f } }
        assertEquals(0f, before[5, 100].red)
        touch { drag(Offset(0f, 120f), lift = false) }
        val during = onRoot().captureToImage().toPixelMap()
        // It starts to move past the touch slop.
        assertTrue(top(during) - top(before) in 90..120, "${top(during) - top(before)}")
        assertTrue(during[5, 100].red in 0.1f..0.5f, "${during[5, 100]}")
        // The white close button over the black: they get closer as both fade.
        fun contrast(p: PixelMap) = (8..52).maxOf { x -> (6..50).maxOf { y -> p[x, y].green } } - p[5, 100].green
        assertTrue(contrast(during) < contrast(before) * 0.7f, "${contrast(during)} of ${contrast(before)}")
        touch { up() }
    }

    @Test
    fun aSidewaysSwipeGoesToTheNextPictureOnly() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        touch { swipeLeft() }
        onNodeWithText("3 of 3").assertExists()
        assertOpen()
    }

    @Test
    fun aSwipeKeepsTheDirectionItStartedWith() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        // Sideways first, then far down.
        touch {
            down(center)
            repeat(5) { moveBy(Offset(-20f, 2f)) }
            repeat(20) { moveBy(Offset(0f, 15f)) }
            repeat(10) { moveBy(Offset.Zero, delayMillis = 30) }
            up()
        }
        assertOpen()
        onNodeWithText("2 of 3").assertExists()
        // Down first, then far to the side and back up.
        touch {
            down(center)
            repeat(5) { moveBy(Offset(2f, 10f)) }
            repeat(20) { moveBy(Offset(-40f, 0f)) }
            up()
        }
        assertOpen()
        onNodeWithText("2 of 3").assertExists()
    }

    @Test
    fun zoomedInADragOnlyMovesThePicture() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        touch {
            click(center)
            advanceEventTime(80)
            click(center)
        }
        onNodeWithText(FIT).assertExists()
        touch { drag(Offset(0f, 300f)) }
        touch { drag(Offset(0f, -300f)) }
        touch { swipe(center, center + Offset(0f, 250f), durationMillis = 50) }
        assertOpen()
        onNodeWithText(FIT).assertExists()
    }

    @Test
    fun aPinchZoomsAndDoesNotClose() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        // Up and down, as a swipe goes.
        touch { pinch(center - Offset(0f, 40f), center - Offset(0f, 200f), center + Offset(0f, 40f), center + Offset(0f, 200f)) }
        onNodeWithText(FIT).assertExists()
        assertOpen()
    }

    @Test
    fun aSecondFingerEndsTheSwipe() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        val before = onRoot().captureToImage().toPixelMap()
        touch {
            drag(Offset(0f, 200f), lift = false)
            down(1, center + Offset(200f, 0f))
            up(1)
            // The first finger goes on, and moves neither the picture nor the pages.
            repeat(20) { moveBy(0, Offset(-10f, 10f)) }
            up(0)
        }
        assertOpen()
        onNodeWithText("2 of 3").assertExists()
        assertTrue(before.buffer.contentEquals(onRoot().captureToImage().toPixelMap().buffer), "all is as it was")
    }

    @Test
    fun withReduceMotionItClosesAtOnce() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH, still = true)
        mainClock.autoAdvance = false
        onNodeWithContentDescription("p2.png").performTouchInput { drag(Offset(0f, 200f)) }
        assertEquals(1, closes)
    }

    @Test
    fun aTapOnEmptySpaceDoesNotCloseOnAPhone() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        touch { click(Offset(500f, 120f)) }
        mainClock.advanceTimeBy(1_000)
        assertOpen()
    }

    @Test
    fun aSwipeClosesWhileThePictureFailedAndTheRetryStillWorks() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH, Load.FAILS)
        retry().performTouchInput { click() }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasContentDescription(RETRY)).fetchSemanticsNodes().isNotEmpty() }
        assertOpen()
        retry().performTouchInput { drag(Offset(0f, 200f)) }
        waitForIdle()
        assertClosedOnce()
    }

    @Test
    fun theStripAndTheButtonsStillWorkOnAPhone() = runComposeUiTest {
        viewer(Nadi2FormFactor.TOUCH)
        onNodeWithContentDescription("Show picture 1").performTouchInput { click() }
        waitForIdle()
        onNodeWithText("1 of 3").assertExists()
        assertOpen()
        onNodeWithContentDescription("Close").performTouchInput { click() }
        waitForIdle()
        assertClosedOnce()
    }

    @Test
    fun theReleaseDecidesByDistanceAndByFlick() {
        assertTrue(closesOnRelease(120.dp, 0.dp) && closesOnRelease((-120).dp, 0.dp))
        assertFalse(closesOnRelease(119.dp, 0.dp) || closesOnRelease((-119).dp, 0.dp))
        assertTrue(closesOnRelease(20.dp, 801.dp) && closesOnRelease((-20).dp, (-801).dp))
        assertFalse(closesOnRelease(300.dp, (-801).dp) || closesOnRelease((-300).dp, 801.dp))
        assertFalse(closesOnRelease(20.dp, 799.dp) || closesOnRelease(0.dp, 0.dp))
    }

    private companion object {
        const val RETRY = "Picture did not load. Tap to try again"
        const val FIT = "Double tap to fit"
    }
}
