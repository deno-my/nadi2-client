package com.nadi2.client.data.thread

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.thread.FakeThreadServer.Companion.message
import com.nadi2.client.data.thread.FakeThreadServer.Companion.thread
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.errors.IOException
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChoiceTest {
    private val options = """"options":[{"id":"day","letter":"A","label":"Day-to-day work"},{"id":"inbox","letter":"B","label":"Inbox & email"}]"""
    private val focus = """{"kind":"choice","question":"What do you want me on first?",$options"""

    private fun part(json: String) = ChatMessage.partOf(Nadi2Json.parseToJsonElement(json))

    private fun card(id: String = "m1", seq: Int = 1, block: String = "$focus}") =
        """{"id":"$id","threadId":"t1","seq":$seq,"role":"bot","blocks":[$block],"botId":"b1","createdAt":"2026-12-09T10:00:00.000Z"}"""

    private suspend fun TestScope.opened(vararg messages: String): Pair<FakeThreadServer, ThreadStore> {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", thread(messages.toList()))
        server.json("/api/app/thread/send", """{"taskId":"k","runId":"r1","seq":2}""")
        return server to ThreadStore(server.api, ChatTarget(botId = "b1"), backgroundScope).also { it.load() }
    }

    private fun ThreadStore.chosen(): String? =
        state.value.messages.withChoiceAnswers().first { it.id == "m1" }.parts.filterIsInstance<MessagePart.Choice>().single().answerId

    @Test
    fun readsTheQuestionItsOptionsAndTheAnswer() {
        val open = assertIs<MessagePart.Choice>(part("$focus}"))
        assertEquals("What do you want me on first?", open.question)
        assertEquals(listOf(ChoiceOption("day", "A", "Day-to-day work"), ChoiceOption("inbox", "B", "Inbox & email")), open.options)
        assertNull(open.subtitle)
        assertNull(open.answerId)
        val answered = assertIs<MessagePart.Choice>(part("""$focus,"subtitle":"Pick one","answerId":"inbox"}"""))
        assertEquals("Pick one", answered.subtitle)
        assertEquals("inbox", answered.answerId)
    }

    @Test
    fun aDismissedQuestionIsNotShown() = assertNull(part("""$focus,"answerId":"_dismissed"}"""))

    @Test
    fun aQuestionItCannotOfferStaysPlainText() {
        assertEquals(MessagePart.Notice("Which?"), part("""{"kind":"choice","question":"Which?"}"""))
        assertEquals(MessagePart.Notice("Which?"), part("""{"kind":"choice","question":"Which?","options":[]}"""))
        // One option without an id cannot be answered, so none is offered as a button.
        assertEquals(
            MessagePart.Notice("Which?\n- One\n- Two"),
            part("""{"kind":"choice","question":"Which?","options":[{"id":"1","letter":"A","label":"One"},{"label":"Two"},"odd"]}"""),
        )
        assertNull(part("""{"kind":"choice",$options}"""))
    }

    @Test
    fun aLetterTheServerLeftOutFollowsTheOrder() {
        val choice = assertIs<MessagePart.Choice>(part("""{"kind":"choice","question":"Which?","options":[{"id":"1","label":"One"},{"id":"2","label":"Two"}]}"""))
        assertEquals(listOf("A", "B"), choice.options.map { it.letter })
    }

    @Test
    fun choosingSendsTheOptionAsYourReplyOnce() = runTest {
        val (server, store) = opened(card())
        assertNull(store.chosen())
        assertTrue(store.choose("m1", "inbox"))
        // It is marked at once, so it cannot be answered twice.
        assertEquals("inbox", store.chosen())
        assertFalse(store.choose("m1", "day"))
        runCurrent()
        val sent = Nadi2Json.parseToJsonElement(server.bodies.single { "clientNonce" in it }).jsonObject
        assertEquals("Inbox & email", sent["text"]!!.jsonPrimitive.content)
        assertEquals("m1", sent["replyToMessageId"]!!.jsonPrimitive.content)
        // The server quotes the question by itself; it refuses one sent along.
        assertNull(sent["replyQuote"])
    }

    @Test
    fun anOptionThatIsNotThereSendsNothing() = runTest {
        val (_, store) = opened(card())
        assertFalse(store.choose("m1", "other"))
        assertFalse(store.choose("m9", "day"))
        assertEquals(1, store.state.value.messages.size)
    }

    @Test
    fun aReplyThatCouldNotBeSentLeavesTheQuestionOpen() = runTest {
        val (server, store) = opened(card())
        var fail = true
        server.routes["/api/app/thread/send"] = {
            if (fail) throw IOException("offline") else respond("""{"taskId":"k","runId":"r1","seq":2}""", HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        store.choose("m1", "day")
        runCurrent()
        assertNull(store.chosen())
        fail = false
        store.resend(store.state.value.messages.last().id)
        runCurrent()
        assertEquals("day", store.chosen())
    }

    @Test
    fun theAnswerIsReadFromTheReplyOrFromTheServer() = runTest {
        // The server's own mark, set by the web app, wins.
        assertEquals("inbox", opened(card(block = """$focus,"answerId":"inbox"}"""), message("m2", 2, "user", "Day-to-day work")).second.chosen())
        // After opening the chat again only the reply says it.
        assertEquals("day", opened(card(), message("m2", 2, "user", "day-to-day work ")).second.chosen())
        // Other words leave it open, as on the web; so does a message from before the question.
        assertNull(opened(card(), message("m2", 2, "user", "Hello")).second.chosen())
        assertNull(opened(message("m0", 0, "user", "Day-to-day work"), card()).second.chosen())
        assertNull(opened(card(), message("m2", 2, "bot", "Day-to-day work")).second.chosen())
    }
}
