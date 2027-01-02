package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiException
import com.nadi2.client.api.SseItem
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/**
 * The boards of one shown page, read and changed as the person who sees it. From the page's first
 * request on, the server says when they may have changed, and the page then reads them again. That
 * stream is open only while the page is [visible]: the server ticks as it opens, which catches up.
 * Main thread only.
 */
class PageRecords(
    /** Ends with the page, and its readings and the stream with it. */
    private val scope: CoroutineScope,
    private val read: suspend (source: String, cursor: String?) -> Nadi2Result<JsonObject>,
    /** Null where a page is only shown, as in a chat's preview. */
    private val change: (suspend (source: String, change: JsonObject) -> Nadi2Result<JsonObject>)? = null,
    private val follow: (() -> Flow<SseItem<RecordsTick>>)? = null,
    /** Where a change runs, which is finished also when the page closes meanwhile. */
    private val changes: CoroutineScope = scope,
    private val say: (JsonObject) -> Unit,
) {
    private var stream: Job? = null

    /** The document that shows asked for a board. */
    private var followed = false

    /** A document asked for a board, also when it went since. */
    var asked: Boolean = false
        private set

    /** How many requests wait for the server. */
    var waiting: Int = 0
        private set

    var visible: Boolean = true
        set(value) {
            field = value
            listen()
        }

    /** The page's request. Only one that is [allowed] changes anything. */
    fun asked(request: PageMessage.Records, allowed: Boolean) {
        asked = true
        followed = true
        listen()
        val change = change
        when (val ask = request.ask) {
            is RecordsAsk.Read -> answer(scope, request.id) { read(request.source, ask.cursor) }
            is RecordsAsk.Change ->
                if (allowed && change != null) answer(changes, request.id) { change(request.source, ask.change) } else say(PageAnswers.recordsFailed(request.id))
        }
    }

    /** The document went. Another that asks is followed again. */
    fun stop() {
        followed = false
        listen()
    }

    private fun answer(on: CoroutineScope, id: String, work: suspend () -> Nadi2Result<JsonObject>) {
        waiting++
        on.launch {
            val result = try {
                work()
            } finally {
                waiting--
            }
            if (scope.isActive) say(
                when (result) {
                    is Nadi2Result.Success -> PageAnswers.records(id, result.value)
                    is Nadi2Result.Failure -> PageAnswers.recordsFailed(id, result.error)
                },
            )
        }
    }

    private fun listen() {
        val follow = follow ?: return
        if (!followed || !visible) {
            stream?.cancel()
            stream = null
        } else if (stream == null) {
            stream = scope.launch { hear(follow) }
        }
    }

    /** Hears the server until it refuses. A dropped connection is opened again, later each time it does not open. */
    private suspend fun hear(follow: () -> Flow<SseItem<RecordsTick>>) {
        var failures = 0
        while (true) {
            var opened = false
            try {
                follow().collect { item ->
                    when (item) {
                        SseItem.Open -> opened = true
                        is SseItem.Event -> if (item.value.type == "tick") say(PageAnswers.recordsChanged)
                    }
                }
            } catch (e: AppApiException) {
                if (!e.error.passes) return
            }
            if (opened) {
                failures = 0
                // A server that starts again ends every stream at once. Not all come back together.
                delay(Random.nextLong(SPREAD_MS))
            } else {
                val most = minOf(FIRST_WAIT_MS shl failures.coerceAtMost(5), LAST_WAIT_MS)
                failures++
                delay(most - Random.nextLong(most / 2))
            }
        }
    }

    /** Asking again can help. Any other status is the server's answer. */
    private val Nadi2Error.passes: Boolean
        get() = when (this) {
            is Nadi2Error.Network, is Nadi2Error.Unexpected -> true
            is Nadi2Error.Unauthorized -> false
            is Nadi2Error.Http -> status >= 500 || status == 429 || status == 408
        }

    private companion object {
        const val SPREAD_MS = 15_000L
        const val FIRST_WAIT_MS = 1_000L
        const val LAST_WAIT_MS = 30_000L
    }
}
