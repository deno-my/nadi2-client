package com.nadi2.client.api

import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One open connection that carries text both ways. */
interface LiveSocket {
    /** Sends [text], in the order of the calls. False when the connection is gone. */
    suspend fun send(text: String): Boolean

    /** The next text; null once the connection is gone, however that came about. */
    suspend fun receive(): String?

    /** Closes the connection with [code], also from work that was cancelled. */
    suspend fun close(code: Int)
}

/** What came of opening a [LiveSocket]. None of it says anything of the ticket it was opened with. */
sealed interface SocketAnswer {
    class Open(val socket: LiveSocket) : SocketAnswer

    /** The server did not take the ticket. */
    data object Refused : SocketAnswer

    /** The server answered, and opened nothing: it has no line to give. [status] is null where the system keeps it to itself, as an iPhone does. */
    data class Declined(val status: Int?) : SocketAnswer

    /** No connection came about. */
    data object Unreached : SocketAnswer
}

internal class KtorLiveSocket(private val session: DefaultClientWebSocketSession) : LiveSocket {
    override suspend fun send(text: String): Boolean = whileOpen { session.outgoing.send(Frame.Text(text)) } != null

    override suspend fun receive(): String? = whileOpen {
        var text: String? = null
        while (text == null) text = (session.incoming.receive() as? Frame.Text)?.readText()
        text
    }

    override suspend fun close(code: Int) = withContext(NonCancellable) {
        withTimeoutOrNull(CLOSE_WAIT_MILLIS) {
            whileOpen { session.close(CloseReason(code.toShort(), "")) }
            // What was sent before is still on its way. The other side answers once it has it all.
            while (session.incoming.receiveCatching().isSuccess) Unit
        }
        session.cancel()
    }

    /** A connection that ended says so with a cancellation of its own, which must not look like one of the caller. */
    private suspend fun <T : Any> whileOpen(use: suspend () -> T): T? = try {
        use()
    } catch (_: CancellationException) {
        currentCoroutineContext().ensureActive()
        null
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val CLOSE_WAIT_MILLIS = 1_000L
    }
}
