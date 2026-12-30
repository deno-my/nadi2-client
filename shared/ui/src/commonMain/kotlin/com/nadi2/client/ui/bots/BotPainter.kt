package com.nadi2.client.ui.bots

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
 * Draws a [BotFrame] in [tones]. A [small] one has two plain bands along its edge for its light and
 * shade, where a larger one has enough of them, each a little wider and fainter, to look blurred. No blur is asked
 * of the system: some have none, and it costs more than the bands.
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
    private val eyes = Path()
    private val sparks = Path()

    /**
     * Draws [frame] with its canvas [side] pixels wide. A sweep of light has crossed [gleam] of
     * the body. A [clean] picture has nothing under the bot, and is drawn once and kept, so it gets the
     * finest light.
     */
    fun DrawScope.paint(frame: BotFrame, side: Float = size.minDimension, gleam: Double = 0.0, clean: Boolean = false) {
        curve(skin, frame.skin)
        curve(streak, frame.streak)
        eyes.rewind()
        sparks.rewind()
        for (eye in 0..1) if (frame.eyeShown[eye]) {
            addCurve(eyes, frame.eyes[eye])
            val x = frame.sparks[eye * 4].toFloat()
            val y = frame.sparks[eye * 4 + 1].toFloat()
            val width = frame.sparks[eye * 4 + 2].toFloat()
            val height = frame.sparks[eye * 4 + 3].toFloat()
            if (width > 0f) sparks.addOval(Rect(x - width, y - height, x + width, y + height))
        }
        val unit = side / BOT_CANVAS
        withTransform({
            scale(unit, unit, Offset.Zero)
            translate(frame.x.toFloat(), frame.y.toFloat())
        }) {
            drawPath(skin, body)
            if (clean) light(frame) else movingLight(frame, gleam)
            if (finish.polish > 0f) polish(frame)
            drawPath(eyes, ink)
            drawPath(sparks, Color.White, alpha = 0.95f)
        }
    }

    /** Light and shade along the edge, on nothing but the body. */
    private fun DrawScope.light(frame: BotFrame) {
        if (finish.rim <= 0f) return
        if (frame.glow > 0) drawPath(skin, light, alpha = frame.glow.toFloat())
        for (fold in if (small) SMALL_SHADE else SHADE) drawPath(skin, shade, alpha = finish.rim * fold.alpha, style = Stroke(fold.depth * 2), blendMode = BlendMode.SrcAtop)
        for (fold in if (small) SMALL_EDGE else EDGE) drawPath(skin, edge, alpha = finish.edge * fold.alpha, style = Stroke(fold.depth * 2), blendMode = BlendMode.SrcAtop)
    }

    /**
     * The same on a bot that moves, drawn many times a second. Filled rings cost less than
     * strokes and need nothing to keep them on the body. Their inner side is less exact, which is not seen in a soft light.
     */
    private fun DrawScope.movingLight(frame: BotFrame, gleam: Double) {
        if (finish.rim <= 0f) return
        if (frame.glow > 0) drawPath(skin, light, alpha = frame.glow.toFloat())
        for (fold in if (small) SMALL_SHADE else MOVING_SHADE) drawPath(ringOf(frame, fold.depth), shade, alpha = finish.rim * fold.alpha)
        for (fold in if (small) SMALL_EDGE else MOVING_EDGE) drawPath(ringOf(frame, fold.depth), edge, alpha = finish.edge * fold.alpha)
        if (gleam > 0 && gleam < 1) clipPath(skin) {
            withTransform({ translate((gleam * SWEEP).toFloat(), 0f) }) { drawPath(GleamPath, GLEAM, alpha = 0.55f) }
        }
    }

    private val ring = Path().apply { fillType = PathFillType.EvenOdd }
    private val inside = DoubleArray(RAYS * 2)

    /** What lies between the edge and a line [depth] inside it. */
    private fun ringOf(frame: BotFrame, depth: Float): Path {
        for (index in inside.indices) inside[index] = frame.skin[index] + frame.inward[index] * depth
        curve(ring, frame.skin)
        addCurve(ring, inside, skip = 2)
        return ring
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

    /** One of the bands along the edge that add up to a soft one: how far inside it goes, and how strong it is. */
    private class Fold(val depth: Float, val alpha: Float)

    private companion object {
        val SMALL_SHADE = listOf(Fold(5.5f, 0.6f))
        val SMALL_EDGE = listOf(Fold(2.5f, 0.7f))
        const val SWEEP = 184
        val SHADE = folds(width = 17.0, blur = 4.4, count = 14)
        val EDGE = folds(width = 5.0, blur = 1.5, count = 7)

        /** For a bot that moves: each band costs, and nobody looks as closely. */
        val MOVING_SHADE = folds(width = 17.0, blur = 4.4, count = 5)
        val MOVING_EDGE = folds(width = 5.0, blur = 1.5, count = 3)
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
                Fold(far.toFloat(), alpha.toFloat())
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

        /** Fills [path] with the closed curve that goes by the middles between [points], bending towards each. It takes one point in [skip]. */
        fun curve(path: Path, points: DoubleArray, skip: Int = 1) {
            path.rewind()
            addCurve(path, points, skip)
        }

        fun addCurve(path: Path, points: DoubleArray, skip: Int = 1) {
            val step = skip * 2
            val end = points.size
            path.moveTo(((points[end - step] + points[0]) / 2).toFloat(), ((points[end - step + 1] + points[1]) / 2).toFloat())
            for (index in 0 until end step step) {
                val next = (index + step) % end
                val x = points[index]
                val y = points[index + 1]
                path.quadraticTo(x.toFloat(), y.toFloat(), ((x + points[next]) / 2).toFloat(), ((y + points[next + 1]) / 2).toFloat())
            }
            path.close()
        }
    }
}
