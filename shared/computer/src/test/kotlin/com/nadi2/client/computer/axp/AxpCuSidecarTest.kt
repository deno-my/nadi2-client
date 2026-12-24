package com.nadi2.client.computer.axp

import com.nadi2.client.computer.ComputerUseException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.deleteIfExists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class AxpCuSidecarTest {
    private val stateDir: Path = Files.createTempDirectory("axp-sidecar")

    @AfterTest
    fun clean() {
        stateDir.listDirectoryEntries().forEach { it.deleteIfExists() }
        stateDir.deleteIfExists()
    }

    private fun fake(behaviour: String) = listOf(
        Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-cp", System.getProperty("java.class.path"), "com.nadi2.client.computer.axp.FakeAxpServerMain", behaviour,
    )

    @Test
    fun startsAnswersAndStops() = runBlocking<Unit> {
        val sidecar = AxpCuSidecar.start(fake("normal"), stateDir)
        AxpCuClient(sidecar.port, sidecar.token).use { it.open() }
        assertEquals(1, stateDir.listDirectoryEntries().size)

        sidecar.stop()
        assertFalse(sidecar.isAlive)
        assertTrue(stateDir.listDirectoryEntries().isEmpty())
    }

    @Test
    fun theTokenIsNewEachTimeAndNotOnTheCommandLine() = runBlocking<Unit> {
        val first = AxpCuSidecar.start(fake("show"), stateDir)
        val second = AxpCuSidecar.start(fake("show"), stateDir)
        first.stop()
        second.stop()
        assertEquals(64, first.token.length)
        assertNotEquals(first.token, second.token)

        val printed = first.exitReason().orEmpty()
        assertTrue("--listen 127.0.0.1:0 --no-local-discovery" in printed, printed)
        assertTrue("--max-capability tool:ui_click" in printed, printed)
        assertFalse("bootstrap-token" in printed || first.token in printed, printed)
        val passedOn = printed.substringAfter("env=[").substringBefore("]").split(", ").toSet()
        assertTrue("AXP_BOOTSTRAP_TOKEN" in passedOn)
        assertTrue(passedOn.none { it.startsWith("GRADLE") || it.startsWith("JAVA_HOME") }, passedOn.toString())
    }

    @Test
    fun aServerThatEndsWhileStartingSaysWhyWithoutItsToken() = runBlocking<Unit> {
        val failure = assertFailsWith<ComputerUseException.NotRunning> { AxpCuSidecar.start(fake("crash"), stateDir) }
        assertTrue("no display, token …" in failure.message.orEmpty(), failure.message)
        assertTrue(stateDir.listDirectoryEntries().isEmpty())
    }

    @Test
    fun aServerThatNeverGetsReadyIsEnded() = runBlocking<Unit> {
        val before = children()
        assertFailsWith<ComputerUseException.NotRunning> { AxpCuSidecar.start(fake("silent"), stateDir, readyTimeoutMillis = 1_500) }
        assertEquals(before, children())
    }

    @Test
    fun aProgramThatIsNotThereIsAnError() = runBlocking<Unit> {
        assertFailsWith<ComputerUseException.NotRunning> { AxpCuSidecar.start(listOf("/does/not/exist"), stateDir) }
    }

    @Test
    fun aServerThatDoesNotListenToTheRequestIsEndedByForce() = runBlocking<Unit> {
        val sidecar = AxpCuSidecar.start(fake("stubborn"), stateDir)
        sidecar.stop()
        assertFalse(sidecar.isAlive)
    }

    @Test
    fun aCrashIsNoticedAndTheBackendSaysSo() = runBlocking<Unit> {
        val backend = AxpCuBackend.start(fake("normal"), stateDir)
        val pid = stateDir.listDirectoryEntries().single().readText().lines()[1].substringBefore(' ').toLong()
        val server = ProcessHandle.of(pid).get()
        server.destroyForcibly()
        server.onExit().get(5, TimeUnit.SECONDS)

        val failure = assertFailsWith<ComputerUseException.NotRunning> { backend.type("x") }
        assertTrue("stopped by itself" in failure.message.orEmpty(), failure.message)
        backend.close()
        assertTrue(stateDir.listDirectoryEntries().isEmpty())
    }

    @Test
    fun aServerWhoseAppIsGoneIsEndedAtTheNextStart() = runBlocking<Unit> {
        val sidecar = AxpCuSidecar.start(fake("normal"), stateDir)
        val record = stateDir.listDirectoryEntries().single()
        AxpCuSidecar.stopOrphans(stateDir)
        assertTrue(sidecar.isAlive, "its app still runs")

        // The same record, as an app that has ended since would have left it.
        record.writeText("${endedPid()} 1\n" + record.readText().lines()[1])
        AxpCuSidecar.stopOrphans(stateDir)
        assertFalse(sidecar.isAlive)
        assertFalse(Files.exists(record))
        sidecar.stop()
    }

    @Test
    fun anotherProgramWithTheOldNumberIsLeftAlone() {
        val other = ProcessBuilder(fake("silent")).redirectErrorStream(true).start()
        try {
            stateDir.resolve("axp-cu-${other.pid()}.run").writeText("${endedPid()} 1\n${other.pid()} 1")
            AxpCuSidecar.stopOrphans(stateDir)
            assertTrue(other.isAlive)
        } finally {
            other.destroyForcibly().waitFor()
        }
    }

    private fun children() = ProcessHandle.current().children().map { it.pid() }.toList().toSet()

    private fun endedPid(): Long = ProcessBuilder(fake("crash")).start().also { it.waitFor() }.pid()
}
