package com.nadi2.client.data.calls

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** One connection as the system gives it. Its calls block. */
interface TestPipe {
    /** How many bytes came into [buffer]; -1 at the end. */
    fun read(buffer: ByteArray): Int

    fun write(bytes: ByteArray)

    fun close()
}

/** A free port of this device, and nothing beyond it. */
interface TestPort {
    val number: Int

    /** Null once the port is closed. */
    fun accept(): TestPipe?

    fun close()
}

/** What a request said. Header names are in lower case. */
class FakeRequest(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: String)

class FakeAnswer(val status: Int, val body: String = "{}", val headers: Map<String, String> = emptyMap())

/** The server's side of one WebSocket. */
class FakeLine(val request: FakeRequest, private val pipe: TestPipe, private val rest: () -> Int) {
    /** What the app sent, in order; closed when its connection is. */
    val got = Channel<String>(Channel.UNLIMITED)

    /** The code the app closed the connection with; null when it was cut. */
    var closedWith: Int? = null
        private set

    fun say(text: String) = frame(TEXT, text.encodeToByteArray())

    /** The connection is gone, with no word of it. */
    fun cut() = pipe.close()

    private fun frame(kind: Int, bytes: ByteArray) {
        val head = when {
            bytes.size < 126 -> byteArrayOf((0x80 or kind).toByte(), bytes.size.toByte())
            else -> byteArrayOf((0x80 or kind).toByte(), 126, (bytes.size shr 8).toByte(), bytes.size.toByte())
        }
        runCatching { pipe.write(head + bytes) }
    }

    internal fun readAll() {
        try {
            while (true) {
                val kind = rest() and 0x0f
                var length = rest() and 0x7f
                if (length == 126) length = (rest() shl 8) or rest() else if (length == 127) length = (0 until 8).fold(0) { sum, _ -> (sum shl 8) or rest() }
                val mask = IntArray(4) { rest() }
                val bytes = ByteArray(length) { i -> (rest() xor mask[i % 4]).toByte() }
                when (kind) {
                    TEXT -> got.trySend(bytes.decodeToString())
                    CLOSE -> {
                        closedWith = if (length < 2) 1005 else (bytes[0].toInt() and 0xff shl 8) or (bytes[1].toInt() and 0xff)
                        frame(CLOSE, bytes)
                        break
                    }
                    PING -> frame(PONG, bytes)
                }
            }
        } catch (_: Exception) {
            // The connection was cut.
        } finally {
            got.close()
            pipe.close()
        }
    }

    private companion object {
        const val TEXT = 1
        const val CLOSE = 8
        const val PING = 9
        const val PONG = 10
    }
}

/** A server on this device alone, which keeps what it was asked. [answer] answers a request; null takes it as a WebSocket. */
class FakeCallServer(private val port: TestPort, threads: CoroutineDispatcher, private val answer: (FakeRequest) -> FakeAnswer?) {
    private val scope = CoroutineScope(threads + SupervisorJob())
    val address = "http://127.0.0.1:${port.number}"
    val asked = Channel<FakeRequest>(Channel.UNLIMITED)
    val lines = Channel<FakeLine>(Channel.UNLIMITED)

    init {
        scope.launch {
            while (true) {
                val pipe = port.accept() ?: break
                scope.launch { serve(pipe) }
            }
        }
    }

    fun stop() {
        port.close()
        scope.cancel()
    }

    private fun serve(pipe: TestPipe) {
        val buffer = ByteArray(16_384)
        var at = 0
        var end = 0
        val next = {
            if (at == end) {
                end = pipe.read(buffer)
                at = 0
                check(end > 0) { "The connection is closed." }
            }
            buffer[at++].toInt() and 0xff
        }
        try {
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) head.append(next().toChar())
            val rows = head.trim().split("\r\n")
            val (method, target) = rows.first().split(' ')
            val headers = rows.drop(1).associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
            val body = ByteArray(headers["content-length"]?.toInt() ?: 0) { next().toByte() }.decodeToString()
            val query = target.substringAfter('?', "").split('&').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            val request = FakeRequest(method, target.substringBefore('?'), query, headers, body)
            asked.trySend(request)
            val said = answer(request)
            if (said == null) {
                pipe.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + accepted(headers.getValue("sec-websocket-key")) + "\r\n\r\n").encodeToByteArray())
                val line = FakeLine(request, pipe, next)
                lines.trySend(line)
                line.readAll()
            } else {
                val bytes = said.body.encodeToByteArray()
                val more = said.headers.entries.joinToString("") { (name, value) -> "$name: $value\r\n" }
                pipe.write("HTTP/1.1 ${said.status} Answer\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\n${more}Connection: close\r\n\r\n".encodeToByteArray() + bytes)
            }
        } catch (_: Exception) {
            // The app went away in the middle of it.
        } finally {
            pipe.close()
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun accepted(key: String): String = Base64.encode(sha1((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encodeToByteArray()))
}

/** SHA-1 (FIPS 180-4), which the WebSocket handshake asks for. */
internal fun sha1(message: ByteArray): ByteArray {
    val padded = message + 0x80.toByte() + ByteArray((119 - message.size % 64) % 64) + ByteArray(8) { i -> (message.size.toLong() * 8 ushr (56 - 8 * i)).toByte() }
    val hash = intArrayOf(0x67452301, 0xEFCDAB89.toInt(), 0x98BADCFE.toInt(), 0x10325476, 0xC3D2E1F0.toInt())
    val w = IntArray(80)
    for (block in padded.indices step 64) {
        for (i in 0 until 16) w[i] = (0 until 4).fold(0) { sum, b -> (sum shl 8) or (padded[block + i * 4 + b].toInt() and 0xff) }
        for (i in 16 until 80) w[i] = (w[i - 3] xor w[i - 8] xor w[i - 14] xor w[i - 16]).rotateLeft(1)
        var (a, b, c, d, e) = hash
        for (i in 0 until 80) {
            val mixed = when (i / 20) {
                0 -> ((b and c) or (b.inv() and d)) + 0x5A827999
                1 -> (b xor c xor d) + 0x6ED9EBA1
                2 -> ((b and c) or (b and d) or (c and d)) + 0x8F1BBCDC.toInt()
                else -> (b xor c xor d) + 0xCA62C1D6.toInt()
            }
            val next = a.rotateLeft(5) + mixed + e + w[i]
            e = d
            d = c
            c = b.rotateLeft(30)
            b = a
            a = next
        }
        for ((i, value) in listOf(a, b, c, d, e).withIndex()) hash[i] += value
    }
    return ByteArray(20) { i -> (hash[i / 4] ushr (24 - 8 * (i % 4))).toByte() }
}
