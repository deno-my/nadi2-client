package com.nadi2.client.ui.files

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.links.TrustedLinks
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.ui.ChatLinks
import com.nadi2.client.ui.ChatScreen
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.LinkPrompt
import com.nadi2.client.ui.LocalChatLinks
import com.nadi2.client.ui.header
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.waitFor
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Files of a chat, pressed in the chat itself: which of them open in the app and which the system gets. */
@OptIn(ExperimentalTestApi::class)
class TextFileUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val opened = CopyOnWriteArrayList<String>()
    private val saved = CopyOnWriteArrayList<String>()
    private val browsed = CopyOnWriteArrayList<String>()
    private var offline = false
    private var hold: CompletableDeferred<Unit>? = null

    private val actions = object : FileActions {
        override val canShare = true

        override fun open(path: String, name: String, onFailed: () -> Unit) {
            opened += name
        }

        override fun save(path: String, name: String, picture: Boolean, done: (SaveResult) -> Unit) {
            saved += name
            done(SaveResult(SaveOutcome.SAVED))
        }

        override fun share(path: String, name: String, anchor: Rect?) = Unit
    }

    @AfterTest
    fun stop() = scope.cancel()

    /** A chat with the one file [name] that holds [bytes], sent by [role]. */
    private fun chat(
        name: String, type: String, bytes: ByteArray, role: String = "bot", form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, test: SkikoComposeUiTest.() -> Unit,
    ) = runSkikoComposeUiTest(if (form == Nadi2FormFactor.TOUCH) Size(390f, 844f) else Size(1000f, 800f), Density(1f)) {
        val file = """{"kind":"file","artifactId":"art_1","name":"$name","mimeType":"$type","size":${bytes.size}}"""
        val store = FakeChat(listOf("""{"id":"m1","threadId":"t","seq":1,"role":"$role","blocks":[$file],"createdAt":"2026-12-09T10:01:00.000Z"}""")).store(scope).also { it.start() }
        val files = ChatFiles(ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
            hold?.await()
            if (offline) Nadi2Result.Failure(Nadi2Error.Network("offline")) else {
                onChunk(bytes, bytes.size)
                Nadi2Result.Success(type)
            }
        }))
        val trusted = TrustedLinks(
            AppApiTransport(Nadi2Config("https://nadi.test"), { "t" }, engine = MockEngine { respond("""{"sites":[]}""", headers = headersOf(HttpHeaders.ContentType, "application/json")) }),
            emptySet(),
        )
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                browsed += uri
            }
        }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                CompositionLocalProvider(
                    LocalChatFiles provides files, LocalFileActions provides actions, LocalUriHandler provides browser,
                    LocalChatLinks provides ChatLinks("https://nadi.test", trusted, openAll = false),
                ) { LinkPrompt { ChatScreen(store, row.header(), wide = form == Nadi2FormFactor.DESKTOP, onBack = {}) } }
            }
        }
        waitFor(name)
        test()
    }

    private fun SkikoComposeUiTest.press(name: String) {
        onNodeWithText(name).performClick()
        waitForIdle()
    }

    @Test
    fun markdownOpensFormattedInTheAppAndClosesToTheSamePlace() {
        for (form in listOf(Nadi2FormFactor.DESKTOP, Nadi2FormFactor.TOUCH)) for (role in listOf("bot", "user")) {
            chat("plan.md", "text/markdown", "# Penang\n\nTake the **early** ferry".encodeToByteArray(), role, form) {
                val place = onNodeWithText("plan.md").getUnclippedBoundsInRoot()
                press("plan.md")
                waitFor("Penang")
                assertTrue(shows("Take the early ferry"), "formatted, $form $role")
                assertEquals(emptyList(), opened.toList(), "the system gets nothing")
                onNodeWithContentDescription("Close").performClick()
                waitUntil { !shows("Penang") }
                assertEquals(place, onNodeWithText("plan.md").getUnclippedBoundsInRoot())
            }
        }
    }

    @Test
    fun textOpensAsItIsWritten() = chat("notes.txt", "text/plain", "# not a *title*".encodeToByteArray()) {
        press("notes.txt")
        waitFor("# not a *title*")
        assertEquals(emptyList(), opened.toList())
    }

    @Test
    fun theNameTellsWhereTheTypeDoesNot() {
        chat("plan.md", "application/octet-stream", "# Penang".encodeToByteArray()) {
            press("plan.md")
            waitFor("Penang")
        }
        chat("notes.txt", "application/octet-stream", "Ferry at eight".encodeToByteArray()) {
            press("notes.txt")
            waitFor("Ferry at eight")
        }
        assertEquals(emptyList(), opened.toList())
    }

    @Test
    fun downloadSavesFromTheCardAndFromTheViewer() = chat("plan.md", "text/markdown", "# Penang".encodeToByteArray()) {
        onNodeWithContentDescription("Download plan.md").performClick()
        waitUntil { saved.toList() == listOf("plan.md") }
        assertFalse(shows("Penang"), "the card's button only saves")
        press("plan.md")
        waitFor("Penang")
        onNodeWithContentDescription("Download").performClick()
        waitUntil { saved.toList() == listOf("plan.md", "plan.md") }
        onNodeWithContentDescription("Open in…").performClick()
        waitUntil { opened.toList() == listOf("plan.md") }
    }

    @Test
    fun otherFilesStillGoToTheSystem() {
        for ((name, type) in listOf("report.pdf" to "application/pdf", "photos.zip" to "application/zip", "page.html" to "text/html")) {
            opened.clear()
            chat(name, type, "PK".encodeToByteArray()) {
                press(name)
                waitUntil { opened.toList() == listOf(name) }
                assertFalse(shows("Close"))
            }
        }
    }

    @Test
    fun aTableStillOpensAsATable() = chat("fares.csv", "text/csv", "Ferry,Fare\nFast,2".encodeToByteArray()) {
        press("fares.csv")
        waitFor("Copy rows")
        assertEquals(emptyList(), opened.toList())
    }

    @Test
    fun aFileThatDoesNotLoadSaysSoAndIsTriedAgain() {
        offline = true
        chat("plan.md", "text/markdown", "# Penang".encodeToByteArray()) {
            press("plan.md")
            waitFor("Could not load this file.")
            onNodeWithContentDescription("Download").assertIsNotEnabled()
            offline = false
            onNodeWithText("Try again").performClick()
            waitFor("Penang")
        }
    }

    @Test
    fun aFileStillLoadingCanBeClosed() {
        hold = CompletableDeferred()
        chat("plan.md", "text/markdown", "# Penang".encodeToByteArray()) {
            onNodeWithText("plan.md").performClick()
            waitFor("Close")
            onNodeWithContentDescription("Download").assertIsNotEnabled()
            onNodeWithContentDescription("Close").performClick()
            waitUntil { !shows("Close") }
            hold!!.complete(Unit)
            waitForIdle()
            assertFalse(shows("Penang"))
        }
    }

    @Test
    fun emptyUnreadableAndLongFilesSayWhatTheyAre() {
        chat("empty.txt", "text/plain", ByteArray(0)) {
            press("empty.txt")
            waitFor("This file is empty.")
            assertFalse(shows("Copy text"))
        }
        chat("old.txt", "text/plain", "Ferry".toByteArray(Charsets.UTF_16)) {
            press("old.txt")
            waitFor("This file cannot be shown as text. Open it in another app.")
        }
        chat("long.txt", "text/plain", ("row\n".repeat(700_000)).encodeToByteArray()) {
            press("long.txt")
            waitFor("Showing the start of the file. Open it in another app to see it all.")
            assertFalse(shows("Copy text"), "only part of it was read")
        }
    }

    @Test
    fun aLinkInAFileAsksAndAPictureIsNotFetched() =
        chat("plan.md", "text/markdown", "See [the docs](https://example.com/a)\n\n![map](https://example.com/pixel.png)\n\n<script>x</script>".encodeToByteArray()) {
            press("plan.md")
            waitFor("See the docs")
            onNode(hasText("See the docs")).performFirstLinkClick()
            waitFor("Open external link?")
            assertEquals(emptyList(), browsed.toList())
        }
}
