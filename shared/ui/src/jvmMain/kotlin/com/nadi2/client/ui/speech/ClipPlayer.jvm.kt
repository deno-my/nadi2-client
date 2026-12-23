package com.nadi2.client.ui.speech

import com.nadi2.client.data.thread.AudioClip
import com.nadi2.client.ui.onMac
import com.nadi2.client.ui.video.MacVideo
import com.sun.jna.Pointer
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** The player that comes with macOS, for a Mac whose own sound classes the app cannot call: it keeps the speed it started with. */
private const val PLAYER = "/usr/bin/afplay"

actual val speechPlaybackAvailable: Boolean = onMac && File(PLAYER).canExecute()

actual suspend fun playClip(clip: AudioClip, speed: () -> Float): ClipEnd = withContext(Dispatchers.IO) {
    // Readable only by this person, and gone once played.
    val file = File.createTempFile("speech-", ".${clip.extension}")
    var player: Process? = null
    try {
        file.writeBytes(clip.bytes)
        if (MacVideo.available) return@withContext playOnMac(file.path, speed)
        val started = ProcessBuilder(PLAYER, "-q", "1", "-r", speed().toString(), file.path).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        player = started
        if (runInterruptible { started.waitFor() } == 0) ClipEnd.PLAYED else ClipEnd.FAILED
    } catch (e: IOException) {
        ClipEnd.FAILED
    } finally {
        player?.destroy()
        file.delete()
    }
}

/** Plays the file with macOS's own player, which can change its speed on the way. */
private suspend fun playOnMac(path: String, speed: () -> Float): ClipEnd {
    val player = MacVideo.pool {
        MacVideo.o.objc_msgSend(MacVideo.send(MacVideo.cls("AVAudioPlayer"), "alloc"), MacVideo.sel("initWithContentsOfURL:error:"), MacVideo.url(path), null)
            ?.also { MacVideo.o.objc_msgSend(it, MacVideo.sel("setEnableRate:"), 1) }
    } ?: return ClipEnd.FAILED
    fun yes(selector: String) = Pointer.nativeValue(MacVideo.send(player, selector)) and 0xff != 0L
    var rate = 0f
    fun follow() {
        if (rate == speed()) return
        rate = speed()
        MacVideo.o.objc_msgSend(player, MacVideo.sel("setRate:"), rate)
    }
    try {
        follow()
        if (MacVideo.number(player, "duration") <= 0.0 || !yes("play")) return ClipEnd.FAILED
        while (yes("isPlaying")) {
            follow()
            delay(40)
        }
        return ClipEnd.PLAYED
    } finally {
        MacVideo.send(player, "stop")
        MacVideo.send(player, "release")
    }
}

actual fun speechEnded() = Unit
