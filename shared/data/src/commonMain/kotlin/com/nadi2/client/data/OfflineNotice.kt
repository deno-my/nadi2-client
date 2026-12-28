package com.nadi2.client.data

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * When the app says that the server is out of reach, the same for the chat list and an open chat:
 *
 * - at once when a request failed for lack of network;
 * - after [GRACE_MILLIS] when the live connection dropped and is not back. One still being opened
 *   for the first time is connecting, which is not worth a word;
 * - after a stay in the background nothing new for as long, since the system closes the
 *   connections of an app nobody sees and they come back by themselves.
 *
 * Call it from one thread, as the stores do.
 *
 * @param tell Called when what to say changes: whether a request failed, and whether the live
 * connection is down. Both false once the server is reached.
 */
internal class OfflineNotice(private val scope: CoroutineScope, private val tell: (failed: Boolean, dropped: Boolean) -> Unit) {
    /** A request got no answer and none has since. True from the failure on, also before it is told. */
    var failed = false
        private set
    private var dropped = false

    /** The server is not reached right now, told or not. */
    val down: Boolean get() = failed || dropped

    private var told = false
    private var away = false
    private var returning = false
    private var waiting: Job? = null

    fun requestFailed() {
        failed = true
        if (!away && !returning) say()
    }

    fun requestAnswered() {
        failed = false
        settle()
    }

    fun connectionDropped() {
        if (dropped) return
        dropped = true
        if (told) say() else if (!away && waiting == null) startWaiting()
    }

    /** The live connection is open. A request that failed stays so until one is answered. */
    fun connected() {
        dropped = false
        settle()
    }

    /** The app went to the background. */
    fun left() {
        away = true
        waiting?.cancel()
        waiting = null
        returning = false
    }

    /** The app is back in sight. */
    fun returned() {
        if (!away) return
        away = false
        returning = true
        startWaiting()
    }

    private fun startWaiting() {
        waiting?.cancel()
        waiting = scope.launch {
            delay(GRACE_MILLIS)
            waiting = null
            returning = false
            if (down) say()
        }
    }

    private fun say() {
        told = true
        tell(failed, dropped)
    }

    private fun settle() {
        if (!down) {
            told = false
            if (!returning) {
                waiting?.cancel()
                waiting = null
            }
            tell(false, false)
        } else if (told) {
            tell(failed, dropped)
        }
    }

    companion object {
        /** How long a dropped connection may take to come back before the app says so. */
        const val GRACE_MILLIS = 4_000L
    }
}

/** How long a page of a chat or the chat list may take. The system waits a minute on a network that answers nothing. */
internal const val ANSWER_MILLIS = 20_000L

/** [request], which counts as not reached when it takes longer than [ANSWER_MILLIS]. */
internal suspend fun <T> answered(request: suspend () -> Nadi2Result<T>): Nadi2Result<T> =
    withTimeoutOrNull(ANSWER_MILLIS) { request() } ?: Nadi2Result.Failure(Nadi2Error.Network("No answer in time."))
