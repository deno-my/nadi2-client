package com.nadi2.client.api

import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.NotificationsSubscribeEvent
import com.nadi2.client.api.app.ThreadsSubscribeEvent
import com.nadi2.client.core.Nadi2Error
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/** What a live connection reports to the screen that collects it. */
sealed interface LiveUpdate<out T> {
    /**
     * The server accepted the connection. After a reconnect, events sent while the app was away
     * were missed: read once with the plain routes to catch up, as the App API docs advise.
     */
    data object Connected : LiveUpdate<Nothing>

    data class Event<out T>(val value: T) : LiveUpdate<T>

    /** The connection dropped; the next try starts after [delayMillis]. */
    data class Reconnecting(val attempt: Int, val delayMillis: Long, val error: Nadi2Error) : LiveUpdate<Nothing>

    /** The server refused the session. Nothing more is tried; the flow ends after this. */
    data class Stopped(val error: Nadi2Error) : LiveUpdate<Nothing>
}

/**
 * Exponential backoff with jitter: [initialMillis] after the first failure, doubling up to
 * [maxMillis], each wait moved up or down by up to [jitter] of itself so clients do not retry in step.
 */
data class Backoff(
    val initialMillis: Long = 1_000,
    val maxMillis: Long = 30_000,
    val factor: Double = 2.0,
    val jitter: Double = 0.2,
) {
    /** The wait before try number [attempt] + 1, where [attempt] counts failures in a row from 1. */
    fun delayFor(attempt: Int, random: Random = Random.Default): Long {
        val base = min(maxMillis.toDouble(), initialMillis * factor.pow(max(0, attempt - 1)))
        val spread = base * jitter * (random.nextDouble() * 2 - 1)
        return max(0L, (base + spread).toLong())
    }
}

/**
 * Keeps a live connection open: runs [connect], and when the connection fails or ends, waits by
 * [backoff] and connects again. The wait resets once a connection is accepted. A refused session
 * (401 or 403) stops with [LiveUpdate.Stopped] instead of retrying. Cancel the collector to stop.
 *
 * A signal on [wake] during a wait ends it, so the next try starts at once, as when the person
 * presses Try now.
 */
fun <T> reconnecting(
    backoff: Backoff = Backoff(),
    random: Random = Random.Default,
    wake: Flow<Unit>? = null,
    connect: () -> Flow<SseItem<T>>,
): Flow<LiveUpdate<T>> = flow {
    var failures = 0
    while (true) {
        var error: Nadi2Error? = null
        connect()
            .catch { e ->
                if (e is CancellationException) throw e
                error = (e as? AppApiException)?.error ?: Nadi2Error.Network(e.message ?: "Network error")
            }
            .collect { item ->
                when (item) {
                    SseItem.Open -> {
                        failures = 0
                        emit(LiveUpdate.Connected)
                    }
                    is SseItem.Event -> emit(LiveUpdate.Event(item.value))
                }
            }
        val cause = error
        if (cause is Nadi2Error.Unauthorized) {
            emit(LiveUpdate.Stopped(cause))
            return@flow
        }
        failures++
        val wait = backoff.delayFor(failures, random)
        emit(LiveUpdate.Reconnecting(failures, wait, cause ?: Nadi2Error.Network("The server closed the live connection.")))
        if (wake == null) delay(wait) else withTimeoutOrNull(wait) { wake.first() }
    }
}

private const val HEARTBEAT = "heartbeat"

/**
 * Live events of one chat, named by [botId] or [groupId]. Starts after [cursor] (the `cursor` of
 * `GET /thread/head`, or -1 for everything) and resumes after the last event seen when it
 * reconnects. Heartbeats are dropped. A signal on [wake] ends a wait between tries.
 */
fun Nadi2AppApi.threadUpdates(
    cursor: Long,
    botId: String? = null,
    groupId: String? = null,
    backoff: Backoff = Backoff(),
    wake: Flow<Unit>? = null,
): Flow<LiveUpdate<ThreadsSubscribeEvent>> = flow {
    var last = cursor
    emitAll(
        reconnecting(backoff, wake = wake) { threadsSubscribe(last, botId, groupId) }
            .filterNot { it is LiveUpdate.Event && it.value.type == HEARTBEAT }
            .onEach { if (it is LiveUpdate.Event) last = max(last, it.value.seq) },
    )
}

/** Alerts and change signals for the signed-in account, kept open. Heartbeats are dropped. A signal on [wake] ends a wait between tries. */
fun Nadi2AppApi.notificationUpdates(backoff: Backoff = Backoff(), wake: Flow<Unit>? = null): Flow<LiveUpdate<NotificationsSubscribeEvent>> =
    reconnecting(backoff, wake = wake) { notificationsSubscribe() }
        .filterNot { it is LiveUpdate.Event && it.value.type == HEARTBEAT }
