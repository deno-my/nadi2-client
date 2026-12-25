package com.nadi2.client.computer.pilot

import com.nadi2.client.computer.helper.ignoringFailure
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What macOS allows the program that started the pilot, and which program that is. */
@Serializable
internal data class Allowed(val screenRecording: Boolean, val accessibility: Boolean, val program: String)

/** What happened in a window, by its own account and not the driver's. */
@Serializable
internal data class WindowState(
    val active: Boolean,
    /** Whether it covers the whole main screen, in front or not. */
    val fullScreen: Boolean,
    val presses: Int,
    val field: String,
    val colour: String,
    val menuOpen: Boolean,
    /** How often the menu was opened. */
    val menuOpens: Int,
    val hiddenPresses: Int,
    val shortcuts: Int,
    val stripeClicks: Int,
    val sheetPresses: Int,
    val dialogPresses: Int,
    val alertPresses: Int,
    /** Whether its sheet, dialog or alert is open. */
    val ownOpen: Boolean,
    val mouse: List<Double>,
    val list: List<Double>,
)

/** A running copy of `PilotWindow.swift`. */
internal class PilotWindow(binary: Path, val name: String) : AutoCloseable {
    private val process = ProcessBuilder(binary.toString(), "--name", name).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    val pid: Long get() = process.pid()
    val isAlive: Boolean get() = process.isAlive
    private val answers = LinkedBlockingQueue<String>()

    init {
        thread(isDaemon = true) {
            // Ends with an error when the window is closed from here.
            ignoringFailure { process.inputStream.bufferedReader().forEachLine { answers.put(it) } }
        }
    }

    fun send(command: String): WindowState {
        check(process.isAlive) { "the $name window was closed" }
        process.outputStream.apply {
            write("$command\n".toByteArray())
            flush()
        }
        val line = answers.poll(3, TimeUnit.SECONDS) ?: error("the $name window does not answer")
        return Json.decodeFromString(line)
    }

    fun state() = send("state")

    /** Waits up to [millis] for something to be true of the window; returns whether it became so. */
    fun waitFor(millis: Long = 1_500, what: (WindowState) -> Boolean): Boolean {
        val end = System.nanoTime() + millis * 1_000_000
        while (System.nanoTime() < end) {
            if (what(state())) return true
            Thread.sleep(20)
        }
        return false
    }

    override fun close() {
        process.destroy()
        if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly().waitFor()
    }

    companion object {
        fun build(source: Path): Path {
            val binary = source.resolveSibling("pilot-window")
            if (binary.exists() && binary.getLastModifiedTime() >= source.getLastModifiedTime()) return binary
            Files.deleteIfExists(binary)
            val compiler = ProcessBuilder("swiftc", "-O", "-o", binary.toString(), source.toString()).inheritIO().start()
            check(compiler.waitFor() == 0) { "the test window did not compile" }
            return binary
        }

        fun allowed(binary: Path): Allowed {
            val check = ProcessBuilder(binary.toString(), "--check").start()
            return Json.decodeFromString(check.inputStream.bufferedReader().readText())
        }
    }
}
