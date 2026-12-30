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
import com.nadi2.client.ui.bots.Channel.TILT
import com.nadi2.client.ui.bots.Channel.WIDE
import com.nadi2.client.ui.bots.Channel.WINK
import com.nadi2.client.ui.bots.Channel.X
import com.nadi2.client.ui.bots.Channel.Y
import com.nadi2.client.ui.bots.Channel.YAW
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

/*
 * Ported to Kotlin and changed from Botijo 0.2.0, which is under the MIT License.
 * Copyright (c) 2026 Sergio Zamarro. The full licence text is in NOTICE.
 */

/** What a bot is doing, as its face and body show it. */
enum class BotState {
    /** Nothing: it holds still. */
    REST,
    THINKING,
    SEARCHING,
    READING,
    WORKING,
    WRITING,

    /** It has a question or needs an approval. */
    WAITING,

    /** Finished: shown for a moment, with a cheer. */
    SUCCESS,

    /** Failed: shown for a moment. */
    ERROR,

    /** The model did not answer and is asked again. */
    CONFUSED,

    /** The model's usage limit was reached. */
    SLEEPING,

    /** The person talks on a call. */
    LISTENING,

    /** The bot talks on a call. */
    SPEAKING,
    ;

    /** A state of a job that goes on, which may be long. */
    internal val isJob: Boolean get() = this == THINKING || this == SEARCHING || this == READING || this == WORKING || this == WRITING
}

/** Where a bot is in its state. */
internal class Beat(
    /** Seconds the bot has been alive. */
    val time: Double,
    /** Seconds since the state began. */
    val since: Double,
    /** From 0 to 1, different for each bot. */
    val phase: Double,
    /** How loud a voice is, from 0 to 1, or null where nobody measures it. */
    val level: Double?,
    /** How many times the body looks the same in one full roll. */
    val sides: Int,
)

internal class StateSpec(
    /** Channels that differ from the resting pose. */
    val pose: Map<Channel, Double> = emptyMap(),
    /** Second of the motion that best sums it up, shown when the bot may not move. */
    val still: Double = 0.0,
    /** Depth and period, in seconds, of the breathing. */
    val breath: Pair<Double, Double> = 0.014 to 3.4,
    /** The eyes are crosses. */
    val crossed: Boolean = false,
    val blinks: Boolean = true,
    /** The gesture that begins the state. */
    val enter: Gesture? = null,
    /** Seconds after which the bot holds still in this state. One that can last for hours must not draw frames all along. */
    val settles: Double = Double.POSITIVE_INFINITY,
    /** Movement on top of the pose. */
    val motion: (BotPose, Beat) -> Unit = { _, _ -> },
)

/** How a body crouches and rises when it turns to something else. */
private val PERK = doubleArrayOf(0.12, -0.08, -0.03, 0.0)

private fun sideOf(step: Double): Double = if (step.mod(2.0) != 0.0) 1.0 else -1.0

private const val WORK_STEP = 0.7

internal val BotState.spec: StateSpec
    get() = when (this) {
        BotState.REST -> Rest
        BotState.THINKING -> Thinking
        BotState.SEARCHING -> Searching
        BotState.READING -> Reading
        BotState.WORKING -> Working
        BotState.WRITING -> Writing
        BotState.WAITING -> Waiting
        BotState.SUCCESS -> Success
        BotState.ERROR -> Failure
        BotState.CONFUSED -> Confused
        BotState.SLEEPING -> Sleeping
        BotState.LISTENING -> Listening
        BotState.SPEAKING -> Speaking
    }

private val Rest = StateSpec(settles = 0.0)

private val Listening = StateSpec(mapOf(GROW to 1.12, TILT to 6.0, PITCH to 0.06), still = 0.3) { pose, beat ->
    val level = beat.level ?: (0.4 + wave(beat.time, 1.3) * 0.25)
    pose[PUFF] += level * 0.05
    pose[RIPPLE] += 0.15 + level * 0.9
    pose[GLOW] = 0.1 + level * 0.5
    pose[TILT] += wave(beat.time, 3.6) * 2
}

private val Thinking = StateSpec(mapOf(MELT to 0.42, RIPPLE to 0.95, PITCH to 0.3), still = 1.1) { pose, beat ->
    val side = sway(beat.time, 5.2, 5.0, 0.12)
    pose[YAW] = side * 0.36
    pose[TILT] = side * -5 + wave(beat.time, 2.6) * 1.2
    pose[GLOW] = 0.24 + wave(beat.time, 1.7) * 0.2
}

private val Reading = StateSpec(mapOf(OPEN to 0.8, GROW to 1.14), still = 3.65) { pose, beat ->
    paced(beat.since, 1.5) { line, along ->
        val end = 0.2 + noise(line, beat.phase) * 0.35
        pose[YAW] = lerp(-0.5, end, floor(along * 5) / 4)
        pose[PITCH] = 0.04 - line.mod(3.0) * 0.15
    }
    pose[TILT] = pose[YAW] * 9
    pose[X] = pose[YAW] * 5
}

private val Searching = StateSpec(mapOf(GROW to 1.2), still = 0.6) { pose, beat ->
    paced(beat.since, 1.1) { step, along ->
        val side = sideOf(step)
        pose[YAW] = side * (0.34 + noise(step, beat.phase) * 0.26)
        pose[PITCH] = noise(step + 0.5, beat.phase) * 0.8 - 0.42
        pose[X] = side * 5
        pose[TILT] = side * 8
        pose[SQUASH] += trace(PERK, along)
    }
}

private val Working = StateSpec(mapOf(OPEN to 0.54, WIDE to 1.16, GROW to 1.1, PITCH to -0.08), still = 0.35) { pose, beat ->
    val step = floor(beat.since / WORK_STEP)
    val progress = beat.since / WORK_STEP - step
    val push = sin(ease(progress * 2.4) * PI)
    pose[YAW] = wave(beat.time, 2.8) * 0.14
    pose[SQUASH] += push * 0.07
    pose[FLOAT] -= push * 1.6
    if (beat.sides > 1) {
        pose[ROLL] = (step + ease(progress * 2)) * TAU / beat.sides
    } else {
        pose[TILT] = sideOf(step) * 8
        pose[X] = sideOf(step) * 1.6
    }
}

private val Writing = StateSpec(mapOf(PUFF to 0.92, OPEN to 0.7, GROW to 1.1, PITCH to -0.24), still = 1.3) { pose, beat ->
    paced(beat.since, 0.22) { key, along ->
        val column = key.mod(13.0)
        val isBack = column > 10
        pose[X] = if (isBack) -8.0 else column * 1.7 - 8
        pose[YAW] = pose[X] * 0.04
        pose[TILT] = if (isBack) -8.0 else 4.0
        pose[SQUASH] += noise(key, beat.phase) * 0.27 * (1 - ease(along * 2))
    }
}

private val Speaking = StateSpec(still = 0.52) { pose, beat ->
    val level = beat.level ?: babble(beat.time)
    pose[SQUASH] += 0.05 - level * 0.19
    pose[FLOAT] -= level * 2.4
    pose[RIPPLE] += level * 0.35
    pose[GLOW] = level * 0.3
    pose[PITCH] += level * 0.05
    pose[YAW] = wave(beat.time, 5.3) * 0.17
    pose[TILT] = wave(beat.time, 3.1) * 3.4
}

private val Waiting = StateSpec(mapOf(GROW to 1.18, PITCH to 0.04), still = 0.5, enter = Gesture.HOP, settles = 7.0) { pose, beat ->
    pose[TILT] = sway(beat.time, 3.4, 4.0) * 8
}

private val Confused = StateSpec(mapOf(GROW to 1.14, PITCH to 0.14), still = 1.0) { pose, beat ->
    paced(beat.since, 2.0) { step, along ->
        val side = sideOf(step)
        pose[TILT] = side * 13
        pose[WINK] = side * 0.5
        pose[SQUASH] += trace(PERK, along)
    }
}

private val Success = StateSpec(mapOf(ARC to 1.0), still = 0.36, enter = Gesture.CHEER) { pose, beat ->
    val bounce = abs(wave(beat.time, 1.3))
    pose[FLOAT] -= bounce * 3.4
    pose[SQUASH] += (0.45 - bounce) * 0.06
    pose[TILT] = wave(beat.time, 2.6) * 4
}

private val Failure = StateSpec(mapOf(SAG to 0.7, TILT to -7.0), still = 0.55, crossed = true, blinks = false, enter = Gesture.SHAKE) { pose, beat ->
    val glitch = noise(floor(beat.time * 3.2), beat.phase) > 0.76
    pose[X] += if (glitch) wave(beat.time, 0.07) * 1.7 else 0.0
    pose[TILT] += if (glitch) wave(beat.time, 0.09) * 2.4 else 0.0
}

private val Sleeping = StateSpec(
    mapOf(ARC to -1.0, SAG to 1.0, SQUASH to 0.05, TILT to 7.0, PITCH to -0.12),
    still = 1.15, breath = 0.045 to 4.6, blinks = false, settles = 14.0,
) { pose, beat -> pose[TILT] += wave(beat.time, 9.2) * 1.6 }

/** Something a bot does once, on top of its state. */
internal enum class Gesture(
    val seconds: Double,
    /** Values each channel goes through, evenly spread along the gesture, as if the bot were at rest. Each ends there. */
    val track: Map<Channel, DoubleArray> = emptyMap(),
    /** Speed given to some channels at the start. */
    val kick: Map<Channel, Double> = emptyMap(),
    /** Whole turns around itself, like a top. */
    val spins: Int = 0,
    /** Whole somersaults. */
    val flips: Int = 0,
    /** A sweep of light crosses the body. */
    val gleams: Boolean = false,
) {
    HOP(0.5, kick = mapOf(Y to -112.0, SQUASH to -2.6)),
    SHAKE(
        0.78,
        mapOf(
            YAW to doubleArrayOf(0.0, 1.1, 0.0, -1.0, 0.0, 0.7, 0.0, -0.4, 0.0, 0.2, 0.0, 0.0, 0.0),
            X to doubleArrayOf(0.0, 6.0, 0.0, -5.0, 0.0, 4.0, 0.0, -2.0, 0.0, 1.0, 0.0, 0.0, 0.0),
        ),
    ),
    CHEER(1.1, mapOf(ARC to doubleArrayOf(1.0, 0.0)), mapOf(Y to -134.0, SQUASH to -3.0), spins = 1, gleams = true),
    FLIP(0.62, kick = mapOf(Y to -168.0, SQUASH to -3.2), flips = 1),
    ROLL_OVER(
        1.1,
        mapOf(
            X to doubleArrayOf(0.0, -10.0, 0.0, 12.0, 9.0, 0.0),
            FLOAT to doubleArrayOf(0.0, 0.0, -4.0, -4.0, 0.0, 0.0),
            SQUASH to doubleArrayOf(0.0, 0.1, 0.0, 0.0, 0.05, 0.0),
        ),
        flips = 1,
    ),
    STRETCH(
        1.45,
        mapOf(
            SQUASH to doubleArrayOf(0.0, 0.15, -0.25, -0.25, -0.25, 0.15, 0.0),
            TILT to doubleArrayOf(0.0, 0.0, -15.0, 0.0, 15.0, 0.0, 0.0),
            OPEN to doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 1.0),
        ),
    ),
}
