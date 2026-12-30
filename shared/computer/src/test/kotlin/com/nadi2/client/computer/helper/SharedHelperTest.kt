package com.nadi2.client.computer.helper

import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.RefusalReason
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.readLines
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject

/** One helper for all who need one, and never two at a time: two of one file that take pictures block each other. */
class SharedHelperTest {
    private val started = CopyOnWriteArrayList<HelperProcess>()

    /** How many earlier ones still ran each time that one was started. */
    private val before = CopyOnWriteArrayList<Int>()
    private val nothing = JsonObject(emptyMap())

    @AfterTest
    fun end() = runBlocking { started.forEach { it.stop() } }

    /** Behaves as each of [behaviours] in turn, and then as the last one. */
    private fun helper(vararg behaviours: String = arrayOf("normal")): SharedHelper {
        val commands = behaviours.map(::fakeHelper)
        return SharedHelper {
            before += started.count { it.isAlive }
            HelperProcess.start(commands[minOf(started.size, commands.lastIndex)]).also(started::add)
        }
    }

    /** A test here waits for others, so one that fails could wait for good. */
    private fun test(check: suspend CoroutineScope.() -> Unit) = runBlocking<Unit> { withTimeout(1.minutes, check) }

    private suspend fun HelperSession.asks(method: String = "windows") = send(method, nothing).await()

    @Test
    fun allWhoNeedOneShareIt() = test {
        val helper = helper()
        val sessions = List(3) { helper.session() }
        assertEquals(1, started.size)
        assertEquals(3, sessions.map { it.number }.toSet().size)
        assertEquals(listOf(true, false, false), sessions.map { it.isNew })
        for (session in sessions) assertEquals(session.number, session.asks().session)
    }

    @Test
    fun itEndsWithTheLastWhoUsesItAndNotBefore() = test {
        val helper = helper()
        val (first, second) = List(2) { helper.session() }
        first.stop()
        assertFalse(first.isAlive)
        assertFailsWith<ComputerUseException.NotRunning> { first.asks() }
        assertTrue(second.isAlive)
        second.asks()
        first.stop()
        assertTrue(started.single().isAlive, "ended twice is ended once")
        second.stop()
        assertFalse(started.single().isAlive)

        assertTrue(helper.session().isNew)
        assertEquals(listOf(0, 0), before)
    }

    @Test
    fun whoeverComesWhileItEndsWaitsForAnother() = test {
        // It has to be ended by force, which takes a while.
        val helper = helper("stubborn", "normal")
        val first = helper.session()
        first.asks()
        val ending = launch(Dispatchers.Default) { first.stop() }
        while (first.isAlive) delay(1)
        helper.session().asks()
        ending.join()
        assertEquals(listOf(0, 0), before)
    }

    @Test
    fun thereAreNeverTwoHoweverFastItIsTurnedOnAndOff() = test {
        val helper = helper()
        val random = Random(4)
        val pauses = List(6) { List(4) { random.nextInt(40) } }
        pauses.map { its ->
            async(Dispatchers.Default) {
                for (pause in its) {
                    val session = helper.session()
                    session.asks()
                    delay(pause.milliseconds)
                    session.stop()
                    delay(pause.milliseconds)
                }
            }
        }.awaitAll()
        assertTrue(before.all { it == 0 }, "$before")
        assertTrue(started.none { it.isAlive })
    }

    /** A hang ends it for everybody, and each is told. */
    @Test
    fun oneThatHangsIsEndedForAllAndReplacedOnce() = test {
        val helper = helper("deaf", "normal")
        val bot = HelperBackend.start(helper, callTimeoutMillis = 300)
        val other = helper.session()
        bot.open(bot.windows().last())
        val waiting = async { runCatching { other.asks("type") }.exceptionOrNull() }
        assertFailsWith<ComputerUseException.TimedOut> { bot.type("hello") }
        assertFalse(bot.running)
        assertIs<ComputerUseException.NotRunning>(waiting.await())
        assertFalse(other.isAlive)
        assertTrue(withTimeoutOrNull(1_000.milliseconds) { other.noticed.receiveCatching() }!!.isClosed)
        assertEquals(1, started.size, "nothing is started before somebody asks")

        List(2) { helper.session() }.forEach { it.asks() }
        assertEquals(listOf(0, 0), before)
    }

    @Test
    fun aSessionThatDoesNotEndTakesItsHelperWithIt() = test {
        val helper = helper("deaf", "normal")
        val (first, second) = List(2) { helper.session() }
        first.stop()
        assertFalse(second.isAlive)
        helper.session().asks()
        assertEquals(listOf(0, 0), before)
    }

    @Test
    fun oneThatStoppedByItselfIsReplacedForAll() = test {
        val helper = helper()
        val (first, second) = List(2) { helper.session() }
        assertFailsWith<ComputerUseException.NotRunning> { first.asks("hotkey") }
        while (second.isAlive) delay(1)
        helper.session().asks()
        // Those of the one before end nothing of the new one.
        first.stop()
        second.stop()
        assertTrue(started.last().isAlive)
        assertEquals(listOf(0, 0), before)
    }

    @Test
    fun whatOneStopsGoesOnForTheOther() = test {
        val helper = helper()
        val (bot, live) = List(2) { HelperBackend.start(helper) }
        for (one in listOf(bot, live)) one.open(one.windows().last())
        val typing = async { runCatching { bot.type("hello") }.exceptionOrNull() }
        while (Path.of(helperLog()).readLines().none { """"method":"type"""" in it }) delay(5)
        live.releaseAll()
        live.close()
        delay(50)
        assertTrue(typing.isActive)
        bot.releaseAll()
        assertEquals(RefusalReason.Cancelled, assertIs<ComputerUseException.Refused>(typing.await()).reason)
    }

    private fun helperLog(): String = ProcessHandle.of(started.single().pid).get().info().arguments().get().last()

    /** The system told it what is allowed when it started. */
    @Test
    fun aNewOneTakesThePlaceOfOneThatNobodyNeeds() = test {
        val helper = helper()
        var isSpare = false
        val pointing = helper.session { isSpare }
        val joined = helper.session(renew = true)
        assertFalse(joined.isNew, "somebody still points")
        joined.stop()

        isSpare = true
        val renewed = helper.session(renew = true)
        assertTrue(renewed.isNew)
        assertFalse(pointing.isAlive)
        renewed.asks()
        assertFalse(helper.session().isNew, "it is ended only for somebody who needs a new one")
        assertEquals(listOf(0, 0), before)
    }

    @Test
    fun whoGivesUpWhileItStartsLeavesNothingOpen() = test {
        val helper = helper("silent")
        assertEquals(null, withTimeoutOrNull(300.milliseconds) { HelperBackend.start(helper) })
        assertFalse(started.single().isAlive)
    }

    /** Its answer could show one what another sees. */
    @Test
    fun oneThatMixesUpItsSessionsIsEnded() = test {
        val helper = helper("mixes")
        val session = helper.session()
        val failure = assertFailsWith<ComputerUseException.NotRunning> { session.asks() }
        assertTrue("for another session" in failure.message.orEmpty(), failure.message)
        assertFalse(session.isAlive)
        assertNotEquals(true, started.single().isAlive)
    }
}
