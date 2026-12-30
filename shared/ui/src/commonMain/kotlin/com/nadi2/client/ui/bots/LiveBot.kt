package com.nadi2.client.ui.bots

import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * A bot on screen that can move. It has a [BotPuppet] only while it does: one that holds still
 * costs nothing and is drawn from its picture ([StillBots]).
 */
@Stable
internal class LiveBot(private val drawing: BotDrawing) {
    private var puppet: BotPuppet? = null
    private var state: BotState? = null
    private var attention: Attention? = null
    private var moving = false
    private var last = NEVER

    /** Another number for each frame. 0 while the bot holds still, as its picture shows it. Read while drawing. */
    var frame by mutableIntStateOf(0)
        private set
    private var frames = 0

    private val drawn = arrayOfNulls<Drawn>(2)

    private class Drawn(val painter: BotPainter) {
        val frame = BotFrame()
        var of = 0
    }

    /**
     * The bot is now in [next]. With [seen] it goes there from the state it was in, with that state's
     * gesture; a bot shown for the first time, or one nobody saw change, is simply in it.
     */
    fun be(next: BotState, seen: Boolean = true) {
        val before = state
        if (before == next && puppet != null) return
        state = next
        when {
            before != null && before != next && seen -> wake(before).direct(next)
            next == BotState.REST -> stop()
            // A state that comes to an end by itself has done so, unless it has only just come on screen.
            before == null || next.spec.settles == Double.POSITIVE_INFINITY || !seen -> {
                puppet = null
                wake(next)
            }
        }
    }

    /** Holds the bot still in [next]. */
    fun hold(next: BotState) {
        state = next
        stop()
    }

    /** Turns a resting bot to [to], or back to the front. */
    fun look(to: Attention?) {
        attention = to
        if (to == null && puppet == null) return
        wake(state ?: BotState.REST).attention = to
    }

    private fun wake(from: BotState): BotPuppet = puppet ?: BotPuppet(drawing.traits, moldOf(drawing.shape), from).also {
        puppet = it
        moving = true
        last = NEVER
    }

    private fun stop() {
        puppet = null
        moving = false
        frame = 0
    }

    /**
     * Moves the bot on to [now], in milliseconds. Each copy of it on screen calls this, and the first
     * in a frame moves them all. False once it holds still and needs no more frames.
     */
    fun advanceTo(now: Long): Boolean {
        val puppet = puppet ?: return false
        if (last != NEVER && now - last in 0 until SAME_FRAME) return moving
        val seconds = if (last == NEVER) 0.0 else ((now - last) / 1000.0).coerceIn(0.0, LONGEST_STEP)
        last = now
        moving = puppet.advance(seconds)
        if (moving || attention != null) frame = ++frames else stop()
        return moving
    }

    /** Whether there is something left to move. */
    val isAwake: Boolean get() = puppet != null

    /** Draws the bot as it moves. False if it holds still. */
    fun DrawScope.draw(small: Boolean): Boolean {
        val now = frame
        val puppet = puppet
        if (now == 0 || puppet == null) return false
        val index = if (small) 1 else 0
        val drawn = drawn[index] ?: Drawn(BotPainter(tonesOf(drawing.color), small)).also { drawn[index] = it }
        if (drawn.of != now) {
            puppet.draw(drawn.frame, small)
            drawn.of = now
        }
        with(drawn.painter) { paint(drawn.frame, gleam = puppet.gleam) }
        return true
    }

    /** The pose, for a photo that moves as a body would. Null if it holds still. */
    fun pose(): BotPose? = if (frame == 0) null else puppet?.turned()

    private companion object {
        const val NEVER = Long.MIN_VALUE

        /** Copies of a bot that draw within so many milliseconds are in the same frame. */
        const val SAME_FRAME = 7L

        /** A bot that was not drawn for a while goes on from where it was. */
        const val LONGEST_STEP = 0.1
    }
}

/** The bots on screen. All copies of one bot are the same [LiveBot], so they move as one. */
internal object LiveBots {
    private data class Key(val clock: () -> Long, val id: String, val drawing: BotDrawing)

    private class Shared(val bot: LiveBot) {
        var copies = 0
    }

    private val shown = HashMap<Key, Shared>()

    /** One copy of a bot. Remember it: the bot is forgotten with its last copy. */
    class Copy(clock: () -> Long, id: String, drawing: BotDrawing) : RememberObserver {
        private val key = Key(clock, id, drawing)
        val bot: LiveBot = shown.getOrPut(key) { Shared(LiveBot(drawing)) }.also { it.copies++ }.bot

        override fun onRemembered() = Unit

        override fun onForgotten() {
            val shared = shown[key] ?: return
            if (--shared.copies == 0) shown.remove(key)
        }

        override fun onAbandoned() = onForgotten()
    }
}
