package com.nadi2.client.data.update

import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdatesTest {
    private class FakeSource(override val unsupported: UpdateProblem? = null) : UpdateSource {
        var newest: () -> String? = { null }
        var download: suspend ((Int) -> Unit) -> Unit = { it(100) }
        var elsewhere = false
        var checks = 0
        val done = mutableListOf<String>()
        override suspend fun newest(): String? {
            checks++
            return newest.invoke()
        }
        override suspend fun download(onProgress: (Int) -> Unit) = download.invoke(onProgress)
        override fun installedElsewhere() = elsewhere
        override fun installAfterQuit(reopen: Boolean) { done += "install reopen=$reopen" }
        override fun openAfterQuit() { done += "open" }
    }

    private val source = FakeSource()
    private val preferences = InMemoryLocalPreferences()
    private var idle: Duration = Duration.ZERO
    private var busy = false
    private var quits = 0

    private fun TestScope.updates(source: UpdateSource = this@AppUpdatesTest.source) = AppUpdates(
        source, "2.0.0", backgroundScope, quit = { quits++ }, preferences, idle = { idle }, busy = { busy },
        now = { Instant.fromEpochMilliseconds(1_000_000 + currentTime) },
    )

    private fun fails(problem: UpdateProblem): () -> String? = { throw UpdateException(problem) }

    @Test
    fun looksSoonAfterTheStartAndThenEveryHour() = runTest {
        updates().start()
        advanceTimeBy(7.seconds)
        assertEquals(0, source.checks)
        advanceTimeBy(2.seconds)
        assertEquals(1, source.checks)
        advanceTimeBy(1.hours)
        assertEquals(2, source.checks)
    }

    @Test
    fun aFoundVersionIsDownloadedAndThenWaitsForTheRestart() = runTest {
        val slow = CompletableDeferred<Unit>()
        source.newest = { "2.1.0" }
        source.download = { it(40); slow.await(); it(100) }
        val updates = updates()
        updates.check(asked = false)
        runCurrent()
        assertEquals(UpdatePhase.DOWNLOADING, updates.state.value.phase)
        assertEquals(40, updates.state.value.percent)
        assertEquals("2.1.0", updates.state.value.availableVersion)
        slow.complete(Unit)
        assertEquals(UpdatePhase.READY, updates.downloaded().phase)
        assertEquals(0, quits)

        updates.restart()
        assertEquals(UpdatePhase.INSTALLING, updates.state.value.phase)
        assertEquals(listOf("install reopen=true"), source.done)
        assertEquals(1, quits)
    }

    @Test
    fun aReadyVersionIsNotReplacedByAnotherCheck() = runTest {
        source.newest = { "2.1.0" }
        val updates = updates()
        updates.check(asked = true)
        updates.downloaded()
        advanceTimeBy(5.minutes)
        source.newest = { "2.2.0" }
        assertEquals("2.1.0", updates.check(asked = true).availableVersion)
        assertEquals(1, source.checks)
    }

    @Test
    fun withAutomaticUpdatesOffOnlyAnAskedCheckDownloads() = runTest {
        preferences.setBoolean("updates.auto", false)
        source.newest = { "2.1.0" }
        val updates = updates()
        updates.start()
        advanceTimeBy(3.hours)
        updates.check(asked = false)
        assertEquals(0, source.checks)
        updates.check(asked = true)
        assertEquals(UpdatePhase.READY, updates.downloaded().phase)
    }

    @Test
    fun turningAutomaticUpdatesOnChecksAtOnceAndIsKept() = runTest {
        val updates = updates()
        updates.start()
        updates.setAutoUpdate(false)
        advanceTimeBy(3.hours)
        assertEquals(0, source.checks)
        updates.setAutoUpdate(true)
        runCurrent()
        assertEquals(1, source.checks)
        updates.setRestartWhenIdle(true)
        assertTrue(updates().state.value.restartWhenIdle)
    }

    @Test
    fun beingOfflineIsOnlyToldToWhoAsked() = runTest {
        source.newest = fails(UpdateProblem.UNREACHABLE)
        val updates = updates()
        assertNull(updates.check(asked = false).problem)
        assertEquals(UpdatePhase.IDLE, updates.state.value.phase)
        // Too soon to ask the server again, but the answer is still the same.
        assertEquals(UpdateProblem.UNREACHABLE, updates.check(asked = true).problem)
        assertEquals(1, source.checks)
        advanceTimeBy(61.seconds)
        assertEquals(UpdateProblem.UNREACHABLE, updates.check(asked = true).problem)
        assertEquals(2, source.checks)
    }

    @Test
    fun withoutAnyReleaseOnlyThePersonTriesAgain() = runTest {
        source.newest = fails(UpdateProblem.NO_RELEASES)
        val updates = updates()
        updates.start()
        advanceTimeBy(5.hours)
        assertEquals(1, source.checks)
        assertEquals(UpdatePhase.UNSUPPORTED, updates.state.value.phase)
        source.newest = { null }
        assertEquals(UpdatePhase.IDLE, updates.check(asked = true).phase)
        assertNull(updates.state.value.problem)
    }

    @Test
    fun anUpdateThatIsNotGenuineIsNeverReady() = runTest {
        source.newest = { "2.1.0" }
        source.download = { throw UpdateException(UpdateProblem.UNVERIFIED) }
        val updates = updates()
        updates.check(asked = false)
        assertEquals(UpdatePhase.ERROR, updates.downloaded().phase)
        assertEquals(UpdateProblem.UNVERIFIED, updates.state.value.problem)
        updates.restart()
        updates.quitting()
        assertEquals(emptyList(), source.done)
    }

    @Test
    fun aBuildWithoutUpdatesNeverLooks() = runTest {
        val off = FakeSource(UpdateProblem.TURNED_OFF)
        val updates = updates(off)
        updates.start()
        advanceTimeBy(5.hours)
        updates.check(asked = true)
        assertFalse(updates.supported)
        assertEquals(0, off.checks)
        assertEquals(UpdateProblem.TURNED_OFF, updates.state.value.problem)
    }

    @Test
    fun restartsByItselfOnlyWhenNobodyIsThereAndNothingRuns() = runTest {
        source.newest = { "2.1.0" }
        val updates = updates()
        updates.setRestartWhenIdle(true)
        updates.check(asked = false)
        updates.downloaded()
        advanceTimeBy(5.minutes)
        assertEquals(0, quits)
        idle = 31.minutes
        busy = true
        advanceTimeBy(5.minutes)
        assertEquals(0, quits)
        busy = false
        advanceTimeBy(61.seconds)
        assertEquals(1, quits)
    }

    @Test
    fun quittingInstallsWithoutOpeningAgain() = runTest {
        source.newest = { "2.1.0" }
        val updates = updates()
        updates.quitting()
        assertEquals(emptyList(), source.done)
        updates.check(asked = false)
        updates.downloaded()
        updates.quitting()
        assertEquals(listOf("install reopen=false"), source.done)
    }

    @Test
    fun aCopyThatWasReplacedMeanwhileIsNotPutBack() = runTest {
        source.newest = { "2.1.0" }
        val updates = updates()
        updates.check(asked = false)
        updates.downloaded()
        source.elsewhere = true
        updates.quitting()
        assertEquals(emptyList(), source.done)
    }

    @Test
    fun restartingOpensTheCopyThatReplacedThisOne() = runTest {
        source.newest = { "2.1.0" }
        source.elsewhere = true
        val updates = updates()
        updates.check(asked = false)
        updates.downloaded()
        updates.restart()
        assertEquals(listOf("open"), source.done)
    }

    @Test
    fun onlyALaterPlainVersionIsNewer() {
        assertTrue(isNewerVersion("2.0.1", "2.0.0"))
        assertTrue(isNewerVersion("2.10.0", "2.9.9"))
        assertTrue(isNewerVersion("3", "2.9.9"))
        assertFalse(isNewerVersion("2.0.0", "2.0.0"))
        assertFalse(isNewerVersion("2.0", "2.0.0"))
        assertFalse(isNewerVersion("1.9.0", "2.0.0"))
        for (bad in listOf("", "2.1.0-beta.1", "../2.1.0", "2.1.0 ", "v2.1.0", "99999999999.0")) assertFalse(isNewerVersion(bad, "2.0.0"), bad)
    }
}
