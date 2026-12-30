package com.nadi2.client.ui.bots

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.exp
import kotlin.math.pow

/*
 * Ported to Kotlin and changed from Botijo 0.2.0, which is under the MIT License.
 * Copyright (c) 2026 Sergio Zamarro. The full licence text is in NOTICE.
 */

/** The canvas a bot is drawn on, in its own units. */
internal const val BOT_CANVAS = 100f

/** How far past its canvas a moving bot may go, on each side, in its own units: a jump, a lean, long ears. */
internal const val BOT_MARGIN = 30f

/**
 * Draws a [BotFrame] in [tones]. A [small] one has two plain strokes for its light and shade, where a
 * larger one has enough of them, each a little wider and fainter, to look blurred. No blur is asked
 * of the system: some have none, and it costs more than the strokes.
 */
internal class BotPainter(tones: BotTones, private val small: Boolean, private val finish: BotFinish = BotFinish.Gloss) {
    private val ink = tones.ink
    private val body = Brush.radialGradient(
        0f to tones.lit.copy(alpha = finish.lit), 0.5f to tones.base.copy(alpha = finish.base), 1f to tones.deep.copy(alpha = finish.deep),
        center = Offset(34f, 24f), radius = 72f,
    )
    private val shade = along(0f to tones.rim.copy(alpha = 0.85f), 0.36f to tones.rim.copy(alpha = 0f), 0.42f to tones.dark.copy(alpha = 0f), 0.9f to tones.dark)
    private val edge = along(0f to tones.rim, 0.33f to tones.rim.copy(alpha = 0f), 0.5f to tones.glow.copy(alpha = 0f), 0.9f to tones.glow)
    private val light = Brush.radialGradient(0f to tones.rim.copy(alpha = 0.9f), 1f to tones.rim.copy(alpha = 0f), center = Offset(50f, 52f), radius = 46f)

    private val skin = Path()
    private val streak = Path()
    private val eyes = arrayOf(Path(), Path())

    /**
     * Draws [frame] with its canvas at the drawing's size. A sweep of light has crossed [gleam] of
     * the body. On a clean picture ([clean]) nothing is under the bot, so its lights need no layer of their own.
     */
    fun DrawScope.paint(frame: BotFrame, gleam: Double = 0.0, clean: Boolean = false) {
        curve(skin, frame.skin)
        curve(streak, frame.streak)
        for (side in 0..1) if (frame.eyeShown[side]) curve(eyes[side], frame.eyes[side])
        val unit = size.minDimension / BOT_CANVAS
        withTransform({
            scale(unit, unit, Offset.Zero)
            translate(frame.x.toFloat(), frame.y.toFloat())
        }) {
            if (clean) shapeUp(frame, gleam) else drawIntoCanvas { canvas ->
                canvas.saveLayer(skin.getBounds().inflate(1f), LAYER)
                shapeUp(frame, gleam)
                canvas.restore()
            }
            if (finish.polish > 0f) polish(frame)
            for (side in 0..1) if (frame.eyeShown[side]) drawPath(eyes[side], ink)
            for (side in 0..1) {
                val width = frame.sparks[side * 4 + 2].toFloat()
                val height = frame.sparks[side * 4 + 3].toFloat()
                if (!frame.eyeShown[side] || width <= 0f) continue
                drawOval(Color.White, Offset(frame.sparks[side * 4].toFloat() - width, frame.sparks[side * 4 + 1].toFloat() - height), Size(width * 2, height * 2), alpha = 0.95f)
            }
        }
    }

    /** The body, and on nothing but the body its light and shade. */
    private fun DrawScope.shapeUp(frame: BotFrame, gleam: Double) {
        drawPath(skin, body)
        if (finish.rim <= 0f) return
        if (frame.glow > 0) drawRect(light, Offset.Zero, Size(BOT_CANVAS, BOT_CANVAS), alpha = frame.glow.toFloat(), blendMode = BlendMode.SrcAtop)
        if (small) {
            drawPath(skin, shade, alpha = finish.rim * 0.6f, style = SMALL_SHADE, blendMode = BlendMode.SrcAtop)
            drawPath(skin, edge, alpha = finish.edge * 0.7f, style = SMALL_EDGE, blendMode = BlendMode.SrcAtop)
        } else {
            for (fold in SHADE) drawPath(skin, shade, alpha = finish.rim * fold.alpha, style = fold.stroke, blendMode = BlendMode.SrcAtop)
            for (fold in EDGE) drawPath(skin, edge, alpha = finish.edge * fold.alpha, style = fold.stroke, blendMode = BlendMode.SrcAtop)
        }
        if (gleam > 0 && gleam < 1) withTransform({ translate((gleam * SWEEP).toFloat(), 0f) }) {
            drawPath(GleamPath, GLEAM, alpha = 0.55f, blendMode = BlendMode.SrcAtop)
        }
    }

    private fun DrawScope.polish(frame: BotFrame) {
        // The reflection's light follows its own box, so it is drawn in a box of one by one that is stretched to it.
        val box = streak.getBounds()
        withTransform({
            translate(box.left, box.top)
            scale(box.width, box.height, Offset.Zero)
        }) {
            drawPath(unitStreak.also { unit(it, frame.streak, box) }, REFLECTION, alpha = finish.polish)
        }
        if (frame.spotRadius > 0) {
            drawCircle(Color.White, frame.spotRadius.toFloat(), Offset(frame.spotX.toFloat(), frame.spotY.toFloat()), alpha = finish.polish * 0.7f)
        }
    }

    private val unitStreak = Path()
    private val unitPoints = DoubleArray(BotFrame().streak.size)

    private fun unit(path: Path, points: DoubleArray, box: Rect) {
        for (index in points.indices step 2) {
            unitPoints[index] = (points[index] - box.left) / box.width
            unitPoints[index + 1] = (points[index + 1] - box.top) / box.height
        }
        curve(path, unitPoints)
    }

    /** One of the strokes that add up to a soft one. */
    private class Fold(val stroke: Stroke, val alpha: Float)

    private companion object {
        val LAYER = Paint()
        val SMALL_SHADE = Stroke(11f)
        val SMALL_EDGE = Stroke(5f)
        const val SWEEP = 184
        val SHADE = folds(width = 17.0, blur = 4.4, count = 14)
        val EDGE = folds(width = 5.0, blur = 1.5, count = 7)
        val REFLECTION = Brush.linearGradient(0f to Color.White, 1f to Color.White.copy(alpha = 0.12f), start = Offset(0.2f, -0.2f), end = Offset(0.8f, 1.25f))
        val GLEAM = Brush.linearGradient(
            0f to Color.White.copy(alpha = 0f), 0.5f to Color.White, 1f to Color.White.copy(alpha = 0f),
            start = Offset(-53.8f, 45f), end = Offset(-21.8f, 53f),
        )
        val GleamPath by lazy(LazyThreadSafetyMode.NONE) {
            Path().apply {
                moveTo(-40f, -10f)
                lineTo(-6f, -10f)
                lineTo(-36f, 110f)
                lineTo(-70f, 110f)
                close()
            }
        }

        /** The way the light falls on every body. */
        fun along(vararg stops: Pair<Float, Color>) = Brush.linearGradient(*stops, start = Offset(24f, 12f), end = Offset(76f, 102f))

        /**
         * A stroke [width] wide under a Gaussian [blur], as [count] sharp ones from the widest to the
         * narrowest. Each brings what is under it up to the strength the blurred one has there.
         */
        fun folds(width: Double, blur: Double, count: Int): List<Fold> {
            val most = width / 2 + blur * 2.2
            var strength = 0.0
            return List(count) { index ->
                val far = most * (count - index) / count
                val goal = blurredAt(far - most / count / 2, width / 2, blur)
                val alpha = (goal - strength) / (1 - strength)
                strength = goal
                Fold(Stroke((far * 2).toFloat()), alpha.toFloat())
            }
        }

        /** How much of a band as wide as twice [half] is left [away] from its middle, once it is blurred. */
        fun blurredAt(away: Double, half: Double, blur: Double) = spread((away + half) / blur) - spread((away - half) / blur)

        /** The share of a bell curve below [value]. */
        fun spread(value: Double): Double {
            // Abramowitz and Stegun 26.2.17, good to seven digits.
            val t = 1 / (1 + 0.2316419 * kotlin.math.abs(value))
            val tail = 0.3989422804 * exp(-value * value / 2) *
                (0.319381530 * t - 0.356563782 * t.pow(2) + 1.781477937 * t.pow(3) - 1.821255978 * t.pow(4) + 1.330274429 * t.pow(5))
            return if (value >= 0) 1 - tail else tail
        }

        /** Fills [path] with the closed curve that goes by the middles between [points], bending towards each point. */
        fun curve(path: Path, points: DoubleArray) {
            path.rewind()
            val count = points.size / 2
            path.moveTo(((points[count * 2 - 2] + points[0]) / 2).toFloat(), ((points[count * 2 - 1] + points[1]) / 2).toFloat())
            for (index in 0 until count) {
                val next = (index + 1) % count
                val x = points[index * 2]
                val y = points[index * 2 + 1]
                path.quadraticTo(x.toFloat(), y.toFloat(), ((x + points[next * 2]) / 2).toFloat(), ((y + points[next * 2 + 1]) / 2).toFloat())
            }
            path.close()
        }
    }
}
