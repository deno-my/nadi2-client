package com.nadi2.client.data.calls

import com.nadi2.client.data.calls.SpeechMoment.BEGAN
import com.nadi2.client.data.calls.SpeechMoment.FINISHED
import com.nadi2.client.data.calls.SpeechMoment.NOTHING
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** When a turn begins and ends, over made-up speech and noise. */
class EndOfSpeechTest {
    private val numbers = SpeechNumbers()
    private val made = MadeUpSound()

    /** Each moment with the second it came in. It goes on after a turn, as a call does. */
    private fun moments(sound: FloatArray, ends: EndOfSpeech = EndOfSpeech(numbers), part: Int = 1_920): List<Pair<SpeechMoment, Double>> {
        val pcm = sound.pcm()
        return buildList {
            for (from in pcm.indices step part) {
                val news = ends.hear(pcm.copyOfRange(from, minOf(from + part, pcm.size)))
                news.forEach { add(it to (from + part).toDouble() / SECOND) }
                if (FINISHED in news || NOTHING in news) ends.startAnew()
            }
        }
    }

    private fun List<Pair<SpeechMoment, Double>>.assertTurn(from: Double, to: Double) {
        assertEquals(listOf(BEGAN, FINISHED), map { it.first }, "$this")
        assertEquals(from + 0.2, this[0].second, 0.25, "began: $this")
        assertEquals(to + PAUSE, this[1].second, 0.2, "finished: $this")
    }

    private val room get() = made.hiss(12.0, -65.0)

    @Test
    fun aSentenceIsOneTurn() {
        moments(room with made.silence(1.0) + made.words(3.0)).assertTurn(1.0, 4.0)
    }

    @Test
    fun theSizeOfThePartsDoesNotMatter() {
        val sound = room with made.silence(1.0) + made.words(2.0)
        val whole = moments(sound).map { it.first }
        for (part in listOf(1, 333, 960, 7_001)) assertEquals(whole, moments(sound, part = part).map { it.first }, "$part bytes")
    }

    @Test
    fun aShortPauseIsInTheMiddleOfASentence() {
        moments(room with made.silence(1.0) + made.words(1.5) + made.silence(0.9) + made.words(1.5)).assertTurn(1.0, 4.9)
        // A longer one is not.
        assertEquals(listOf(BEGAN, FINISHED, BEGAN, FINISHED), moments(room with made.silence(1.0) + made.words(1.5) + made.silence(1.6) + made.words(1.5)).map { it.first })
    }

    @Test
    fun yesIsATurn() {
        for (pitch in listOf(85.0, 120.0, 210.0, 320.0)) {
            moments(room with made.silence(1.0) + made.words(0.3, pitch = pitch)).assertTurn(1.0, 1.3)
        }
    }

    @Test
    fun aNoisyRoomIsNotSomeoneSpeaking() {
        for (noise in listOf(made.hiss(9.5, -40.0), made.fan(9.5, -30.0), made.crowd(9.5, -45.0))) assertEquals(emptyList(), moments(noise))
    }

    @Test
    fun aTurnEndsInANoisyRoomToo() {
        for ((name, noise) in listOf("hiss" to made.hiss(14.0, -40.0), "fan" to made.fan(14.0, -35.0), "crowd" to made.crowd(14.0, -48.0))) {
            // The noise is known by then.
            val found = moments(noise with made.silence(5.0) + made.words(3.0, -20.0))
            assertEquals(listOf(BEGAN, FINISHED), found.map { it.first }, name)
            assertEquals(8.0 + PAUSE, found[1].second, 0.4, "$name: $found")
        }
    }

    @Test
    fun aNoisyRoomFromTheFirstMomentHoldsNothingUpForLong() {
        val found = moments(made.fan(14.0, -32.0) with made.silence(0.3) + made.words(3.0, -20.0))
        assertEquals(listOf(BEGAN, FINISHED), found.map { it.first })
        assertTrue(found[1].second < 3.3 + PAUSE + 2.5, "$found")
    }

    @Test
    fun aFanThatStartsWhileThePersonSpeaksBecomesPartOfTheRoom() {
        val found = moments(room with made.silence(1.0) + made.words(3.0, -30.0) with made.silence(3.0) + made.fan(9.0, -40.0))
        assertEquals(listOf(BEGAN, FINISHED), found.map { it.first })
        assertTrue(found[1].second < 4.0 + 4.0 + PAUSE + 0.5, "$found")
    }

    @Test
    fun aClickOrACoughIsNotATurn() {
        assertEquals(emptyList(), moments(made.hiss(9.5, -65.0) with made.silence(1.0) + made.click(-15.0) + made.silence(1.0) + made.cough(-15.0) + made.silence(1.0) + made.click(-10.0) + made.silence(0.2) + made.click(-10.0)))
    }

    @Test
    fun aClickDoesNotHoldTheEndUp() {
        moments(room with made.silence(1.0) + made.words(2.0) + made.silence(0.6) + made.click(-15.0)).assertTurn(1.0, 3.0)
    }

    @Test
    fun veryQuietSpeechIsHeard() {
        moments(made.hiss(9.0, -72.0) with made.silence(1.0) + made.words(3.0, -52.0)).assertTurn(1.0, 4.0)
        val whispered = moments(made.hiss(9.0, -65.0) with made.silence(1.0) + made.whisper(3.0, -45.0))
        assertEquals(listOf(BEGAN, FINISHED), whispered.map { it.first }, "$whispered")
    }

    @Test
    fun someoneWhoTalksForVeryLongIsLetFinishAtAShorterPause() {
        val found = moments(made.hiss(66.0, -65.0) with made.words(62.0) + made.silence(0.8) + made.words(1.0))
        assertEquals(listOf(BEGAN, FINISHED), found.map { it.first }.take(2))
        assertEquals(62.6, found[1].second, 0.2)
    }

    @Test
    fun aTurnHasALongestLength() {
        val found = moments(made.words(125.0))
        assertEquals(120.0, found.first { it.first == FINISHED }.second, 0.5)
    }

    @Test
    fun silenceIsToldAfterAWhile() {
        assertEquals(listOf(NOTHING to 10.0, NOTHING to 20.0), moments(made.hiss(20.5, -65.0)).map { (what, at) -> what to at.toInt().toDouble() })
        // Not to someone who begins right then.
        assertEquals(listOf(BEGAN, FINISHED), moments(made.hiss(16.0, -65.0) with made.silence(9.85) + made.words(3.0)).map { it.first })
    }

    @Test
    fun theRecordingIsWhatWasSaid() {
        val sound = TurnSound(EndOfSpeech(numbers), numbers)
        val pcm = (made.hiss(9.0, -65.0) with made.silence(4.0) + made.words(2.0)).pcm()
        for (from in pcm.indices step 1_920) if (FINISHED in sound.hear(pcm.copyOfRange(from, minOf(from + 1_920, pcm.size)))) break
        val wav = sound.recording()
        assertContentEquals("RIFF".encodeToByteArray(), wav.copyOf(4))
        val seconds = (wav.size - 44) / 2.0 / TurnSound.RATE
        assertEquals(2.6, seconds, 0.15)
        // Nothing of the words is missing: they begin right after what is kept before them.
        val levels = (44 until wav.size - 640 step 640).map { at -> level(wav, at, 320) }
        assertTrue(levels.take(11).all { it < 0.003 }, "$levels")
        assertTrue(levels.drop(14).take(8).any { it > 0.03 }, "$levels")
    }

    @Test
    fun aRecordingKeepsItsPitch() {
        fun tone(rate: Int, waves: Int) = FloatArray(rate) { 0.5f * sin(2 * PI * waves * it / rate).toFloat() }
        val made = TurnSound.forSpeech(tone(24_000, 1_000).pcm())
        val right = tone(16_000, 1_000).pcm()
        assertEquals(right.size, made.size)
        for (i in 200 until 31_000 step 2) assertTrue(abs(sample(made, i) - sample(right, i)) < 0.01, "$i")
        // What a recording with fewer samples cannot hold is left out, and does not come back as another tone.
        assertTrue(level(TurnSound.forSpeech(tone(24_000, 10_000).pcm()), 2_000, 10_000) < 0.02)
    }

    private fun sample(pcm: ByteArray, at: Int) = ((pcm[at + 1].toInt() shl 8) or (pcm[at].toInt() and 0xff)) / 32_768.0

    private fun level(pcm: ByteArray, from: Int, samples: Int) = sqrt((0 until samples).sumOf { sample(pcm, from + it * 2).let { s -> s * s } } / samples)

    private companion object {
        /** Bytes of sound. */
        const val SECOND = 48_000
        const val PAUSE = 1.2
    }
}
