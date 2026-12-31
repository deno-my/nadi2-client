package com.nadi2.client.data.calls

import com.nadi2.client.data.thread.AudioClip
import kotlin.time.Duration

/** What a [CallAudio] tells of itself while it runs. */
sealed interface AudioNews {
    /** The microphone is open and sound can be played, for the first time or again after [Held]. */
    data object Open : AudioNews

    /** A phone call or Siri has the sound. Nothing is heard until [Open], and what is to be played waits. */
    data object Held : AudioNews

    /** The bot can be heard from now on, or no longer. */
    data class Playing(val playing: Boolean) : AudioNews

    /** All that was given to be played was heard to its end. It is not told of what was stopped. */
    data object Finished : AudioNews

    /** A clip cannot be read here, and is left out. */
    data object Unplayable : AudioNews

    /** The person heard nothing for [silence] in the middle of speech; for [late] of it no sound had come. */
    data class Gap(val silence: Duration, val late: Duration) : AudioNews
}

/** Why a [CallAudio] ended. The microphone is closed. */
enum class AudioEnd {
    /** By [CallAudio.close]. */
    CLOSED,

    /** The person has not let the app use the microphone. */
    MICROPHONE_REFUSED,

    /** There is no microphone, or none that gives any sound. */
    NO_MICROPHONE,

    /** Something else, such as a phone call, took the sound and did not give it back. */
    INTERRUPTED,

    FAILED,
}

/** Gets what a [CallAudio] hears and tells, on any thread and in order. */
interface AudioListener {
    /** What the microphone heard: PCM16, little-endian, one channel at [LiveLine.SAMPLE_RATE]. */
    fun heard(pcm: ByteArray)

    fun told(news: AudioNews)
}

/**
 * The microphone and the speaker of this device, for one call. They are used together, so that the device can
 * take the bot's voice out of what the microphone hears. It follows the person to headphones and back.
 * Nothing it hears or plays is kept or logged.
 *
 * Its functions can be called from any thread, and what is set before [run] is set from its start.
 */
interface CallAudio : CallSound {
    /** Whether the microphone may be used. Asks the person the first time. */
    suspend fun allowed(): Boolean

    /** Opens both and keeps them until [close], or until it cannot go on. Cancelling it closes them too. It runs once. */
    suspend fun run(listener: AudioListener): AudioEnd

    fun close()

    /** Nothing is heard while the person is [muted]. */
    fun mute(muted: Boolean)

    /** Plays a whole [clip] after what waits, and tells [AudioNews.Finished] or [AudioNews.Unplayable]. */
    fun play(clip: AudioClip)

    /** How fast the bot speaks, 1 being as it came. A live bot is faster only while enough of its speech is there. */
    fun speed(speed: Float)

    /** Plays the ringing tone while [on]. */
    fun ring(on: Boolean)
}
