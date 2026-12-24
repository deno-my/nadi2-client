package com.nadi2.client.ui.speech

import com.nadi2.client.data.voice.VoiceRecording
import kotlinx.coroutines.Deferred

/** Messages are not dictated on this platform yet. */
actual val recordingAvailable: Boolean = false

actual val microphoneSettings: String? = null

actual fun systemRecorder(): VoiceRecorder = object : VoiceRecorder {
    override suspend fun allowed() = false

    override suspend fun record(stop: Deferred<Unit>, onLevel: (Float) -> Unit): VoiceRecording? = null
}
