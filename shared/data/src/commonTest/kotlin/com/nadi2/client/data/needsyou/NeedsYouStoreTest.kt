package com.nadi2.client.data.needsyou

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.thread.AskPicks
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.FakeThreadServer
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SavedRule
import com.nadi2.client.data.thread.ToolQuestionStatus
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NeedsYouStoreTest {
    private val path = "/api/app/waiting-cards"
    private val question = """{"kind":"ask","text":"Which one?","status":"pending","actions":[{"id":"a","label":"Red"},{"id":"b","label":"Blue"}]}"""
    private val approval = """{"kind":"ask","text":"Run it?","status":"pending","approval":true,"actions":[{"id":"allow_once","label":"Allow once"},{"id":"deny","label":"Deny"}]}"""

    private fun card(id: String, minute: Int, block: String = question, bot: String = "b1", extra: String = "") =
        """{"kind":"question","messageId":"$id","threadId":"t","runId":"r-$id","botId":"$bot","botName":"Writer","groupId":null,"groupName":null,"sideThreadId":null,"externalConversationId":null$extra,
        "waitingSince":"2026-12-20T10:0$minute:00.000Z","message":{"id":"$id","threadId":"t","seq":$minute,"role":"bot","botId":"$bot","runId":"r-$id","createdAt":"2026-12-20T10:0$minute:00.000Z","blocks":[$block]}}"""

    private fun list(vararg cards: String, total: Int = cards.size) = """{"cards":[${cards.joinToString(",")}],"total":$total}"""

    /** What each Space answers, by its id. One that is not named has no such route. */
    private fun FakeThreadServer.waiting(spaces: Map<String, String>) {
        routes[path] = { request ->
            val body = spaces[request.headers["x-nadi2-space-id"]]
            if (body == null) respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, FakeThreadServer.JSON)
            else respond(body, HttpStatusCode.OK, FakeThreadServer.JSON)
        }
    }

    private fun TestScope.store(server: FakeThreadServer) = NeedsYouStore(
        { space -> WaitingCardsApi(space) { AppApiTransport(Nadi2Config("https://example.test"), { "t" }, spaceId = { space }, engine = server.engine) } }, backgroundScope,
    )

    private fun row(id: String, space: String = "s", waiting: Boolean = false, kind: ChatRow.Kind = ChatRow.Kind.BOT) = ChatRow(id = id, kind = kind, name = id, color = null, memberColors = emptyList(), preview = "", updatedAt = null, pinned = false, unread = false, spaceId = space, waiting = waiting)

    @Test
    fun cardsAreCountedPerSpaceOldestFirst() = runTest {
        val server = FakeThreadServer(this).apply { waiting(mapOf("s" to list(card("m2", 2), card("m1", 1), card("m3", 3, bot = "b2"), total = 140), "other" to list(card("x", 1, bot = "b9")))) }
        val store = store(server)
        assertNull(store.state.value.count("s"), "nothing is known yet")
        store.refresh(listOf("s", "other"))
        val state = store.state.value
        assertEquals(140, state.count("s"), "it counts cards, also those that were not sent")
        assertEquals(1, state.count("other"))
        assertEquals(listOf("m1", "m2", "m3"), state.items("s").map { it.card.id })
        assertEquals(listOf("x"), state.items("other").map { it.card.id })
        assertEquals(listOf("m2", "m1"), state.inChat(ChatTarget(botId = "b1", spaceId = "s")).map { it.id })
        assertEquals(emptyList(), state.inChat(ChatTarget(botId = "b1", spaceId = "other")))
        store.refresh(listOf("other"))
        assertNull(store.state.value.count("s"), "a Space the person left is forgotten")
    }

    @Test
    fun aRowNeedsYouWhereTheListSaysSo() = runTest {
        val server = FakeThreadServer(this).apply {
            waiting(mapOf("s" to list(card("m1", 1), card("m2", 2, bot = "b2").replace("\"groupId\":null", "\"groupId\":\"g\""), card("m3", 3, bot = "b3").replace("\"externalConversationId\":null", "\"externalConversationId\":\"c\""))))
        }
        val store = store(server)
        assertTrue(store.state.value.needsYou(row("b4", waiting = true)), "without a list the bot's status says it")
        store.refresh(listOf("s", "old"))
        val state = store.state.value
        assertTrue(state.needsYou(row("b1")))
        assertTrue(state.needsYou(row("g", kind = ChatRow.Kind.GROUP)))
        assertFalse(state.needsYou(row("b2")), "it waits in the group")
        assertFalse(state.needsYou(row("b3")), "it waits in a team chat")
        assertFalse(state.needsYou(row("b4", waiting = true)), "answered a moment ago")
        assertTrue(state.needsYou(row("b1", space = "old", waiting = true)), "an older server only has the status")
        assertNull(state.count("old"))
    }

    @Test
    fun backSaysOnlyWhatWaitsElsewhere() = runTest {
        val server = FakeThreadServer(this).apply { waiting(mapOf("s" to list(card("m1", 1)))) }
        val store = store(server)
        store.refresh(listOf("s", "old"))
        fun space(id: String, vararg rows: ChatRow) = ChatSpace(id, id, isCurrent = false, rows = rows.toList())
        val state = store.state.value
        val here = space("s", row("b1"), row("b2"))
        assertFalse(state.needsYouBeside(row("b1"), listOf(here)), "the open chat has its own notice")
        assertTrue(state.needsYouBeside(row("b2"), listOf(here)))
        assertTrue(state.needsYouBeside(row("b1"), listOf(here, space("old", row("x", "old", waiting = true)))), "another Space, on what its rows say")
        assertFalse(state.needsYouBeside(row("x", "old"), listOf(space("old", row("x", "old", waiting = true)))))
    }

    @Test
    fun anAnswerGoesToItsChatAndTheCardShowsItBeforeItGoes() = runTest {
        val server = FakeThreadServer(this).apply { waiting(mapOf("s" to list(card("m1", 1, approval), card("m2", 2)))) }
        val store = store(server)
        store.refresh(listOf("s"))
        server.waiting(mapOf("s" to list(card("m2", 2))))
        assertTrue(store.answer("m1", "allow_once"))
        assertEquals(Json.parseToJsonElement("""{"botId":"b1","runId":"r-m1","messageId":"m1","answer":"allow_once"}"""), Json.parseToJsonElement(server.bodies.last()))
        assertEquals("s", server.paths("/api/app/thread/answer").single().headers["x-nadi2-space-id"])
        assertEquals(1, store.state.value.count("s"), "it counts no more")
        val first = store.state.value.items("s").first()
        assertTrue(first.over && first.answered && first.card.id == "m1", "it keeps its place")
        assertEquals("allow_once", (first.card.card as MessagePart.Ask).answer)
        assertFalse(store.answer("m1", "deny"), "one answer is enough")
        advanceTimeBy(3_001)
        assertEquals(listOf("m2"), store.state.value.items("s").map { it.card.id })
    }

    @Test
    fun severalAnswersGoToTheirChatAndShowOnTheCard() = runTest {
        val server = FakeThreadServer(this).apply { waiting(mapOf("s" to list(card("m1", 1)))) }
        val store = store(server)
        store.refresh(listOf("s"))
        server.waiting(mapOf("s" to list()))
        assertTrue(store.answer("m1", AskPicks(listOf("a"), "Kites")))
        assertEquals(Json.parseToJsonElement("""{"botId":"b1","runId":"r-m1","messageId":"m1","answer":{"selectedIds":["a"],"otherAnswer":"Kites"}}"""), Json.parseToJsonElement(server.bodies.last()))
        val ask = store.state.value.items("s").single().card.card as MessagePart.Ask
        assertEquals(listOf("a") to "Kites", ask.selectedIds to ask.otherAnswer)
    }

    @Test
    fun aReadFromBeforeAnAnswerDoesNotBringTheCardBack() = runTest {
        val server = FakeThreadServer(this).apply { waiting(mapOf("s" to list(card("m1", 1)))) }
        val store = store(server)
        store.refresh(listOf("s"))
        val hold = CompletableDeferred<Unit>()
        server.routes[path] = { hold.await(); respond(list(card("m1", 1)), HttpStatusCode.OK, FakeThreadServer.JSON) }
        val slow = async { store.refresh() }
        runCurrent()
        val answer = async { store.answer("m1", "a") }
        runCurrent()
        server.waiting(mapOf("s" to list()))
        hold.complete(Unit)
        slow.await()
        assertEquals(0, store.state.value.count("s"))
        assertTrue(answer.await())
        assertEquals(0, store.state.value.count("s"))
    }

    @Test
    fun aCardAnsweredElsewhereSaysSoAndGoes() = runTest {
        val server = FakeThreadServer(this).apply { waiting(mapOf("s" to list(card("m1", 1), card("m2", 2)))) }
        val store = store(server)
        store.refresh(listOf("s"))
        server.json("/api/app/thread/answer", """{"code":"CONFLICT","status":409,"message":"Closed"}""", HttpStatusCode.Conflict)
        server.waiting(mapOf("s" to list(card("m2", 2))))
        assertFalse(store.answer("m1", "a"))
        val first = store.state.value.items("s").first()
        assertTrue(first.over && !first.answered)
        advanceTimeBy(3_001)
        assertEquals(listOf("m2"), store.state.value.items("s").map { it.card.id })

        server.waiting(mapOf("s" to list()))
        repeat(3) { store.refreshSoon() }
        advanceTimeBy(400)
        assertEquals(emptyList(), store.state.value.items("s"), "without an answer from here it just goes")
        assertEquals(3, server.paths(path).size, "a burst of news is read once")
    }

    @Test
    fun anAnswerThatFailedKeepsTheCard() = runTest {
        val server = FakeThreadServer(this).apply { waiting(mapOf("s" to list(card("m1", 1)))) }
        val store = store(server)
        store.refresh(listOf("s"))
        server.json("/api/app/thread/answer", """{"code":"X","status":400,"message":"Not now"}""", HttpStatusCode.BadRequest)
        assertFalse(store.answer("m1", "a"))
        assertEquals(CardError.Refused("Not now"), store.state.value.sends["m1"]?.error)
        assertEquals(1, store.state.value.count("s"))
        store.forgetFailedAnswer("m1")
        assertNull(store.state.value.sends["m1"])
        server.json(path, "", HttpStatusCode.BadGateway)
        store.refresh()
        assertEquals(1, store.state.value.count("s"), "what was known stays")
    }

    @Test
    fun aDismissedQuestionIsNoAnswerAndGoes() = runTest {
        val typed = """{"kind":"ask","text":"What colour?","status":"pending"}"""
        val server = FakeThreadServer(this).apply { waiting(mapOf("s" to list(card("m1", 1), card("m2", 2, typed)))) }
        val store = store(server)
        store.refresh(listOf("s"))
        for ((id, left) in listOf("m1" to 1, "m2" to 0)) {
            server.waiting(mapOf("s" to if (left == 1) list(card("m2", 2, typed)) else list()))
            assertTrue(store.dismiss(id))
            assertEquals(Json.parseToJsonElement("""{"botId":"b1","runId":"r-$id","messageId":"$id","answer":"","dismiss":true}"""), Json.parseToJsonElement(server.bodies.last()))
            assertEquals(left, store.state.value.count("s"))
            assertTrue((store.state.value.ended.getValue(id).card.card as MessagePart.Ask).dismissed)
        }
        advanceTimeBy(3_001)
        assertEquals(emptyList(), store.state.value.items("s"))
    }

    @Test
    fun eachKindGoesToItsOwnRoute() = runTest {
        val form = """{"kind":"tool_question","question":{"source":"GitHub","message":"Which repository?","fields":[{"name":"repo","label":"Repository","type":"text","required":true}]},"status":"pending"}"""
        val server = FakeThreadServer(this).apply {
            waiting(mapOf("s" to list(card("m1", 1, form), card("m2", 2).replace("\"externalConversationId\":null", "\"externalConversationId\":\"c\""), card("m3", 3).replace("\"sideThreadId\":null", "\"sideThreadId\":\"side\""), card("m4", 4, approval))))
        }
        val store = store(server)
        store.refresh(listOf("s"))
        val cards = store.state.value.items("s").map { it.card }
        assertEquals(listOf("side"), store.state.value.inChat(ChatTarget(botId = "b1", spaceId = "s"), "side").map { it.sideChatId })

        store.answerTool("m1", buildJsonObject { put("repo", "app") })
        assertEquals(Json.parseToJsonElement("""{"botId":"b1","messageId":"m1","action":"accept","values":{"repo":"app"}}"""), Json.parseToJsonElement(server.bodies.last()))
        assertEquals(ToolQuestionStatus.ACCEPTED, (store.state.value.ended["m1"]?.card?.card as? MessagePart.ToolQuestion)?.status)
        store.answer("m2", "a")
        assertEquals(1, server.paths("/api/app/channels/conversations/c/answer").size)
        store.answer("m3", "b")
        assertEquals("r-m3", cards[2].runId)
        assertTrue(store.allowWithRule("m4") { Nadi2Result.Success(true) })
        assertEquals(SavedRule.ALREADY, store.state.value.savedRules["m4"])
        advanceTimeBy(3_001)
        assertEquals(emptyMap(), store.state.value.savedRules)
    }

    @Test
    fun onlyWhatACardAloneCanTakeIsAnsweredOutsideItsChat() = runTest {
        val server = FakeThreadServer(this)
        val open = """{"kind":"ask","text":"What colour?","status":"pending","actions":[]}"""
        val secret = """{"kind":"secret","text":"The key?","status":"pending","secretKind":"password"}"""
        val computer = """{"kind":"computer","status":"needs_user","text":"Sign in"}"""
        val payment = """{"kind":"ask","text":"Pay?","status":"pending","card":"some_payment"}"""
        server.waiting(mapOf("s" to list(card("m1", 1), card("m2", 2, approval), card("m3", 3, open), card("m4", 4, secret), card("m5", 5, computer), card("m6", 6, """{"kind":"not_known_yet"}"""), card("m7", 7, payment))))
        val store = store(server)
        store.refresh(listOf("s"))
        assertEquals(listOf("m1", "m2"), store.state.value.items("s").map { it.card }.filter { it.answersAnywhere }.map { it.id })
    }

    @Test
    fun manyWhoAskWhileOneReadRunsShareTheNext() = runTest {
        val server = FakeThreadServer(this)
        val hold = mapOf("s" to CompletableDeferred<Unit>(), "other" to CompletableDeferred())
        var running = 0
        var most = 0
        server.routes[path] = { request ->
            val space = request.headers["x-nadi2-space-id"]
            if (space == "s") most = maxOf(most, ++running)
            hold[space]?.await()
            if (space == "s") running--
            respond(list(card("m1", 1)), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        fun reads(space: String) = server.paths(path).count { it.headers["x-nadi2-space-id"] == space }
        val store = store(server)
        val first = async { store.refresh(listOf("s", "other")) }
        runCurrent()
        val more = List(5) { async { store.refresh() } }
        repeat(10) {
            store.refreshSoon()
            advanceTimeBy(301)
        }
        assertEquals(1, reads("s"), "one at a time")
        hold.getValue("other").complete(Unit)
        runCurrent()
        assertEquals(1, store.state.value.count("other"), "a slow Space holds up no other")
        assertEquals(2, reads("other"))
        assertEquals(1, reads("s"))
        hold.getValue("s").complete(Unit)
        first.await()
        more.forEach { it.await() }
        advanceTimeBy(1_000)
        assertEquals(2, reads("s"), "one more for all the news")
        assertEquals(1, most)
        store.refresh()
        assertEquals(3, reads("s"), "later news is read again")
    }

    @Test
    fun aReadThatWasGivenUpLeavesTheNextOne() = runTest {
        val server = FakeThreadServer(this)
        val hold = CompletableDeferred<Unit>()
        server.routes[path] = { hold.await(); respond(list(card("m1", 1)), HttpStatusCode.OK, FakeThreadServer.JSON) }
        val store = store(server)
        val left = async { store.refresh(listOf("s")) }
        runCurrent()
        val next = async { store.refresh() }
        runCurrent()
        left.cancel()
        hold.complete(Unit)
        next.await()
        assertEquals(1, store.state.value.count("s"))
    }

    @Test
    fun aServerWithoutTheListIsNotAskedForEachPieceOfNews() = runTest {
        val server = FakeThreadServer(this).apply { waiting(mapOf("s" to list(card("m1", 1)))) }
        fun reads(space: String) = server.paths(path).count { it.headers["x-nadi2-space-id"] == space }
        val store = store(server)
        store.refresh(listOf("s", "old"))
        repeat(4) {
            store.refreshSoon()
            advanceTimeBy(1_000)
        }
        assertEquals(5, reads("s"))
        assertEquals(1, reads("old"))
        assertNull(store.state.value.count("old"))
        assertTrue(store.state.value.needsYou(row("b1", space = "old", waiting = true)), "the bot's status still says it")
        assertTrue(store.state.value.sends.isEmpty())
        // The app is looked at again, and the server was updated meanwhile.
        server.waiting(mapOf("s" to list(), "old" to list(card("m2", 1))))
        store.refreshSoon(everywhere = true)
        advanceTimeBy(1_000)
        assertEquals(1, store.state.value.count("old"))
        store.refreshSoon()
        advanceTimeBy(1_000)
        assertEquals(3, reads("old"), "from then on it is read with the news")
    }

    @Test
    fun onlyTheFirstOpenAskOfAMessageIsOfferedAndCounted() = runTest {
        val server = FakeThreadServer(this).apply { waiting(mapOf("s" to list(card("m1", 1, approval), card("m1", 1, question), card("m2", 2)))) }
        val store = store(server)
        store.refresh(listOf("s"))
        assertEquals(listOf("m1", "m2"), store.state.value.items("s").map { it.card.id })
        assertEquals("Run it?", (store.state.value.items("s").first().card.card as MessagePart.Ask).text)
        assertEquals(2, store.state.value.count("s"))
    }
}
