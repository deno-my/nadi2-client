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

    @Test
    fun asksForTheChatWithOtherBotsRunsPageByPage() = runTest {
        val server = FakeThreadServer(this)
        fun body(id: String, seq: Long, blocks: String, older: Long?) =
            """{"threadId":"t1","olderCursor":$older,"messages":[{"id":"$id","threadId":"t1","seq":$seq,"role":"bot","botId":"b1","createdAt":"2026-08-25T10:0$seq:00.000Z","blocks":[$blocks]}]}"""
        server.routes["/api/app/thread/messages"] = { request ->
            respond(if (request.url.parameters["before"] == null) body("m2", 2, received("done"), 2) else body("m1", 1, sent("chart q3"), null), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        val chat = ThreadStore(server.api, ChatTarget(botId = "b1"), backgroundScope).peerChat("b1", "b_2")
        assertEquals(PeerChatState(loading = true, loaded = false), chat.state.value)
        chat.load()

        assertEquals(listOf("botId=b1&includePeerRuns=true", "botId=b1&before=2&includePeerRuns=true"), server.paths("/api/app/thread/messages").map { it.url.encodedQuery })
        val state = chat.state.value
        assertEquals(listOf("> chart q3", "< done"), state.conversation?.messages?.brief())
        assertFalse(state.loading || state.failed)
    }

    @Test
    fun aFailedRefreshKeepsWhatIsShown() = runTest {
        var answer: Nadi2Result<PeerHistoryPage> = history(null, sentToAnalyst)
        val chat = PeerChat("b1", "b_2") { answer }
        chat.load()
        val shown = chat.state.value.conversation
        answer = Nadi2Result.Failure(Nadi2Error.Network("offline"))
        chat.load()
        assertEquals(PeerChatState(loading = false, loaded = true, shown, failed = true), chat.state.value)
        answer = history(null, sentToAnalyst, replyFromAnalyst)
        chat.load()
        assertEquals(listOf("> chart q3", "< done"), chat.state.value.conversation?.messages?.brief())
        assertFalse(chat.state.value.failed)
    }

    @Test
    fun aFirstLoadThatFailsHasNothingToShowUntilItIsTriedAgain() = runTest {
        val gate = CompletableDeferred<Unit>()
        var answer: Nadi2Result<PeerHistoryPage> = Nadi2Result.Failure(Nadi2Error.Http(500, "No"))
        val chat = PeerChat("b1", "b_2") { answer.also { if (it is Nadi2Result.Success) gate.await() } }
        chat.load()
        assertEquals(PeerChatState(loading = false, loaded = false, failed = true), chat.state.value)
        answer = history(null, plainText)
        val again = launch { chat.load() }
        runCurrent()
        assertTrue(chat.state.value.loading)
        gate.complete(Unit)
        again.join()
        // Read, and the bots have not talked.
        assertEquals(PeerChatState(loading = false, loaded = true), chat.state.value)
    }

    @Test
    fun inAGroupOnlyTheBotsOwnExchangeShows() = runTest {
        val messages = arrayOf(
            message("m1", "2026-08-25T10:00:00.000Z", sent("from one"), botId = "one"),
            message("m2", "2026-08-25T10:01:00.000Z", sent("from two"), botId = "two"),
        )
        suspend fun read(botId: String?) = PeerChat(botId, "b_2") { history(null, *messages) }.also { it.load() }.state.value.conversation?.messages?.brief()
        assertEquals(listOf("> from one"), read("one"))
        assertEquals(listOf("> from one", "> from two"), read(null))
        assertNull(read("three"))
    }

    @Test
    fun itReadsAgainForNewMessagesBetweenBotsAndOnceTheChatIsBack() = runTest {
        var reads = 0
        var answer: Nadi2Result<PeerHistoryPage> = history(null, sentToAnalyst)
        val chat = PeerChat("b1", "b_2") { answer.also { reads++ } }
        val thread = MutableStateFlow(ThreadState(messages = listOf(sentToAnalyst), live = true))
        backgroundScope.launch { chat.follow(thread) }
        runCurrent()
        assertEquals(1, reads)
        // Not for what the bot tells the person.
        thread.value = thread.value.copy(messages = listOf(sentToAnalyst, plainText))
        runCurrent()
        assertEquals(1, reads)
        thread.value = thread.value.copy(messages = listOf(sentToAnalyst, plainText, replyFromAnalyst))
        runCurrent()
        assertEquals(2, reads)
        // A reply in a run another bot started, whose receipt is not loaded.
        thread.value = thread.value.copy(messages = thread.value.messages + message("m_9", "2026-08-25T10:05:00.000Z", said("Done"), runId = "peer"), runTriggers = mapOf("peer" to PEER_RUN_TRIGGER))
        runCurrent()
        assertEquals(3, reads)

        thread.value = thread.value.copy(live = false)
        runCurrent()
        thread.value = thread.value.copy(live = true)
        runCurrent()
        assertEquals(3, reads, "nothing was missed")
        answer = Nadi2Result.Failure(Nadi2Error.Network("offline"))
        chat.load()
        thread.value = thread.value.copy(live = false)
        runCurrent()
        thread.value = thread.value.copy(live = true)
        runCurrent()
        assertEquals(5, reads, "it failed while the chat was away")
    }

    @Test
    fun aRefusedSessionIsToldAsTheChatTellsIt() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread/messages", """{"error":{"code":"UNAUTHORIZED","message":"No"}}""", HttpStatusCode.Unauthorized)
        var refused = 0
        val chat = ThreadStore(server.api, ChatTarget(botId = "b1"), backgroundScope, onSessionRefused = { refused++ }).peerChat("b1", "b_2")
        chat.load()
        assertEquals(1, refused)
        assertTrue(chat.state.value.failed)
    }
}
