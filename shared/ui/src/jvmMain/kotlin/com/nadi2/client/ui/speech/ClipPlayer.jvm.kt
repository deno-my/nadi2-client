package com.nadi2.client.ui.speech

import com.nadi2.client.data.thread.AudioClip
import com.nadi2.client.ui.onMac
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** The player that comes with macOS: it takes every sound file the system does, and Java plays no MP3. */
private const val PLAYER = "/usr/bin/afplay"

actual val speechPlaybackAvailable: Boolean = onMac && File(PLAYER).canExecute()

actual suspend fun playClip(clip: AudioClip): ClipEnd = withContext(Dispatchers.IO) {
    // Readable only by this person, and gone once played.
    val file = File.createTempFile("speech-", ".${clip.extension}")
    var player: Process? = null
    try {
        file.writeBytes(clip.bytes)
        val started = ProcessBuilder(PLAYER, file.path).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        player = started
        if (runInterruptible { started.waitFor() } == 0) ClipEnd.PLAYED else ClipEnd.FAILED
    } catch (e: IOException) {
        ClipEnd.FAILED
    } finally {
        player?.destroy()
        file.delete()
    }
}

actual fun speechEnded() = Unit
