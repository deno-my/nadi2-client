package com.nadi2.client.ui.speech

import com.nadi2.client.data.voice.VoiceRecording
import kotlinx.coroutines.Deferred

/** Whether the app can record what the person says here. */
expect val recordingAvailable: Boolean

/** Where the system keeps the app's permission for the microphone; null where it cannot be opened. */
expect val microphoneSettings: String?

expect fun systemRecorder(): VoiceRecorder

interface VoiceRecorder {
    /** Whether the microphone may be used. Asks the person the first time. */
    suspend fun allowed(): Boolean

    /**
     * Records until [stop] completes, or [MAX_RECORDING_MS] passed; null when the microphone cannot
     * be used. [onLevel] gets how loud it is, 0 to 1, a few times a second. Cancelling throws it away.
     */
    suspend fun record(stop: Deferred<Unit>, onLevel: (Float) -> Unit): VoiceRecording?
}

const val MAX_RECORDING_MS = 5 * 60_000L

internal const val LEVEL_EVERY_MS = 100L

/** A level in decibels as shown: at 50 below full and under it nothing is heard. */
internal fun shownLevel(decibels: Float): Float = ((decibels + 50f) / 50f).coerceIn(0f, 1f)
