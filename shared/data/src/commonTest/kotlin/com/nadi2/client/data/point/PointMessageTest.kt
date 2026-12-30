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
import kotlin.test.assertFalse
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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** One question about the screen: what the server gets, and that it gets it once. */
class PointMessageTest {
    private val row = PointPick(PointSource("Numbers", PointRole.ROW, "Electricity", "Electricity RM 1,310", context = "Costs", windowTitle = "December", pageTitle = "Shop", pageUrl = "https://example.com/costs"), ScreenBox(0, 0, 10, 10), 7)
    private val asks = MutableStateFlow(false)

    private class Asked(val net: FakeNetwork, val stores: ThreadStores, val chat: PointChat) {
        val message = chat.message()
        val bodies: List<JsonObject> get() = net.sent.map { Json.parseToJsonElement(it).jsonObject }
    }

    private fun TestScope.asked(computer: () -> PointComputer? = { null }): Asked {
        val net = FakeNetwork(this).also { it.takesMessages() }
        val stores = ThreadStores(backgroundScope)
        return Asked(net, stores, PointChat.of(stores, "b1", asks, computer) { net.chat(it) })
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
    fun itSaysWhichComputerItWasAskedOnWithAPickOrWithout() = runTest {
        var here: PointComputer? = PointComputer("d1")
        val asked = asked { here }
        fun ask(picks: List<PointPick>) = asked.chat.message().send("Why?", picks).also { pass() }
        ask(listOf(row))
        ask(emptyList())
        here = PointComputer(null)
        ask(listOf(row))
        here = null
        ask(listOf(row))
        assertEquals(listOf("""{"id":"d1"}""", """{"id":"d1"}""", "{}", null), asked.bodies.map { it["pointComputer"]?.toString() })
        asked.chat.store.send("An ordinary message")
        pass()
        assertNull(asked.bodies.last()["pointComputer"])
    }

    @Test
    fun aQuestionKeepsTheComputerItWasAskedOnHoweverLateItIsSent() = runTest {
        var here = PointComputer("d1")
        val asked = asked { here }
        val answers = asked.net.routes.getValue("/thread/send")
        asked.net.routes["/thread/send"] = { error("no connection") }
        asked.message.send("Why?", listOf(row))
        pass(10)
        here = PointComputer("d2")
        val next = ThreadStores(backgroundScope, asked.stores.close())
        asked.net.routes["/thread/send"] = answers
        next.sendWaiting("b1") { asked.net.chat(it) }
        pass()
        assertEquals(2, asked.net.sent.size)
        assertEquals("""{"id":"d1"}""", asked.bodies[0]["pointComputer"].toString())
        assertEquals(asked.bodies[0], asked.bodies[1])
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
        assertEquals(1, asked.chat.store.state.value.messages.count { it.clientNonce != null }, "the refused one is gone from the chat")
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
        asked.message.giveUp()
        asked.chat.close()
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
        asked.message.giveUp()
        asked.chat.close()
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
        val message = PointChat.of(stores, "b1", asks) { error("the chat is open") }.message()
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
    }

    private val picture = PointPicture(byteArrayOf(1, 2, 3), 200, 100)
    private val area = PointPick(PointSource("Numbers", PointRole.REGION, "Area", windowTitle = "December", pageUrl = "https://example.com/costs", picture = picture), ScreenBox(0, 0, 100, 50), 7, marked = true)
    private fun Asked.removed() = net.asked.filter { it.endsWith("/remove") }

    @Test
    fun aPictureIsStoredFirstAndTheMessageNamesItAndItsWindow() = runTest {
        val asked = asked()
        asked.message.send("Which month?", listOf(area, row))
        pass()
        val thread = asked.chat.store.threadId!!
        val upload = asked.net.uploads.single()
        assertEquals(mapOf("botId" to "b1", "mimeType" to "image/png", "expectedThreadId" to thread, "pointSource" to "1"), upload - "clientNonce")
        val body = asked.bodies.single()
        assertEquals(Json.parseToJsonElement("""["f1"]""") to """"$thread"""", body["artifactIds"] to body["expectedThreadId"].toString())
        assertEquals(Json.parseToJsonElement("""{"app":"Numbers","role":"region","label":"Area","windowTitle":"December","pageUrl":"https://example.com/costs","imageArtifactId":"f1"}"""), body["pointSources"]!!.jsonArray.first())
        assertNull(body["pointSources"]!!.jsonArray.last().jsonObject["imageArtifactId"])
        assertEquals(setOf("botId", "text", "artifactIds", "pointSources", "expectedThreadId", "clientNonce"), body.keys, "nothing tells the bot to keep to the picture")
        assertEquals(PointSending.Sent, asked.message.state.first())
        asked.message.giveUp()
        pass()
        assertTrue(asked.removed().isEmpty(), "the chat has it now")
    }

    @Test
    fun twoTriesStoreThePictureOnce() = runTest {
        val lostSend = asked()
        lostSend.net.lost = 1
        lostSend.message.send("Why?", listOf(area))
        pass()
        assertTrue(lostSend.message.state.first().let { it is PointSending.Sent || !(it as PointSending.Failed).ofPicture })
        pass(60_000)
        assertEquals(1 to 2, lostSend.net.uploads.size to lostSend.net.sent.size)
        assertEquals(lostSend.bodies[0], lostSend.bodies[1])

        val lostUpload = asked()
        val stores = lostUpload.net.routes.getValue("/files")
        lostUpload.net.routes["/files"] = { error("the answer is lost") }
        lostUpload.message.send("Why?", listOf(area))
        pass(10)
        assertTrue(assertIs<PointSending.Failed>(lostUpload.message.state.first()).ofPicture)
        lostUpload.net.routes["/files"] = stores
        lostUpload.message.send("Why?", listOf(area))
        pass()
        assertEquals(1, lostUpload.net.uploads.map { it["clientNonce"] }.toSet().size, "the server knows it by its nonce")
        assertEquals(1, lostUpload.net.sent.size)
    }

    @Test
    fun aRefusedQuestionKeepsItsPictureForTheNextAndGivenUpItIsRemoved() = runTest {
        val asked = asked()
        asked.refuses(HttpStatusCode.BadRequest, "BAD_REQUEST", "No")
        for (words in listOf("Why?", "Why so much?")) asked.message.send(words, listOf(area)).also { pass() }
        assertEquals(1 to 2, asked.net.uploads.size to asked.net.sent.size)
        assertTrue(asked.removed().isEmpty())
        asked.message.giveUp()
        asked.chat.close()
        pass()
        assertEquals(listOf("/artifacts/f1/remove"), asked.removed(), "also when the chat is left at once")
    }

    @Test
    fun aPictureTheServerMayHaveInTheChatIsNotRemoved() = runTest {
        val asked = asked()
        asked.refuses(HttpStatusCode.BadGateway, "BAD_GATEWAY", "")
        asked.message.send("Why?", listOf(area))
        pass()
        assertFalse(asked.message.takeBack())
        asked.message.giveUp()
        pass()
        assertTrue(asked.removed().isEmpty())
    }

    @Test
    fun aPictureThatWasTakenOutIsNeverSentLater() = runTest {
        val asked = asked()
        val stores = asked.net.routes.getValue("/files")
        asked.net.routes["/files"] = { if (asked.net.uploads.size == 2) error("no connection") else stores() }
        asked.message.send("Why?", listOf(area, area.copy(source = area.source.copy(picture = PointPicture(ByteArray(1), 20, 20)))))
        pass(10)
        assertTrue(assertIs<PointSending.Failed>(asked.message.state.first()).ofPicture)
        assertTrue(asked.message.takeBack())
        assertEquals(PointSending.Writing, asked.message.state.first())
        asked.net.routes["/files"] = stores
        asked.stores.online()
        pass(60_000)
        assertTrue(asked.net.sent.isEmpty(), "not by itself")
        assertEquals(1, asked.removed().size, "and the one that was stored is gone")
        asked.message.send("Why?", listOf(row))
        pass()
        assertNull(asked.bodies.single()["artifactIds"])
        assertEquals(PointSending.Sent, asked.message.state.first())
    }

    @Test
    fun aRefusedPictureKeepsTheWords() = runTest {
        val asked = asked()
        asked.net.routes["/files"] = { HttpStatusCode.BadRequest to """{"code":"BAD_REQUEST","status":400,"message":"No"}""" }
        asked.message.send("Why?", listOf(area))
        pass(60_000)
        assertEquals(false to true, assertIs<PointSending.Failed>(asked.message.state.first()).let { it.mayHaveIt to it.ofPicture })
        assertEquals(1 to 0, asked.net.uploads.size to asked.net.sent.size)
        assertTrue(asked.message.takeBack())
        asked.message.send("Why?", emptyList())
        pass()
        assertEquals(""""Why?"""", asked.bodies.single()["text"].toString())
    }

    @Test
    fun theChatShowsThePictureUntilTheServersCopyComes() = runTest {
        val net = FakeNetwork(this).also { it.takesMessages() }
        val stores = ThreadStores(backgroundScope)
        val chat = stores.open("b1") { net.chat(it) }
        PointChat.of(stores, "b1", asks) { error("the chat is open") }.message().send("Why?", listOf(area))
        val shown = chat.state.value.messages.single()
        assertEquals(listOf(MessagePart.PointedAt("Numbers", "Area", listOf("December", "https://example.com/costs")), MessagePart.Image("", "screen-region.png", "image/png"), MessagePart.Text("Why?")), shown.parts)
        val blocks = """{"kind":"point_source","app":"Numbers","role":"region","label":"Area"},{"kind":"image","artifactId":"f1","name":"screen-region.png","mimeType":"image/png"},{"kind":"text","text":"Why?"}"""
        chat.apply(FakeThreadServer.decode(FakeThreadServer.event(11, "thread.message.created", """{"seq":4,"role":"user","messageId":"m4","blocks":[$blocks]}""")))
        assertEquals(listOf("m4"), chat.state.value.messages.map(ChatMessage::id))
    }

    /** A new password ends the session, and the same person goes on with another. */
    @Test
    fun theNextSessionSendsAQuestionWithAllThatWasPicked() = runTest {
        val asked = asked()
        val answers = asked.net.routes.getValue("/thread/send")
        asked.net.routes["/thread/send"] = { error("no connection") }
        asked.message.send("Which month?", listOf(area, row))
        pass(10)
        val next = ThreadStores(backgroundScope, asked.stores.close())
        asked.net.routes["/thread/send"] = answers
        next.sendWaiting("b1") { asked.net.chat(it) }
        pass()
        assertEquals(1 to 2, asked.net.uploads.size to asked.net.sent.size)
        assertEquals(asked.bodies[0], asked.bodies[1], "with the picks, the file of the picture and the thread")
        assertEquals(emptyMap(), next.close())
    }

    @Test
    fun inTheNextSessionAPictureGoesOnlyWhenTheServerCannotHaveTheQuestion() = runTest {
        for ((status, removed) in listOf(HttpStatusCode.BadRequest to 1, HttpStatusCode.BadGateway to 0)) {
            val asked = asked()
            asked.refuses(status, "NO", "")
            asked.message.send("Why?", listOf(area))
            pass(10)
            val store = ThreadStores(backgroundScope, asked.stores.close()).open("b1") { asked.net.chat(it) }
            store.discard(store.state.value.messages.single().id)
            pass()
            assertEquals(removed, asked.removed().size, "$status")
        }
    }

    @Test
    fun aPictureIsNotInWhatIsPrinted() {
        assertFalse("December" in area.toString() || "example.com" in area.toString() || "[1, 2, 3]" in area.toString(), area.toString())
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
