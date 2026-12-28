package com.nadi2.client.ui.spaces

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Spaces on a made-up server for UI tests, which takes their changes and keeps what was [sent]. */
internal class SpacesServer(vararg start: Pair<String, String>) {
    val spaces = CopyOnWriteArrayList(start.toList())
    val sent = CopyOnWriteArrayList<String>()

    /** Spaces the person only takes part in. */
    val joined = CopyOnWriteArrayList<String>()

    /** What other paths answer, by method and path; a status other than 200 is a refusal. */
    val answers = ConcurrentHashMap<String, Pair<HttpStatusCode, String>>()

    private val engine = MockEngine { request ->
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val path = request.url.encodedPath.removePrefix("/api/app")
        val call = "${request.method.value} $path"
        val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
        if (request.method != HttpMethod.Get) sent += "$call $body".trim()
        val (status, answer) = answers[call] ?: (HttpStatusCode.OK to when {
            call == "GET /spaces" -> list()
            call == "POST /spaces" -> {
                spaces += "made" to name(body)
                """{"id":"made"}"""
            }
            call.startsWith("POST /spaces/") && call.endsWith("/remove") -> {
                spaces.removeIf { it.first == path.split('/')[2] }
                """{"ok":true,"activeSpaceId":"${spaces.first().first}"}"""
            }
            call.startsWith("POST /spaces/") && call.count { it == '/' } == 2 -> {
                val id = path.substringAfterLast('/')
                spaces.replaceAll { if (it.first == id) id to name(body) else it }
                """{"id":"$id","name":"x"}"""
            }
            call == "GET /space-items" -> "[]"
            else -> """{"ok":true}"""
        })
        respond(answer, status, json)
    }

    private fun name(body: String) = Json.parseToJsonElement(body).jsonObject.getValue("name").jsonPrimitive.content

    /** The first space is the person's own, which stays; "work" has two bots. */
    private fun list(): String {
        val each = spaces.withIndex().joinToString(",") { (i, space) ->
            """{"id":"${space.first}","name":"${space.second}","isDefault":${i == 0},"hasContent":true,"canRename":${space.first !in joined},"canDelete":${i > 0 && space.first !in joined},"botCount":${if (space.first == "work") 2 else 0},
                "bots":[],"groups":[],"externalConversations":[],"botSections":[]}"""
        }
        return """{"current":{"id":"${spaces[0].first}","name":"${spaces[0].second}","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[$each]}"""
    }

    fun transport(spaceId: String?) = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, spaceId = { spaceId }, engine = engine)
}
