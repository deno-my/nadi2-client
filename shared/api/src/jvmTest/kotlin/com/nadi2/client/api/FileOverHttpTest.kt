package com.nadi2.client.api

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

/** A file over a real connection of this computer, with the computer apps' own HTTP client and the server's own headers. */
class FileOverHttpTest {
    @Test
    fun aBinaryFileOfNoChatArrivesWhole() {
        val file = Random(7).nextBytes(700_000)
        var asked: Pair<String?, String?>? = null
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/api/app/files/art_1") { exchange ->
            asked = exchange.requestURI.query to exchange.requestHeaders.getFirst(AppApiTransport.SPACE_HEADER)
            for ((name, value) in listOf("Content-Type" to "image/png", "Cache-Control" to "private, no-cache", "ETag" to "\"1\"", "Content-Disposition" to "attachment")) exchange.responseHeaders.add(name, value)
            exchange.sendResponseHeaders(200, file.size.toLong())
            exchange.responseBody.use { it.write(file) }
        }
        server.start()
        val transport = AppApiTransport(Nadi2Config("http://127.0.0.1:${server.address.port}"), { "t" }, { "home" })
        try {
            val read = ByteArrayOutputStream()
            val answer = runBlocking { transport.downloadFile("art_1", null, null) { bytes, count -> read.write(bytes, 0, count) } }
            assertEquals(Nadi2Result.Success("image/png"), answer)
            assertContentEquals(file, read.toByteArray())
            assertEquals(null to "home", asked)
        } finally {
            transport.close()
            server.stop(0)
        }
    }
}
