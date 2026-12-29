package com.nadi2.client.computer.host

import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** What answers the server's requests over the line. */
internal interface HostAnswers {
    suspend fun answer(input: JsonElement, send: suspend (HostFrame) -> Unit)

    /** Removes copies that are not complete, once nobody can finish them. */
    fun dropCopies()
}

/** Told to what the server asks by itself before the person chose, as the upstream app says it. */
internal const val NOT_ALLOWED = "Not allowed on this computer. In Nadi Bot, open Settings, Computers and turn on \"Let bots use this computer\"."

/** Told to the bot when the person pressed Cancel. */
internal const val REFUSED = "The person did not let bots use this computer."

/** Told to the bot when the person closed the question without an answer, or it was not answered in time. */
internal const val NOT_ANSWERED = "The person did not answer whether bots may use this computer."

/**
 * Stands before [runner] while the person has not chosen whether bots may use this computer. A bot's work waits
 * for their answer, all of it on one question, which [asks] opens with the first bot that waits. What cannot
 * exist before anything ran here is answered at once, and nothing reaches [runner] before [allow].
 *
 * Each waiting request ends exactly once: the first of an answer, a stop, its own time limit or its cancelling
 * decides, so a request that was refused never runs.
 *
 * A bot's stop ends what waits as [HostRunner] ends what runs: cancelRunWork the commands of its run, stop and
 * destroy all of its bot's work. What arrives after a stop is treated as [HostRunner] treats it then: a command
 * of a cancelled run waits as any other, and a stopped bot's folder is marked stopped once allowed, before
 * anything goes through, so that its commands fail until it is made again.
 */
internal class AskFirst(
    private val runner: HostRunner,
    private val asks: (botId: String) -> Unit,
    private val aliveMillis: Long = 30_000,
    private val deadline: (HostRequest) -> Long = { it.deadlineMillis },
) : HostAnswers {
    private sealed interface End {
        data object Run : End
        data object Refused : End
        data object NotAnswered : End
        data object Stopped : End
    }

    private class Waiting(val request: HostRequest) {
        val run = runOf(request)
        val end = CompletableDeferred<End>()

        /** Let through, then stopped before [HostRunner] took it on. Guarded by the lock. */
        var stopped = false
    }

    private val lock = Any()
    private val waiting = mutableSetOf<Waiting>()

    /** Let through on Allow, and not yet done: a stop that comes before [HostRunner] took them on ends them too. */
    private val released = mutableSetOf<Waiting>()

    /** The bots stopped before the person chose, whose folders are marked stopped on Allow. */
    private val stoppedBots = mutableSetOf<String>()

    /** For good, once there is one: [End.Run], [End.Refused] or [End.Stopped]. */
    private var decided: End? = null

    /** Whether a question is open, which every bot that asks next waits on as well. */
    private var asking = false

    /** The runs whose question was closed without an answer. They are not asked about again. */
    private val putOff = mutableSetOf<String>()

    /** Whether the person let bots use it, so that everything goes to the runner. */
    val allowed: Boolean get() = synchronized(lock) { decided == End.Run }

    /** Whether the person can still choose here. */
    val undecided: Boolean get() = synchronized(lock) { decided == null }

    /** How many requests wait for the answer. */
    val waitingCount: Int get() = synchronized(lock) { waiting.size }

    override suspend fun answer(input: JsonElement, send: suspend (HostFrame) -> Unit) {
        val since = System.nanoTime()
        val request = readRequest(input) ?: return if (allowed) runner.answer(input, send) else send(HostFrame.Failed("Local computer request is invalid"))
        if (request.stops()) return stop(request, input, send)
        if (!allowed && request.answeredBeforeChoosing()) return answerAtOnce(request, send)
        val wait = Waiting(request)
        var ask = false
        val now: End? = synchronized(lock) {
            when {
                decided != null -> decided
                wait.run in putOff -> End.NotAnswered
                else -> {
                    waiting += wait
                    ask = !asking
                    asking = true
                    null
                }
            }
        }
        if (ask) asks(request.botId)
        val end = now ?: waitFor(wait, request, send)
        when (end) {
            End.Run -> try {
                runner.answer(input, send, waitedMillis = (System.nanoTime() - since) / 1_000_000, admitIf = { synchronized(lock) { !wait.stopped } })
            } finally {
                synchronized(lock) { released -= wait }
            }
            End.Refused -> send(HostFrame.Failed(REFUSED))
            End.NotAnswered -> send(HostFrame.Failed(NOT_ANSWERED))
            End.Stopped -> send(HostFrame.Failed(STOPPED))
        }
    }

    /** Says that it still waits, until its end is decided or its own time is over. A cancel ends it without an answer. */
    private suspend fun waitFor(wait: Waiting, request: HostRequest, send: suspend (HostFrame) -> Unit): End {
        try {
            coroutineScope {
                val alive = launch {
                    while (true) {
                        delay(aliveMillis.milliseconds)
                        send(HostFrame.Alive)
                    }
                }
                withTimeoutOrNull(deadline(request).milliseconds) { wait.end.await() }
                alive.cancel()
            }
        } finally {
            synchronized(lock) {
                waiting -= wait
                // Its own time limit, the server's cancel or a lost line came first.
                wait.end.complete(End.NotAnswered)
            }
        }
        return wait.end.getCompleted()
    }

    /**
     * Ends what waits, and what was let through but not yet taken on, that [stop] ends in [HostRunner], each with
     * STOPPED. Other runs wait on, and the question stays open. Allowed, the stop then goes to [HostRunner] for
     * what runs; otherwise it is answered at once.
     */
    private suspend fun stop(stop: HostRequest, input: JsonElement, send: suspend (HostFrame) -> Unit) {
        val goesOn = synchronized(lock) {
            val ended = waiting.filter { it.request.endedBy(stop) }
            ended.forEach { it.end.complete(End.Stopped) }
            waiting -= ended.toSet()
            released.filter { it.request.endedBy(stop) }.forEach { it.stopped = true }
            if (decided == null && stop !is HostRequest.CancelRunWork) stoppedBots += stop.botId
            decided == End.Run
        }
        if (goesOn) runner.answer(input, send) else answerAtOnce(stop, send)
    }

    override fun dropCopies() {
        if (allowed) runner.dropCopies()
    }

    /** Lets what waits through, into the usual limits. False when it was decided otherwise first. */
    fun allow(): Boolean = decide(End.Run)

    /** Cancel: refuses what waits, and everything after it. False when it was decided otherwise first. */
    fun refuse(): Boolean = decide(End.Refused)

    /** Closed without an answer: what waits ends, and the same runs are not asked about again. */
    fun putOff() = synchronized(lock) {
        if (decided != null) return@synchronized
        for (wait in waiting) if (wait.end.complete(End.NotAnswered)) putOff += wait.run
        waiting.clear()
        asking = false
    }

    /** Signing out, quitting, off: nothing waits or starts after it unless it was allowed before. */
    fun close() {
        decide(End.Stopped)
    }

    private fun decide(end: End): Boolean = synchronized(lock) {
        if (decided != null) return@synchronized false
        decided = end
        if (end == End.Run) {
            released += waiting
            // Before anything goes through, as the stops would have left it. A folder that cannot say so stops
            // what its bot let through instead.
            for (bot in stoppedBots) {
                if (runCatching { runner.markStopped(bot) }.isFailure) {
                    released.filter { it.request.endedBy(HostRequest.Stop(bot)) }.forEach { it.stopped = true }
                }
            }
        }
        waiting.forEach { it.end.complete(end) }
        waiting.clear()
        asking = false
        true
    }

    /** As this app answers when nothing was ever made or chosen here, with nothing that runs. */
    private suspend fun answerAtOnce(request: HostRequest, send: suspend (HostFrame) -> Unit) {
        when (request) {
            is HostRequest.IsRunning, is HostRequest.ScreenCheck, is HostRequest.ScreenAnswer -> send(HostFrame.Value(JsonPrimitive(false)))
            is HostRequest.FactProbe, is HostRequest.BrowserEgress -> return send(HostFrame.Failed(NOT_ALLOWED))
            is HostRequest.ScreenWatch -> Unit
            else -> send(HostFrame.Value(JsonNull))
        }
        send(HostFrame.Done)
    }

    private companion object {
        /** A request of no run belongs to its bot alone. */
        fun runOf(request: HostRequest) = request.runId?.let { "run $it" } ?: "bot ${request.botId}"

        fun HostRequest.stops() = this is HostRequest.Stop || this is HostRequest.Destroy || this is HostRequest.CancelRunWork

        /** The same choice of work as [HostRunner] stops for [stop]. */
        fun HostRequest.endedBy(stop: HostRequest) = when (stop) {
            is HostRequest.CancelRunWork -> this is HostRequest.Execute && botId == stop.botId && runId == stop.targetRunId
            is HostRequest.Stop, is HostRequest.Destroy -> botId == stop.botId && pool != HostPool.PROBE
            else -> false
        }

        /**
         * About work that cannot exist yet, or asked by the server by itself rather than by a bot at work: the
         * facts read before an approval, the browser's route at the start of a run, and a live call's screen.
         */
        fun HostRequest.answeredBeforeChoosing() = when (this) {
            is HostRequest.IsRunning, is HostRequest.Stop, is HostRequest.Destroy, is HostRequest.CancelRunWork -> true
            is HostRequest.FactProbe, is HostRequest.BrowserEgressStatus, is HostRequest.BrowserEgress -> true
            is HostRequest.ScreenCheck, is HostRequest.ScreenSession, is HostRequest.ScreenAnswer, is HostRequest.ScreenWatch -> true
            else -> false
        }
    }
}
