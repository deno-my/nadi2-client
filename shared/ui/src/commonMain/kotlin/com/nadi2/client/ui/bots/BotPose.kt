package com.nadi2.client.ui.bots

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tanh

/*
 * Ported to Kotlin and changed from Botijo 0.2.0, which is under the MIT License.
 * Copyright (c) 2026 Sergio Zamarro. The full licence text is in NOTICE.
 */

/**
 * Everything that can move in a bot. Distances are in units of its 100 by 100 canvas and angles in
 * radians, unless said otherwise. Each channel follows its target through its own spring ([Channel]).
 */
internal class BotPose(private val values: DoubleArray = DoubleArray(Channel.entries.size) { Channel.entries[it].rest }) {
    operator fun get(channel: Channel): Double = values[channel.ordinal]

    operator fun set(channel: Channel, value: Double) {
        values[channel.ordinal] = value
    }

    fun copy(): BotPose = BotPose(values.copyOf())

    companion object {
        /** No speed in any channel. */
        fun motionless(): BotPose = BotPose(DoubleArray(Channel.entries.size))
    }
}

/** In an object of their own, as [Channel] needs them before the rest of this file is ready. */
private object Springs {
    val BODY = Spring(150.0, 13.0)
    val JELLY = Spring(120.0, 9.0)
    val LOOK = Spring(130.0, 17.0)
    val EYES = Spring(420.0, 32.0)
}

/** One thing that moves: its value at rest, and what pulls it to its target. */
internal enum class Channel(val rest: Double, val spring: Spring?) {
    /** Sideways shift. */
    X(0.0, Spring(260.0, 17.0)),

    /** Jump height, negative upwards. A gesture kicks it and gravity does the rest. */
    Y(0.0, null),

    /** Vertical shift that gravity ignores, negative upwards. */
    FLOAT(0.0, Springs.BODY),

    /** Lean, in degrees. */
    TILT(0.0, Springs.BODY),

    /** Turns the body like a wheel. The face stays upright. */
    ROLL(0.0, Spring(230.0, 17.0)),

    /** Positive is short and wide, negative is tall and thin. */
    SQUASH(0.0, Spring(270.0, 13.0)),

    /** Size of the body. */
    PUFF(1.0, Spring(260.0, 15.0)),

    /** How much the body sinks into its lower half, from 0 to 1. */
    SAG(0.0, Springs.JELLY),

    /** How much the shape softens into a circle, from 0 to 1. */
    MELT(0.0, Springs.JELLY),

    /** Height of the waves that run along the edge. */
    RIPPLE(0.0, Spring(80.0, 7.0)),

    /** How far the top trails behind the bottom. */
    SWAY(0.0, Spring(210.0, 8.0)),

    /** Turn to the sides. Positive looks right. */
    YAW(0.0, Springs.LOOK),

    /** Nod. Positive looks up. */
    PITCH(0.0, Springs.LOOK),

    /** How open the eyes are, from 0 to 1. */
    OPEN(1.0, Springs.EYES),

    /** -1 closes the left eye, 1 closes the right one. */
    WINK(0.0, Spring(700.0, 45.0)),

    /** Width of the eyes. */
    WIDE(1.0, Springs.EYES),

    /** Bends the eyes: 1 is happy, -1 is asleep. */
    ARC(0.0, Springs.EYES),

    /** Size of the eyes. */
    GROW(1.0, Spring(300.0, 17.0)),

    /** Light inside the body, from 0 to 1. */
    GLOW(0.0, Spring(120.0, 20.0)),
}

internal class Spring(val stiffness: Double, val damping: Double)

private const val STEP = 1.0 / 120
private const val GRAVITY = 640.0
private const val BOUNCE = 0.3
private const val DIVE = 45.0
private const val IMPACT = 0.018
private const val SPLASH = 0.05
private const val CALM = 0.004
private val SPRUNG = Channel.entries.filter { it.spring != null }

/** Moves [pose] towards [target] for [seconds]. [hurry] is how many times faster than the rest the eyes turn. */
internal fun integrate(pose: BotPose, speed: BotPose, target: BotPose, seconds: Double, hurry: Double = 1.0) {
    val count = max(1, ceil(seconds / STEP).toInt())
    val slice = seconds / count
    repeat(count) {
        for (channel in SPRUNG) {
            val spring = channel.spring!!
            val step = if (spring === Springs.LOOK) slice * hurry else slice
            speed[channel] += (spring.stiffness * (target[channel] - pose[channel]) - spring.damping * speed[channel]) * step
            pose[channel] += speed[channel] * step
        }
        pose[Channel.PUFF] = max(0.0, pose[Channel.PUFF])
        fall(pose, speed, slice)
    }
}

private fun fall(pose: BotPose, speed: BotPose, seconds: Double) {
    if (pose[Channel.Y] >= 0 && speed[Channel.Y] >= 0) return
    speed[Channel.Y] += GRAVITY * seconds
    pose[Channel.Y] += speed[Channel.Y] * seconds
    if (pose[Channel.Y] < 0) return
    val landing = speed[Channel.Y]
    speed[Channel.SQUASH] += landing * IMPACT
    speed[Channel.RIPPLE] += landing * SPLASH
    speed[Channel.Y] = if (landing > DIVE) landing * -BOUNCE else 0.0
    pose[Channel.Y] = 0.0
}

/** Whether [pose] has arrived at [target] and stays there. */
internal fun isCalm(pose: BotPose, speed: BotPose, target: BotPose): Boolean =
    pose[Channel.Y] == 0.0 && SPRUNG.all { abs(pose[it] - target[it]) < CALM && abs(speed[it]) < CALM * 10 }

/** Goes round once every [period] seconds, from -1 to 1. */
internal fun wave(time: Double, period: Double, offset: Double = 0.0): Double = sin((time / period + offset) * PI * 2)

/** A number from 0 to 1 that looks random, the same each time for the same [step] and [phase]. */
internal fun noise(step: Double, phase: Double): Double {
    val value = sin(step * 127.1 + phase * 311.7) * 43758.5453
    return value - floor(value)
}

internal fun ease(progress: Double): Double {
    val t = progress.coerceIn(0.0, 1.0)
    return t * t * (3 - 2 * t)
}

/** Goes from value to value. [progress] is 0 on the first, 1 on the last. */
internal fun trace(values: DoubleArray, progress: Double): Double {
    val way = progress.coerceIn(0.0, 1.0) * (values.size - 1)
    val step = floor(way).toInt()
    val from = values[step]
    return lerp(from, values.getOrElse(step + 1) { from }, ease(way - step))
}

/** Splits time into steps, some longer than others, so that nothing ticks. */
internal inline fun <T> paced(time: Double, seconds: Double, use: (step: Double, along: Double) -> T): T {
    val way = time / seconds + wave(time, seconds * 4) * 0.25
    val step = floor(way)
    return use(step, way - step)
}

private const val BLINK_EVERY = 3.6
private const val BLINK_HALF = 0.085

/** How shut the eyes are [elapsed] seconds into a blink. */
internal fun lidAt(elapsed: Double): Double = max(0.0, 1 - abs(elapsed - BLINK_HALF) / BLINK_HALF)

internal fun blinkAt(time: Double, phase: Double): Double {
    val step = floor(time / BLINK_EVERY)
    val elapsed = time - step * BLINK_EVERY - noise(step, phase) * (BLINK_EVERY - 0.8)
    val twice = noise(step + 0.5, phase) > 0.78
    return max(lidAt(elapsed), if (twice) lidAt(elapsed - 0.27) else 0.0)
}

/** How loud made-up speech is, from 0 to 1. */
internal fun babble(time: Double): Double {
    val phrase = ease(wave(time, 3.1) * 1.4 + 0.95)
    val syllable = 0.36 + 0.34 * wave(time, 0.21) + 0.24 * wave(time, 0.34, 0.3) + 0.18 * wave(time, 0.13, 0.7)
    return max(0.0, syllable) * phrase
}

/** Swings from side to side and rests at each. */
internal fun sway(time: Double, period: Double, hold: Double, offset: Double = 0.0): Double = tanh(wave(time, period, offset) * hold)
