package com.nadi2.client.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * A small arc that turns while a step runs. It turns in the same frames as the bots at work
 * ([workingFrames]). Material's spinner asks for every frame the display has, and as a frame draws
 * the whole window, one of those would undo the bots' limit.
 */
@Composable
internal fun WorkingSpinner(size: Dp, color: Color, strokeWidth: Dp, modifier: Modifier = Modifier) {
    val clock = LocalAvatarClock.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var time by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(clock, lifecycle) {
        whileSeen(lifecycle) { workingFrames(clock) { time = it } }
    }
    Canvas(modifier.size(size).graphicsLayer()) {
        val stroke = strokeWidth.toPx()
        drawArc(
            color,
            startAngle = time.mod(TURN_MS) * 360f / TURN_MS,
            sweepAngle = SWEEP,
            useCenter = false,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(this.size.width - stroke, this.size.height - stroke),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

private const val TURN_MS = 1_000L
private const val SWEEP = 110f
