package com.nadi2.client.ui.files

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ViewerGeometryTest {
    /** A 1200 by 800 window with a 64-point bar on top and 100 at the bottom; a 1600 by 1000 picture. */
    private val frame = ViewerFrame(Size(1200f, 800f), Rect(0f, 64f, 1200f, 700f), Size(1600f, 1000f))

    private fun near(expected: Float, actual: Float) = assertTrue(abs(expected - actual) < 0.5f, "expected $expected, got $actual")

    @Test
    fun atFitThePictureSitsWholeBetweenTheBars() {
        val bounds = frame.bounds(ViewerTransform())
        near(0.636f * 1600f, bounds.width) // 636 / 1000 is the tighter side
        assertTrue(bounds.top >= 64f && bounds.bottom <= 700f)
        near(frame.area.center.x, bounds.center.x)
        near(frame.area.center.y, bounds.center.y)
    }

    @Test
    fun zoomedInThePictureFillsTheWholeWindowWithNoGaps() {
        val zoomed = frame.zoomAt(ViewerTransform(), 2.5f, Offset(100f, 100f))
        val bounds = frame.bounds(zoomed)
        assertTrue(bounds.left <= 0f && bounds.top <= 0f, "no gap at the top left: $bounds")
        assertTrue(bounds.right >= 1200f && bounds.bottom >= 800f, "no gap at the bottom right: $bounds")
    }

    @Test
    fun zoomKeepsThePointUnderTheFingerInPlace() {
        val focus = Offset(700f, 400f)
        val before = frame.bounds(ViewerTransform())
        val u = (focus.x - before.left) / before.width
        val zoomed = frame.zoomAt(ViewerTransform(), 2f, focus)
        val after = frame.bounds(zoomed)
        near(focus.x, after.left + u * after.width)
    }

    /** Many small steps end where one large step does, though at first the picture has to stay centred. */
    @Test
    fun aZoomInSmallStepsKeepsThePointUnderThePointerToo() {
        val focus = Offset(400f, 450f)
        val before = frame.bounds(ViewerTransform())
        val u = (focus.x - before.left) / before.width
        val v = (focus.y - before.top) / before.height
        val steps = StepZoom()
        var shown = ViewerTransform()
        repeat(12) { shown = steps.zoom(frame, shown, 1.12f, focus) }
        val after = frame.bounds(shown)
        near(focus.x, after.left + u * after.width)
        near(focus.y, after.top + v * after.height)
        // And back out, it fits again.
        repeat(20) { shown = steps.zoom(frame, shown, 1 / 1.12f, focus) }
        assertEquals(ViewerTransform(), shown)
    }

    @Test
    fun movingThePointerOrThePictureStartsAZoomFromWhatShows() {
        val steps = StepZoom()
        var shown = ViewerTransform()
        repeat(12) { shown = steps.zoom(frame, shown, 1.12f, Offset(400f, 450f)) }
        val dragged = frame.pan(shown, Offset(-50f, 20f))
        val focus = Offset(800f, 300f)
        val before = frame.bounds(dragged)
        val after = frame.bounds(steps.zoom(frame, dragged, 1.3f, focus))
        near(focus.x, after.left + (focus.x - before.left) / before.width * after.width)
    }

    @Test
    fun panStopsAtTheEdges() {
        val zoomed = frame.zoomAt(ViewerTransform(), 3f, frame.area.center)
        val far = frame.pan(zoomed, Offset(10_000f, 10_000f))
        val bounds = frame.bounds(far)
        near(0f, bounds.left)
        near(0f, bounds.top)
    }

    @Test
    fun zoomStaysWithinItsLimitsAndBackToOneResets() {
        assertEquals(frame.maxZoom, frame.zoomAt(ViewerTransform(), 50f, Offset.Zero).zoom)
        assertEquals(ViewerTransform(), frame.zoomAt(ViewerTransform(3f, Offset(40f, 10f)), 0.2f, Offset.Zero))
        assertEquals(ViewerTransform(), frame.pan(ViewerTransform(), Offset(300f, 0f)))
    }

    /** On a screen of two pixels to a point: a 64 by 64 icon, and the 1600 by 1000 picture of the others. */
    private val icon = ViewerFrame(Size(2400f, 1600f), Rect(0f, 128f, 2400f, 1400f), Size(64f, 64f), point = 2f)

    @Test
    fun aSmallPictureOpensAtItsOwnSizeAndNoLarger() {
        val bounds = icon.bounds(ViewerTransform())
        near(128f, bounds.width) // 64 points
        near(128f, bounds.height)
        near(icon.area.center.x, bounds.center.x)
        near(icon.area.center.y, bounds.center.y)
        assertEquals(1f, icon.scale(1f))
        // One that just fits is not enlarged to the edges either.
        val near = ViewerFrame(Size(1200f, 800f), Rect(0f, 64f, 1200f, 700f), Size(1100f, 500f))
        assertEquals(1f, near.scale(1f))
    }

    @Test
    fun aLargePictureSaysHowMuchOfItsOwnSizeItOpenedAt() {
        near(63.6f, frame.scale(1f) * 100)
        // The same on a screen of two pixels to a point.
        val dense = ViewerFrame(Size(2400f, 1600f), Rect(0f, 128f, 2400f, 1400f), Size(1600f, 1000f), point = 2f)
        near(63.6f, dense.scale(1f) * 100)
    }

    @Test
    fun aSmallPictureZoomsUntilItFillsTheWindow() {
        val zoomed = icon.zoomAt(ViewerTransform(), 1_000f, icon.area.center)
        val bounds = icon.bounds(zoomed)
        assertTrue(bounds.left <= 0.5f && bounds.top <= 0.5f && bounds.right >= 2399.5f && bounds.bottom >= 1599.5f, "$bounds")
    }

    @Test
    fun aHugePictureCanBeSeenAtItsOwnSize() {
        val huge = ViewerFrame(Size(1200f, 800f), Rect(0f, 64f, 1200f, 700f), Size(24_000f, 16_000f))
        assertTrue(huge.scale(huge.maxZoom) >= 1f)
    }

    @Test
    fun aWindowWithNoRoomStillHasAZoom() {
        val none = ViewerFrame(Size(80f, 60f), Rect(96f, 76f, -16f, -36f), Size(1600f, 1000f))
        assertTrue(none.maxZoom >= ViewerFrame.MIN_ZOOM)
        none.zoomAt(ViewerTransform(), 2f, Offset.Zero)
    }

    private fun percent(frame: ViewerFrame, zoom: Float) = (frame.scale(zoom) * 100).roundToInt()

    @Test
    fun theStepsArePartsOfThePicturesOwnSize() {
        // Opened at 64%.
        val up = generateSequence(1f) { frame.stepIn(it) }.take(5).toList()
        assertEquals(listOf(64, 75, 100, 150, 200), up.map { percent(frame, it) })
        val down = generateSequence(up.last()) { frame.stepOut(it) }.take(6).toList()
        assertEquals(listOf(200, 150, 100, 75, 64, 64), down.map { percent(frame, it) })
        assertEquals(1f, down.last())

        assertEquals(listOf(100, 150, 200), generateSequence(1f) { icon.stepIn(it) }.take(3).map { percent(icon, it) }.toList())
        assertEquals(1f, icon.stepOut(1f))
        assertEquals(icon.maxZoom, icon.stepIn(icon.maxZoom))
    }

    @Test
    fun fileNamesAreMadeSafe() {
        assertEquals("passwd", safeFileName("../../etc/passwd"))
        assertEquals("plan.pdf", safeFileName("C:\\\\Users\\\\x\\\\plan.pdf"))
        assertEquals("file", safeFileName("..."))
        assertEquals("ab.png", safeFileName("a\u0000b.png"))
    }
}
