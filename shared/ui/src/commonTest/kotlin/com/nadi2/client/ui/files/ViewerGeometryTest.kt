package com.nadi2.client.ui.files

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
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
        assertEquals(ViewerFrame.MAX_ZOOM, frame.zoomAt(ViewerTransform(), 50f, Offset.Zero).zoom)
        assertEquals(ViewerTransform(), frame.zoomAt(ViewerTransform(3f, Offset(40f, 10f)), 0.2f, Offset.Zero))
        assertEquals(ViewerTransform(), frame.pan(ViewerTransform(), Offset(300f, 0f)))
    }

    @Test
    fun stepsGoUpAndDown() {
        assertEquals(1.5f, ViewerFrame.stepIn(1f))
        assertEquals(2.5f, ViewerFrame.stepIn(2.2f))
        assertEquals(1f, ViewerFrame.stepOut(1.5f))
        assertEquals(ViewerFrame.MAX_ZOOM, ViewerFrame.stepIn(8f))
        assertEquals(ViewerFrame.MIN_ZOOM, ViewerFrame.stepOut(1f))
    }

    @Test
    fun fileNamesAreMadeSafe() {
        assertEquals("passwd", safeFileName("../../etc/passwd"))
        assertEquals("plan.pdf", safeFileName("C:\\\\Users\\\\x\\\\plan.pdf"))
        assertEquals("file", safeFileName("..."))
        assertEquals("ab.png", safeFileName("a\u0000b.png"))
    }
}
