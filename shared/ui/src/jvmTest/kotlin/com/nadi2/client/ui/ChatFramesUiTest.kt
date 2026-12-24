@file:OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class, InternalComposeTracingApi::class)

package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonPrimitive

/**
 * An open chat in the whole home, a frame at a time, with the account's and the chats' live events:
 * where everything in it is while a bot replies, here and in another chat. On a Mac and on an iPhone.
 */
class MacChatFramesUiTest : ChatFrames(Device.MAC)

class PhoneChatFramesUiTest : ChatFrames(Device.PHONE)

enum class Device(val width: Int, val height: Int, val density: Float, val form: Nadi2FormFactor) {
    MAC(2200, 1400, 2f, Nadi2FormFactor.DESKTOP),
    PHONE(1179, 2556, 3f, Nadi2FormFactor.TOUCH),
}

abstract class ChatFrames(private val device: Device) {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() {
        Composer.setTracer(null)
        Dispatchers.resetMain()
    }

    /** Two bots' chats, A and B, on a made-up server with the account's and the chats' live events. */
    private class Server(private val messages: List<String>) {
        private val account = ByteChannel()
        private val chats = mapOf("a" to ByteChannel(), "b" to ByteChannel())
        private val seqs = mapOf("a" to AtomicInteger(100), "b" to AtomicInteger(100))
        val asked = CopyOnWriteArrayList<String>()
        @Volatile var working = ""
        @Volatile var previewOfB = "Ready."
        @Volatile var unreadB = false

        fun tell(event: String) = runBlocking {
            account.writeStringUtf8("data: $event\n\n")
            account.flush()
        }

        fun event(chat: String, type: String, payload: String, run: String = "r1") = runBlocking {
            val seq = seqs.getValue(chat).incrementAndGet()
            chats.getValue(chat).writeStringUtf8("""data: {"id":"e$seq","spaceId":"home","threadId":"t$chat","botId":"$chat","seq":$seq,"type":"$type","runId":"$run","createdAt":"2026-12-24T01:40:00.000Z","payload":$payload}""" + "\n\n")
            chats.getValue(chat).flush()
        }

        private fun bot(id: String, preview: String, unread: Boolean) =
            """{"id":"$id","spaceId":"home","name":"Bot ${id.uppercase()}","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":$unread,"parentBotId":null,"preview":${JsonPrimitive(preview)},"status":"${if (working == id) "running" else "idle"}","updatedAt":"2026-12-24T01:0${preview.length % 10}:00Z"}"""

        val engine = MockEngine { request ->
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            val stream = headersOf(HttpHeaders.ContentType, "text/event-stream")
            val path = request.url.encodedPath.removePrefix("/api/app")
            asked += "${request.method.value} $path ${request.url.parameters["botId"].orEmpty()}"
            when (path) {
                "/spaces" -> respond(
                    """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,"hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[${bot("a", "hi", false)},${bot("b", previewOfB, unreadB)}]}]}""",
                    HttpStatusCode.OK, json,
                )
                "/thread" -> respond("""{"threadId":"t","botId":"a","cursor":50,"olderCursor":null,"messages":[${messages.joinToString(",")}]}""", HttpStatusCode.OK, json)
                "/thread/events" -> respond(chats.getValue(request.url.parameters["botId"]!!), HttpStatusCode.OK, stream)
                "/thread/read" -> respond("""{"ok":true,"unreadAfterSeq":null}""", HttpStatusCode.OK, json)
                "/notifications/events" -> respond(account, HttpStatusCode.OK, stream)
                "/openapi.json" -> respond(
                    ServerRoute.entries.groupBy({ it.path }, { it.method.lowercase() }).entries.joinToString(",", """{"openapi":"3.1.0","paths":{""", "}}") { (path, methods) -> methods.joinToString(",", "\"$path\":{", "}") { "\"$it\":{}" } },
                    HttpStatusCode.OK, json,
                )
                "/thread/pins", "/thread/side-chats", "/skills" -> respond("[]", HttpStatusCode.OK, json)
                "/files/art1", "/files/art2" -> respond(PICTURE, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/png"))
                else -> respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
            }
        }
    }

    /** Something in the chat, by its node: a row made anew is another one. */
    private data class Place(val node: Int, val top: Float, val height: Int, val words: String, val bubble: Boolean) {
        val bottom get() = top + height
    }

    /** What the open chat shows in one frame, the message box with it, and how far it is scrolled. */
    private data class Frame(val label: String, val places: List<Place>, val scroll: Float?)

    private class Recorder(private val test: DesktopComposeUiTest) {
        val frames = ArrayList<Frame>()

        /** How often each composable was drawn anew. */
        private val composed = HashMap<String, Int>()

        fun drawn(vararg names: String): Map<String, Int> = synchronized(composed) { names.associateWith { composed[it] ?: 0 } }

        init {
            Composer.setTracer(object : CompositionTracer {
                override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                    synchronized(composed) { composed.merge(info.substringBefore(" (").substringAfterLast('.'), 1, Int::plus) }
                }
                override fun traceEventEnd() = Unit
                override fun isTraceInProgress() = true
            })
        }

        private fun words(node: SemanticsNode): String =
            node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty().ifEmpty { node.children.firstNotNullOfOrNull { words(it).ifEmpty { null } }.orEmpty() }.take(24)

        private fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)

        fun look(label: String): Frame {
            val scrolls = test.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true).fetchSemanticsNodes()
            val list = scrolls.firstOrNull { list -> all(list).any { it.config.getOrNull(SemanticsProperties.TestTag) == BUBBLE_TAG } }
            val box = test.onAllNodes(hasTestTag(MESSAGE_BOX_TAG), useUnmergedTree = true).fetchSemanticsNodes()
            val places = (box + list?.let(::all).orEmpty()).map { Place(it.id, it.positionInRoot.y, it.size.height, words(it), bubble = it.config.getOrNull(SemanticsProperties.TestTag) == BUBBLE_TAG) }
            return Frame(label, places, list?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke())
        }

        fun step(label: String, count: Int) = repeat(count) {
            // The made-up server's connection has its turn.
            Thread.sleep(3)
            test.mainClock.advanceTimeByFrame()
            frames += look(label)
        }
    }

    private companion object {
        val PICTURE: ByteArray = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(300, 500, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
    }

    private val rich = listOf(
        """{"kind":"steps","durationMs":12040,"steps":[{"label":"Web search","count":1,"outcomes":{"succeeded":1}}]},{"kind":"text","text":"See [the site](https://example.org/a) and `code`, with ${'$'}x^2 + y^2${'$'} in it."}""",
        """{"kind":"text","text":"# Plan\n\n1. One\n2. Two\n   - inner\n\n> quoted\n\n| A | B |\n|---|---|\n| 1 | 2 |\n\n```kotlin\nval a = 1\n```\n\n${"$$"}\\frac{a}{b}${"$$"}\n\n```mermaid\ngraph TD; A-->B\n```"}""",
        """{"kind":"image","artifactId":"art1","name":"One.png","mimeType":"image/png"}""",
        """{"kind":"page","pageId":"p1","version":1,"title":"A page"},{"kind":"file","artifactId":"f1","name":"n.md","mimeType":"text/markdown","size":4096}""",
        """{"kind":"text","text":"Last words https://example.org/b"}""",
    )

    private val long = "A sentence of the reply that is long enough to take more than one line of the chat on a phone. ".repeat(6).trim()

    private fun message(id: Int, role: String, text: String) =
        """{"id":"m$id","threadId":"t","seq":$id,"role":"$role","blocks":[{"kind":"text","text":${JsonPrimitive(text)}}],${if (role == "bot") "\"botId\":\"a\"," else ""}"createdAt":"2026-12-24T01:${10 + id}:00.000Z"}"""

    private val plain = (1..20).map { message(it, if (it % 2 == 1) "user" else "bot", if (it % 4 == 0) "Message $it. $long" else "Message $it") }

    private fun home(messages: List<String> = plain, fontScale: Float = 1f, run: DesktopComposeUiTest.(Server, Recorder) -> Unit) = runDesktopComposeUiTest(device.width, device.height) {
        val server = Server(messages)
        val config = Nadi2Config()
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = server.engine)
        runBlocking {
            tokens.saveToken(config, "t")
            tokens.saveLastServer(config)
            session.restore()
        }
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(device.density, fontScale)) {
                Nadi2Theme(darkTheme = false, formFactor = device.form) {
                    Box(Modifier.fillMaxSize()) {
                        HomeScreen(session, session.state.value as SessionState.SignedIn, preferences = InMemoryLocalPreferences(mapOf(SidebarViewModel.KEY_EXPANDED to true)), start = HomeStart(chatWithBot = "a"))
                    }
                }
            }
        }
        mainClock.autoAdvance = false
        val recorder = Recorder(this)
        var tries = 0
        while (recorder.look("").places.size < 5 && tries++ < 400) {
            Thread.sleep(5)
            mainClock.advanceTimeByFrame()
        }
        // Until the pictures are read and nothing is on its way.
        repeat(90) {
            Thread.sleep(2)
            mainClock.advanceTimeByFrame()
        }
        run(server, Recorder(this))
    }

    private fun text(words: String) = """{"kind":"text","text":${JsonPrimitive(words)}}"""
    private val steps = """{"kind":"steps","durationMs":9000,"steps":[{"label":"Web search","count":1,"outcomes":{"succeeded":1}}]}"""

    private fun Server.starts(trigger: String = "user") = event("a", "run.started", """{"trigger":"$trigger"}""")

    private fun Server.writes(seen: Recorder, text: String) = text.chunked(90).forEach {
        event("a", "thread.progress", """{"delta":${JsonPrimitive(it)},"streaming":true}""")
        seen.step("writing", 3)
    }

    private fun Server.uses(seen: Recorder) {
        event("a", "agent.tool.called", """{"name":"web_search","executionId":"x"}""")
        seen.step("tool", 4)
        event("a", "agent.tool.completed", """{"name":"web_search","executionId":"x","outcome":"succeeded"}""")
        seen.step("tool", 4)
    }

    private fun Server.saves(id: String, vararg blocks: String) = event("a", "thread.message.created", """{"role":"bot","messageId":"$id","blocks":[${blocks.joinToString(",")}]}""")

    /** Where each bubble is, by its words. A row can be made anew, but only in its place. */
    private fun Frame.bubbles(from: String): List<Pair<Float, Float>> = places.filter { it.bubble && it.words.startsWith(from) }.map { it.top to it.bottom }

    private fun List<Frame>.assertStill(of: String) {
        val first = first().bubbles(of)
        assertTrue(first.isNotEmpty(), "no $of")
        forEachIndexed { i, frame -> assertEquals(first, frame.bubbles(of), "$of moved in frame $i (${frame.label})") }
    }

    private fun Frame.bottom(of: String) = bubbles(of).maxOf { it.second }

    @Test
    fun anotherChatsReplyChangesNothingInTheOpenOne() {
        val messages = plain.take(12) + rich.mapIndexed { i, blocks -> """{"id":"r${i + 1}","threadId":"t","seq":${i + 31},"role":"bot","blocks":[$blocks],"botId":"a","createdAt":"2026-12-24T01:${30 + i}:00.000Z"}""" }
        home(messages) { server, seen ->
            val parts = arrayOf("OpenChat", "ChatScreen", "MessageRow", "BubbleText", "WorkingRow")
            val before = seen.drawn(*parts)
            assertTrue(before.getValue("MessageRow") == 0, "the tracer counts from here")
            server.asked.clear()
            seen.step("idle", 10)
            // What the account hears as bot B is written to from another device, works and finishes.
            server.working = "b"
            server.tell("""{"type":"roster"}""")
            server.tell("""{"type":"runs"}""")
            seen.step("b works", 40)
            onAllNodesWithText("Working…", useUnmergedTree = true).fetchSemanticsNodes().let { if (device == Device.MAC) assertEquals(1, it.size) }
            server.working = ""
            server.unreadB = true
            server.previewOfB = "Here is what you asked for."
            server.tell("""{"type":"runs"}""")
            server.tell("""{"type":"alert","alert":{"kind":"completion","title":"Bot B","body":"Here is what you asked for.","botId":"b","spaceId":"home","threadId":"tb"}}""")
            server.tell("""{"type":"roster"}""")
            seen.step("b is done", 60)
            assertTrue(server.asked.count { it.startsWith("GET /spaces") } >= 2, "${server.asked}")
            assertTrue(server.asked.none { "/thread" in it }, "the open chat is not read again: ${server.asked}")
            // The same rows, each in its place, and none of them drawn again.
            for (frame in seen.frames) assertEquals(seen.frames.first().copy(label = frame.label), frame)
            assertEquals(before, seen.drawn(*parts))
        }
    }

    /** The server can end a run well after its reply is saved, and the bot shows as at work again meanwhile. */
    @Test
    fun aReplyStaysWhereItIsAsItIsSavedAndItsRunEnds() {
        for (words in listOf("Reply in one line.", "Reply. $long")) for (late in listOf(4, 85)) home { server, seen ->
            seen.step("idle", 3)
            server.starts()
            seen.step("started", 10)
            // The room for the bot at work was there already.
            seen.frames.assertStill("Message 20")
            val end = seen.frames.first().bottom("Message 20")
            server.writes(seen, words)
            assertEquals(end, seen.frames.last().bottom("Reply"))
            seen.frames.clear()
            seen.step("written", 1)
            server.saves("new", text(words))
            seen.step("saved", late)
            server.event("a", "run.completed", "{}")
            server.tell("""{"type":"runs"}""")
            seen.step("ended", 40)
            seen.frames.assertStill("Reply")
            seen.frames.assertStill("Message 20")
        }
    }

    @Test
    fun aReplyOfSeveralMessagesWithToolsOnlyGrows() = home { server, seen ->
        seen.step("idle", 3)
        val end = seen.frames.first().bottom("Message 20")
        server.starts()
        server.writes(seen, "Reply one.")
        server.saves("n1", text("Reply one."))
        seen.step("saved", 70)
        assertEquals(end, seen.frames.last().bottom("Reply"))
        server.uses(seen)
        server.writes(seen, "Second message.")
        seen.frames.clear()
        seen.step("written", 1)
        assertEquals(end, seen.frames.last().bottom("Second"))
        server.saves("n2", steps, text("Second message."))
        seen.step("saved", 70)
        server.event("a", "run.completed", "{}")
        seen.step("ended", 40)
        for (words in listOf("Message 20", "Reply", "Second")) seen.frames.assertStill(words)
    }

    /** Such as one another bot started, which only shows that the bot is at work. */
    @Test
    fun aRunThatSaysNothingMovesNothing() {
        for (size in listOf(1f, 1.6f)) home(fontScale = size) { server, seen ->
            seen.step("idle", 3)
            server.starts("bot_message")
            seen.step("started", 12)
            onNodeWithText("Thinking", substring = true, useUnmergedTree = true).assertExists()
            server.event("a", "run.completed", "{}")
            seen.step("ended", 20)
            seen.frames.assertStill("Message 20")
            assertEquals(setOf(0f), seen.frames.map { it.scroll }.toSet())
        }
    }

    @Test
    fun whoeverReadsFurtherUpIsNotMoved() = home { server, seen ->
        val list = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyDescendant(hasTestTag(BUBBLE_TAG)), useUnmergedTree = true)[0]
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 900f * device.density) }
        seen.step("scrolled", 40)
        val shown = seen.frames.last().places.first { it.bubble && it.top > 0 }.words
        assertTrue(seen.frames.last().bubbles("Message 20").isEmpty())
        seen.frames.clear()
        seen.step("up", 1)
        server.starts()
        seen.step("started", 6)
        server.writes(seen, "Reply. $long")
        server.saves("new", text("Reply. $long"))
        seen.step("saved", 70)
        server.event("a", "run.completed", "{}")
        seen.step("ended", 20)
        seen.frames.assertStill(shown)
    }
}
