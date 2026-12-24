package com.nadi2.client.ui.artifacts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.artifacts.Artifact
import com.nadi2.client.data.artifacts.ArtifactFilters
import com.nadi2.client.data.artifacts.ArtifactVersion
import com.nadi2.client.data.artifacts.ArtifactsApi
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.data.thread.SpaceFiles
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.datetime.DayOfWeek
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ArtifactsUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    /** A made-up App API whose Artifacts list is [items], and the requests it saw. When [held], the list comes once [answers] is closed. */
    private inner class Server(var items: String, val refuseRemove: Boolean = false, held: Boolean = false) {
        val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val answers = Channel<Unit>().also { if (!held) it.close() }
        val api = ArtifactsApi(
            AppApiTransport(
                Nadi2Config("https://example.test"), { "t" },
                engine = MockEngine { request ->
                    requests += "${request.method.value} ${request.url.encodedPath}"
                    when (request.url.encodedPath) {
                        "/api/app/artifacts" -> {
                            answers.receiveCatching()
                            respond("""{"items":[$items]}""", HttpStatusCode.OK, json)
                        }
                        else -> if (refuseRemove && request.url.encodedPath.endsWith("/remove")) {
                            respond("""{"code":"FORBIDDEN","status":403,"message":"Only this bot's creator or a Space owner can delete the files it made."}""", HttpStatusCode.Forbidden, json)
                        } else {
                            if (request.url.encodedPath.endsWith("/remove")) items = ""
                            respond("""{"ok":true}""", HttpStatusCode.OK, json)
                        }
                    }
                },
            ),
        )
    }

    private fun file(id: String, name: String, mime: String, versions: Int = 1, canRemove: Boolean = true) =
        """{"id":"$id","botId":"b1","name":"$name","description":"For the trip","mimeType":"$mime","size":2048,"version":$versions,"createdAt":"2026-12-19T02:00:00.000Z","versionCount":$versions,"latestId":"${id}_v$versions","canRemove":$canRemove}"""

    private val files = ChatFiles(
        ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
            val bytes = "PK".encodeToByteArray()
            onChunk(bytes, bytes.size)
            Nadi2Result.Success("application/zip")
        }),
    )

    private fun ComposeUiTest.show(server: Server): ArtifactsViewModel {
        val viewModel = ArtifactsViewModel(server.api, scope = scope, weekStart = { DayOfWeek.MONDAY })
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalChatFiles provides files) {
                    Box(Modifier.size(1100.dp, 760.dp)) {
                        ArtifactsPage(viewModel, ArtifactBots(emptyList()), onOpenBot = {})
                    }
                }
            }
        }
        return viewModel
    }

    /**
     * The home makes the page's view model anew when the Space that shows becomes known, and both
     * list the same files when it is the one the server opens by itself. The first one's list came
     * just before the change: the page shows it for a moment under the second view model, which
     * then lists the same. Its first file still opens.
     */
    @Test
    fun theFirstFileOpensWhenTheSpaceBecomesKnownWithTheSameFiles() = runComposeUiTest {
        val items = file("a1", "Penang day plan.md", "text/markdown")
        val unknown = Server(items, held = true)
        val known = Server(items, held = true)
        val before = ArtifactsViewModel(unknown.api, scope = scope, weekStart = { DayOfWeek.MONDAY })
        val after = ArtifactsViewModel(known.api, scope = scope, weekStart = { DayOfWeek.MONDAY })
        var shown by mutableStateOf(before)
        mainClock.autoAdvance = false
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalChatFiles provides files) {
                    Box(Modifier.size(1100.dp, 760.dp)) {
                        ArtifactsPage(shown, ArtifactBots(emptyList()), onOpenBot = {})
                    }
                }
            }
        }
        mainClock.advanceTimeByFrame()
        // The first list is in before the page draws again, and by then the Space is known.
        unknown.answers.close()
        while (!before.state.value.ready) Thread.sleep(5)
        shown = after
        // One frame with the first list under the second view model, then its own same list, before the next frame.
        mainClock.advanceTimeByFrame()
        waitForIdle()
        known.answers.close()
        while (!after.state.value.ready) Thread.sleep(5)
        mainClock.autoAdvance = true
        waitForIdle()
        assertEquals("a1", after.open.value)
        waitUntilExactlyOneExists(hasText("Download"), timeoutMillis = 10_000)
    }

    @Test
    fun aSpaceWithNoFilesSaysWhereTheyWillCollect() = runComposeUiTest {
        show(Server(""))
        waitUntilExactlyOneExists(hasText("No artifacts yet"))
        onNodeWithText("Files your bots create, like reports, docs and images, collect here.").assertExists()
    }

    @Test
    fun aSearchWithNothingFoundOffersToClearTheFilters() = runComposeUiTest {
        val viewModel = show(Server(file("a1", "Penang day plan.md", "text/markdown")))
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("Penang day plan.md")).fetchSemanticsNodes().isNotEmpty() }
        viewModel.filter(ArtifactFilters(query = "invoice"))
        waitUntilExactlyOneExists(hasText("No matching artifacts"))
        onNodeWithText("Clear filters").performClick()
        waitUntilDoesNotExist(hasText("No matching artifacts"))
        assertEquals("", viewModel.state.value.filters.query)
    }

    @Test
    fun aFileTheAppCannotShowOffersOpenInAndDownload() = runComposeUiTest {
        show(Server(file("a1", "Penang photos.zip", "application/zip")))
        waitUntilExactlyOneExists(hasText("There is no preview for this kind of file. Open it in another app."), timeoutMillis = 10_000)
        onNodeWithText("Open in…").assertExists()
    }

    @Test
    fun deleteAsksFirstThenTheRowGoes() = runComposeUiTest {
        val server = Server(file("a1", "Penang photos.zip", "application/zip", versions = 3))
        show(server)
        waitUntilExactlyOneExists(hasText("There is no preview for this kind of file. Open it in another app."), timeoutMillis = 10_000)
        onNodeWithContentDescription("More").performClick()
        onNodeWithText("Delete").performClick()
        waitUntilExactlyOneExists(hasText("Delete \"Penang photos.zip\"?"))
        onNodeWithText("This deletes all 3 versions of this file. You can't undo this.").assertExists()
        onAllDelete().performClick()
        waitUntilExactlyOneExists(hasText("No artifacts yet"), timeoutMillis = 10_000)
        assertTrue("POST /api/app/artifacts/a1/remove" in server.requests)
        assertEquals(0, server.requests.count { it.contains("a1_v3/remove") })
    }

    @Test
    fun aFileOfABotThePersonCannotChangeHasNoDelete() = runComposeUiTest {
        show(Server(file("a1", "Penang photos.zip", "application/zip", canRemove = false)))
        waitUntilExactlyOneExists(hasText("There is no preview for this kind of file. Open it in another app."), timeoutMillis = 10_000)
        onNodeWithContentDescription("More").performClick()
        waitUntilExactlyOneExists(hasText("Hide the list") or hasText("Show the list"))
        onAllNodes(hasText("Delete")).assertCountEquals(0)
    }

    @Test
    fun aRefusedDeleteSaysWhyInPlainWordsAndDeleteGoes() = runComposeUiTest {
        val server = Server(file("a1", "Penang photos.zip", "application/zip"), refuseRemove = true)
        show(server)
        waitUntilExactlyOneExists(hasText("There is no preview for this kind of file. Open it in another app."), timeoutMillis = 10_000)
        onNodeWithContentDescription("More").performClick()
        onNodeWithText("Delete").performClick()
        waitUntilExactlyOneExists(hasText("Delete \"Penang photos.zip\"?"))
        onAllDelete().performClick()
        waitUntilExactlyOneExists(hasText("Only this bot's creator or a Space owner can delete its files."), timeoutMillis = 10_000)
        assertTrue(onAllNodes(hasText("Penang photos.zip")).fetchSemanticsNodes().isNotEmpty())
        onNodeWithContentDescription("More").performClick()
        waitUntilExactlyOneExists(hasText("Hide the list") or hasText("Show the list"))
        onAllNodes(hasText("Delete")).assertCountEquals(0)
    }

    @Test
    fun eachVersionIsOneButtonThatPicksIt() = runComposeUiTest {
        val file = Artifact(id = "a1", botId = "b1", name = "Penang day plan.md", mimeType = "text/markdown", version = 3, versionCount = 3, createdAt = "2026-12-19T02:00:00.000Z", latestId = "a1_v3")
        val view = ArtifactView(file, SpaceFiles(Server("").api))
        view.versions = (3 downTo 1).map { ArtifactVersion(id = "a1_v$it", name = file.name, mimeType = file.mimeType, version = it, createdAt = "2026-12-1${it}T02:00:00.000Z") }
        view.picked = view.versions.first()
        var open by mutableStateOf(true)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                Box(Modifier.size(390.dp, 760.dp)) { if (open) VersionsSheet(view, "Nadi") { open = false } }
            }
        }
        val buttons = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and hasClickAction()
        waitUntilExactlyOneExists(buttons and hasContentDescription("Version 3, ", substring = true))
        val latest = onNode(buttons and hasContentDescription("Version 3, ", substring = true))
        assertTrue(latest.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single().endsWith(", Latest"))
        latest.assertIsSelected()
        // The time and badges are read as part of the row, not as stops of their own.
        onAllNodes(hasText("v3")).assertCountEquals(0)
        onAllNodes(hasText("Latest")).assertCountEquals(0)
        onNode(buttons and hasContentDescription("Version 1, ", substring = true)).assertIsNotSelected().performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        assertEquals("a1_v1", view.picked.id)
        assertEquals(false, open)
    }

    @Test
    fun aPhoneRowShowsItsVersionAndTypeAndOpensTheFile() = runComposeUiTest {
        val viewModel = ArtifactsViewModel(Server(file("a1", "Penang day plan.md", "text/markdown", versions = 3)).api, scope = scope, weekStart = { DayOfWeek.MONDAY })
        var opened: String? = null
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                Box(Modifier.size(390.dp, 760.dp)) {
                    PhoneArtifactsContent(viewModel, ArtifactBots(emptyList()), fixedBot = false, onOpen = { opened = it.openId })
                }
            }
        }
        waitUntilExactlyOneExists(hasText("Penang day plan.md"), timeoutMillis = 10_000)
        onNodeWithText("v3").assertExists()
        onNodeWithText("MD").assertExists()
        onNodeWithText("Penang day plan.md").performClick()
        assertEquals("a1_v3", opened)
    }

    private fun ComposeUiTest.onAllDelete() = onAllNodes(hasText("Delete") and hasClickAction()).onLast()
}

private fun SemanticsNodeInteractionCollection.onLast() = get(fetchSemanticsNodes().size - 1)
