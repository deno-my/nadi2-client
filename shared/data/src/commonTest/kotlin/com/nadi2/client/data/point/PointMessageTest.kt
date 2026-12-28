package com.nadi2.client.data.point

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.FakeNetwork
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.Delivery
import com.nadi2.client.data.thread.FakeThreadServer
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.ThreadStores
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** One question about the screen: what the server gets, and that it gets it once. */
class PointMessageTest {
    private val row = PointPick(PointSource("Numbers", PointRole.ROW, "Electricity", "Electricity RM 1,310", context = "Costs", windowTitle = "December", pageTitle = "Shop", pageUrl = "https://example.com/costs"), ScreenBox(0, 0, 10, 10), 7)
    private val asks = MutableStateFlow(false)

    private class Asked(val net: FakeNetwork, val stores: ThreadStores, val message: PointMessage) {
        val bodies: List<JsonObject> get() = net.sent.map { Json.parseToJsonElement(it).jsonObject }
    }

    private fun TestScope.asked(): Asked {
        val net = FakeNetwork(this).also { it.takesMessages() }
        val stores = ThreadStores(backgroundScope)
        return Asked(net, stores, PointMessage.to(stores, "b1", asks) { net.chat(it) })
    }

    private fun TestScope.pass(millis: Long = 100) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private fun Asked.refuses(status: HttpStatusCode, code: String, message: String) {
        net.routes["/thread/send"] = { status to """{"defined":false,"code":"$code","status":${status.value},"message":"$message"}""" }
    }

    @Test
    fun theServerGetsTheWordsAndWhatWasPicked() = runTest {
        val asked = asked()
        assertEquals(PointSending.Writing, asked.message.state.first())
        asked.message.send(" Why did this go up? ", listOf(row, row.copy(source = PointSource("Notes", PointRole.TEXT, "Milk", "Milk"))))
        assertEquals(PointSending.Sending, asked.message.state.first())
        pass()
        val body = asked.bodies.single()
        val picks = """[{"app":"Numbers","role":"row","label":"Electricity","text":"Electricity RM 1,310","context":"Costs","windowTitle":"December","pageTitle":"Shop","pageUrl":"https://example.com/costs"},{"app":"Notes","role":"text","label":"Milk","text":"Milk"}]"""
        assertEquals(Json.parseToJsonElement(picks), body["pointSources"])
        assertEquals(""""Why did this go up?"""" to """"b1"""", body["text"].toString() to body["botId"].toString())
        assertEquals(PointSending.Sent, asked.message.state.first())
    }

    @Test
    fun withoutAPickItIsAnOrdinaryMessage() = runTest {
        val asked = asked()
        asked.message.send("What time is it?", emptyList())
        pass()
        assertNull(asked.bodies.single()["pointSources"])
    }

    @Test
    fun howeverOftenItIsSentTheChatGetsItOnce() = runTest {
        val asked = asked()
        repeat(3) { asked.message.send("Why?", listOf(row)) }
        pass()
        asked.message.send("Why?", listOf(row))
        pass(60_000)
        assertEquals(1, asked.net.sent.size)
    }

    @Test
    fun whatTheServerRefusedCanBeWrittenAnewAndSent() = runTest {
        val asked = asked()
        asked.refuses(HttpStatusCode.BadRequest, "POINT_SOURCE_REFUSED", "No")
        asked.message.send("Why?", listOf(row))
        pass(60_000)
        val failed = assertIs<PointSending.Failed>(asked.message.state.first())
        assertEquals("POINT_SOURCE_REFUSED" to false, (failed.error as Nadi2Error.Http).code to failed.mayHaveIt)
        assertEquals(1, asked.net.sent.size, "never again by itself")
        asked.net.takesMessages()
        asked.message.send("Why so much?", listOf(row))
        pass()
        assertEquals(PointSending.Sent, asked.message.state.first())
        assertEquals(listOf(""""Why?"""", """"Why so much?""""), asked.bodies.map { it["text"].toString() })
        assertEquals(asked.bodies[0]["pointSources"], asked.bodies[1]["pointSources"], "the picks are still there")
        assertEquals(1, asked.stores.shown("b1")!!.state.value.messages.count { it.clientNonce != null }, "the refused one is gone from the chat")
    }

    @Test
    fun oneTheServerMayHaveGoesAgainAsTheSameMessage() = runTest {
        for (fail in listOf<Asked.() -> Unit>({ net.lost = 1 }, { refuses(HttpStatusCode.BadGateway, "BAD_GATEWAY", "") })) {
            val asked = asked()
            asked.fail()
            asked.message.send("Why?", listOf(row))
            runCurrent()
            assertTrue(assertIs<PointSending.Failed>(asked.message.state.first()).mayHaveIt)
            asked.net.takesMessages()
            asked.message.send("Why?", listOf(row))
            pass(60_000)
            assertEquals(PointSending.Sent, asked.message.state.first())
            assertEquals(2, asked.net.sent.size)
            assertEquals(asked.bodies[0], asked.bodies[1], "with the same nonce the server keeps one copy")
        }
    }

    @Test
    fun givenUpItDoesNotGoOutLater() = runTest {
        val asked = asked()
        asked.net.up = false
        asked.message.send("Why?", listOf(row))
        pass()
        assertIs<Nadi2Error.Network>(assertIs<PointSending.Failed>(asked.message.state.first()).error)
        asked.message.close(gaveUp = true)
        asked.net.up = true
        asked.stores.online()
        pass(60_000)
        assertTrue(asked.net.sent.isEmpty())
    }

    @Test
    fun closedWhileItWasSentItIsKeptForTheChat() = runTest {
        val asked = asked()
        asked.net.up = false
        asked.message.send("Why?", listOf(row))
        asked.message.close(gaveUp = true)
        pass()
        val chat = asked.stores.open("b1") { error("the chat finds the message") }
        assertEquals(Delivery.FAILED, chat.state.value.messages.single().delivery)
        asked.net.up = true
        asked.stores.online()
        pass(60_000)
        assertEquals(1, asked.net.sent.size)
    }

    @Test
    fun anOpenChatShowsItWithWhatWasPickedUntilTheServersCopyComes() = runTest {
        val net = FakeNetwork(this).also { it.takesMessages() }
        val stores = ThreadStores(backgroundScope)
        val chat = stores.open("b1") { net.chat(it) }
        val message = PointMessage.to(stores, "b1", asks) { error("the chat is open") }
        message.send("Why?", listOf(row))
        val shown = chat.state.value.messages.single()
        val card = MessagePart.PointedAt("Numbers", "Electricity", listOf("Electricity RM 1,310", "Costs", "December", "Shop", "https://example.com/costs"))
        assertEquals(listOf(card, MessagePart.Text("Why?")), shown.parts)
        fun created(id: String, blocks: String) = FakeThreadServer.decode(FakeThreadServer.event(11, "thread.message.created", """{"seq":4,"role":"user","messageId":"$id","blocks":[$blocks]}"""))
        val words = """{"kind":"text","text":"Why?"}"""
        chat.apply(created("other", words))
        assertEquals(2, chat.state.value.messages.size, "the same words without a pick are another message")
        chat.apply(created("m4", """{"kind":"point_source","app":"Numbers","role":"row","label":"Electricity","text":"Electricity RM 1,310"},$words"""))
        assertEquals(listOf("other", "m4"), chat.state.value.messages.map(ChatMessage::id))
        message.close(gaveUp = false)
        assertEquals(chat, stores.shown("b1"), "closing the question leaves the chat open")
    }

    @Test
    fun itSaysWhenThePersonHasToAnswerInTheAppFirst() = runTest {
        val asked = asked()
        asks.value = true
        assertEquals(PointSending.Writing, asked.message.state.first())
        asked.message.send("Why?", listOf(row))
        assertEquals(PointSending.Asking, asked.message.state.first())
    }
}
