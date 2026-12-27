package com.nadi2.client.ui.files

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.SPACE_KEY
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/**
 * A chat's files are read in the Space of that chat, from the real home. The made-up server is as
 * strict as the real one: with no Space named it answers for `home`, and a file asked for in another
 * Space than its own is not found, even when the bot is named.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ChatFileSpaceUiTest {
    /** Each file asked for and the Space it was asked for in. */
    private val asked = CopyOnWriteArrayList<Pair<String, String?>>()
    private val folder: File = Files.createTempDirectory("nadi2-chat-files-test").toFile()
    private val cacheDir: String? = System.getProperty(CACHE_DIR_PROPERTY)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        System.setProperty(CACHE_DIR_PROPERTY, folder.path)
    }

    @AfterTest
    fun tearDown() {
        if (cacheDir == null) System.clearProperty(CACHE_DIR_PROPERTY) else System.setProperty(CACHE_DIR_PROPERTY, cacheDir)
        folder.deleteRecursively()
        Dispatchers.resetMain()
    }

    private val png: ByteArray = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    private fun space(id: String, name: String, bot: String) =
        """{"id":"$id","name":"$name","isDefault":${id == "home"},"hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[{"id":"$bot","spaceId":"$id","name":"${bot.uppercase()}","title":"","color":"#2A92FE",
            "notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-10T01:00:00Z"}]}"""

    /** The home of a person in the Spaces `home` and `work`, with `work` shown. Its bot sent a table and a picture. */
    private fun app(phone: Boolean, test: ComposeUiTest.() -> Unit) = runDesktopComposeUiTest(width = if (phone) 390 else 1200, height = 844) {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            val path = request.url.encodedPath.removePrefix("/api/app")
            val named = request.headers["x-nadi2-space-id"]
            val here = named ?: "home"
            if (path.startsWith("/files/")) asked += path.removePrefix("/files/") to named
            when {
                path == "/spaces" -> respond("""{"current":{"id":"$here","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[${space("home", "Home", "writer")},${space("work", "Work", "clerk")}]}""", HttpStatusCode.OK, json)
                path == "/thread" && here == "work" -> respond(
                    """{"threadId":"t","botId":"clerk","cursor":5,"olderCursor":null,"messages":[{"id":"m1","threadId":"t","seq":1,"role":"bot","botId":"clerk","createdAt":"2026-12-24T01:10:00.000Z","blocks":[
                        {"kind":"file","artifactId":"f1","name":"ferries.csv","mimeType":"text/csv","size":24},{"kind":"image","artifactId":"f2","name":"Harbour.png","mimeType":"image/png"}]}]}""",
                    HttpStatusCode.OK, json,
                )
                path == "/files/f1" && here == "work" -> respond("Port,Time\nPenang,Nine\n", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/csv"))
                path == "/files/f2" && here == "work" -> respond(png, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/png"))
                path.endsWith("/events") -> respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                else -> respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
            }
        }
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        runBlocking {
            tokens.saveToken(config, "t")
            tokens.saveLastServer(config)
            session.restore()
        }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(if (phone) 390.dp else 1200.dp, 844.dp)) {
                    HomeScreen(session, session.state.value as SessionState.SignedIn, preferences = InMemoryLocalPreferences(mapOf(SPACE_KEY to "work")), initialDestination = Destination.CHATS)
                }
            }
        }
        test()
    }

    private fun ComposeUiTest.opensTheTable() {
        // The first test of a worker starts the whole app cold, which takes a while on a busy computer.
        waitUntil("the chat list shows", timeoutMillis = 30_000) { onAllNodes(hasText("CLERK")).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasText("CLERK")).onFirst().performClick()
        waitUntil("the card shows", timeoutMillis = 10_000) { onAllNodesWithText("ferries.csv").fetchSemanticsNodes().isNotEmpty() }
        waitUntil("the picture is read", timeoutMillis = 10_000) { asked.any { it.first == "f2" } }
        onAllNodesWithText("ferries.csv").onFirst().performClick()
        waitUntil("the file is asked for", timeoutMillis = 10_000) { asked.any { it.first == "f1" } }
        assertEquals(setOf<Pair<String, String?>>("f1" to "work", "f2" to "work"), asked.toSet())
        waitUntil("its rows show", timeoutMillis = 10_000) { onAllNodesWithText("Penang").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun aChatsFilesOpenInAnotherSpaceOnAMac() = app(phone = false) { opensTheTable() }

    @Test
    fun aChatsFilesOpenInAnotherSpaceOnAPhone() = app(phone = true) { opensTheTable() }
}
