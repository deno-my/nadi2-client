package com.nadi2.client.api

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppApiFilesTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun TestScope.transport(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) = AppApiTransport(
        config = Nadi2Config("https://example.test"),
        token = { "session-token" },
        clientBuild = "ios/0.1.0+20261209120000",
        engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler(handler)
        },
    )

    /** A body that reads [bytes] a few at a time, as a file on disk would. */
    private class ChunkedBody(private val bytes: ByteArray, private val chunk: Int) : UploadBody {
        var opened = 0
        var closed = 0
        override val length: Long get() = bytes.size.toLong()

        override fun open(): UploadReader {
            opened++
            return object : UploadReader {
                var at = 0

                override fun read(buffer: ByteArray): Int {
                    if (at >= bytes.size) return -1
                    val n = minOf(chunk, buffer.size, bytes.size - at)
                    bytes.copyInto(buffer, 0, at, at + n)
                    at += n
                    return n
                }

                override fun close() {
                    closed++
                }
            }
        }
    }

    @Test
    fun aStatusIsAskedWithoutTheSessionAndWithoutFollowing() = runTest {
        val seen = mutableListOf<HttpRequestData>()
        val transport = transport { request ->
            seen += request
            when (request.url.encodedPath) {
                "/there" -> respond("", HttpStatusCode.NoContent)
                "/moved" -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://example.test/there"))
                else -> error("no connection")
            }
        }
        assertEquals(204, transport.statusOf("https://example.test/there"))
        assertEquals(302, transport.statusOf("https://example.test/moved"))
        assertNull(transport.statusOf("https://example.test/gone"))
        assertEquals(3, seen.size)
        assertTrue(seen.none { HttpHeaders.Authorization in it.headers || HttpHeaders.Cookie in it.headers })
        // The transport itself still works after it.
        assertEquals(204, transport.statusOf("https://example.test/there"))
    }

    @Test
    fun uploadStreamsTheBytesWithTheNameAndType() = runTest {
        var seen: HttpRequestData? = null
        var body = ByteArray(0)
        val bytes = ByteArray(200_000) { (it % 251).toByte() }
        val source = ChunkedBody(bytes, chunk = 10_000)
        val progress = mutableListOf<Long>()
        val result = transport { request ->
            seen = request
            body = request.body.toByteArray()
            respond("""{"id":"a1","name":"Penang trip.pdf","mimeType":"application/pdf","size":200000}""", HttpStatusCode.OK, json)
        }.uploadFile(botId = "b1", groupId = null, name = "Penang trip.pdf", mimeType = "application/pdf", clientNonce = "attachment:b1:x", body = source) {
            progress += it
        }

        assertEquals(Nadi2Result.Success(UploadedFile("a1", "Penang trip.pdf", "application/pdf", 200_000)), result)
        val request = seen!!
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/app/files", request.url.encodedPath)
        assertEquals("b1", request.url.parameters["botId"])
        assertEquals(null, request.url.parameters["groupId"])
        assertEquals("application/pdf", request.url.parameters["mimeType"])
        assertEquals("attachment:b1:x", request.url.parameters["clientNonce"])
        assertEquals("Penang%20trip.pdf", request.headers["x-nadi2-file-name"])
        assertEquals("Bearer session-token", request.headers[HttpHeaders.Authorization])
        assertEquals("application/octet-stream", request.body.contentType.toString())
        assertEquals(200_000L, request.body.contentLength)
        assertContentEquals(bytes, body)
        assertEquals(200_000L, progress.last())
        assertTrue(progress.size >= 20, "progress is reported per chunk")
        assertEquals(1, source.opened)
        assertEquals(1, source.closed)
    }

    @Test
    fun aPictureOfTheScreenIsMarkedAsOneForTheChatItIsFor() = runTest {
        val asked = mutableListOf<HttpRequestData>()
        val transport = transport { request ->
            asked += request
            respond("""{"id":"a1","name":"p.png","mimeType":"image/png","size":3}""", HttpStatusCode.OK, json)
        }
        transport.uploadFile("b1", null, "p.png", "image/png", "n", BytesUploadBody(ByteArray(3)), expectedThreadId = "t1", pointSource = true)
        transport.uploadFile("b1", null, "p.png", "image/png", "n", BytesUploadBody(ByteArray(3)))
        assertEquals(listOf("1" to "t1", null to null), asked.map { it.url.parameters["pointSource"] to it.url.parameters["expectedThreadId"] })
    }

    @Test
    fun aRefusedUploadCarriesTheServersMessage() = runTest {
        val result = transport {
            respond("""{"code":"PAYLOAD_TOO_LARGE","status":413,"message":"Attachment exceeds the 10 MiB limit"}""", HttpStatusCode.PayloadTooLarge, json)
        }.uploadFile(null, "g1", "big.zip", "application/zip", null, BytesUploadBody(ByteArray(10)))

        val error = assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(result).error)
        assertEquals(413, error.status)
        assertEquals("Attachment exceeds the 10 MiB limit", error.message)
    }

    @Test
    fun fileNamesAreEncodedAsTheServerDecodesThem() {
        assertEquals("caf%C3%A9%20menu%20(1).pdf", encodeUriComponent("café menu (1).pdf"))
        assertEquals("a%2Fb%3Fc%23d%25", encodeUriComponent("a/b?c#d%"))
        assertEquals("%E5%86%99%E7%9C%9F.jpg", encodeUriComponent("写真.jpg"))
    }

    @Test
    fun downloadStreamsTheFileForTheChat() = runTest {
        var seen: HttpRequestData? = null
        val bytes = ByteArray(300_000) { (it % 241).toByte() }
        val received = mutableListOf<Byte>()
        val result = transport { request ->
            seen = request
            respond(bytes, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/jpeg"))
        }.downloadFile("art_1", botId = "b1", groupId = null) { buffer, count ->
            for (i in 0 until count) received += buffer[i]
        }

        assertEquals(Nadi2Result.Success("image/jpeg"), result)
        val request = seen!!
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/api/app/files/art_1", request.url.encodedPath)
        assertEquals("b1", request.url.parameters["botId"])
        assertEquals("Bearer session-token", request.headers[HttpHeaders.Authorization])
        assertContentEquals(bytes, received.toByteArray())
    }

    @Test
    fun aMissingFileFailsWithTheServersStatus() = runTest {
        val result = transport {
            respond("""{"status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
        }.downloadFile("art_1", botId = null, groupId = "g1") { _, _ -> error("no bytes expected") }

        assertEquals(404, assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(result).error).status)
    }

    @Test
    fun downloadStopsPastTheLimitAndRefusesOddIds() = runTest {
        val big = transport { respond(ByteArray(5_000), HttpStatusCode.OK) }
            .downloadFile("art_1", "b1", null, maxBytes = 1_000) { _, _ -> }
        assertIs<Nadi2Result.Failure>(big)

        var requests = 0
        val odd = transport { requests++; respond("", HttpStatusCode.OK) }
            .downloadFile("../me", "b1", null) { _, _ -> }
        assertIs<Nadi2Result.Failure>(odd)
        assertEquals(0, requests)
    }
}
