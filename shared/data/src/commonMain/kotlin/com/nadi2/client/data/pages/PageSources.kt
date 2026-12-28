package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiException
import com.nadi2.client.api.SseItem
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Which of a source's ticks to act on: none while it is read, hidden or refused, and fewer after each failure. */
internal class SourcePace(private val clock: TimeSource) {
    private var failures = 0
    private var stopped = false
    private var reading = 0
    private var last: TimeMark? = null
    private var sequence = 0

    /** A reading starts. One the page asked for tries a refused source again. The answer is its number, for [end]. */
    fun begin(asked: Boolean): Int {
        if (asked) stopped = false
        reading++
        last = clock.markNow()
        return ++sequence
    }

    /** The reading [number] ended. One overtaken by a later one says nothing about the source. Answers whether it was the latest. */
    fun end(number: Int, problem: SourceProblem?): Boolean {
        reading--
        if (number != sequence) return false
        failures = if (problem == null) 0 else failures + 1
        stopped = problem?.final == true
        return true
    }

    fun acts(every: Duration, visible: Boolean): Boolean {
        if (!visible || stopped || reading > 0) return false
        val gap = minOf(every * (1 shl failures.coerceAtMost(16)), maxOf(every, 1.hours))
        // Ticks come about one interval apart; one a little early still counts.
        return last?.let { it.elapsedNow() >= gap * 0.9 } ?: true
    }
}

/**
 * The live sources of one shown page. The page names a source and gets its reading; after that the
 * server says when to read it again, and each new reading goes to the page. All of it runs in
 * [scope], which ends with the page.
 */
class PageSources(
    private val scope: CoroutineScope,
    private val read: suspend (id: String) -> Nadi2Result<SourceValue>,
    private val follow: (id: String) -> Flow<SseItem<SourceTick>>,
    /** Whether the page can be seen. */
    private val visible: () -> Boolean,
    private val clock: TimeSource = TimeSource.Monotonic,
    private val push: (id: String, SourceReading) -> Unit,
) {
    private val paces = HashMap<String, SourcePace>()
    private val follows = HashMap<String, Job>()

    /** The page asks for [id]. A page has few sources, so one that keeps naming new ones gets nothing more. */
    fun asked(id: String) {
        if (id !in paces && paces.size >= MAX_SOURCES) return push(id, SourceReading.Problem(SourceProblem.FAILED))
        scope.launch {
            // One that is refused says so again each time the page asks.
            push(id, reading(id, asked = true).first)
            if (follows[id]?.isActive != true) follows[id] = scope.launch {
                hear(id) {
                    val (reading, latest) = reading(id, asked = false)
                    if (latest) push(id, reading)
                }
            }
        }
    }

    /** A reading, and whether none was asked for since. */
    private suspend fun reading(id: String, asked: Boolean): Pair<SourceReading, Boolean> {
        val pace = paces.getOrPut(id) { SourcePace(clock) }
        val number = pace.begin(asked)
        val reading = when (val result = read(id)) {
            is Nadi2Result.Success -> SourceReading.Value(result.value.value, result.value.asOf)
            is Nadi2Result.Failure -> SourceReading.Problem(SourceProblem.of((result.error as? Nadi2Error.Http)?.code))
        }
        return reading to pace.end(number, (reading as? SourceReading.Problem)?.why)
    }

    /** Hears the server's ticks for [id] until it refuses. A dropped connection is opened again, later each time. */
    private suspend fun hear(id: String, onTick: suspend () -> Unit) {
        var pause = 1.seconds
        while (true) {
            try {
                follow(id).collect { item ->
                    if (item is SseItem.Open) pause = 1.seconds
                    val tick = (item as? SseItem.Event)?.value?.takeIf { it.type == "tick" } ?: return@collect
                    val every = (tick.everySeconds ?: 60).coerceAtLeast(MIN_SECONDS).seconds
                    if (paces.getValue(id).acts(every, visible())) onTick()
                }
            } catch (e: AppApiException) {
                if (e.error !is Nadi2Error.Network) return
            }
            delay(pause)
            pause = minOf(pause * 2, 30.seconds)
        }
    }

    private companion object {
        /** A page declares at most eight. */
        const val MAX_SOURCES = 8
        const val MIN_SECONDS = 15
    }
}
