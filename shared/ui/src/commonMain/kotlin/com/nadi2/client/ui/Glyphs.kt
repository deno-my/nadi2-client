package com.nadi2.client.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * The few line icons the first screens need, drawn here so the app needs no icon font or
 * icon library. Each is drawn on a 24-unit grid.
 */

@Composable
fun MenuGlyph(color: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 24f
        val stroke = 1.8f * u
        for (y in listOf(7f, 12f, 17f)) {
            drawLine(color, Offset(4f * u, y * u), Offset(20f * u, y * u), stroke, StrokeCap.Round)
        }
    }
}

@Composable
fun ComposeGlyph(color: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 24f
        val path = Path().apply {
            moveTo(15.5f * u, 4.5f * u)
            lineTo(19.5f * u, 8.5f * u)
            lineTo(9f * u, 19f * u)
            lineTo(4.5f * u, 19.5f * u)
            lineTo(5f * u, 15f * u)
            close()
        }
        drawPath(path, color, style = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun SearchGlyph(color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 24f
        drawCircle(color, radius = 6.5f * u, center = Offset(10.5f * u, 10.5f * u), style = Stroke(2f * u))
        drawLine(color, Offset(15.5f * u, 15.5f * u), Offset(20f * u, 20f * u), 2f * u, StrokeCap.Round)
    }
}

@Composable
fun PinGlyph(color: Color, modifier: Modifier = Modifier, size: Dp = 12.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 24f
        drawRoundRect(color, Offset(8f * u, 3f * u), Size(8f * u, 9f * u), CornerRadius(2f * u))
        drawLine(color, Offset(5f * u, 12.5f * u), Offset(19f * u, 12.5f * u), 2.2f * u, StrokeCap.Round)
        drawLine(color, Offset(12f * u, 12.5f * u), Offset(12f * u, 21f * u), 2.2f * u, StrokeCap.Round)
    }
}
