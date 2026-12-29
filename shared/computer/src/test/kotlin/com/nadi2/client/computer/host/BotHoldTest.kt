package com.nadi2.client.computer.host

import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Commands of bots while the person answers what only they may, with real commands. */
class BotHoldTest {
    private val hold = BotHold()
    private val computer = TestComputer(CoroutineScope(Dispatchers.Default), hold = hold)

    @AfterTest
    fun tearDown() = computer.delete()

    private fun size(name: String) = computer.botHome.resolve(name).let { if (Files.exists(it)) Files.size(it) else 0 }

    @Test
    fun aNewCommandOfAnyBotWaitsUntilEveryQuestionIsAnswered() = runBlocking<Unit> {
        computer.provision()
        computer.ask("""{"method":"provision","botId":"other"}""")
        val first = hold.take()
        val second = hold.take()
        val commands = listOf(execute("echo ran"), execute("echo ran").replace(""""botId":"bot"""", """"botId":"other"""")).map { async(Dispatchers.Default) { Ran(computer.ask(it)) } }
        delay(300)
        assertFalse(commands.any { it.isCompleted })
        first.close()
        // Closing one twice lets go of nothing of the other.
        first.close()
        delay(300)
        assertFalse(commands.any { it.isCompleted })
        second.close()
        assertEquals(listOf("ran\n", "ran\n"), commands.map { it.await().out })
    }

    @Test
    fun aRunningCommandStandsStillWithWhatItStartedAndGoesOn() = runBlocking<Unit> {
        computer.provision()
        val script = "(while true; do echo x >> child; sleep 0.02; done) & while [ ! -f end ]; do echo x >> own; sleep 0.02; done; kill %1; echo ended"
        val command = async(Dispatchers.Default) { computer.shell(script) }
        eventually("both write") { size("own") > 4 && size("child") > 4 }
        val question = hold.take()
        delay(100)
        val before = size("own") to size("child")
        delay(500)
        assertEquals(before, size("own") to size("child"))
        question.close()
        eventually("both go on") { size("own") > before.first + 4 && size("child") > before.second + 4 }
        Files.createFile(computer.botHome.resolve("end"))
        val ran = command.await()
        assertEquals("ended\n" to 0, ran.out to ran.code)
    }

    @Test
    fun whatStandsStillCanStillBeStopped() = runBlocking<Unit> {
        computer.provision()
        val frames = java.util.concurrent.CopyOnWriteArrayList<HostFrame>()
        val command = launch(Dispatchers.Default) { computer.shell("echo $$; sleep 100", frames = frames) }
        eventually("it runs") { frames.isNotEmpty() }
        val pid = Ran(frames).out
        hold.take().use {
            computer.ask("""{"method":"stop","botId":"bot"}""")
            eventually("it is gone") { !runs(pid) }
        }
        command.join()
    }

    @Test
    fun stoppingEndsWhatWaitsToStart() = runBlocking<Unit> {
        computer.provision()
        hold.take().use {
            val command = async(Dispatchers.Default) { computer.shell("echo ran > made") }
            delay(200)
            computer.runner.close()
            assertEquals(STOPPED, command.await().frames.error)
        }
        delay(200)
        assertFalse(Files.exists(computer.botHome.resolve("made")))
    }

    @Test
    fun aComputerTurnedOnDuringTheQuestionIsHeldToo() = runBlocking<Unit> {
        val question = hold.take()
        val later = TestComputer(CoroutineScope(Dispatchers.Default), hold = hold)
        try {
            later.provision()
            val command = async(Dispatchers.Default) { later.shell("echo ran") }
            delay(300)
            assertFalse(command.isCompleted)
            question.close()
            assertTrue(command.await().out == "ran\n")
        } finally {
            later.delete()
        }
    }
}
