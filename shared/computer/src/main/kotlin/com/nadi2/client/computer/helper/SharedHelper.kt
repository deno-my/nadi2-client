package com.nadi2.client.computer.helper

import java.nio.file.Path
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject

/**
 * The one helper of the app that takes pictures, for all who need it: the bots, Point and Ask, and Live Assist. macOS
 * knows a program that takes pictures by its file, and two processes of one file block each other until a picture
 * hangs. So nothing else may start one that does, and here the next is started only once the one before is gone.
 *
 * Each has a session of its own. The helper starts with the first and ends with the last, so nobody who is done keeps it.
 * One that hangs is ended for all of them, and whoever asks next gets another.
 */
class SharedHelper internal constructor(private val start: suspend () -> HelperProcess) {
    /** The helper at [binary]. It is started only once it is needed. */
    constructor(binary: Path) : this({ HelperProcess.start(listOf(binary.toString())) })

    /** Held while one starts and until one has ended. */
    private val changing = Mutex()
    private var process: HelperProcess? = null

    /**
     * Joins the helper, or starts it. With [renew] another takes its place first, unless somebody else still needs it:
     * macOS tells a program only what was allowed when it started. [isSpare] says whether this session may be ended
     * for that. Whoever asks has to end the session, also when they are cancelled.
     */
    internal suspend fun session(renew: Boolean = false, isSpare: () -> Boolean = { false }): HelperSession = withContext(NonCancellable) {
        changing.withLock {
            process?.let { if (!it.isAlive || renew && it.sessions.all { other -> other.isSpare() }) stop(it) }
            val running = process
            val joined = running ?: start().also { process = it }
            joined.join { HelperSession(this@SharedHelper, joined, it, isNew = running == null, isSpare) }
        }
    }

    /** Ends [session], and with it the helper when it was the last one or [hangs]. The others go on otherwise. */
    internal suspend fun end(session: HelperSession, hangs: Boolean) = withContext(NonCancellable) {
        val helper = session.process
        val goesOn = changing.withLock {
            if (!session.close()) return@withContext
            helper.leave(session)
            (!hangs && helper.isAlive && helper.sessions.isNotEmpty()).also { if (!it) stop(helper) }
        }
        if (!goesOn) return@withContext
        // It lets go of keys and stops what runs first. One that cannot do that is of no use to the others either.
        val ended = withTimeoutOrNull(END_MILLIS.milliseconds) { helper.send(session.number, "end", JsonObject(emptyMap())).join() }
        if (ended == null) changing.withLock { stop(helper) }
    }

    private suspend fun stop(helper: HelperProcess) {
        if (process === helper) process = null
        helper.stop()
    }

    private companion object {
        /** Longer than the helper gives a last call. */
        const val END_MILLIS = 4_000L
    }
}
