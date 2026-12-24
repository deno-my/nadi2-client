package com.nadi2.client.computer.pilot

import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.UiControl
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.delay

/** One step did not work out. The run goes on. */
internal class StepFailed(message: String) : Exception(message)

/** The last controls read, and what it took to get them. */
internal class Reading(val controls: List<UiControl>, val asWanted: Boolean, val reads: Int, val failedReads: Int, val time: Duration) {
    override fun toString() = "$reads ${if (reads == 1) "read" else "reads"} in ${time.inWholeMilliseconds} ms" +
        if (failedReads > 0) ", $failedReads of them failed" else ""
}

/**
 * Reads the controls again until they are as [wanted], and starts no new reading after [limit]. A
 * reading that the driver could not do counts as one that was not as wanted.
 */
internal suspend fun readUntil(
    limit: Duration,
    pause: Duration = 50.milliseconds,
    clock: TimeSource = TimeSource.Monotonic,
    read: suspend () -> List<UiControl>,
    wanted: (List<UiControl>) -> Boolean,
): Reading {
    val start = clock.markNow()
    var last = emptyList<UiControl>()
    var reads = 0
    var failed = 0
    while (true) {
        reads++
        val found = try {
            read()
        } catch (_: ComputerUseException.Failed) {
            failed++
            null
        }
        if (found != null) last = found
        val asWanted = found != null && wanted(found)
        if (asWanted || start.elapsedNow() + pause >= limit) return Reading(last, asWanted, reads, failed, start.elapsedNow())
        delay(pause)
    }
}

/** What was tried and how it went. [covered] throws when something else than a test window is in front, which ends the run. */
internal class PilotSteps(private val covered: () -> Unit, private val mouse: () -> List<Double>) {
    private class Step(val name: String, val ok: Boolean, val time: Duration, val mouseMoved: Boolean, val note: String)

    private val steps = mutableListOf<Step>()
    val notes = mutableListOf<String>()
    val allOk get() = steps.all { it.ok }

    /** Tries one thing and measures it. The driver failing or a control missing fails this step only. */
    suspend fun step(name: String, block: suspend () -> Boolean) {
        covered()
        val before = mouse()
        val start = TimeSource.Monotonic.markNow()
        var problem = "it did not have the expected effect"
        val ok = try {
            block()
        } catch (e: ComputerUseException) {
            problem = e.message.orEmpty()
            false
        } catch (e: StepFailed) {
            problem = e.message.orEmpty()
            false
        }
        val time = start.elapsedNow()
        covered()
        steps += Step(name, ok, time, mouse() != before, problem)
    }

    /** Measurements around the steps. They show up as a step only when they fail. */
    suspend fun part(name: String, block: suspend () -> Unit) {
        val start = TimeSource.Monotonic.markNow()
        val problem = try {
            block()
            return
        } catch (e: ComputerUseException) {
            e.message.orEmpty()
        } catch (e: StepFailed) {
            e.message.orEmpty()
        }
        covered()
        steps += Step(name, ok = false, start.elapsedNow(), mouseMoved = false, problem)
    }

    fun report() = buildString {
        appendLine("| Task | Success | Median time | Slowest | Mouse moved |")
        appendLine("| --- | --- | --- | --- | --- |")
        for ((name, all) in steps.groupBy { it.name }) {
            val times = all.map { it.time.inWholeMilliseconds }.sorted()
            appendLine("| $name | ${all.count { it.ok }}/${all.size} | ${times[times.size / 2]} ms | ${times.last()} ms | ${if (all.any { it.mouseMoved }) "yes" else "no"} |")
        }
        appendLine()
        notes.forEach { appendLine("- $it") }
        steps.filter { !it.ok }.forEach { appendLine("- FAILED ${it.name}: ${it.note}") }
    }
}
