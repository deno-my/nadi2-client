package com.nadi2.client.computer.helper

import com.nadi2.client.computer.ComputerUseException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/**
 * One running helper, and the requests it has not answered yet. Everything goes over its own stdin and
 * stdout. It ends when stdin closes, so it also ends with this app, however that ends. [SharedHelper] starts it,
 * and those who use it have a [HelperSession] each.
 */
internal class HelperProcess private constructor(private val process: Process) {
    private class Waiting(val session: Long, val answer: CompletableDeferred<HelperAnswer>)

    private val nextId = AtomicLong(1)
    private val nextSession = AtomicLong(1)
    private val waiting = ConcurrentHashMap<Long, Waiting>()
    private val open = ConcurrentHashMap<Long, HelperSession>()
    private val errors = ArrayDeque<String>()
    private val writing = Any()

    @Volatile
    private var stopping = false

    val pid: Long get() = process.pid()
    val isAlive: Boolean get() = process.isAlive

    /** Those that use it now. */
    val sessions: Collection<HelperSession> get() = open.values

    private val errorReader = thread(isDaemon = true, name = "computer-helper-errors") {
        // Read to the end, or the helper would block on a full pipe.
        ignoringFailure { process.errorStream.bufferedReader().forEachLine(::keep) }
    }

    init {
        thread(isDaemon = true, name = "computer-helper-answers") {
            ignoringFailure { process.inputStream.bufferedReader().forEachLine(::take) }
            // Nothing more can be answered, so a helper that still runs is of no use.
            if (!stopping && !process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly().waitFor()
            failWaiting()
            open.values.forEach { it.over() }
        }
    }

    /** Numbers a session with [make]. No number is given twice. */
    fun join(make: (number: Long) -> HelperSession): HelperSession = make(nextSession.getAndIncrement()).also {
        open[it.number] = it
        if (!isAlive) it.over()
    }

    /** Forgets [session], whose answers nobody waits for any more. The helper is not told. */
    fun leave(session: HelperSession) {
        open.remove(session.number)
        failWaiting { it.session == session.number }
    }

    /** Sends a request of a session. The answer fails when the helper ends first. */
    suspend fun send(session: Long, method: String, params: JsonObject): Deferred<HelperAnswer> = withContext(NonCancellable + Dispatchers.IO) {
        val id = nextId.getAndIncrement()
        val answer = CompletableDeferred<HelperAnswer>()
        waiting[id] = Waiting(session, answer)
        val line = helperJson.encodeToString(HelperRequest(id, session, method, params)) + "\n"
        try {
            synchronized(writing) {
                process.outputStream.write(line.toByteArray())
                process.outputStream.flush()
            }
        } catch (_: IOException) {
            waiting.remove(id)
            process.waitFor(1, TimeUnit.SECONDS)
            answer.completeExceptionally(notRunning())
        }
        // It may have ended between the two, after those that waited were told.
        if (!process.isAlive) failWaiting()
        answer
    }

    /** Asks it to end by closing its stdin, which also lets go of held keys, and ends it by force if it does not. */
    suspend fun stop() = withContext(NonCancellable + Dispatchers.IO) {
        stopping = true
        ignoringFailure { process.outputStream.close() }
        if (!process.waitFor(STOP_SECONDS, TimeUnit.SECONDS)) process.destroyForcibly().waitFor()
        failWaiting()
    }

    private fun take(line: String) {
        val answer = try {
            helperJson.decodeFromString<HelperAnswer>(line)
        } catch (_: IllegalArgumentException) {
            // Without the line: it can hold what is on the screen. The call it was for would wait for nothing.
            keep("an answer was not understood")
            process.destroyForcibly()
            return
        }
        val session = answer.session?.let(open::get)
        if (answer.event == "person") if (answer.what == "press") answer.by?.let { session?.presses?.trySend(it) } else answer.what?.let { session?.noticed?.trySend(it) }
        val asked = answer.id?.let(waiting::get) ?: return
        if (answer.session != asked.session) {
            // It can hold what another one sees, and a helper that mixes them up cannot be trusted with any.
            keep("an answer was for another session")
            process.destroyForcibly()
            return
        }
        waiting.remove(answer.id)?.answer?.complete(answer)
    }

    private fun failWaiting(which: (Waiting) -> Boolean = { true }) {
        for ((id, one) in waiting.entries.toList()) if (which(one)) waiting.remove(id)?.answer?.completeExceptionally(notRunning())
    }

    private fun notRunning(): ComputerUseException {
        if (stopping || process.isAlive) return ComputerUseException.NotRunning("The driver was closed")
        errorReader.join(500)
        val said = synchronized(errors) { errors.joinToString(" | ") }
        return ComputerUseException.NotRunning("The driver stopped by itself (code ${process.exitValue()}). $said".trim())
    }

    /** The helper writes no texts of the screen there. */
    private fun keep(line: String) = synchronized(errors) {
        if (errors.size == 10) errors.removeFirst()
        errors.addLast(line)
        Unit
    }

    companion object {
        /** Longer than the helper gives its own last call. */
        private const val STOP_SECONDS = 4L

        /** The helper gets these and nothing else of the app's environment, which can hold secrets. */
        private val PASSED_ON = setOf("HOME", "USER", "LANG", "LC_ALL", "TMPDIR")

        suspend fun start(command: List<String>): HelperProcess = withContext(NonCancellable + Dispatchers.IO) {
            val builder = ProcessBuilder(command)
            builder.environment().keys.retainAll(PASSED_ON)
            try {
                HelperProcess(builder.start())
            } catch (e: IOException) {
                throw ComputerUseException.NotRunning("The driver could not be started", e)
            }
        }
    }
}
