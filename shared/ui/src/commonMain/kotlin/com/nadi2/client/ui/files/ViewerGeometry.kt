package com.nadi2.client.ui.files

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.max
import kotlin.math.min

/**
 * How a picture sits in the viewer. At [zoom] 1 it fits [ViewerFrame.area], the space between the
 * toolbar and the thumbnails; above 1 it may fill the whole window, edge to edge. [offset] moves its
 * centre from the area's centre, in window pixels.
 */
@Immutable
data class ViewerTransform(val zoom: Float = 1f, val offset: Offset = Offset.Zero) {
    val zoomed: Boolean get() = zoom > 1.001f
}

/** The viewer's window and the part of it a fitted picture uses, for a picture of [image] pixels. */
@Immutable
data class ViewerFrame(val window: Size, val area: Rect, val image: Size) {
    /** Window pixels per picture pixel at zoom 1: the whole picture fits the area. */
    val fit: Float
        get() = if (image.width <= 0f || image.height <= 0f) 1f else min(area.width / image.width, area.height / image.height)

    /** The picture's size on screen at [transform]. */
    fun shown(transform: ViewerTransform): Size = Size(image.width * fit * transform.zoom, image.height * fit * transform.zoom)

    /** The picture's centre on screen at [transform]. */
    fun center(transform: ViewerTransform): Offset = area.center + transform.offset

    /** Where the picture is drawn on screen at [transform]. */
    fun bounds(transform: ViewerTransform): Rect = Rect(center(transform) - Offset(shown(transform).width / 2, shown(transform).height / 2), shown(transform))

    /**
     * [transform] with its zoom kept within [MIN_ZOOM] and [MAX_ZOOM] and the picture kept on
     * screen: a side wider than the window cannot leave a gap at its edges, and a side that fits
     * stays where the fitted picture was, moved only as far as it takes to stay inside the window.
     */
    fun clamp(transform: ViewerTransform): ViewerTransform {
        val zoom = transform.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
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
        val target = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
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

        /** The steps the zoom buttons and keys go through. */
        val STEPS: List<Float> = listOf(1f, 1.5f, 2f, 2.5f, 3f, 4f, 6f, 8f)

        /** The next step above [zoom]. */
        fun stepIn(zoom: Float): Float = STEPS.firstOrNull { it > zoom + 0.01f } ?: MAX_ZOOM

        /** The next step below [zoom]. */
        fun stepOut(zoom: Float): Float = STEPS.lastOrNull { it < zoom - 0.01f } ?: MIN_ZOOM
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
