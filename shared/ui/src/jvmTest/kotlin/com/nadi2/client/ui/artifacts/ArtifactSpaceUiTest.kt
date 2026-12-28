package com.nadi2.client.ui.artifacts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.SPACE_KEY
import com.nadi2.client.ui.files.CACHE_DIR_PROPERTY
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
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/**
 * A file of the Artifacts page opens in the Space it was listed in, from the real home. The made-up
 * server is as strict as the real one: it refuses a Space the person is not in, and a file asked
 * for in another Space than its own is not found.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ArtifactSpaceUiTest {
    /** "file" or "list" and the Space it was asked for in. */
    private val asked = CopyOnWriteArrayList<Pair<String, String?>>()
    private val folder: File = Files.createTempDirectory("nadi2-artifacts-test").toFile()
    private val cacheDir: String? = System.getProperty(CACHE_DIR_PROPERTY)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        // Each test has an empty store of files, on every system: all of them read a file called f1.
        System.setProperty(CACHE_DIR_PROPERTY, folder.path)
    }

    @AfterTest
    fun tearDown() {
        if (cacheDir == null) System.clearProperty(CACHE_DIR_PROPERTY) else System.setProperty(CACHE_DIR_PROPERTY, cacheDir)
        folder.deleteRecursively()
        Dispatchers.resetMain()
    }

    private val png: ByteArray = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    private class Kind(val name: String, val mime: String)

    private val picture = Kind("Harbour.png", "image/png")
    private val note = Kind("Notes.txt", "text/plain")
    private val page = Kind("Weekend.html", "text/html")
    private val report = Kind("Report.pdf", "application/pdf")

    private fun bytes(kind: Kind) = if (kind == picture) png else "Ferry at nine".encodeToByteArray()

    private fun space(id: String, name: String, bot: String) =
        """{"id":"$id","name":"$name","isDefault":${id == "home"},"hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[{"id":"$bot","spaceId":"$id","name":"${bot.uppercase()}","title":"","color":"#2A92FE",
            "notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-10T01:00:00Z"}]}"""

    /** The home of a person in the Spaces `home` and `work`; the server opens `home` when none is named. The one file is in [fileIn]. */
    private fun app(kind: Kind, preferences: LocalPreferences, fileIn: String = "home", phone: Boolean = false, commands: AppCommands = AppCommands(), test: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(width = if (phone) 390 else 1200, height = 844) {
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            val engine = MockEngine { request ->
                val path = request.url.encodedPath.removePrefix("/api/app")
                val named = request.headers["x-nadi2-space-id"]
                val here = named ?: "home"
                if (path == "/artifacts") asked += "list" to named
                if (path.startsWith("/files/")) asked += "file" to named
                when {
                    here !in setOf("home", "work") -> respond("""{"code":"UNAUTHORIZED","status":401,"message":"Sign in first."}""", HttpStatusCode.Unauthorized, json)
                    path == "/spaces" -> respond("""{"current":{"id":"$here","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[${space("home", "Home", "writer")},${space("work", "Work", "clerk")}]}""", HttpStatusCode.OK, json)
                    path == "/artifacts" -> respond(
                        """{"items":[${if (here == fileIn) """{"id":"f1","botId":"${if (fileIn == "home") "writer" else "clerk"}","name":"${kind.name}","mimeType":"${kind.mime}","size":${bytes(kind).size},"version":1,"createdAt":"2026-12-19T02:00:00.000Z","versionCount":1,"latestId":"f1"}""" else ""}]}""",
                        HttpStatusCode.OK, json,
                    )
                    path == "/files/f1" && here == fileIn -> respond(bytes(kind), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, kind.mime))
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
            commands.signedIn = true
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                    Box(Modifier.requiredSize(if (phone) 390.dp else 1200.dp, 844.dp)) {
                        HomeScreen(session, session.state.value as SessionState.SignedIn, preferences = preferences, commands = commands, initialDestination = if (phone) Destination.CHATS else Destination.ARTIFACTS)
                    }
                }
            }
            test()
        }

    private fun ComposeUiTest.opens(kind: Kind) {
        // The first test of a worker starts the whole app cold, which takes a while on a busy computer.
        waitUntil("the file is asked for", timeoutMillis = 30_000) { asked.any { it.first == "file" } }
        val open = when (kind) {
            picture -> hasContentDescription(picture.name) and hasClickAction()
            note -> hasText("Ferry at nine")
            else -> hasText("Download") and isEnabled() or (hasText("Save to Files") and isEnabled())
        }
        waitUntil("${kind.name} opens", timeoutMillis = 10_000) { onAllNodes(open).fetchSemanticsNodes().isNotEmpty() || failures() > 0 }
        assertEquals(0, failures(), "asked: $asked")
        assertEquals(1, asked.filter { it.first == "file" }.distinct().size, "$asked")
    }

    private fun ComposeUiTest.failures() = onAllNodesWithText("Could not load this file.").fetchSemanticsNodes().size

    /** The Space last shown on this device may be one the person has left, or of another account or server. */
    private fun leftBehind() = InMemoryLocalPreferences(mapOf(SPACE_KEY to "gone"))

    @Test
    fun aPictureOpensWhenTheSpaceShownLastIsGone() = app(picture, leftBehind()) { opens(picture) }

    @Test
    fun wordsOpenWhenTheSpaceShownLastIsGone() = app(note, leftBehind()) { opens(note) }

    @Test
    fun aPageOpensWhenTheSpaceShownLastIsGone() = app(page, leftBehind()) { opens(page) }

    @Test
    fun aPdfOpensWhenTheSpaceShownLastIsGone() = app(report, leftBehind()) { opens(report) }

    @Test
    fun aPictureOpensBeforeAnySpaceWasChosen() = app(picture, InMemoryLocalPreferences()) { opens(picture) }

    @Test
    fun aPictureOpensInTheOtherSpace() = app(picture, InMemoryLocalPreferences(mapOf(SPACE_KEY to "work")), fileIn = "work") {
        opens(picture)
        assertTrue(asked.all { it.first != "file" || it.second == "work" }, "$asked")
    }

    @Test
    fun aBotsFilesOpenOnAPhoneWhenTheSpaceShownLastIsGone() {
        val commands = AppCommands()
        app(picture, leftBehind(), phone = true, commands = commands) {
            waitUntil(timeoutMillis = 30_000) { onAllNodes(hasText("WRITER")).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(commands.openLink("nadi2://artifacts?botId=writer"))
            waitUntil("the list shows", timeoutMillis = 10_000) { onAllNodes(hasText(picture.name)).fetchSemanticsNodes().isNotEmpty() }
            onAllNodes(hasText(picture.name)).onFirst().performClick()
            opens(picture)
        }
    }

    @Test
    fun theLogSaysWhyWithoutNamingTheFile() {
        assertEquals("HTTP 404 NOT_FOUND", loadFailure(Nadi2Error.Http(404, "Harbour.png was not found", "NOT_FOUND")))
        assertEquals("HTTP 401", loadFailure(Nadi2Error.Unauthorized("Sign in first.")))
        assertEquals("no answer from the server", loadFailure(Nadi2Error.Network("GET /files/f1 timed out")))
        assertEquals("not read or not stored", loadFailure(Nadi2Error.Unexpected("/Users/aina/Library/f1")))
    }
}
