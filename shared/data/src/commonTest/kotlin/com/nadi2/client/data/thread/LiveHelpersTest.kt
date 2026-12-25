package com.nadi2.client.data.thread

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class LiveHelpersTest {
    private fun TestScope.open(messages: List<String> = listOf(FakeThreadServer.message("m1", 0, "user", "Find a hotel")), extra: String = ""): Pair<FakeThreadServer, ThreadStore> {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", FakeThreadServer.thread(messages, extra = extra))
        val store = ThreadStore(server.api, ChatTarget(botId = "b1"), backgroundScope).also { it.start() }
        runCurrent()
        return server to store
    }

    private suspend fun TestScope.send(server: FakeThreadServer, vararg events: String) {
        events.forEach { server.send(it) }
        runCurrent()
    }

    private fun helper(seq: Long, status: String = "running", more: String = "", agent: String = "a", run: String = "r1") =
        FakeThreadServer.event(seq, "thread.subagent", """{"agentId":"$agent","name":"Hotel prices","task":"Compare three hotels","status":"$status"$more}""", run)

    private fun card(id: String, seq: Long, status: String, agent: String = "a", run: String = "r1", more: String = "") =
        """{"id":"$id","threadId":"t1","seq":$seq,"role":"bot","runId":"$run","blocks":[{"kind":"subagent","agentId":"$agent","name":"Hotel prices","task":"Compare three hotels","status":"$status"$more}],"createdAt":"2026-12-09T10:11:00.000Z"}"""

    /** The event of a new message, which names it [id] and gives its blocks. */
    private fun saved(seq: Long, id: String, role: String, blocks: String) =
        FakeThreadServer.event(seq, "thread.message.created", """{"messageId":"$id","role":"$role","blocks":[$blocks]}""")

    private fun savedCard(seq: Long, id: String, result: String = "") =
        saved(seq, id, "bot", """{"kind":"subagent","agentId":"a","name":"Hotel prices","task":"Compare three hotels","status":"completed","result":"$result"}""")

    private val ThreadStore.shown get() = state.value.shown
    private fun ChatMessage.card() = parts.single() as MessagePart.Helper

    @Test
    fun aHelperShowsWhileItsFirstRowsStreamIn() = runTest {
        val (server, store) = open()
        send(server, helper(11), helper(12, more = ""","progress":"Reading the first page""""))
        val row = store.shown.last()
        assertEquals(listOf("m1", row.id), store.shown.map { it.id })
        assertTrue(LiveHelper.isLive(row.id))
        assertEquals(HelperStatus.RUNNING, row.card().status)
        assertEquals("Reading the first page", row.card().body)
        assertEquals(listOf("m1"), store.state.value.messages.map { it.id }, "it is no saved message")
    }

    @Test
    fun itsSavedCardTakesItsPlaceAndAnOpenPageFollows() = runTest {
        val (server, store) = open()
        send(server, helper(11))
        val live = store.shown.last()
        send(server, helper(12, "completed", ""","result":"The Areca""""), savedCard(13, "h1", "The Areca"))
        assertEquals(listOf("m1", "h1"), store.shown.map { it.id })
        assertEquals("The Areca", store.state.value.helper(live.id, "a")?.body)
        assertEquals(live.id, store.shown.last().helperRowId)
        // The same news again, as after a reconnect.
        send(server, helper(14))
        assertEquals(listOf("m1", "h1"), store.shown.map { it.id })
    }

    @Test
    fun aLaterTurnsHelperWithTheSameNameIsAnother() = runTest {
        val (server, store) = open(listOf(FakeThreadServer.message("m1", 0, "user", "Hi"), card("h1", 1, "completed", run = "r0")))
        send(server, helper(11))
        assertEquals(3, store.shown.size)
        assertEquals("h1", store.shown[1].id)
        assertEquals(HelperStatus.RUNNING, store.shown[2].card().status)
    }

    @Test
    fun itStaysWhereItBeganWhileMessagesFollow() = runTest {
        val (server, store) = open()
        send(server, helper(11), saved(12, "m2", "user", """{"kind":"text","text":"And a flight"}"""), helper(13, more = ""","progress":"Page two""""), helper(14, agent = "b"))
        assertEquals(listOf("m1", "a", "m2", "b"), store.shown.map { it.parts.filterIsInstance<MessagePart.Helper>().singleOrNull()?.agentId ?: it.id })
        assertEquals("Page two", store.shown[1].card().body)
    }

    @Test
    fun aHelperStopsWithItsTurnAndWhenTheTurnWaitsForAnAnswer() = runTest {
        for (end in listOf("run.cancelled", "run.failed", "run.completed", "run.waiting_input")) {
            val (server, store) = open(listOf(FakeThreadServer.message("m1", 0, "user", "Hi"), card("h0", 1, "running", agent = "z")))
            send(server, helper(11), helper(12, agent = "b", run = "r2"), FakeThreadServer.event(13, end, "{}"))
            assertEquals(listOf(HelperStatus.STOPPED, HelperStatus.STOPPED, HelperStatus.RUNNING), store.shown.drop(1).map { it.card().status }, end)
        }
    }

    @Test
    fun aChatOpenedMeanwhileShowsItOnceAndNotAsASavedMessage() = runTest {
        val row = card("subagent:a", 9, "running", more = ""","progress":"Page one"""")
        val (server, store) = open(listOf(FakeThreadServer.message("m1", 0, "user", "Find a hotel"), row))
        assertEquals(listOf("m1"), store.state.value.messages.map { it.id })
        assertEquals("Page one", store.shown.last().card().body)
        send(server, helper(11, more = ""","progress":"Page two""""))
        assertEquals(2, store.shown.size)
        assertEquals("Page two", store.shown.last().card().body)
        send(server, savedCard(12, "h1"))
        assertEquals(listOf("m1", "h1"), store.shown.map { it.id })
    }

    @Test
    fun aClearedChatHasNoHelpersAndOneWithoutANameIsLeftOut() = runTest {
        val (server, store) = open()
        send(server, helper(11, agent = ""))
        assertEquals(1, store.shown.size)
        send(server, helper(12), FakeThreadServer.event(13, "thread.cleared", "{}"))
        assertEquals(emptyList(), store.shown)
        assertNull(store.state.value.helper("subagent:r1:a", "a"))
    }
}
