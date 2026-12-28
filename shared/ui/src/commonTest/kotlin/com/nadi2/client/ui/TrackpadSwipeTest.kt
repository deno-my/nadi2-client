package com.nadi2.client.ui

import com.nadi2.client.ui.TrackpadSwipe.Phase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class TrackpadSwipeTest {
    private var now = 0L
    private val swipe = TrackpadSwipe(slop = 18f, threshold = 56f)
    private var replies = 0

    /** [times] events 16 ms apart, each of one axis as Java sends them. */
    private fun move(dx: Float = 0f, dy: Float = 0f, times: Int = 1, device: ScrollDevice = ScrollDevice.TRACKPAD, taken: Boolean = false) = repeat(times) {
        now += 16
        for ((x, y) in listOf(0f to dy, dx to 0f)) if (x != 0f || y != 0f) {
            val before = swipe.phase
            swipe.begin(now)
            swipe.move(x, y, device, taken && x != 0f)
            if (before != Phase.REPLIED && swipe.phase == Phase.REPLIED) replies++
        }
    }

    private fun pause() {
        now += 200
    }

    @Test
    fun oneSwipeAnswersOnceHoweverLongItRunsOn() {
        move(dx = 8f, times = 10)
        assertEquals(1, replies)
        // What the movement does by itself after the fingers let go.
        var speed = 30f
        while (speed > 0.5f) {
            move(dx = speed)
            speed *= 0.93f
        }
        assertEquals(1, replies)
        pause()
        move(dx = 8f, times = 10)
        assertEquals(2, replies)
    }

    @Test
    fun aShortSwipeAnswersNothingAndTheNextStartsAnew() {
        repeat(4) {
            move(dx = 5f, times = 9)
            pause()
        }
        assertEquals(0, replies)
    }

    @Test
    fun aScrollStaysAScroll() {
        move(dy = 9f, times = 20)
        move(dx = 9f, times = 30)
        assertEquals(Phase.SCROLL, swipe.phase)
        pause()
        // Drifts sideways a good deal on its way.
        move(dx = 4f, dy = -7f, times = 100)
        assertEquals(0, replies)
        assertFalse(swipe.holds)
    }

    @Test
    fun aSwipeThatDriftsUpIsStillOne() {
        move(dx = 8f, dy = 1.5f, times = 10)
        assertEquals(1, replies)
    }

    @Test
    fun aScrollRightAfterASwipeIsNotHeld() {
        move(dx = 8f, times = 10)
        move(dy = 7f, times = 4)
        assertEquals(Phase.SCROLL, swipe.phase)
    }

    @Test
    fun toTheLeftNothingHappens() {
        move(dx = -8f, times = 30)
        move(dx = 8f, times = 60)
        assertEquals(0, replies)
        assertFalse(swipe.holds)
    }

    @Test
    fun aMouseWheelNeverSwipes() {
        move(dx = 10f, times = 30, device = ScrollDevice.MAC)
        pause()
        move(dx = 10f, times = 30, device = ScrollDevice.OTHER)
        assertEquals(0, replies)
        assertFalse(swipe.holds)
    }

    /** A wide table that reaches its end under a swipe that moved it does not hand the rest over. */
    @Test
    fun whatScrollsSidewaysKeepsTheWholeSwipe() {
        move(dx = 8f, times = 3, taken = true)
        move(dx = 8f, times = 30)
        assertEquals(0, replies)
        pause()
        move(dx = 8f, times = 10)
        assertEquals(1, replies)
    }

    @Test
    fun aSwipeThatGoesBackDoesNotAnswer() {
        move(dx = 8f, times = 6)
        move(dx = -8f, times = 6)
        pause()
        assertEquals(0, replies)
    }
}
