package com.nadi2.client.data.calls

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * All that decides when a person began and finished speaking, the same on every device. These are tuned by
 * ear, so change them here and nowhere else. Levels are in decibels, 0 being the loudest there is.
 */
class SpeechNumbers(
    /** Speech begins this much over the noise of the room. */
    val overNoise: Float = 11f,

    /** Once they speak, less is enough, as words fade at their end. */
    val stillOverNoise: Float = 6f,

    /** Sound this much under the person's own voice is not them: a television, or people further away. */
    val underVoice: Float = 20f,

    /** Quieter than this is silence in any room. */
    val quietest: Float = -62f,

    /** How alike two waves of a voice are, from 0 to 1. Clicks, coughs and rustling have no waves that repeat. */
    val voiced: Float = 0.5f,

    /** So much of a voice, within [beginsWithin], begins a turn. A click or a cough has less, and "yes" has more. */
    val begins: Duration = 100.milliseconds,
    val beginsWithin: Duration = 500.milliseconds,

    /**
     * Whispering has no voice in it. So much sound that comes and goes as words do, within [whisperWithin], begins
     * a turn too, once the noise of the room is known.
     */
    val whisper: Duration = 500.milliseconds,
    val whisperWithin: Duration = 1.seconds,

    /** Quiet for this long ends the turn. A shorter pause is one in the middle of a sentence. */
    val pause: Duration = 1_200.milliseconds,

    /** Someone who has talked for [long] gets less time for a pause, and none after [longest]. */
    val long: Duration = 60.seconds,
    val longPause: Duration = 600.milliseconds,
    val longest: Duration = 120.seconds,

    /** Nobody said anything for this long. */
    val nothing: Duration = 10.seconds,

    /** How much is kept before the first and after the last sound of a turn, as words begin and end softly. */
    val around: Duration = 300.milliseconds,

    /** The noise of the room is the quietest that was heard in this time, so a fan that starts is noise after it. */
    val noiseWithin: Duration = 4.seconds,

    /** The noise taken for granted until the room was heard for [noiseWithin]. */
    val firstNoise: Float = -50f,
)

enum class SpeechMoment {
    /** The person speaks, and did so already for a moment. */
    BEGAN,

    /** They have finished, or talked for as long as one turn can be. */
    FINISHED,

    /** They said nothing for a while. */
    NOTHING,
}

/**
 * Tells from the sound of the microphone when the person began and finished speaking. It knows the noise of
 * the room and hears whether a sound has a voice in it. It keeps no sound but the last few hundredths of a second.
 */
class EndOfSpeech(private val numbers: SpeechNumbers = SpeechNumbers()) {
    private val meter = SoundMeter()
    private val noise = NoiseFloor(numbers)

    /** What the last frames were, the newest last. */
    private val lately = ArrayDeque<Frame>()
    private var heard = 0
    private var began: Int? = null
    private var lastSpeech = 0

    /** How loud the person speaks, sinking slowly so that a shout does not count for long. */
    private var voice = SoundMeter.SILENCE

    private class Frame(val number: Int, val loud: Boolean, val voiced: Boolean)

    val speaks: Boolean get() = began != null

    /** How loud the noise of the room is. */
    val noiseLevel: Float get() = noise.level

    /** Where the turn that goes on begins and ends in what was heard since [startAnew], in samples. Null when nobody has spoken. */
    val turn: IntRange?
        get() = began?.let { first ->
            val around = numbers.around.frames
            max(0, first - around) * SoundMeter.FRAME until min(heard, lastSpeech + 1 + around) * SoundMeter.FRAME
        }

    /** The next turn. What is known of the noise in the room stays. */
    fun startAnew() {
        meter.startAnew()
        lately.clear()
        heard = 0
        began = null
        lastSpeech = 0
        voice = SoundMeter.SILENCE
    }

    /** Hears [pcm]: PCM16, little-endian, one channel at [LiveLine.SAMPLE_RATE], in parts of any size. After [SpeechMoment.FINISHED] the rest of it is left out. */
    fun hear(pcm: ByteArray): List<SpeechMoment> = buildList {
        meter.hear(pcm) { level, likeness ->
            if (lastOrNull() != SpeechMoment.FINISHED && lastOrNull() != SpeechMoment.NOTHING) next(level, likeness)?.let(::add)
        }
    }

    private fun next(level: Float, likeness: Float): SpeechMoment? {
        val now = heard++
        noise.hear(level)
        voice -= SINKING
        val first = began
        val over = if (first == null) numbers.overNoise else numbers.stillOverNoise
        val loud = level > max(numbers.quietest, noise.level + over) && (first == null || level > voice - numbers.underVoice)
        val voiced = loud && likeness > numbers.voiced
        if (voiced) voice = max(voice, level)
        lately += Frame(now, loud, voiced)
        while (lately.size > numbers.whisperWithin.frames) lately.removeFirst()
        if (first == null) {
            begin()?.let {
                began = it
                lastSpeech = now
                return SpeechMoment.BEGAN
            }
            val quiet = lately.takeLast(numbers.beginsWithin.frames).none { it.voiced }
            return if (quiet && heard >= numbers.nothing.frames) SpeechMoment.NOTHING else null
        }
        // One loud frame is a click, and does not make the pause any shorter.
        if (loud && lately.takeLast(SOME).count { it.loud } * 2 > SOME) lastSpeech = now
        val spoken = now - first
        val pause = if (spoken >= numbers.long.frames) numbers.longPause else numbers.pause
        return if (now - lastSpeech >= pause.frames || spoken >= numbers.longest.frames) SpeechMoment.FINISHED else null
    }

    /** The frame in which the person began to speak, once that is sure. */
    private fun begin(): Int? {
        val short = lately.takeLast(numbers.beginsWithin.frames)
        if (short.count { it.voiced } >= numbers.begins.frames) return short.first { it.loud }.number
        if (!noise.known || lately.count { it.loud } < numbers.whisper.frames) return null
        // Words have gaps between them. Something that was switched on has none.
        val gaps = lately.zipWithNext().count { (one, next) -> one.loud && !next.loud }
        return if (gaps >= GAPS) lately.first { it.loud }.number else null
    }

    private companion object {
        /** How much the voice is taken to sink in each frame: two decibels a second. */
        const val SINKING = 0.04f
        const val SOME = 5
        const val GAPS = 2
    }
}

private val Duration.frames: Int get() = (inWholeMilliseconds / SoundMeter.FRAME_MILLIS).toInt()

/** The quietest level of the last seconds, over a tenth of a second so that a dropped frame does not count as a silent room. */
private class NoiseFloor(numbers: SpeechNumbers) {
    private val smooth = ArrayDeque<Float>()

    /** The quietest of each part of the time, the newest last. */
    private val parts = ArrayDeque(List(PARTS) { numbers.firstNoise })
    private val partFrames = numbers.noiseWithin.frames / PARTS
    private var frames = 0

    val level: Float get() = parts.min()

    /** The room was heard for long enough. */
    val known: Boolean get() = frames >= PARTS * partFrames

    fun hear(level: Float) {
        smooth += level
        if (smooth.size > SMOOTH) smooth.removeFirst()
        if (smooth.size < SMOOTH) return
        val now = smooth.average().toFloat()
        if (frames++ % partFrames == 0) {
            parts.removeFirst()
            parts += now
        } else {
            parts[parts.lastIndex] = min(parts.last(), now)
        }
    }

    private companion object {
        const val PARTS = 8
        const val SMOOTH = 5
    }
}

/** Cuts sound into frames of [FRAME_MILLIS], and says of each how loud it is and how much it is like a voice. */
internal class SoundMeter {
    private var half: Byte? = null
    private val frame = FloatArray(FRAME)
    private var filled = 0

    // Takes out what is under a voice: hum, wind and steps.
    private var in1 = 0f
    private var in2 = 0f
    private var out1 = 0f
    private var out2 = 0f

    /** The last hundredths of a second with every third sample, which is enough to find the waves of a voice. */
    private val coarse = FloatArray(WINDOW + LONGEST_WAVE)

    fun startAnew() {
        half = null
        filled = 0
        in1 = 0f
        in2 = 0f
        out1 = 0f
        out2 = 0f
        coarse.fill(0f)
    }

    /** [then] gets the level in decibels and the likeness of each frame that is full. */
    fun hear(pcm: ByteArray, then: (level: Float, likeness: Float) -> Unit) {
        var at = 0
        half?.let { low ->
            if (pcm.isEmpty()) return
            half = null
            add(sample(low, pcm[at++]), then)
        }
        while (at + 1 < pcm.size) {
            add(sample(pcm[at], pcm[at + 1]), then)
            at += 2
        }
        if (at < pcm.size) half = pcm[at]
    }

    private fun add(sample: Float, then: (Float, Float) -> Unit) {
        val out = B0 * (sample - 2 * in1 + in2) - A1 * out1 - A2 * out2
        in2 = in1
        in1 = sample
        out2 = out1
        out1 = out
        frame[filled++] = out
        if (filled < FRAME) return
        filled = 0
        var sum = 0f
        for (one in frame) sum += one * one
        val step = FRAME / 3
        coarse.copyInto(coarse, 0, step)
        for (i in 0 until step) coarse[coarse.size - step + i] = (frame[i * 3] + frame[i * 3 + 1] + frame[i * 3 + 2]) / 3
        then(if (sum <= 0f) SILENCE else max(SILENCE, 10 * log10(sum / FRAME)), likeness())
    }

    /** How well the newest sound fits onto itself a wave earlier, at the best length of a wave. */
    private fun likeness(): Float {
        val from = LONGEST_WAVE
        var own = 0f
        for (i in 0 until WINDOW) own += coarse[from + i] * coarse[from + i]
        if (own <= 0f) return 0f
        var best = 0f
        for (wave in SHORTEST_WAVE..LONGEST_WAVE) {
            var both = 0f
            var earlier = 0f
            for (i in 0 until WINDOW) {
                val before = coarse[from + i - wave]
                both += coarse[from + i] * before
                earlier += before * before
            }
            if (both > 0f && earlier > 0f) best = max(best, both / sqrt(own * earlier))
        }
        return best
    }

    companion object {
        const val FRAME_MILLIS = 20

        /** Samples in a frame. */
        const val FRAME = LiveLine.SAMPLE_RATE / 1_000 * FRAME_MILLIS
        const val SILENCE = -90f

        /** In samples of [coarse], 8,000 a second: a voice has from 70 to 400 waves a second. */
        private const val SHORTEST_WAVE = 20
        private const val LONGEST_WAVE = 114
        private const val WINDOW = 240

        /** A second-order filter that lets pass what is over 120 waves a second. */
        private val TURN = 2 * PI * 120 / LiveLine.SAMPLE_RATE
        private val ALPHA = sin(TURN) / sqrt(2.0)
        private val B0 = ((1 + cos(TURN)) / 2 / (1 + ALPHA)).toFloat()
        private val A1 = (-2 * cos(TURN) / (1 + ALPHA)).toFloat()
        private val A2 = ((1 - ALPHA) / (1 + ALPHA)).toFloat()

        private fun sample(low: Byte, high: Byte): Float = ((high.toInt() shl 8) or (low.toInt() and 0xff)) / 32_768f
    }
}

/**
 * The sound of one turn: what was heard since the microphone opened, cut to what the person said. It is in
 * memory only, and what came long before they spoke is not kept at all.
 */
internal class TurnSound(private val ends: EndOfSpeech, numbers: SpeechNumbers) {
    private val parts = ArrayDeque<ByteArray>()

    /** Where in the turn [parts] begins, in bytes. */
    private var from = 0
    private var size = 0
    private val before = (numbers.whisperWithin + numbers.around).frames * SoundMeter.FRAME * 2

    init {
        ends.startAnew()
    }

    /** What happened with [pcm]. */
    fun hear(pcm: ByteArray): List<SpeechMoment> {
        parts += pcm
        size += pcm.size
        val moments = ends.hear(pcm)
        while (!ends.speaks && size - parts.first().size > before) {
            val gone = parts.removeFirst().size
            size -= gone
            from += gone
        }
        return moments
    }

    /** What the person said, as a WAV file. */
    fun recording(): ByteArray {
        val turn = ends.turn ?: return wav(ByteArray(0))
        val all = ByteArray(size)
        var at = 0
        for (part in parts) {
            part.copyInto(all, at)
            at += part.size
        }
        val first = (turn.first * 2 - from).coerceIn(0, size)
        return wav(forSpeech(all.copyOfRange(first, (turn.last * 2 + 2 - from).coerceIn(first, size))))
    }

    companion object {
        /** Samples a second of a recording. Speech recognition works with these, and it is a third less to send. */
        const val RATE = 16_000

        private const val REACH = 12
        private const val CUTOFF = 0.3

        /** How much each sample around a new one counts: for one that lies on an old sample, and one between two. */
        private val WEIGHTS = listOf(0.0, 0.5).map { between ->
            val weights = DoubleArray(2 * REACH) { i ->
                val x = i - REACH + 1 - between
                val wave = if (abs(x) < 1e-9) 2 * CUTOFF else sin(2 * PI * CUTOFF * x) / (PI * x)
                wave * (0.5 + 0.5 * cos(PI * x / REACH))
            }
            val sum = weights.sum()
            FloatArray(weights.size) { (weights[it] / sum).toFloat() }
        }

        /** [pcm] at [LiveLine.SAMPLE_RATE] with [RATE] samples a second: two for every three. */
        fun forSpeech(pcm: ByteArray): ByteArray {
            val samples = pcm.size / 2
            val made = samples * 2 / 3
            val out = ByteArray(made * 2)
            for (i in 0 until made) {
                val at = i * 3 / 2
                val weights = WEIGHTS[i % 2]
                var sum = 0f
                for (w in weights.indices) {
                    val from = at - REACH + 1 + w
                    if (from in 0 until samples) sum += weights[w] * ((pcm[from * 2 + 1].toInt() shl 8) or (pcm[from * 2].toInt() and 0xff))
                }
                val sample = sum.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                out[i * 2] = sample.toByte()
                out[i * 2 + 1] = (sample shr 8).toByte()
            }
            return out
        }

        private fun wav(pcm: ByteArray): ByteArray {
            val head = ByteArray(44)
            fun text(at: Int, value: String) = value.encodeToByteArray().copyInto(head, at)
            fun number(at: Int, value: Int, bytes: Int = 4) = repeat(bytes) { head[at + it] = (value shr (8 * it)).toByte() }
            text(0, "RIFF")
            number(4, 36 + pcm.size)
            text(8, "WAVEfmt ")
            number(16, 16)
            number(20, 1, 2)
            number(22, 1, 2)
            number(24, RATE)
            number(28, RATE * 2)
            number(32, 2, 2)
            number(34, 16, 2)
            text(36, "data")
            number(40, pcm.size)
            return head + pcm
        }
    }
}
