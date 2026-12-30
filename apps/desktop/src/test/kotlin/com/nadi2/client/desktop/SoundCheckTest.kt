package com.nadi2.client.desktop

import com.nadi2.client.data.calls.AudioEnd
import com.nadi2.client.data.calls.AudioListener
import com.nadi2.client.data.calls.AudioNews
import com.nadi2.client.data.calls.CallAudio
import com.nadi2.client.data.calls.LineEvent
import com.nadi2.client.data.calls.SpeechMoment
import com.nadi2.client.data.thread.AudioClip
import com.nadi2.client.desktop.dev.SoundCheck
import com.nadi2.client.desktop.dev.samplesOf
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel

/** The developers' sound check, on made-up sound. */
class SoundCheckTest {
    private class FakeAudio : CallAudio {
        lateinit var listener: AudioListener
        val asked = mutableListOf<String>()
        val played = mutableListOf<ByteArray>()
        val ends = CompletableDeferred<AudioEnd>()

        override suspend fun allowed() = true

        override suspend fun run(listener: AudioListener): AudioEnd {
            this.listener = listener
            listener.told(AudioNews.Open)
            return ends.await()
        }

        override fun close() {
            ends.complete(AudioEnd.CLOSED)
        }

        override fun play(sound: LineEvent.Sound) {
            played += sound.pcm
        }

        override fun play(clip: AudioClip) = Unit

        override fun flush() {
            asked += "flush"
        }

        override fun mute(muted: Boolean) {
            asked += "mute $muted"
        }

        override fun speed(speed: Float) {
            asked += "speed $speed"
        }

        override fun ring(on: Boolean) {
            asked += "ring $on"
        }
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private var audio = FakeAudio()
    private val check = SoundCheck(scope, { FakeAudio().also { audio = it } }, voice = { byteArrayOf(9, 9) })

    @Test
    fun whatTheMicrophoneHeardCanBeHeardAndIsGoneAfterwards() {
        check.start()
        assertTrue(check.isOpen)
        check.speak()
        audio.listener.heard(byteArrayOf(1, 2))
        audio.listener.heard(byteArrayOf(3, 4))
        check.playBack()
        // What is heard of its own recording is not recorded again.
        audio.listener.heard(byteArrayOf(5, 6))
        check.playBack()
        assertEquals(listOf(listOf<Byte>(9, 9), listOf<Byte>(1, 2, 3, 4)), audio.played.map { it.toList() })
        audio.listener.told(AudioNews.Playing(false))
        audio.listener.heard(byteArrayOf(7, 8))
        check.stop()
        assertFalse(check.isOn || check.isOpen)
        assertNull(check.end)
        check.start()
        check.playBack()
        assertTrue(audio.played.isEmpty(), "nothing is left of the time before")
        scope.cancel()
    }

    /** A hum with the ups and downs of words, or silence. */
    private fun sound(seconds: Double, loud: Boolean) = ByteBuffer.allocate((seconds * 24_000).toInt() * 2).order(ByteOrder.LITTLE_ENDIAN).also { pcm ->
        for (i in 0 until pcm.capacity() / 2) {
            val at = i / 24_000.0
            val wave = (1..6).sumOf { sin(2 * PI * 150 * it * at) / it }
            pcm.putShort(if (loud) (3_000 * wave * abs(sin(PI * 4 * at))).toInt().toShort() else 0)
        }
    }.array()

    private fun hear(pcm: ByteArray) = pcm.toList().chunked(1_920).forEach { audio.listener.heard(it.toByteArray()) }

    @Test
    fun itShowsWhenThePersonBeganAndFinished() {
        check.start()
        hear(sound(0.5, loud = false))
        assertNull(check.moment)
        hear(sound(1.0, loud = true))
        assertEquals(SpeechMoment.BEGAN, check.moment)
        hear(sound(1.4, loud = false))
        assertEquals(SpeechMoment.FINISHED, check.moment)
        assertEquals(1.6f, check.turn, 0.2f)
        audio.listener.told(AudioNews.Playing(true))
        hear(sound(1.0, loud = true))
        assertNull(check.moment, "a call hears nothing while the bot speaks")
        audio.listener.told(AudioNews.Playing(false))
        hear(sound(10.1, loud = false))
        assertEquals(SpeechMoment.NOTHING, check.moment)
        check.stop()
        assertNull(check.moment)
        scope.cancel()
    }

    @Test
    fun onlyTheLastSecondsAreKept() {
        check.start()
        val second = 48_000
        repeat(SoundCheck.KEPT + 5) { audio.listener.heard(ByteArray(second) { _ -> it.toByte() }) }
        check.playBack()
        assertEquals(SoundCheck.KEPT * second, audio.played.single().size)
        assertEquals(5, audio.played.single().first())
        scope.cancel()
    }

    @Test
    fun whatIsChosenHoldsFromTheStartAndAnEndIsTold() {
        check.mute(true)
        check.speed(1.5f)
        check.start()
        assertEquals(listOf("mute true", "speed 1.5", "ring false"), audio.asked)
        audio.ends.complete(AudioEnd.NO_MICROPHONE)
        assertEquals(AudioEnd.NO_MICROPHONE, check.end)
        assertFalse(check.isOn)
        val packagedOnly = SoundCheck(scope, { null })
        packagedOnly.start()
        assertEquals(AudioEnd.FAILED, packagedOnly.end)
    }

    @Test
    fun theSoundOfAWavFileIsFound() {
        fun part(name: String, content: ByteArray) = name.toByteArray() + ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(content.size).array() + content
        val wav = "RIFF....WAVE".toByteArray() + part("fmt ", ByteArray(16)) + part("FLLR", ByteArray(3)) + 0 + part("data", byteArrayOf(1, 2, 3, 4))
        assertContentEquals(byteArrayOf(1, 2, 3, 4), samplesOf(wav))
        assertNull(samplesOf(wav.copyOf(30)))
        assertEquals(0f, SoundCheck.loudness(byteArrayOf(-1, 127, 1, -128)), 0.1f)
        assertEquals(SoundCheck.SILENT, SoundCheck.loudness(ByteArray(4)))
    }
}
