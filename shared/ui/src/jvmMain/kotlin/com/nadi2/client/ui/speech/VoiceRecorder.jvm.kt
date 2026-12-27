package com.nadi2.client.ui.speech

import com.nadi2.client.data.voice.VoiceRecording
import com.nadi2.client.ui.onMac
import com.nadi2.client.ui.video.MacVideo
import com.sun.jna.Pointer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.LineUnavailableException
import javax.sound.sampled.TargetDataLine
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

actual val recordingAvailable: Boolean = onMac

actual val microphoneSettings: String? = if (onMac) "x-apple.systempreferences:com.apple.preference.security?Privacy_Microphone" else null

actual fun systemRecorder(): VoiceRecorder = MacRecorder

/** Speech for transcription: 16 kHz, one channel. */
private val FORMAT = AudioFormat(16_000f, 16, 1, true, false)

/** The computer's microphone, listening; null when it cannot be used. */
internal fun openMicrophone(bufferBytes: Int? = null): TargetDataLine? = try {
    AudioSystem.getTargetDataLine(FORMAT).apply {
        if (bufferBytes == null) open(FORMAT) else open(FORMAT, bufferBytes)
        start()
    }
} catch (_: LineUnavailableException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

private object MacRecorder : VoiceRecorder {
    private const val UNDECIDED = 0L
    private const val ALLOWED = 3L

    /** What macOS says of the app and the microphone; taken as allowed where it cannot be asked. */
    private fun permission(): Long =
        if (!MacVideo.available) ALLOWED
        else MacVideo.pool { Pointer.nativeValue(MacVideo.send(MacVideo.cls("AVCaptureDevice"), "authorizationStatusForMediaType:", MacVideo.string("soun"))) }

    override suspend fun allowed(): Boolean = withContext(Dispatchers.IO) {
        if (permission() == UNDECIDED) {
            // macOS asks the person once the microphone is opened, and gives silence until they answer.
            val line = openMicrophone() ?: return@withContext false
            try {
                while (permission() == UNDECIDED) delay(200)
            } finally {
                line.close()
            }
        }
        permission() == ALLOWED
    }

    override suspend fun record(stop: Deferred<Unit>, onLevel: (Float) -> Unit): VoiceRecording? = withContext(Dispatchers.IO) {
        val line = openMicrophone() ?: return@withContext null
        val sound = ByteArrayOutputStream()
        try {
            val part = ByteArray((FORMAT.frameRate * FORMAT.frameSize * LEVEL_EVERY_MS / 1000).toInt())
            val most = FORMAT.frameRate.toLong() * FORMAT.frameSize * MAX_RECORDING_MS / 1000
            while (!stop.isCompleted && sound.size() < most) {
                ensureActive()
                val read = line.read(part, 0, part.size)
                if (read <= 0) break
                sound.write(part, 0, read)
                onLevel(shownLevel(decibels(part, read)))
            }
        } finally {
            line.close()
        }
        if (sound.size() == 0) null else packed(sound.toByteArray())
    }

    private suspend fun packed(samples: ByteArray): VoiceRecording {
        val wav = File.createTempFile("dictation-", ".wav")
        val small = File(wav.path.removeSuffix("wav") + "m4a")
        try {
            AudioSystem.write(AudioInputStream(ByteArrayInputStream(samples), FORMAT, samples.size.toLong() / FORMAT.frameSize), AudioFileFormat.Type.WAVE, wav)
            // macOS's own converter; without it the recording goes as it is.
            val done = try {
                val convert = ProcessBuilder("/usr/bin/afconvert", "-f", "m4af", "-d", "aac", "-b", "32000", wav.path, small.path)
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
                try {
                    runInterruptible { convert.waitFor() } == 0
                } finally {
                    convert.destroy()
                }
            } catch (_: IOException) {
                false
            }
            return if (done && small.length() > 0) VoiceRecording(small.readBytes(), "audio/m4a") else VoiceRecording(wav.readBytes(), "audio/wav")
        } finally {
            wav.delete()
            small.delete()
        }
    }
}

/** How loud [size] bytes of [FORMAT] are, 0 being the loudest. */
internal fun decibels(samples: ByteArray, size: Int): Float {
    var sum = 0.0
    val count = size / 2
    for (i in 0 until count) {
        val sample = (samples[i * 2 + 1].toInt() shl 8) or (samples[i * 2].toInt() and 0xff)
        sum += sample.toDouble() * sample
    }
    val loud = sqrt(sum / count.coerceAtLeast(1)) / Short.MAX_VALUE
    return if (loud <= 0.0) -160f else (20 * log10(loud)).toFloat()
}
