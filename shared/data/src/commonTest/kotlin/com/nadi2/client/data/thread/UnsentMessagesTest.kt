package com.nadi2.client.data.thread

import com.nadi2.client.data.FakeNetwork
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Messages written without a network go out by themselves once it is back: each once, in the order written. */
class UnsentMessagesTest {
    private fun TestScope.pass(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private val ThreadStore.waiting get() = state.value.messages.filter { it.unreached }.map { it.plainText }
    private val ThreadStore.mine get() = state.value.messages.map { it.plainText }

    private fun TestScope.opened(net: FakeNetwork): ThreadStore {
        net.takesMessages()
        return net.chat().also {
            it.start()
            pass(1_000)
        }
    }

    @Test
    fun offlineInAnOpenChatTheyWaitAndThenGoOutInOrder() = runTest {
        val net = FakeNetwork(this)
        val store = opened(net)
        net.drop()
        for (text in listOf("One", "Two", "Three")) {
            store.send(text)
            pass(200)
        }
        assertEquals(listOf("One", "Two", "Three"), store.waiting)
        pass(60_000)
        assertEquals(emptyList(), net.sent)

        net.up = true
        pass(40_000)
        assertEquals(listOf("One", "Two", "Three"), net.stored)
        assertEquals(3, net.sent.size, "each once")
        assertEquals(listOf("Hi", "One", "Two", "Three"), store.mine)
        assertFalse(store.state.value.unsent)
        store.stop()
    }

    @Test
    fun startedOfflineTheyGoOutOnceTheChatHasLoaded() = runTest {
        val net = FakeNetwork(this)
        net.up = false
        val store = opened(net)
        // The same words as an old message of the chat, which is not its copy.
        store.send("Hi")
        store.send("Are you there?")
        pass(10_000)
        assertEquals(listOf("Hi", "Are you there?"), store.waiting)
        net.up = true
        pass(20_000)
        assertEquals(listOf("Hi", "Are you there?"), net.stored)
        assertEquals(2, net.sent.size)
        assertEquals(listOf("Hi", "Hi", "Are you there?"), store.mine)
        store.stop()
    }

    @Test
    fun aMessageWhoseAnswerWasLostIsNotStoredTwice() = runTest {
        val net = FakeNetwork(this)
        val store = opened(net)
        net.lost = 1
        store.send("One")
        runCurrent()
        assertEquals(listOf("One"), store.waiting)
        // Only sending failed, so the next try does not wait for a reconnect.
        pass(5_000)
        assertEquals(listOf("One"), net.stored)
        assertEquals(1, net.sent.map { it.substringAfter("clientNonce") }.toSet().size, "the same nonce")
        assertEquals(listOf("Hi", "One"), store.mine)
        assertFalse(store.state.value.unsent)
        store.stop()
    }

    @Test
    fun oneTheServerRefusedStaysAndTheOthersGo() = runTest {
        val net = FakeNetwork(this)
        val store = opened(net)
        net.refused = "Two"
        net.drop()
        listOf("One", "Two", "Three").forEach { store.send(it) }
        pass(1_000)
        net.up = true
        pass(20_000)
        assertEquals(listOf("One", "Three"), net.stored)
        assertEquals(3, net.sent.size, "the refused one is not tried again")
        val refused = store.state.value.messages.single { it.delivery == Delivery.FAILED }
        assertEquals("Two", refused.plainText)
        assertEquals("This bot was deleted.", refused.sendError?.message)
        net.drop()
        pass(10_000)
        net.up = true
        pass(40_000)
        assertEquals(3, net.sent.size, "nor after the next drop")
        // A tap still sends it.
        net.refused = null
        store.resend(refused.id)
        pass(1_000)
        assertEquals(listOf("One", "Three", "Two"), net.stored)
        store.stop()
    }

    @Test
    fun aTapDuringTheAutomaticSendDoesNotSendTwice() = runTest {
        val net = FakeNetwork(this)
        val store = opened(net)
        net.drop()
        store.send("One")
        store.send("Two")
        pass(200)
        val ids = store.state.value.messages.filter { it.unreached }.map { it.id }
        net.up = true
        store.online()
        ids.forEach(store::resend)
        store.online()
        runCurrent()
        ids.forEach(store::resend)
        pass(40_000)
        assertEquals(listOf("One", "Two"), net.stored)
        assertEquals(2, net.sent.size)
        store.stop()
    }

    @Test
    fun aTapSendsWhatWaitsAndANewMessageGoesBehindIt() = runTest {
        val net = FakeNetwork(this)
        val store = opened(net)
        net.drop()
        store.send("One")
        store.send("Two")
        pass(200)
        // Back, but the live connection is still waiting for its next try.
        net.up = true
        store.send("Three")
        store.resend(store.state.value.messages.first { it.plainText == "Two" }.id)
        runCurrent()
        assertEquals(listOf("One", "Two", "Three"), net.stored)
        assertEquals(3, net.sent.size)
        store.stop()
    }

    @Test
    fun droppingAgainHalfWayKeepsTheRestInOrder() = runTest {
        val net = FakeNetwork(this)
        val store = opened(net)
        net.drop()
        listOf("One", "Two", "Three").forEach { store.send(it) }
        pass(200)
        val send = net.routes.getValue("/thread/send")
        // The network goes as the second one is on its way back.
        net.routes["/thread/send"] = {
            send().also {
                if (net.stored.size == 2) {
                    net.up = false
                    error("connection lost")
                }
            }
        }
        net.up = true
        store.online()
        runCurrent()
        assertEquals(listOf("Two", "Three"), store.waiting)
        net.routes["/thread/send"] = send
        pass(5_000)
        net.up = true
        pass(40_000)
        assertEquals(listOf("One", "Two", "Three"), net.stored)
        assertEquals(listOf("Hi", "One", "Two", "Three"), store.mine)
        assertFalse(store.state.value.unsent)
        store.stop()
    }

    @Test
    fun aChatLeftWithUnsentMessagesStillSendsThemAndShowsThemWhenOpenedAgain() = runTest {
        val net = FakeNetwork(this)
        net.takesMessages()
        val stores = ThreadStores(backgroundScope)
        val store = stores.open("b1") { net.chat(it) }
        store.start()
        pass(1_000)
        net.drop()
        store.send("One")
        store.send("Two")
        pass(200)
        stores.leave(store)
        assertTrue(stores.open("b1") { error("kept") } === store)
        store.start()
        pass(200)
        assertEquals(listOf("Hi", "One", "Two"), store.mine)
        stores.leave(store)

        net.up = true
        val reads = net.count("/thread/read")
        stores.online()
        pass(1_000)
        assertEquals(listOf("One", "Two"), net.stored)
        assertEquals(2, net.sent.size)
        assertEquals(reads, net.count("/thread/read"), "nobody looked at the chat")
        // Nothing waits in it, so the next visit starts afresh.
        assertFalse(stores.open("b1") { net.chat(it) } === store)
    }

    @Test
    fun signedOutNothingMoreIsSent() = runTest {
        val net = FakeNetwork(this)
        net.takesMessages()
        val stores = ThreadStores(backgroundScope)
        val store = stores.open("b1") { net.chat(it) }
        store.start()
        pass(1_000)
        net.drop()
        store.send("One")
        pass(200)
        stores.leave(store)
        stores.close()
        net.up = true
        stores.online()
        pass(60_000)
        assertEquals(emptyList(), net.sent)
    }

    /** A new password ends the session, and the same person goes on with another. */
    @Test
    fun theNextSessionSendsWhatTheLastOneCouldNot() = runTest {
        val net = FakeNetwork(this)
        net.takesMessages()
        val before = ThreadStores(backgroundScope)
        val store = before.open("b1") { net.chat(it) }
        store.start()
        pass(1_000)
        net.drop()
        listOf("One", "Two").forEach { store.send(it) }
        pass(200)
        val unsent = before.close()
        assertEquals(setOf<Any>("b1"), unsent.keys)
        net.up = true
        pass(60_000)
        assertEquals(emptyList(), net.sent, "nothing is sent between the two")

        val next = ThreadStores(backgroundScope, unsent)
        next.sendWaiting("b2") { error("nothing waits there") }
        next.sendWaiting("b1") { net.chat(it) }
        pass(10_000)
        assertEquals(listOf("One", "Two"), net.stored)
        next.sendWaiting("b1") { error("it was sent") }
        assertEquals(emptyMap(), next.close())
        assertEquals(2, net.sent.size)
    }

    @Test
    fun oneOnItsWayAsTheSessionEndsIsStoredOnce() = runTest {
        val net = FakeNetwork(this)
        net.takesMessages()
        val before = ThreadStores(backgroundScope)
        val store = before.open("b1") { net.chat(it) }
        store.start()
        pass(1_000)
        // The server has it, and its answer never comes.
        net.lost = 1
        store.send("One")
        runCurrent()
        val next = ThreadStores(backgroundScope, before.close())
        val opened = next.open("b1") { net.chat(it) }
        opened.start()
        pass(10_000)
        assertEquals(listOf("One"), net.stored)
        assertEquals(listOf("Hi", "One"), opened.mine)
        assertFalse(opened.state.value.unsent)
        next.close()
    }

    /** The refusal that tells of the end of a session is not the server's word on the message. */
    @Test
    fun oneRefusedWithTheSessionWaitsAndOneRefusedForItselfDoesNot() = runTest {
        val net = FakeNetwork(this)
        net.takesMessages()
        val before = ThreadStores(backgroundScope)
        val store = before.open("b1") { net.chat(it) }
        store.start()
        pass(1_000)
        net.refused = "Two"
        store.send("Two")
        pass(200)
        val answers = net.routes.getValue("/thread/send")
        net.routes["/thread/send"] = { HttpStatusCode.Unauthorized to """{"code":"UNAUTHORIZED","status":401,"message":"Sign in"}""" }
        store.send("One")
        pass(200)
        net.routes["/thread/send"] = answers
        val next = ThreadStores(backgroundScope, before.close())
        next.sendWaiting("b1") { net.chat(it) }
        pass(10_000)
        assertEquals(listOf("One"), net.stored)
        val left = next.close().getValue("b1")
        assertEquals(1, left.size, "the one the server refused is still there to try again")
    }
}
