package com.nadi2.client.computer.axp

import com.nadi2.client.computer.ComputerUseException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.util.HexFormat
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.io.path.deleteIfExists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * One `axp-cu-server` process: on 127.0.0.1 only, on a port the system picks, with a token of its own.
 *
 * Starting it already reads the screen on a Mac that allows Accessibility: the server follows the front
 * app from then on. So start it only when it is about to be used, and stop it right after.
 */
internal class AxpCuSidecar private constructor(
    private val process: Process,
    private val record: Path,
    private val errors: Errors,
    val port: Int,
    val token: String,
) {
    private val hook = thread(start = false, name = "axp-cu-stop") { kill(process.toHandle()) }

    val isAlive: Boolean get() = process.isAlive

    /** Why it stopped by itself, for a message, or null while it runs. */
    fun exitReason(): String? =
        if (process.isAlive) null else "The driver stopped by itself (code ${process.exitValue()}). ${errors.last()}".trim()

    /** Asks it to end, which also lets go of held keys, and ends it by force if it does not. */
    suspend fun stop() = withContext(NonCancellable + Dispatchers.IO) {
        kill(process.toHandle())
        record.deleteIfExists()
        // Refused while the JVM is ending, when the hook runs anyway.
        ignoringFailure { Runtime.getRuntime().removeShutdownHook(hook) }
    }

    /** Keeps the last lines the server printed, without its token. */
    private class Errors(private val token: String) {
        private val lines = ArrayDeque<String>()

        @Synchronized
        fun add(line: String) {
            if (lines.size == 10) lines.removeFirst()
            lines.addLast(line.replace(token, "…"))
        }

        @Synchronized
        fun last() = lines.joinToString(" | ")
    }

    companion object {
        private const val STOP_SECONDS = 3L
        private val LISTENING = Regex("""listening on 127\.0\.0\.1:(\d+) """)

        /** The server gets these and nothing else of the app's environment, which can hold secrets. */
        private val PASSED_ON = setOf(
            "PATH", "HOME", "USER", "LANG", "LC_ALL", "TMPDIR",
            "DISPLAY", "XAUTHORITY", "WAYLAND_DISPLAY", "XDG_RUNTIME_DIR", "XDG_SESSION_TYPE", "XDG_CURRENT_DESKTOP",
            "DBUS_SESSION_BUS_ADDRESS", "YDOTOOL_SOCKET",
            "SystemRoot", "SystemDrive", "windir", "ComSpec", "PATHEXT", "TEMP", "TMP", "USERPROFILE", "APPDATA", "LOCALAPPDATA",
        )

        /** Starts [command], normally only the path of the server, once those left behind in [stateDir] are gone. */
        suspend fun start(
            command: List<String>,
            stateDir: Path,
            capabilities: List<String> = AXP_CAPABILITIES,
            extraArguments: List<String> = emptyList(),
            readyTimeoutMillis: Long = 10_000,
        ): AxpCuSidecar = withContext(Dispatchers.IO) {
            Files.createDirectories(stateDir)
            stopOrphans(stateDir)

            val token = HexFormat.of().formatHex(ByteArray(32).also { SecureRandom().nextBytes(it) })
            val server = listOf("--backend", "auto", "--listen", "127.0.0.1:0", "--no-local-discovery", "--min-protocol-version", "1.0.0")
            val arguments = server +
                capabilities.flatMap { listOf("--max-capability", it) } + extraArguments
            val builder = ProcessBuilder(command + arguments).redirectOutput(ProcessBuilder.Redirect.DISCARD)
            builder.environment().keys.retainAll(PASSED_ON)
            builder.environment()["AXP_BOOTSTRAP_TOKEN"] = token
            val process = try {
                builder.start()
            } catch (e: IOException) {
                throw ComputerUseException.NotRunning("The driver could not be started", e)
            }

            val errors = Errors(token)
            val port = CompletableDeferred<Int?>()
            try {
                process.outputStream.close()
                val record = record(stateDir, process)
                // Read to the end, or the server would block on a full pipe.
                thread(isDaemon = true, name = "axp-cu-errors") {
                    ignoringFailure {
                        process.errorStream.bufferedReader().forEachLine { line ->
                            errors.add(line)
                            LISTENING.find(line)?.let { port.complete(it.groupValues[1].toInt()) }
                        }
                    }
                    port.complete(null)
                }
                val ready = withTimeout(readyTimeoutMillis) { port.await() }
                    ?: throw ComputerUseException.NotRunning("The driver stopped while starting. ${errors.last()}".trim())
                AxpCuSidecar(process, record, errors, ready, token).also { Runtime.getRuntime().addShutdownHook(it.hook) }
            } catch (e: Throwable) {
                withContext(NonCancellable) { kill(process.toHandle()) }
                recordOf(stateDir, process.pid()).deleteIfExists()
                if (e is TimeoutCancellationException) {
                    throw ComputerUseException.NotRunning("The driver did not start in time. ${errors.last()}".trim())
                }
                throw e
            }
        }

        /** Ends the servers of apps that are gone. Those of another running app, and other programs, are left alone. */
        fun stopOrphans(stateDir: Path) {
            for (file in stateDir.listDirectoryEntries("axp-cu-*.run")) {
                val lines = runCatching { file.readText().lines() }.getOrNull() ?: continue
                if (lines.size < 2) {
                    // Still being written by another app.
                    continue
                }
                if (running(lines[0]) != null) continue
                running(lines[1])?.let { kill(it) }
                file.deleteIfExists()
            }
        }

        private fun recordOf(stateDir: Path, pid: Long) = stateDir.resolve("axp-cu-$pid.run")

        private fun record(stateDir: Path, process: Process): Path {
            val file = recordOf(stateDir, process.pid())
            val temporary = stateDir.resolve(file.name + ".tmp")
            temporary.writeText(describe(ProcessHandle.current()) + "\n" + describe(process.toHandle()))
            return Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
        }

        /** Its id and start time: the system gives the id of an ended process to another one. */
        private fun describe(handle: ProcessHandle) =
            "${handle.pid()} ${handle.info().startInstant().map { it.toEpochMilli() }.orElse(0)}"

        private fun running(described: String): ProcessHandle? {
            val pid = described.substringBefore(' ').toLongOrNull() ?: return null
            return ProcessHandle.of(pid).orElse(null)?.takeIf { it.isAlive && describe(it) == described }
        }

        private fun kill(handle: ProcessHandle) {
            handle.destroy()
            if (!ended(handle)) {
                handle.destroyForcibly()
                ended(handle)
            }
        }

        private fun ended(handle: ProcessHandle): Boolean =
            runCatching { handle.onExit().get(STOP_SECONDS, TimeUnit.SECONDS) }.isSuccess || !handle.isAlive
    }
}
