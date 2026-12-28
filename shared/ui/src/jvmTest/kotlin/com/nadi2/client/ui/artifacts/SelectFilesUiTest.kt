package com.nadi2.client.ui.artifacts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.artifacts.ArtifactFilters
import com.nadi2.client.data.artifacts.ArtifactsApi
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.DayOfWeek

/** Selecting several files on a computer's Artifacts page, and deleting them. */
@OptIn(ExperimentalTestApi::class)
class SelectFilesUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private val removed = CopyOnWriteArrayList<String>()

    private fun file(id: String, canRemove: Boolean = true) =
        """{"id":"$id","botId":"b1","name":"$id.zip","description":"For the trip","mimeType":"application/zip","size":2048,"version":1,"createdAt":"2026-12-19T02:00:00.000Z","versionCount":1,"latestId":"${id}_v1","canRemove":$canRemove}"""

    private fun ComposeUiTest.show(items: List<String>, answer: Pair<HttpStatusCode, String> = HttpStatusCode.OK to """{"ok":true,"readOnlyIds":[]}""", canDeleteMany: Boolean = true): ArtifactsViewModel {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            if (request.url.encodedPath.endsWith("/artifacts/remove")) {
                removed += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                respond(answer.second, answer.first, json)
            } else {
                respond("""{"items":[${items.joinToString(",")}]}""", HttpStatusCode.OK, json)
            }
        }
        val viewModel = ArtifactsViewModel(ArtifactsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine)), scope = scope, weekStart = { DayOfWeek.MONDAY })
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.size(1100.dp, 760.dp)) { ArtifactsPage(viewModel, ArtifactBots(emptyList()), onOpenBot = {}, canDeleteMany = canDeleteMany) }
            }
        }
        waitUntil(timeoutMillis = 10_000) { viewModel.state.value.ready }
        waitForIdle()
        return viewModel
    }

    private fun ComposeUiTest.confirm() = onAllNodesWithText("Delete").onLast().performClick()

    @Test
    fun theOnesSelectedAreDeletedAfterAQuestion() = runComposeUiTest {
        show(listOf(file("one"), file("two"), file("three")))
        onNodeWithText("Select").performClick()
        waitFor("0 selected")
        onNode(hasText("Delete") and hasClickAction()).assertIsNotEnabled()
        onNodeWithContentDescription("one.zip").performClick().assertIsOn()
        onNodeWithContentDescription("three.zip").performClick()
        waitFor("2 selected")
        onNodeWithText("Delete").performClick()
        waitFor("Delete 2 files?")
        assertEquals(0, removed.size, "it asks first")
        confirm()
        waitFor("Artifacts")
        assertFalse(shows("one.zip") || shows("three.zip"))
        assertContains(removed.single(), """["one","three"]""")
    }

    @Test
    fun onlyFilesThatShowAreDeletedAndReadOnlyOnesCannotBeSelected() = runComposeUiTest {
        val viewModel = show(listOf(file("one"), file("two"), file("theirs", canRemove = false)))
        onNodeWithText("Select").performClick()
        waitFor("Select all shown")
        onNodeWithText("Select all shown").performClick()
        waitFor("2 selected")
        waitFor("Deselect all")
        onNodeWithContentDescription("theirs.zip, read-only").assertIsNotEnabled()
        viewModel.filter(ArtifactFilters(query = "two"))
        waitFor("1 selected")
        onNodeWithText("Delete").performClick()
        waitFor("Delete 1 file?")
        confirm()
        waitGone("1 selected")
        assertContains(removed.single(), """["two"]""")
    }

    @Test
    fun aFileTheServerKeptIsSaid() = runComposeUiTest {
        show(listOf(file("one"), file("two")), HttpStatusCode.OK to """{"ok":true,"readOnlyIds":["two"]}""")
        onNodeWithText("Select").performClick()
        waitFor("Select all shown")
        onNodeWithText("Select all shown").performClick()
        waitFor("2 selected")
        onNodeWithText("Delete").performClick()
        waitFor("Delete 2 files?")
        confirm()
        waitFor("Read-only files were kept.")
        waitUntil(timeoutMillis = 5_000) { !shows("2 selected") }
    }

    @Test
    fun aRefusalKeepsTheSelection() = runComposeUiTest {
        show(listOf(file("one"), file("two")), HttpStatusCode.Conflict to """{"code":"CONFLICT","status":409,"message":"Try again soon."}""")
        onNodeWithText("Select").performClick()
        waitFor("Select all shown")
        onNodeWithText("Select all shown").performClick()
        waitFor("2 selected")
        onNodeWithText("Delete").performClick()
        waitFor("Delete 2 files?")
        confirm()
        waitFor("Try again soon.")
        assertEquals(true, shows("2 selected"))
    }

    @Test
    fun moreThanAHundredAreTooMany() = runComposeUiTest {
        show((1..101).map { file("f$it") })
        onNodeWithText("Select").performClick()
        waitFor("Select all shown")
        onNodeWithText("Select all shown").performClick()
        waitFor("You can delete up to 100 files at a time.")
        onNodeWithText("Delete").assertIsNotEnabled()
        onNodeWithText("Cancel").performClick()
        waitFor("Artifacts")
    }

    @Test
    fun aServerThatDeletesOneAtATimeHasNoSelect() = runComposeUiTest {
        show(listOf(file("one")), canDeleteMany = false)
        assertEquals(false, shows("Select"))
    }
}
