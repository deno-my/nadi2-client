package com.nadi2.client.ui

import com.nadi2.client.ui.components.AvatarGaze
import com.nadi2.client.ui.components.AvatarOutline
import com.nadi2.client.ui.components.PartPose
import com.nadi2.client.ui.components.avatarBodyCurves
import com.nadi2.client.ui.components.avatarBodyPoints
import com.nadi2.client.ui.components.avatarEyePattern
import com.nadi2.client.ui.components.avatarGaze
import com.nadi2.client.ui.components.avatarPhaseMs
import com.nadi2.client.ui.components.avatarSeed
import com.nadi2.client.ui.components.bodyPivot
import com.nadi2.client.ui.components.untilAvatarFrame
import com.nadi2.client.ui.components.workingBody
import com.nadi2.client.ui.components.workingEyes
import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AvatarMotionTest {
    @Test
    fun aWorkingBotMovesAsInTheWebApp() {
        for (line in WEB_POSES.trim().lines()) {
            val (at, body, eyes) = line.split("|").map { part -> part.trim().split(" ").map { it.toFloat() } }
            val family = at[0].toInt()
            val time = at[1].toLong()
            assertMatrix(body, matrix(workingBody(family, time), bodyPivot(family)), "body of family $family at $time")
            assertMatrix(eyes, matrix(workingEyes(family % 4, time), Offset.Zero), "eyes ${family % 4} at $time")
        }
    }

    @Test
    fun theLoopsRepeat() {
        for (family in 0 until 10) assertEquals(workingBody(family, 0), workingBody(family, BODY_PERIODS[family]), "family $family")
    }

    @Test
    fun theOutlineShiftsAndComesBack() {
        val seed = avatarSeed("bot-nadi-225")
        val outline = AvatarOutline(seed) // 5.8 seconds
        assertEquals(0f, outline.shiftAt(0))
        assertEquals(1f, outline.shiftAt(2900))
        assertEquals(0.5f, outline.shiftAt(4350))
        assertEquals(0f, outline.shiftAt(5800))
        // The first points the web app draws for this bot, at rest and fully shifted.
        assertPoints(listOf(-46.14f, 20.24f, -46.87f, 19.76f, -47.55f, 19.25f, -48.16f, 18.7f), avatarBodyCurves(avatarBodyPoints(seed)))
        assertPoints(listOf(-46.48f, 20.16f, -47.24f, 19.68f, -47.93f, 19.18f, -48.55f, 18.63f), avatarBodyCurves(avatarBodyPoints(seed, 0.42)))
    }

    @Test
    fun theSeedPicksTheEyesAndTheOffset() {
        val seed = avatarSeed("bot-nadi-225")
        assertEquals(2, avatarEyePattern(seed))
        assertEquals(8250, avatarPhaseMs(seed))
    }

    @Test
    fun aRestingBotTurnsTowardThePointerAsInTheWebApp() {
        // Pointer and size in points, then what the web's avatarGaze gives in the 120-unit box.
        val web = listOf(
            listOf(0f, 0f, 36f) to AvatarGaze.Front,
            listOf(120f, 0f, 36f) to AvatarGaze(PartPose(5f, 0f, 0.917f, 1f), PartPose(20f, 0f, 0.875f, 1f)),
            listOf(-30f, -20f, 36f) to AvatarGaze(PartPose(-2.5f, -1.667f, 0.958f, 0.986f), PartPose(-10f, -5.833f, 0.972f, 0.986f)),
            listOf(200f, 10f, 36f) to AvatarGaze(PartPose(3.333f, 0f, 0.958f, 1f), PartPose(11.667f, 0.833f, 0.958f, 1f)),
            listOf(12f, -30f, 56f) to AvatarGaze(PartPose(0.536f, -1.607f, 0.991f, 0.982f), PartPose(3.214f, -5.893f, 1f, 0.991f)),
        )
        for ((at, expected) in web) {
            val gaze = avatarGaze(at[0], at[1], at[2])
            assertPose(expected.head, gaze.head, "head for $at")
            assertPose(expected.eyes, gaze.eyes, "eyes for $at")
        }
    }

    @Test
    fun aPointerOutOfReachIsIgnored() {
        assertEquals(AvatarGaze.Front, avatarGaze(288f, 0f, 36f))
        assertEquals(AvatarGaze.Front, avatarGaze(0f, 45f, 36f))
        assertEquals(AvatarGaze.Front, avatarGaze(10f, 10f, 0f))
    }

    private fun assertPoints(expected: List<Float>, curves: FloatArray) =
        expected.forEachIndexed { i, value -> assertEquals(value, curves[i], 0.006f, "value $i") }

    private fun assertPose(expected: PartPose, actual: PartPose, what: String) {
        assertEquals(expected.x, actual.x, 0.001f, "$what: x")
        assertEquals(expected.y, actual.y, 0.001f, "$what: y")
        assertEquals(expected.scaleX, actual.scaleX, 0.001f, "$what: scaleX")
        assertEquals(expected.scaleY, actual.scaleY, 0.001f, "$what: scaleY")
    }

    /** The pose as a CSS matrix: a, b, c, d, e, f. */
    private fun matrix(pose: PartPose, pivot: Offset): List<Float> {
        val angle = pose.rotation * PI / 180
        val cos = cos(angle).toFloat()
        val sin = sin(angle).toFloat()
        val a = cos * pose.scaleX
        val b = sin * pose.scaleX
        val c = -sin * pose.scaleY
        val d = cos * pose.scaleY
        return listOf(
            a, b, c, d,
            pivot.x + cos * pose.x - sin * pose.y - a * pivot.x - c * pivot.y,
            pivot.y + sin * pose.x + cos * pose.y - b * pivot.x - d * pivot.y,
        )
    }

    @Test
    fun theFramesOfBotsAtWorkAreThirtyASecondAtTheSameMomentsForAll() {
        val start = 1_765_000_000_000
        val frames = generateSequence(start) { it + untilAvatarFrame(it) }.drop(1).takeWhile { it <= start + 10_000 }.toList()
        assertEquals(300, frames.size)
        // A bot that starts, or wakes late, joins the same frames.
        for (late in start..start + 100) assertTrue(late + untilAvatarFrame(late) in frames, "from $late")
    }

    private fun assertMatrix(expected: List<Float>, actual: List<Float>, what: String) {
        assertTrue(expected.indices.all { kotlin.math.abs(expected[it] - actual[it]) < if (it < 4) 0.001f else 0.03f }, "$what: expected $expected, was $actual")
    }
}

private val BODY_PERIODS = listOf(1800L, 1350, 1600, 2400, 2400, 1350, 1100, 1350, 1600, 1350)

/**
 * Family and milliseconds, the body's matrix, and the matrix of the eyes of pattern family % 4: the
 * web app's styles.css, stopped at that moment in Chrome and read back with getCTM().
 */
private const val WEB_POSES = """
        0 0 | 1.02 0 0 1 -1.2 2 | 1 0 0 0.94 -10.8 1.2
        0 400 | 1.0038 0 0 1 -0.2281 -0.0248 | 1 0 0 0.9636 -5.6919 0.3486
        0 1900 | 1.019 0 0 1 -1.1413 1.8777 | 1.0623 0 0 1.0711 2.3903 -8.0065
        0 3333 | 1.0127 0 0 1 -0.7603 1.084 | 1.0539 0 0 0.1215 0 0
        0 5555 | 1.0176 0 0 1 -1.0559 1.6998 | 1 0 0 0.9966 7.9072 3.7643
        1 0 | 1.04 0 0 0.96 -2.4 4.4 | 1 0 0 0.9892 8.5585 3.1811
        1 400 | 0.9875 0 0 1.0191 0.7499 -2.4247 | 1 0 0 0.9332 3.1861 7.2104
        1 1900 | 0.9656 0 0 1.0437 2.0654 -5.2751 | 1 0 0 1 -9.5977 2.4017
        1 3333 | 0.9606 0 0 1.0493 2.3639 -5.9218 | 0.9049 0 0 1.0958 0 -1.7458
        1 5555 | 1.0313 0 0 0.9698 -1.8793 3.2718 | 1.0633 0 0 1.0266 0 -6.7925
        2 0 | 0.9986 -0.0523 0.0523 0.9986 -4.0566 3.2747 | 1 0 0 0.9835 -2.2588 -1.2275
        2 400 | 1 0 0 1 0 0 | 1 0 0 1.0431 9.4517 2.0255
        2 1900 | 0.9998 -0.0217 0.0217 0.9998 -1.7022 1.3251 | 1.0494 0 0 1.0613 0 -8.9664
        2 3333 | 0.9989 -0.0465 0.0465 0.9989 -3.6122 2.8959 | 0.963 0 0 1.017 0 0
        2 5555 | 0.9987 0.0517 -0.0517 0.9987 4.1683 -2.9704 | 1.0003 0 0 0.9412 -10.6404 -3.5468
        3 0 | 0.9776 -0.0684 0.0684 0.9776 -2.7584 5.4449 | 1 0 0 1.006 8.8768 -3.0328
        3 400 | 0.9932 -0.0372 0.0372 0.9932 -1.8254 2.6403 | 1 0 0 0.9983 9.0442 -2.2263
        3 1900 | 1.0013 -0.0197 0.0197 1.0013 -1.2645 1.1043 | 1.0178 0 0 0.9222 -8.1744 3.0654
        3 3333 | 1.0323 0.0575 -0.0575 1.0323 1.5103 -5.3864 | 1.0312 0 0 0.9249 0 -3.3896
        3 5555 | 1.0224 0.0305 -0.0305 1.0224 0.4882 -3.1714 | 1.0052 0 0 0.9 0 8.1906
        4 0 | 0.9776 -0.0684 0.0684 0.9776 -2.7584 5.4449 | 1 0 0 0.94 -10.8 1.2
        4 400 | 0.9932 -0.0372 0.0372 0.9932 -1.8254 2.6403 | 1 0 0 0.9636 -5.6919 0.3486
        4 1900 | 1.0013 -0.0197 0.0197 1.0013 -1.2645 1.1043 | 1.0623 0 0 1.0711 2.3903 -8.0065
        4 3333 | 1.0323 0.0575 -0.0575 1.0323 1.5103 -5.3864 | 1.0539 0 0 0.1215 0 0
        4 5555 | 1.0224 0.0305 -0.0305 1.0224 0.4882 -3.1714 | 1 0 0 0.9966 7.9072 3.7643
        5 0 | 1.04 0 0 0.96 -2.4 2.4 | 1 0 0 0.9892 8.5585 3.1811
        5 400 | 0.9875 0 0 1.0125 0.7499 -0.7499 | 1 0 0 0.9332 3.1861 7.2104
        5 1900 | 0.9656 0 0 1.0344 2.0654 -2.0654 | 1 0 0 1 -9.5977 2.4017
        5 3333 | 0.9606 0 0 1.0394 2.3639 -2.3639 | 0.9049 0 0 1.0958 0 -1.7458
        5 5555 | 1.0313 0 0 0.9687 -1.8793 1.8793 | 1.0633 0 0 1.0266 0 -6.7925
        6 0 | 0.96 0 0 0.96 2.4 2.4 | 1 0 0 0.9835 -2.2588 -1.2275
        6 400 | 1.0525 0 0 1.0525 -3.1499 -3.1499 | 1 0 0 1.0431 9.4517 2.0255
        6 1900 | 1.0093 0 0 1.0093 -0.5573 -0.5573 | 1.0494 0 0 1.0613 0 -8.9664
        6 3333 | 0.9609 0 0 0.9609 2.3481 2.3481 | 0.963 0 0 1.017 0 0
        6 5555 | 0.9624 0 0 0.9624 2.2533 2.2533 | 1.0003 0 0 0.9412 -10.6404 -3.5468
        7 0 | 0.9976 -0.0698 0.0698 0.9976 -1.528 4.2439 | 1 0 0 1.006 8.8768 -3.0328
        7 400 | 0.9968 0.0797 -0.0797 0.9968 2.1049 -4.7081 | 1 0 0 0.9983 9.0442 -2.2263
        7 1900 | 0.997 0.0768 -0.0768 0.997 2.0198 -4.5359 | 1.0178 0 0 0.9222 -8.1744 3.0654
        7 3333 | 0.9991 0.0417 -0.0417 0.9991 1.054 -2.4834 | 1.0312 0 0 0.9249 0 -3.3896
        7 5555 | 0.9994 -0.0345 0.0345 0.9994 -0.7934 2.0873 | 1.0052 0 0 0.9 0 8.1906
        8 0 | 0.9986 -0.0523 0.0523 0.9986 -4.0566 3.2747 | 1 0 0 0.94 -10.8 1.2
        8 400 | 1 0 0 1 0 0 | 1 0 0 0.9636 -5.6919 0.3486
        8 1900 | 0.9998 -0.0217 0.0217 0.9998 -1.7022 1.3251 | 1.0623 0 0 1.0711 2.3903 -8.0065
        8 3333 | 0.9989 -0.0465 0.0465 0.9989 -3.6122 2.8959 | 1.0539 0 0 0.1215 0 0
        8 5555 | 0.9987 0.0517 -0.0517 0.9987 4.1683 -2.9704 | 1 0 0 0.9966 7.9072 3.7643
        9 0 | 1.04 0 0 0.96 -2.4 2.4 | 1 0 0 0.9892 8.5585 3.1811
        9 400 | 0.9875 0 0 1.0125 0.7499 -0.7499 | 1 0 0 0.9332 3.1861 7.2104
        9 1900 | 0.9656 0 0 1.0344 2.0654 -2.0654 | 1 0 0 1 -9.5977 2.4017
        9 3333 | 0.9606 0 0 1.0394 2.3639 -2.3639 | 0.9049 0 0 1.0958 0 -1.7458
        9 5555 | 1.0313 0 0 0.9687 -1.8793 1.8793 | 1.0633 0 0 1.0266 0 -6.7925
"""
