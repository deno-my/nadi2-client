package com.nadi2.client.data.meetings

import kotlinx.coroutines.Deferred

/** One packet of sound, as it comes from the microphone. */
class MeetingSound(
    /** AAC with its ADTS header, see [MeetingAudio]. */
    val bytes: ByteArray,
    /** The loudest sample, 0 to 32768. */
    val peak: Int,
    /** How loud it is as shown, 0 to 1. */
    val level: Float,
)

enum class MicrophoneEnd {
    /** It was asked to stop. */
    STOPPED,

    /** The system took the microphone away, as for a phone call, or it is gone. */
    INTERRUPTED,

    /** It could not be opened. */
    FAILED,
}

/** The device's microphone, for as long as a meeting takes. */
interface MeetingMicrophone {
    /** Whether it may be used. Asks the person the first time. */
    suspend fun allowed(): Boolean

    /** Listens until [stop] completes or the microphone is lost. [onSound] gets every packet in order, on any thread. */
    suspend fun listen(stop: Deferred<Unit>, onSound: (MeetingSound) -> Unit): MicrophoneEnd
}
