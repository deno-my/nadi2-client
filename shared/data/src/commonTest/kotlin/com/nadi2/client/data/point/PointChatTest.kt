package com.nadi2.client.data.point

import com.nadi2.client.data.FakeNetwork
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.FakeThreadServer
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ThreadStores
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** A bot's chat shown beside other apps: what of it shows there, and what the app has of it meanwhile. */
class PointChatTest {
    private fun TestScope.pass(millis: Long = 5_000) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private class Beside(val net: FakeNetwork, val stores: ThreadStores, val chat: PointChat) {
        val shown: List<ChatMessage> get() = chat.exchange(chat.store.state.value).messages

        fun hears(seq: Long, type: String, payload: String, run: String) = chat.store.apply(FakeThreadServer.decode(FakeThreadServer.event(seq, type, payload, run)))
    }

    private fun TestScope.beside(stores: ThreadStores = ThreadStores(backgroundScope)): Beside {
        val net = FakeNetwork(this).also { it.takesMessages() }
        return Beside(net, stores, PointChat.of(stores, "b1", MutableStateFlow(false)) { net.chat(it) })
    }

    /** Asks and follows the chat, as the panel does once the server has the question. */
    private fun TestScope.asked(words: String = "Why?") = beside().also {
        it.chat.message().send(words, emptyList())
        pass(100)
        it.chat.follow()
        pass()
    }

    @Test
    fun onlyWhatBeginsWithTheQuestionShows() = runTest {
        val beside = asked()
        assertEquals(listOf("Hi", "Why?"), beside.chat.store.state.value.messages.map { it.plainText }, "the chat has all of it")
        assertEquals(listOf("Why?"), beside.shown.map { it.plainText })
        beside.hears(12, "thread.message.created", """{"seq":12,"role":"bot","messageId":"m12","blocks":[{"kind":"text","text":"Two bills."}]}""", "r11")
        assertEquals(listOf("Why?", "Two bills."), beside.shown.map { it.plainText })
    }

    @Test
    fun beforeAnythingIsAskedNothingOfTheChatShows() = runTest {
        val beside = beside()
        beside.chat.follow()
        pass()
        beside.hears(12, "run.started", """{"trigger":"user"}""", "r9")
        assertTrue(beside.chat.store.state.value.messages.isNotEmpty())
        val exchange = beside.chat.exchange(beside.chat.store.state.value)
        assertEquals(0 to 0, exchange.messages.size to exchange.runs.size)
    }

    @Test
    fun aFollowUpShowsOnceTheServerHasIt() = runTest {
        val beside = asked()
        beside.net.refused = "And this?"
        val next = beside.chat.message()
        next.send("And this?", emptyList())
        assertEquals(listOf("Why?"), beside.shown.map { it.plainText }, "on its way it is still in the box")
        pass()
        assertEquals(listOf("Why?"), beside.shown.map { it.plainText }, "and so it is once it failed")
        beside.net.refused = null
        next.send("And this?", emptyList())
        pass()
        assertEquals(listOf("Why?", "And this?"), beside.shown.map { it.plainText })
    }

    private fun TestScope.inTheApp(beside: Beside): ThreadStore = beside.stores.open("b1") { beside.net.chat(it) }.also { it.start(); pass() }

    @Test
    fun theAppAndThePanelHaveOneStoreAndEitherCanLeaveFirst() = runTest {
        for (appFirst in listOf(true, false)) {
            val beside = asked()
            val app = inTheApp(beside)
            assertSame(beside.chat.store, app)
            if (appFirst) beside.stores.leave(app) else beside.chat.close()
            beside.net.drop()
            pass(20_000)
            assertTrue(app.state.value.offline, "it is still followed")
            if (appFirst) beside.chat.close() else beside.stores.leave(app)
            val asked = beside.net.asked.size
            pass(60_000)
            assertEquals(asked, beside.net.asked.size, "and nobody asks once both are gone")
        }
    }

    @Test
    fun onlyTheAppInFrontOfThePersonMarksTheChatRead() = runTest {
        val beside = asked()
        beside.stores.inFront(false)
        beside.stores.inFront(true)
        pass()
        assertEquals(0, beside.net.count("/thread/read"), "the app is in front, with another chat or none open")
        val app = inTheApp(beside)
        assertEquals(1, beside.net.count("/thread/read"))
        beside.stores.leave(app)
        beside.hears(12, "thread.message.created", """{"seq":12,"role":"bot","messageId":"m12","blocks":[{"kind":"text","text":"Two bills."}]}""", "r11")
        pass()
        assertEquals(1, beside.net.count("/thread/read"), "the answer came after the chat was left")
    }

    @Test
    fun closingItLeavesTheBotAtWork() = runTest {
        val beside = asked()
        beside.hears(12, "run.started", """{"trigger":"user"}""", "r11")
        assertEquals("r11", beside.chat.exchange(beside.chat.store.state.value).runs.single().runId)
        beside.chat.close()
        pass()
        assertEquals(emptyList(), beside.net.asked.filter { "stop" in it || "cancel" in it })
    }

    @Test
    fun aChatInUseTwiceBesideTheAppStaysUntilBothAreDone() = runTest {
        val beside = asked()
        val call = beside.stores.beside("b1") { error("it is open already") }
        assertTrue(call === beside.chat.store)
        beside.chat.close()
        assertTrue(call.state.value.live, "the call still follows it")
        beside.stores.leaveBeside(call)
        assertFalse(call.state.value.live)
    }
}
