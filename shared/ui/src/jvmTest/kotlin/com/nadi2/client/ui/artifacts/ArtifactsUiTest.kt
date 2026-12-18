package com.nadi2.client.ui.artifacts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.hasClickAction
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
import com.nadi2.client.data.artifacts.ArtifactFilters
import com.nadi2.client.data.artifacts.ArtifactsApi
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.MemoryFileCacheDisk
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

    /** A made-up App API whose Artifacts list is [items], and the requests it saw. */
    private inner class Server(var items: String) {
        val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val api = ArtifactsApi(
            AppApiTransport(
                Nadi2Config("https://example.test"), { "t" },
                engine = MockEngine { request ->
                    requests += "${request.method.value} ${request.url.encodedPath}"
                    when (request.url.encodedPath) {
                        "/api/app/artifacts" -> respond("""{"items":[$items]}""", HttpStatusCode.OK, json)
                        else -> {
                            if (request.url.encodedPath.endsWith("/remove")) items = ""
                            respond("""{"ok":true}""", HttpStatusCode.OK, json)
                        }
                    }
                },
            ),
        )
    }

    private fun file(id: String, name: String, mime: String, versions: Int = 1) =
        """{"id":"$id","botId":"b1","name":"$name","description":"For the trip","mimeType":"$mime","size":2048,"version":$versions,"createdAt":"2026-12-19T02:00:00.000Z","versionCount":$versions,"latestId":"${id}_v$versions"}"""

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
        onNodeWithText("This deletes all 3 versions of this artifact. This can't be undone.").assertExists()
        onAllDelete().performClick()
        waitUntilExactlyOneExists(hasText("No artifacts yet"), timeoutMillis = 10_000)
        assertTrue("POST /api/app/artifacts/a1/remove" in server.requests)
        assertEquals(0, server.requests.count { it.contains("a1_v3/remove") })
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
