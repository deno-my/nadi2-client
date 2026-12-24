@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.speech

import com.nadi2.client.data.voice.VoiceRecording
import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioRecorder
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryRecord
import platform.AVFAudio.AVEncoderBitRateKey
import platform.AVFAudio.AVFormatIDKey
import platform.AVFAudio.AVNumberOfChannelsKey
import platform.AVFAudio.AVSampleRateKey
import platform.AVFAudio.setActive
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.dataWithContentsOfURL
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.posix.memcpy

actual val recordingAvailable: Boolean = true

actual val microphoneSettings: String? = UIApplicationOpenSettingsURLString

actual fun systemRecorder(): VoiceRecorder = PhoneRecorder

private object PhoneRecorder : VoiceRecorder {
    override suspend fun allowed(): Boolean = suspendCancellableCoroutine { answer ->
        AVAudioSession.sharedInstance().requestRecordPermission { answer.resume(it) }
    }

    override suspend fun record(stop: Deferred<Unit>, onLevel: (Float) -> Unit): VoiceRecording? = withContext(Dispatchers.Main) {
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryRecord, null)
        session.setActive(true, null)
        val file = NSURL.fileURLWithPath(NSTemporaryDirectory() + "dictation-${NSUUID().UUIDString}.m4a")
        // Speech stays small enough to send over a phone connection.
        val settings = mapOf<Any?, Any?>(AVFormatIDKey to kAudioFormatMPEG4AAC, AVSampleRateKey to 16_000.0, AVNumberOfChannelsKey to 1, AVEncoderBitRateKey to 48_000)
        val recorder = AVAudioRecorder(file, settings, null)
        try {
            recorder.meteringEnabled = true
            if (!recorder.record()) return@withContext null
            var passed = 0L
            // A phone call takes the microphone: what was said until then is kept.
            while (recorder.recording && !stop.isCompleted && passed < MAX_RECORDING_MS) {
                delay(LEVEL_EVERY_MS)
                passed += LEVEL_EVERY_MS
                recorder.updateMeters()
                onLevel(shownLevel(recorder.averagePowerForChannel(0u)))
            }
            recorder.stop()
            NSData.dataWithContentsOfURL(file)?.takeIf { it.length > 0u }?.let { data ->
                val bytes = ByteArray(data.length.toInt())
                bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
                VoiceRecording(bytes, "audio/m4a")
            }
        } finally {
            recorder.stop()
            NSFileManager.defaultManager.removeItemAtURL(file, null)
            speechEnded()
        }
    }
}
