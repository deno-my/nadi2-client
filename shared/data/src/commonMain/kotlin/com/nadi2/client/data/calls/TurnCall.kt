package com.nadi2.client.data.calls

import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.AudioClip
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.data.voice.VoiceRecording
import kotlin.concurrent.Volatile
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The ears and the voice of the call [callId] with [botId] that goes turn by turn, through the sound of this
 * device. It hears when the person has finished, has their words written down, and says the bot's answers.
 * A live call has the same sound, and all of this ready for when it has to go on turn by turn.
 *
 * What the microphone gives outside of [listen] is dropped at once. What the person said is in memory only, and
 * nothing here holds on to it once it was handed on.
 */
class TurnCall(
    private val audio: CallAudio,
    private val voice: VoiceApi,
    private val chat: ChatApi,
    private val botId: String,
    private val callId: String,
    /** How fast the bot speaks, 1 being as it came. A change holds from the next word on. */
    private val speed: Flow<Float> = emptyFlow(),
    /** The language to expect, such as `ms`; null to have it found out. */
    private val language: () -> String? = { null },
    private val numbers: SpeechNumbers = SpeechNumbers(),
    private val work: CoroutineContext = Dispatchers.Default,
) : CallEars, CallVoice, CallDevice {
    private class Playing {
        val end = CompletableDeferred<Nadi2Error?>()

        @Volatile
        var began = false
    }

    /** One for the whole call, as it learns the noise of the room. */
    private val ends = EndOfSpeech(numbers)
    private val oneTurn = Mutex()
    private val oneClip = Mutex()

    @Volatile
    private var hearing: Channel<ByteArray>? = null

    @Volatile
    private var playing: Playing? = null

    override suspend fun run(listener: AudioListener): AudioEnd = coroutineScope {
        val following = launch { speed.collect(audio::speed) }
        try {
            audio.run(
                object : AudioListener {
                    override fun heard(pcm: ByteArray) {
                        hearing?.trySend(pcm)
                        listener.heard(pcm)
                    }

                    override fun told(news: AudioNews) {
                        when (news) {
                            // The end of what was stopped before can still arrive, and is not the end of this one.
                            is AudioNews.Playing -> if (news.playing) playing?.began = true
                            AudioNews.Finished -> playing?.takeIf { it.began }?.end?.complete(null)
                            AudioNews.Unplayable -> playing?.end?.complete(Nadi2Error.Unexpected(AppMessages.VOICE_CANNOT_PLAY))
                            AudioNews.Open, AudioNews.Held, is AudioNews.Gap -> Unit
                        }
                        listener.told(news)
                    }
                },
            )
        } finally {
            following.cancel()
        }
    }

    override fun mute(muted: Boolean) = audio.mute(muted)

    override fun ring(on: Boolean) = audio.ring(on)

    override suspend fun listen(began: () -> Unit): Nadi2Result<VoiceRecording?> = withContext(work) {
        // The one before may still be closing.
        oneTurn.withLock {
            val sound = Channel<ByteArray>(Channel.UNLIMITED)
            val turn = TurnSound(ends, numbers)
            hearing = sound
            try {
                var recording: VoiceRecording? = null
                for (pcm in sound) {
                    val moments = turn.hear(pcm)
                    if (SpeechMoment.BEGAN in moments) began()
                    val moment = moments.lastOrNull()
                    if (moment == SpeechMoment.FINISHED) recording = VoiceRecording(turn.recording(), "audio/wav")
                    if (recording != null || moment == SpeechMoment.NOTHING) break
                }
                Nadi2Result.Success(recording)
            } finally {
                hearing = null
                sound.cancel()
            }
        }
    }

    override suspend fun words(recording: VoiceRecording): Nadi2Result<String> = withContext(work) { voice.transcribe(recording, language(), callId) }

    override suspend fun prepare(text: String): Nadi2Result<List<String>?> = chat.prepareSpeech(text, botId)

    override suspend fun clip(part: String): Nadi2Result<AudioClip> = chat.speak(part, botId, callId)

    override suspend fun play(clip: AudioClip): Nadi2Error? = oneClip.withLock {
        // The one before was stopped by now, so its end does not stop this one.
        val now = Playing()
        playing = now
        try {
            audio.play(clip)
            now.end.await()
        } finally {
            playing = null
            if (!now.end.isCompleted) audio.flush()
        }
    }
}
