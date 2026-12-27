package com.nadi2.client.api

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A change that must not happen twice, over a real connection of this computer with the computer apps' own HTTP client. */
class SentOnceTest {
    /** Reads one request, and answers its first line and its body. */
    private fun Socket.request(): String {
        val input = getInputStream().bufferedReader()
        val head = generateSequence { input.readLine()?.ifEmpty { null } }.toList()
        val length = head.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }?.substringAfter(':')?.trim()?.toInt() ?: 0
        val body = CharArray(length).also { var at = 0; while (at < length) at += input.read(it, at, length - at) }
        return head.first().substringBeforeLast(' ') + " " + body.concatToString()
    }

    private fun Socket.answer(body: String) = getOutputStream().run {
        write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\n\r\n$body".encodeToByteArray())
        flush()
    }

    @Test
    fun aConnectionThatDropsDoesNotSendItAgain() {
        val asked = CopyOnWriteArrayList<String>()
        val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    socket.use {
                        // The connection is kept after the first answer, and drops once the change has arrived.
                        asked += it.request()
                        if (asked.size > 1) return@thread
                        it.answer("{}")
                        asked += it.request()
                    }
                }
            }
        }
        val transport = AppApiTransport(Nadi2Config("http://127.0.0.1:${server.localPort}"), { "t" })
        try {
            val body = JsonObject(mapOf("expectedComputerId" to JsonPrimitive("c1")))
            runBlocking {
                assertIs<Nadi2Result.Success<*>>(transport.get("/x", emptyList(), JsonObject.serializer()))
                val answer = transport.send("POST", "/erase", emptyList(), body, JsonObject.serializer(), JsonObject.serializer(), once = true)
                assertIs<Nadi2Error.Network>(assertIs<Nadi2Result.Failure>(answer).error)
                Thread.sleep(300)
            }
            assertEquals(listOf("""POST /api/app/erase {"expectedComputerId":"c1"}"""), asked.drop(1))
        } finally {
            transport.close()
            server.close()
        }
    }
}
