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

/** Every step of a run, in its order. The report has a line for each, also when it did not run. */
internal enum class PilotTask(val title: String, val times: Int = 1) {
    Sizes("Measure sizes"),
    PressByName("Press a button (by name)", 5),
    PressByMouse("Press a button (with the mouse)", 3),
    Fill("Fill a text field", 5),
    Type("Type with the keyboard"),
    Pick("Pick from a menu", 3),
    PickInOneCall("Pick from a menu (one call)", 2),
    Scroll("Scroll to a hidden item and press it"),
    Shortcut("Use a shortcut key", 3),
    StaleClick("A click on an old picture is refused"),
    NoPorts("The helper has no network port open"),
    OnlyTargetRead("With another app in front, only the target is read"),
    OnlyTargetSeen("A screenshot shows only the target under the other window"),
    ClickBehind("A click is refused with another app in front"),
    ScrollBehind("Scrolling is refused with another app in front"),
    TypeBehind("Typing is refused with another app in front"),
    ShortcutBehind("A shortcut is refused with another app in front"),
    PressBehind("A press by name from behind does not reach the other app"),
    SheetByName("Press a button in a sheet (by name)"),
    DialogByName("Press a button in a dialog (by name)"),
    AlertByName("Press a button in an alert (by name)"),
    SheetByMouse("Press a button in a sheet (with the mouse)"),
    DialogByMouse("Press a button in a dialog (with the mouse)"),
    AlertByMouse("Press a button in an alert (with the mouse)"),
    NoPortsAtEnd("The helper still has no network port open at the end"),
}

/** What was tried and how it went. [covered] throws when something else than a test window is in front, which ends the run. */
internal class PilotSteps(private val covered: () -> Unit, private val mouse: () -> List<Double>) {
    private class Step(val name: String, val ok: Boolean, val time: Duration, val mouseMoved: Boolean, val note: String)

    private val steps = mutableListOf<Step>()
    val notes = mutableListOf<String>()

    /** Whether every planned step ran as often as planned and worked. */
    val allOk get() = steps.all { it.ok } && PilotTask.entries.all { task -> steps.count { it.name == task.title } >= task.times }

    /** Tries one thing and measures it. The driver failing or a control missing fails this step only. Returns whether it worked. */
    suspend fun step(task: PilotTask, block: suspend () -> Boolean): Boolean {
        covered()
        val before = mouse()
        val start = TimeSource.Monotonic.markNow()
        var problem = "it did not have the expected effect"
        try {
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
            steps += Step(task.title, ok, time, mouse() != before, problem)
            return ok
        } catch (e: IllegalStateException) {
            // The run ends here, and the report must not say that this step did not run.
            steps += Step(task.title, ok = false, start.elapsedNow(), mouseMoved = false, "the run ended during it: ${e.message}")
            throw e
        }
    }

    /** Preparing for steps and cleaning up after them. It shows up only when it fails. */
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
        steps += Step(name, ok = false, start.elapsedNow(), mouseMoved = false, problem)
        covered()
    }

    fun report() = buildString {
        appendLine("| Task | Success | Median time | Slowest | Mouse moved |")
        appendLine("| --- | --- | --- | --- | --- |")
        val byName = steps.groupBy { it.name }
        val planned = PilotTask.entries.associate { it.title to it.times }
        for (name in planned.keys + byName.keys) {
            val all = byName[name].orEmpty()
            val missing = (planned[name] ?: 0) - all.size
            if (all.isEmpty()) {
                appendLine("| $name | NOT RUN | | | |")
                continue
            }
            val times = all.map { it.time.inWholeMilliseconds }.sorted()
            val success = "${all.count { it.ok }}/${all.size}" + if (missing > 0) ", $missing NOT RUN" else ""
            appendLine("| $name | $success | ${times[times.size / 2]} ms | ${times.last()} ms | ${if (all.any { it.mouseMoved }) "yes" else "no"} |")
        }
        appendLine()
        notes.forEach { appendLine("- $it") }
        steps.filter { !it.ok }.forEach { appendLine("- FAILED ${it.name}: ${it.note}") }
    }
}
