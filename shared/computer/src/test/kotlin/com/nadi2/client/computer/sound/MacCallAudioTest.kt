package com.nadi2.client.computer.sound

import com.nadi2.client.computer.host.eventually
import com.nadi2.client.data.calls.AudioEnd
import com.nadi2.client.data.calls.AudioListener
import com.nadi2.client.data.calls.AudioNews
import com.nadi2.client.data.calls.LineEvent
import com.nadi2.client.data.thread.AudioClip
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue

/**
 * The program that does the sound of a call, over its real pipe but with a made-up device, which hears just what it
 * plays. No microphone is opened and macOS asks nothing. Skipped unless NADI2_CALL_SOUND_DEMO names one built with
 * `./gradlew :shared:computer:buildCallSoundDemo`.
 */
class MacCallAudioTest {
    private val program = System.getenv("NADI2_CALL_SOUND_DEMO")

    private class Ear : AudioListener {
        private val sound = ByteArrayOutputStream()
        val news = CopyOnWriteArrayList<AudioNews>()

        /** All that was heard, without the silence. */
        val words: ByteArray get() = synchronized(sound) { sound.toByteArray() }.filter { it != 0.toByte() }.toByteArray()
        val size: Int get() = synchronized(sound) { sound.size() }

        /** The size of each part with words in it. */
        val parts = CopyOnWriteArrayList<Int>()

        override fun heard(pcm: ByteArray) {
            if (pcm.any { it != 0.toByte() }) parts += pcm.size
            synchronized(sound) { sound.write(pcm) }
        }

        override fun told(news: AudioNews) {
            this.news += news
        }
    }

    /** [tenths] of a second of sound, in which each tenth has a number of its own, from [first]. */
    private fun sound(tenths: Int, first: Int = 10, pause: Duration = Duration.ZERO) = LineEvent.Sound(ByteArray(tenths * TENTH) { (first + it / TENTH).toByte() }, pause)

    /** One call, which the test ends with its last line. */
    private fun call(vararg wrong: String, before: MacCallAudio.() -> Unit = {}, test: suspend CoroutineScope.(MacCallAudio, Ear, Deferred<AudioEnd>) -> Unit) {
        assumeTrue("NADI2_CALL_SOUND_DEMO is not set", program != null)
        runBlocking {
            val audio = MacCallAudio(listOf(program) + wrong)
            audio.before()
            val ear = Ear()
            val run = async(Dispatchers.Default) { audio.run(ear) }
            try {
                test(audio, ear, run)
            } finally {
                run.cancelAndJoin()
            }
        }
    }

    private suspend fun Ear.opened() = eventually("the microphone is open") { AudioNews.Open in news && size > 0 }

    @Test
    fun theBotIsPlayedWholeAndInOrderAndThePersonIsHeard() = call { audio, ear, run ->
        ear.opened()
        val first = sound(3)
        val second = sound(4, first = 20, pause = 100.milliseconds)
        audio.play(first)
        audio.play(second)
        eventually("all is heard") { ear.words.size >= first.pcm.size + second.pcm.size }
        assertContentEquals(first.pcm + second.pcm, ear.words)
        eventually("the bot has finished") { ear.news.lastOrNull() == AudioNews.Finished }
        assertEquals(listOf(AudioNews.Open, AudioNews.Playing(true), AudioNews.Playing(false), AudioNews.Finished), ear.news.toList())
        audio.close()
        assertEquals(AudioEnd.CLOSED, run.await())
    }

    @Test
    fun theBotStopsAtOnce() = call { audio, ear, _ ->
        ear.opened()
        audio.play(sound(100))
        eventually("it speaks") { ear.words.isNotEmpty() }
        audio.flush()
        eventually("it is silent") { ear.news.lastOrNull() == AudioNews.Playing(false) }
        audio.play(sound(1, first = 120))
        eventually("the next is heard") { 120.toByte() in ear.words }
        val stopped = ear.words.count { it != 120.toByte() }
        assertTrue(stopped < 50 * TENTH, "$stopped bytes of ten seconds were still played")
        eventually("the next has finished") { ear.news.lastOrNull() == AudioNews.Finished }
        assertEquals(1, ear.news.count { it == AudioNews.Finished }, "what was stopped did not finish")
    }

    /** A WAV file with [pcm] in it. */
    private fun wav(pcm: ByteArray): ByteArray = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN)
        .put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        .putInt(24_000).putInt(48_000).putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm.size).put(pcm).array()

    @Test
    fun aClipOfTheBotsVoiceIsPlayedToItsEnd() = call { audio, ear, _ ->
        ear.opened()
        val said = sound(3).pcm
        audio.play(AudioClip(wav(said), "audio/wav"))
        eventually("it has finished") { ear.news.lastOrNull() == AudioNews.Finished }
        assertEquals((10..12).toList(), ear.words.distinct().map { it.toInt() })
        assertEquals(said.size.toFloat(), ear.words.size.toFloat(), TENTH / 5f)
        // What the server sends by default, and more than one part of the pipe holds.
        val mp3 = checkNotNull(javaClass.getResourceAsStream("/sound/tone.mp3")).readBytes()
        val before = ear.words.size
        audio.play(AudioClip(mp3, "audio/mpeg"))
        eventually("the mp3 has finished") { ear.news.count { it == AudioNews.Finished } == 2 }
        assertEquals(5f, (ear.words.size - before) / TENTH.toFloat(), 1f)
    }

    @Test
    fun aClipThatCannotBeReadIsToldAndTheNextIsPlayed() = call { audio, ear, _ ->
        ear.opened()
        for (wrong in listOf(ByteArray(0), "{\"message\":\"No.\"}".toByteArray())) audio.play(AudioClip(wrong, "audio/mpeg"))
        eventually("both are told") { ear.news.count { it == AudioNews.Unplayable } == 2 }
        audio.play(AudioClip(wav(sound(1).pcm), "audio/wav"))
        eventually("the next has finished") { ear.news.lastOrNull() == AudioNews.Finished }
        assertEquals(10, ear.words.last())
    }

    @Test
    fun nothingIsHeardWhileThePersonIsMuted() = call(before = { mute(true) }) { audio, ear, _ ->
        eventually("it is open") { AudioNews.Open in ear.news }
        audio.play(sound(2))
        eventually("the bot spoke") { ear.news.lastOrNull() == AudioNews.Finished }
        assertEquals(0, ear.size)
        audio.mute(false)
        eventually("the person is heard again") { ear.size > 0 }
        assertEquals(0, ear.words.size)
    }

    @Test
    fun itRingsUntilItIsAnswered() = call(before = { ring(true) }) { audio, ear, _ ->
        eventually("it rings") { ear.words.isNotEmpty() }
        assertTrue(ear.words.all { it == 7.toByte() })
        audio.ring(false)
        audio.play(sound(1))
        eventually("the bot answers") { 10.toByte() in ear.words }
        assertEquals(10, ear.words.last())
    }

    @Test
    fun theSpeedIsTheOneChosenOnlyWhileThereIsEnoughToSay() = call(before = { speed(2f) }) { audio, ear, _ ->
        ear.opened()
        val answer = sound(20)
        audio.play(answer)
        eventually("all is heard") { ear.words.size >= answer.pcm.size }
        assertContentEquals(answer.pcm, ear.words)
        // The made-up device plays 20 ms at a time, and twice as much of the sound at double speed.
        assertEquals(1_920, ear.parts.max())
        assertEquals(960, ear.parts.last(), "the end is not hurried")
    }

    @Test
    fun soundThatComesTooLateIsToldAsAGap() = call { audio, ear, _ ->
        ear.opened()
        audio.play(sound(1))
        eventually("it ran out") { ear.news.lastOrNull() == AudioNews.Finished }
        delay(100)
        audio.play(sound(1, first = 20))
        eventually("the rest is heard") { 20.toByte() in ear.words }
        val gap = assertIs<AudioNews.Gap>(ear.news.single { it is AudioNews.Gap })
        assertTrue(gap.late > Duration.ZERO && gap.silence >= gap.late, "$gap")
    }

    @Test
    fun aHeadsetPluggedInLosesNoneOfTheBotsWords() = call("changes") { audio, ear, _ ->
        audio.play(sound(20))
        eventually("the last word is heard") { 29.toByte() in ear.words }
        // The tenth in which it changed can be heard twice, and none is left out.
        assertEquals((10..29).toList(), ear.words.distinct().map { it.toInt() })
        assertEquals(1, ear.news.count { it == AudioNews.Open }, "the call never stopped")
    }

    @Test
    fun aDeviceThatIsSlowToComeOrGivesNothingIsTriedAgain() {
        for (wrong in listOf("late", "deaf")) call(wrong) { _, ear, _ -> eventually("$wrong: it is heard after all") { ear.size > 0 } }
    }

    @Test
    fun whatCannotWorkSaysWhy() {
        call("no-microphone") { _, _, run -> assertEquals(AudioEnd.NO_MICROPHONE, run.await()) }
        call("refused") { audio, _, run ->
            assertEquals(AudioEnd.MICROPHONE_REFUSED, run.await())
            assertFalse(audio.allowed())
        }
        call { audio, _, _ -> assertTrue(audio.allowed()) }
        runBlocking {
            val missing = MacCallAudio(Path.of("/none"))
            assertFalse(missing.allowed())
            assertEquals(AudioEnd.FAILED, missing.run(Ear()))
        }
    }

    private fun ended(pid: Long) = ProcessHandle.of(pid).map { !it.isAlive }.orElse(true)

    @Test
    fun theProgramIsGoneWhenTheCallIsHoweverThatEnds() = runBlocking {
        assumeTrue("NADI2_CALL_SOUND_DEMO is not set", program != null)
        val file = Files.createTempDirectory("nadi2-call-sound").resolve("pid")
        val command = listOf("/bin/sh", "-c", "echo \$\$ > '$file'; exec '$program'")
        for (how in listOf("closed", "cancelled", "killed")) {
            val audio = MacCallAudio(command)
            val ear = Ear()
            val run = async(Dispatchers.Default) { audio.run(ear) }
            ear.opened()
            val pid = Files.readString(file).trim().toLong()
            assertFalse(ended(pid))
            when (how) {
                "closed" -> audio.close()
                "cancelled" -> run.cancelAndJoin()
                else -> ProcessHandle.of(pid).get().destroyForcibly()
            }
            if (how != "cancelled") assertEquals(if (how == "killed") AudioEnd.FAILED else AudioEnd.CLOSED, run.await())
            assertTrue(ended(pid), how)
        }
    }

    @Test
    fun theMicrophoneClosesWhenTheAppIsGone() {
        assumeTrue("NADI2_CALL_SOUND_DEMO is not set", program != null)
        // The pipe closes, as it does when the app ends in any way.
        val alone = ProcessBuilder(program).start()
        alone.inputStream.read()
        alone.outputStream.close()
        assertTrue(alone.waitFor(10, TimeUnit.SECONDS), "it ends with its pipe")

        // The app is gone, and something else still holds the pipe open.
        val app = ProcessBuilder("/bin/sh", "-c", "'$program' <&0 >/dev/null & echo \$!; wait").start()
        val pid = app.inputStream.bufferedReader().readLine().toLong()
        assertFalse(ended(pid))
        app.destroyForcibly().waitFor()
        runBlocking { eventually("it ends with the app") { ended(pid) } }
    }

    @Test
    fun theMicrophoneClosesWhenTheAppHangs() {
        assumeTrue("NADI2_CALL_SOUND_DEMO is not set", program != null)
        // Nobody takes what is heard.
        val process = ProcessBuilder(program).start()
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "it ends when nothing is taken for some seconds")
        } finally {
            process.destroyForcibly()
        }
    }

    /** The parts of the real program that need no device: what plays the bot, and what makes the sound that is sent. */
    @Test
    fun theRealEngineStopsAtOnceSpeaksFasterAndRings() {
        assumeTrue("NADI2_CALL_SOUND_DEMO is not set", program != null)
        // A busy Mac can delay the stop now and then. An engine that is slow by itself is slow in every try.
        val tries = generateSequence { graph() }.take(STOP_TRIES).runningFold(emptyList<Map<String, List<Float>>>()) { all, one -> all + one }
            .first { all -> all.size == STOP_TRIES || all.any { it.stopsWithin(5) } }
        val said = tries.firstOrNull { it.stopsWithin(5) } ?: tries.last()
        fun of(name: String) = said.getValue(name)
        assertEquals(0f, of("quiet").single())
        assertTrue(of("voice").single() > 0.4f, "$said")
        // In hundredths of a second.
        assertTrue(of("stopped")[1] <= 5, "$tries")
        assertEquals(200f, of("normal").let { it[1] - it[0] }, 10f, "$said")
        assertEquals(100f, of("double").let { it[1] - it[0] }, 10f, "$said")
        assertTrue(of("ring").first() > 0.1f && of("answered")[1] <= 5, "$tries")
        val (samples, loudest, waves) = of("heard")
        assertEquals(24_000f, samples, 100f, "$said")
        assertEquals(16_384f, loudest, 400f, "$said")
        assertEquals(440f, waves, 5f, "$said")
    }

    /** What the program says of its made-up device, by name. */
    private fun graph(): Map<String, List<Float>> {
        val process = ProcessBuilder(program, "graph").start()
        val said = process.inputStream.bufferedReader().readLines().associate { line -> line.substringBefore(' ') to line.split(' ').drop(1).map { it.toFloat() } }
        assertEquals(0, process.waitFor(), "$said")
        return said
    }

    /** Whether the bot and the ringing were silent after [hundredths] of a second. */
    private fun Map<String, List<Float>>.stopsWithin(hundredths: Int) = getValue("stopped")[1] <= hundredths && getValue("answered")[1] <= hundredths

    private companion object {
        const val STOP_TRIES = 3

        /** The bytes of a tenth of a second. */
        const val TENTH = 4_800
    }
}
