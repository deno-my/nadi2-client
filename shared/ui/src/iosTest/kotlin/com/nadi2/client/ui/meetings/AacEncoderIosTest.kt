package com.nadi2.client.ui.meetings

import com.nadi2.client.data.meetings.MeetingAudio
import com.nadi2.client.data.meetings.MeetingSound
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The phone's own encoder, without a microphone. */
class AacEncoderIosTest {
    @Test
    fun tenSecondsOfSoundBecomePacketsAtAboutTheBitRate() {
        val random = Random(1)
        // A tone and noise, as a pure tone needs far fewer bits than speech.
        val samples = ByteArray(10 * MeetingAudio.SAMPLE_RATE * 2)
        for (i in 0 until samples.size / 2) {
            val value = (8_000 * sin(2 * PI * 220 * i / MeetingAudio.SAMPLE_RATE) + random.nextInt(-6_000, 6_000)).toInt()
            samples[2 * i] = value.toByte()
            samples[2 * i + 1] = (value shr 8).toByte()
        }
        val encoder = assertNotNull(AacEncoder.create())
        val sounds = mutableListOf<MeetingSound>()
        val packed = PackedSound(encoder::encode, sounds::add)
        // In uneven parts, as a microphone gives them.
        var at = 0
        while (at < samples.size) {
            val size = minOf(1_230, samples.size - at)
            packed.add(samples.copyOfRange(at, at + size))
            at += size
        }
        packed.finish()
        encoder.close()
        val packets = 10_000 / MeetingAudio.PACKET_MILLIS.toInt()
        assertTrue(sounds.size in packets - 3..packets + 1, "${sounds.size} packets")
        assertTrue(sounds.all { it.bytes[0] == 0xFF.toByte() && it.peak > 1_000 && it.level > 0.3f })
        val rate = sounds.sumOf { it.bytes.size } * 8 / 10
        assertTrue(rate in 40_000..56_000, "$rate bits a second")
    }
}
