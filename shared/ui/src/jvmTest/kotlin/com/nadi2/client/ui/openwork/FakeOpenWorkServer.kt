package com.nadi2.client.ui.openwork

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.openwork.OpenWorkApi
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import java.util.Collections

/** A made-up App API with one bot's open work, and the requests it saw. */
class FakeOpenWorkServer(var items: List<String> = emptyList(), var canEdit: Boolean = true) {
    val requests: MutableList<Pair<String, String>> = Collections.synchronizedList(mutableListOf())
    val routes = mutableMapOf<String, MockRequestHandleScope.(HttpRequestData) -> HttpResponseData>()

    val engine = MockEngine { request ->
        val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
        requests += "${request.method.value} ${request.url.encodedPath}" to body
        routes[request.url.encodedPath]?.invoke(this, request)
            ?: when {
                request.url.encodedPath == "/api/app/bots/b1/scratchpad" && request.method.value == "GET" ->
                    respond("""{"items":[${items.joinToString(",")}],"canEdit":$canEdit}""", HttpStatusCode.OK, JSON)
                else -> respond("""{"ok":true}""", HttpStatusCode.OK, JSON)
            }
    }

    val api = OpenWorkApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine))

    fun json(path: String, body: String, status: HttpStatusCode = HttpStatusCode.OK) {
        routes[path] = { respond(body, status, JSON) }
    }

    fun sent(path: String): List<String> = synchronized(requests) { requests.filter { it.first == "POST $path" }.map { it.second } }

    companion object {
        val JSON = headersOf(HttpHeaders.ContentType, "application/json")

        fun item(id: String, title: String, status: String = "open", notes: String = "", created: String = "2026-12-15T01:00:00.000Z", updated: String = created) =
            """{"id":"$id","botId":"b1","title":"$title","status":"$status","notes":"$notes","createdAt":"$created","updatedAt":"$updated"}"""
    }
}
