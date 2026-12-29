package com.nadi2.client.computer.host

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** What a command does, as the server reads it. */
internal sealed interface CommandEvent {
    class Out(val text: String) : CommandEvent
    class Err(val text: String) : CommandEvent
    class Exit(val code: Int) : CommandEvent
}

/** Runs the bots' commands, and knows everything they started until it ends or is stopped. */
internal class Terminal(
    private val userHome: Path,
    private val shellPath: ShellPath,
    private val environment: Map<String, String> = System.getenv(),
    private val hold: BotHold = BotHold(),
) {
    private class Owned(val command: OwnedCommand, val botHome: Path, val runId: String?)

    private val owned = mutableSetOf<Owned>()
    private var refusing = false
    private var sweeper: Thread? = null
    private val onHold: (Boolean) -> Unit = { still -> synchronized(owned) { owned.forEach { it.command.hold(still) } } }

    init {
        hold.follow(onHold)
    }

    /**
     * Runs one command and hands on what it writes as it comes. A caller that takes it slowly slows the
     * command down, so nothing piles up here. Cancelling stops the command with everything it started.
     */
    suspend fun run(botHome: Path, command: HostCommand, runId: String?, emit: suspend (CommandEvent) -> Unit) {
        val cwd = folder(command.cwd, botHome)
        if (!cwd.startsWith(botHome) && !cwd.startsWith(userHome)) return emit.end(1, "path is outside this computer's home")
        Files.createDirectories(cwd)
        if (command.argv.first().isEmpty() || command.argv.any { '\u0000' in it }) return emit.end(1, "command rejected\n")
        val started = try {
            startOnceFree(command.argv, cwd, commandEnvironment(command), botHome, runId)
        } catch (e: IOException) {
            return emit.end(1, e.message.orEmpty())
        }
        var missing = false
        var finished = false
        try {
            withContext(threads) {
                val until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(command.allowedMillis)
                var lastErrors = ""
                while (true) {
                    currentCoroutineContext().ensureActive()
                    for (output in started.command.read(LOOK_MILLIS)) {
                        if (output.fromErrors) {
                            lastErrors += output.text
                            missing = missing || NOT_FOUND in lastErrors
                            lastErrors = lastErrors.takeLast(NOT_FOUND.length)
                        }
                        emit(if (output.fromErrors) CommandEvent.Err(output.text) else CommandEvent.Out(output.text))
                    }
                    val end = started.command.ended()
                    if (end != null) {
                        finished = true
                        missing = missing || end.code == 127
                        return@withContext emit.end(end.code, end.signal?.let { "command terminated by ${signalName(it)}\n" })
                    }
                    if (System.nanoTime() - until > 0) return@withContext emit.end(124, "command timed out after ${command.allowedMillis} ms\n")
                }
            }
        } finally {
            if (!finished) started.command.kill()
            started.command.close()
            if (missing) shellPath.refreshAfterMissingCommand()
            sweep()
        }
    }

    private suspend fun startOnceFree(argv: List<String>, cwd: Path, env: Map<String, String>, botHome: Path, runId: String?): Owned {
        while (true) {
            hold.free()
            start(argv, cwd, env, botHome, runId)?.let { return it }
        }
    }

    /** Null when nothing may start now. */
    private fun start(argv: List<String>, cwd: Path, env: Map<String, String>, botHome: Path, runId: String?): Owned? = synchronized(owned) {
        // Both checked in the lock, so that none starts right after everything was stopped or held.
        if (refusing) throw HostRefusal(STOPPED)
        if (hold.held) return null
        sweep()
        if (owned.size >= MAX_OWNED) throw IllegalStateException("Too many commands in the background")
        Owned(OwnedCommand.start(argv, cwd, env), botHome, runId).also {
            owned += it
            keepSweeping()
        }
    }

    /**
     * Forgets a group soon after its last program ended. macOS gives the number out again in time, and then a
     * stop would end something that is not ours.
     */
    private fun keepSweeping() {
        if (sweeper != null) return
        sweeper = Thread({
            while (true) {
                Thread.sleep(SWEEP_MILLIS)
                synchronized(owned) {
                    sweep()
                    if (owned.isEmpty()) {
                        sweeper = null
                        return@Thread
                    }
                }
            }
        }, "computer-sweep").apply { isDaemon = true }.also { it.start() }
    }

    /** Ends what the bot with this folder runs, or only what [runId] of it does. */
    fun stop(botHome: Path, runId: String? = null) = stopWhere { it.botHome == botHome && (runId == null || it.runId == runId) }

    /** Ends everything at once, and starts nothing more. */
    fun close() {
        synchronized(owned) { refusing = true }
        stopWhere { true }
        hold.leave(onHold)
    }

    private fun stopWhere(which: (Owned) -> Boolean) = synchronized(owned) {
        val gone = owned.filter(which)
        OwnedCommand.killAll(gone.map { it.command })
        owned -= gone.toSet()
    }

    private fun sweep() = synchronized(owned) {
        owned.removeAll { !it.command.groupAlive() }
        Unit
    }

    private fun folder(asked: String?, botHome: Path): Path =
        if (asked.isNullOrEmpty() || asked == COMPUTER_HOME || asked == "/home/user") botHome else botHome.resolve(asked).normalize()

    private fun commandEnvironment(command: HostCommand): Map<String, String> {
        val env = environment.filterKeys { name -> name.uppercase().let { it in PASSED_ON || it.startsWith("LC_") } }.toMutableMap()
        shellPath.current?.let { found -> env["PATH"] = (found.split(':') + env["PATH"].orEmpty().split(':')).filter { it.isNotEmpty() }.distinct().joinToString(":") }
        env += command.env.filterKeys { it.isNotEmpty() && '=' !in it }
        command.unsetEnv.forEach(env::remove)
        return env
    }

    private suspend fun (suspend (CommandEvent) -> Unit).end(code: Int, why: String?) {
        if (why != null) this(CommandEvent.Err(why))
        this(CommandEvent.Exit(code))
    }

    companion object {
        /** The bots' home on a server's own computer. Here it means the bot's folder. */
        private const val COMPUTER_HOME = "/home/nadi2"
        private const val MAX_OWNED = 256
        private const val LOOK_MILLIS = 100
        private const val SWEEP_MILLIS = 1_000L
        private const val NOT_FOUND = "command not found"

        /** What a shell and its tools need. Nothing else of the app's own environment reaches a command. */
        private val PASSED_ON = setOf(
            "PATH", "HOME", "USER", "LOGNAME", "SHELL", "LANG", "LANGUAGE", "TERM", "TZ", "TMPDIR", "TEMP", "TMP",
            "DISPLAY", "WAYLAND_DISPLAY", "XDG_RUNTIME_DIR", "DBUS_SESSION_BUS_ADDRESS", "HTTP_PROXY", "HTTPS_PROXY", "NO_PROXY", "ALL_PROXY",
            "SSH_AUTH_SOCK", "SSL_CERT_FILE", "SSL_CERT_DIR", "NODE_EXTRA_CA_CERTS", "REQUESTS_CA_BUNDLE", "CURL_CA_BUNDLE", "GIT_SSL_CAINFO",
        )

        /** Each command waits on a thread of its own, so long ones never hold up the app's other work. */
        internal val threads = Executors.newCachedThreadPool { work -> Thread(work, "computer-command").apply { isDaemon = true } }.asCoroutineDispatcher()

        private val SIGNALS = mapOf(1 to "SIGHUP", 2 to "SIGINT", 3 to "SIGQUIT", 4 to "SIGILL", 6 to "SIGABRT", 8 to "SIGFPE", 9 to "SIGKILL", 11 to "SIGSEGV", 13 to "SIGPIPE", 14 to "SIGALRM", 15 to "SIGTERM")

        private fun signalName(number: Int) = SIGNALS[number] ?: "signal $number"
    }
}

/** What the server is told of work that was stopped here. */
internal const val STOPPED = "Local computer operation stopped"
