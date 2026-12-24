package com.nadi2.client.data.thread

import com.nadi2.client.data.thread.FakeThreadServer.Companion.event
import com.nadi2.client.data.thread.FakeThreadServer.Companion.message
import com.nadi2.client.data.thread.FakeThreadServer.Companion.thread
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThreadReactTest {
    private val target = ChatTarget(botId = "b1")

    private fun reaction(id: String, seq: Long, emoji: String, author: String, to: String = "m2") =
        """{"id":"$id","threadId":"t1","seq":$seq,"role":"user","blocks":[{"kind":"text","text":"$emoji"}],"author":{"id":"$author","name":"A"},"replyToMessageId":"$to","createdAt":"2026-12-09T10:05:00.000Z"}"""

    private fun TestScope.started(vararg extra: String): Pair<FakeThreadServer, ThreadStore> {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", thread(listOf(message("m1", 0, "user", "Where should we stay?"), message("m2", 1, "bot", "George Town", "b1")) + extra))
        server.json(
            "/api/app/me",
            """{"ticketBoardEnabled":false,"userId":"me","email":"a@example.test","name":"A","spaceId":"s","needsModel":false,""" +
                """"canChooseHostComputer":false,"sandboxProvider":"x","avatarStyle":"organic","billingEnabled":false}""",
        )
        val store = ThreadStore(server.api, target, backgroundScope, reactions = true)
        store.start()
        runCurrent()
        return server to store
    }

    private fun ThreadStore.chips(id: String = "m2") =
        transcriptView(state.value.messages, me = state.value.userId, pendingReactions = state.value.pendingReactions).reactions[id]

    @Test
    fun aReactionShowsAtOnceAndTheServersCopyTakesItsPlace() = runTest {
        val (server, store) = started()
        server.json("/api/app/thread/react", """{"ok":true,"reacted":true}""")
        assertEquals("me", store.state.value.userId)

        backgroundScope.launch { store.react("m2", "👍") }
        runCurrent()
        assertEquals(listOf(ReactionCount("👍", 1, mine = true)), store.chips())
        val body = server.bodies.last()
        assertTrue(""""messageId":"m2"""" in body && """"reaction":"👍"""" in body && """"active":true""" in body, body)

        server.send(event(20, "thread.message.created", """{"messageId":"x1","seq":20,"role":"user","blocks":[{"kind":"text","text":"👍"}],"author":{"id":"me","name":"A"},"replyToMessageId":"m2"}""", runId = null))
        runCurrent()
        assertEquals(emptyMap(), store.state.value.pendingReactions)
        assertEquals(listOf(ReactionCount("👍", 1, mine = true)), store.chips())
        store.stop()
    }

    @Test
    fun theSameEmojiAgainTakesItBack() = runTest {
        val (server, store) = started(reaction("x1", 2, "👍", "me"), reaction("x2", 3, "👍", "someone"))
        server.json("/api/app/thread/react", """{"ok":true,"reacted":false}""")
        assertEquals(listOf(ReactionCount("👍", 2, mine = true)), store.chips())
        assertTrue(store.state.value.hasReacted("m2", "👍"))

        backgroundScope.launch { store.react("m2", "👍") }
        runCurrent()
        assertTrue(""""active":false""" in server.bodies.last())
        assertEquals(listOf(ReactionCount("👍", 1)), store.chips())

        server.send(event(21, "thread.message.reaction", """{"messageId":"x1","replyToMessageId":"m2","reaction":"👍","removed":true}""", runId = null))
        runCurrent()
        assertEquals(listOf("m1", "m2", "x2"), store.state.value.messages.map { it.id })
        assertEquals(emptyMap(), store.state.value.pendingReactions)
        assertFalse(store.state.value.hasReacted("m2", "👍"))
        store.stop()
    }

    @Test
    fun aReactionTheServerRefusesGoesAwayAndSaysSo() = runTest {
        val (server, store) = started()
        server.routes["/api/app/thread/react"] = { respond("""{"code":"NOT_FOUND","status":404,"message":"Message not found"}""", HttpStatusCode.NotFound, FakeThreadServer.JSON) }

        store.react("m2", "🎉")
        runCurrent()
        assertNull(store.chips())
        assertEquals(FailedAction.Kind.REACT to "Message not found", store.state.value.notice?.let { it.kind to it.error.message })
        store.stop()
    }

    @Test
    fun withoutTheLiveUpdateTheChatLoadsAgain() = runTest {
        val (server, store) = started()
        server.json("/api/app/thread/react", """{"ok":true,"reacted":true}""")
        backgroundScope.launch { store.react("m2", "❤️") }
        runCurrent()
        server.json("/api/app/thread", thread(listOf(message("m1", 0, "user", "Where should we stay?"), message("m2", 1, "bot", "George Town", "b1"), reaction("x9", 2, "❤️", "me"))))
        val loads = server.paths("/api/app/thread").size
        advanceTimeBy(ThreadStore.REACTION_SETTLE_MS + 1)
        runCurrent()
        assertEquals(loads + 1, server.paths("/api/app/thread").size)
        assertEquals(emptyMap(), store.state.value.pendingReactions)
        assertEquals(listOf(ReactionCount("❤️", 1, mine = true)), store.chips())
        store.stop()
    }

    @Test
    fun aChatWithoutReactionsDoesNotAskWhoIsSignedIn() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", thread(listOf(message("m1", 0, "user", "Hi"))))
        val store = ThreadStore(server.api, target, backgroundScope)
        store.start()
        runCurrent()
        assertEquals(emptyList(), server.paths("/api/app/me"))
        store.stop()
    }
}
