package com.nadi2.client.data.thread

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * The web app's bot-to-bot conversation (packages/core peer-messages.test.ts and
 * peer-history.test.ts), case for case, and what its view needs on top.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PeerHistoryTest {
    private fun message(id: String, at: String, blocks: String, runId: String? = null, botId: String? = null) = ChatMessage.from(
        id = id, seq = 1, role = "bot", blocks = Json.parseToJsonElement("[$blocks]").jsonArray.toList(), createdAt = at, runId = runId, botId = botId,
    )

    private fun sent(text: String, to: String = "b_2", name: String = "Analyst") =
        """{"kind":"bot_message_sent","toBotId":"$to","toBotName":"$name","text":${JsonPrimitive(text)}}"""

    private fun received(text: String, from: String = "b_2", name: String = "Analyst", intent: String? = null) =
        """{"kind":"bot_message_received","fromBotId":"$from","fromBotName":"$name","text":${JsonPrimitive(text)}${intent?.let { ""","intent":"$it"""" }.orEmpty()}}"""

    private fun said(text: String) = """{"kind":"text","text":${JsonPrimitive(text)}}"""

    private val file = """{"kind":"file","artifactId":"art-1","name":"report.csv","mimeType":"text/csv","size":4096}"""
    private val picture = """{"kind":"image","artifactId":"art-2","name":"chart.png","mimeType":"image/png"}"""
    private val video = """{"kind":"file","artifactId":"art-3","name":"walk.mp4","mimeType":"video/mp4","size":9000}"""
    private val chart = """{"kind":"chart","name":"Results","spec":{},"data":[]}"""
    private val products = """{"kind":"products","items":[{"title":"Kettle"}]}"""
    private val page = """{"kind":"page","pageId":"page-1","version":1,"title":"Results"}"""

    private val sentToAnalyst = message("m_1", "2026-08-25T10:00:00.000Z", sent("chart q3"))
    private val replyFromAnalyst = message("m_2", "2026-08-25T10:01:00.000Z", received("done"))
    private val plainText = message("m_3", "2026-08-25T10:02:00.000Z", said("hello"))
    private val exchange = listOf(sentToAnalyst, replyFromAnalyst, plainText)

    private fun List<PeerMessage>.brief() = map { (if (it.sent) "> " else "< ") + it.text }

    // What the bots said.

    @Test
    fun readsBothDirectionsOutOfTheThread() {
        val messages = peerMessagesFrom(exchange)
        assertEquals(listOf("> chart q3", "< done"), messages.brief())
        assertEquals(listOf("Analyst", "Analyst"), messages.map { it.peerBotName })
    }

    @Test
    fun groupsAnExchangeWithOnePeerIntoASingleConversation() {
        val conversation = peerConversations(exchange).single()
        assertEquals("Analyst", conversation.peerBotName)
        assertEquals(2, conversation.messages.size)
    }

    @Test
    fun ordersConversationsByMostRecentActivity() {
        val older = message("m_0", "2026-08-24T09:00:00.000Z", sent("look into it", "b_3", "Scout"))
        assertEquals(listOf("Analyst", "Scout"), peerConversations(listOf(older) + exchange).map { it.peerBotName })
    }

    @Test
    fun findsNothingInAThreadWithNoPeerTraffic() {
        assertEquals(emptyList(), peerConversations(listOf(plainText)))
    }

    @Test
    fun aRenamedBotShowsItsNewestNameForTheWholeConversation() {
        val renamed = message("m_4", "2026-08-25T10:03:00.000Z", received("more", name = "Data desk"))
        val conversation = peerConversations(exchange + renamed).single()
        assertEquals("Data desk", conversation.peerBotName)
        assertEquals(3, conversation.messages.size)
    }

    @Test
    fun twoBotsOfOneNameStayApart() {
        val twin = message("m_4", "2026-08-25T10:03:00.000Z", received("I am the other one", from = "b_9"))
        assertEquals(listOf("b_9", "b_2"), peerConversations(exchange + twin).map { it.peerBotId })
    }

    @Test
    fun aMessageToSeveralBotsIsInEachConversation() {
        val both = message("m_1", "2026-08-25T10:00:00.000Z", sent("one") + "," + sent("two", "b_3", "Scout"))
        assertEquals(mapOf("b_2" to listOf("> one"), "b_3" to listOf("> two")), peerConversations(listOf(both)).associate { it.peerBotId to it.messages.brief() })
    }

    @Test
    fun filesAndPicturesComeWithAReceivedMessageOnly() {
        val got = message("m_1", "2026-08-25T10:00:00.000Z", listOf(received("here"), file, picture, video, page).joinToString(","))
        assertEquals(listOf("report.csv", "chart.png", "walk.mp4"), peerMessagesFrom(listOf(got)).single().parts.map { (it as? MessagePart.File)?.name ?: (it as MessagePart.Image).name })
        val gave = message("m_2", "2026-08-25T10:00:00.000Z", listOf(sent("here"), file).joinToString(","))
        assertEquals(emptyList(), peerMessagesFrom(listOf(gave)).single().parts)
    }

    @Test
    fun aReplyFoldedInTheChatIsThisBotsSideOfTheConversation() {
        val messages = listOf(
            message("wake", "2026-08-25T10:00:00.000Z", received("Compare the three", intent = "request"), runId = "r1"),
            message("work", "2026-08-25T10:01:00.000Z", """{"kind":"steps","steps":[{"label":"Shell","count":1}]}""", runId = "r1"),
            message("reply", "2026-08-25T10:02:00.000Z", listOf(said("First"), chart, products, page, picture, file, said("Last")).joinToString(","), runId = "r1"),
        )
        val conversation = peerConversations(messages).single()
        assertEquals(listOf("< Compare the three", "> First\nLast"), conversation.messages.brief())
        assertEquals(
            listOf(MessagePart.Chart::class, MessagePart.Products::class, MessagePart.Page::class, MessagePart.Image::class, MessagePart.File::class),
            conversation.messages.last().parts.map { it::class },
        )
    }

    @Test
    fun aReplySentBackWordForWordIsThereOnce() {
        val messages = listOf(
            message("wake", "2026-08-25T10:00:00.000Z", received("Which one?", intent = "question"), runId = "r1"),
            message("reply", "2026-08-25T10:01:00.000Z", said("The second."), runId = "r1"),
            message("echo", "2026-08-25T10:02:00.000Z", sent("The second."), runId = "r1"),
        )
        assertEquals(listOf("< Which one?", "> The second."), peerMessagesFrom(messages).brief())
    }

    @Test
    fun whatTheBotTellsThePersonAboutAnAnswerIsNoPartOfIt() {
        val messages = listOf(
            message("ask", "2026-08-25T10:00:00.000Z", sent("Is it up?"), runId = "r0"),
            message("answer", "2026-08-25T10:01:00.000Z", received("It is up.", intent = "result"), runId = "r1"),
            message("relay", "2026-08-25T10:02:00.000Z", said("Analyst says it is up."), runId = "r1"),
        )
        assertEquals(listOf("> Is it up?", "< It is up."), peerMessagesFrom(messages).brief())
    }

    @Test
    fun messagesOfOneMomentKeepTheirOrder() {
        val at = "2026-08-25T10:00:00.000Z"
        assertEquals(listOf("> a", "< b", "> c"), peerMessagesFrom(listOf(message("m1", at, sent("a")), message("m2", at, received("b")), message("m3", at, sent("c")))).brief())
    }

    // Reading the whole chat.

    private fun history(older: Long?, vararg messages: ChatMessage) = Nadi2Result.Success(PeerHistoryPage(messages.toList(), older))

    @Test
    fun collectsPaginatedMessagesInChronologicalPageOrder() = runTest {
        val asked = mutableListOf<Long?>()
        val all = loadPeerHistory { before ->
            asked += before
            if (before == null) history(2, replyFromAnalyst) else history(null, sentToAnalyst)
        }
        assertEquals(listOf("m_1", "m_2"), all.getOrNull()?.map { it.id })
        assertEquals(listOf(null, 2L), asked)
    }

    @Test
    fun aPageThatNeverAnswersFailsBeforeTheWholeHistoryIsLate() = runTest {
        val result = loadPeerHistory(pageTimeout = 100, totalTimeout = 1_000) { awaitCancellation() }
        assertTrue((result as Nadi2Result.Failure).error is Nadi2Error.Network)
        assertEquals(100, currentTime)
    }

    @Test
    fun theWholeHistoryHasALimitOfItsOwn() = runTest {
        var older = 100L
        val result = loadPeerHistory(pageTimeout = 1_000, totalTimeout = 2_500) {
            delay(900)
            history(--older, sentToAnalyst)
        }
        assertTrue(result is Nadi2Result.Failure)
        assertEquals(2_500, currentTime)
    }

    @Test
    fun aServerThatRepeatsItsCursorDoesNotKeepItReading() = runTest {
        var pages = 0
        loadPeerHistory {
            pages++
            history(2, sentToAnalyst)
        }
        assertEquals(2, pages)
    }

    @Test
    fun aPageThatFailsFailsTheWholeRead() = runTest {
        val error = Nadi2Error.Http(500, "No")
        assertEquals(Nadi2Result.Failure(error), loadPeerHistory { before -> if (before == null) history(2, replyFromAnalyst) else Nadi2Result.Failure(error) })
    }

    @Test
    fun closingTheViewStopsAPageOnItsWay() = runTest {
        var stopped = false
        val reading = launch {
            loadPeerHistory {
                try {
                    awaitCancellation()
                } finally {
                    stopped = true
                }
            }
        }
        runCurrent()
        reading.cancel()
        runCurrent()
        assertTrue(stopped)
    }

    // What the view shows.

    private fun turn(seq: Long, text: String = "Turn $seq", id: String = "t$seq") = PeerMessage(
        id, sent = seq % 2 == 1L, "b_2", "Analyst", text, Instant.fromEpochSeconds(1_800_000_000 + seq), seq = seq,
    )

    private fun turns(range: LongRange) = range.map { turn(it) }

    /** The server's pages of [said], at most [size] messages each, and what was asked of it. */
    private class Exchange(var said: List<PeerMessage>, val size: Int = 50) {
        val asked = mutableListOf<Long?>()
        var error: Nadi2Error? = null
        /** Pages before this answer only once it is complete. */
        var gate: CompletableDeferred<Unit>? = null
        /** Pages that end at these hold nothing, and name the next. */
        var empty: Map<Long, Long?> = emptyMap()

        suspend fun page(before: Long?): Nadi2Result<PeerMessagePage> {
            asked += before
            gate?.await()
            error?.let { return Nadi2Result.Failure(it) }
            if (before in empty) return Nadi2Result.Success(PeerMessagePage(emptyList(), empty[before]))
            val below = said.filter { before == null || it.seq < before }
            val page = below.takeLast(size)
            return Nadi2Result.Success(PeerMessagePage(page, page.firstOrNull()?.seq?.takeIf { page.size < below.size }))
        }
    }

    private fun Exchange.chat() = PeerChat("b1", "b_2", ::page)

    private val PeerChat.seqs: List<Long> get() = state.value.conversation?.messages.orEmpty().map { it.seq }

    @Test
    fun itOpensWithOneRequestForTheNewestPage() = runTest {
        val server = FakeThreadServer(this)
        server.json(
            "/api/app/thread/peer-messages",
            """{"peerBotName":"Data desk","olderCursor":7,"messages":[
                {"messageId":"m7","seq":7,"direction":"received","peerBotId":"b_2","peerBotName":"Analyst","text":"Compare","createdAt":"2026-08-25T10:07:00.000Z","blocks":[$file,$picture]},
                {"messageId":"m8","seq":8,"direction":"sent","peerBotId":"b_2","peerBotName":"Data desk","text":"Here","createdAt":"2026-08-25T10:08:00.000Z","blocks":[${said("Here")},$chart,$products,$page]}]}""",
        )
        val chat = ThreadStore(server.api, ChatTarget(botId = "b1"), backgroundScope).peerChat("b1", "b_2")
        assertEquals(PeerChatState(loading = true, loaded = false), chat.state.value)
        chat.load()

        assertEquals(listOf("botId=b1&peerBotId=b_2"), server.paths("/api/app/thread/peer-messages").map { it.url.encodedQuery })
        assertEquals(emptyList(), server.paths("/api/app/thread/messages"))
        val state = chat.state.value
        assertEquals(listOf("< Compare", "> Here"), state.conversation?.messages?.brief())
        assertEquals("Data desk", state.conversation?.peerBotName)
        assertEquals(listOf(MessagePart.File::class, MessagePart.Image::class), state.conversation?.messages?.first()?.parts?.map { it::class })
        assertEquals(listOf(MessagePart.Chart::class, MessagePart.Products::class, MessagePart.Page::class), state.conversation?.messages?.last()?.parts?.map { it::class })
        assertTrue(state.loaded && state.hasOlder)
        assertFalse(state.loading || state.failed)
        chat.loadOlder()
        assertEquals("botId=b1&peerBotId=b_2&before=7", server.paths("/api/app/thread/peer-messages").last().url.encodedQuery)
    }

    @Test
    fun olderPagesComeOneAtATimeUntilTheFirstMessage() = runTest {
        val server = Exchange(turns(1L..120))
        val chat = server.chat()
        chat.load()
        assertEquals((71L..120).toList(), chat.seqs)
        chat.loadOlder()
        assertEquals((21L..120).toList(), chat.seqs)
        assertTrue(chat.state.value.hasOlder)
        chat.loadOlder()
        assertEquals((1L..120).toList(), chat.seqs)
        assertFalse(chat.state.value.hasOlder)
        chat.loadOlder()
        assertEquals(listOf(null, 71L, 21L), server.asked)
    }

    @Test
    fun onlyOneLoadOfOlderMessagesRunsAtATime() = runTest {
        val server = Exchange(turns(1L..200))
        val chat = server.chat()
        chat.load()
        val gate = CompletableDeferred<Unit>().also { server.gate = it }
        repeat(3) { launch { chat.loadOlder() } }
        runCurrent()
        assertEquals(listOf(null, 151L), server.asked)
        assertTrue(chat.state.value.loadingOlder)
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf(null, 151L), server.asked)
        assertEquals((101L..200).toList(), chat.seqs)
        assertFalse(chat.state.value.loadingOlder)
    }

    @Test
    fun anEmptyPageWithACursorIsPassedOver() = runTest {
        val server = Exchange(turns(1L..10) + turns(1_001L..1_050)).apply { empty = mapOf(1_001L to 800L, 800L to 400L) }
        val chat = server.chat()
        chat.load()
        chat.loadOlder()
        assertEquals(listOf(null, 1_001L, 800L, 400L), server.asked)
        assertEquals((1L..10) + (1_001L..1_050), chat.seqs)
        assertFalse(chat.state.value.hasOlder)
    }

    @Test
    fun aLongStretchOfEmptyPagesIsReadInParts() = runTest {
        val server = Exchange(turns(1L..10) + turns(1_001L..1_050)).apply { empty = (1_001L downTo 987L).associateWith { it - 1 } }
        val chat = server.chat()
        chat.load()
        chat.loadOlder()
        assertEquals(11, server.asked.size)
        assertTrue(chat.state.value.hasOlder)
        assertEquals((1_001L..1_050).toList(), chat.seqs)
        // It goes on from where it was.
        chat.loadOlder()
        assertEquals((1L..10) + (1_001L..1_050), chat.seqs)
        assertEquals(server.asked.distinct(), server.asked)
    }

    @Test
    fun anEmptyNewestPageIsNoConversationYet() = runTest {
        val server = Exchange(turns(1L..3)).apply { empty = mapOf(null to 900L, 900L to 500L).mapKeys { it.key ?: NEWEST } }
        val chat = PeerChat("b1", "b_2") { before -> server.page(before ?: NEWEST) }
        chat.load()
        assertEquals(listOf<Long?>(NEWEST, 900L, 500L), server.asked)
        assertEquals((1L..3).toList(), chat.seqs)
    }

    @Test
    fun aNewMessageReadsTheNewestPageOnlyAndKeepsTheOlderOnes() = runTest {
        val server = Exchange(turns(1L..120))
        val chat = server.chat()
        chat.load()
        chat.loadOlder()
        server.asked.clear()
        // One came, and one shown before was changed.
        server.said = turns(1L..119) + turn(120, "Changed") + turn(121)
        chat.load()
        assertEquals(listOf<Long?>(null), server.asked)
        assertEquals((21L..121).toList(), chat.seqs)
        assertEquals("Changed", chat.state.value.conversation?.messages?.first { it.seq == 120L }?.text)
        chat.loadOlder()
        assertEquals((1L..121).toList(), chat.seqs)
    }

    @Test
    fun aGapLongerThanAPageIsReadToo() = runTest {
        val server = Exchange(turns(1L..100))
        val chat = server.chat()
        chat.load()
        server.said = turns(1L..230)
        server.asked.clear()
        chat.load()
        assertEquals(listOf(null, 181L, 131L), server.asked)
        assertEquals((51L..230).toList(), chat.seqs)
        assertTrue(chat.state.value.hasOlder)
    }

    @Test
    fun aGapThatCannotBeReadShowsNothingWithAHole() = runTest {
        val server = Exchange(turns(1L..100))
        var fails = true
        val chat = PeerChat("b1", "b_2") { before -> if (before == 181L && fails) Nadi2Result.Failure(Nadi2Error.Http(500, "No")) else server.page(before) }
        chat.load()
        server.said = turns(1L..230)
        chat.load()
        assertEquals((51L..100).toList(), chat.seqs)
        assertTrue(chat.state.value.failed)
        fails = false
        chat.retry()
        assertEquals((51L..230).toList(), chat.seqs)
        assertFalse(chat.state.value.failed)
    }

    @Test
    fun messagesOfOverlappingPagesAreThereOnce() = runTest {
        val answers = mapOf(
            null to PeerMessagePage(turns(5L..8), 5),
            5L to PeerMessagePage(turns(3L..6), 3),
        )
        val chat = PeerChat("b1", "b_2") { before -> Nadi2Result.Success(answers.getValue(before)) }
        chat.load()
        chat.loadOlder()
        assertEquals((3L..8).toList(), chat.seqs)
        chat.load()
        assertEquals((3L..8).toList(), chat.seqs)
    }

    @Test
    fun severalOfOneStoredMessageAllStay() = runTest {
        val twice = listOf(turn(4, "One", "m4"), turn(4, "Two", "m4"))
        val server = Exchange(turns(1L..3) + twice, size = 2)
        val chat = server.chat()
        chat.load()
        chat.load()
        assertEquals(listOf("One", "Two"), chat.state.value.conversation?.messages?.map { it.text })
        chat.loadOlder()
        assertEquals(listOf(2L, 3L, 4L, 4L), chat.seqs)
    }

    @Test
    fun entriesThatShareAStoredMessageAreToldApartWherePagesOverlap() = runTest {
        // One stored message with four entries, two of them word for word the same.
        val four = listOf("One", "Same", "Same", "Four").map { turn(4, it, "m4") }
        val answers = mapOf(null to PeerMessagePage(four.drop(2) + turn(5), 4), 4L to PeerMessagePage(listOf(turn(3)) + four, null))
        val chat = PeerChat("b1", "b_2") { before -> Nadi2Result.Success(answers.getValue(before)) }
        chat.load()
        chat.loadOlder()
        assertEquals(listOf("Turn 3", "One", "Four", "Same", "Same", "Turn 5").sorted(), chat.state.value.conversation?.messages.orEmpty().map { it.text }.sorted())
    }

    @Test
    fun aNewMessageWithSeveralEntriesAddsThemAllOnce() = runTest {
        val server = Exchange(turns(1L..60))
        val chat = server.chat()
        chat.load()
        server.said = turns(1L..60) + listOf("Same", "Same", "Other").map { turn(61, it, "m61") }
        repeat(2) { chat.load() }
        assertEquals(listOf("Same", "Same", "Other"), chat.state.value.conversation?.messages.orEmpty().filter { it.seq == 61L }.map { it.text })
        chat.loadOlder()
        assertEquals(63, chat.seqs.size)
    }

    @Test
    fun aChatClearedMeanwhileIsEmpty() = runTest {
        val server = Exchange(turns(1L..80))
        val chat = server.chat()
        chat.load()
        server.said = emptyList()
        chat.load()
        assertEquals(PeerChatState(loading = false, loaded = true), chat.state.value)
    }

    @Test
    fun aFailedLoadOfOlderMessagesKeepsWhatIsShownUntilItIsTriedAgain() = runTest {
        val server = Exchange(turns(1L..80))
        val chat = server.chat()
        chat.load()
        server.error = Nadi2Error.Http(500, "No")
        chat.loadOlder()
        assertEquals((31L..80).toList(), chat.seqs)
        val state = chat.state.value
        assertTrue(state.olderFailed && state.hasOlder)
        assertFalse(state.failed || state.loadingOlder)
        server.error = null
        server.asked.clear()
        chat.retry()
        assertEquals(listOf<Long?>(31L), server.asked)
        assertEquals((1L..80).toList(), chat.seqs)
        assertFalse(chat.state.value.olderFailed)
    }

    @Test
    fun aFailedRefreshKeepsWhatIsShown() = runTest {
        val server = Exchange(turns(1L..1))
        val chat = server.chat()
        chat.load()
        val shown = chat.state.value.conversation
        server.error = Nadi2Error.Network("offline")
        chat.load()
        assertEquals(PeerChatState(loading = false, loaded = true, shown, failed = true), chat.state.value)
        server.error = null
        server.said = turns(1L..2)
        chat.retry()
        assertEquals(listOf(1L, 2L), chat.seqs)
        assertFalse(chat.state.value.failed)
    }

    @Test
    fun aFirstLoadThatFailsHasNothingToShowUntilItIsTriedAgain() = runTest {
        val server = Exchange(emptyList()).apply { error = Nadi2Error.Http(404, "Not found") }
        val chat = server.chat()
        chat.load()
        assertEquals(PeerChatState(loading = false, loaded = false, failed = true), chat.state.value)
        server.error = null
        val gate = CompletableDeferred<Unit>().also { server.gate = it }
        val again = launch { chat.retry() }
        runCurrent()
        assertTrue(chat.state.value.loading)
        gate.complete(Unit)
        again.join()
        // Read, and the bots have not talked.
        assertEquals(PeerChatState(loading = false, loaded = true), chat.state.value)
    }

    @Test
    fun aPageThatNeverAnswersFails() = runTest {
        val result = peerPageInTime { awaitCancellation() }
        assertTrue((result as Nadi2Result.Failure).error is Nadi2Error.Network)
        assertEquals(15_000, currentTime)
    }

    @Test
    fun closingTheViewWhileItLoadsLeavesNothingLoading() = runTest {
        val server = Exchange(turns(1L..80))
        val chat = server.chat()
        chat.load()
        server.gate = CompletableDeferred()
        val older = launch { chat.loadOlder() }
        runCurrent()
        assertTrue(chat.state.value.loadingOlder)
        older.cancel()
        runCurrent()
        assertFalse(chat.state.value.loadingOlder || chat.state.value.olderFailed)
        // Opened again, it goes on.
        server.gate = null
        chat.loadOlder()
        assertEquals((1L..80).toList(), chat.seqs)
    }

    @Test
    fun aGroupsWholeChatIsReadAndOnlyTheBotsOwnExchangeShows() = runTest {
        val server = FakeThreadServer(this)
        fun body(id: String, seq: Long, bot: String, text: String, older: Long?) =
            """{"threadId":"t1","olderCursor":$older,"messages":[{"id":"$id","threadId":"t1","seq":$seq,"role":"bot","botId":"$bot","createdAt":"2026-08-25T10:0$seq:00.000Z","blocks":[${sent(text)}]}]}"""
        server.routes["/api/app/thread/messages"] = { request ->
            respond(if (request.url.parameters["before"] == null) body("m2", 2, "two", "from two", 2) else body("m1", 1, "one", "from one", null), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        val store = ThreadStore(server.api, ChatTarget(groupId = "g1"), backgroundScope)
        suspend fun read(botId: String?) = store.peerChat(botId, "b_2").also { it.load() }.state.value
        assertEquals(listOf("> from one"), read("one").conversation?.messages?.brief())
        assertEquals(listOf("groupId=g1&includePeerRuns=true", "groupId=g1&before=2&includePeerRuns=true"), server.paths("/api/app/thread/messages").map { it.url.encodedQuery })
        assertEquals(listOf("> from one", "> from two"), read(null).conversation?.messages?.brief())
        assertNull(read("three").conversation)
        assertFalse(read("one").hasOlder)
        assertEquals(emptyList(), server.paths("/api/app/thread/peer-messages"))
    }

    @Test
    fun itReadsAgainForNewMessagesBetweenBotsAndOnceTheChatIsBack() = runTest {
        val server = Exchange(turns(1L..80))
        fun reads() = server.asked.size
        val chat = server.chat()
        val thread = MutableStateFlow(ThreadState(messages = listOf(sentToAnalyst), live = true))
        backgroundScope.launch { chat.follow(thread) }
        runCurrent()
        assertEquals(1, reads())
        // Not for what the bot tells the person.
        thread.value = thread.value.copy(messages = listOf(sentToAnalyst, plainText))
        runCurrent()
        assertEquals(1, reads())
        thread.value = thread.value.copy(messages = listOf(sentToAnalyst, plainText, replyFromAnalyst))
        runCurrent()
        assertEquals(2, reads())
        // A reply in a run another bot started, whose receipt is not loaded.
        thread.value = thread.value.copy(messages = thread.value.messages + message("m_9", "2026-08-25T10:05:00.000Z", said("Done"), runId = "peer"), runTriggers = mapOf("peer" to PEER_RUN_TRIGGER))
        runCurrent()
        assertEquals(3, reads())

        fun reconnect() {
            thread.value = thread.value.copy(live = false)
            runCurrent()
            thread.value = thread.value.copy(live = true)
            runCurrent()
        }
        reconnect()
        assertEquals(3, reads(), "nothing was missed")
        server.error = Nadi2Error.Network("offline")
        chat.load()
        chat.loadOlder()
        assertEquals(5, reads())
        server.error = null
        reconnect()
        assertEquals(listOf(null, 31L), server.asked.drop(5), "both failed while the chat was away")
        assertEquals((1L..80).toList(), chat.seqs)
    }

    @Test
    fun aRefusedSessionIsToldAsTheChatTellsIt() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/peer-messages", """{"error":{"code":"UNAUTHORIZED","message":"No"}}""", HttpStatusCode.Unauthorized)
        var refused = 0
        val chat = ThreadStore(server.api, ChatTarget(botId = "b1"), backgroundScope, onSessionRefused = { refused++ }).peerChat("b1", "b_2")
        chat.load()
        assertEquals(1, refused)
        assertTrue(chat.state.value.failed)
    }

    private companion object {
        const val NEWEST = Long.MAX_VALUE
    }
}
