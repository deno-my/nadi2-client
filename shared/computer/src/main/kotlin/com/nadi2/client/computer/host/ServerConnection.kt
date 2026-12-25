package com.nadi2.client.computer.host

import com.nadi2.client.core.Nadi2Config
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.net.http.WebSocketHandshakeException
import java.nio.ByteBuffer
import java.time.Duration
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Why the server does not take this computer any more. */
internal enum class Revoked { SESSION_ENDED, REMOVED }

/** The pauses between tries, and between signs of life. */
internal class ConnectionTimes(val firstRetryMillis: Long = 1_000, val lastRetryMillis: Long = 60_000, val pingMillis: Long = 30_000)

/**
 * This computer's line to the server, which it opens itself: it listens on no port. The server's requests go to
 * [runner], and a lost line stops their work, as nobody could be told how it ended. Nothing is done twice.
 */
internal class ServerConnection(
    config: Nadi2Config,
    private val token: String,
    private val runner: HostAnswers,
    private val times: ConnectionTimes,
    private val connected: (Boolean) -> Unit,
) {
    private val address: URI = URI("${config.baseUrl.trimEnd('/').replaceFirst(Regex("^http", RegexOption.IGNORE_CASE), "ws")}/api/devices/connect")

    /** Stays connected until the server ends the pairing, or this is cancelled. */
    suspend fun run(): Revoked {
        val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofMillis(HANDSHAKE_MILLIS)).build()
        var tries = 0
        while (true) {
            val since = System.nanoTime()
            val line = Line()
            try {
                line.open(client)?.let { return it }
                if (line.isOpen) {
                    connected(true)
                    line.serve()?.let { return it }
                }
            } finally {
                line.abort()
            }
            connected(false)
            if (System.nanoTime() - since >= times.pingMillis * 1_000_000) tries = 0
            // Spread out, so that all computers do not come back at once after the server restarts.
            val most = minOf(times.lastRetryMillis, times.firstRetryMillis shl minOf(tries++, 16))
            delay((times.firstRetryMillis / 2 + Random.nextLong(most + 1)).milliseconds)
        }
    }

    private inner class Line : WebSocket.Listener {
        private val calls = ConcurrentHashMap<String, Job>()

        /** Of its own, so that the answers to what was just stopped still go out when this is turned off. */
        private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val messages = Channel<String>(Channel.UNLIMITED)
        private val ended = CompletableDeferred<Unit>()
        private val writing = Mutex()
        private val heard = AtomicBoolean(true)
        private val partial = StringBuilder()
        private var socket: WebSocket? = null
        val isOpen: Boolean get() = socket != null

        /** Null once the line is open, or when it could not be opened; the reason when the server refused this computer. */
        suspend fun open(client: HttpClient): Revoked? {
            try {
                socket = client.newWebSocketBuilder().header("Authorization", "Bearer $token").connectTimeout(Duration.ofMillis(HANDSHAKE_MILLIS)).buildAsync(address, this).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val answer = (e as? WebSocketHandshakeException ?: e.cause as? WebSocketHandshakeException)?.response
                if (answer?.statusCode() == 401) return revoked(answer.headers().firstValue("x-nadi2-device-revoked").orElse(null))
            }
            return null
        }

        /** Answers what the server asks until the line ends. */
        suspend fun serve(): Revoked? = try {
            work.launch { ping() }
            ended.invokeOnCompletion { messages.close() }
            listen()
        } catch (e: CancellationException) {
            withContext(NonCancellable) { withTimeoutOrNull(FINISH_MILLIS) { calls.values.toList().joinAll() } }
            throw e
        } finally {
            work.cancel()
            withContext(NonCancellable) { calls.values.toList().joinAll() }
            runner.dropCopies()
        }

        private suspend fun listen(): Revoked? {
            for (text in messages) {
                val message = try {
                    hostJson.decodeFromString(ServerMessage.serializer(), text)
                } catch (_: IllegalArgumentException) {
                    continue
                }
                when (message) {
                    is ServerMessage.Revoked -> return revoked(message.reason)
                    is ServerMessage.Cancel -> calls[message.id]?.cancel()
                    is ServerMessage.Request -> if (message.id.length in 1..64 && !calls.containsKey(message.id)) answer(message)
                }
            }
            return null
        }

        private fun answer(message: ServerMessage.Request) {
            val call = work.launch(start = CoroutineStart.LAZY) {
                try {
                    runner.answer(message.request) { send(message.id, it) }
                } catch (_: LineClosed) {
                    // The server fails what was asked over a line that closed.
                } catch (_: TooLarge) {
                    try {
                        send(message.id, HostFrame.Failed("Local computer response is too large"))
                    } catch (_: LineClosed) {
                        // As above.
                    }
                }
            }
            calls[message.id] = call
            call.invokeOnCompletion { calls.remove(message.id) }
            call.start()
        }

        private suspend fun ping() {
            while (true) {
                delay(times.pingMillis.milliseconds)
                // A network that went away silently otherwise looks connected for hours.
                if (!heard.getAndSet(false)) return abort()
                socket?.sendPing(ByteBuffer.allocate(0))
            }
        }

        private suspend fun send(id: String, frame: HostFrame) {
            val text = buildJsonObject {
                put("type", "frame")
                put("id", id)
                put("frame", frame.toJson())
            }.toString()
            if (text.length > MAX_MESSAGE_BYTES || text.length * 3L > MAX_MESSAGE_BYTES && text.toByteArray().size > MAX_MESSAGE_BYTES) throw TooLarge()
            writing.withLock {
                val socket = socket?.takeUnless { it.isOutputClosed || ended.isCompleted } ?: throw LineClosed()
                // Never given up half way: the next message may only start once this one is out.
                withContext(NonCancellable) {
                    try {
                        socket.sendText(text, true).await()
                    } catch (_: Exception) {
                        abort()
                        throw LineClosed()
                    }
                }
            }
        }

        fun abort() {
            socket?.abort()
            ended.complete(Unit)
        }

        override fun onText(socket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
            heard.set(true)
            if (partial.length + data.length > MAX_MESSAGE_BYTES) {
                abort()
                return null
            }
            partial.append(data)
            if (last) {
                messages.trySend(partial.toString())
                partial.setLength(0)
                // One large file must not hold its memory for as long as the line lasts.
                if (partial.capacity() > KEPT_CHARS) partial.trimToSize()
            }
            socket.request(1)
            return null
        }

        override fun onBinary(socket: WebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*>? {
            socket.request(1)
            return null
        }

        override fun onPong(socket: WebSocket, message: ByteBuffer): CompletionStage<*>? {
            heard.set(true)
            socket.request(1)
            return null
        }

        override fun onPing(socket: WebSocket, message: ByteBuffer): CompletionStage<*>? {
            heard.set(true)
            socket.request(1)
            return null
        }

        override fun onClose(socket: WebSocket, code: Int, reason: String): CompletionStage<*>? {
            ended.complete(Unit)
            return null
        }

        override fun onError(socket: WebSocket?, error: Throwable) {
            ended.complete(Unit)
        }
    }

    private class LineClosed : Exception()

    private class TooLarge : Exception()

    private companion object {
        const val HANDSHAKE_MILLIS = 15_000L
        const val FINISH_MILLIS = 1_000L
        const val KEPT_CHARS = 64 * 1024

        fun revoked(reason: String?) = if (reason == "session-ended") Revoked.SESSION_ENDED else Revoked.REMOVED

        fun HostFrame.toJson(): JsonObject = buildJsonObject {
            when (this@toJson) {
                is HostFrame.Value -> put("value", value)
                HostFrame.Done -> put("done", true)
                is HostFrame.Failed -> put("error", message)
                HostFrame.Alive -> put("heartbeat", true)
            }
        }
    }
}
