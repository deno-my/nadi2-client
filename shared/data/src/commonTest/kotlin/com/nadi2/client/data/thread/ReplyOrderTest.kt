package com.nadi2.client.data.thread

import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.api.UploadedFile
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.offline.MemoryOfflineDisk
import com.nadi2.client.data.offline.OfflineStore
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.thread.FakeThreadServer.Companion.decode
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.close
import io.ktor.utils.io.errors.IOException
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * A reply shows under the message it answers. The places, ids and times are those of a chat where it
 * did not: the server makes a run a few milliseconds before the message that starts it.
 */
class ReplyOrderTest {
    private val bot = ChatTarget(botId = "b1")
    private val group = ChatTarget(groupId = "g1")

    private val runAt = "2026-12-26T12:57:53.049Z"
    private val askedAt = "2026-12-26T12:57:53.055Z"
    private val laterAt = "2026-12-26T12:58:10.000Z"

    private val picture = """{"kind":"image","artifactId":"a1","name":"beach.png","mimeType":"image/png"}"""

    private fun text(words: String) = """{"kind":"text","text":"$words"}"""

    private fun row(id: String, seq: Long, role: String, run: String?, at: String, blocks: String = text(id), botId: String = "b1") =
        """{"id":"$id","threadId":"t1","seq":$seq,"role":"$role","blocks":[$blocks],${if (role == "bot") "\"botId\":\"$botId\"," else ""}${run?.let { "\"runId\":\"$it\"," }.orEmpty()}"createdAt":"$at"}"""

    private val before = row("before", 6616, "bot", "r0", "2026-12-26T12:40:00.000Z")
    private val ask = row("ask", 6617, "user", "r1", askedAt)
    private val reply = row("reply", 6618, "bot", "r1", laterAt)

    private fun run(id: String, status: String = "running", botId: String = "b1", at: String = runAt) =
        """{"id":"$id","taskId":"k1","botId":"$botId","threadId":"t1","status":"$status","trigger":"user","createdAt":"$at"}"""

    private fun thread(vararg rows: String, cursor: Long, runs: List<String> = emptyList(), older: Long? = null) =
        FakeThreadServer.thread(rows.toList(), cursor = cursor, olderCursor = older, extra = ""","activeRuns":[${runs.joinToString(",")}]""")

    private fun event(seq: Long, type: String, run: String? = "r1", payload: String = "{}", botId: String = "b1") =
        """{"id":"e$seq","spaceId":"s","threadId":"t1","botId":"$botId","seq":$seq,"type":"$type",${run?.let { "\"runId\":\"$it\"," }.orEmpty()}"createdAt":"$laterAt","payload":$payload}"""

    /** The server gives a person's message its place, and names every run it went to when it started them or they are a group's. */
    private fun asked(seq: Long, id: String = "ask", place: Long = 6617, run: String = "r1", runs: List<String>? = null, blocks: String = text(id)) =
        event(seq, "thread.message.created", run, """{"messageId":"$id","seq":$place,"role":"user","blocks":[$blocks]${runs?.let { r -> ""","runIds":[${r.joinToString(",") { "\"$it\"" }}]""" }.orEmpty()}}""")

    /** A bot's message comes without its place. */
    private fun wrote(seq: Long, id: String = "reply", run: String = "r1", botId: String = "b1") =
        event(seq, "thread.message.created", run, """{"messageId":"$id","role":"bot","blocks":[${text(id)}]}""", botId)

    private fun started(seq: Long, run: String = "r1", botId: String = "b1") = event(seq, "run.started", run, """{"trigger":"user"}""", botId)
    private fun ended(seq: Long, run: String = "r1") = event(seq, "run.completed", run)
    private fun claimed(seq: Long, before: Long, run: String = "r1") = event(seq, "run.steering.claimed", run, """{"steeringIds":["s1"],"nextMessageSeq":$before}""")

    private val ThreadStore.order get() = state.value.messages.map { it.plainText.ifEmpty { it.id } }
    private val ThreadStore.waiting get() = state.value.messages.filter { it.queued }.map { it.plainText }

    private fun ThreadStore.hear(vararg events: String) = events.forEach { apply(decode(it)) }

    /** A server with the chat as it stands, and what happened in it so far. */
    private fun TestScope.server(now: String, vararg past: String) = FakeThreadServer(this).also {
        it.past = past.toList()
        it.json("/api/app/thread", now)
        it.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":6617,"runIds":["r1"]}""")
    }

    private suspend fun TestScope.opened(now: String, vararg past: String) = ThreadStore(server(now, *past).api, bot, backgroundScope).also { it.load() }

    // The message that starts a run.

    @Test
    fun openedDuringTheRunTheReplyIsUnderItsMessage() = runTest {
        val store = opened(thread(before, ask, cursor = 902, runs = listOf(run("r1"))), asked(901, runs = listOf("r1")), started(902))
        assertEquals(emptyList(), store.waiting, "nothing waits: the bot is on it")
        store.hear(wrote(903))
        assertEquals(listOf("before", "ask", "reply"), store.order)
        store.hear(ended(904))
        assertEquals(listOf("before", "ask", "reply"), store.order)
    }

    @Test
    fun openedBeforeTheServerHasStartedTheRunToo() = runTest {
        val store = opened(thread(before, ask, cursor = 901, runs = listOf(run("r1", "queued"))), asked(901, runs = listOf("r1")))
        assertEquals(emptyList(), store.waiting)
        store.hear(started(902), wrote(903), ended(904))
        assertEquals(listOf("before", "ask", "reply"), store.order)
    }

    @Test
    fun openedAfterThePartOfTheReplyThatIsSavedToo() = runTest {
        val store = opened(thread(before, ask, reply, cursor = 903, runs = listOf(run("r1"))), asked(901, runs = listOf("r1")), started(902), wrote(903))
        assertEquals(listOf("before", "ask", "reply"), store.order)
        store.hear(wrote(904, "more"), ended(905))
        assertEquals(listOf("before", "ask", "reply", "more"), store.order)
    }

    /** The chat loads while the app has the message only as the one it is sending. */
    @Test
    fun loadedBetweenTheSendAndTheServersCopy() = runTest {
        val server = server(thread(before, cursor = 900))
        val store = ThreadStore(server.api, bot, backgroundScope)
        store.load()
        store.send("ask")
        runCurrent()
        server.past = listOf(asked(901, runs = listOf("r1")), started(902))
        server.json("/api/app/thread", thread(before, ask, cursor = 902, runs = listOf(run("r1"))))
        store.load()
        store.hear(asked(901, runs = listOf("r1")), started(902), wrote(903), ended(904))
        assertEquals(listOf("before", "ask", "reply"), store.order)
    }

    /** One that did not reach the server at first goes out again, after which the app loads the chat by itself. */
    @Test
    fun sentAgainAfterTheConnectionWasLost() = runTest {
        val server = server(thread(before, cursor = 900))
        val store = ThreadStore(server.api, bot, backgroundScope)
        store.start()
        runCurrent()
        server.routes["/api/app/thread/send"] = { throw IOException("offline") }
        store.send("ask")
        runCurrent()
        assertTrue(store.state.value.messages.last().unreached)

        server.past = listOf(asked(901, runs = listOf("r1")), started(902))
        server.json("/api/app/thread", thread(before, ask, cursor = 902, runs = listOf(run("r1"))))
        server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":6617,"runIds":["r1"]}""")
        store.online()
        advanceTimeBy(10_000)
        runCurrent()
        for (event in listOf(asked(901, runs = listOf("r1")), started(902), wrote(903), ended(904))) server.send(event)
        runCurrent()
        assertEquals(listOf("before", "ask", "reply"), store.order)
        store.stop()
    }

    @Test
    fun reconnectedDuringTheRun() = runTest {
        val server = server(thread(before, cursor = 900))
        val store = ThreadStore(server.api, bot, backgroundScope)
        store.start()
        runCurrent()
        // The connection drops, and another device sends the message meanwhile.
        server.past = listOf(asked(901, runs = listOf("r1")), started(902))
        server.json("/api/app/thread", thread(before, ask, cursor = 902, runs = listOf(run("r1"))))
        server.json("/api/app/thread/head", """{"threadId":"t1","cursor":902}""")
        val old = server.stream
        server.stream = ByteChannel()
        old.close()
        advanceTimeBy(5_000)
        runCurrent()
        for (event in listOf(asked(901, runs = listOf("r1")), started(902), wrote(903), ended(904))) server.send(event)
        runCurrent()
        assertEquals(listOf("before", "ask", "reply"), store.order)
        store.stop()
    }

    @Test
    fun withoutALoadInWhateverOrderTheNewsComes() = runTest {
        val message = asked(901, runs = listOf("r1"))
        val orders = mapOf(
            "as the server sends it" to listOf(message, started(902), wrote(903), ended(904)),
            "the run heard of before the message" to listOf(started(902), message, wrote(903), ended(904)),
            "the reply saved after the run ends" to listOf(message, started(902), ended(903), wrote(904)),
        )
        for ((name, events) in orders) {
            for (answered in listOf(true, false)) {
                val server = server(thread(before, cursor = 900))
                val answer = ByteChannel()
                if (!answered) server.routes["/api/app/thread/send"] = { respond(answer, HttpStatusCode.OK, FakeThreadServer.JSON) }
                val store = ThreadStore(server.api, bot, backgroundScope)
                store.load()
                store.send("ask")
                runCurrent()
                store.hear(*events.toTypedArray())
                assertEquals(listOf("before", "ask", "reply"), store.order, "$name, the send answered: $answered")
                if (!answered) {
                    answer.writeStringUtf8("""{"taskId":"k1","runId":"r1","seq":6617,"runIds":["r1"]}""")
                    answer.close()
                    runCurrent()
                    assertEquals(listOf("before", "ask", "reply"), store.order, "$name, the send answered late")
                }
                assertEquals(emptyList(), store.waiting, name)

                // From another device.
                val other = opened(thread(before, cursor = 900))
                other.hear(*events.toTypedArray())
                assertEquals(listOf("before", "ask", "reply"), other.order, "$name, sent elsewhere")
            }
        }
    }

    /** The answer to the first message comes after the one to the second, which joined the same run. */
    @Test
    fun theFirstOfTwoAnsweredLast() = runTest {
        val server = server(thread(before, cursor = 900))
        val answer = ByteChannel()
        var sends = 0
        server.routes["/api/app/thread/send"] = {
            if (sends++ == 0) respond(answer, HttpStatusCode.OK, FakeThreadServer.JSON)
            else respond("""{"taskId":"k1","runId":"r1","seq":6618,"runIds":["r1"]}""", HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        val store = ThreadStore(server.api, bot, backgroundScope)
        store.load()
        store.send("ask")
        runCurrent()
        store.send("more")
        runCurrent()
        answer.writeStringUtf8("""{"taskId":"k1","runId":"r1","seq":6617,"runIds":["r1"]}""")
        answer.close()
        runCurrent()
        store.hear(asked(901, runs = listOf("r1")), asked(902, "more", 6618), started(903))
        assertEquals(listOf("more"), store.waiting)
        store.hear(wrote(904))
        assertEquals(listOf("before", "ask", "reply", "more"), store.order)
    }

    @Test
    fun aMessageWithAPicture() = runTest {
        val blocks = "$picture,${text("ask")}"
        val server = server(thread(before, cursor = 900))
        val files = ComposerFiles(bot, backgroundScope, { _, _, _, _, _ -> Nadi2Result.Success(UploadedFile("a1", "", "", 0)) }, limits = { AttachmentLimits() })
        val store = ThreadStore(server.api, bot, backgroundScope, files = files)
        store.load()
        files.add(listOf(AttachmentFile("beach.png", "image/png", BytesUploadBody(ByteArray(10)))))
        runCurrent()
        store.send("ask")
        runCurrent()
        server.past = listOf(asked(901, runs = listOf("r1"), blocks = blocks), started(902))
        server.json("/api/app/thread", thread(before, row("ask", 6617, "user", "r1", askedAt, blocks), cursor = 902, runs = listOf(run("r1"))))
        store.load()
        store.hear(asked(901, runs = listOf("r1"), blocks = blocks), started(902), wrote(903), ended(904))
        assertEquals(listOf("before", "ask", "reply"), store.order)
    }

    @Test
    fun aChatKeptOnTheDevice() = runTest {
        val disk = MemoryOfflineDisk { Instant.parse(laterAt).toEpochMilliseconds() }
        val kept = OfflineStore(
            disk, InMemoryLocalPreferences(), "https://example.test", "t", backgroundScope, readUser = { "aina" },
            now = { Instant.parse(laterAt) }, maxBytes = OfflineStore.MAX_BYTES, work = StandardTestDispatcher(testScheduler),
        ).also { it.start() }
        val now = thread(before, ask, cursor = 902, runs = listOf(run("r1")))
        val past = arrayOf(asked(901, runs = listOf("r1")), started(902))
        val first = ThreadStore(server(now, *past).api, bot, backgroundScope, kept = kept.chat("bot:b1"))
        first.start()
        advanceTimeBy(20_000)
        first.stop()
        advanceTimeBy(20_000)

        val server = server(now, *past)
        val store = ThreadStore(server.api, bot, backgroundScope, kept = kept.chat("bot:b1"))
        store.start()
        advanceTimeBy(20_000)
        server.send(wrote(903))
        server.send(ended(904))
        advanceTimeBy(5_000)
        assertEquals(listOf("before", "ask", "reply"), store.order)
        store.stop()
    }

    /** The app took the message for one sent during the run, with the reply over it. */
    @Test
    fun aWrongOrderOnTheScreenIsRightAfterALoad() = runTest {
        val server = server(thread(before, cursor = 900))
        val store = ThreadStore(server.api, bot, backgroundScope)
        store.load()
        store.hear(event(901, "run.started"), asked(902), wrote(903), ended(904))
        assertEquals(listOf("before", "reply", "ask"), store.order)
        server.past = listOf(asked(901, runs = listOf("r1")), started(902), wrote(903), ended(904))
        server.json("/api/app/thread", thread(before, ask, reply, cursor = 904))
        store.load()
        assertEquals(listOf("before", "ask", "reply"), store.order)
    }

    // The answer to a bot's question.

    @Test
    fun whatTheBotSaysToATypedAnswerIsUnderIt() = runTest {
        for (answerFirst in listOf(true, false)) {
            val server = server(thread(before, cursor = 900))
            val store = ThreadStore(server.api, bot, backgroundScope)
            store.load()
            store.send("ask")
            runCurrent()
            store.hear(asked(901, runs = listOf("r1")), started(902), wrote(903, "which"), event(904, "run.waiting_input"))
            server.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":6619,"runIds":["r1"]}""")
            store.send("this")
            if (answerFirst) runCurrent()
            store.hear(asked(905, "this", 6619, runs = listOf("r1")))
            runCurrent()
            assertEquals(emptyList(), store.waiting)
            store.hear(started(906), wrote(907), ended(908))
            assertEquals(listOf("before", "ask", "which", "this", "reply"), store.order, "the send answered before the event: $answerFirst")
        }
    }

    @Test
    fun whatTheBotSaysToATypedAnswerIsUnderItAfterALoadToo() = runTest {
        val store = opened(
            thread(before, ask, row("which", 6618, "bot", "r1", laterAt), row("this", 6619, "user", "r1", laterAt), cursor = 906, runs = listOf(run("r1"))),
            asked(901, runs = listOf("r1")), started(902), wrote(903, "which"), event(904, "run.waiting_input"), asked(905, "this", 6619, runs = listOf("r1")), started(906),
        )
        store.hear(wrote(907), ended(908))
        assertEquals(listOf("before", "ask", "which", "this", "reply"), store.order)
    }

    // Two bots.

    /** Bot b1 works on r0; the message starts r2 of the idle b2. */
    @Test
    fun aGroupBotsReplyIsUnderTheMessageThatStartedItWhileAnotherBotWrites() = runTest {
        for (runs in listOf(listOf("r2"), listOf("r0", "r2"))) {
            val server = server(thread(cursor = 900, runs = listOf(run("r0"))))
            server.json("/api/app/thread/send", """{"taskId":"k1","runId":"${runs.first()}","seq":6617,"runIds":[${runs.joinToString(",") { "\"$it\"" }}]}""")
            val store = ThreadStore(server.api, group, backgroundScope)
            store.load()
            store.send("ask")
            runCurrent()
            val news = arrayOf(asked(901, run = runs.first(), runs = runs), started(902, "r2", "b2"), wrote(903, "reply", "r2", "b2"), wrote(904, "other", "r0"))
            store.hear(*news)
            assertEquals(listOf("ask", "reply", "other"), store.order, "sent to $runs")

            // And in a chat opened now.
            val rows = arrayOf(row("ask", 6617, "user", runs.first(), askedAt), row("reply", 6618, "bot", "r2", laterAt, botId = "b2"), row("other", 6619, "bot", "r0", laterAt))
            val again = ThreadStore(server(thread(*rows, cursor = 904, runs = listOf(run("r0"), run("r2", botId = "b2"))), started(890, "r0"), *news).api, group, backgroundScope)
            again.load()
            assertEquals(listOf("ask", "reply", "other"), again.order, "opened later, sent to $runs")
        }
    }

    @Test
    fun aMessageToTwoBotsAtWorkStaysUnderWhatBothWroteBeforeTheyTookIt() = runTest {
        val news = arrayOf(asked(901, run = "r0", runs = listOf("r0", "r1")), wrote(902, "one", "r0"), wrote(903, "two", "r1"), claimed(904, 6620, "r0"), wrote(905, "answer", "r0"))
        val store = ThreadStore(server(thread(cursor = 900, runs = listOf(run("r0"), run("r1")))).api, group, backgroundScope)
        store.load()
        store.hear(*news)
        assertEquals(listOf("one", "two", "ask", "answer"), store.order)
        assertEquals(emptyList(), store.waiting, "one of them has it")
        store.hear(wrote(906, "three", "r1"))
        assertEquals(listOf("one", "two", "ask", "answer", "three"), store.order, "its answer stays under it")
    }

    // A message really sent while the bot works.

    private val more = row("more", 6618, "user", "r1", laterAt)

    @Test
    fun sentWhileTheBotWorksItGoesUnderTheReplyAlsoAfterALoad() = runTest {
        val past = arrayOf(asked(901, runs = listOf("r1")), started(902), asked(903, "more", 6618), asked(904, "last", 6619))
        val store = opened(thread(before, ask, more, row("last", 6619, "user", "r1", laterAt), cursor = 904, runs = listOf(run("r1"))), *past)
        assertEquals(listOf("more", "last"), store.waiting)
        store.hear(wrote(905))
        assertEquals(listOf("before", "ask", "reply", "more", "last"), store.order)
        store.hear(ended(906))
        assertEquals(emptyList(), store.waiting)

        val again = opened(thread(before, ask, more, row("last", 6619, "user", "r1", laterAt), row("reply", 6620, "bot", "r1", laterAt), cursor = 906), *past, wrote(905), ended(906))
        assertEquals(listOf("before", "ask", "reply", "more", "last"), again.order)
    }

    /** The message that started the run is on an older page, so the one sent during it is the first that names it. */
    @Test
    fun sentWhileTheBotWorksWithTheFirstMessageOnAnOlderPage() = runTest {
        val server = server(thread(more, cursor = 903, runs = listOf(run("r1")), older = 6618), asked(901, runs = listOf("r1")), started(902), asked(903, "more", 6618))
        server.json("/api/app/thread/messages", """{"threadId":"t1","olderCursor":null,"messages":[$before,$ask]}""")
        val store = ThreadStore(server.api, bot, backgroundScope)
        store.load()
        assertEquals(listOf("more"), store.waiting)
        store.hear(wrote(904))
        store.loadOlder()
        assertEquals(listOf("before", "ask", "reply", "more"), store.order)
    }

    /** A new bot's introduction, and a reply tried again, are started by no message, so one sent before they begin came during them. */
    @Test
    fun sentBeforeARunBeginsThatNoMessageStarted() = runTest {
        val intro = run("r1", "queued").replace(""""trigger":"user"""", """"trigger":"created"""")
        val store = opened(thread(ask, cursor = 901, runs = listOf(intro)), asked(901))
        assertEquals(listOf("ask"), store.waiting)
        val begun = event(902, "run.started", payload = """{"trigger":"created"}""")
        store.hear(begun, wrote(903), ended(904))
        assertEquals(listOf("reply", "ask"), store.order)

        val server = server(thread(before, cursor = 900))
        server.json("/api/app/thread/retry", """{"runId":"r1"}""")
        val again = ThreadStore(server.api, bot, backgroundScope)
        again.load()
        again.hear(event(901, "run.failed", "r0", """{"error":"Connection error.","retryable":true}"""))
        again.retry("r0")
        again.hear(asked(902))
        assertEquals(listOf("ask"), again.waiting)
    }

    /** What the server still tells begins with the message: nothing says whether the run was there before it. */
    @Test
    fun withNothingToTellByItKeepsTheServersOrder() = runTest {
        val store = opened(thread(more, cursor = 1005, runs = listOf(run("r1")), older = 6618), asked(1000, "more", 6618), event(1005, "agent.tool.called", payload = """{"name":"web"}"""))
        assertEquals(emptyList(), store.waiting)
        store.hear(wrote(1006))
        assertEquals(listOf("more", "reply"), store.order)
        assertFalse(store.state.value.messages.any { it.belowId != null })
    }
}
