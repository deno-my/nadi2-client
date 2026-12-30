package com.nadi2.client.desktop.dev

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.data.calls.AudioEnd
import com.nadi2.client.data.calls.AudioListener
import com.nadi2.client.data.calls.AudioNews
import com.nadi2.client.data.calls.CallAudio
import com.nadi2.client.data.calls.EndOfSpeech
import com.nadi2.client.data.calls.LineEvent
import com.nadi2.client.data.calls.LiveLine
import com.nadi2.client.data.calls.SpeechMoment
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.math.log10
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/**
 * Tries the sound of a call with no call, server or account: a voice speaks, the microphone listens, and the person
 * can hear what it heard. That is kept in memory only, for the last [KEPT] seconds, and goes when the check stops.
 */
internal class SoundCheck(private val scope: CoroutineScope, private val audio: () -> CallAudio?, private val voice: suspend () -> ByteArray? = ::testVoice) {
    var isOn by mutableStateOf(false)
        private set
    var isOpen by mutableStateOf(false)
        private set
    var speaks by mutableStateOf(false)
        private set
    var gaps by mutableIntStateOf(0)
        private set

    /** How loud the microphone is, 0 being the loudest there is. */
    var decibels by mutableStateOf(SILENT)
        private set
    var end by mutableStateOf<AudioEnd?>(null)
        private set
    var muted by mutableStateOf(false)
        private set
    var ringing by mutableStateOf(false)
        private set
    var speed by mutableStateOf(1f)
        private set

    /** What a call that goes turn by turn makes of what is heard: whether the person speaks, or finished. */
    var moment by mutableStateOf<SpeechMoment?>(null)
        private set

    /** How many seconds of sound such a call would have sent of the last turn. */
    var turn by mutableStateOf(0f)
        private set

    private val heard = ArrayDeque<ByteArray>()
    private var ends = EndOfSpeech()

    /** What the microphone hears while its own recording is played is left out of it. */
    @Volatile
    private var playsBack = false
    private var now: CallAudio? = null
    private var run: Job? = null

    private val listener = object : AudioListener {
        override fun heard(pcm: ByteArray) {
            decibels = loudness(pcm)
            if (playsBack) return
            // Such a call hears nothing while the bot speaks.
            if (!speaks) follow(pcm)
            synchronized(heard) {
                heard += pcm
                while (heard.sumOf { it.size } > KEPT * SECOND) heard.removeFirst()
            }
        }

        override fun told(news: AudioNews) {
            when (news) {
                AudioNews.Open -> isOpen = true
                AudioNews.Held -> isOpen = false
                is AudioNews.Playing -> {
                    speaks = news.playing
                    if (news.playing) {
                        ends.startAnew()
                        moment = null
                    } else {
                        playsBack = false
                    }
                }
                is AudioNews.Gap -> gaps++
                AudioNews.Finished, AudioNews.Unplayable -> Unit
            }
        }
    }

    private fun follow(pcm: ByteArray) {
        for (now in ends.hear(pcm)) {
            moment = now
            if (now == SpeechMoment.BEGAN) continue
            turn = ends.turn?.let { (it.last - it.first) / LiveLine.SAMPLE_RATE.toFloat() } ?: 0f
            ends.startAnew()
        }
    }

    fun start() {
        if (run?.isActive == true) return
        end = null
        gaps = 0
        moment = null
        ends = EndOfSpeech()
        val audio = audio()
        if (audio == null) {
            end = AudioEnd.FAILED
            return
        }
        now = audio
        audio.mute(muted)
        audio.speed(speed)
        audio.ring(ringing)
        isOn = true
        run = scope.launch {
            try {
                end = audio.run(listener).takeIf { it != AudioEnd.CLOSED }
            } finally {
                now = null
                isOn = false
                isOpen = false
                speaks = false
                playsBack = false
                decibels = SILENT
                moment = null
                synchronized(heard) { heard.clear() }
            }
        }
    }

    fun stop() {
        now?.close()
    }

    fun speak() {
        scope.launch {
            val pcm = voice() ?: return@launch
            synchronized(heard) { heard.clear() }
            now?.play(LineEvent.Sound(pcm, Duration.ZERO))
        }
    }

    fun quiet() {
        now?.flush()
    }

    fun playBack() {
        val pcm = synchronized(heard) { heard.toList().also { heard.clear() } }
        if (pcm.isEmpty()) return
        now?.flush()
        playsBack = true
        now?.play(LineEvent.Sound(pcm.reduce(ByteArray::plus), Duration.ZERO))
    }

    fun mute(on: Boolean) {
        muted = on
        now?.mute(on)
    }

    fun ring(on: Boolean) {
        ringing = on
        now?.ring(on)
    }

    fun speed(value: Float) {
        speed = value
        now?.speed(value)
    }

    companion object {
        const val SILENT = -90f
        const val KEPT = 40
        private const val SECOND = LiveLine.SAMPLE_RATE * 2

        fun loudness(pcm: ByteArray): Float {
            val samples = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            if (samples.remaining() == 0) return SILENT
            var sum = 0.0
            while (samples.hasRemaining()) samples.get().toDouble().let { sum += it * it }
            val loud = sqrt(sum / (pcm.size / 2)) / Short.MAX_VALUE
            return if (loud <= 0) SILENT else (20 * log10(loud)).toFloat().coerceAtLeast(SILENT)
        }
    }
}

private const val WORDS = "Hello, this is the test voice. While I speak, please talk over me. Say your name, and count from one to ten. " +
    "Afterwards, press Hear the microphone. You should hear yourself, and you should not hear me. " +
    "One, two, three, four, five, six, seven, eight, nine, ten. That is all. Thank you."

/** Words spoken by the Mac itself. Only they are in the file, which is gone at once. */
private suspend fun testVoice(): ByteArray? = withContext(Dispatchers.IO) {
    val file = Files.createTempFile("nadi2-test-voice", ".wav")
    try {
        val say = ProcessBuilder("/usr/bin/say", "-o", file.toString(), "--data-format=LEI16@${LiveLine.SAMPLE_RATE}", WORDS)
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        if (runInterruptible { say.waitFor() } == 0) samplesOf(Files.readAllBytes(file)) else null
    } finally {
        Files.deleteIfExists(file)
    }
}

/** The sound in a WAV file: the content of its part `data`. */
internal fun samplesOf(wav: ByteArray): ByteArray? {
    var at = 12
    while (at + 8 <= wav.size) {
        val size = ByteBuffer.wrap(wav, at + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        if (size < 0) return null
        if (String(wav, at, 4, Charsets.US_ASCII) == "data") return wav.copyOfRange(at + 8, minOf(at + 8 + size, wav.size))
        at += 8 + size + size % 2
    }
    return null
}
