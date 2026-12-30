package com.nadi2.client.ui.bots

import com.nadi2.client.ui.bots.Channel.ROLL
import com.nadi2.client.ui.bots.Channel.SWAY
import com.nadi2.client.ui.bots.Channel.TILT
import com.nadi2.client.ui.bots.Channel.X
import com.nadi2.client.ui.bots.Channel.Y
import com.nadi2.client.ui.bots.Channel.YAW
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.round
import kotlin.math.tanh

/*
 * Ported to Kotlin and changed from Botijo 0.2.0, which is under the MIT License.
 * Copyright (c) 2026 Sergio Zamarro. The full licence text is in NOTICE.
 */

/** The pose of [state] at the second [time] of its life, [since] seconds after it began. */
internal fun aim(state: BotState, traits: BotTraits, sides: Int, time: Double, since: Double, level: Double? = null): BotPose {
    val spec = state.spec
    val pose = BotPose()
    pose[YAW] = traits.side * SIDE_YAW
    for ((channel, value) in spec.pose) pose[channel] = value
    val (depth, period) = spec.breath
    pose[Channel.SQUASH] += wave(time, period) * depth
    spec.motion(pose, Beat(time, since, traits.phase, level, sides))
    return pose
}

/** The one pose that stands for [state] where nothing may move. */
internal fun stillPose(state: BotState, traits: BotTraits, sides: Int): BotPose = aim(state, traits, sides, state.spec.still, state.spec.still)

private const val SIDE_YAW = 0.16

/** Where a bot looks, from -1 to 1 each way. */
internal data class Attention(val across: Double, val down: Double) {
    companion object {
        /** Toward something that is [across] and [down] from the middle of a bot [width] points wide. */
        fun toward(width: Double, across: Double, down: Double): Attention {
            val distance = hypot(across, down)
            if (distance == 0.0) return Attention(0.0, 0.0)
            val turn = tanh(distance / max(90.0, width * 1.4)) / distance
            return Attention(across * turn, down * turn)
        }
    }
}

/** A gesture under way. */
private class Act(val gesture: Gesture, val start: Double)

/**
 * A bot that moves. Its springs carry it from one [state] to the next, so nothing jumps. It starts
 * in the still pose of its state.
 */
internal class BotPuppet(private val traits: BotTraits, private val mold: Mold, state: BotState) {
    var state: BotState = state
        private set
    private var pose = stillPose(state, traits, mold.sides)
    private val speed = BotPose.motionless()
    private var acts = emptyList<Act>()

    /** Seconds the bot has been alive, and since its state began. */
    private var time = state.spec.still
    private var since = 0.0

    /** Seconds it has been at one job, whatever the steps, and when it next stretches its legs. */
    private var busy = 0.0
    private var breaks = 0
    private var nextBreak = breakAfter(0.0)

    private var lid = 0.0
    private val open = Gaze().also { it.aim(traits.eyes, pose, state.spec.crossed) }
    private val goal = Gaze()
    private val shown = Gaze()

    /** Where a pointer is, for a bot at rest that turns to it. */
    var attention: Attention? = null

    /** How loud a voice on a call is, from 0 to 1, where somebody measures it. */
    var level: Double? = null

    /** Goes on to [next], with the gesture that begins it. */
    fun direct(next: BotState) {
        if (next == state) return
        if (!next.isJob && next != BotState.CONFUSED) {
            busy = 0.0
            breaks = 0
            nextBreak = breakAfter(0.0)
        }
        state = next
        since = 0.0
        // Turns that do not show are forgotten, or the body would roll all the way back.
        val lap = TAU / mold.sides
        pose[ROLL] -= round(pose[ROLL] / lap) * lap
        next.spec.enter?.let(::play)
    }

    fun play(gesture: Gesture) {
        if (acts.any { it.gesture == gesture }) return
        for ((channel, value) in gesture.kick) if (channel != Y || pose[Y] > HIGH) speed[channel] = value
        acts = acts + Act(gesture, time)
    }

    /** Moves the bot forward. False once it has nothing to do, and no frame is needed until something changes. */
    fun advance(seconds: Double): Boolean {
        val lively = since < state.spec.settles
        val target = if (lively) aim(state, traits, mold.sides, time, since, level) else stillPose(state, traits, mold.sides)
        attention?.let { attend(target, it) }
        for (act in acts) {
            val along = (time - act.start) / act.gesture.seconds
            for ((channel, values) in act.gesture.track) target[channel] += trace(values, along) - channel.rest
        }
        target[SWAY] = (-speed[X] * 0.09 - speed[TILT] * 0.03).coerceIn(-MOST_SWAY, MOST_SWAY)
        val leap = attention?.let { square(it.across * LOOK_YAW - pose[YAW]) + square(it.down * LOOK_PITCH + pose[Channel.PITCH]) } ?: 0.0
        integrate(pose, speed, target, seconds, 1 + leap * EAGERNESS)
        val blinking = moveEyes(seconds, lively)
        time += seconds
        since += seconds
        acts = acts.filter { time - it.start < it.gesture.seconds }
        if (state.isJob) stretchLegs(seconds)
        return lively || acts.isNotEmpty() || blinking || !isCalm(pose, speed, target)
    }

    private fun attend(target: BotPose, to: Attention) {
        target[YAW] = target[YAW] * OWN_LOOK + to.across * LOOK_YAW
        target[Channel.PITCH] = target[Channel.PITCH] * OWN_LOOK - to.down * LOOK_PITCH
        target[TILT] += pose[YAW] * LEAN
        target[X] += pose[YAW] * SHIFT
        target[Channel.SQUASH] -= pose[Channel.PITCH] * STRETCHED
    }

    /** Whether the eyes are still on their way. */
    private fun moveEyes(seconds: Double, lively: Boolean): Boolean {
        val spec = state.spec
        val blink = if (lively && spec.blinks) blinkAt(time, traits.phase) else 0.0
        lid += (blink - lid) * (1 - exp(-LID_RATE * seconds))
        if (lid < UNSEEN) lid = 0.0
        goal.aim(traits.eyes, pose, spec.crossed)
        open.approach(goal, 1 - exp(-GAZE_RATE * seconds))
        val arrived = open.isAt(goal)
        if (arrived) open.copyFrom(goal)
        return !arrived || lid > 0
    }

    /** On a long job, now and then something else for a moment: each bot at its own times. */
    private fun stretchLegs(seconds: Double) {
        busy += seconds
        if (busy < nextBreak) return
        play(BREAKS[(noise(breaks + 0.5, traits.phase) * BREAKS.size).toInt().coerceAtMost(BREAKS.lastIndex)])
        breaks++
        nextBreak = breakAfter(busy)
    }

    private fun breakAfter(from: Double): Double = from + lerp(SHORTEST_WAIT, LONGEST_WAIT, noise(breaks.toDouble(), traits.phase))

    /** Fills [frame] with the bot as it is now. */
    fun draw(frame: BotFrame, small: Boolean) {
        shown.blink(open, lid)
        frame.fill(mold, traits.gap, turned(), time, shown, state.spec.crossed, small)
    }

    /** The pose with the whole turns of a gesture, which no spring knows of. */
    fun turned(): BotPose {
        if (acts.none { it.gesture.spins != 0 || it.gesture.flips != 0 }) return pose
        return pose.copy().also { turned ->
            for (act in acts) {
                val along = ease((time - act.start) / act.gesture.seconds)
                turned[YAW] += act.gesture.spins * along * TAU
                turned[TILT] += act.gesture.flips * along * 360
            }
        }
    }

    /** Whether it does something else for a moment on a long job. */
    val isOnBreak: Boolean get() = acts.any { it.gesture in BREAKS }

    /** How far a sweep of light has crossed the body, from 0 to 1. */
    val gleam: Double get() = acts.firstOrNull { it.gesture.gleams }?.let { ((time - it.start) / it.gesture.seconds).coerceIn(0.0, 1.0) } ?: 0.0

    companion object {
        /** Seconds at a job between two breaks. */
        const val SHORTEST_WAIT = 40.0
        const val LONGEST_WAIT = 95.0
        private val BREAKS = listOf(Gesture.FLIP, Gesture.ROLL_OVER, Gesture.STRETCH)
        private const val HIGH = -10.0
        private const val MOST_SWAY = 9.0
        private const val GAZE_RATE = 26.0
        private const val LID_RATE = 70.0
        private const val UNSEEN = 0.001
        private const val OWN_LOOK = 0.25
        private const val LOOK_YAW = 0.62
        private const val LOOK_PITCH = 0.5
        private const val LEAN = 5.0
        private const val SHIFT = 2.6
        private const val STRETCHED = 0.08
        private const val EAGERNESS = 2.0

        private fun square(value: Double) = value * value

        /** Fills [frame] with the one still drawing of a bot in [state]. */
        fun drawStill(frame: BotFrame, traits: BotTraits, mold: Mold, state: BotState, small: Boolean) {
            val pose = stillPose(state, traits, mold.sides)
            val gaze = Gaze().also { it.aim(traits.eyes, pose, state.spec.crossed) }
            frame.fill(mold, traits.gap, pose, state.spec.still, gaze, state.spec.crossed, small)
        }
    }
}
