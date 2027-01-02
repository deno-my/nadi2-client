package com.nadi2.client.api

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class RequestThreadsTest {
    private fun threads() = Thread.getAllStackTraces().keys.count { it.name.startsWith("OkHttp Dispatcher") || it.name == "http request" }

    /** The app makes an engine for nearly each call: threads of their own added up to hundreds. */
    @Test
    fun enginesShareTheThreadsTheirRequestsRunOn() {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange -> exchange.sendResponseHeaders(200, 2); exchange.responseBody.use { it.write("ok".encodeToByteArray()) } }
        server.start()
        try {
            val before = threads()
            runBlocking {
                repeat(40) { assertEquals("ok", HttpClient(defaultHttpClientEngine()).get("http://127.0.0.1:${server.address.port}/").bodyAsText()) }
            }
            val made = threads() - before
            assertTrue(made <= 5, "$made threads stayed after 40 requests, one after another")
        } finally {
            server.stop(0)
        }
    }
}
