@file:OptIn(ExperimentalForeignApi::class, ExperimentalCoroutinesApi::class)

package com.nadi2.client.ui.calls

import com.nadi2.client.data.calls.AudioEnd
import com.nadi2.client.data.calls.AudioListener
import com.nadi2.client.data.calls.AudioNews
import com.nadi2.client.data.calls.LineEvent
import com.nadi2.client.data.thread.AudioClip
import com.nadi2.client.ui.calls.PhoneSound.News
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetoothHFP
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionModeVoiceChat
import platform.Foundation.NSData

/** What a call does when the phone takes its sound, with a made-up engine and a made-up phone. No microphone is opened. */
class PhoneCallAudioTest {
    /** All that was asked of the engine and the phone, in order. */
    private val done = mutableListOf<String>()
    private val told = mutableListOf<AudioNews>()
    private var phoneIsFree = true
    private var allowed = true
    private lateinit var news: (News) -> Unit
    private lateinit var listener: CallSoundListener
    private var played: NSData? = null

    private val engine = object : CallSoundEngine {
        override fun listen(listener: CallSoundListener) {
            this@PhoneCallAudioTest.listener = listener
        }

        override fun open() {
            done += "open"
            listener.opened()
        }

        override fun hold() {
            done += "hold"
        }

        override fun close() {
            done += "close"
        }

        override fun play(pcm: NSData, pause: Double) {
            done += "play $pause"
            played = pcm
        }

        override fun playClip(clip: NSData) {
            done += "clip ${clip.length}"
        }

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
    }

    private val phone = object : PhoneSound {
        override fun take(): Boolean {
            done += if (phoneIsFree) "take" else "refused"
            return phoneIsFree
        }

        override fun giveBack() {
            done += "give back"
        }

        override fun watch(news: (News) -> Unit): () -> Unit {
            this@PhoneCallAudioTest.news = news
            return { done += "unwatch" }
        }
    }

    private var heard = ByteArray(0)
    private val ear = object : AudioListener {
        override fun heard(pcm: ByteArray) {
            heard += pcm
        }

        override fun told(news: AudioNews) {
            told += news
        }
    }

    private lateinit var audio: PhoneCallAudio

    private fun TestScope.begin(): Deferred<AudioEnd> {
        audio = PhoneCallAudio(engine, phone, { allowed }, StandardTestDispatcher(testScheduler))
        return async { audio.run(ear) }.also { runCurrent() }
    }

    private fun TestScope.happens(what: News) {
        news(what)
        runCurrent()
    }

    private val ending = listOf("unwatch", "close", "give back")

    @Test
    fun aCallTakesThePhonesSoundAndGivesItBack() = runTest {
        val run = begin()
        audio.close()
        assertEquals(AudioEnd.CLOSED, run.await())
        assertEquals(listOf("take", "open") + ending, done)
        assertEquals(listOf<AudioNews>(AudioNews.Open), told)
    }

    @Test
    fun aCallThatIsCancelledClosesTheMicrophone() = runTest {
        begin().cancelAndJoin()
        assertEquals(listOf("take", "open") + ending, done)
    }

    @Test
    fun withoutPermissionNothingIsOpened() = runTest {
        allowed = false
        assertEquals(AudioEnd.MICROPHONE_REFUSED, begin().await())
        assertEquals(emptyList(), done)
    }

    @Test
    fun aCallDuringAPhoneCallDoesNotBegin() = runTest {
        phoneIsFree = false
        assertEquals(AudioEnd.INTERRUPTED, begin().await())
        assertEquals(listOf("refused") + ending, done)
    }

    @Test
    fun theCallGoesOnAfterSiriOrAShortPhoneCall() = runTest {
        val run = begin()
        done.clear()
        happens(News.TAKEN)
        happens(News.TAKEN)
        assertEquals(listOf("hold"), done, "the microphone is closed, once")
        phoneIsFree = false
        // The person looks at the app while the phone call goes on.
        happens(News.APP_IN_FRONT)
        phoneIsFree = true
        advanceTimeBy(50.seconds)
        happens(News.FREE)
        assertEquals(listOf("hold", "refused", "take", "open"), done)
        assertEquals(listOf(AudioNews.Open, AudioNews.Held, AudioNews.Open), told)
        advanceTimeBy(100.seconds)
        assertTrue(run.isActive, "the time it was held is over and forgotten")
        run.cancelAndJoin()
    }

    @Test
    fun iosDoesNotAlwaysSayThatTheSoundIsFree() = runTest {
        val run = begin()
        happens(News.TAKEN)
        happens(News.APP_IN_FRONT)
        assertEquals(AudioNews.Open, told.last())
        // Coming to the app at any other time changes nothing.
        done.clear()
        happens(News.APP_IN_FRONT)
        happens(News.FREE)
        assertEquals(emptyList(), done)
        run.cancelAndJoin()
    }

    @Test
    fun aLongPhoneCallEndsTheCall() = runTest {
        val run = begin()
        happens(News.TAKEN)
        advanceTimeBy(PhoneCallAudio.LONGEST_HELD - 1.seconds)
        assertTrue(run.isActive)
        advanceTimeBy(2.seconds)
        assertEquals(AudioEnd.INTERRUPTED, run.await())
        assertEquals(ending, done.takeLast(3))
    }

    @Test
    fun aSoundSystemThatStartedAnewIsOpenedAnew() = runTest {
        val run = begin()
        done.clear()
        happens(News.RESET)
        assertEquals(listOf("hold", "take", "open"), done)
        // In the middle of a phone call it has to wait for the end of that.
        happens(News.TAKEN)
        phoneIsFree = false
        done.clear()
        happens(News.RESET)
        assertEquals(listOf("refused"), done)
        run.cancelAndJoin()
    }

    @Test
    fun anEngineThatGivesUpSaysWhy() = runTest {
        for ((problem, end) in listOf("no_microphone" to AudioEnd.NO_MICROPHONE, "failed" to AudioEnd.FAILED)) {
            val run = begin()
            listener.ended(problem)
            assertEquals(end, run.await())
        }
    }

    @Test
    fun soundAndOrdersGoThrough() = runTest {
        val run = begin()
        done.clear()
        val sound = ByteArray(480) { it.toByte() }
        audio.play(LineEvent.Sound(sound, 250.milliseconds))
        audio.play(LineEvent.Sound(ByteArray(0), 0.seconds))
        audio.play(AudioClip(ByteArray(5), "audio/mpeg"))
        audio.play(AudioClip(ByteArray(0), null))
        audio.flush()
        audio.mute(true)
        audio.speed(1.5f)
        audio.ring(true)
        assertEquals(listOf("play 0.25", "clip 5", "clip 0", "flush", "mute true", "speed 1.5", "ring true"), done)
        listener.heard(played!!)
        assertContentEquals(sound, heard)
        listener.playing(true)
        listener.gap(silence = 0.3, late = 0.1)
        listener.finished()
        listener.unplayable()
        assertEquals(listOf(AudioNews.Playing(true), AudioNews.Gap(300.milliseconds, 100.milliseconds), AudioNews.Finished, AudioNews.Unplayable), told.drop(1))
        run.cancelAndJoin()
    }

    /** Only how the phone's sound is to be used. It is not taken, so nothing is opened and iOS asks nothing. */
    @Test
    fun aCallUsesTheLoudspeakerAndHeadsets() {
        PhoneSoundSession.prepare()
        val session = AVAudioSession.sharedInstance()
        assertEquals(AVAudioSessionCategoryPlayAndRecord, session.category)
        assertEquals(AVAudioSessionModeVoiceChat, session.mode)
        val wanted = AVAudioSessionCategoryOptionDefaultToSpeaker or AVAudioSessionCategoryOptionAllowBluetoothHFP
        assertEquals(wanted, session.categoryOptions and wanted)
        PhoneSoundSession.giveBack()
    }
}
