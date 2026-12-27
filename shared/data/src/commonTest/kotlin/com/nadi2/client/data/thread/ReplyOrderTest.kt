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
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * The chat shows sent messages in the server's order, however the app came to know of them. The
 * places, ids and times are those of two chats where it did not.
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

    private fun event(seq: Long, type: String, run: String? = "r1", payload: String = "{}", botId: String = "b1", at: String = laterAt) =
        """{"id":"e$seq","spaceId":"s","threadId":"t1","botId":"$botId","seq":$seq,"type":"$type",${run?.let { "\"runId\":\"$it\"," }.orEmpty()}"createdAt":"$at","payload":$payload}"""

    /** The server gives a person's message its place, and names every run it went to when it started them or they are a group's. */
    private fun asked(seq: Long, id: String = "ask", place: Long = 6617, run: String = "r1", runs: List<String>? = null, blocks: String = text(id), at: String = laterAt) =
        event(seq, "thread.message.created", run, at = at, payload = """{"messageId":"$id","seq":$place,"role":"user","blocks":[$blocks]${runs?.let { r -> ""","runIds":[${r.joinToString(",") { "\"$it\"" }}]""" }.orEmpty()}}""")

    /** A bot's message comes without its place. */
    private fun wrote(seq: Long, id: String = "reply", run: String = "r1", botId: String = "b1", at: String = laterAt) =
        event(seq, "thread.message.created", run, """{"messageId":"$id","role":"bot","blocks":[${text(id)}]}""", botId, at)

    private fun started(seq: Long, run: String = "r1", botId: String = "b1") = event(seq, "run.started", run, """{"trigger":"user"}""", botId)
    private fun ended(seq: Long, run: String = "r1") = event(seq, "run.completed", run)
    private fun claimed(seq: Long, before: Long, run: String = "r1") = event(seq, "run.steering.claimed", run, """{"steeringIds":["s1"],"nextMessageSeq":$before}""")

    private val ThreadStore.order get() = state.value.messages.map { it.plainText.ifEmpty { it.id } }

    private fun ThreadStore.hear(vararg events: String) = events.forEach { apply(decode(it)) }

    /** A server with the chat as it stands, and what happened in it so far. */
    private fun TestScope.server(now: String, vararg past: String) = FakeThreadServer(this).also {
        it.past = past.toList()
        it.json("/api/app/thread", now)
        it.json("/api/app/thread/send", """{"taskId":"k1","runId":"r1","seq":6617,"runIds":["r1"]}""")
    }

    private suspend fun TestScope.opened(now: String, vararg past: String) = ThreadStore(server(now, *past).api, bot, backgroundScope).also { it.load() }

    private fun TestScope.keptStore() = OfflineStore(
        MemoryOfflineDisk { Instant.parse(laterAt).toEpochMilliseconds() }, InMemoryLocalPreferences(), "https://example.test", "t", backgroundScope, readUser = { "aina" },
        now = { Instant.parse(laterAt) }, maxBytes = OfflineStore.MAX_BYTES, work = StandardTestDispatcher(testScheduler),
    ).also { it.start() }

    // The chat of 26 December: two messages sent while the bot worked on run A, with one from another bot between them.

    private val peer = """{"kind":"bot_message_received","fromBotId":"b9","fromBotName":"Ops","text":"Build 16 is out"}"""

    /** What happened, in the order the server told it. Run B waited behind A, and C answered what came during A. */
    private val told = listOf(
        "continue" to asked(901, "continue", 6742, "rA", at = "2026-12-26T15:55:28.561Z"),
        "from another bot" to asked(902, "from another bot", 6743, "rB", listOf("rB"), peer, at = "2026-12-26T15:56:03.234Z"),
        "mac app" to asked(903, "mac app", 6744, "rB", at = "2026-12-26T15:56:22.189Z"),
        "file 1" to wrote(904, "file 1", "rA", at = "2026-12-26T15:56:43.004Z"),
        "file 2" to wrote(905, "file 2", "rA", at = "2026-12-26T15:56:43.006Z"),
        "file 3" to wrote(906, "file 3", "rA", at = "2026-12-26T15:56:43.009Z"),
        "final" to wrote(907, "final", "rA", at = "2026-12-26T15:56:46.511Z"),
        null to ended(908, "rA"),
        null to started(909, "rC"),
        "answer 1" to wrote(910, "answer 1", "rC", at = "2026-12-26T15:57:54.003Z"),
        "answer 2" to wrote(911, "answer 2", "rC", at = "2026-12-26T15:58:12.004Z"),
        null to ended(912, "rC"),
    )
    private val inOrder = told.mapNotNull { it.first }

    /** As the server stores them. There is no 6750: a message that does not show has it. */
    private val stored = listOf(
        row("continue", 6742, "user", "rA", "2026-12-26T15:55:28.559Z"),
        row("from another bot", 6743, "user", "rB", "2026-12-26T15:56:03.232Z", peer),
        row("mac app", 6744, "user", "rB", "2026-12-26T15:56:22.187Z"),
        row("file 1", 6745, "bot", "rA", "2026-12-26T15:56:43.000Z"),
        row("file 2", 6746, "bot", "rA", "2026-12-26T15:56:43.000Z"),
        row("file 3", 6747, "bot", "rA", "2026-12-26T15:56:43.000Z"),
        row("final", 6748, "bot", "rA", "2026-12-26T15:56:46.507Z"),
        row("answer 1", 6749, "bot", "rC", "2026-12-26T15:57:54.000Z"),
        row("answer 2", 6751, "bot", "rC", "2026-12-26T15:58:12.000Z"),
    )
    private val begun = event(890, "run.started", "rA", """{"trigger":"user"}""")

    /** The chat as the server gives it after the first [count] things in [told]. */
    private fun chatAfter(count: Int): String {
        val at = 900L + count
        val runs = listOfNotNull(
            run("rA", at = "2026-12-26T15:54:50.000Z").takeIf { count < 8 },
            run("rB", "queued", at = "2026-12-26T15:56:03.230Z").takeIf { count in 2..7 },
            run("rC", if (count < 9) "queued" else "running", at = "2026-12-26T15:56:46.528Z").takeIf { count in 8..11 },
        )
        return thread(*stored.take(told.take(count).count { it.first != null }).toTypedArray(), cursor = at, runs = runs)
    }

    private fun pastAfter(count: Int) = listOf(begun) + told.take(count).map { it.second }

    /** The messages shown follow the server's times. */
    private fun ThreadStore.assertInTimeOrder(how: String) {
        val times = state.value.messages.map { it.createdAt!! }
        assertEquals(times.sorted(), times, how)
    }

    /** Hears the rest of [told], with the order right at each step. */
    private fun ThreadStore.hearFrom(count: Int, how: String) {
        for (at in count..<told.size) {
            hear(told[at].second)
            assertEquals(inOrder.take(told.take(at + 1).count { it.first != null }), order, "$how, after event ${901 + at}")
            assertInTimeOrder("$how, after event ${901 + at}")
        }
    }

    @Test
    fun whatIsSentWhileABotWorksStaysWhereItWasSent() = runTest {
        for (answered in listOf(true, false)) {
            val server = server(chatAfter(0), begun)
            val answers = ArrayList<ByteChannel>()
            val takes = listOf("""{"taskId":"k1","runId":"rA","seq":6742}""", """{"taskId":"k1","runId":"rB","seq":6744}""")
            server.routes["/api/app/thread/send"] = {
                if (answered) respond(takes[server.paths("/api/app/thread/send").size - 1], HttpStatusCode.OK, FakeThreadServer.JSON)
                else respond(ByteChannel().also(answers::add), HttpStatusCode.OK, FakeThreadServer.JSON)
            }
            val how = "the sends answered before their events: $answered"
            val store = ThreadStore(server.api, bot, backgroundScope)
            store.load()
            store.send("continue")
            runCurrent()
            store.hear(told[0].second, told[1].second)
            store.send("mac app")
            runCurrent()
            assertEquals(inOrder.take(3), store.order, how)
            store.hearFrom(2, how)
            answers.zip(takes).forEach { (answer, body) ->
                answer.writeStringUtf8(body)
                answer.close()
            }
            runCurrent()
            assertEquals(inOrder, store.order, how)

            server.past = pastAfter(told.size)
            server.json("/api/app/thread", chatAfter(told.size))
            store.load()
            assertEquals(inOrder, store.order, "$how, loaded after")
            store.assertInTimeOrder("$how, loaded after")

            val reopened = opened(chatAfter(told.size), *pastAfter(told.size).toTypedArray())
            assertEquals(inOrder, reopened.order, "$how, opened again")
            assertEquals(stored.size, reopened.state.value.messages.size)
            reopened.assertInTimeOrder("$how, opened again")
        }
    }

    @Test
    fun theSameFromAnotherDevice() = runTest {
        opened(chatAfter(0), begun).hearFrom(0, "sent elsewhere")
    }

    @Test
    fun theSameOpenedOrLoadedAgainAtAnyMoment() = runTest {
        for (count in 0..told.size) {
            val shown = inOrder.take(told.take(count).count { it.first != null })
            val store = opened(chatAfter(count), *pastAfter(count).toTypedArray())
            assertEquals(shown, store.order, "opened after $count")
            store.hearFrom(count, "opened after $count")

            val server = server(chatAfter(0), begun)
            val again = ThreadStore(server.api, bot, backgroundScope)
            again.load()
            told.take(count).forEach { again.hear(it.second) }
            server.past = pastAfter(count)
            server.json("/api/app/thread", chatAfter(count))
            again.load()
            assertEquals(shown, again.order, "loaded again after $count")
            again.hearFrom(count, "loaded again after $count")
        }
    }

    /** The connection drops after [told] of 3 things. What was missed is in the page, and the stream tells it again. */
    @Test
    fun theSameAfterAReconnect() = runTest {
        for (back in listOf(3, 6, told.size)) {
            val server = server(chatAfter(0), begun)
            val store = ThreadStore(server.api, bot, backgroundScope)
            store.start()
            runCurrent()
            told.take(3).forEach { server.send(it.second) }
            runCurrent()
            server.past = pastAfter(back)
            server.json("/api/app/thread", chatAfter(back))
            server.json("/api/app/thread/head", """{"threadId":"t1","cursor":${900 + back}}""")
            val old = server.stream
            server.stream = ByteChannel()
            old.close()
            advanceTimeBy(5_000)
            runCurrent()
            told.drop(3).forEach { server.send(it.second) }
            runCurrent()
            assertEquals(inOrder, store.order, "back after $back")
            store.stop()
        }
    }

    @Test
    fun theSameFromTheDevicesCopy() = runTest {
        val kept = keptStore()
        val first = ThreadStore(server(chatAfter(0), begun).also { it.stream = ByteChannel() }.api, bot, backgroundScope, kept = kept.chat("bot:b1"))
        first.start()
        advanceTimeBy(20_000)
        first.hearFrom(0, "with a copy kept")
        first.stop()
        advanceTimeBy(20_000)

        val offline = FakeThreadServer(this)
        offline.routes["/api/app/thread"] = { throw IOException("offline") }
        val store = ThreadStore(offline.api, bot, backgroundScope, kept = kept.chat("bot:b1"))
        store.start()
        advanceTimeBy(2_000)
        assertEquals(inOrder, store.order)
        store.stop()
    }

    @Test
    fun theSameWithTheFirstMessagesOnAnOlderPage() = runTest {
        for (split in 1..<stored.size) {
            val server = server(thread(*stored.drop(split).toTypedArray(), cursor = 912, older = 6742L + split), *pastAfter(told.size).toTypedArray())
            server.json("/api/app/thread/messages", """{"threadId":"t1","olderCursor":null,"messages":[${stored.take(split).joinToString(",")}]}""")
            val store = ThreadStore(server.api, bot, backgroundScope)
            store.load()
            store.loadOlder()
            assertEquals(inOrder, store.order, "split at $split")
        }
    }

    /** More was missed than the newest page has. The stream tells of a bot's message without its place, so it waits for its page. */
    @Test
    fun aMissedMessageOlderThanTheNewestPageIsNotPutAtTheEnd() = runTest {
        val server = server(chatAfter(3), *pastAfter(3).toTypedArray())
        val store = ThreadStore(server.api, bot, backgroundScope)
        store.load()
        server.past = pastAfter(told.size)
        server.json("/api/app/thread", thread(*stored.drop(6).toTypedArray(), cursor = 912, older = 6748))
        server.json("/api/app/thread/messages", """{"threadId":"t1","olderCursor":null,"messages":[${stored.take(6).joinToString(",")}]}""")
        store.load()
        told.drop(3).forEach { store.hear(it.second) }
        assertEquals("answer 2", store.order.last())
        store.loadOlder()
        assertEquals(inOrder, store.order)
    }

    // Times. The place is given under a lock, the time by the clock of whichever process writes the message.

    private fun at(second: Int) = "2026-12-26T12:58:${second.toString().padStart(2, '0')}.000Z"

    @Test
    fun theServersTimeDecidesAndThePlaceBetweenEqualTimes() = runTest {
        val rows = listOf(row("one", 1, "user", "r1", at(10)), row("three", 2, "user", "r1", at(12)), row("two", 3, "bot", "r1", at(11)), row("four", 4, "bot", "r1", at(12)))
        val shown = listOf("one", "two", "three", "four")
        assertEquals(shown, opened(thread(*rows.toTypedArray(), cursor = 904)).order)

        // Also across two pages.
        val server = server(thread(*rows.drop(2).toTypedArray(), cursor = 904, older = 3))
        server.json("/api/app/thread/messages", """{"threadId":"t1","olderCursor":null,"messages":[${rows.take(2).joinToString(",")}]}""")
        val store = ThreadStore(server.api, bot, backgroundScope)
        store.load()
        store.loadOlder()
        assertEquals(shown, store.order)
    }

    /**
     * An event's time is not its message's. That of a message which starts a run is when the server began on it, and
     * a reply can have been saved while it waited for its turn. So it stays under the reply, and a load tells the time.
     */
    @Test
    fun aLiveMessageIsNotPutAboveTheOnesBeforeItByTheTimeOfItsEvent() = runTest {
        for (trueTime in listOf(at(21), at(19))) {
            val server = server(thread(ask, cursor = 900))
            val store = ThreadStore(server.api, bot, backgroundScope)
            store.start()
            runCurrent()
            server.send(wrote(901, at = at(20)))
            server.send(asked(902, "more", 6619, at = at(18)))
            runCurrent()
            assertEquals(listOf("ask", "reply", "more"), store.order)
            server.json("/api/app/thread", thread(ask, row("reply", 6618, "bot", "r1", at(20)), row("more", 6619, "user", "r1", trueTime), cursor = 902))
            advanceTimeBy(5_000)
            runCurrent()
            assertEquals(if (trueTime == at(21)) listOf("ask", "reply", "more") else listOf("ask", "more", "reply"), store.order, "really at $trueTime")
            store.assertInTimeOrder("really at $trueTime")
            // Told again by the stream it keeps the time the page gave.
            server.send(asked(902, "more", 6619, at = at(18)))
            runCurrent()
            assertEquals(Instant.parse(trueTime), store.state.value.messages.single { it.id == "more" }.createdAt)
            store.stop()
        }
    }

    /** The clock here is years ahead of the server's. */
    @Test
    fun theClockOfTheDeviceOrdersNoSentMessage() = runTest {
        val long = "2020-01-01T00:00:0"
        val server = server(thread(row("before", 6616, "bot", "r0", "${long}1.000Z"), cursor = 900))
        val store = ThreadStore(server.api, bot, backgroundScope)
        store.load()
        store.send("ask")
        runCurrent()
        store.hear(asked(901, runs = listOf("r1"), at = "${long}2.000Z"), wrote(902, at = "${long}3.000Z"))
        assertEquals(listOf("before", "ask", "reply"), store.order)
        assertEquals(Instant.parse("${long}2.000Z"), store.state.value.messages[1].createdAt)
        // One not sent is last, whatever the clock says.
        server.routes["/api/app/thread/send"] = { throw IOException("offline") }
        store.send("later")
        runCurrent()
        store.hear(wrote(903, "more", at = "${long}4.000Z"))
        assertEquals(listOf("before", "ask", "reply", "more", "later"), store.order)
    }

    @Test
    fun aLoadReadsNoEvents() = runTest {
        val server = server(chatAfter(3), *pastAfter(3).toTypedArray())
        ThreadStore(server.api, bot, backgroundScope).load()
        assertEquals(emptyList(), server.paths("/api/app/thread/events"))
    }

    // The message that starts a run.

    @Test
    fun openedDuringTheRunTheReplyIsUnderItsMessage() = runTest {
        val store = opened(thread(before, ask, cursor = 902, runs = listOf(run("r1"))), asked(901, runs = listOf("r1")), started(902))
        store.hear(wrote(903))
        assertEquals(listOf("before", "ask", "reply"), store.order)
        store.hear(ended(904))
        assertEquals(listOf("before", "ask", "reply"), store.order)
    }

    @Test
    fun openedBeforeTheServerHasStartedTheRunToo() = runTest {
        val store = opened(thread(before, ask, cursor = 901, runs = listOf(run("r1", "queued"))), asked(901, runs = listOf("r1")))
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
        store.hear(wrote(904))
        assertEquals(listOf("before", "ask", "more", "reply"), store.order)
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
        val kept = keptStore()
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

    /** The run was there before the message, as far as the app was told. */
    @Test
    fun aRunHeardOfBeforeItsMessageAndThenALoad() = runTest {
        val server = server(thread(before, cursor = 900))
        val store = ThreadStore(server.api, bot, backgroundScope)
        store.load()
        store.hear(event(901, "run.started"), asked(902), wrote(903), ended(904))
        assertEquals(listOf("before", "ask", "reply"), store.order)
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
    fun aMessageToTwoBotsAtWorkStaysAboveWhatBothWrite() = runTest {
        val news = arrayOf(asked(901, run = "r0", runs = listOf("r0", "r1")), wrote(902, "one", "r0"), wrote(903, "two", "r1", "b2"), claimed(904, 6620, "r0"), wrote(905, "answer", "r0"), wrote(906, "three", "r1", "b2"))
        val at = listOf(run("r0"), run("r1", botId = "b2"))
        val store = ThreadStore(server(thread(cursor = 900, runs = at)).api, group, backgroundScope)
        store.load()
        store.hear(*news)
        val shown = listOf("ask", "one", "two", "answer", "three")
        assertEquals(shown, store.order)

        val rows = shown.mapIndexed { i, id -> if (i == 0) row(id, 6617, "user", "r0", askedAt) else row(id, 6617L + i, "bot", if (i % 2 == 1) "r0" else "r1", laterAt) }
        val again = ThreadStore(server(thread(*rows.toTypedArray(), cursor = 906, runs = at), started(890, "r0"), started(891, "r1", "b2"), *news).api, group, backgroundScope)
        again.load()
        assertEquals(shown, again.order)
    }

    // A message sent while the bot works, or before a run that no message starts.

    private val more = row("more", 6618, "user", "r1", laterAt)

    @Test
    fun severalSentDuringOneReplyStayAboveItAlsoAfterALoad() = runTest {
        val past = arrayOf(asked(901, runs = listOf("r1")), started(902), asked(903, "more", 6618), asked(904, "last", 6619))
        val last = row("last", 6619, "user", "r1", laterAt)
        val shown = listOf("before", "ask", "more", "last", "reply")
        val store = opened(thread(before, ask, more, last, cursor = 904, runs = listOf(run("r1"))), *past)
        store.hear(wrote(905))
        assertEquals(shown, store.order)
        store.hear(ended(906))
        assertEquals(shown, store.order)

        val again = opened(thread(before, ask, more, last, row("reply", 6620, "bot", "r1", laterAt), cursor = 906), *past, wrote(905), ended(906))
        assertEquals(shown, again.order)
    }

    /** A new bot's introduction is started by no message. */
    @Test
    fun sentBeforeABotIntroducesItself() = runTest {
        val intro = run("r1", "queued").replace(""""trigger":"user"""", """"trigger":"created"""")
        val store = opened(thread(ask, cursor = 901, runs = listOf(intro)), asked(901))
        store.hear(event(902, "run.started", payload = """{"trigger":"created"}"""), wrote(903), ended(904))
        assertEquals(listOf("ask", "reply"), store.order)
    }
}
