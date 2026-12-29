package com.nadi2.client.ui

import androidx.lifecycle.ViewModelStore
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.billing.PlanLimits
import com.nadi2.client.data.billing.PlanWindow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** When the limits of the linked subscriptions are read, and when their numbers go. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlanLimitsRefreshTest {
    private val start = Instant.parse("2026-12-27T04:00:00Z")
    private val api = FakeBilling()
    private val home = MutableStateFlow<String?>("first")

    /** How many readings were asked for, and how many of them at once at most. */
    private var reads = 0
    private var under = 0
    private var most = 0
    private var balances = 0

    private fun TestScope.now() = start + currentTime.milliseconds

    private fun plan(used: Double = 40.0, resetsAt: Instant? = null, fetchedAt: Instant? = null) = PlanLimits("c", "Claude", windows = listOf(PlanWindow("week", used, resetsAt)), fetchedAt = fetchedAt)

    private val failure = Nadi2Result.Failure(Nadi2Error.Http(503, "Down", "DOWN"))

    private fun answers(answer: suspend () -> Nadi2Result<List<PlanLimits>>) {
        api.limits = {
            reads++
            most = maxOf(most, ++under)
            try {
                answer()
            } finally {
                under--
            }
        }
    }

    private fun TestScope.model(): UsageViewModel {
        val clock = object : Clock {
            override fun now() = this@model.now()
        }
        return UsageViewModel(api, { balances++; 1.0 }, { null }, CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler)), home, clock)
    }

    /** The app in front, until the job is cancelled. */
    private fun TestScope.front(model: UsageViewModel): Job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.followLimits() }

    private fun TestScope.seen(model: UsageViewModel): Job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.dropOldLimits() }

    private fun TestScope.pass(time: Duration) {
        advanceTimeBy(time)
        runCurrent()
    }

    private val UsageViewModel.left get() = state.value.limits.flatMap { it.windows }.map { it.leftPercent }

    @Test
    fun readsAtTheStartAndEveryFiveMinutesInFrontAndOnlyTheLimits() = runTest {
        answers { Nadi2Result.Success(listOf(plan())) }
        val model = model()
        assertEquals(0, reads)
        front(model)
        assertEquals(1 to listOf(60), reads to model.left)
        pass(5.minutes - 1.seconds)
        assertEquals(1, reads)
        pass(1.seconds)
        assertEquals(2, reads)
        pass(10.minutes)
        assertEquals(4, reads)
        assertEquals(0, balances)
    }

    @Test
    fun backInFrontItReadsAgainUnlessTheLastGoodReadingIsUnderAMinuteOld() = runTest {
        answers { Nadi2Result.Success(listOf(plan())) }
        val model = model()
        front(model).cancel()
        pass(59.seconds)
        front(model).cancel()
        assertEquals(1, reads)
        pass(1.seconds)
        front(model).cancel()
        assertEquals(2, reads)
        // No timer in the background.
        pass(60.minutes)
        assertEquals(2, reads)
    }

    @Test
    fun aShortLookElsewhereDoesNotPutOffTheTimer() = runTest {
        answers { Nadi2Result.Success(listOf(plan())) }
        val model = model()
        front(model).cancel()
        pass(30.seconds)
        front(model)
        pass(4.minutes + 30.seconds)
        assertEquals(2, reads)
    }

    @Test
    fun backInFrontAfterAFailureItReadsAtOnce() = runTest {
        answers { failure }
        val model = model()
        front(model).cancel()
        pass(5.seconds)
        front(model)
        assertEquals(2, reads)
    }

    @Test
    fun readsShortlyAfterAResetAndOnceMoreWhenTheServerRepeatedItself() = runTest {
        val reset = start + 2.minutes
        answers { Nadi2Result.Success(listOf(if (reads < 3) plan(90.0, reset) else plan(0.0, reset + 300.minutes))) }
        val model = model()
        front(model)
        seen(model)
        pass(2.minutes)
        // The old number is gone, and the new one is not there yet.
        assertEquals(1 to emptyList(), reads to model.left)
        pass(5.seconds)
        assertEquals(2 to emptyList(), reads to model.left)
        pass(60.seconds)
        assertEquals(3 to listOf(100), reads to model.left)
        // Then the usual five minutes.
        pass(5.minutes - 1.seconds)
        assertEquals(3, reads)
        pass(1.seconds)
        assertEquals(4, reads)
    }

    @Test
    fun neverReadsTwiceAtOnce() = runTest {
        answers {
            delay(400.seconds)
            Nadi2Result.Success(listOf(plan()))
        }
        val model = model()
        val front = front(model)
        model.readLimits()
        model.readPlanLimits()
        front.cancel()
        front(model)
        // The timer comes due while it still reads.
        pass(399.seconds)
        assertEquals(1, reads)
        pass(1.seconds)
        assertEquals(listOf(60), model.left)
        // Another space ends the reading before it starts its own.
        pass(5.minutes)
        home.value = "second"
        runCurrent()
        assertEquals(1, most)
    }

    @Test
    fun aFailureKeepsTheLastNumbersForHalfAnHour() = runTest {
        answers { if (reads == 1) Nadi2Result.Success(listOf(plan())) else failure }
        val model = model()
        front(model)
        seen(model)
        pass(30.minutes - 1.seconds)
        assertTrue(reads > 5)
        assertEquals(listOf(60), model.left)
        assertEquals(null, model.state.value.usageError)
        pass(1.seconds)
        assertEquals(emptyList(), model.left)
        // The next good one brings them back.
        answers { Nadi2Result.Success(listOf(plan(80.0))) }
        pass(5.minutes)
        assertEquals(listOf(20), model.left)
    }

    @Test
    fun aReadingIsAsOldAsTheServerSays() = runTest {
        val read = start - 20.minutes
        answers { Nadi2Result.Success(listOf(plan(fetchedAt = read), plan(70.0, fetchedAt = start + 60.minutes).copy(credentialId = "d"))) }
        val model = model()
        front(model).cancel()
        seen(model)
        assertEquals(listOf(60, 30), model.left)
        pass(10.minutes)
        assertEquals(listOf(30), model.left)
        // A time that has not come yet counts from the answer.
        pass(20.minutes)
        assertEquals(emptyList(), model.left)
    }

    @Test
    fun onlyTheLimitThatStartedAgainGoes() = runTest {
        val windows = listOf(PlanWindow("session", 90.0, start + 1.minutes), PlanWindow("week", 40.0, start + 900.minutes))
        answers { Nadi2Result.Success(listOf(PlanLimits("c", "Claude", windows = windows))) }
        val model = model()
        front(model).cancel()
        // Also behind another window, where nothing is read.
        seen(model)
        assertEquals(listOf(10, 60), model.left)
        pass(1.minutes)
        assertEquals(1 to listOf(60), reads to model.left)
    }

    @Test
    fun signingOutStopsTheTimerAndTheReading() = runTest {
        val answer = CompletableDeferred<Nadi2Result<List<PlanLimits>>>()
        answers { answer.await() }
        val model = model()
        val store = ViewModelStore().apply { put("usage", model) }
        val front = front(model)
        assertEquals(1, under)
        // The home goes, and its view models with it.
        front.cancel()
        store.clear()
        answer.complete(Nadi2Result.Success(listOf(plan())))
        pass(60.minutes)
        assertEquals(listOf(1, 0), listOf(reads, under))
        assertEquals(emptyList(), model.left)
        // The next account has a model of its own.
        assertEquals(emptyList(), model().left)
    }

    @Test
    fun anotherSpaceNeverShowsTheNumbersOfTheLast() = runTest {
        val second = CompletableDeferred<Unit>()
        answers {
            if (home.value == "second") second.await()
            Nadi2Result.Success(listOf(plan(if (home.value == "first") 40.0 else 70.0)))
        }
        val model = model()
        val front = front(model)
        assertEquals(listOf(60), model.left)
        home.value = "second"
        runCurrent()
        // Gone at once, and read again though the last reading is seconds old.
        assertEquals(2 to emptyList(), reads to model.left)
        second.complete(Unit)
        runCurrent()
        assertEquals(listOf(30), model.left)
        // In the background too, though nothing is read there.
        front.cancel()
        home.value = "third"
        runCurrent()
        assertEquals(2 to emptyList(), reads to model.left)
    }

    @Test
    fun anAnswerForTheSpaceThatWasLeftIsDropped() = runTest {
        val first = CompletableDeferred<Unit>()
        answers {
            first.await()
            Nadi2Result.Success(listOf(plan()))
        }
        val model = model()
        front(model).cancel()
        home.value = "second"
        first.complete(Unit)
        runCurrent()
        assertEquals(emptyList(), model.left)
        assertFalse(under > 0)
    }

    @Test
    fun aClockSetBackDoesNotStopTheReadings() = runTest {
        answers { Nadi2Result.Success(listOf(plan())) }
        var back = Duration.ZERO
        val clock = object : Clock {
            override fun now() = this@runTest.now() - back
        }
        val model = UsageViewModel(api, { null }, { null }, CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler)), home, clock)
        front(model)
        back = 600.minutes
        pass(1.minutes)
        assertEquals(2, reads)
    }
}
