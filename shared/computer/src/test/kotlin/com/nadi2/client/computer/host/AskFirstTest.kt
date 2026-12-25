package com.nadi2.client.computer.host

import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/** The question before the runner, on its own: what waits, and how each waiting request ends exactly once. */
class AskFirstTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val computers = CopyOnWriteArrayList<TestComputer>()

    @AfterTest
    fun tearDown() {
        scope.cancel()
        computers.forEach { it.delete() }
    }

    private fun computer() = TestComputer().also { computers += it }

    private fun CoroutineScope.ask(gate: AskFirst, request: String, frames: CopyOnWriteArrayList<HostFrame> = CopyOnWriteArrayList()) =
        launch { gate.answer(json(request)) { frames += it } }.let { frames }

    @Test
    fun severalRequestsAskOnce() = runBlocking<Unit> {
        val asks = CopyOnWriteArrayList<String>()
        val gate = AskFirst(computer().runner, asks = { asks += it })
        val frames = (1..3).map { scope.ask(gate, """{"method":"provision","botId":"bot$it"}""") }
        eventually("all wait") { gate.waitingCount == 3 }
        assertEquals(1, asks.size)
        assertTrue(asks.single() in setOf("bot1", "bot2", "bot3"))
        assertTrue(frames.all { it.isEmpty() })
        assertTrue(gate.allow())
        eventually("all are answered") { frames.all { it.lastOrNull() == HostFrame.Done } }
    }

    @Test
    fun itSaysThatItStillWaits() = runBlocking<Unit> {
        val gate = AskFirst(computer().runner, asks = {}, aliveMillis = 50)
        val frames = scope.ask(gate, """{"method":"provision","botId":"bot"}""")
        eventually("it said so twice") { frames.count { it == HostFrame.Alive } >= 2 }
        assertTrue(frames.all { it == HostFrame.Alive })
    }

    @Test
    fun itsOwnTimeLimitEndsItAsNotAnswered() = runBlocking<Unit> {
        val gate = AskFirst(computer().runner, asks = {}, deadline = { 200 })
        val frames = scope.ask(gate, """{"method":"provision","botId":"bot"}""")
        eventually("it ended") { frames.isNotEmpty() }
        assertEquals(listOf<HostFrame>(HostFrame.Failed(NOT_ANSWERED)), frames.toList())
        assertEquals(0, gate.waitingCount)
        // Allowed later, the request that ended does not run.
        assertTrue(gate.allow())
        delay(200)
        assertEquals(1, frames.size)
    }

    @Test
    fun theTimeItWaitedCountsAgainstItsLimit() = runBlocking<Unit> {
        val computer = computer()
        computer.provision()
        val frames = CopyOnWriteArrayList<HostFrame>()
        val since = System.nanoTime()
        // All but half a second of its time went by while it waited.
        computer.runner.answer(json(execute("sleep 5")), { frames += it }, waitedMillis = DEFAULT_COMMAND_MILLIS + 30_000 - 500)
        val took = (System.nanoTime() - since) / 1_000_000
        assertEquals(HostFrame.Failed(STOPPED), frames.last())
        assertTrue(took < 3_000, "$took ms")
    }

    @Test
    fun aCancelledRequestLeavesWithoutAnAnswer() = runBlocking<Unit> {
        val gate = AskFirst(computer().runner, asks = {})
        val frames = CopyOnWriteArrayList<HostFrame>()
        val asking = scope.launch { gate.answer(json("""{"method":"provision","botId":"bot"}""")) { frames += it } }
        eventually("it waits") { gate.waitingCount == 1 }
        asking.cancel()
        asking.join()
        assertEquals(0, gate.waitingCount)
        assertTrue(gate.allow())
        delay(100)
        assertTrue(frames.isEmpty())
    }

    @Test
    fun allowCancelAndCloseAtOnceDecideOnceForAll() = runBlocking<Unit> {
        val runs = AtomicInteger()
        repeat(40) { round ->
            val computer = computer()
            val gate = AskFirst(computer.runner, asks = {})
            val frames = (1..3).map { scope.ask(gate, """{"method":"provision","botId":"bot$it"}""") }
            eventually("all wait") { gate.waitingCount == 3 }
            val decided = listOf(
                scope.async { "allow".takeIf { gate.allow() } },
                scope.async { "refuse".takeIf { gate.refuse() } },
                scope.async { gate.close().let { null } },
            ).awaitAll().filterNotNull()
            assertTrue(decided.size <= 1, "$round: $decided")
            eventually("all are answered") { frames.all { f -> f.any { it is HostFrame.Failed || it == HostFrame.Done } } }
            val ends = frames.map { f -> f.last { it != HostFrame.Alive } }.toSet()
            assertEquals(1, ends.size, "$round: $ends")
            when (decided.singleOrNull()) {
                "allow" -> runs.incrementAndGet().also { assertEquals(setOf<HostFrame>(HostFrame.Done), ends) }
                "refuse" -> assertEquals(setOf<HostFrame>(HostFrame.Failed(REFUSED)), ends)
                else -> assertEquals(setOf<HostFrame>(HostFrame.Failed(STOPPED)), ends)
            }
            // Only what was let through made the bots' folders.
            assertEquals(decided.singleOrNull() == "allow", Files.exists(computer.root), "$round: $decided")
            computer.delete()
            computers -= computer
        }
    }

    @Test
    fun closedAfterAllowNothingStartsAfterIt() = runBlocking<Unit> {
        val computer = computer()
        val gate = AskFirst(computer.runner, asks = {})
        val frames = scope.ask(gate, """{"method":"provision","botId":"bot"}""")
        eventually("it waits") { gate.waitingCount == 1 }
        gate.allow()
        computer.runner.close()
        eventually("it ended") { frames.isNotEmpty() }
        val later = scope.ask(gate, """{"method":"provision","botId":"bot"}""")
        eventually("the later one ended") { later.isNotEmpty() }
        assertEquals(listOf<HostFrame>(HostFrame.Failed(STOPPED)), later.toList())
    }

    private fun ended(frames: List<HostFrame>) = frames.filter { it != HostFrame.Alive }

    @Test
    fun aCancelEndsTheWaitingCommandsOfItsRunAlone() = runBlocking<Unit> {
        val computer = computer()
        computer.provision()
        val asks = CopyOnWriteArrayList<String>()
        val gate = AskFirst(computer.runner, asks = { asks += it })
        val first = scope.ask(gate, execute("touch first", run = "r1"))
        val second = scope.ask(gate, execute("touch second", run = "r2"))
        eventually("both wait") { gate.waitingCount == 2 }
        val cancel = scope.ask(gate, """{"method":"cancelRunWork","botId":"bot","runId":"r1","targetRunId":"r1"}""")
        eventually("the cancel is answered") { cancel.lastOrNull() == HostFrame.Done }
        // Ended under the lock with the cancel; the answer follows on its own.
        eventually("its run ended") { ended(first).isNotEmpty() }
        assertEquals(listOf<HostFrame>(HostFrame.Failed(STOPPED)), ended(first))
        // The other run waits on the same question.
        assertTrue(ended(second).isEmpty())
        assertEquals(1, gate.waitingCount)
        assertTrue(gate.undecided)
        assertEquals(1, asks.size)
        assertTrue(gate.allow())
        eventually("the other run ran") { ended(second).lastOrNull() == HostFrame.Done }
        assertTrue(Files.exists(computer.botHome.resolve("second")))
        assertFalse(Files.exists(computer.botHome.resolve("first")))
        assertEquals(listOf<HostFrame>(HostFrame.Failed(STOPPED)), ended(first), "it ended once")
    }

    @Test
    fun aStopEndsTheWaitingWorkOfItsBotAlone() = runBlocking<Unit> {
        val computer = computer()
        computer.provision()
        computer.ask("""{"method":"provision","botId":"other"}""")
        val gate = AskFirst(computer.runner, asks = {})
        val mine = listOf(scope.ask(gate, execute("touch first", run = "r1")), scope.ask(gate, execute("touch second", run = "r2")))
        val other = scope.ask(gate, """{"method":"execute","botId":"other","runId":"r3","command":{"argv":["/bin/sh","-c","echo other"]}}""")
        eventually("all wait") { gate.waitingCount == 3 }
        for (stop in listOf("stop", "destroy")) {
            val stopped = scope.ask(gate, """{"method":"$stop","botId":"bot"}""")
            eventually("the $stop is answered") { stopped.lastOrNull() == HostFrame.Done }
        }
        eventually("its bot's work ended") { mine.all { ended(it).isNotEmpty() } }
        assertTrue(mine.all { ended(it) == listOf<HostFrame>(HostFrame.Failed(STOPPED)) })
        assertTrue(ended(other).isEmpty())
        assertTrue(gate.allow())
        eventually("the other bot ran") { ended(other).lastOrNull() == HostFrame.Done }
        assertEquals("other\n", Ran(other).out)
        assertFalse(Files.exists(computer.botHome.resolve("first")) || Files.exists(computer.botHome.resolve("second")))
    }

    @Test
    fun aBotStoppedBeforeTheAnswerIsStoppedOnceAllowed() = runBlocking<Unit> {
        val computer = computer()
        computer.provision()
        val gate = AskFirst(computer.runner, asks = {})
        val stopped = scope.ask(gate, """{"method":"stop","botId":"bot"}""")
        eventually("the stop is answered") { stopped.lastOrNull() == HostFrame.Done }
        // Arrives after the stop, as the runner would have refused it then.
        val after = scope.ask(gate, execute("touch after", run = "r2"))
        eventually("it waits") { gate.waitingCount == 1 }
        assertTrue(gate.allow())
        eventually("it ended") { ended(after).isNotEmpty() }
        assertEquals(listOf<HostFrame>(HostFrame.Failed("Local computer operation failed")), ended(after))
        assertFalse(Files.exists(computer.botHome.resolve("after")))
        // Made again, it runs.
        computer.provision()
        assertEquals(0, computer.shell("true").code)
    }

    @Test
    fun aStopBetweenAllowAndTheRunnerEndsWhatWasLetThrough() = runBlocking<Unit> {
        val computer = computer()
        computer.provision()
        val gate = AskFirst(computer.runner, asks = {})
        val one = Executors.newSingleThreadExecutor()
        try {
            val waiting = CoroutineScope(one.asCoroutineDispatcher())
            val frames = waiting.ask(gate, execute("touch ran", run = "r1"))
            eventually("it waits") { gate.waitingCount == 1 }
            // What was let through cannot go on until the stop came.
            val hold = CountDownLatch(1)
            one.execute { hold.await() }
            assertTrue(gate.allow())
            val cancel = CopyOnWriteArrayList<HostFrame>()
            gate.answer(json("""{"method":"cancelRunWork","botId":"bot","runId":"r1","targetRunId":"r1"}""")) { cancel += it }
            assertEquals(HostFrame.Done, cancel.last())
            hold.countDown()
            eventually("it ended") { ended(frames).isNotEmpty() }
            assertEquals(listOf<HostFrame>(HostFrame.Failed(STOPPED)), ended(frames))
            assertFalse(Files.exists(computer.botHome.resolve("ran")))
        } finally {
            one.shutdownNow()
        }
    }
}
