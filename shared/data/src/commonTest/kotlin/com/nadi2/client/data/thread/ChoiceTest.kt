package com.nadi2.client.data.thread

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.onboarding.AppApiOnboarding
import com.nadi2.client.data.thread.FakeThreadServer.Companion.message
import com.nadi2.client.data.thread.FakeThreadServer.Companion.thread
import io.ktor.utils.io.errors.IOException
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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

    private fun card(block: String = "$focus}", id: String = "m1", seq: Int = 1) =
        """{"id":"$id","threadId":"t1","seq":$seq,"role":"bot","blocks":[$block],"botId":"b1","createdAt":"2026-12-09T10:0$seq:00.000Z"}"""

    private suspend fun TestScope.opened(vararg messages: String): Pair<FakeThreadServer, ThreadStore> {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", thread(messages.toList()))
        val onboarding = AppApiOnboarding(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine))
        return server to ThreadStore(server.api, ChatTarget(botId = "b1"), backgroundScope, onboarding = onboarding).also { it.load() }
    }

    private fun ThreadStore.choice(): MessagePart.Choice? =
        state.value.messages.first { it.id == "m1" }.parts.filterIsInstance<MessagePart.Choice>().singleOrNull()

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
    fun readsTheAppsToConnect() {
        assertEquals(MessagePart.AppConnect("Notion", appId = "notion"), part("""{"kind":"curated_app_connect","appId":"notion","name":"Notion"}"""))
        fun app(status: String) = part("""{"kind":"app_connect","provider":"gmail","name":"Gmail","description":"Read and send email.","logo":null,"status":"$status"}""")
        assertEquals(MessagePart.AppConnect("Gmail", "Read and send email."), app("pending"))
        assertEquals(MessagePart.AppConnect("Gmail", "Read and send email.", connected = true), app("connected"))
        assertNull(part("""{"kind":"app_connect","name":" "}"""))
    }

    @Test
    fun choosingAsksTheServerOnceAndShowsWhatItWrote() = runTest {
        val (server, store) = opened(card())
        server.json(
            "/api/app/thread",
            thread(
                listOf(
                    card("""$focus,"answerId":"inbox"}"""),
                    message("m2", 2, "bot", "Got it.", "b1"),
                    card("""{"kind":"curated_app_connect","appId":"notion","name":"Notion"}""", id = "m3", seq = 3),
                ),
            ),
        )
        val first = launch { assertTrue(store.choose("m1", "inbox")) }
        val second = launch { assertFalse(store.choose("m1", "day")) }
        first.join()
        second.join()
        assertEquals("""{"botId":"b1","optionId":"inbox"}""", server.bodies.single { "optionId" in it })
        assertTrue(server.paths("/api/app/thread/send").isEmpty())
        assertEquals("inbox", store.choice()?.answerId)
        assertEquals("Got it.", store.state.value.messages[1].plainText)
        assertEquals(MessagePart.AppConnect("Notion", appId = "notion"), store.state.value.messages[2].parts.single())
    }

    @Test
    fun dismissingClosesTheQuestion() = runTest {
        val (server, store) = opened(card())
        server.json("/api/app/thread", thread(listOf(card("""$focus,"answerId":"_dismissed"}"""))))
        assertTrue(store.dismissChoice("m1"))
        assertEquals("""{"botId":"b1"}""", server.bodies.last())
        assertEquals(1, server.paths("/api/app/onboarding/dismiss-focus").size)
        assertNull(store.choice())
    }

    @Test
    fun anAnswerThatDidNotGoThroughLeavesTheQuestionOpen() = runTest {
        val (server, store) = opened(card())
        server.routes["/api/app/onboarding/choose"] = { throw IOException("offline") }
        assertFalse(store.choose("m1", "day"))
        assertNull(store.choice()?.answerId)
        assertEquals(CardSend("day", CardError.Offline), store.state.value.answers["m1"])
        server.json("/api/app/onboarding/choose", """{"ok":true}""")
        assertTrue(store.choose("m1", "day"))
    }

    @Test
    fun onlyTheServerSaysWhatWasChosen() = runTest {
        // Typing an option's words does not answer it, on the web either.
        val (_, store) = opened(card(), message("m2", 2, "user", "Day-to-day work"))
        assertNull(store.choice()!!.answerId)
    }

    @Test
    fun anAnswerFromAnotherDeviceShowsLive() = runTest {
        val (server, store) = opened(card())
        store.start()
        runCurrent()
        server.json("/api/app/thread", thread(listOf(card("""$focus,"answerId":"day"}"""))))
        server.send(FakeThreadServer.event(11, "thread.message.updated", """{"messageId":"m1","blocks":[$focus,"answerId":"day"}]}""", runId = null))
        runCurrent()
        assertEquals("day", store.choice()?.answerId)
        store.stop()
    }
}
