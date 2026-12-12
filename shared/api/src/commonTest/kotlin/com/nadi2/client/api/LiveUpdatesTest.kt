package com.nadi2.client.api

import com.nadi2.client.core.Nadi2Error
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LiveUpdatesTest {
    /** A Random whose nextDouble is always 0.5, so jitter adds nothing. */
    private object NoJitter : Random() {
        override fun nextBits(bitCount: Int): Int = 0
        override fun nextDouble(): Double = 0.5
    }

    private val backoff = Backoff(initialMillis = 1_000, maxMillis = 8_000)

    @Test
    fun backoffDoublesUpToTheMaximum() {
        val waits = (1..6).map { backoff.delayFor(it, NoJitter) }
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 8_000L, 8_000L), waits)
    }

    @Test
    fun jitterStaysWithinItsShare() {
        val waits = (1..200).map { Backoff(initialMillis = 1_000, jitter = 0.2).delayFor(1, Random(it)) }
        assertTrue(waits.all { it in 800L..1_200L }, waits.toString())
    }

    @Test
    fun reconnectsAfterFailuresWithGrowingWaits() = runTest {
        var attempts = 0
        val updates = reconnecting(backoff, NoJitter) {
            attempts++
            flow<SseItem<String>> { throw AppApiException(Nadi2Error.Network("down")) }
        }.take(3).toList()

        assertEquals(listOf(1_000L, 2_000L, 4_000L), updates.map { (it as LiveUpdate.Reconnecting).delayMillis })
        assertEquals(3, attempts)
    }

    @Test
    fun aSuccessfulConnectionResetsTheBackoff() = runTest {
        var attempt = 0
        val script: List<() -> Flow<SseItem<String>>> = listOf(
            { flow { throw AppApiException(Nadi2Error.Network("down")) } },
            { flow { throw AppApiException(Nadi2Error.Network("down")) } },
            {
                flow {
                    emit(SseItem.Open)
                    emit(SseItem.Event("hello"))
                    throw AppApiException(Nadi2Error.Network("dropped"))
                }
            },
        )
        val updates = reconnecting(backoff, NoJitter) { script[attempt++]() }.take(5).toList()

        assertEquals(LiveUpdate.Reconnecting(1, 1_000, Nadi2Error.Network("down")), updates[0])
        assertEquals(LiveUpdate.Reconnecting(2, 2_000, Nadi2Error.Network("down")), updates[1])
        assertEquals(LiveUpdate.Connected, updates[2])
        assertEquals(LiveUpdate.Event("hello"), updates[3])
        // Back to the first wait after a good connection.
        assertEquals(LiveUpdate.Reconnecting(1, 1_000, Nadi2Error.Network("dropped")), updates[4])
        // Waited 1 s and 2 s before the good connection, in virtual time.
        assertEquals(3_000L, currentTime)
    }

    @Test
    fun aCleanEndReconnectsToo() = runTest {
        var attempts = 0
        val updates = reconnecting(backoff, NoJitter) {
            attempts++
            flow<SseItem<String>> { emit(SseItem.Open) }
        }.take(4).toList()

        assertIs<LiveUpdate.Connected>(updates[0])
        assertIs<LiveUpdate.Reconnecting>(updates[1])
        assertIs<LiveUpdate.Connected>(updates[2])
        assertEquals(2, attempts)
    }

    @Test
    fun stopsWhenTheSessionIsRefused() = runTest {
        var attempts = 0
        val updates = reconnecting(backoff, NoJitter) {
            attempts++
            flow<SseItem<String>> { throw AppApiException(Nadi2Error.Unauthorized()) }
        }.toList()

        assertEquals(listOf<LiveUpdate<String>>(LiveUpdate.Stopped(Nadi2Error.Unauthorized())), updates)
        assertEquals(1, attempts)
    }
}
