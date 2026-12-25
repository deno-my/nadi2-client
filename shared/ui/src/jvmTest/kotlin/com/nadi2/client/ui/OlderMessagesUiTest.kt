package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Scrolling back through a chat while the server cannot be reached. */
@OptIn(ExperimentalTestApi::class)
class OlderMessagesUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val asked = AtomicInteger()

    @Volatile
    private var up = false

    @AfterTest
    fun close() = scope.cancel()

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun page(from: Int, to: Int) = (from..to).joinToString(",") { FakeChat.message("m$it", it % 10, if (it % 2 == 0) "user" else "bot", "Message $it").replace("\"seq\":${it % 10}", "\"seq\":$it") }

    private val store = ThreadStore(
        Nadi2AppApi(
            AppApiTransport(
                Nadi2Config("https://example.test"), { "t" },
                engine = MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/api/app/thread" -> respond("""{"threadId":"t","cursor":99,"olderCursor":40,"messages":[${page(40, 69)}]}""", HttpStatusCode.OK, json)
                        "/api/app/thread/messages" -> {
                            asked.incrementAndGet()
                            if (!up) {
                                kotlinx.coroutines.delay(100)
                                throw IOException("offline")
                            }
                            respond("""{"threadId":"t","olderCursor":null,"messages":[${page(10, 39)}]}""", HttpStatusCode.OK, json)
                        }
                        "/api/app/thread/events" -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                        else -> respond("""{"ok":true}""", HttpStatusCode.OK, json)
                    }
                },
            ),
        ),
        ChatTarget(botId = FakeChat.BOT), scope,
    )

    private fun ComposeUiTest.has(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.open() {
        store.start()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                Box(Modifier.requiredSize(390.dp, 700.dp)) { ChatScreen(store, ChatHeader("Writer", botColor = "#A97EFE", group = false, avatar = {}), wide = false, onBack = {}) }
            }
        }
        waitUntil(timeoutMillis = 5_000) { has("Message 69") }
    }

    /** Drags towards older messages a little at a time, as a reader does, until older ones are asked for. */
    private fun ComposeUiTest.readBack() {
        val before = asked.get()
        repeat(60) {
            if (asked.get() > before) return
            onNode(hasScrollToIndexAction()).performTouchInput { swipeDown(startY = centerY, endY = centerY + 40f, durationMillis = 200) }
            waitForIdle()
        }
    }

    private val offline = "You’re offline. Older messages will load when you’re back."

    private fun ComposeUiTest.place(text: String) = onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    /** The oldest message wholly in sight. */
    private fun ComposeUiTest.oldestShown() = (40..69).first { n -> onAllNodesWithText("Message $n").fetchSemanticsNodes().any { it.boundsInRoot.height > 10f && it.boundsInRoot.top > 120f } }

    @Test
    fun offlineItAsksOnceSaysSoAndKeepsThePlaceOnceOlderOnesLoad() = runComposeUiTest {
        open()
        readBack()
        waitUntil(timeoutMillis = 5_000) { store.state.value.olderWaits }
        // At the top, however long the reader stays, the server is not asked over and over.
        repeat(3) {
            onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
            waitForIdle()
        }
        waitFor(offline)
        waitForIdle()
        val before = asked.get()
        val until = System.currentTimeMillis() + 1_500
        while (System.currentTimeMillis() < until) {
            waitForIdle()
            Thread.sleep(20)
        }
        // The chat loads again every few seconds while its live connection is up, and asks once each time.
        assertTrue(asked.get() - before <= 1, "asked ${asked.get() - before} times")
        assertTrue(has(offline))

        // Reading a little further down when the network returns.
        onNode(hasScrollToIndexAction()).performTouchInput { swipeUp(startY = centerY, endY = centerY - 200f, durationMillis = 1_000) }
        waitForIdle()
        val message = "Message ${oldestShown() + 2}"
        val at = place(message)
        up = true
        waitUntil(timeoutMillis = 10_000) { !store.state.value.hasOlder && !store.state.value.offline }
        waitForIdle()
        // The notice over the messages is gone and the list is taller, but what is read stays where it is.
        assertTrue(kotlin.math.abs(place(message) - at) <= 1f, "moved from $at to ${place(message)}")
        assertEquals(10L, store.state.value.messages.first().seq)
    }

    private fun ComposeUiTest.waitFor(text: String) = waitUntil(timeoutMillis = 5_000) { has(text) }
}
