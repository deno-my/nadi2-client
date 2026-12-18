package com.nadi2.client.ui.templates

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.bots.BotTemplatesApi
import com.nadi2.client.data.bots.BotTemplatesStore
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

/** A made-up App API with the bot templates, and the requests it saw. */
class FakeTemplateServer(var templates: List<String> = listOf(template())) {
    val requests: MutableList<Pair<String, String>> = Collections.synchronizedList(mutableListOf())
    val routes = mutableMapOf<String, MockRequestHandleScope.(HttpRequestData) -> HttpResponseData>()

    val engine = MockEngine { request ->
        val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
        requests += "${request.method.value} ${request.url.encodedPath}" to body
        routes[request.url.encodedPath]?.invoke(this, request)
            ?: when (request.url.encodedPath) {
                "/api/app/bot-templates" -> respond("[${templates.joinToString(",")}]", HttpStatusCode.OK, JSON)
                "/api/app/me" -> respond(ME, HttpStatusCode.OK, JSON)
                else -> respond("""{"ok":true}""", HttpStatusCode.OK, JSON)
            }
    }

    fun store() = BotTemplatesStore(BotTemplatesApi(Nadi2AppApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)), { "Asia/Kuala_Lumpur" }))

    fun json(path: String, body: String, status: HttpStatusCode = HttpStatusCode.OK) {
        routes[path] = { respond(body, status, JSON) }
    }

    fun sent(path: String): List<String> = synchronized(requests) { requests.filter { it.first == "POST $path" }.map { it.second } }

    fun reads(path: String): Int = synchronized(requests) { requests.count { it.first == "GET $path" } }

    companion object {
        val JSON = headersOf(HttpHeaders.ContentType, "application/json")

        const val ME = """{"ticketBoardEnabled":false,"userId":"u1","email":"aina@rahman.my","name":"Aina","spaceId":"s1","needsModel":false,""" +
            """"canChooseHostComputer":false,"sandboxProvider":"docker","avatarStyle":"organic","billingEnabled":false,"timezone":"Asia/Kuala_Lumpur"}"""

        fun template(
            id: String = "morning-briefing",
            name: String = "Morning briefing",
            summary: String = "Your day at a glance, every weekday morning",
            version: Long = 1,
            botId: String? = null,
        ) = """{"id":"$id","version":$version,"name":"$name","summary":"$summary",""" +
            """"sample":"**Thursday**\n\n- 10:00 Design review, moved to 11:30\n- 14:00 Call with Dana","description":"",""" +
            """"instructions":"Each weekday morning, brief me on the day.",""" +
            """"skills":[{"name":"Morning briefing","description":"How to brief","body":"Read the calendar first."}],""" +
            """"routines":[{"name":"Morning briefing","prompt":"Brief me.","crons":["30 7 * * 1-5"]}],""" +
            """"botId":${botId?.let { "\"$it\"" } ?: "null"},""" +
            """"apps":[{"slug":"googlecalendar","name":"Google Calendar","connected":false},{"slug":"gmail","name":"Gmail","connected":true}]}"""

        val FOUR = listOf(
            template(),
            template("inbox-triage", "Inbox triage", "Sorts new email and drafts the replies"),
            template("pr-reviewer", "PR reviewer", "Reviews pull requests waiting on you"),
            template("topic-watch", "Topic watch", "A weekly digest of what changed on topics you follow"),
        )

        fun created(id: String, name: String, created: Boolean) =
            """{"created":$created,"bot":{"id":"$id","spaceId":"s1","name":"$name","title":"","description":"","instructions":"","color":"#F59E0B",""" +
                """"notifyOnFinish":true,"pinned":false,"sectionId":null,"archivedAt":null,"unread":false,"parentBotId":null,"memoryScope":null,""" +
                """"threadId":"t9","preview":"","status":"idle","computerMode":"team","updatedAt":"2026-12-19T00:00:00.000Z","createdAt":"2026-12-19T00:00:00.000Z",""" +
                """"voiceId":null,"autoSpeak":false,"modelProvider":null,"modelId":null,"thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false}}"""
    }
}
