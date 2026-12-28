package com.nadi2.client.data.thread

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PictureApiTest {
    private val bot = ChatTarget(botId = "b1")
    private val picture = PictureMarks(
        listOf(
            NotedMark(PictureMark.Box(MarkPoint(0.25f, 0.5f), MarkPoint(0.75f, 1f)), "Ask @Rexi"),
            NotedMark(PictureMark.Pin(MarkPoint(0f, 0.5f))),
            NotedMark(PictureMark.Line(listOf(MarkPoint(0f, 0f), MarkPoint(0.5f, 0.5f)))),
        ),
    )

    private fun FakeThreadServer.pictures() = PictureApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine))

    private fun FakeThreadServer.sentTo(path: String): List<JsonObject> =
        requests.filter { it.method.value == "POST" }.zip(bodies).filter { it.first.url.encodedPath == path }.map { Json.parseToJsonElement(it.second).jsonObject }

    private fun TestScope.server() = FakeThreadServer(this).apply {
        json("/api/app/artifacts/a1/mark-up", """{"id":"a2","name":"poster-marked.png"}""")
        json("/api/app/thread/send", """{"taskId":"t","runId":"r","seq":4}""")
    }

    private fun sender(server: FakeThreadServer, target: ChatTarget = bot) = MarkedPictureSender(server.pictures(), target, { "t1" }, "m1", "a1")

    @Test
    fun theMarksGoToTheServerAndThePictureGoesWithItsCopy() = runTest {
        val server = server()
        assertTrue(sender(server).send(picture) is Nadi2Result.Success)

        val marked = server.sentTo("/api/app/artifacts/a1/mark-up").single()
        assertEquals("b1", marked["botId"]?.jsonPrimitive?.content)
        assertEquals("t1", marked["expectedThreadId"]?.jsonPrimitive?.content)
        assertTrue(marked["clientNonce"]!!.jsonPrimitive.content.endsWith(":marked"))
        assertEquals(
            Json.parseToJsonElement("""[{"kind":"box","from":[0.25,0.5],"to":[0.75,1.0]},{"kind":"pin","at":[0.0,0.5]},{"kind":"stroke","points":[[0.0,0.0],[0.5,0.5]]}]"""),
            marked["marks"],
        )
        val message = server.sentTo("/api/app/thread/send").single()
        assertEquals(listOf("a1", "a2"), message["artifactIds"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("1. Ask @Rexi", message["text"]?.jsonPrimitive?.content)
        assertEquals("m1", message["replyToMessageId"]?.jsonPrimitive?.content)
        assertEquals("confirm", message["imageHandling"]?.jsonPrimitive?.content)
    }

    @Test
    fun aNoteInAGroupCallsNoBot() = runTest {
        val server = server()
        sender(server, ChatTarget(groupId = "g1")).send(picture)
        val message = server.sentTo("/api/app/thread/send").single()
        assertEquals("g1", message["groupId"]?.jsonPrimitive?.content)
        assertNull(message["botId"])
        assertEquals("1. Ask @\u200BRexi", message["text"]?.jsonPrimitive?.content)
    }

    @Test
    fun triedAgainNothingIsMadeTwice() = runTest {
        val server = server()
        server.json("/api/app/thread/send", """{"message":"Busy"}""", HttpStatusCode.BadRequest)
        val sender = sender(server)
        assertTrue(sender.send(picture) is Nadi2Result.Failure)
        sender.send(picture)
        assertEquals(1, server.sentTo("/api/app/artifacts/a1/mark-up").size)
        // Another note is another message with the same copy.
        sender.send(picture.withNote(0, "Bigger"))
        val nonces = server.sentTo("/api/app/thread/send").map { it["clientNonce"]!!.jsonPrimitive.content }
        assertEquals(nonces[0], nonces[1])
        assertNotEquals(nonces[1], nonces[2])
        assertEquals(1, server.sentTo("/api/app/artifacts/a1/mark-up").size)
        // Other marks are another copy, and the first is taken back.
        sender.send(picture.undone())
        assertEquals(2, server.sentTo("/api/app/artifacts/a1/mark-up").size)
        assertEquals(1, server.paths("/api/app/artifacts/a2/remove").size)
    }

    @Test
    fun leavingTakesBackACopyThatWasNotSent() = runTest {
        val server = server()
        server.json("/api/app/thread/send", """{"message":"No"}""", HttpStatusCode.BadRequest)
        val refused = sender(server)
        refused.send(picture)
        refused.abandon()
        assertEquals(1, server.paths("/api/app/artifacts/a2/remove").size)

        server.json("/api/app/thread/send", """{"taskId":"t","runId":"r","seq":4}""")
        val sent = sender(server)
        sent.send(picture)
        sent.abandon()
        assertEquals(1, server.paths("/api/app/artifacts/a2/remove").size)
    }

    @Test
    fun leavingWhileTheCopyIsMadeSendsNothing() = runTest {
        val server = server()
        val sender = sender(server)
        server.routes["/api/app/artifacts/a1/mark-up"] = {
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { sender.abandon() }
            respond("""{"id":"a2"}""", HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        assertTrue(sender.send(picture) is Nadi2Result.Failure)
        assertEquals(1, server.paths("/api/app/artifacts/a2/remove").size)
        assertEquals(0, server.sentTo("/api/app/thread/send").size)
    }

    @Test
    fun aCopyWhoseMessageMayHaveGoneStays() = runTest {
        val server = server()
        server.routes["/api/app/thread/send"] = { throw IllegalStateException("connection lost") }
        val sender = sender(server)
        assertTrue(sender.send(picture) is Nadi2Result.Failure)
        sender.abandon()
        assertEquals(0, server.paths("/api/app/artifacts/a2/remove").size)
    }

    @Test
    fun aSkippedPictureSaysSoAtOnceAndComesBackWhenRefused() = runTest {
        val server = server()
        val image = """{"id":"m1","threadId":"t1","seq":0,"role":"user","blocks":[{"kind":"image","artifactId":"a1","name":"plan.png","mimeType":"image/png"},{"kind":"image","artifactId":"a9","name":"map.png","mimeType":"image/png"}],"createdAt":"2026-12-09T10:00:00.000Z"}"""
        server.json("/api/app/thread", FakeThreadServer.thread(listOf(image)))
        val store = ThreadStore(server.api, bot, backgroundScope)
        store.start()
        runCurrent()
        fun skipped() = store.state.value.messages.single().parts.filterIsInstance<MessagePart.Image>().filter { it.skipped }.map { it.artifactId }

        assertTrue(store.skipImage(server.pictures(), "m1", "a1"))
        assertEquals(listOf("a1"), skipped())
        val sent = server.sentTo("/api/app/thread/skip-image").single()
        assertEquals(mapOf("botId" to "b1", "messageId" to "m1", "artifactId" to "a1"), sent.mapValues { it.value.jsonPrimitive.content })

        server.json("/api/app/thread/skip-image", """{"code":"NOT_FOUND","status":404,"message":"Image attachment not found."}""", HttpStatusCode.NotFound)
        assertFalse(store.skipImage(server.pictures(), "m1", "a9"))
        assertEquals(listOf("a1"), skipped())
        assertEquals(FailedAction.Kind.SKIP_IMAGE, store.state.value.notice?.kind)
    }
}
