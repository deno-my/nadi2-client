package com.nadi2.client.ui.routines

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.routines.RoutinesApi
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

/** A made-up App API with one bot's routines, and the requests it saw. */
class FakeRoutineServer(var routines: List<String> = emptyList()) {
    val requests: MutableList<Pair<String, String>> = Collections.synchronizedList(mutableListOf())
    val routes = mutableMapOf<String, MockRequestHandleScope.(HttpRequestData) -> HttpResponseData>()

    val engine = MockEngine { request ->
        val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
        requests += "${request.method.value} ${request.url.encodedPath}" to body
        routes[request.url.encodedPath]?.invoke(this, request)
            ?: when (request.url.encodedPath) {
                "/api/app/bots/b1/routines" -> respond("[${routines.joinToString(",")}]", HttpStatusCode.OK, JSON)
                "/api/app/me" -> respond("""{"userId":"u1","email":"aina@rahman.my","inboundOrigin":"https://app.nadi2.example"}""", HttpStatusCode.OK, JSON)
                "/api/app/bots/b1" -> respond("""{"id":"b1","ownerId":"u1"}""", HttpStatusCode.OK, JSON)
                "/api/app/bots/b1/email" -> respond("""{"domain":"nadi2.example","address":"nadi.aina@nadi2.example"}""", HttpStatusCode.OK, JSON)
                "/api/app/bots/b1/chat-apps" -> respond("""{"providers":["slack"]}""", HttpStatusCode.OK, JSON)
                else -> respond("""{"ok":true}""", HttpStatusCode.OK, JSON)
            }
    }

    val api = RoutinesApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine))

    fun json(path: String, body: String, status: HttpStatusCode = HttpStatusCode.OK) {
        routes[path] = { respond(body, status, JSON) }
    }

    fun sent(path: String): List<String> = synchronized(requests) { requests.filter { it.first.endsWith(" $path") && it.first.startsWith("POST") }.map { it.second } }

    companion object {
        val JSON = headersOf(HttpHeaders.ContentType, "application/json")

        fun routine(
            id: String,
            name: String,
            active: Boolean = true,
            crons: String = "[\"0 7 * * *\"]",
            next: String? = null,
            extra: String = "",
        ) = """{"id":"$id","botId":"b1","name":"$name","prompt":"Do it.","crons":$crons,"timezone":"Asia/Kuala_Lumpur","active":$active,""" +
            """"webhookEnabled":false,"githubEnabled":false,"nextRunAt":${next?.let { "\"$it\"" } ?: "null"},"createdAt":"2026-12-01T00:00:00.000Z","failurePaused":false$extra}"""

        /** A routine that waits for a product to be back in stock, as its last check left it. */
        fun restock(availability: String, outcome: String = "unchanged") = routine(
            "r6", "Trail tumbler restock", crons = "[]",
            extra = ""","watch":{"kind":"restock","url":"https://shop.example/products/trail-tumbler","everyMinutes":15},""" +
                """"watchState":{"checkedAt":"2026-12-20T01:00:00.000Z","outcome":"$outcome","detail":null,"restock":{"availability":"$availability"}}""",
        )
    }
}
