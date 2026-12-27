package com.nadi2.client.ui.chat

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.nadi2.client.data.thread.MarkPoint
import com.nadi2.client.data.thread.PictureMark
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Marks are drawn into the picture, so they keep one colour whatever the app's theme: the brightest red on which a white number has 4.5:1. */
internal val MarkRed = Color(0xFFE91D19)

private fun MarkPoint.on(size: Size) = Offset(x * size.width, y * size.height)

/**
 * Where the numbers of [marks] stand on a picture of [size], as circles of [radius]: at each mark's
 * own place, kept inside the picture and clear of the ones before it.
 */
internal fun markBadges(marks: List<PictureMark>, size: Size, radius: Float): List<Offset> {
    fun inside(at: Offset) = Offset(
        at.x.coerceIn(min(radius, size.width / 2), max(size.width - radius, size.width / 2)),
        at.y.coerceIn(min(radius, size.height / 2), max(size.height - radius, size.height / 2)),
    )
    val placed = ArrayList<Offset>(marks.size)
    for (mark in marks) {
        var at = inside(mark.anchor.on(size))
        var tries = 2 * placed.size + 1
        while (tries-- > 0 && placed.any { hypot(it.x - at.x, it.y - at.y) < radius * 1.6f }) {
            val beside = at.x + radius * 1.8f
            at = inside(if (beside > size.width - radius) Offset(radius, at.y + radius * 1.8f) else Offset(beside, at.y))
        }
        placed += at
    }
    return placed
}

/** Draws [marks] over the whole of this area, in red [line] wide with a white edge, each with its number. */
internal fun DrawScope.drawMarks(marks: List<PictureMark>, line: Float, radius: Float, measurer: TextMeasurer) {
    val shapes = Path()
    for (mark in marks) when (mark) {
        is PictureMark.Line -> mark.points.forEachIndexed { i, point -> point.on(size).let { if (i == 0) shapes.moveTo(it.x, it.y) else shapes.lineTo(it.x, it.y) } }
        is PictureMark.Box -> shapes.addRect(Rect(mark.start.on(size), mark.end.on(size)))
        is PictureMark.Pin -> Unit
    }
    fun round(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(shapes, Color.White, style = round(line * 2))
    drawPath(shapes, MarkRed, style = round(line))
    markBadges(marks, size, radius).forEachIndexed { i, at ->
        (marks[i] as? PictureMark.Pin)?.let { pin ->
            drawCircle(Color.White, line * 1.45f, pin.at.on(size))
            drawCircle(MarkRed, line * 1.2f, pin.at.on(size))
        }
        drawCircle(Color.White, radius, at)
        drawCircle(MarkRed, radius * 0.84f, at)
        val number = measurer.measure("${i + 1}", TextStyle(color = Color.White, fontSize = (radius).toSp(), fontWeight = FontWeight.Bold))
        drawText(number, topLeft = at - Offset(number.size.width / 2f, number.size.height / 2f))
    }
}

/** A copy of [picture] with [marks] drawn in. The lines are as wide for its size as the server's are. */
internal fun markedCopy(picture: ImageBitmap, marks: List<PictureMark>, measurer: TextMeasurer): ImageBitmap {
    val copy = ImageBitmap(picture.width, picture.height)
    val size = Size(picture.width.toFloat(), picture.height.toFloat())
    val line = max(3f, min(size.width, size.height) / 150f)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(copy), size) {
        drawImage(picture)
        drawMarks(marks, line, line * 4, measurer)
    }
    return copy
}
