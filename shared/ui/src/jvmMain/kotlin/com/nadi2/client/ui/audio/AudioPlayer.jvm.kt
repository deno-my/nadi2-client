package com.nadi2.client.ui.audio

import com.nadi2.client.ui.video.MacVideo
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Sound plays through macOS's own player, on a Mac with Apple silicon. Other computers open the file in the system's app. */
actual val audioPlaybackAvailable: Boolean get() = MacVideo.available

actual suspend fun openAudio(path: String, kind: AudioKind): AudioPlayer? {
    if (!audioPlaybackAvailable) return null
    // Made whole or not at all: a player made for a caller that has gone is let go at once.
    val made = withContext(NonCancellable + Dispatchers.IO) { MacAudioPlayer.open(path, kind) }
    if (!currentCoroutineContext().isActive) {
        made?.close()
        throw CancellationException("No longer wanted")
    }
    return made
}

/**
 * AVAudioPlayer, through JNA, reading the file where it lies. Nothing here may raise an
 * Objective-C exception, which would end the app: only messages that do not raise for the values
 * given are sent.
 */
internal class MacAudioPlayer private constructor(private var player: Pointer?) : AudioPlayer {
    override val durationMillis: Long get() = player?.let { millis(MacVideo.pool { MacVideo.number(it, "duration") }) } ?: 0
    override val positionMillis: Long get() = player?.let { millis(MacVideo.pool { MacVideo.number(it, "currentTime") }) } ?: 0
    override val playing: Boolean get() = player?.let { yes(it, "isPlaying") } ?: false

    override fun play(): Boolean = player?.let { p -> MacVideo.pool { yes(p, "play") } } ?: false

    override fun pause() {
        player?.let { MacVideo.send(it, "pause") }
    }

    override fun seek(millis: Long) {
        val p = player ?: return
        objc.objc_msgSend(p, MacVideo.sel("setCurrentTime:"), millis.coerceAtLeast(0) / 1000.0)
    }

    override fun setSpeed(speed: Float) {
        // AVAudioPlayer plays from half to twice as fast.
        val p = player ?: return
        if (speed.isFinite()) MacVideo.o.objc_msgSend(p, MacVideo.sel("setRate:"), speed.coerceIn(0.5f, 2f))
    }

    /** Plays without sound, for tests on a Mac someone is using. */
    internal fun mute() {
        player?.let { MacVideo.o.objc_msgSend(it, MacVideo.sel("setVolume:"), 0f) }
    }

    override fun close() {
        val p = player ?: return
        player = null
        MacVideo.pool {
            MacVideo.send(p, "stop")
            MacVideo.send(p, "release")
        }
        live.decrementAndGet()
    }

    private fun yes(p: Pointer, selector: String) = Pointer.nativeValue(MacVideo.send(p, selector)) and 0xff != 0L

    private fun millis(seconds: Double) = if (seconds.isFinite() && seconds > 0) (seconds * 1000).toLong() else 0L

    companion object {
        /** Players made and not yet closed, in this process. */
        internal val live = AtomicInteger()

        private val objc: AudioObjC by lazy { Native.load("objc", AudioObjC::class.java) }

        /** Null when the file is missing or the system cannot play it. Reads the file's start; call it off the main thread. */
        fun open(path: String, kind: AudioKind): MacAudioPlayer? {
            if (!File(path).isFile) return null
            return MacVideo.pool {
                val hint = kind.appleType?.let { MacVideo.string(it) }
                val made = objc.objc_msgSend(MacVideo.send(MacVideo.cls("AVAudioPlayer"), "alloc"), MacVideo.sel("initWithContentsOfURL:fileTypeHint:error:"), MacVideo.url(path), hint, null)
                    ?: return@pool null
                live.incrementAndGet()
                MacVideo.o.objc_msgSend(made, MacVideo.sel("setEnableRate:"), 1)
                val player = MacAudioPlayer(made)
                if (player.durationMillis <= 0 || !player.yes(made, "prepareToPlay")) {
                    player.close()
                    null
                } else {
                    player
                }
            }
        }
    }

    /** The shapes of objc_msgSend this player needs beyond [MacVideo]'s. */
    @Suppress("FunctionName")
    internal interface AudioObjC : Library {
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, seconds: Double): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, a: Pointer?, b: Pointer?, c: Pointer?): Pointer?
    }
}
