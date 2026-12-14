package com.nadi2.client.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sign
import kotlin.math.sin

/*
 * How a drawn bot moves, with the web app's values: the loops of a working bot (the blob rules of
 * its styles.css) and the turn of a resting one toward the pointer (its use-avatar-gaze.ts).
 * Distances are in the avatar's own 120-unit box, angles in degrees.
 */

/** How one part of the drawing is moved: scaled, then shifted, then rotated, about its own origin. */
internal data class PartPose(
    val x: Float = 0f,
    val y: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotation: Float = 0f,
) {
    /** The pose [fraction] of the way from here to [other]. */
    fun toward(other: PartPose, fraction: Float): PartPose = when (fraction) {
        0f -> this
        1f -> other
        else -> PartPose(
            mix(x, other.x, fraction),
            mix(y, other.y, fraction),
            mix(scaleX, other.scaleX, fraction),
            mix(scaleY, other.scaleY, fraction),
            mix(rotation, other.rotation, fraction),
        )
    }

    companion object {
        val Rest = PartPose()
    }
}

private fun mix(from: Float, to: Float, fraction: Float): Float = from + (to - from) * fraction

/** A pose and when it is reached, as a share of the loop. */
private class Key(val at: Float, val pose: PartPose)

/** A loop through [keys], easing in and out between each two. It starts [aheadMs] into itself. */
private class Loop(val periodMs: Int, val aheadMs: Int = 0, vararg val keys: Key) {
    fun at(timeMs: Long): PartPose {
        val share = (timeMs + aheadMs).mod(periodMs.toLong()).toFloat() / periodMs
        val next = keys.indexOfFirst { it.at > share }.coerceAtLeast(1)
        val from = keys[next - 1]
        val to = keys[next]
        return from.pose.toward(to.pose, EaseInOut.transform((share - from.at) / (to.at - from.at)))
    }
}

/** CSS `ease-in-out`. */
private val EaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/** A loop out to [peak] and back to [ends]. */
private fun swing(periodMs: Int, ends: PartPose, peak: PartPose) =
    Loop(periodMs, 0, Key(0f, ends), Key(0.5f, peak), Key(1f, ends))

private val Bob = swing(1800, PartPose(y = 2f, scaleX = 1.02f), PartPose(y = -3f, scaleX = 0.98f))
private val Stretch = swing(1350, PartPose(y = 2f, scaleX = 1.04f, scaleY = 0.96f), PartPose(y = -3f, scaleX = 0.96f, scaleY = 1.05f))
private val Sway = swing(1600, PartPose(x = -1f, rotation = -3f), PartPose(x = 1f, rotation = 3f))
private val Turn = swing(2400, PartPose(rotation = -4f, scaleX = 0.98f, scaleY = 0.98f), PartPose(rotation = 4f, scaleX = 1.04f, scaleY = 1.04f))
private val Squash = swing(1350, PartPose(scaleX = 1.04f, scaleY = 0.96f), PartPose(scaleX = 0.96f, scaleY = 1.04f))
private val Pulse = PartPose(scaleX = 0.96f, scaleY = 0.96f).let { small ->
    Loop(1100, 0, Key(0f, small), Key(0.45f, PartPose(scaleX = 1.06f, scaleY = 1.06f)), Key(1f, small))
}
private val Swing = Loop(
    1350, 0,
    Key(0f, PartPose(rotation = -4f)),
    Key(0.35f, PartPose(rotation = 5f)),
    Key(0.65f, PartPose(rotation = -3f)),
    Key(1f, PartPose(rotation = -4f)),
)

/** The body's loop, by family. */
private val BODY_LOOPS = listOf(Bob, Stretch, Sway, Turn, Turn, Squash, Pulse, Swing, Sway, Squash)

/** A look of the eyes: shifted by a percentage of the avatar's box, and scaled. */
private fun look(at: Int, x: Int = 0, y: Int = 0, scaleX: Float = 1f, scaleY: Float = 1f) =
    Key(at / 100f, PartPose(x * AVATAR_VIEWBOX_SIZE / 100, y * AVATAR_VIEWBOX_SIZE / 100, scaleX, scaleY))

/** Where the eyes of a working bot look, and when they blink. The seed picks one of the four. */
private val EYE_LOOPS = listOf(
    Loop(
        6600, 0,
        look(0, -9, 1, scaleY = 0.94f),
        look(18, 9, -2, scaleY = 1.04f),
        look(34, 0, -8, 1.08f, 1.08f),
        look(48, scaleX = 1.12f, scaleY = 0.82f),
        look(51, scaleX = 1.05f, scaleY = 0.08f),
        look(54, scaleX = 1.12f, scaleY = 0.9f),
        look(72, -5, 7, scaleY = 0.9f),
        look(86, 7, 3),
        look(100, -9, 1, scaleY = 0.94f),
    ),
    Loop(
        7200, 1400,
        look(0, 0, -8, 1.06f, 1.06f),
        look(16, 8, 2),
        look(31, 0, 8, scaleY = 0.9f),
        look(46, -8, 2),
        look(61, scaleX = 0.88f, scaleY = 1.1f),
        look(76, 0, -7, scaleY = 1.08f),
        look(88, 0, 6, 1.08f, 0.86f),
        look(100, 0, -8, 1.06f, 1.06f),
    ),
    Loop(
        6100, 3200,
        look(0, scaleX = 0.9f, scaleY = 1.08f),
        look(20, scaleX = 1.14f, scaleY = 0.84f),
        look(24, scaleX = 1.08f, scaleY = 0.08f),
        look(28, scaleX = 1.02f, scaleY = 1.02f),
        look(45, -9, -3, scaleY = 0.94f),
        look(62, 9, 2, scaleY = 1.05f),
        look(80, 0, -8, 1.06f, 1.06f),
        look(100, scaleX = 0.9f, scaleY = 1.08f),
    ),
    Loop(
        7800, 2100,
        look(0, 0, 7, scaleY = 0.9f),
        look(14, 0, -9, scaleY = 1.08f),
        look(30, 8, -2),
        look(47, -8, 3, scaleY = 0.94f),
        look(63, scaleX = 1.12f, scaleY = 0.82f),
        look(78, 0, -7, 0.9f, 1.08f),
        look(91, 0, 5, 1.06f, 0.9f),
        look(100, 0, 7, scaleY = 0.9f),
    ),
)

/**
 * The body and the eyes of a bot at work are moved about different points: the eyes about the
 * middle of the avatar, the body about the bottom right corner of its box. The corner is where
 * browsers put `transform-origin: center` in a view box that starts below zero, so it is what
 * the web app shows. The bell hangs from a point higher up.
 */
internal fun bodyPivot(family: Int): Offset = if (family == BELL_FAMILY) Offset(60f, 24f) else Offset(60f, 60f)

internal const val BELL_FAMILY = 7

/** A working body [timeMs] into its loop. */
internal fun workingBody(family: Int, timeMs: Long): PartPose = BODY_LOOPS[family].at(timeMs)

/** Working eyes [timeMs] into their loop, one of four [pattern]s. */
internal fun workingEyes(pattern: Int, timeMs: Long): PartPose = EYE_LOOPS[pattern].at(timeMs)

/** The bot's loop for its eyes. */
internal fun avatarEyePattern(seed: Long): Int = (seed % EYE_LOOPS.size).toInt()

/** How far one bot's motion is shifted, so bots that share a shape do not move in unison. */
internal fun avatarPhaseMs(seed: Long): Long = seed % 10_000

/**
 * The outline of a working body: it shifts to a second outline of the same family and back, at
 * an even pace. One path is kept and filled again for each frame.
 */
internal class AvatarOutline(seed: Long) {
    private val rest = avatarBodyCurves(avatarBodyPoints(seed))
    private val shifted by lazy(LazyThreadSafetyMode.NONE) { avatarBodyCurves(avatarBodyPoints(seed, phaseOffset = 0.42)) }
    private val periodMs = 4800L + (seed % 24) * 100
    private val path by lazy(LazyThreadSafetyMode.NONE) { Path() }
    private var drawn = -1f

    /** How far the outline has shifted at [timeMs]: 0 at rest, 1 at the second outline. */
    fun shiftAt(timeMs: Long): Float {
        val share = timeMs.mod(periodMs).toFloat() / periodMs
        return if (share < 0.5f) share * 2 else 2 - share * 2
    }

    /** The outline [shift] of the way to the second one. Valid until the next call. */
    fun at(shift: Float): Path {
        if (shift == drawn) return path
        drawn = shift
        fun value(i: Int) = if (shift == 0f) rest[i] else mix(rest[i], shifted[i], shift)
        path.rewind()
        path.moveTo(value(0), value(1))
        for (i in 2 until rest.size step 6) {
            path.cubicTo(value(i), value(i + 1), value(i + 2), value(i + 3), value(i + 4), value(i + 5))
        }
        path.close()
        return path
    }
}

/** A resting bot's turn toward the pointer: the body a little, the eyes further. */
internal data class AvatarGaze(val head: PartPose, val eyes: PartPose) {
    companion object {
        val Front = AvatarGaze(PartPose.Rest, PartPose.Rest)
    }
}

/** How many frames a second a bot at work is drawn. */
internal const val AVATAR_FRAMES_PER_SECOND = 30

/**
 * How long after [nowMs] the next frame of the bots at work is due. The frames are at fixed points
 * of the clock, so all the bots change in the same one and the window is drawn once for them.
 */
internal fun untilAvatarFrame(nowMs: Long): Long {
    val next = (nowMs * AVATAR_FRAMES_PER_SECOND).floorDiv(1000L) + 1
    return (next * 1000 + AVATAR_FRAMES_PER_SECOND - 1).floorDiv(AVATAR_FRAMES_PER_SECOND.toLong()) - nowMs
}

/** An avatar smaller than this (in points) is too small to read as a face and does not turn. */
internal const val GAZE_MIN_SIZE: Float = 24f

/** How long a turn takes, and how it eases. */
internal const val GAZE_MS: Int = 180
internal val GazeEasing: Easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/** The fade between the resting and the working look. */
internal const val WORKING_FADE_MS: Int = 180
internal val WorkingFadeEasing: Easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

private const val MAX_YAW = 32f
private const val MAX_PITCH = 24f

/** How far the body moves per degree it turns, in radii. */
private const val SHIFT_PER_DEGREE = 0.003f

/** How far in front of the page the pointer floats, in avatar widths: nearer turns sooner. */
private const val POINTER_DEPTH = 1.5f

/** How far the pointer is noticed, in avatar widths: along the row, and above and below it. */
private const val REACH_X = 8f
private const val REACH_Y = 1.25f

/** How far a quarter turn moves the eyes, in hundredths of the avatar's width, and narrows the body. */
private const val EYE_REACH_X = 34f
private const val EYE_REACH_Y = 36f
private const val TURN_NARROWING = 0.16f

/** The finest step of a turn, in points, so a pointer that barely moves starts no new turn. */
private const val GAZE_STEP = 0.25f

/**
 * The turn of an avatar [size] points wide toward a pointer [dx], [dy] points from its middle.
 * It faces the front when the pointer is out of reach.
 */
internal fun avatarGaze(dx: Float, dy: Float, size: Float): AvatarGaze {
    if (size <= 0f) return AvatarGaze.Front
    val distance = hypot(dx / (REACH_X * size), dy / (REACH_Y * size))
    if (distance >= 1f) return AvatarGaze.Front
    // Full attention over the near half of the reach, easing to none at its edge.
    val fade = min(1f, 2 * (1 - distance))
    val awake = fade * fade * (3 - 2 * fade)
    val length = hypot(hypot(dx, dy), POINTER_DEPTH * size)
    val yaw = dx / length * MAX_YAW
    val pitch = dy / length * MAX_PITCH
    val box = AVATAR_VIEWBOX_SIZE
    fun move(value: Float) = snap(value, GAZE_STEP * box / size)
    fun grow(value: Float) = 1 + snap(value - 1, 2 * GAZE_STEP / size)
    fun narrow(angle: Float) = grow(1 - TURN_NARROWING * abs(sin(radians(angle))) * awake)
    return AvatarGaze(
        head = PartPose(
            x = move(yaw * SHIFT_PER_DEGREE * 0.5f * awake * box),
            y = move(pitch * SHIFT_PER_DEGREE * 0.5f * awake * box),
            scaleX = narrow(yaw),
            scaleY = narrow(pitch),
        ),
        eyes = PartPose(
            x = move(sin(radians(yaw)) * EYE_REACH_X / 100 * awake * box),
            y = move(sin(radians(pitch)) * EYE_REACH_Y / 100 * awake * box),
            scaleX = grow(cos(radians(yaw * awake))),
            scaleY = grow(cos(radians(pitch * awake))),
        ),
    )
}

private fun radians(degrees: Float): Float = (degrees * PI / 180).toFloat()

/** [value] on a grid of [step], the same on both sides of zero. */
private fun snap(value: Float, step: Float): Float = round(abs(value) / step) * sign(value) * step
