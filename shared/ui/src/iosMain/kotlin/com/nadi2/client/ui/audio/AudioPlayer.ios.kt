@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.audio

import com.nadi2.client.ui.speech.playbackBegins
import com.nadi2.client.ui.speech.speechEnded
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.setActive
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import kotlin.concurrent.AtomicInt

actual val audioPlaybackAvailable: Boolean = true

actual suspend fun openAudio(path: String, kind: AudioKind): AudioPlayer? {
    // Made whole or not at all: a player made for a caller that has gone is let go at once.
    val made = withContext(NonCancellable + Dispatchers.Default) { IosAudioPlayer.open(path, kind) }
    if (!currentCoroutineContext().isActive) {
        made?.close()
        throw CancellationException("No longer wanted")
    }
    return made
}

/** AVAudioPlayer reading the file where it lies. It plays with the phone's switch on silent, as videos do. */
internal class IosAudioPlayer private constructor(private var player: AVAudioPlayer?) : AudioPlayer {
    override val durationMillis: Long get() = millis(player?.duration)
    override val positionMillis: Long get() = millis(player?.currentTime)
    override val playing: Boolean get() = player?.playing == true

    /** It played and was not paused: closing it then hands the sound back to other apps. */
    private var sounded = false

    override fun play(): Boolean {
        val p = player ?: return false
        playbackBegins()
        AVAudioSession.sharedInstance().setActive(true, null)
        sounded = p.play()
        return sounded
    }

    override fun pause() {
        sounded = false
        player?.pause()
    }

    override fun seek(millis: Long) {
        player?.currentTime = millis.coerceAtLeast(0) / 1000.0
    }

    override fun setSpeed(speed: Float) {
        if (speed.isFinite()) player?.rate = speed.coerceIn(0.5f, 2f)
    }

    override fun close() {
        val p = player ?: return
        player = null
        p.stop()
        live.decrementAndGet()
        // Other apps' sound goes on after a clip that played to its end. One that was paused may have made way for other sound of this app's.
        if (sounded) speechEnded()
    }

    private fun millis(seconds: Double?) = if (seconds != null && seconds.isFinite() && seconds > 0) (seconds * 1000).toLong() else 0L

    companion object {
        /** Players made and not yet closed. */
        internal val live = AtomicInt(0)

        fun open(path: String, kind: AudioKind): IosAudioPlayer? {
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return null
            // A file it cannot read makes its initializer answer nil, which the constructor throws.
            val made = try {
                AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(path), fileTypeHint = kind.appleType, error = null)
            } catch (e: Throwable) {
                return null
            }
            live.incrementAndGet()
            made.enableRate = true
            val player = IosAudioPlayer(made)
            if (player.durationMillis <= 0 || !made.prepareToPlay()) {
                player.close()
                return null
            }
            return player
        }
    }
}
