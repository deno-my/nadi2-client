package com.nadi2.client.ui.updates

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.data.update.AppUpdates
import com.nadi2.client.data.update.UpdateException
import com.nadi2.client.data.update.UpdateProblem
import com.nadi2.client.data.update.UpdateSource
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class UpdatesUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private class FakeSource(override val unsupported: UpdateProblem? = null) : UpdateSource {
        var newest: String? = null
        val arrives = CompletableDeferred<Unit>()
        val done = mutableListOf<String>()
        override suspend fun newest() = newest
        override suspend fun download(onProgress: (Int) -> Unit) {
            onProgress(42)
            arrives.await()
        }
        override fun installedElsewhere() = false
        override fun installAfterQuit(reopen: Boolean) { done += "install $reopen" }
        override fun openAfterQuit() { done += "open" }
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined)

    private fun show(source: FakeSource, check: ComposeUiTest.(UpdateMenuCheck) -> Unit) = runComposeUiTest {
        val menu = UpdateMenuCheck(AppUpdates(source, "2.0.0", scope, quit = { source.done += "quit" }), scope)
        val area = UpdatesArea(menu.updates)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Column {
                    area.pages().last().content()
                    UpdateRailButton(menu.updates)
                    UpdateNote(menu.updates)
                }
                UpdateDialogs(menu)
            }
        }
        check(menu)
    }

    @Test
    fun aCheckSaysThatTheAppIsUpToDate() = show(FakeSource()) {
        onNodeWithText("Up to date").assertDoesNotExist()
        onNodeWithText("Check for updates").performClick()
        onNodeWithText("Up to date").assertExists()
        onNodeWithText("Version 2.0.0").assertExists()
    }

    @Test
    fun aNewVersionShowsHowFarItIsAndThenWaitsForTheRestart() {
        val source = FakeSource().apply { newest = "2.1.0" }
        show(source) {
            onNodeWithText("Check for updates").performClick()
            onNodeWithText("42%").assertExists()
            onNodeWithText("Downloading…").assertIsNotEnabled()
            onNodeWithContentDescription("Downloading update… 42%").assertIsNotEnabled()
            source.arrives.complete(Unit)
            waitForIdle()
            onNodeWithText("Nadi Bot 2.1.0 is ready to install.").assertExists()
            onNodeWithText("Later").performClick()
            onNodeWithText("Nadi Bot 2.1.0 is ready to install.").assertDoesNotExist()
            // Put off, not lost: the icon bar and the page still have it.
            onNodeWithContentDescription("Restart to update").assertIsEnabled()
            onNodeWithText("Restart to update").performClick()
            waitForIdle()
            assertEquals(listOf("install true", "quit"), source.done)
        }
    }

    @Test
    fun anUpdateThatIsNotGenuineSaysSo() {
        val source = FakeSource().apply { newest = "2.1.0" }
        source.arrives.completeExceptionally(UpdateException(UpdateProblem.UNVERIFIED))
        show(source) {
            onNodeWithText("Check for updates").performClick()
            waitForIdle()
            assertEquals(2, onAllNodesWithTextCount("This update could not be verified. Reinstall Nadi Bot from a trusted download."))
        }
    }

    @Test
    fun aBuildWithoutUpdatesOffersNoCheck() = show(FakeSource(UpdateProblem.TURNED_OFF)) {
        onNodeWithText("Automatic updates are turned off for this install.").assertExists()
        onNodeWithText("Check for updates").assertIsNotEnabled()
    }

    @Test
    fun theMenuTellsOfTheDownloadAndThenAsks() {
        val source = FakeSource().apply { newest = "2.1.0" }
        show(source) { menu ->
            menu.check()
            waitForIdle()
            onNodeWithText("Downloading Nadi Bot 2.1.0…").assertExists()
            source.arrives.complete(Unit)
            waitForIdle()
            onNodeWithText("Restart").performClick()
            waitForIdle()
            assertEquals(listOf("install true", "quit"), source.done)
        }
    }

    private fun ComposeUiTest.onAllNodesWithTextCount(text: String) = onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
