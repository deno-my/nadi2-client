package com.nadi2.client.api

import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.ThreadsMarkReadRequest
import com.nadi2.client.api.app.ThreadsMessagesAround
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class AppApiClientTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val sse = headersOf(HttpHeaders.ContentType, "text/event-stream")

    /** The mock answers on the test's scheduler, so the idle timeout's virtual clock and the mock agree. */
    private fun TestScope.api(
        token: String? = "session-token",
        spaceId: String? = null,
        idleTimeoutMillis: Long = AppApiTransport.DEFAULT_IDLE_TIMEOUT_MILLIS,
        always: List<Pair<String, String>> = emptyList(),
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ) = Nadi2AppApi(
        AppApiTransport(
            config = Nadi2Config("https://example.test"),
            token = { token },
            spaceId = { spaceId },
            clientBuild = "ios/0.1.0+20261209120000",
            engine = MockEngine.create {
                dispatcher = StandardTestDispatcher(testScheduler)
                addHandler(handler)
            },
            idleTimeoutMillis = idleTimeoutMillis,
            always = always,
        ),
    )

    private val spacesJson = """
        {"current":{"id":"s1","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},
         "spaces":[{"id":"s1","name":"Home","isDefault":true,"hasContent":true,"newField":1,
           "bots":[{"id":"b1","spaceId":"s1","name":"Chief of Staff","title":"","color":"#3EC5A8","notifyOnFinish":true,"pinned":true,
                    "sectionId":null,"unread":false,"parentBotId":null,"preview":"daily plan sent","status":"idle",
                    "updatedAt":"2026-12-09T08:40:00.000Z"}],
           "groups":[{"id":"g1","spaceId":"s1","name":"Team","pinned":false,"sectionId":null,"members":[],
                      "preview":"hi","unread":true,"updatedAt":"2026-12-08T10:00:00.000Z"}],
           "externalConversations":[],"botSections":[]}]}
    """.trimIndent()

    @Test
    fun listsSpacesWithHeadersAndDecodesTheAnswer() = runTest {
        var seen: HttpRequestData? = null
        val result = api(spaceId = "s1") { request ->
            seen = request
            respond(spacesJson, HttpStatusCode.OK, json)
        }.spacesList()

        val spaces = assertIs<Nadi2Result.Success<com.nadi2.client.api.app.SpacesListResponse>>(result).value
        assertEquals("Chief of Staff", spaces.spaces.single().bots.single().name)
        assertEquals(true, spaces.spaces.single().bots.single().pinned)
        assertEquals("Team", spaces.spaces.single().groups.single().name)

        val request = seen!!
        assertEquals("https://example.test/api/app/spaces", request.url.toString())
        assertEquals("Bearer session-token", request.headers[HttpHeaders.Authorization])
        assertEquals("ios/0.1.0+20261209120000", request.headers["x-nadi2-client-build"])
        assertEquals("s1", request.headers["x-nadi2-space-id"])
    }

    @Test
    fun sendsNoAuthorizationWithoutAToken() = runTest {
        var auth: String? = "unset"
        api(token = null) { request ->
            auth = request.headers[HttpHeaders.Authorization]
            respond("[]", HttpStatusCode.OK, json)
        }.groupsList()
        assertNull(auth)
    }

    @Test
    fun encodesPathAndQueryParameters() = runTest {
        val urls = mutableListOf<String>()
        val api = api { request ->
            urls += request.url.toString()
            respond("""{"messages":[]}""", HttpStatusCode.OK, json)
        }
        api.groupsGet("a/b c")
        api.threadsMessages(botId = "b1", before = 42, around = ThreadsMessagesAround(messageId = "m1"))

        assertEquals("https://example.test/api/app/groups/a%2Fb%20c", urls[0])
        assertEquals("https://example.test/api/app/thread/messages?botId=b1&before=42&around%5BmessageId%5D=m1", urls[1])
    }

    @Test
    fun postsJsonBodies() = runTest {
        var body: String? = null
        var contentType: String? = null
        val result = api { request ->
            body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            contentType = request.body.contentType?.toString()
            respond("""{"ok":true}""", HttpStatusCode.OK, json)
        }.threadsMarkRead(ThreadsMarkReadRequest(botId = "b1"))

        assertIs<Nadi2Result.Success<*>>(result)
        assertEquals("""{"botId":"b1"}""", body)
        assertEquals("application/json", contentType)
    }

    @Test
    fun whatIsAlwaysSentGoesInTheAddressOrTheBody() = runTest {
        val seen = mutableListOf<HttpRequestData>()
        val api = api(always = listOf("sideThreadId" to "s 1")) { request ->
            seen += request
            respond("""{"ok":true}""", HttpStatusCode.OK, json)
        }
        api.threadsMarkRead(ThreadsMarkReadRequest(botId = "b1"))
        api.threadsPins(botId = "b1")
        assertEquals("""{"botId":"b1","sideThreadId":"s 1"}""", (seen[0].body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
        assertEquals("botId=b1&sideThreadId=s+1", seen[1].url.encodedQuery)
    }

    @Test
    fun aGatewaysErrorMeansTheServerIsNotReachedAndItsOwnIsAnAnswer() = runTest {
        for (status in listOf(HttpStatusCode.BadGateway, HttpStatusCode.ServiceUnavailable, HttpStatusCode.GatewayTimeout)) {
            assertIs<Nadi2Error.Network>(assertIs<Nadi2Result.Failure>(api { respond("<html>nginx</html>", status) }.spacesList()).error)
        }
        val own = api { respond("""{"code":"UNAVAILABLE","status":503,"message":"Down for a moment."}""", HttpStatusCode.ServiceUnavailable, json) }
        assertEquals("Down for a moment.", assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(own.spacesList()).error).message)
        assertIs<Nadi2Error.Http>(assertIs<Nadi2Result.Failure>(api { respond("", HttpStatusCode.InternalServerError) }.spacesList()).error)
    }

    @Test
    fun mapsServerErrors() = runTest {
        val unauthorized = api { respond("""{"code":"UNAUTHORIZED","status":401,"message":"Sign in"}""", HttpStatusCode.Unauthorized, json) }
            .me()
        assertEquals(Nadi2Error.Unauthorized("Sign in"), (unauthorized as Nadi2Result.Failure).error)

        // A 403 refuses one thing; it must not end the session.
        val forbidden = api { respond("""{"code":"FORBIDDEN","status":403,"message":"Not yours"}""", HttpStatusCode.Forbidden, json) }
            .me()
        assertEquals(Nadi2Error.Http(403, "Not yours", "FORBIDDEN"), (forbidden as Nadi2Result.Failure).error)

        val badRequest = api { respond("""{"code":"BAD_REQUEST","status":400,"message":"Input is not valid"}""", HttpStatusCode.BadRequest, json) }
            .me()
        assertEquals(Nadi2Error.Http(400, "Input is not valid", "BAD_REQUEST"), (badRequest as Nadi2Result.Failure).error)

        val unreadable = api { respond("not json", HttpStatusCode.OK, json) }.me()
        assertIs<Nadi2Error.Unexpected>((unreadable as Nadi2Result.Failure).error)
    }

    @Test
    fun streamsThreadEventsUntilDone() = runTest {
        var url: String? = null
        var accept: String? = null
        val stream = """
            : ping

            event: message
            data: {"id":"e1","spaceId":"s1","threadId":"t1","botId":"b1","seq":5,"type":"thread.message.created","createdAt":"x","payload":{}}

            event: done
            data:

            event: message
            data: {"never":"read"}

        """.trimIndent()
        val items = api { request ->
            url = request.url.toString()
            accept = request.headers[HttpHeaders.Accept]
            respond(ByteReadChannel(stream), HttpStatusCode.OK, sse)
        }.threadsSubscribe(cursor = 4, botId = "b1").toList()

        assertEquals("https://example.test/api/app/thread/events?botId=b1&cursor=4", url)
        assertEquals("text/event-stream", accept)
        assertEquals(SseItem.Open, items[0])
        val event = assertIs<SseItem.Event<com.nadi2.client.api.app.ThreadsSubscribeEvent>>(items[1]).value
        assertEquals(5L, event.seq)
        assertEquals("thread.message.created", event.type)
        assertEquals(2, items.size)
    }

    @Test
    fun aPostAnsweredByAStreamGoesToItsPathWithItsBody() = runTest {
        var asked = ""
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                asked = "${request.method.value} ${request.url} ${(request.body as io.ktor.http.content.TextContent).text} ${request.headers[HttpHeaders.Accept]} ${request.headers[HttpHeaders.Authorization]}"
                respond(ByteReadChannel("event: message\ndata: {\"kind\":\"answer\"}\n\n"), HttpStatusCode.OK, sse)
            }
        }
        val serializer = kotlinx.serialization.json.JsonObject.serializer()
        val body = kotlinx.serialization.json.JsonObject(mapOf("text" to kotlinx.serialization.json.JsonPrimitive("Hi")))
        val items = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine).sendForEvents("/pages/p1/ask", body, serializer, serializer).toList()
        assertEquals("""POST https://example.test/api/app/pages/p1/ask {"text":"Hi"} text/event-stream Bearer t""", asked)
        assertEquals("""{"kind":"answer"}""", assertIs<SseItem.Event<*>>(items[1]).value.toString())
    }

    @Test
    fun streamRefusalFailsWithTheError() = runTest {
        val error = assertFailsWith<AppApiException> {
            api { respond("", HttpStatusCode.Unauthorized) }.notificationsSubscribe().toList()
        }
        assertIs<Nadi2Error.Unauthorized>(error.error)
    }

    @Test
    fun streamErrorEventFails() = runTest {
        val error = assertFailsWith<AppApiException> {
            api { respond(ByteReadChannel("event: error\ndata: {\"code\":\"X\",\"status\":500,\"message\":\"boom\"}\n\n"), HttpStatusCode.OK, sse) }
                .notificationsSubscribe().toList()
        }
        assertEquals(Nadi2Error.Http(500, "boom", "X"), error.error)
    }

    @Test
    fun quietStreamCountsAsDropped() = runTest {
        val silent = ByteChannel()
        val flow = api(idleTimeoutMillis = 1_000) { respond(silent, HttpStatusCode.OK, sse) }.notificationsSubscribe()
        val error = assertFailsWith<AppApiException> { flow.toList() }
        assertIs<Nadi2Error.Network>(error.error)
        silent.cancel(null)
    }

    @Test
    fun threadUpdatesResumeAfterTheLastSeqAndSkipHeartbeats() = runTest {
        val cursors = mutableListOf<String?>()
        val first = """
            data: {"id":"heartbeat","spaceId":"s1","threadId":"t1","botId":"b1","seq":0,"type":"heartbeat","createdAt":"x","payload":{}}

            data: {"id":"e9","spaceId":"s1","threadId":"t1","botId":"b1","seq":9,"type":"run.started","createdAt":"x","payload":{}}


        """.trimIndent()
        val api = api { request ->
            cursors += request.url.parameters["cursor"]
            respond(ByteReadChannel(if (cursors.size == 1) first else ""), HttpStatusCode.OK, sse)
        }
        val updates = api.threadUpdates(cursor = 3, botId = "b1", backoff = Backoff(initialMillis = 10, jitter = 0.0))
            .take(5).toList()

        assertEquals(LiveUpdate.Connected, updates[0])
        assertEquals(9L, assertIs<LiveUpdate.Event<com.nadi2.client.api.app.ThreadsSubscribeEvent>>(updates[1]).value.seq)
        assertIs<LiveUpdate.Reconnecting>(updates[2])
        assertEquals(LiveUpdate.Connected, updates[3])
        assertEquals(listOf<String?>("3", "9"), cursors.take(2))
    }

    @Test
    fun notificationUpdatesStopWhenSignedOut() = runTest {
        val update = api { respond("", HttpStatusCode.Unauthorized) }.notificationUpdates().first()
        assertIs<LiveUpdate.Stopped>(update)
    }
}
