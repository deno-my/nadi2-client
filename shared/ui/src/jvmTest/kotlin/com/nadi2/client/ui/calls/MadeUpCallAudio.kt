package com.nadi2.client.ui.calls

import com.nadi2.client.data.calls.AudioEnd
import com.nadi2.client.data.calls.AudioListener
import com.nadi2.client.data.calls.AudioNews
import com.nadi2.client.data.calls.CallAudio
import com.nadi2.client.data.calls.LineEvent
import com.nadi2.client.data.calls.LiveLine
import com.nadi2.client.data.thread.AudioClip
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred

/** The sound of one call without a device. A test is the microphone and the speaker. */
internal class MadeUpCallAudio(private val may: Boolean = true, private val opens: Boolean = true) : CallAudio {
    @Volatile
    private var listener: AudioListener? = null
    private val end = CompletableDeferred<AudioEnd>()

    /** Whether the microphone was asked for. */
    @Volatile
    var asked = false
        private set
    val isOpen: Boolean get() = listener != null

    /** What the bot said, and what else was asked of the sound. */
    val played = CopyOnWriteArrayList<String>()
    val done = CopyOnWriteArrayList<String>()

    override suspend fun allowed(): Boolean {
        asked = true
        return may
    }

    override suspend fun run(listener: AudioListener): AudioEnd {
        this.listener = listener
        if (opens) listener.told(AudioNews.Open)
        try {
            return end.await()
        } finally {
            this.listener = null
        }
    }

    override fun close() {
        end.complete(AudioEnd.CLOSED)
    }

    /** The words of a made-up live voice are the letters of its sound. The tones of a call are real sound. */
    override fun play(sound: LineEvent.Sound) {
        played += if (sound.pcm.size > 1_000) "tone" else sound.pcm.decodeToString()
        listener?.told(AudioNews.Playing(true))
    }

    override fun play(clip: AudioClip) {
        played += clip.bytes.decodeToString()
        listener?.told(AudioNews.Playing(true))
    }

    /** The clip was heard to its end. */
    fun finished() = listOf(AudioNews.Playing(false), AudioNews.Finished).forEach { listener?.told(it) }

    /** The person speaks for a second and is then silent. */
    fun hears() = SPEECH.asList().chunked(PART).forEach { listener?.heard(it.toByteArray()) }

    override fun flush() {
        done += "flush"
    }

    override fun mute(muted: Boolean) {
        done += "mute $muted"
    }

    override fun speed(speed: Float) {
        done += "speed $speed"
    }

    override fun ring(on: Boolean) {
        done += "ring $on"
    }

    private companion object {
        /** The bytes of 40 ms. */
        const val PART = 1_920
        const val RATE = LiveLine.SAMPLE_RATE

        /** Five syllables of a voice, made of numbers alone, and 1.4 seconds of silence. */
        val SPEECH: ByteArray = run {
            val samples = ShortArray((2.4 * RATE).toInt()) { i ->
                val syllable = i / (0.2 * RATE)
                val at = syllable % 1 / 0.75
                if (syllable >= 5 || at >= 1) return@ShortArray 0
                val voice = (1..20).sumOf { n -> sin(2 * PI * n * 120 * i / RATE) / (1 + ((n * 120 - 600) / 300.0).pow(2)) }
                (1_800 * sin(PI * at).pow(0.5) * voice).toInt().toShort()
            }
            ByteArray(samples.size * 2) { (samples[it / 2].toInt() shr (8 * (it % 2))).toByte() }
        }
    }
}
