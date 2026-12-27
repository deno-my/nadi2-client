package com.nadi2.client.ui.files

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.max
import kotlin.math.min

/**
 * How a picture sits in the viewer. At [zoom] 1 it is as it opened: at its own size, or fitted to
 * [ViewerFrame.area], the space between the toolbar and the thumbnails, when it is larger than that.
 * Above 1 it may fill the whole window, edge to edge. [offset] moves its centre from the area's
 * centre, in window pixels.
 */
@Immutable
data class ViewerTransform(val zoom: Float = 1f, val offset: Offset = Offset.Zero) {
    val zoomed: Boolean get() = zoom > 1.001f
}

/**
 * The viewer's window and the part of it a fitted picture uses, for a picture of [image] pixels. At
 * 100% one of those is [point] window pixels: one point, as on the web.
 */
@Immutable
data class ViewerFrame(val window: Size, val area: Rect, val image: Size, val point: Float = 1f) {
    /** Window pixels per picture pixel at zoom 1: the whole picture fits the area, and none is drawn larger than it is. */
    val fit: Float
        get() = if (image.width <= 0f || image.height <= 0f) point else min(point, min(area.width / image.width, area.height / image.height)).coerceAtLeast(SMALLEST_FIT)

    /** How large the picture is drawn at [zoom], where 1 is its own size. */
    fun scale(zoom: Float): Float = zoom * fit / point

    /** The most it zooms in: [MAX_ZOOM] times, and always up to its own size and until it covers the window. */
    val maxZoom: Float
        get() = if (image.width <= 0f || image.height <= 0f) MAX_ZOOM else max(max(MAX_ZOOM, point / fit), max(window.width / image.width, window.height / image.height) / fit)

    /** The zoom at the next step above [zoom]. One that is hardly larger is passed over. */
    fun stepIn(zoom: Float): Float = (STEPS.firstOrNull { it > scale(zoom) * STEP_APART } ?: Float.MAX_VALUE).let { (it * point / fit).coerceAtMost(maxZoom) }

    /** The zoom at the next step below [zoom], down to how the picture opened. */
    fun stepOut(zoom: Float): Float = (STEPS.lastOrNull { it * STEP_APART < scale(zoom) } ?: 0f).let { (it * point / fit).coerceAtLeast(MIN_ZOOM) }

    /** The picture's size on screen at [transform]. */
    fun shown(transform: ViewerTransform): Size = Size(image.width * fit * transform.zoom, image.height * fit * transform.zoom)

    /** The picture's centre on screen at [transform]. */
    fun center(transform: ViewerTransform): Offset = area.center + transform.offset

    /** Where the picture is drawn on screen at [transform]. */
    fun bounds(transform: ViewerTransform): Rect = Rect(center(transform) - Offset(shown(transform).width / 2, shown(transform).height / 2), shown(transform))

    /**
     * [transform] with its zoom kept within [MIN_ZOOM] and [maxZoom] and the picture kept on
     * screen: a side wider than the window cannot leave a gap at its edges, and a side that fits
     * stays where the fitted picture was, moved only as far as it takes to stay inside the window.
     */
    fun clamp(transform: ViewerTransform): ViewerTransform {
        val zoom = transform.zoom.coerceIn(MIN_ZOOM, maxZoom)
        if (zoom <= 1.001f) return ViewerTransform()
        val size = shown(transform.copy(zoom = zoom))
        val base = area.center
        fun axis(want: Float, home: Float, shown: Float, window: Float): Float {
            val lo = min(shown / 2, window - shown / 2)
            val hi = max(shown / 2, window - shown / 2)
            return (if (shown <= window) home else want).coerceIn(lo, hi)
        }
        val wanted = base + transform.offset
        val x = axis(wanted.x, base.x, size.width, window.width)
        val y = axis(wanted.y, base.y, size.height, window.height)
        return ViewerTransform(zoom, Offset(x, y) - base)
    }

    /** [transform] zoomed to [zoom], keeping the picture's point under [focus] where it is. */
    fun zoomAt(transform: ViewerTransform, zoom: Float, focus: Offset): ViewerTransform = clamp(zoomFreely(transform, zoom, focus))

    /** As [zoomAt], wherever that puts the picture. */
    internal fun zoomFreely(transform: ViewerTransform, zoom: Float, focus: Offset): ViewerTransform {
        val target = zoom.coerceIn(MIN_ZOOM, maxZoom)
        val ratio = target / transform.zoom
        val center = center(transform)
        val moved = focus - (focus - center) * ratio
        return ViewerTransform(target, moved - area.center)
    }

    /** [transform] moved by [pan], kept on screen. */
    fun pan(transform: ViewerTransform, pan: Offset): ViewerTransform = clamp(transform.copy(offset = transform.offset + pan))

    companion object {
        const val MIN_ZOOM: Float = 1f
        const val MAX_ZOOM: Float = 8f

        /** Where a double tap or double click zooms to. */
        const val DOUBLE_TAP_ZOOM: Float = 2.5f

        /** The steps the zoom buttons and keys go through, as parts of the picture's own size. */
        val STEPS: List<Float> = listOf(0.1f, 0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 2.5f, 3f, 4f, 6f, 8f, 12f, 16f, 24f)

        private const val STEP_APART = 1.03f

        /** A window with no room for the picture still has a size to zoom from. */
        private const val SMALLEST_FIT = 0.001f
    }
}

/**
 * A zoom made of many small steps, by a scroll or a pinch. Until the picture covers the window it
 * has to stay centred, which moves the point under the pointer; carried from step to step, that
 * would grow with the zoom. So the place the steps ask for is kept here, and what shows follows
 * from it. It starts again from what shows once the pointer moves or the picture was moved.
 */
internal class StepZoom {
    private var asked = ViewerTransform()
    private var shown = ViewerTransform()
    private var at = Offset.Zero

    fun zoom(frame: ViewerFrame, current: ViewerTransform, factor: Float, focus: Offset): ViewerTransform {
        if (current != shown || (focus - at).getDistance() > SAME_PLACE) {
            asked = current
            at = focus
        }
        asked = frame.zoomFreely(asked, asked.zoom * factor, at)
        shown = frame.clamp(asked)
        if (!shown.zoomed) asked = shown
        return shown
    }

    private companion object {
        /** How far a resting pointer may wobble, in pixels. */
        const val SAME_PLACE = 4f
    }
}
