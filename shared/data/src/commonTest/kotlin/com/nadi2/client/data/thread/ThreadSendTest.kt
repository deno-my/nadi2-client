package com.nadi2.client.data.thread

import com.nadi2.client.data.thread.FakeThreadServer.Companion.decode
import com.nadi2.client.data.thread.FakeThreadServer.Companion.event
import com.nadi2.client.data.thread.FakeThreadServer.Companion.message
import com.nadi2.client.data.thread.FakeThreadServer.Companion.thread
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.errors.IOException
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThreadSendTest {
    private val target = ChatTarget(botId = "b1")

    private fun body(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject

    @Test
    fun sendShowsTheMessageAtOnceAndTheServerCopyReplacesIt() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
        val store = ThreadStore(server.api, target, backgroundScope)

        assertFalse(store.send("   "))
        assertTrue(store.send(" Plan a day in Penang "))
        val pending = store.state.value.messages.single()
        assertEquals(Delivery.SENDING, pending.delivery)
        assertEquals("Plan a day in Penang", pending.plainText)
        runCurrent()

        val sent = body(server.bodies.single())
        assertEquals("b1", sent["botId"]!!.toString().trim('"'))
        assertEquals("Plan a day in Penang", sent["text"]!!.toString().trim('"'))
        assertEquals(pending.clientNonce, sent["clientNonce"]!!.toString().trim('"'))
        assertEquals(32, pending.clientNonce!!.length)
        // The reply is under way, so the composer offers Stop.
        assertEquals(listOf("r1"), store.state.value.runs.map { it.runId })
        assertTrue(store.state.value.working)

        store.apply(decode(event(11, "thread.message.created", """{"seq":4,"role":"user","messageId":"m4","blocks":[{"kind":"text","text":"Plan a day in Penang"}]}""")))
        val message = store.state.value.messages.single()
        assertEquals("m4", message.id)
        assertEquals(Delivery.SENT, message.delivery)
    }

    /** The bot is at work on r1, which this device did not start. */
    private fun busyServer(scope: kotlinx.coroutines.test.TestScope) = FakeThreadServer(scope).also {
        it.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
    }

    private val echo = event(11, "thread.message.created", """{"seq":4,"role":"user","messageId":"m4","blocks":[{"kind":"text","text":"Make it two days"}]}""")

    @Test
    fun aMessageSentWhileTheBotWorksShowsAtOnceAndIsQueuedUntilTheBotTakesIt() = runTest {
        val server = busyServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(10, "run.started", "{}")))

        store.send("Make it two days")
        // Before the server has answered.
        val pending = store.state.value.messages.single()
        assertTrue(pending.queued)
        assertEquals(setOf("r1"), pending.sentDuring)
        runCurrent()
        assertTrue(store.state.value.messages.single().queued)

        store.apply(decode(echo))
        val stored = store.state.value.messages.single()
        assertEquals(Delivery.SENT, stored.delivery)
        assertTrue(stored.queued)
        assertEquals(setOf("r1"), stored.sentDuring)

        store.apply(decode(event(12, "run.steering.claimed", """{"steeringIds":["s1"],"nextMessageSeq":5}""")))
        assertFalse(store.state.value.messages.single().queued)
        // It keeps its place under the reply until the bot writes on.
        assertEquals(setOf("r1"), store.state.value.messages.single().sentDuring)
        store.apply(decode(event(13, "thread.message.created", """{"seq":5,"role":"bot","messageId":"m5","blocks":[{"kind":"text","text":"Two days it is"}]}""")))
        assertEquals(emptySet(), store.state.value.messages.first().sentDuring)
    }

    @Test
    fun aQueuedMessageWaitsNoMoreOnceTheTurnEnds() = runTest {
        val server = busyServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(10, "run.started", "{}")))
        store.send("Make it two days")
        runCurrent()
        store.apply(decode(echo))
        store.apply(decode(event(12, "run.completed", "{}")))
        assertFalse(store.state.value.messages.single().queued)
    }

    /** The server's live event for a bot's message has no place number. */
    @Test
    fun aReplyThatArrivesWhileAMessageIsBeingSentStaysAtTheEnd() = runTest {
        val server = busyServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(1, "thread.message.created", """{"seq":1,"role":"user","messageId":"m1","blocks":[{"kind":"text","text":"Plan a day"}]}""")))
        store.send("Make it two days")
        store.apply(decode(event(2, "thread.message.created", """{"role":"bot","messageId":"m2","blocks":[{"kind":"text","text":"Done"}]}""")))
        assertEquals(listOf("Plan a day", "Done", "Make it two days"), store.state.value.messages.map { it.plainText })
    }

    @Test
    fun theMessageThatStartsTheRunIsNotQueuedButTheNextOneIs() = runTest {
        val server = busyServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)
        // Both before the server has answered the first.
        store.send("Plan a day in Penang")
        store.send("Make it two days")
        runCurrent()
        assertEquals(listOf(false, true), store.state.value.messages.map { it.queued })
        assertEquals(listOf(emptySet(), setOf("r1")), store.state.value.messages.map { it.sentDuring })
    }

    @Test
    fun anAnswerToAWaitingBotIsNotQueued() = runTest {
        val server = busyServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(10, "run.waiting_input", "{}")))
        store.send("Yes")
        runCurrent()
        assertFalse(store.state.value.messages.single().queued)
        assertTrue(store.state.value.working)
    }

    @Test
    fun aLoadKeepsAQueuedMessageUnderTheReplyItWaitsFor() = runTest {
        val server = busyServer(this)
        val run = ""","activeRuns":[{"id":"r1","taskId":"k1","botId":"b1","threadId":"t1","status":"running","trigger":"user","createdAt":"2026-12-09T10:02:00.000Z"}]"""
        fun mine(id: String, seq: Long, text: String) = message(id, seq, "user", text).dropLast(1) + ""","runId":"r1"}"""
        server.json("/api/app/thread", thread(listOf(mine("m1", 1, "Plan a day in Penang"), mine("m4", 4, "Make it two days")), extra = run))
        val store = ThreadStore(server.api, target, backgroundScope)
        store.load()
        // Opened anew: the one sent after the run began goes under its reply.
        assertEquals(listOf(emptySet(), setOf("r1")), store.state.value.messages.map { it.sentDuring })

        val again = ThreadStore(server.api, target, backgroundScope)
        again.apply(decode(event(10, "run.started", "{}")))
        again.send("Make it two days")
        again.load()
        assertEquals(listOf("m1" to false, "m4" to true), again.state.value.messages.map { it.id to it.queued })
    }

    @Test
    fun aMessageThatCouldNotBeSentCanBeSentAgainWithTheSameNonce() = runTest {
        val server = FakeThreadServer(this)
        var fail = true
        server.routes["/api/app/thread/send"] = {
            if (fail) throw IOException("offline") else respond("""{"taskId":"k1","runId":"r2","seq":5}""", HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        val store = ThreadStore(server.api, target, backgroundScope)

        store.send("Hello")
        runCurrent()
        val failed = store.state.value.messages.single()
        assertEquals(Delivery.FAILED, failed.delivery)
        assertEquals("Not sent. Check your connection.", failed.sendError)
        assertFalse(store.state.value.working)

        fail = false
        store.resend(failed.id)
        runCurrent()
        assertEquals(Delivery.SENDING, store.state.value.messages.single().delivery)
        assertEquals(failed.clientNonce, body(server.bodies.last())["clientNonce"]!!.toString().trim('"'))
        assertEquals(listOf("r2"), store.state.value.runs.map { it.runId })

        store.discard(failed.id) // only messages that failed can be deleted
        assertEquals(1, store.state.value.messages.size)
    }

    @Test
    fun aRefusedSendSaysWhy() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"error":{"code":"BOT_NOT_FOUND","message":"This bot was deleted."}}""", HttpStatusCode.NotFound)
        val store = ThreadStore(server.api, target, backgroundScope)

        store.send("Hello")
        runCurrent()

        val failed = store.state.value.messages.single()
        assertEquals(Delivery.FAILED, failed.delivery)
        assertTrue(failed.sendError!!.isNotBlank())
    }

    @Test
    fun repliesStreamInAndTheBotMessageReplacesThem() = runTest {
        val server = FakeThreadServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)

        store.apply(decode(event(1, "run.started", "{}")))
        assertEquals(LiveRun("r1", "b1"), store.state.value.runs.single())

        store.apply(decode(event(2, "thread.progress", """{"text":"Searching the web","activity":true}""")))
        assertEquals("Searching the web", store.state.value.runs.single().activity)

        store.apply(decode(event(3, "thread.progress", """{"delta":"Here is ","streaming":true}""")))
        store.apply(decode(event(4, "thread.progress", """{"delta":"a plan","streaming":true}""")))
        assertEquals("Here is a plan", store.state.value.runs.single().text)
        assertNull(store.state.value.runs.single().activity)

        store.apply(decode(event(5, "thread.progress", """{"text":"Here is a better plan","streaming":true}""")))
        assertEquals("Here is a better plan", store.state.value.runs.single().text)

        store.apply(decode(event(6, "thread.progress", """{"reset":true,"text":"Checking","activity":true}""")))
        assertEquals(LiveRun("r1", "b1", text = "", activity = "Checking"), store.state.value.runs.single())

        store.apply(decode(event(7, "thread.message.created", """{"role":"bot","messageId":"m9","blocks":[{"kind":"text","text":"Done"}]}""")))
        assertEquals("Done", store.state.value.messages.single().plainText)
        assertEquals("", store.state.value.runs.single().text)

        store.apply(decode(event(8, "run.completed", "{}")))
        assertFalse(store.state.value.working)
    }

    @Test
    fun aFailedReplyShowsAnErrorAndTryAgainRunsItAgain() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/retry", """{"runId":"r2"}""")
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(1, "run.started", "{}")))

        store.apply(decode(event(2, "run.failed", """{"error":"Connection error.","retryable":true}""")))
        assertEquals(listOf(RunFailure("r1", "b1", "Connection error.", retryable = true)), store.state.value.failures)
        assertFalse(store.state.value.working)

        store.retry("r1")
        assertEquals("""{"botId":"b1","runId":"r1"}""", server.bodies.single())
        assertTrue(store.state.value.failures.isEmpty())
        assertEquals(listOf("r2"), store.state.value.runs.map { it.runId })
    }

    @Test
    fun onlyAFailureTheServerMarkedRetryableOffersTryAgain() = runTest {
        val store = ThreadStore(FakeThreadServer(this).api, target, backgroundScope)
        store.apply(decode(event(2, "run.failed", """{"error":"Out of credit.","retryable":false}""", runId = "r1")))
        store.apply(decode(event(3, "run.failed", """{"error":"Connection error."}""", runId = "r2")))
        assertEquals(listOf(false, false), store.state.value.failures.map { it.retryable })
    }

    @Test
    fun stopAsksTheServerAndTheCancelledRunEnds() = runTest {
        val server = FakeThreadServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(1, "run.started", "{}")))

        store.stopReplies()
        assertEquals("/api/app/thread/stop", server.requests.single().url.encodedPath)
        assertEquals("""{"botId":"b1"}""", server.bodies.single())
        assertTrue(store.state.value.stopping)

        store.apply(decode(event(2, "run.cancelled", "{}")))
        assertFalse(store.state.value.working)
        assertFalse(store.state.value.stopping)
        assertTrue(store.state.value.failures.isEmpty())
    }

    @Test
    fun aStopThatFailsSaysSo() = runTest {
        val server = FakeThreadServer(this)
        server.routes["/api/app/thread/stop"] = { throw IOException("offline") }
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(1, "run.started", "{}")))

        store.stopReplies()

        assertFalse(store.state.value.stopping)
        assertTrue(store.state.value.notice!!.startsWith("Could not stop"))
        assertTrue(store.state.value.working)
    }

    @Test
    fun aReplyThatEndsBeforeTheSendAnswerDoesNotStayWorking() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(1, "run.completed", "{}")))

        store.send("Quick one")
        runCurrent()

        assertFalse(store.state.value.working)
    }

    @Test
    fun theSnapshotRestoresRepliesUnderWayAndTheLastFailure() = runTest {
        val server = FakeThreadServer(this)
        fun run(id: String, status: String, extra: String = "") =
            """{"id":"$id","botId":"b1","threadId":"t1","taskId":"k","status":"$status","trigger":"user","createdAt":"2026-12-09T10:00:00.000Z"$extra}"""
        server.json(
            "/api/app/thread",
            thread(
                listOf(message("m1", 1, "user", "Hi")),
                extra = ""","run":${run("r7", "failed", ""","error":"Connection error.","retryable":true""")},"activeRuns":[${run("r8", "running")}]""",
            ),
        )
        val store = ThreadStore(server.api, target, backgroundScope)

        store.load()

        assertEquals(listOf("r8"), store.state.value.runs.map { it.runId })
        assertEquals(listOf("r7"), store.state.value.failures.map { it.runId })
    }

    @Test
    fun aQuoteGoesWithTheMessageAndComesBackWithIt() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
        val store = ThreadStore(server.api, target, backgroundScope)
        assertTrue(store.send("Why this one?", ReplyQuote("m2", "the early ferry")))
        assertEquals(ReplyQuote("m2", "the early ferry"), store.state.value.messages.single().reply)
        runCurrent()
        val sent = body(server.bodies.single())
        assertEquals("m2", sent["replyToMessageId"]!!.toString().trim('"'))
        assertEquals("the early ferry", sent["replyQuote"]!!.toString().trim('"'))

        store.apply(decode(event(11, "thread.message.created", """{"seq":4,"role":"user","messageId":"m4","replyToMessageId":"m2","replyQuote":"the early ferry","blocks":[{"kind":"text","text":"Why this one?"}]}""")))
        assertEquals(ReplyQuote("m2", "the early ferry"), store.state.value.messages.single().reply)
    }

    @Test
    fun aQuoteIsCutToWhatTheServerTakesWithoutBreakingACharacter() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
        val store = ThreadStore(server.api, target, backgroundScope)
        store.send("Hm", ReplyQuote("m2", "a".repeat(1_999) + "\uD83D\uDE00 and more"))
        runCurrent()
        assertEquals("a".repeat(1_999), body(server.bodies.single())["replyQuote"]!!.toString().trim('"'))
    }

    @Test
    fun aReplyToAWholeMessageSendsNoQuotedText() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
        val store = ThreadStore(server.api, target, backgroundScope)
        store.send("Yes", ReplyQuote("m2", "The first line", whole = true))
        runCurrent()
        val sent = body(server.bodies.single())
        assertEquals("m2", sent["replyToMessageId"]!!.toString().trim('"'))
        assertFalse("replyQuote" in sent)
    }

    @Test
    fun quotesOfOlderMessagesAreRead() = runTest {
        val server = FakeThreadServer(this)
        fun reply(id: String, seq: Int, extra: String) = """{"id":"$id","threadId":"t1","seq":$seq,"role":"user","blocks":[{"kind":"text","text":"Ok"}],$extra,"createdAt":"2026-12-09T10:00:00.000Z"}"""
        server.json(
            "/api/app/thread",
            FakeThreadServer.thread(
                listOf(
                    reply("m1", 1, """"replyToMessageId":"m0","replyQuote":"one""""),
                    reply("m2", 2, """"replyToMessageId":"m0","replyQuote":"one","replyQuotes":[{"messageId":"m0","quote":"one"},{"messageId":"m0","quote":"two"}]"""),
                    reply("m3", 3, """"replyToMessageId":"m0","replyQuote":"""""),
                ),
            ),
        )
        val store = ThreadStore(server.api, target, backgroundScope)
        store.load()
        assertEquals(listOf("one", "one\ntwo", null), store.state.value.messages.map { it.reply?.text })
    }
}
