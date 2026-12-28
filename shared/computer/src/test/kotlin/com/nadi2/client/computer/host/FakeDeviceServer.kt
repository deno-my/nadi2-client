package com.nadi2.client.computer.host

import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The server's side of a computer's line, on a port of this computer that only the test knows. */
internal class FakeDeviceServer : AutoCloseable {
    private val listening = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    val address = "http://127.0.0.1:${listening.localPort}"

    /** The tokens that opened a line, in order. */
    val lines = CopyOnWriteArrayList<String>()
    val deleted = CopyOnWriteArrayList<String>()
    val frames = CopyOnWriteArrayList<JsonObject>()

    /** Tokens the server refuses, with the reason it gives. */
    val refused = mutableMapOf<String, String?>()

    /** Whether it answers a sign of life. */
    var answersPings = true

    @Volatile
    private var open: Socket? = null
    val isOpen: Boolean get() = open != null

    init {
        thread(isDaemon = true) { while (!listening.isClosed) runCatching { listening.accept().let { thread(isDaemon = true) { runCatching { serve(it) } } } } }
    }

    fun ask(id: String, request: String) = send("""{"type":"request","id":"$id","request":$request}""")

    fun send(text: String) = write(checkNotNull(open) { "no line is open" }, TEXT, text.toByteArray())

    fun drop() {
        open?.close()
    }

    /** What was answered to a request so far. */
    fun answers(id: String): List<JsonObject> = frames.filter { it.getValue("id").jsonPrimitive.content == id }.map { it.getValue("frame").jsonObject }

    fun ended(id: String): Boolean = answers(id).lastOrNull()?.let { "done" in it || "error" in it } == true

    fun error(id: String): String? = answers(id).lastOrNull()?.get("error")?.jsonPrimitive?.content

    override fun close() {
        listening.close()
        drop()
    }

    private fun serve(socket: Socket) = socket.use {
        val input = DataInputStream(socket.getInputStream().buffered())
        val lines = generateSequence { input.line() }.takeWhile { it.isNotEmpty() }.toList()
        fun header(name: String) = lines.firstOrNull { it.startsWith("$name:", ignoreCase = true) }?.substringAfter(':')?.trim().orEmpty()
        val token = header("Authorization").removePrefix("Bearer ")
        val output = socket.getOutputStream()
        // As the real server does, which takes no switch to HTTP/2 there.
        if (header("Upgrade").equals("h2c", ignoreCase = true)) return@use output.head("404 Not Found", "Content-Length: 0")
        if (lines.first() == "DELETE /api/devices/self HTTP/1.1") {
            deleted += token
            return@use output.head("204 No Content")
        }
        check(lines.first() == "GET /api/devices/connect HTTP/1.1") { lines.first() }
        if (token in refused) {
            val why = refused[token]?.let { arrayOf("x-nadi2-device-revoked: $it") } ?: emptyArray()
            return@use output.head("401 Unauthorized", *why, "Content-Length: 0")
        }
        val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((header("Sec-WebSocket-Key") + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()))
        output.head("101 Switching Protocols", "Upgrade: websocket", "Connection: Upgrade", "Sec-WebSocket-Accept: $accept")
        open = socket
        this.lines += token
        try {
            read(socket, input)
        } finally {
            if (open === socket) open = null
        }
    }

    private fun read(socket: Socket, input: DataInputStream) {
        val whole = java.io.ByteArrayOutputStream()
        while (true) {
            val first = input.readUnsignedByte()
            val second = input.readUnsignedByte()
            val length = when (val short = second and 0x7f) {
                126 -> input.readUnsignedShort()
                127 -> input.readLong().toInt()
                else -> short
            }
            val mask = ByteArray(4).also(input::readFully)
            val data = ByteArray(length).also(input::readFully)
            for (i in data.indices) data[i] = (data[i].toInt() xor mask[i % 4].toInt()).toByte()
            when (first and 0x0f) {
                0, TEXT -> {
                    whole.write(data)
                    if (first and 0x80 != 0) {
                        frames += json(whole.toString(Charsets.UTF_8)).jsonObject
                        whole.reset()
                    }
                }
                CLOSE -> return
                PING -> if (answersPings) write(socket, PONG, data)
            }
        }
    }

    private fun write(socket: Socket, kind: Int, data: ByteArray) = synchronized(this) {
        val output = socket.getOutputStream()
        output.write(0x80 or kind)
        when {
            data.size < 126 -> output.write(data.size)
            data.size < 65536 -> output.write(byteArrayOf(126, (data.size shr 8).toByte(), data.size.toByte()))
            else -> output.write(byteArrayOf(127) + java.nio.ByteBuffer.allocate(8).putLong(data.size.toLong()).array())
        }
        output.write(data)
        output.flush()
    }

    private fun DataInputStream.line(): String = buildString {
        while (true) {
            val next = read()
            if (next < 0 || next == '\n'.code) break
            if (next != '\r'.code) append(next.toChar())
        }
    }

    private fun OutputStream.head(status: String, vararg headers: String) {
        write((listOf("HTTP/1.1 $status") + headers).joinToString("\r\n", postfix = "\r\n\r\n").toByteArray())
        flush()
    }

    private companion object {
        const val TEXT = 1
        const val CLOSE = 8
        const val PING = 9
        const val PONG = 10
    }
}
