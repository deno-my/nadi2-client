package com.nadi2.client.computer.host

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.computer.helper.HelperBackend
import com.nadi2.client.computer.helper.HelperProcess
import com.nadi2.client.computer.helper.PointHelper
import com.nadi2.client.computer.helper.SharedHelper
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointChat
import com.nadi2.client.data.point.PointQuestion
import com.nadi2.client.data.point.PointSending
import com.nadi2.client.data.point.Pointing
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.PictureApi
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ThreadStores
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue

/**
 * An area on the screen is only where a bot starts: from what the message says of it, the bot finds the whole window
 * the way it always does. With the real helper on its made-up desktop, and skipped without it (NADI2_HELPER_DEMO).
 */
class PickedWindowTest {
    private val scope = CoroutineScope(Dispatchers.Default.limitedParallelism(1))
    private val binary: String? = System.getenv("NADI2_HELPER_DEMO")
    private val started = mutableListOf<HelperProcess>()

    /** The one of the app. Of two that run from this file, only one would take pictures. */
    private val shared by lazy { SharedHelper { HelperProcess.start(listOf(copy.toString(), "--demo", "--alone")).also(started::add) } }
    private val copy by lazy { Files.createTempFile("nadi2-helper-picked", "").also { Files.copy(Path.of(binary!!), it, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES) } }
    private var picture = byteArrayOf()
    private lateinit var message: JsonObject

    /** A server that keeps what it is sent. */
    private val transport = AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = MockEngine { request ->
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        when (request.url.encodedPath.removePrefix("/api/app")) {
            "/thread/events" -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
            "/thread" -> respond("""{"threadId":"t1","botId":"bot","cursor":1,"olderCursor":null,"messages":[],"activeRuns":[]}""", HttpStatusCode.OK, json)
            "/files" -> {
                picture = request.body.toByteArray()
                respond("""{"id":"f1","name":"p.png","mimeType":"image/png","size":3}""", HttpStatusCode.OK, json)
            }
            else -> {
                message = json(request.body.toByteArray().decodeToString()).jsonObject
                respond("""{"taskId":"k","runId":"r","seq":2}""", HttpStatusCode.OK, json)
            }
        }
    })

    @BeforeTest
    fun needsTheHelper() = assumeTrue("NADI2_HELPER_DEMO is not set", binary != null)

    @AfterTest
    fun tearDown() = runBlocking {
        started.forEach { it.stop() }
        if (started.isNotEmpty()) Files.delete(copy)
        scope.cancel()
    }

    /** Marks a part of the window of App 100 with one button in it, and asks about that. The helper for pointing stays, as it does behind the answer. */
    private suspend fun askAboutTheButton() = withTimeout(20.seconds) {
        val helper = PointHelper(3.seconds, shared)
        val asked = CompletableDeferred<PointQuestion>()
        val pointing = withContext(scope.coroutineContext) {
            val pointer = Pointing(scope, listOf(PointBot("bot", "Shop helper", "s")), { helper.at(it, listOf(5)) }, { helper.take(it, listOf(5)) }, ask = asked::complete)
            pointer.drag(ScreenPlace(115.0, 115.0), ScreenPlace(205.0, 155.0))
            pointer.drop(ScreenPlace(205.0, 155.0), more = false)
            pointer
        }
        asked.await()
        // The question does not wait for the picture.
        val picks = pointing.state.first { it.picks.isNotEmpty() }.picks
        val chat = PointChat.of(ThreadStores(scope), "bot", flowOf(false)) { ThreadStore(Nadi2AppApi(transport), ChatTarget(botId = "bot"), it, pictures = PictureApi(transport)) }
        withContext(scope.coroutineContext) { chat.message().also { it.send("What is this?", picks) } }.state.first { it == PointSending.Sent }
        assertContentEquals(picks.single().source.picture!!.png, picture)
        message.getValue("pointSources").jsonArray.single().jsonObject
    }

    private fun JsonObject.text(name: String) = get(name)?.jsonPrimitive?.content

    @Test
    fun theBotReadsTheRestOfTheWindowByTheNameInTheMessage() = runBlocking<Unit> {
        val pick = askAboutTheButton()
        assertEquals(listOf("region", "Window 11", "f1"), listOf("role", "windowTitle", "imageArtifactId").map { pick.text(it) })
        assertFalse("Colour" in message.toString(), "what else is in the window is not sent by itself")
        val screen = HelperScreen(scope, NoApps, FakePermissions(), { HelperBackend.start(shared) })
        val computer = TestComputer(scope, used = screen)
        try {
            val seen = computer.ask("""{"method":"screenObserve","botId":"bot","app":${JsonText(pick.text("app")!!)}}""")
            assertNull(seen.error)
            assertEquals(pick.text("windowTitle"), seen.fields.text("title"))
            assertNotNull(seen.fields["image"], "pointing took a picture before, and its answer is still open")
            assertEquals(1, started.size)
            for (outside in listOf("TextField \"Name\"", "PopUpButton \"Colour\"")) assertContains(seen.fields.text("tree")!!, outside)
        } finally {
            computer.delete()
            screen.close()
        }
    }

    /** Nothing of the bots' use of this computer is there at all. */
    @Test
    fun withoutBotsUsingThisComputerThePictureGoesOutAllTheSame() = runBlocking<Unit> {
        assertEquals("App 100", askAboutTheButton().text("app"))
        assertEquals("What is this?", message.text("text"))
    }

    private object NoApps : Apps {
        override suspend fun installed() = emptyList<MacApp>()
        override fun running(processId: Long): MacApp? = null
        override suspend fun bundleId(app: MacApp): String? = null
        override suspend fun open(app: MacApp) = Unit
        override fun isRunning(app: MacApp) = false
    }
}
