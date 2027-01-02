package com.nadi2.client.ui.audio

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ClipStatus {
    /** Not played yet, or played to its end. */
    READY,

    /** Reading the file to this device, or opening the player. */
    LOADING,
    PLAYING,
    PAUSED,

    /** The system could not play it. Play tries again. */
    FAILED,
}

/** How often the time passed is read while a clip plays: 4 times a second. */
internal const val CLIP_TICK_MS = 250L

/** A clip stopped this near its end has played to it. */
private const val END_MS = 300L

/**
 * One sound file of a chat, and at most one player for it, which [open] makes when it is played.
 * It takes [turn] when it plays, so whatever else played stops, and lets go of the player when
 * another takes the turn, when it plays to its end, when it fails and on [release]. Nothing runs
 * while it does not play. Used from the main thread.
 */
@Stable
class ClipState(
    private val open: suspend () -> AudioPlayer?,
    private val scope: CoroutineScope,
    private val speed: () -> Float = { 1f },
    /** Said true when something else wants the sound: a reading aloud, a video, a call. Heard while it plays. */
    private val others: Flow<Boolean> = emptyFlow(),
    /** Asked before it plays; false keeps it from playing, as during a call. */
    private val mayPlay: () -> Boolean = { true },
    private val turn: SoundTurn = SoundTurn.device,
    private val tickMillis: Long = CLIP_TICK_MS,
) : SoundHolder {
    var status by mutableStateOf(ClipStatus.READY)
        private set
    var positionMillis by mutableLongStateOf(0L)
        private set

    /** 0 until it has been opened once. */
    var durationMillis by mutableLongStateOf(0L)
        private set

    /** It has a bar: it was opened, and has not played to its end since. */
    val started: Boolean get() = durationMillis > 0 && (status == ClipStatus.PLAYING || status == ClipStatus.PAUSED || status == ClipStatus.LOADING && positionMillis > 0)

    private var player: AudioPlayer? = null
    private var job: Job? = null

    /** The player it holds, for tests. */
    internal val holdsPlayer: Boolean get() = player != null

    fun toggle() = if (status == ClipStatus.PLAYING || status == ClipStatus.LOADING) pause() else play()

    fun play() {
        if (status == ClipStatus.PLAYING || status == ClipStatus.LOADING || !mayPlay()) return
        turn.take(this)
        status = ClipStatus.LOADING
        job = scope.launch {
            val p = player ?: open()
            if (!isActive) {
                // Paused or released while it opened.
                if (p !== player) p?.close()
                return@launch
            }
            player = p
            if (p == null) return@launch fail()
            durationMillis = p.durationMillis
            if (durationMillis <= 0) return@launch fail()
            if (positionMillis in 1 until durationMillis) p.seek(positionMillis) else positionMillis = 0
            var rate = speed()
            p.setSpeed(rate)
            if (!p.play()) return@launch fail()
            status = ClipStatus.PLAYING
            val watch = launch {
                others.first { it }
                pause()
            }
            try {
                while (true) {
                    delay(tickMillis)
                    if (speed() != rate) {
                        rate = speed()
                        p.setSpeed(rate)
                    }
                    val at = p.positionMillis
                    if (p.playing) {
                        positionMillis = at
                        continue
                    }
                    // A player that reached its end is back at its start; one the system paused, as for a phone call, is not.
                    if (at <= 0 || at >= durationMillis - END_MS) ended() else stoppedBySystem(at)
                    break
                }
            } finally {
                watch.cancel()
            }
        }
    }

    fun pause() {
        job?.cancel()
        job = null
        val p = player
        if (p != null) {
            p.pause()
            positionMillis = p.positionMillis
        }
        if (status == ClipStatus.PLAYING || status == ClipStatus.LOADING) status = if (durationMillis > 0) ClipStatus.PAUSED else ClipStatus.READY
    }

    /** Jumps to [millis]; a clip that does not play starts there when it does. */
    fun seek(millis: Long) {
        if (durationMillis <= 0) return
        val to = millis.coerceIn(0, durationMillis)
        positionMillis = to
        player?.seek(to)
    }

    /** Another took the turn: it stays where it was, without a player. */
    override fun yieldSound() {
        pause()
        closePlayer()
    }

    /** Lets go of the player and the turn, as when the card leaves the screen. */
    fun release() {
        pause()
        closePlayer()
        turn.giveBack(this)
    }

    private fun ended() {
        job = null
        closePlayer()
        positionMillis = 0
        status = ClipStatus.READY
        turn.giveBack(this)
    }

    private fun stoppedBySystem(at: Long) {
        job = null
        positionMillis = at
        status = ClipStatus.PAUSED
    }

    private fun fail() {
        job = null
        closePlayer()
        status = ClipStatus.FAILED
        turn.giveBack(this)
    }

    private fun closePlayer() {
        val p = player ?: return
        player = null
        p.close()
    }
}
