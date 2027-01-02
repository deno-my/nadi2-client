package com.nadi2.client.ui.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** A player that plays in the test's time: its position moves with the clock while it plays. */
internal class FakeAudioPlayer(override val durationMillis: Long = 84_000, private val starts: Boolean = true, private val now: () -> Long) : AudioPlayer {
    var closed = false
    var rate = 1f
        private set
    val speeds = mutableListOf<Float>()
    val seeks = mutableListOf<Long>()
    private var from = 0L
    private var since: Long? = null

    override val positionMillis: Long get() = since?.let { (from + ((now() - it) * rate).toLong()).coerceAtMost(durationMillis) } ?: from
    override val playing: Boolean get() = since != null && positionMillis < durationMillis

    /** As a call would: the system pauses it. */
    fun interrupt() = pause()

    /** As AVAudioPlayer does at its end, it stands at its start again. */
    fun reachEnd() {
        since = null
        from = 0
    }

    override fun play(): Boolean {
        check(!closed)
        if (starts) since = now()
        return starts
    }

    override fun pause() {
        from = positionMillis
        since = null
    }

    override fun seek(millis: Long) {
        seeks += millis
        val playing = since != null
        from = millis
        if (playing) since = now()
    }

    override fun setSpeed(speed: Float) {
        from = positionMillis
        if (since != null) since = now()
        rate = speed
        speeds += speed
    }

    override fun close() {
        closed = true
    }
}

class ClipStateTest {
    private class Setup(val scope: TestScope) {
        val turn = SoundTurn()
        val made = mutableListOf<FakeAudioPlayer>()
        var speed = 1f
        val others = MutableStateFlow(false)
        var allowed = true
        var opens: suspend () -> AudioPlayer? = { FakeAudioPlayer(now = { scope.testScheduler.currentTime }).also { made += it } }

        fun clip() = ClipState({ opens() }, scope.backgroundScope, { speed }, others, { allowed }, turn)

        val open: Int get() = made.count { !it.closed }
    }

    private fun test(body: suspend TestScope.(Setup) -> Unit) = runTest { body(Setup(this)) }

    @Test
    fun readyThenLoadingThenPlayingThenPaused() = test { s ->
        val gate = CompletableDeferred<Unit>()
        val real = s.opens
        s.opens = { gate.await(); real() }
        val clip = s.clip()
        assertEquals(ClipStatus.READY, clip.status)
        assertFalse(clip.started)
        clip.play()
        runCurrent()
        assertEquals(ClipStatus.LOADING, clip.status)
        gate.complete(Unit)
        runCurrent()
        assertEquals(ClipStatus.PLAYING, clip.status)
        assertTrue(clip.started)
        assertEquals(84_000, clip.durationMillis)
        advanceTimeBy(1_001)
        assertEquals(1_000, clip.positionMillis)
        clip.toggle()
        assertEquals(ClipStatus.PAUSED, clip.status)
        assertTrue(clip.started)
        // Paused, nothing reads the time.
        val at = clip.positionMillis
        advanceTimeBy(10_000)
        assertEquals(at, clip.positionMillis)
        assertEquals(1, s.open, "it keeps its player while paused")
        clip.toggle()
        runCurrent()
        assertEquals(ClipStatus.PLAYING, clip.status)
        assertEquals(1, s.made.size, "and plays on with the same one")
        clip.release()
    }

    @Test
    fun theTimeMovesAtMostFourTimesASecond() = test { s ->
        val clip = s.clip()
        clip.play()
        runCurrent()
        val seen = mutableListOf<Long>()
        repeat(40) {
            advanceTimeBy(25)
            runCurrent()
            if (seen.lastOrNull() != clip.positionMillis) seen += clip.positionMillis
        }
        assertEquals(listOf(0L, 250L, 500L, 750L, 1000L), seen)
        clip.release()
    }

    @Test
    fun startingOneClipPausesTheOtherAndLetsGoOfItsPlayer() = test { s ->
        val first = s.clip()
        val second = s.clip()
        first.play()
        runCurrent()
        advanceTimeBy(5_001)
        second.play()
        runCurrent()
        assertEquals(ClipStatus.PAUSED, first.status)
        assertEquals(5_001, first.positionMillis, "it keeps its place")
        assertFalse(first.holdsPlayer)
        assertEquals(ClipStatus.PLAYING, second.status)
        assertEquals(1, s.open, "one player at a time")
        assertSame(second, s.turn.holder)
        // Back to the first: it starts where it was.
        first.play()
        runCurrent()
        assertEquals(listOf(5_001L), s.made[2].seeks)
        assertEquals(ClipStatus.PAUSED, second.status)
        assertEquals(1, s.open)
        first.release()
        second.release()
        assertEquals(0, s.open)
        assertNull(s.turn.holder)
    }

    @Test
    fun readingAloudAVideoOrACallPausesIt() = test { s ->
        val clip = s.clip()
        clip.play()
        runCurrent()
        s.others.value = true
        runCurrent()
        assertEquals(ClipStatus.PAUSED, clip.status)
        s.others.value = false
        clip.play()
        runCurrent()
        assertEquals(ClipStatus.PLAYING, clip.status)
        clip.release()
    }

    @Test
    fun itDoesNotPlayWhenItMayNot() = test { s ->
        s.allowed = false
        val clip = s.clip()
        clip.play()
        runCurrent()
        assertEquals(ClipStatus.READY, clip.status)
        assertEquals(0, s.made.size)
        assertNull(s.turn.holder)
    }

    @Test
    fun anotherSoundOfTheAppTakingTheTurnStopsIt() = test { s ->
        val clip = s.clip()
        clip.play()
        runCurrent()
        s.turn.take { }
        assertEquals(ClipStatus.PAUSED, clip.status)
        assertEquals(0, s.open)
    }

    @Test
    fun seekingJumpsWhilePlayingAndWhilePaused() = test { s ->
        val clip = s.clip()
        clip.seek(10_000)
        assertEquals(0, clip.positionMillis, "nothing to jump in before it was opened")
        clip.play()
        runCurrent()
        clip.seek(42_000)
        assertEquals(42_000, clip.positionMillis)
        advanceTimeBy(1_001)
        assertEquals(43_000, clip.positionMillis)
        clip.pause()
        clip.seek(999_000)
        assertEquals(84_000, clip.positionMillis, "no further than its end")
        clip.seek(-5)
        assertEquals(0, clip.positionMillis)
        clip.seek(60_000)
        clip.play()
        runCurrent()
        advanceTimeBy(251)
        assertEquals(60_250, clip.positionMillis)
        // Played again, it starts where the bar is.
        assertEquals(listOf(42_000L, 84_000L, 0L, 60_000L, 60_000L), s.made.single().seeks)
        clip.release()
    }

    @Test
    fun theSpeedFollowsTheSettingWhileItPlays() = test { s ->
        s.speed = 1.5f
        val clip = s.clip()
        clip.play()
        runCurrent()
        val player = s.made.single()
        assertEquals(1.5f, player.rate)
        advanceTimeBy(1_001)
        assertEquals(1_500, clip.positionMillis)
        s.speed = 2f
        advanceTimeBy(250)
        assertEquals(2f, player.rate)
        assertEquals(listOf(1.5f, 2f), player.speeds)
        clip.release()
    }

    @Test
    fun aFileThatCannotPlayFailsAndPlayTriesAgain() = test { s ->
        var tries = 0
        s.opens = { tries++; null }
        val clip = s.clip()
        clip.play()
        runCurrent()
        assertEquals(ClipStatus.FAILED, clip.status)
        assertNull(s.turn.holder, "a failed clip gives the sound back")
        clip.play()
        runCurrent()
        assertEquals(2, tries)
        // It plays once the file can.
        s.opens = { FakeAudioPlayer(now = { testScheduler.currentTime }).also { s.made += it } }
        clip.play()
        runCurrent()
        assertEquals(ClipStatus.PLAYING, clip.status)
        clip.release()
    }

    @Test
    fun aPlayerThatDoesNotStartOrHasNoLengthFailsAndIsClosed() = test { s ->
        for (player in listOf(FakeAudioPlayer(starts = false) { 0 }, FakeAudioPlayer(durationMillis = 0) { 0 })) {
            s.opens = { player }
            val clip = s.clip()
            clip.play()
            runCurrent()
            assertEquals(ClipStatus.FAILED, clip.status)
            assertTrue(player.closed)
        }
    }

    @Test
    fun atItsEndItLetsGoOfThePlayerAndStandsReady() = test { s ->
        val clip = s.clip()
        clip.play()
        runCurrent()
        advanceTimeBy(30_000)
        s.made.single().reachEnd()
        advanceTimeBy(250)
        assertEquals(ClipStatus.READY, clip.status)
        assertEquals(0, clip.positionMillis)
        assertFalse(clip.started)
        assertEquals(0, s.open)
        assertNull(s.turn.holder)
    }

    @Test
    fun whenTheSystemPausesItItIsPausedWhereItWas() = test { s ->
        val clip = s.clip()
        clip.play()
        runCurrent()
        advanceTimeBy(3_001)
        s.made.single().interrupt()
        advanceTimeBy(250)
        assertEquals(ClipStatus.PAUSED, clip.status)
        assertEquals(3_001, clip.positionMillis)
        clip.release()
    }

    @Test
    fun releaseLetsGoOfThePlayerAlsoWhileItOpens() = test { s ->
        val gate = CompletableDeferred<Unit>()
        val player = FakeAudioPlayer { 0 }
        // As openAudio does, it finishes making the player.
        s.opens = { withContext(NonCancellable) { gate.await() }; player }
        val clip = s.clip()
        clip.play()
        runCurrent()
        clip.release()
        gate.complete(Unit)
        runCurrent()
        assertTrue(player.closed)
        assertFalse(clip.holdsPlayer)
        assertEquals(ClipStatus.READY, clip.status)
        assertNull(s.turn.holder)
    }

    @Test
    fun pausingWhileItOpensDoesNotStartIt() = test { s ->
        val gate = CompletableDeferred<Unit>()
        val player = FakeAudioPlayer { testScheduler.currentTime }
        s.opens = { withContext(NonCancellable) { gate.await() }; player }
        val clip = s.clip()
        clip.play()
        runCurrent()
        clip.toggle()
        gate.complete(Unit)
        runCurrent()
        assertFalse(player.playing)
        assertTrue(player.closed)
        assertEquals(ClipStatus.READY, clip.status)
    }

    @Test
    fun fiftyClipsPlayedSoughtAndClosedLeaveNoPlayer() = test { s ->
        repeat(50) {
            val clip = s.clip()
            clip.play()
            runCurrent()
            clip.seek(40_000)
            advanceTimeBy(500)
            clip.release()
        }
        assertEquals(50, s.made.size)
        assertEquals(0, s.open)
        assertNull(s.turn.holder)
    }
}
