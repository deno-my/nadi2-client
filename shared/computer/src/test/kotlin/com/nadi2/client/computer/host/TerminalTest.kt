package com.nadi2.client.computer.host

import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive

class TerminalTest {
    private val computer = TestComputer()

    @AfterTest
    fun tearDown() = computer.delete()

    @Test
    fun aCommandRunsInTheBotsFolderAndTellsItsEnd() = runBlocking<Unit> {
        computer.provision()
        val ran = computer.shell("pwd; echo oops >&2; exit 3")
        assertEquals("${computer.botHome}\n", ran.out)
        assertEquals("oops\n", ran.errors)
        assertEquals(3, ran.code)
        assertEquals(HostFrame.Done, ran.frames.last())
    }

    @Test
    fun theHomeOfAServersOwnComputerMeansTheBotsFolder() = runBlocking<Unit> {
        computer.provision()
        for (cwd in listOf("/home/nadi2", "/home/user", "")) assertEquals("${computer.botHome}\n", computer.shell("pwd", ""","cwd":"$cwd"""").out)
        assertEquals("${computer.botHome}/a/b\n", computer.shell("pwd", ""","cwd":"a/b"""").out)
        assertEquals("${computer.home}\n", computer.shell("pwd", ""","cwd":"${computer.home}"""").out)
    }

    @Test
    fun aCommandDoesNotStartOutsideTheTwoHomes() = runBlocking<Unit> {
        computer.provision()
        for (cwd in listOf("/etc", "../../../..", "${computer.home}/../..")) {
            val ran = computer.shell("echo ran", ""","cwd":"$cwd"""")
            assertEquals("", ran.out)
            assertEquals("path is outside this computer's home", ran.errors)
            assertEquals(1, ran.code)
        }
    }

    @Test
    fun aCommandGetsOnlyTheSettingsAShellNeeds() = runBlocking<Unit> {
        computer.provision()
        val ran = computer.shell("env", ""","env":{"GIVEN":"yes","DROPPED":"x"},"unsetEnv":["DROPPED"]""")
        assertTrue("GIVEN=yes" in ran.out.lines())
        assertFalse("SECRET_OF_THE_APP" in ran.out)
        assertFalse("DROPPED" in ran.out)
    }

    @Test
    fun textAcrossPiecesStaysWhole() = runBlocking<Unit> {
        computer.provision()
        // Three bytes each, so the pieces read end in the middle of one.
        val ran = computer.shell("i=0; while [ \$i -lt 20000 ]; do printf '%s' '你好世界'; i=\$((i+1)); done")
        assertEquals("你好世界".repeat(20000), ran.out)
    }

    @Test
    fun aCommandThatTakesTooLongIsEnded() = runBlocking<Unit> {
        computer.provision()
        val ran = computer.shell("echo \$\$; sleep 60", ""","timeoutMs":400""")
        assertEquals("command timed out after 400 ms\n", ran.errors)
        assertEquals(124, ran.code)
        eventually("the command is gone") { !runs(ran.out) }
    }

    @Test
    fun aProgramThatIsNotThereIsSaid() = runBlocking<Unit> {
        computer.provision()
        val ran = Ran(computer.ask("""{"method":"execute","botId":"bot","command":{"argv":["no-such-tool"]}}"""))
        assertEquals("spawn no-such-tool ENOENT", ran.errors)
        assertEquals(1, ran.code)
    }

    @Test
    fun aCommandEndedByASignalSaysWhich() = runBlocking<Unit> {
        computer.provision()
        val ran = computer.shell("kill -TERM \$\$")
        assertEquals("command terminated by SIGTERM\n", ran.errors)
        assertEquals(1, ran.code)
    }

    @Test
    fun turningItOffEndsARunningCommandWithAllItStarted() = runBlocking<Unit> {
        computer.provision()
        val frames = CopyOnWriteArrayList<HostFrame>()
        val running = async(Dispatchers.Default) { computer.shell("sleep 100 & echo \$!; echo \$\$; wait", frames = frames) }
        eventually("both have started") { Ran(frames).out.lines().size == 3 }
        val (child, shell) = Ran(frames).out.lines()
        assertTrue(runs(child) && runs(shell))
        computer.runner.close()
        assertEquals(STOPPED, running.await().frames.error)
        eventually("both are gone") { !runs(child) && !runs(shell) }
        assertEquals(STOPPED, computer.shell("echo again").frames.error)
    }

    @Test
    fun turningItOffEndsWhatACommandLeftInTheBackground() = runBlocking<Unit> {
        computer.provision()
        val left = computer.shell("sleep 100 >/dev/null 2>&1 & echo \$!").out
        assertTrue(runs(left))
        computer.runner.close()
        eventually("it is gone") { !runs(left) }
    }

    @Test
    fun stoppingOneRunLeavesTheOthers() = runBlocking<Unit> {
        computer.provision()
        val one = computer.shell("sleep 100 >/dev/null 2>&1 & echo \$!", run = "one").out
        val two = computer.shell("sleep 100 >/dev/null 2>&1 & echo \$!", run = "two").out
        computer.ask("""{"method":"cancelRunWork","botId":"bot","targetRunId":"one"}""")
        eventually("the first is gone") { !runs(one) }
        assertTrue(runs(two))
    }

    @Test
    fun aRequestThatIsCancelledEndsItsCommandAndSaysNothingMore() = runBlocking<Unit> {
        computer.provision()
        val frames = CopyOnWriteArrayList<HostFrame>()
        val running: Job = launch(Dispatchers.Default) { computer.shell("echo \$\$; sleep 100", frames = frames) }
        eventually("it has started") { frames.isNotEmpty() }
        running.cancel()
        running.join()
        val said = frames.size
        eventually("it is gone") { !runs(Ran(frames).out) }
        assertEquals(said, frames.size)
    }

    @Test
    fun aStoppedComputerRunsNothingUntilItIsMadeReadyAgain() = runBlocking<Unit> {
        computer.provision()
        computer.ask("""{"method":"writeFile","botId":"bot","file":{"path":"kept.txt","content":"${"kept".base64()}"}}""")
        computer.ask("""{"method":"stop","botId":"bot"}""")
        assertEquals("false", computer.ask("""{"method":"isRunning","botId":"bot"}""").value.jsonPrimitive.content)
        assertEquals("Local computer operation failed", computer.shell("echo ran").frames.error)
        assertEquals("false", computer.provision().fields.getValue("fresh").jsonPrimitive.content)
        assertEquals("kept", computer.shell("cat kept.txt").out)
    }

    @Test
    fun theSeventeenthCommandIsRefusedAndStoppingStillGetsThrough() = runBlocking<Unit> {
        computer.provision()
        val running = List(16) { async(Dispatchers.Default) { computer.shell("sleep 100 & echo \$!; wait") } }
        eventually("all have started") { ProcessHandle.current().children().filter { it.info().command().orElse("").endsWith("sh") }.count() >= 16 }
        assertEquals("Local computer is busy. Try again shortly.", computer.shell("echo ran").frames.error)
        computer.ask("""{"method":"stop","botId":"bot"}""")
        running.forEach { assertEquals(STOPPED, it.await().frames.error) }
    }

    @Test
    fun theShellsOwnPathIsUsed() = runBlocking<Unit> {
        val tools = Files.createDirectory(computer.home.resolve("tools"))
        val shell = computer.home.resolve("sh-with-noise")
        Files.writeString(shell, "#!/bin/sh\necho 'Welcome back'\nPATH=$tools:/bin\nexport PATH\nshift\neval \"\$1\"\n")
        shell.toFile().setExecutable(true)
        val path = ShellPath(CoroutineScope(Dispatchers.Default), computer.home, shell.toString(), computer.environment)
        assertNull(path.current)
        path.refresh().join()
        assertEquals("$tools:/bin", path.current)
    }
}
