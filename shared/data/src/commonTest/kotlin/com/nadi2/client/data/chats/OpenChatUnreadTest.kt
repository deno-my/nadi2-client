package com.nadi2.client.data.chats

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.FakeThreadServer
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ThreadStores
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** What counts as unread while a chat is open, with the list loading again before the chat is marked read. */
class OpenChatUnreadTest {
    private val now = Instant.parse("2026-12-28T12:00:00Z")

    /** The app as the home puts it together, on a made-up server: "a" and "b" are in one space, "c" and the snoozed "s" in another. */
    private inner class Home(private val scope: TestScope) {
        val unread = mutableSetOf<String>()
        val reads = mutableListOf<String>()
        var refuses = false

        /** How long the server takes to mark a chat read. */
        var readTakes = 10L

        /** Every number of unread chats that showed. */
        val counts = mutableListOf<Int>()
        private var chatNews = ByteChannel()
        private val news = ByteChannel()
        private val stores = ThreadStores(scope.backgroundScope)
        private var chat: Pair<ChatRow, ThreadStore>? = null

        private fun bot(id: String) =
            """{"id":"$id","spaceId":"s","name":"$id","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":${id in unread},
                "snoozedUntil":${if (id == "s") "\"2026-12-29T01:00:00.000Z\"" else "null"},"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-28T01:00:00Z"}"""

        private fun space(id: String, vararg bots: String) =
            """{"id":"$id","name":"$id","isDefault":true,"hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[${bots.joinToString(",") { bot(it) }}]}"""

        private val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(scope.testScheduler)
            addHandler { request ->
                val events = headersOf(HttpHeaders.ContentType, "text/event-stream")
                val named = (request.body as? TextContent)?.text.orEmpty().substringAfter("\"botId\":\"").substringBefore('"')
                when (request.url.encodedPath.removePrefix("/api/app")) {
                    "/spaces" -> respond("""{"current":{"id":"home","name":"home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[${space("home", "a", "b")},${space("work", "c", "s")}]}""", HttpStatusCode.OK, FakeThreadServer.JSON)
                    "/notifications/events" -> respond(news, HttpStatusCode.OK, events)
                    "/thread/events" -> respond(ByteChannel().also { chatNews = it }, HttpStatusCode.OK, events)
                    "/thread" -> respond(FakeThreadServer.thread(listOf(FakeThreadServer.message("m1", 1, "bot", "Hello", request.url.parameters["botId"]))), HttpStatusCode.OK, FakeThreadServer.JSON)
                    "/thread/read" -> {
                        reads += named
                        delay(readTakes)
                        unread -= named
                        respond("""{"ok":true,"unreadAfterSeq":null}""", HttpStatusCode.OK, FakeThreadServer.JSON)
                    }
                    "/thread/unread" -> if (refuses) respond("""{"code":"INTERNAL","status":500,"message":"Boom"}""", HttpStatusCode.InternalServerError, FakeThreadServer.JSON) else {
                        unread += named
                        respond("""{"ok":true}""", HttpStatusCode.OK, FakeThreadServer.JSON)
                    }
                    else -> respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, FakeThreadServer.JSON)
                }
            }
        }
        private val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)
        val list = ChatListStore({ transport }, scope.backgroundScope)

        fun row(id: String) = list.state.value.list.row(ChatRow.Kind.BOT, id)!!
        fun count(space: String) = list.state.value.list.spaces.first { it.spaceId == space }.unread(now)

        /** Starts the app, with the chat of [id] open and read. */
        fun start(id: String?) {
            scope.backgroundScope.launch { list.state.collect { s -> s.list.unread(now).let { if (counts.lastOrNull() != it) counts += it } } }
            list.start()
            pass(100)
            id?.let(::open)
            pass(2_000)
            counts.clear()
            counts += list.state.value.list.unread(now)
        }

        /** The chat of [id] takes the place of the open one, as in `OpenChat`. A side chat is not [inList]. */
        fun open(id: String?, inList: Boolean = true) {
            chat?.let { (row, store) ->
                stores.leave(store)
                list.closed(row)
            }
            chat = id?.let(::row)?.let { row ->
                val store = stores.open(id) { ThreadStore(Nadi2AppApi(transport), ChatTarget(botId = id), it) }
                list.opened(row)
                if (inList) store.markReadInList = { list.read(row) }
                store.start()
                row to store
            }
        }

        fun inFront(active: Boolean) {
            stores.inFront(active)
            list.inFront(active)
        }

        fun pass(millis: Long) {
            scope.advanceTimeBy(millis)
            scope.runCurrent()
        }

        private var seq = 10

        /** The bot of the open chat "a" replies, and the list hears of it. [shown] is false while the chat's own connection lags. */
        suspend fun reply(shown: Boolean = true) {
            unread += "a"
            seq++
            if (shown) {
                chatNews.writeStringUtf8("event: message\ndata: ${FakeThreadServer.event(seq.toLong(), "thread.message.created", """{"messageId":"m$seq","seq":$seq,"role":"bot","blocks":[{"kind":"text","text":"Ready"}]}""")}\n\n")
                chatNews.flush()
            }
            changed()
        }

        /** The open chat's connection ends, so it connects and loads again. */
        fun chatConnectsAgain() = chatNews.close()

        suspend fun changed() {
            news.writeStringUtf8("data: {\"type\":\"roster\"}\n\n")
            news.flush()
        }
    }

    private fun home(open: String? = "a", test: suspend Home.() -> Unit) = runTest {
        Home(this).apply { start(open) }.test()
    }

    @Test
    fun aReplyInTheOpenChatNeverCounts() = home {
        val before = reads.size
        repeat(3) {
            reply()
            // The list has it by now, and the chat is not marked read yet.
            pass(500)
            assertTrue("a" in unread)
            assertEquals(false, row("a").unread)
        }
        assertEquals(before, reads.size, "one request for them all, once they stop")
        pass(3_000)
        assertEquals(before + 1, reads.size)
        assertEquals(emptySet(), unread)
        assertEquals(listOf(0), counts)
    }

    @Test
    fun otherChatsCountAsBefore() = home {
        unread += listOf("b", "c", "s")
        reply()
        pass(500)
        assertEquals(listOf(1, 1), listOf(count("home"), count("work")), "the snoozed chat waits")
        assertEquals(listOf(true, true, true), listOf("b", "c", "s").map { row(it).unread })
        pass(3_000)
        assertEquals(listOf(0, 2), counts)
    }

    @Test
    fun aReplyCountsWhileTheAppIsNotInFront() = home {
        inFront(false)
        reply()
        pass(500)
        assertEquals(1, count("home"))
        assertTrue(row("a").unread)
        inFront(true)
        assertEquals(0, count("home"))
        pass(3_000)
        assertEquals(listOf(0, 1, 0), counts)
    }

    @Test
    fun aReplyStaysUnreadWhileTheAppIsNotInFront() = home {
        val before = reads.size
        inFront(false)
        repeat(2) {
            reply()
            pass(5_000)
            assertEquals(1, count("home"))
        }
        chatConnectsAgain()
        pass(10_000)
        assertEquals(before, reads.size)
        assertEquals(setOf("a"), unread)
        assertEquals(listOf(0, 1), counts)
    }

    @Test
    fun theOpenChatIsReadAfterThePauseOnceTheAppIsInFrontAgain() = home {
        val before = reads.size
        inFront(false)
        reply()
        pass(5_000)
        inFront(true)
        pass(790)
        assertEquals(before, reads.size)
        pass(3_000)
        assertEquals(before + 1, reads.size)
        assertEquals(emptySet(), unread)
        assertEquals(listOf(0, 1, 0), counts)

        inFront(false)
        inFront(true)
        pass(3_000)
        assertEquals(before + 1, reads.size, "nothing new came")
    }

    @Test
    fun leavingTheAppAgainWithinThePauseReadsWhatWasShown() = home {
        val before = reads.size
        inFront(false)
        reply()
        pass(5_000)
        inFront(true)
        pass(400)
        inFront(false)
        pass(3_000)
        assertEquals(before + 1, reads.size)
        assertEquals(emptySet(), unread)
        reply()
        pass(5_000)
        assertEquals(before + 1, reads.size)
        assertEquals(1, count("home"))
        assertEquals(listOf(0, 1, 0, 1), counts)
    }

    @Test
    fun aChatOpenedWhileTheAppIsNotInFrontIsReadOnceItIs() = home(open = null) {
        inFront(false)
        unread += "a"
        changed()
        pass(500)
        open("a")
        pass(5_000)
        reply()
        pass(5_000)
        assertEquals(emptyList(), reads)
        assertEquals(1, count("home"))
        inFront(true)
        pass(3_000)
        assertEquals(listOf("a"), reads)
        assertEquals(listOf(0, 1, 0), counts)
    }

    @Test
    fun aChatClosedWhileTheAppIsNotInFrontStaysUnread() = home {
        inFront(false)
        reply()
        pass(5_000)
        open("b")
        pass(5_000)
        inFront(true)
        pass(3_000)
        assertEquals(setOf("a"), unread)
        assertEquals(1, count("home"))
    }

    @Test
    fun theOpenChatIsMarkedReadOrUnreadByHandWhileTheAppIsNotInFront() = home {
        inFront(false)
        reply()
        pass(5_000)
        assertIs<Nadi2Result.Success<Unit>>(list.setUnread(row("a"), false))
        assertEquals(emptySet(), unread)
        assertEquals(0, count("home"))

        reply()
        assertIs<Nadi2Result.Success<Unit>>(list.setUnread(row("a"), true))
        val before = reads.size
        inFront(true)
        pass(5_000)
        assertEquals(before, reads.size)
        assertEquals(1, count("home"))
    }

    @Test
    fun aChatThatIsInNoListFollowsTheSameRules() = home(open = null) {
        open("a", inList = false)
        pass(2_000)
        val before = reads.size
        reply()
        pass(400)
        inFront(false)
        pass(3_000)
        assertEquals(before + 1, reads.size, "it was shown before the person left")
        reply()
        pass(5_000)
        assertEquals(before + 1, reads.size)
        inFront(true)
        pass(3_000)
        assertEquals(before + 2, reads.size)
    }

    @Test
    fun theOpenChatMarkedAsUnreadStaysSoUntilItIsOpenedAgainOrMarkedRead() = home {
        val before = reads.size
        reply()
        pass(500)
        // Within the pause before the reply marks the chat read.
        assertIs<Nadi2Result.Success<Unit>>(list.setUnread(row("a"), true))
        pass(3_000)
        reply()
        pass(3_000)
        inFront(false)
        inFront(true)
        pass(3_000)
        assertEquals(1, count("home"))
        assertEquals(before, reads.size)

        list.chosen(row("a"))
        pass(1_000)
        assertEquals(0, count("home"))
        assertEquals(emptySet(), unread)

        list.setUnread(row("a"), true)
        list.setUnread(row("a"), false)
        reply()
        pass(500)
        assertEquals(0, count("home"), "news does not count any more")

        list.setUnread(row("a"), true)
        open("b")
        pass(3_000)
        assertEquals(1, count("home"), "leaving does not read it")
        open("a")
        pass(3_000)
        assertEquals(0, count("home"))
        assertEquals(emptySet(), unread)
    }

    @Test
    fun closingAChatOrGoingToAnotherWithinThePauseShowsNothingUnread() {
        for (next in listOf(null, "b")) for (after in listOf(0L, 100, 350, 790, 805, 1_000)) home {
            readTakes = 200
            reply()
            pass(after)
            open(next)
            pass(5_000)
            assertEquals(listOf(0), counts, "$next after $after ms")
            assertEquals(emptySet(), unread, "$next after $after ms")
        }
    }

    @Test
    fun leavingTheAppWithinThePauseShowsNothingUnread() {
        for (after in listOf(0L, 100, 350, 790, 805, 1_000)) home {
            readTakes = 200
            reply()
            pass(after)
            inFront(false)
            pass(5_000)
            assertEquals(listOf(0), counts, "after $after ms")
            assertEquals(emptySet(), unread, "after $after ms")
        }
    }

    /** The list can hear of a reply before the chat does. Closed in between, the person never saw it. */
    @Test
    fun aReplyTheChatDidNotShowIsUnreadOnceItIsClosed() = home {
        reply(shown = false)
        pass(500)
        assertEquals(0, count("home"))
        open(null)
        pass(3_000)
        assertEquals(1, count("home"))
        assertEquals(setOf("a"), unread)
    }

    @Test
    fun aChatOpenedUnreadCountsUntilItIsRead() = home(open = null) {
        unread += "a"
        changed()
        pass(500)
        assertEquals(1, count("home"))
        readTakes = 400
        open("a")
        assertEquals(1, count("home"))
        pass(3_000)
        reply()
        pass(3_000)
        assertEquals(listOf(0, 1, 0), counts)
    }

    @Test
    fun markedUnreadHereAndReadElsewhereItIsAsAnyOpenChat() = home {
        list.setUnread(row("a"), true)
        unread.clear()
        changed()
        pass(500)
        assertEquals(0, count("home"))
        reply()
        pass(500)
        assertEquals(0, count("home"))
        pass(3_000)
        assertEquals(emptySet(), unread)
    }

    @Test
    fun aRefusedMarkAsUnreadLeavesTheChatRead() = home {
        refuses = true
        assertIs<Nadi2Result.Failure>(list.setUnread(row("a"), true))
        assertEquals(0, count("home"))
        reply()
        pass(500)
        assertEquals(0, count("home"))
        pass(3_000)
        assertEquals(emptySet(), unread)
    }
}
