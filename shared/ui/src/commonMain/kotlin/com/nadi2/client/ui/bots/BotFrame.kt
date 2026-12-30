package com.nadi2.client.ui.bots

import com.nadi2.client.ui.bots.Channel.ARC
import com.nadi2.client.ui.bots.Channel.FLOAT
import com.nadi2.client.ui.bots.Channel.GLOW
import com.nadi2.client.ui.bots.Channel.GROW
import com.nadi2.client.ui.bots.Channel.MELT
import com.nadi2.client.ui.bots.Channel.OPEN
import com.nadi2.client.ui.bots.Channel.PITCH
import com.nadi2.client.ui.bots.Channel.PUFF
import com.nadi2.client.ui.bots.Channel.RIPPLE
import com.nadi2.client.ui.bots.Channel.ROLL
import com.nadi2.client.ui.bots.Channel.SAG
import com.nadi2.client.ui.bots.Channel.SQUASH
import com.nadi2.client.ui.bots.Channel.SWAY
import com.nadi2.client.ui.bots.Channel.TILT
import com.nadi2.client.ui.bots.Channel.WIDE
import com.nadi2.client.ui.bots.Channel.WINK
import com.nadi2.client.ui.bots.Channel.X
import com.nadi2.client.ui.bots.Channel.Y
import com.nadi2.client.ui.bots.Channel.YAW
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Ported to Kotlin and changed from Botijo 0.2.0, which is under the MIT License.
 * Copyright (c) 2026 Sergio Zamarro. The full licence text is in NOTICE.
 */

private const val CENTER = 50.0
private const val DEGREE = TAU / 360
private const val THINNEST = 0.16
private const val HALF_HEIGHT = 40.0

/** Points in the outline of an eye. */
internal const val EYE_POINTS = 32

/** Points along each side of the reflection. */
private const val STREAK_POINTS = 10

/**
 * One drawing of a bot as numbers, in its 100 by 100 canvas: the edge of the body, the eyes and the
 * reflections. The same arrays are filled again for each frame. Outlines are x and y in turn, and
 * the curve through them goes by the middles between the points (see `curve`).
 */
internal class BotFrame {
    /** Edge of the body, one point for each ray. */
    val skin = DoubleArray(RAYS * 2)

    /** For each point of [skin], the way to go for a line that runs one unit inside it. */
    val inward = DoubleArray(RAYS * 2)

    /** How far the whole bot is moved. */
    var x = 0.0
        private set
    var y = 0.0
        private set
    var glow = 0.0
        private set

    /** Far side of the reflection, then its near side back. */
    val streak = DoubleArray(STREAK_POINTS * 4)
    var spotX = 0.0
        private set
    var spotY = 0.0
        private set
    var spotRadius = 0.0
        private set

    val eyes = arrayOf(DoubleArray(EYE_POINTS * 2), DoubleArray(EYE_POINTS * 2))

    /** Whether each eye is on the side of the body that faces the front. */
    val eyeShown = BooleanArray(2)

    /** The glint in each eye: its middle and its two radii, none where the first is 0. */
    val sparks = DoubleArray(8)

    /** The edge before the body is stretched and leant, which is where the face lives. */
    private val edge = DoubleArray(RAYS * 2)
    private val soft = DoubleArray(RAYS * 2)
    private val reaches = DoubleArray(RAYS)
    private val calm = DoubleArray(RAYS)

    // How the body carries a point along, set by [fillBody].
    private var leanCos = 1.0
    private var leanSin = 0.0
    private var width = 1.0
    private var height = 1.0
    private var sagging = 0.0
    private var swaying = 0.0
    private var ground = 0.0
    private var baseX = CENTER
    private var baseY = CENTER

    private var carriedX = 0.0
    private var carriedY = 0.0

    /** Draws the body of [mold] with eyes [gap] apart, posed as [pose], with the outlines [gaze] for its eyes. */
    fun fill(mold: Mold, gap: Double, pose: BotPose, time: Double, gaze: Gaze, crossed: Boolean, small: Boolean) {
        x = pose[X]
        y = pose[Y] + pose[FLOAT]
        glow = pose[GLOW].coerceIn(0.0, 1.0)
        fillBody(mold, pose, time)
        fillShine(mold, pose)
        fillEyes(mold, gap, pose, gaze, crossed, small)
    }

    private fun fillBody(mold: Mold, pose: BotPose, time: Double) {
        val flip = cos(mold.sides * pose[ROLL])
        val lean = pose[TILT] * DEGREE
        leanCos = cos(lean)
        leanSin = sin(lean)
        width = widthOf(pose)
        height = heightOf(pose)
        sagging = pose[SAG]
        swaying = pose[SWAY]
        ground = mold.floor
        baseX = CENTER + mold.shiftX
        baseY = CENTER + mold.shiftY * flip
        val melt = pose[MELT]
        val ripple = pose[RIPPLE]
        for (ray in 0 until RAYS) {
            val angle = ray.toDouble() / RAYS * TAU + pose[ROLL]
            val reach = max(1.0, lerp(mold.radii[ray], mold.size, melt) * (1 + rippleAt(angle + lean, time, ripple)))
            edge[ray * 2] = cos(angle) * reach
            edge[ray * 2 + 1] = sin(angle) * reach
            carry(edge[ray * 2], edge[ray * 2 + 1])
            skin[ray * 2] = carriedX
            skin[ray * 2 + 1] = carriedY
        }
    }

    private fun rippleAt(angle: Double, time: Double, height: Double): Double = if (height == 0.0) 0.0 else {
        height * (sin(angle * 3 + time * 2.3) * 0.034 + sin(angle * 5 - time * 3.7) * 0.016 + sin(angle * 2 - time * 1.4) * 0.022)
    }

    private fun carry(x: Double, y: Double) = settle(x * leanCos - y * leanSin, x * leanSin + y * leanCos)

    private fun settle(x: Double, y: Double) {
        val above = ground - y
        val low = (y + HALF_HEIGHT) / (HALF_HEIGHT * 2)
        carriedX = baseX + x * width * (1 + sagging * (low - 0.42) * 0.42) + swaying * above / HALF_HEIGHT
        carriedY = baseY + ground - above * height
    }

    /** The reflection follows the edge from inside, without going round every ear. */
    private fun fillShine(mold: Mold, pose: BotPose) {
        settle(0.0, 0.0)
        val middleX = carriedX
        val middleY = carriedY
        for (ray in 0 until RAYS) {
            reaches[ray] = hypot(skin[ray * 2] - middleX, skin[ray * 2 + 1] - middleY)
            calm[ray] = reaches[ray]
        }
        for (step in 0 until RAYS * 2) calm[(step + 1) % RAYS] = min(calm[(step + 1) % RAYS], calm[step % RAYS] * SLOPE)
        for (step in RAYS * 2 downTo 1) calm[(step - 1) % RAYS] = min(calm[(step - 1) % RAYS], calm[step % RAYS] * SLOPE)
        for (ray in 0 until RAYS) {
            val share = if (reaches[ray] == 0.0) 0.0 else calm[ray] / reaches[ray]
            soft[ray * 2] = lerp(middleX, skin[ray * 2], share)
            soft[ray * 2 + 1] = lerp(middleY, skin[ray * 2 + 1], share)
        }
        for (ray in 0 until RAYS) {
            val before = (ray + RAYS - 1) % RAYS
            val after = (ray + 1) % RAYS
            val alongX = skin[after * 2] - skin[before * 2]
            val alongY = skin[after * 2 + 1] - skin[before * 2 + 1]
            val toX = middleX - skin[ray * 2]
            val toY = middleY - skin[ray * 2 + 1]
            // Toward the middle, and farther where the edge runs that way too. So the line never crosses itself.
            val straight = abs(alongX * toY - alongY * toX) / max(1e-6, hypot(alongX, alongY))
            val far = min(1 / max(1e-6, straight), STEEPEST / max(1e-6, reaches[ray]))
            inward[ray * 2] = toX * far
            inward[ray * 2 + 1] = toY * far
        }
        val turn = pose[ROLL] + pose[TILT] * DEGREE
        for (step in 0 until STREAK_POINTS) {
            softEdgeAt(lerp(STREAK_FROM, STREAK_TO, step.toDouble() / (STREAK_POINTS - 1)) - turn)
            val bulge = sin(PI * (step + 0.35) / (STREAK_POINTS - 1 + 0.7))
            val fat = (OUTER - INNER) / 2 * sqrt(bulge)
            val far = (OUTER + INNER) / 2 + fat
            val near = (OUTER + INNER) / 2 - fat
            val back = STREAK_POINTS * 2 - 1 - step
            streak[step * 2] = lerp(middleX, carriedX, far)
            streak[step * 2 + 1] = lerp(middleY, carriedY, far)
            streak[back * 2] = lerp(middleX, carriedX, near)
            streak[back * 2 + 1] = lerp(middleY, carriedY, near)
        }
        softEdgeAt(SPOT_ANGLE - turn)
        spotX = lerp(middleX, carriedX, SPOT_REACH)
        spotY = lerp(middleY, carriedY, SPOT_REACH)
        spotRadius = ((mold.room * pose[PUFF] - CROWDED) / 5).coerceIn(0.0, SPOT)
    }

    private fun softEdgeAt(angle: Double) {
        val ray = angle / TAU * RAYS
        val first = floor(ray)
        val rest = ray - first
        var x = 0.0
        var y = 0.0
        for (at in KERNEL.indices) {
            val index = (first.toInt() + KERNEL[at]).mod(RAYS)
            val next = (index + 1) % RAYS
            x += lerp(soft[index * 2], soft[next * 2], rest) * KERNEL_WEIGHTS[at]
            y += lerp(soft[index * 2 + 1], soft[next * 2 + 1], rest) * KERNEL_WEIGHTS[at]
        }
        carriedX = x / KERNEL_WEIGHT
        carriedY = y / KERNEL_WEIGHT
    }

    private fun fillEyes(mold: Mold, gap: Double, pose: BotPose, gaze: Gaze, crossed: Boolean, small: Boolean) {
        val room = mold.room
        val scale = (room + ROOMY) / (ROOMY * 2) * if (small) SMALL_BOOST else 1.0
        val faceX = mold.faceX
        val faceY = mold.faceY * cos(mold.sides * pose[ROLL]) - LIFT * scale
        val eyeWidth = max(reachOf(gaze.left, 0), reachOf(gaze.right, 0))
        val eyeHeight = max(max(reachOf(gaze.left, 1), reachOf(gaze.right, 1)), TALL)
        // How far the eyes go to either side, and how much they grow, so that both of them fit.
        val lineY = faceY - sin(pose[PITCH]) * room
        val reach = max(freeAt(faceX, lineY, max(1.0, eyeHeight * scale * pose[GROW]), room * 0.08), room * 0.4)
        val grow = min(pose[GROW], reach * 0.5 / (eyeWidth * scale))
        val apart = max(GAP * gap, eyeWidth * grow + APART) * scale
        val size = scale * grow

        fun place(x: Double, y: Double) =
            carry(faceX + sin(x / reach + pose[YAW]) * reach, faceY + sin(y / room - pose[PITCH]) * room)

        for (side in 0..1) {
            val outline = if (side == 0) gaze.left else gaze.right
            val middle = (if (side == 0) -1 else 1) * min(apart, reach)
            val facing = cos(middle / reach + pose[YAW])
            eyeShown[side] = facing >= BEHIND
            sparks[side * 4 + 2] = 0.0
            if (!eyeShown[side]) continue
            val eye = eyes[side]
            for (point in 0 until EYE_POINTS) {
                place(middle + outline[point * 2] * size, outline[point * 2 + 1] * size)
                eye[point * 2] = carriedX
                eye[point * 2 + 1] = carriedY
            }
            if (crossed) continue
            val halfWidth = reachOf(outline, 0)
            val halfHeight = reachOf(outline, 1)
            val awake = (halfHeight / halfWidth * 2 - 1).coerceIn(0.0, 1.0)
            val straight = (1 - abs(pose[ARC]) * 2).coerceIn(0.0, 1.0)
            val radius = min(halfWidth, halfHeight) * 0.4 * awake * straight * size * pose[PUFF]
            if (radius < FAINT) continue
            place(middle + halfWidth * SPARK_X * size, halfHeight * SPARK_Y * size)
            sparks[side * 4] = carriedX
            sparks[side * 4 + 1] = carriedY
            sparks[side * 4 + 2] = radius * facing
            sparks[side * 4 + 3] = radius
        }
    }

    /** How far from the middle an outline goes along one axis. */
    private fun reachOf(outline: DoubleArray, axis: Int): Double {
        var most = 0.0
        for (point in 0 until EYE_POINTS) most = max(most, abs(outline[point * 2 + axis]))
        return most
    }

    /**
     * How far the eyes can go to either side from where they look. The edge counts less the farther
     * up or down it is, and [blur] rounds its corners off, so the eyes never slide in jerks.
     */
    private fun freeAt(x: Double, y: Double, height: Double, blur: Double): Double {
        var sum = 0.0
        for (ray in 0 until RAYS) {
            val away = abs(edge[ray * 2 + 1] - y)
            val cost = abs(edge[ray * 2] - x) + away.pow(3) * 0.4 / (height * height)
            sum += exp(-cost / blur)
        }
        return -ln(sum) * blur
    }

    companion object {
        /** How wide and how high [pose] makes a body, as shares of itself. A photo is stretched by these too. */
        fun widthOf(pose: BotPose): Double = pose[PUFF] * (1 + pose[SQUASH] * 0.7) * (1 - THINNEST * sin(pose[YAW]).pow(2))

        fun heightOf(pose: BotPose): Double = pose[PUFF] * (1 - pose[SQUASH]) * (1 - pose[SAG] * 0.07)

        private const val STEEPEST = 2.2
        private const val OUTER = 0.86
        private const val INNER = 0.69
        private const val STREAK_FROM = -2.74
        private const val STREAK_TO = -1.74
        private const val SPOT_ANGLE = -2.96
        private const val SPOT_REACH = 0.79
        private const val SPOT = 2.0
        private const val CROWDED = 12.0
        private val SLOPE = exp(TAU / RAYS * 0.7)
        private val KERNEL = intArrayOf(-6, -3, 0, 3, 6)
        private val KERNEL_WEIGHTS = DoubleArray(KERNEL.size) { exp(-(KERNEL[it] / 4.4).pow(2)) }
        private val KERNEL_WEIGHT = KERNEL_WEIGHTS.sum()

        private const val GAP = 9.9
        private const val LIFT = 2.6
        private const val ROOMY = 38.0
        private const val APART = 1.4
        private const val BEHIND = 0.06
        private const val SMALL_BOOST = 1.2
        private const val FAINT = 0.15
        private const val TALL = 6.6
        private const val SPARK_X = -0.26
        private const val SPARK_Y = -0.47
    }
}

/** The outlines of the two eyes about their own middles, before the face is turned. */
internal class Gaze(val left: DoubleArray = DoubleArray(EYE_POINTS * 2), val right: DoubleArray = DoubleArray(EYE_POINTS * 2)) {
    /** Fills this with the eyes [pose] asks for. */
    fun aim(eyes: BotEyes, pose: BotPose, crossed: Boolean) {
        if (crossed) {
            CROSS.copyInto(left)
            CROSS.copyInto(right)
        } else {
            outline(left, eyes, pose, -1)
            outline(right, eyes, pose, 1)
        }
    }

    fun copyFrom(other: Gaze) {
        other.left.copyInto(left)
        other.right.copyInto(right)
    }

    /** Goes [amount] of the way to [goal]. Every eye has as many points, so any can turn into any other. */
    fun approach(goal: Gaze, amount: Double) {
        for (index in left.indices) {
            left[index] = lerp(left[index], goal.left[index], amount)
            right[index] = lerp(right[index], goal.right[index], amount)
        }
    }

    /** Whether this looks the same as [other]. */
    fun isAt(other: Gaze): Boolean = left.indices.all { abs(left[it] - other.left[it]) < DONE && abs(right[it] - other.right[it]) < DONE }

    /** Fills this with [open] shut by [lid], from 0, wide open, to 1. */
    fun blink(open: Gaze, lid: Double) {
        for (index in left.indices) {
            val share = if (index % 2 == 0) 1 + lid * WIDER else 1 - lid * SHUT
            left[index] = open.left[index] * share
            right[index] = open.right[index] * share
        }
    }

    private fun outline(into: DoubleArray, eyes: BotEyes, pose: BotPose, side: Int) {
        val winking = (side * pose[WINK]).coerceIn(0.0, 1.0)
        val open = (pose[OPEN] * (1 - winking)).coerceIn(SLIT, 1.3)
        val bend = abs(pose[ARC]).coerceIn(0.0, 1.0)
        val halfWidth = max(0.1, eyes.width * pose[WIDE]) / 2
        val halfHeight = eyes.height * open / 2
        val corner = min(eyes.corner, min(halfWidth, halfHeight))
        val bowWidth = max(eyes.width * 1.24, BOW) / 2
        val rise = sign(pose[ARC]) * RISE
        for (point in 0 until EYE_POINTS) {
            val angle = (point + 0.5) / EYE_POINTS * TAU
            val across = cos(angle)
            val down = sin(angle)
            var x = sign(across) * (halfWidth - corner) + across * corner
            var y = max(sign(down) * (halfHeight - corner) + down * corner, -halfHeight)
            if (bend > 0) {
                val thick = LINE / 2
                val straight = bowWidth - thick
                val far = across * bowWidth
                val base = far.coerceIn(-straight, straight)
                val past = far - base
                val deep = sign(down) * sqrt(max(0.0, thick * thick - past * past))
                val turn = atan(2 * rise * base / (bowWidth * bowWidth))
                x = lerp(x, base + past * cos(turn) - deep * sin(turn), bend)
                y = lerp(y, rise * ((base / bowWidth).pow(2) - 0.4) + past * sin(turn) + deep * cos(turn), bend)
            }
            into[point * 2] = x
            into[point * 2 + 1] = y
        }
    }

    private companion object {
        const val LINE = 3.7
        const val BOW = 11.6
        const val RISE = 4.8
        const val SLIT = 0.17
        const val DONE = 0.001
        const val WIDER = 0.14
        const val SHUT = 0.86
        const val CROSS_SIZE = 6.6

        val CROSS = DoubleArray(EYE_POINTS * 2) { index ->
            val turn = (index / 2).toDouble() / EYE_POINTS * TAU
            val radius = (0.34 + 0.86 * abs(cos(2 * (turn - TAU / 8))).pow(5)) * CROSS_SIZE
            radius * if (index % 2 == 0) cos(turn) else sin(turn)
        }
    }
}
