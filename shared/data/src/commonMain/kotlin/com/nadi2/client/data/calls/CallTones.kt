package com.nadi2.client.data.calls

import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.time.Duration

/** Two short notes each, for a person who does not look at the screen. They are played as the bot's voice is, after what waits of it. */
internal object CallTones {
    /** The connection is away: the second note is lower. */
    val away: LineEvent.Sound by lazy { notes(587.33, 440.0) }

    /** It is back: the second note is higher. */
    val back: LineEvent.Sound by lazy { notes(440.0, 587.33) }

    private const val NOTE = LiveLine.SAMPLE_RATE * 12 / 100
    private const val EDGE = LiveLine.SAMPLE_RATE / 100

    /** A sixth of the loudest there is. */
    private const val LOUD = 5_400

    private fun notes(vararg pitches: Double): LineEvent.Sound {
        val pcm = ByteArray(pitches.size * NOTE * 2)
        for ((n, pitch) in pitches.withIndex()) for (i in 0 until NOTE) {
            // Without soft edges each note would click.
            val edge = min(1.0, min(i, NOTE - i) / EDGE.toDouble())
            val sample = (LOUD * edge * sin(2 * PI * pitch * i / LiveLine.SAMPLE_RATE)).toInt()
            val at = (n * NOTE + i) * 2
            pcm[at] = sample.toByte()
            pcm[at + 1] = (sample shr 8).toByte()
        }
        return LineEvent.Sound(pcm, Duration.ZERO)
    }
}
