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

    @Test
    fun aMessageKeepsTheBotsItNamesWhenItIsSentAgain() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"defined":false,"code":"BAD_REQUEST","status":400,"message":"Not now."}""", HttpStatusCode.BadRequest)
        val store = ThreadStore(server.api, target, backgroundScope)
        store.send("Ask @Writer", connectionIds = listOf("c1"), botIds = listOf("w2"))
        runCurrent()
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
        store.resend(store.state.value.messages.single { it.delivery == Delivery.FAILED }.id)
        runCurrent()
        val sent = server.bodies.filter { "Ask @Writer" in it }.map { body(it)["mentions"].toString() }
        assertEquals(List(2) { """[{"kind":"connector","id":"c1"},{"kind":"bot","id":"w2"}]""" }, sent)
        // The next message names nobody.
        store.send("Thanks")
        runCurrent()
        assertNull(body(server.bodies.last { "Thanks" in it })["mentions"])
    }

    private fun helper(status: String) =
        """{"id":"h1","threadId":"t1","seq":3,"role":"bot","botId":"b1","blocks":[{"kind":"subagent","agentId":"a","name":"Hotel prices","task":"Compare","status":"$status"}],"createdAt":"2026-12-07T10:00:00.000Z"}"""

    @Test
    fun anAnswerToAHelperAtWorkGoesToTheHelperAlone() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", thread(listOf(helper("running"))))
        server.json("/api/app/thread/send", """{"defined":false,"code":"CONFLICT","status":409,"message":"This helper is no longer working. Check the chat for updates."}""", HttpStatusCode.Conflict)
        val store = ThreadStore(server.api, target, backgroundScope, chat = server.chat)
        store.load()
        store.send("Only near the beach", ReplyQuote("h1", "Hotel prices", whole = true))
        runCurrent()
        assertEquals("true", body(server.bodies.last { "Only near" in it })["helperReply"].toString())
        val failed = store.state.value.messages.last()
        assertEquals("This helper is no longer working. Check the chat for updates.", failed.sendError?.message)

        // Sent again it is still for the helper, even once that has ended: it must not start a reply of the bot's.
        server.json("/api/app/thread", thread(listOf(helper("completed"))))
        store.load()
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"helper-run","seq":4}""")
        store.resend(failed.id)
        runCurrent()
        assertEquals("true", body(server.bodies.last { "Only near" in it })["helperReply"].toString())
        assertEquals(Delivery.SENT, store.state.value.messages.last().delivery)
        assertFalse(store.state.value.working)

        store.send("Thanks", ReplyQuote("h1", "Hotel prices", whole = true))
        runCurrent()
        val plain = body(server.bodies.last { "Thanks" in it })
        assertNull(plain["helperReply"])
        assertEquals("\"h1\"", plain["replyToMessageId"].toString())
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
        // What the bot writes now answers it, so it goes under it.
        store.apply(decode(botWrites(13, "m5", "Two days it is")))
        assertEquals(listOf("Make it two days", "Two days it is"), store.texts)
        // The message kept its row from the start.
        assertEquals(pending.clientNonce, store.state.value.messages.first().clientNonce)
    }

    private val ThreadStore.texts get() = state.value.messages.map { it.plainText }

    /** As the server's live event: without a place number. */
    private fun botWrites(seq: Long, id: String, text: String, runId: String = "r1") =
        event(seq, "thread.message.created", """{"role":"bot","messageId":"$id","blocks":[{"kind":"text","text":"$text"}]}""", runId)

    private fun mine(id: String, seq: Long, text: String) = message(id, seq, "user", text).dropLast(1) + ""","runId":"r1"}"""
    private fun bots(id: String, seq: Long, text: String, runId: String = "r1") = message(id, seq, "bot", text, "b1").dropLast(1) + ""","runId":"$runId"}"""
    private val atWork = ""","activeRuns":[{"id":"r1","taskId":"k1","botId":"b1","threadId":"t1","status":"running","trigger":"user","createdAt":"2026-12-09T10:02:00.000Z"}]"""

    @Test
    fun aMessageTheBotDidNotTakeStaysUnderTheReplyItWasSentDuring() = runTest {
        val server = busyServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(9, "thread.message.created", """{"seq":3,"role":"user","messageId":"m3","blocks":[{"kind":"text","text":"Plan a day"}]}""")))
        store.apply(decode(event(10, "run.started", "{}")))
        store.send("Make it two days")
        runCurrent()
        store.apply(decode(echo))
        store.apply(decode(botWrites(12, "m5", "Here is a day")))
        val shown = listOf("Plan a day", "Here is a day", "Make it two days")
        assertEquals(shown, store.texts)
        store.apply(decode(event(13, "run.completed", "{}")))
        assertEquals(shown, store.texts)
        // The next turn answers it.
        store.apply(decode(event(14, "run.started", "{}", runId = "r2")))
        store.apply(decode(botWrites(15, "m6", "Two days it is", runId = "r2")))
        assertEquals(shown + "Two days it is", store.texts)

        // The server's own order, on a load, does not move what is on the screen.
        server.json("/api/app/thread", thread(listOf(mine("m3", 3, "Plan a day"), mine("m4", 4, "Make it two days"), bots("m5", 5, "Here is a day"), bots("m6", 6, "Two days it is", "r2"))))
        store.load()
        assertEquals(shown + "Two days it is", store.texts)
    }

    @Test
    fun severalMessagesSentDuringOneReplyKeepTheirOrderUnderIt() = runTest {
        val server = busyServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(10, "run.started", "{}")))
        store.apply(decode(echo))
        store.apply(decode(event(12, "thread.message.created", """{"seq":5,"role":"user","messageId":"m5","blocks":[{"kind":"text","text":"And by train"}]}""")))
        store.apply(decode(botWrites(13, "m6", "Here is a day")))
        assertEquals(listOf("Here is a day", "Make it two days", "And by train"), store.texts)
    }

    @Test
    fun aMessageTakenBeforeTheSendAnswerIsNotQueuedAgain() = runTest {
        val server = busyServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)
        store.send("Plan a day in Penang")
        store.send("Make it two days")
        store.apply(decode(event(10, "thread.message.created", """{"seq":3,"role":"user","messageId":"m3","blocks":[{"kind":"text","text":"Plan a day in Penang"}]}""")))
        store.apply(decode(echo))
        store.apply(decode(event(12, "run.steering.claimed", """{"steeringIds":["s1"],"nextMessageSeq":5}""")))
        runCurrent()
        assertEquals(listOf(false, false), store.state.value.messages.map { it.queued })
    }

    private suspend fun kotlinx.coroutines.test.TestScope.opened(messages: List<String>, past: List<String>, extra: String = ""): ThreadStore {
        val server = busyServer(this)
        server.past = past
        server.json("/api/app/thread", thread(messages, extra = extra))
        return ThreadStore(server.api, target, backgroundScope).also { it.load() }
    }

    private val sentAtWork = event(5, "thread.message.created", """{"seq":4,"role":"user","messageId":"m4","blocks":[]}""")

    @Test
    fun aChatOpenedMidTurnShowsWhatTheBotHasNotTaken() = runTest {
        val messages = listOf(mine("m1", 1, "Plan a day in Penang"), mine("m4", 4, "Make it two days"))
        val waiting = opened(messages, listOf(sentAtWork, event(10, "agent.tool.called", """{"name":"web"}""")), atWork)
        assertEquals(listOf("m1" to false, "m4" to true), waiting.state.value.messages.map { it.id to it.queued })
        // And the bot can still take it.
        waiting.apply(decode(event(11, "run.steering.claimed", """{"nextMessageSeq":5}""")))
        assertFalse(waiting.state.value.messages.last().queued)

        val taken = opened(messages, listOf(sentAtWork, event(10, "run.steering.claimed", """{"nextMessageSeq":5}""")), atWork)
        assertEquals(listOf(false, false), taken.state.value.messages.map { it.queued })
        // A claim of what came before it is not its own.
        val earlier = opened(messages, listOf(sentAtWork, event(10, "run.steering.claimed", """{"nextMessageSeq":4}""")), atWork)
        assertTrue(earlier.state.value.messages.last().queued)
        // Sent longer ago than the events read: nothing is claimed about it.
        val unknown = opened(messages, listOf(event(10, "agent.tool.called", """{"name":"web"}""")), atWork)
        assertEquals(listOf(false, false), unknown.state.value.messages.map { it.queued })
    }

    @Test
    fun aChatOpenedAfterTheTurnKeepsTheMessageUnderTheReplyItWaitedFor() = runTest {
        val messages = listOf(mine("m1", 1, "Plan a day"), mine("m4", 4, "Make it two days"), bots("m5", 5, "Here is a day"), bots("m6", 6, "Two days it is", "r2"))
        val wrote = event(6, "thread.message.created", """{"role":"bot","messageId":"m5","blocks":[]}""")
        val waited = opened(messages, listOf(sentAtWork, wrote, event(7, "run.completed", "{}"), event(10, "run.completed", "{}", "r2")))
        assertEquals(listOf("m1", "m5", "m4", "m6"), waited.state.value.messages.map { it.id })
        assertFalse(waited.state.value.messages.any { it.queued })

        // Taken first, so the reply answers it.
        val claim = event(6, "run.steering.claimed", """{"nextMessageSeq":5}""")
        val taken = opened(messages, listOf(sentAtWork, claim, wrote.replace("\"seq\":6", "\"seq\":7"), event(10, "run.completed", "{}")))
        assertEquals(listOf("m1", "m4", "m5", "m6"), taken.state.value.messages.map { it.id })
    }

    /** r2 took up m4, so m7, sent during it, is the only message of yours that names r2; m9 started r3. */
    @Test
    fun aMessageSentDuringAFollowUpTurnIsPlacedToo() = runTest {
        fun of(run: String, message: String) = message.replace("\"runId\":\"r1\"", "\"runId\":\"$run\"")
        fun created(seq: Long, id: String, role: String, run: String) = event(seq, "thread.message.created", """{"role":"$role","messageId":"$id","blocks":[]}""", run)
        val messages = listOf(
            mine("m1", 1, "Plan a day"), mine("m4", 2, "Make it two days"), bots("m5", 3, "Here is a day"),
            of("r2", mine("m7", 4, "By train")), bots("m8", 5, "Two days it is", "r2"), of("r3", mine("m9", 6, "Thanks")), bots("m10", 7, "Any time", "r3"),
        )
        val store = opened(
            messages,
            listOf(
                created(1, "m4", "user", "r1"), created(2, "m5", "bot", "r1"), event(3, "run.completed", "{}"),
                event(4, "run.started", "{}", "r2"), created(5, "m7", "user", "r2"), created(6, "m8", "bot", "r2"), event(7, "run.completed", "{}", "r2"),
                created(8, "m9", "user", "r3"), event(9, "run.started", "{}", "r3"), created(10, "m10", "bot", "r3"),
            ),
        )
        assertEquals(listOf("m1", "m5", "m4", "m8", "m7", "m9", "m10"), store.state.value.messages.map { it.id })
    }

    @Test
    fun aLoadWithNothingToPlaceReadsNoEvents() = runTest {
        val server = busyServer(this)
        server.json("/api/app/thread", thread(listOf(mine("m1", 1, "Plan a day"), bots("m2", 2, "Here"))))
        ThreadStore(server.api, target, backgroundScope).load()
        assertTrue(server.paths("/api/app/thread/events").isEmpty())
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
    fun aLoadKeepsAQueuedMessageQueued() = runTest {
        val server = busyServer(this)
        server.json("/api/app/thread", thread(listOf(mine("m1", 1, "Plan a day in Penang"), mine("m4", 4, "Make it two days")), extra = atWork))
        val store = ThreadStore(server.api, target, backgroundScope)
        store.apply(decode(event(10, "run.started", "{}")))
        store.send("Make it two days")
        store.load()
        assertEquals(listOf("m1" to false, "m4" to true), store.state.value.messages.map { it.id to it.queued })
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
        // The app says "Not sent" itself; there is no reason of the server's to add.
        assertNull(failed.sendError)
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
        assertTrue(failed.sendError!!.message.isNotBlank())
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
        assertEquals(LiveRun("r1", "b1", text = "", activity = "Checking", heardSeq = 6), store.state.value.runs.single())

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
        assertTrue(store.state.value.notice?.kind == FailedAction.Kind.STOP)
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

    /** The server leaves out a passage it does not find in its message, and keeps the reply and its comment. */
    @Test
    fun aMessageWhoseQuoteWasDroppedIsNotShownTwiceBeforeItsAnswerIsBack() = runTest {
        val server = FakeThreadServer(this)
        val store = ThreadStore(server.api, target, backgroundScope)
        // No answer to the send yet.
        store.send("Thanks", quotes = listOf(QuotedPassage("m2", "in it", "Good"), QuotedPassage("m2", "not in it", "Why?")))
        assertEquals(1, store.state.value.messages.size)
        val kept = """"replyToMessageId":"m2","replyQuotes":[{"messageId":"m2","quote":"in it","comment":"Good"}]"""
        store.apply(decode(event(11, "thread.message.created", """{"seq":4,"role":"user","messageId":"m4",$kept,"blocks":[{"kind":"text","text":"Good\n\nWhy?\n\nThanks"}]}""")))
        assertEquals(listOf("m4"), store.state.value.messages.map { it.id })
        assertEquals(listOf("in it"), store.state.value.messages.single().quotes.map { it.text })
    }

    @Test
    fun aQuoteTheServerDropsLeavesTheReplyLine() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
        val store = ThreadStore(server.api, target, backgroundScope)
        store.send("Thanks", quotes = listOf(QuotedPassage("m2", "not in it", "Why?")))
        assertEquals("not in it", store.state.value.messages.single().quotes.single().text)
        runCurrent()

        val preview = """"replyToMessageId":"m2","replyPreview":{"role":"bot","text":"Take the early ferry"}"""
        store.apply(decode(event(11, "thread.message.created", """{"seq":4,"role":"user","messageId":"m4",$preview,"blocks":[{"kind":"text","text":"Why?\n\nThanks"}]}""")))
        val message = store.state.value.messages.single()
        assertEquals(ReplyQuote("m2", "Take the early ferry", whole = true), message.reply)
        assertEquals("Why?\n\nThanks", message.plainText)

        // The same after the chat is opened again. A page's card has no line, and a file's is its name.
        fun reply(id: String, seq: Int, preview: String) =
            """{"id":"$id","threadId":"t1","seq":$seq,"role":"user","blocks":[{"kind":"text","text":"Ok"}],"replyToMessageId":"m2","replyPreview":$preview,"createdAt":"2026-12-09T10:00:00.000Z"}"""
        server.json(
            "/api/app/thread",
            FakeThreadServer.thread(
                listOf(
                    reply("m4", 4, """{"role":"bot","text":"Take the early ferry"}"""),
                    reply("m5", 5, """{"role":"bot","text":"Plan","page":true}"""),
                    reply("m6", 6, """{"role":"bot","text":"","attachment":{"kind":"file","artifactId":"a1","mimeType":"application/pdf","name":"Trip.pdf"}}"""),
                    reply("m7", 7, "null"),
                ),
            ),
        )
        val again = ThreadStore(server.api, target, backgroundScope)
        again.load()
        assertEquals(listOf("Take the early ferry", null, "Trip.pdf", null), again.state.value.messages.map { it.reply?.text })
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
        assertEquals(listOf("one", null, null), store.state.value.messages.map { it.reply?.text })
        assertEquals(listOf(emptyList(), listOf("one", "two"), emptyList()), store.state.value.messages.map { m -> m.quotes.map { it.text } })
    }

    @Test
    fun severalQuotesGoWithTheirCommentsAndComeBackWithoutThemInTheText() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
        val store = ThreadStore(server.api, target, backgroundScope)
        val quotes = listOf(QuotedPassage("m2", "the early ferry", "Is it full?"), QuotedPassage("m3", "Areca"))
        assertTrue(store.send("Thanks", ReplyQuote("m9", "x"), quotes = quotes))
        runCurrent()
        val sent = body(server.bodies.single())
        assertEquals("""[{"messageId":"m2","text":"the early ferry","comment":"Is it full?"},{"messageId":"m3","text":"Areca"}]""", sent["replyQuotes"].toString())
        assertFalse("replyToMessageId" in sent || "replyQuote" in sent)

        store.apply(decode(event(11, "thread.message.created", """{"seq":4,"role":"user","messageId":"m4","replyToMessageId":"m2","replyQuote":"the early ferry","replyQuotes":[{"messageId":"m2","quote":"the early ferry","comment":"Is it full?"},{"messageId":"m3","quote":"Areca"}],"blocks":[{"kind":"text","text":"Is it full?\n\nThanks"}]}""")))
        val message = store.state.value.messages.single()
        assertEquals("Thanks", message.plainText)
        assertEquals(quotes, message.quotes)
        assertEquals("> the early ferry\n\nIs it full?\n\n> Areca\n\nThanks", message.copyText)
    }

    @Test
    fun quotesAloneAreAMessage() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":4}""")
        val store = ThreadStore(server.api, target, backgroundScope)
        assertTrue(store.send("", quotes = listOf(QuotedPassage("m2", "the early ferry", "Is it full?"))))
        runCurrent()
        assertFalse("text" in body(server.bodies.single()))
        assertFalse(store.state.value.messages.single().isEmpty)
        store.apply(decode(event(11, "thread.message.created", """{"seq":4,"role":"user","messageId":"m4","replyQuotes":[{"messageId":"m2","quote":"the early ferry","comment":"Is it full?"}],"blocks":[{"kind":"text","text":"Is it full?"}]}""")))
        assertEquals("" to 1, store.state.value.messages.single().let { it.plainText to it.quotes.size })
    }
}
