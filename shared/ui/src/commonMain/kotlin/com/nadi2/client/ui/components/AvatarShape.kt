package com.nadi2.client.ui.components

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The drawn bot bodies, the same shapes the other Nadi2 apps draw for the same bot id: an organic
 * body in one of ten families, picked and slightly stretched by a seed from the bot's id, with two
 * bar eyes that lean a few degrees. Ported from the shared avatar code of the Nadi2 apps.
 */

/** The avatar's own coordinate box: -60..60 on both axes. */
internal const val AVATAR_VIEWBOX_MIN: Float = -60f
internal const val AVATAR_VIEWBOX_SIZE: Float = 120f

/** The two eyes, by their centres in the view box: 7 wide, 24 tall, 21 apart. */
internal const val EYE_WIDTH: Float = 7f
internal const val EYE_HEIGHT: Float = 24f
internal const val EYE_CENTER_X: Float = 10.5f

/** Organic bodies come in this many families; the seed picks one. */
const val AVATAR_FAMILY_COUNT: Int = 10

/** The seed every client derives from a bot's id: a 31-bit string hash. */
fun avatarSeed(identity: String): Long {
    var hash = 0
    for (ch in identity) hash = (hash shl 5) - hash + ch.code
    return abs(hash.toLong())
}

/** Degrees the face leans, so bots that share a body still differ. */
fun avatarEyeTilt(seed: Long): Float = ((seed % 9) - 4).toFloat()

/** The body family for this seed. */
fun avatarFamily(seed: Long): Int = (seed % AVATAR_FAMILY_COUNT).toInt()

/**
 * The body outline as points in the view box, smoothed, before it is turned into curves. A
 * [phaseOffset] gives another outline of the same family, which a working body shifts to and back.
 */
internal fun avatarBodyPoints(seed: Long, phaseOffset: Double = 0.0): List<Offset> {
    val phase = ((seed % 360).toDouble() * PI) / 180 + phaseOffset
    val family = avatarFamily(seed)
    val xScale = 1 + sin(phase) * 0.035
    val yScale = 1 + cos(phase) * 0.025
    val shear = sin(phase * 1.7) * 0.025
    var points = TEMPLATES[family].map { (x, y) ->
        Offset((x * xScale + y * shear).toFloat(), (y * yScale).toFloat())
    }
    val passes = if (family in 3..5) 1 else 2
    repeat(passes) {
        points = points.flatMapIndexed { index, p ->
            val next = points[(index + 1) % points.size]
            listOf(p * 0.75f + next * 0.25f, p * 0.25f + next * 0.75f)
        }
    }
    return points
}

/**
 * The closed curve through the smoothed [points] (Catmull-Rom as cubic Béziers): the x and y of the
 * start, then of the two controls and the end of each curve.
 */
internal fun avatarBodyCurves(points: List<Offset>): FloatArray {
    val n = points.size
    val curves = FloatArray(2 + n * 6)
    var at = 0
    fun add(x: Float, y: Float) {
        curves[at++] = x
        curves[at++] = y
    }
    add(points[0].x, points[0].y)
    for (i in 0 until n) {
        val before = points[(i - 1 + n) % n]
        val current = points[i]
        val next = points[(i + 1) % n]
        val after = points[(i + 2) % n]
        add(current.x + (next.x - before.x) / 6, current.y + (next.y - before.y) / 6)
        add(next.x - (after.x - current.x) / 6, next.y - (after.y - current.y) / 6)
        add(next.x, next.y)
    }
    return curves
}

private fun ring(count: Int, radius: (Double) -> Double): List<Pair<Double, Double>> = List(count) { i ->
    val angle = (i.toDouble() / count) * PI * 2
    val r = radius(angle)
    cos(angle) * r to sin(angle) * r
}

private fun pts(vararg values: Int): List<Pair<Double, Double>> =
    values.toList().chunked(2).map { (x, y) -> x.toDouble() to y.toDouble() }

private val TEMPLATES: List<List<Pair<Double, Double>>> = listOf(
    // 0: a low cloud
    pts(-43, 22, -51, 16, -53, 6, -49, -4, -40, -12, -30, -13, -27, -24, -18, -34, -6, -36, 4, -32, 12, -42, 25, -45, 37, -38, 43, -27, 42, -17, 51, -11, 56, 0, 54, 12, 46, 20, 30, 24, 0, 25, -29, 25),
    // 1: a drop
    pts(0, -52, 12, -35, 28, -17, 39, 2, 42, 21, 34, 38, 19, 49, 0, 52, -19, 49, -34, 38, -42, 21, -39, 2, -28, -17, -12, -35),
    // 2: a round blob
    pts(-42, -23, -27, -40, -7, -46, 14, -40, 33, -27, 46, -8, 46, 14, 35, 34, 14, 46, -8, 46, -29, 38, -43, 21, -48, 0),
    // 3: a five-lobed flower
    ring(40) { a -> 44 + cos(a * 5) * 5 },
    // 4: a six-lobed flower
    ring(36) { a -> 43 + cos(a * 6) * 7 },
    // 5: a squircle
    List(32) { i ->
        val angle = (i.toDouble() / 32) * PI * 2
        val x = cos(angle)
        val y = sin(angle)
        sign(x) * sqrt(abs(x)) * 46 to sign(y) * sqrt(abs(y)) * 43
    },
    // 6: a heart
    pts(0, 48, -14, 36, -32, 20, -45, 0, -43, -20, -29, -36, -10, -39, 0, -27, 10, -39, 29, -36, 43, -20, 45, 0, 32, 20, 14, 36),
    // 7: a bell
    pts(-48, 35, -38, 22, -34, -8, -27, -31, -12, -44, 0, -48, 12, -44, 27, -31, 34, -8, 38, 22, 48, 35, 26, 42, 0, 44, -26, 42),
    // 8: a second round blob
    pts(-45, -19, -28, -38, -4, -46, 22, -41, 42, -25, 49, -2, 42, 23, 22, 42, -4, 47, -29, 38, -46, 18, -50, 0),
    // 9: a mushroom
    pts(-50, 0, -45, -20, -30, -38, 0, -48, 30, -38, 45, -20, 50, 0, 35, 10, 18, 12, 16, 38, 0, 46, -16, 38, -18, 12, -35, 10),
)
