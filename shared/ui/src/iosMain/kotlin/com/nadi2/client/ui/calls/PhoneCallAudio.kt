@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.calls

import com.nadi2.client.data.calls.AudioEnd
import com.nadi2.client.data.calls.AudioListener
import com.nadi2.client.data.calls.AudioNews
import com.nadi2.client.data.calls.CallAudio
import com.nadi2.client.data.calls.EndOfSpeech
import com.nadi2.client.data.calls.LineEvent
import com.nadi2.client.data.thread.AudioClip
import com.nadi2.client.ui.speech.systemRecorder
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetoothHFP
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionMediaServicesWereResetNotification
import platform.AVFAudio.AVAudioSessionModeDefault
import platform.AVFAudio.AVAudioSessionModeVoiceChat
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.setActive
import platform.AVFAudio.setPreferredIOBufferDuration
import platform.Foundation.NSData
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.dataWithBytes
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.posix.memcpy

/**
 * What the app's Swift code does for a call: the engine that records and plays, which the Mac's helper has too
 * (`shared/computer/mac/call-sound`). Sound is PCM16 with one channel at 24 kHz, and times are in seconds.
 */
interface CallSoundEngine {
    /** Before anything else: who gets what is heard and what happens. */
    fun listen(listener: CallSoundListener)

    fun open()

    /** Closes the microphone and keeps what is still to be played for the next [open]. */
    fun hold()

    fun close()

    fun play(pcm: NSData, pause: Double)

    /** Plays a whole [clip] as the server made it, after what waits. */
    fun playClip(clip: NSData)

    fun flush()

    fun mute(muted: Boolean)

    fun speed(speed: Float)

    fun ring(on: Boolean)
}

/** Told on any thread, in order. */
interface CallSoundListener {
    fun opened()

    fun heard(sound: NSData)

    fun playing(playing: Boolean)

    /** All that was given to it was heard to the end. */
    fun finished()

    /** A clip cannot be read. */
    fun unplayable()

    fun gap(silence: Double, late: Double)

    /** The engine gave up; [problem] is `no_microphone` or `failed`. */
    fun ended(problem: String)
}

/** The iPhone's sound, which the app shares with phone calls, Siri and other apps. */
internal interface PhoneSound {
    enum class News {
        /** A phone call, Siri or another app has it now. */
        TAKEN,

        /** Whoever took it is done. */
        FREE,

        /** The person came back to the app. iOS does not always say that the sound is free. */
        APP_IN_FRONT,

        /** The phone's sound system started anew, and all that was made with it is of no use. */
        RESET,
    }

    /** Takes it for a call. False when something else needs it more. */
    fun take(): Boolean

    fun giveBack()

    /** Tells [news] until the answer is called. */
    fun watch(news: (News) -> Unit): () -> Unit
}

/**
 * The sound of a call on an iPhone. The Swift [engine] records and plays; here is what the phone allows. A phone
 * call or Siri closes the microphone, and the call goes on after it, unless that takes longer than [LONGEST_HELD].
 */
internal class PhoneCallAudio(
    private val engine: CallSoundEngine,
    private val phone: PhoneSound = PhoneSoundSession,
    private val mayListen: suspend () -> Boolean = { systemRecorder().allowed() },
    private val main: CoroutineContext = Dispatchers.Main,
) : CallAudio {
    private sealed interface Inside {
        class Phone(val news: PhoneSound.News) : Inside

        class Ended(val problem: String) : Inside

        data object Close : Inside

        data object HeldTooLong : Inside
    }

    private val inbox = Channel<Inside>(Channel.UNLIMITED)

    override suspend fun allowed(): Boolean = mayListen()

    override suspend fun run(listener: AudioListener): AudioEnd = withContext(main) {
        if (!allowed()) return@withContext AudioEnd.MICROPHONE_REFUSED
        coroutineScope {
            val stopWatching = phone.watch { inbox.trySend(Inside.Phone(it)) }
            val limit = HeldLimit(this)
            engine.listen(Ear(listener))
            try {
                if (!phone.take()) return@coroutineScope AudioEnd.INTERRUPTED
                engine.open()
                var end: AudioEnd? = null
                while (end == null) end = handle(inbox.receive(), limit, listener)
                end
            } finally {
                limit.stop()
                stopWatching()
                engine.close()
                phone.giveBack()
            }
        }
    }

    private inner class HeldLimit(private val scope: CoroutineScope) {
        private var job: Job? = null
        val isHeld: Boolean get() = job != null

        fun start() {
            job = scope.launch {
                delay(LONGEST_HELD)
                inbox.trySend(Inside.HeldTooLong)
            }
        }

        fun stop() {
            job?.cancel()
            job = null
        }
    }

    /** Null while the call goes on. */
    private fun handle(what: Inside, limit: HeldLimit, listener: AudioListener): AudioEnd? {
        fun hold() {
            if (limit.isHeld) return
            limit.start()
            engine.hold()
            listener.told(AudioNews.Held)
        }

        fun goOn() {
            if (!limit.isHeld || !phone.take()) return
            limit.stop()
            engine.open()
        }
        when (what) {
            Inside.Close -> return AudioEnd.CLOSED
            Inside.HeldTooLong -> if (limit.isHeld) return AudioEnd.INTERRUPTED
            is Inside.Ended -> if (!limit.isHeld) return if (what.problem == NO_MICROPHONE) AudioEnd.NO_MICROPHONE else AudioEnd.FAILED
            is Inside.Phone -> when (what.news) {
                PhoneSound.News.TAKEN -> hold()
                PhoneSound.News.FREE, PhoneSound.News.APP_IN_FRONT -> goOn()
                PhoneSound.News.RESET -> {
                    hold()
                    goOn()
                }
            }
        }
        return null
    }

    private inner class Ear(private val listener: AudioListener) : CallSoundListener {
        override fun opened() = listener.told(AudioNews.Open)

        override fun heard(sound: NSData) {
            val size = sound.length.toInt()
            if (size > 0) listener.heard(ByteArray(size).also { bytes -> bytes.usePinned { memcpy(it.addressOf(0), sound.bytes, sound.length) } })
        }

        override fun playing(playing: Boolean) = listener.told(AudioNews.Playing(playing))

        override fun finished() = listener.told(AudioNews.Finished)

        override fun unplayable() = listener.told(AudioNews.Unplayable)

        override fun gap(silence: Double, late: Double) = listener.told(AudioNews.Gap(silence.seconds, late.seconds))

        override fun ended(problem: String) {
            inbox.trySend(Inside.Ended(problem))
        }
    }

    override fun close() {
        inbox.trySend(Inside.Close)
    }

    override fun play(sound: LineEvent.Sound) {
        if (sound.pcm.isNotEmpty()) engine.play(sound.pcm.toData(), sound.pause.toDouble(DurationUnit.SECONDS))
    }

    override fun play(clip: AudioClip) = engine.playClip(if (clip.bytes.isEmpty()) NSData() else clip.bytes.toData())

    private fun ByteArray.toData(): NSData = usePinned { NSData.dataWithBytes(it.addressOf(0), size.convert()) }

    override fun flush() = engine.flush()

    override fun mute(muted: Boolean) = engine.mute(muted)

    override fun speed(speed: Float) = engine.speed(speed)

    override fun ring(on: Boolean) = engine.ring(on)

    companion object {
        /** Siri is done sooner. After a phone call that long nobody expects the bot to be there still. */
        val LONGEST_HELD = 60.seconds
        private const val NO_MICROPHONE = "no_microphone"
    }
}

/** The sound of a call on this iPhone, with the app's own [engine]. */
fun phoneCallAudio(engine: CallSoundEngine): CallAudio = PhoneCallAudio(engine)

/** Tells when the person has finished speaking, with the numbers of a call. For what is tried from Swift. */
fun endOfSpeech(): EndOfSpeech = EndOfSpeech()

internal object PhoneSoundSession : PhoneSound {
    /** Without headphones the bot speaks from the loudspeaker, as the phone is mostly looked at in a call. */
    fun prepare() {
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayAndRecord, AVAudioSessionModeVoiceChat, AVAudioSessionCategoryOptionDefaultToSpeaker or AVAudioSessionCategoryOptionAllowBluetoothHFP, null)
        session.setPreferredIOBufferDuration(0.02, null)
        // A phone call that rings as a banner takes the sound only when the person answers it.
        session.setPrefersNoInterruptionsFromSystemAlerts(true, null)
    }

    override fun take(): Boolean {
        prepare()
        return AVAudioSession.sharedInstance().setActive(true, null)
    }

    override fun giveBack() {
        val session = AVAudioSession.sharedInstance()
        session.setPrefersNoInterruptionsFromSystemAlerts(false, null)
        session.setActive(false, AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation, null)
        // Reading aloud and recording set a category of their own, but no mode.
        session.setMode(AVAudioSessionModeDefault, null)
    }

    override fun watch(news: (PhoneSound.News) -> Unit): () -> Unit {
        val center = NSNotificationCenter.defaultCenter
        val watched = listOf(
            center.addObserverForName(AVAudioSessionInterruptionNotification, null, null) { note ->
                val began = (note?.userInfo?.get(AVAudioSessionInterruptionTypeKey) as? NSNumber)?.unsignedLongValue == AVAudioSessionInterruptionTypeBegan
                news(if (began) PhoneSound.News.TAKEN else PhoneSound.News.FREE)
            },
            center.addObserverForName(AVAudioSessionMediaServicesWereResetNotification, null, null) { _ -> news(PhoneSound.News.RESET) },
            center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, null) { _ -> news(PhoneSound.News.APP_IN_FRONT) },
        )
        return { watched.forEach(center::removeObserver) }
    }
}
