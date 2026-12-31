package com.nadi2.client.data.appcards

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** What the app and a connected app's card say to each other. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppCardHostTest {
    private val reader = AppCardReader("secret")

    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    private fun raw(message: String, gesture: Long? = null, pass: String = "secret", type: String = "nadi2-card:view") =
        """{"type":"$type","pass":"$pass","gesture":$gesture,"message":$message}"""

    private inner class Card(scope: TestScope, tools: Boolean = false, words: Boolean = true, var answer: suspend () -> Nadi2Result<JsonObject> = { Nadi2Result.Success(json("""{"content":[1]}""")) }) {
        val said = mutableListOf<String>()
        val opened = mutableListOf<String>()
        val offered = mutableListOf<String>()
        val called = mutableListOf<String>()
        val heights = mutableListOf<Double>()
        var started = 0
        var time = Instant.fromEpochSeconds(0)
        val host = AppCardHost(
            input = json("""{"text":"Hello"}"""),
            result = json("""{"content":[]}"""),
            context = json("""{"theme":"light"}"""),
            toolInfo = json("""{"tool":{"name":"speak"}}"""),
            domains = AppCardDomains(listOf("https://api.example.com")),
            actions = AppCardActions(
                openLink = opened::add,
                offerWords = if (words) ({ offered += it }) else null,
                callTool = if (tools) ({ name, arguments -> called += "$name $arguments"; answer() }) else null,
            ),
            scope = scope,
            now = { time },
            onStarted = { started++ },
            onHeight = heights::add,
            send = { said += it.toString() },
        )

        /** What the app says to [message], sent by the card. */
        fun tell(message: String, gesture: Long? = null): List<String> {
            said.clear()
            reader.read(raw(message, gesture))?.let(host::receive)
            return said.toList()
        }

        fun ask(method: String, params: String = "{}", gesture: Long? = null) = tell("""{"jsonrpc":"2.0","id":1,"method":"$method","params":$params}""", gesture)

        fun start() {
            ask("ui/initialize")
            tell(READY)
        }
    }

    @Test
    fun aCardStartsAndThenHearsWhatTheToolDid() = runTest {
        val card = Card(this)
        assertEquals(emptyList(), card.tell(READY), "it has not asked how to start")
        assertEquals(
            listOf(
                """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2026-01-26","hostInfo":{"name":"Nadi Bot","version":"1.0.0"},"hostCapabilities":{"openLinks":{},""" +
                    """"message":{"text":{}},"experimental":{"openai/message":{}},"sandbox":{"csp":{"connectDomains":["https://api.example.com"]}}},""" +
                    """"hostContext":{"theme":"light","toolInfo":{"tool":{"name":"speak"}}}}}""",
            ),
            card.ask("ui/initialize"),
        )
        assertEquals(1, card.started)
        assertEquals(
            listOf(
                """{"jsonrpc":"2.0","method":"ui/notifications/tool-input","params":{"arguments":{"text":"Hello"}}}""",
                """{"jsonrpc":"2.0","method":"ui/notifications/tool-result","params":{"content":[]}}""",
            ),
            card.tell(READY),
        )
        assertEquals(emptyList(), card.tell(READY), "once is enough")
    }

    @Test
    fun laterChangesReachARunningCardOnly() = runTest {
        val card = Card(this)
        card.host.updateResult(json("""{"content":["a"]}"""))
        card.ask("ui/initialize")
        card.host.updateContext(json("""{"theme":"dark"}"""))
        assertEquals(
            listOf("""{"arguments":{"text":"Hello"}}""", """{"content":["a"]}""", """{"theme":"dark"}"""),
            card.tell(READY).map { json(it)["params"].toString() },
        )
        card.said.clear()
        card.host.updateContext(json("""{"theme":"dark"}"""))
        card.host.updateResult(json("""{"content":["a"]}"""))
        assertEquals(emptyList(), card.said, "nothing changed")
        card.host.updateResult(json("""{"content":["b"]}"""))
        assertEquals(listOf("""{"jsonrpc":"2.0","method":"ui/notifications/tool-result","params":{"content":["b"]}}"""), card.said)
    }

    @Test
    fun aToolRunsThroughTheServer() = runTest {
        val card = Card(this, tools = true)
        assertEquals(true, "serverTools" in card.ask("ui/initialize").single())
        card.ask("tools/call", """{"name":"list_voices","arguments":{"page":2}}""")
        runCurrent()
        assertEquals(listOf("""list_voices {"page":2}"""), card.called)
        assertEquals(listOf("""{"jsonrpc":"2.0","id":1,"result":{"content":[1]}}"""), card.said)
    }

    @Test
    fun aToolTheServerRefusesIsAnErrorOnTheCard() = runTest {
        val card = Card(this, tools = true, answer = { Nadi2Result.Failure(Nadi2Error.Http(403, "This card can't run that tool.")) })
        card.ask("tools/call", """{"name":"delete_voice"}""")
        runCurrent()
        assertEquals(listOf("delete_voice {}"), card.called)
        assertEquals(listOf("""{"jsonrpc":"2.0","id":1,"error":{"code":-32000,"message":"This card can't run that tool."}}"""), card.said)
    }

    @Test
    fun withoutTheServersRouteNoToolRuns() = runTest {
        val card = Card(this)
        assertEquals(false, "serverTools" in card.ask("ui/initialize").single())
        assertEquals(listOf(NOT_FOUND), card.ask("tools/call", """{"name":"list_voices"}"""))
    }

    @Test
    fun aMalformedToolCallNeverReachesTheServer() = runTest {
        val card = Card(this, tools = true)
        for (params in listOf("{}", """{"name":""}""", """{"name":7}""", """{"name":"${"a".repeat(201)}"}""", """{"name":"x","arguments":[1]}""", """{"name":"x","arguments":null}""", "[]")) {
            assertEquals(listOf(NOT_FOUND), card.ask("tools/call", params), params)
        }
        runCurrent()
        assertEquals(emptyList(), card.called)
    }

    @Test
    fun anAnswerAfterTheCardClosedIsNotSaid() = runTest {
        val answer = CompletableDeferred<Nadi2Result<JsonObject>>()
        val card = Card(this, tools = true, answer = { answer.await() })
        card.start()
        card.ask("tools/call", """{"name":"x"}""")
        runCurrent()
        card.host.close()
        assertEquals(listOf("""{"jsonrpc":"2.0","id":"nadi2-teardown","method":"ui/resource-teardown","params":{}}"""), card.said)
        answer.complete(Nadi2Result.Success(json("{}")))
        runCurrent()
        assertEquals(1, card.said.size)
        assertEquals(emptyList(), card.ask("ping"))
    }

    @Test
    fun aLinkNeedsATapAndEachTapOpensOne() = runTest {
        val card = Card(this)
        val link = """{"url":"https://example.com/a"}"""
        val denied = """{"jsonrpc":"2.0","id":1,"error":{"code":-32000,"message":"Link opening denied"}}"""
        assertEquals(listOf(denied), card.ask("ui/open-link", link))
        assertEquals(listOf("""{"jsonrpc":"2.0","id":1,"result":{}}"""), card.ask("ui/open-link", link, gesture = 1))
        assertEquals(listOf(denied), card.ask("ui/open-link", link, gesture = 1), "the same tap again")
        assertEquals(listOf("https://example.com/a"), card.opened)
    }

    @Test
    fun onlyWebAndMailLinksOpen() = runTest {
        val card = Card(this)
        val bad = listOf("javascript:alert(1)", "file:///etc/passwd", "data:text/html,x", "nadi2://x", "https://", "https://a.com/${"a".repeat(4_100)}")
        bad.forEachIndexed { i, url -> assertEquals(true, "Invalid URL" in card.ask("ui/open-link", """{"url":"$url"}""", i + 1L).single(), url) }
        card.ask("ui/open-link", """{"url":"mailto:hi@example.com"}""", 1)
        assertEquals(listOf("mailto:hi@example.com"), card.opened, "a refused link used up no tap")
    }

    @Test
    fun wordsGoInTheMessageBoxAfterATap() = runTest {
        val card = Card(this)
        val words = """{"role":"user","content":[{"type":"text","text":"Make  it\n louder"},{"type":"image"}]}"""
        assertEquals(true, "denied" in card.ask("ui/message", words).single())
        card.ask("ui/message", words, 1)
        assertEquals(listOf("Make it louder"), card.offered)
        for (bad in listOf("""{"role":"assistant","content":{"type":"text","text":"x"}}""", """{"role":"user"}""", """{"role":"user","content":{"type":"text","text":"${"a".repeat(2_001)}"}}""")) {
            assertEquals(true, "Invalid message format" in card.ask("ui/message", bad, 2).single())
        }
    }

    @Test
    fun wordsComeAtMostTenTimesAMinute() = runTest {
        val card = Card(this)
        val words = """{"role":"user","content":{"type":"text","text":"x"}}"""
        for (tap in 1L..11L) card.ask("ui/message", words, tap)
        assertEquals(10, card.offered.size)
        card.time += 61.seconds
        card.ask("ui/message", words, 12)
        assertEquals(11, card.offered.size)
    }

    @Test
    fun aChatThatIsOnlyReadTakesNoWords() = runTest {
        val card = Card(this, words = false)
        assertEquals(false, "openai/message" in card.ask("ui/initialize").single())
        assertEquals(listOf(NOT_FOUND), card.ask("ui/message", """{"role":"user","content":{"type":"text","text":"x"}}""", 1))
    }

    @Test
    fun whatTheAppDoesNotKnowIsRefusedOrIgnored() = runTest {
        val card = Card(this, tools = true)
        for (method in listOf("resources/read", "ui/update-model-context", "sampling/createMessage", "eval")) assertEquals(listOf(NOT_FOUND), card.ask(method), method)
        assertEquals(listOf("""{"jsonrpc":"2.0","id":1,"result":{"mode":"inline"}}"""), card.ask("ui/request-display-mode", """{"mode":"fullscreen"}"""))
        for (noise in listOf(
            """{"jsonrpc":"2.0","method":"ui/open-link","params":{"url":"https://example.com"}}""", """{"jsonrpc":"2.0","id":"nadi2-teardown","result":{}}""",
            """{"jsonrpc":"2.0","id":null,"method":"ping"}""", """{"jsonrpc":"2.0","id":true,"method":"ping"}""", """{"jsonrpc":"2.0","id":{},"method":"ping"}""",
            """{"jsonrpc":"2.0","id":1,"method":7}""",
        )) assertEquals(emptyList(), card.tell(noise, 1), noise)
        assertEquals(emptyList(), card.opened)
    }

    @Test
    fun onlyAPlainHeightIsTaken() = runTest {
        val card = Card(this)
        for (height in listOf("120.5", "-1", "\"90\"", "null", "1e999", "0")) card.tell("""{"jsonrpc":"2.0","method":"ui/notifications/size-changed","params":{"height":$height}}""")
        assertEquals(listOf(120.5, 0.0), card.heights)
        assertEquals(listOf(44, 121, 320, 320), listOf(0.0, 120.5, 320.0, 1e12).map { appCardHeight(it, 44, 320) })
    }

    @Test
    fun wordsFromElsewhereTooLongOrBrokenAreDropped() {
        val ping = """{"jsonrpc":"2.0","id":1,"method":"ping"}"""
        assertEquals(3, assertNotNull(reader.read(raw(ping, 3))).gesture)
        assertNull(reader.read(raw(ping, pass = "guess")))
        assertNull(reader.read(raw(ping, type = "nadi2-page:reply")))
        assertNull(AppCardReader("").read(raw(ping, pass = "")))
        assertNull(reader.read(raw("""{"id":1,"method":"ping"}""")))
        assertNull(reader.read(raw("7")))
        assertNull(reader.read("{"))
        assertNull(reader.read(raw("""{"jsonrpc":"2.0","method":"x","params":"${"a".repeat(65_000)}"}""")))
        assertNull(reader.read(raw("""{"jsonrpc":"2.0","method":"x","params":${"[".repeat(20_000)}${"]".repeat(20_000)}}""")))
        assertNull(assertNotNull(reader.read("""{"type":"nadi2-card:view","pass":"secret","gesture":"3","message":$ping}""")).gesture, "a gesture is a number")
    }

    private companion object {
        const val READY = """{"jsonrpc":"2.0","method":"ui/notifications/initialized"}"""
        const val NOT_FOUND = """{"jsonrpc":"2.0","id":1,"error":{"code":-32601,"message":"Method not found"}}"""
    }
}
