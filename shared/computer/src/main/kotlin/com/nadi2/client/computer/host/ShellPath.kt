package com.nadi2.client.computer.host

import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The PATH of the person's own shell. An app started from the Dock has a short one, and many installers add
 * their tools only in files such as `~/.zshrc`.
 */
internal class ShellPath(
    private val scope: CoroutineScope,
    private val home: Path,
    private val shell: String = System.getenv("SHELL")?.takeIf { it.isNotEmpty() } ?: "/bin/zsh",
    private val environment: Map<String, String> = System.getenv(),
    private val timeoutMillis: Long = 10_000,
) {
    /** Null until it was read once. */
    @Volatile
    var current: String? = null
        private set

    private var reading: Job? = null
    private var lastMissing: Long? = null

    @Synchronized
    fun refresh(): Job {
        reading?.takeIf { it.isActive }?.let { return it }
        return scope.launch(Terminal.threads) { read()?.let { current = it } }.also { reading = it }
    }

    /** Looks for a tool installed meanwhile, at most once a minute. */
    @Synchronized
    fun refreshAfterMissingCommand() {
        val now = System.nanoTime()
        if (lastMissing?.let { now - it < TimeUnit.MINUTES.toNanos(1) } == true) return
        lastMissing = now
        refresh()
    }

    private fun read(): String? {
        // The shell's own files can print anything, so only what is between these counts.
        val id = Random.nextLong().toULong().toString(16)
        val (start, end) = "__NADI2_PATH_${id}_START__" to "__NADI2_PATH_${id}_END__"
        val name = Path.of(shell).fileName.toString()
        val value = if (name == "fish") "(string join : \$PATH)" else "\"\$PATH\""
        val flags = if (name in setOf("zsh", "bash", "fish")) "-ilc" else "-lc"
        val command = try {
            OwnedCommand.start(listOf(shell, flags, "printf '%s%s%s' $start $value $end"), home, environment)
        } catch (_: IOException) {
            return null
        }
        command.use {
            val until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
            var said = ""
            while (System.nanoTime() - until < 0 && said.length <= MAX_SAID) {
                command.read(100).filter { !it.fromErrors }.forEach { said += it.text }
                val from = said.indexOf(start)
                val to = if (from < 0) -1 else said.indexOf(end, from)
                if (to >= 0) return said.substring(from + start.length, to).takeIf { path -> path.isNotEmpty() && path.none { it == '\n' || it == '\r' || it == '\u0000' } }
                if (command.ended() != null) return null
            }
            command.kill()
            return null
        }
    }

    private companion object {
        const val MAX_SAID = 256 * 1024
    }
}
