package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.ConnectedProviders
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ModelPickerUiTest {
    private fun ComposeUiTest.show(bots: ModelBots, target: ModelTarget? = ModelTarget.Main, opened: MutableList<String> = mutableListOf()) {
        val vm = BotModelsViewModel(bots, "b1", CoroutineScope(Dispatchers.Unconfined))
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                val state by vm.state.collectAsState()
                val browser = object : UriHandler {
                    override fun openUri(uri: String) { opened += uri }
                }
                CompositionLocalProvider(LocalUriHandler provides browser, LocalModelSettingsUrl provides "https://example.test/models") {
                    Box(Modifier.requiredSize(900.dp, 700.dp)) {
                        if (target == null) BackupModelsContent(vm, state, "Writer") else BotModelPicker(vm, state, "Writer", target, onDismiss = {})
                    }
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun theDefaultAsksBeforeItRemovesBackups() = runComposeUiTest {
        val bots = ModelBots()
        show(bots)
        onNodeWithText("Default (Claude Sonnet 5.5)").performClick()
        onNodeWithText("Writer's 2 backups will be removed.").assertExists()
        onNodeWithText("Cancel").performClick()
        assertTrue(bots.saves.isEmpty())
        onNodeWithText("Default (Claude Sonnet 5.5)").performClick()
        onNodeWithText("Use default").performClick()
        waitForIdle()
        assertTrue(bots.saves.single().followsDefault)
        onNodeWithText("Default (Claude Sonnet 5.5)").assertIsSelected()
    }

    @Test
    fun theDefaultIsTakenAtOnceWithNoBackups() = runComposeUiTest {
        val bots = ModelBots(BotModels(OWN.main))
        show(bots)
        onNodeWithText("Default (Claude Sonnet 5.5)").performClick()
        waitForIdle()
        assertTrue(bots.saves.single().followsDefault)
    }

    @Test
    fun aSearchLooksInEveryAccount() = runComposeUiTest {
        val bots = ModelBots()
        show(bots)
        onNodeWithText("DeepSeek V4").assertDoesNotExist()
        onNode(hasSetTextAction()).assertIsFocused()
        onNode(hasSetTextAction()).performTextInput("deepseek")
        onNodeWithText("Results from all accounts").assertExists()
        onNodeWithText("Default (Claude Sonnet 5.5)").assertDoesNotExist()
        onNodeWithText("DeepSeek V4").performClick()
        waitForIdle()
        assertEquals("v4", bots.saves.single().main?.modelId)
        onNodeWithContentDescription("Clear search").performClick()
        onNodeWithText("Your key, 1 model").assertExists()
    }

    @Test
    fun aProviderIsOnlyCalledYoursOnceItsModelIsSaved() = runComposeUiTest {
        val bots = ModelBots()
        show(bots)
        onNodeWithContentDescription("Add a provider").performClick()
        onNodeWithText("Mistral").performClick()
        onNodeWithText("1 model").assertExists()
        onNodeWithText("Mistral Large").performClick()
        waitForIdle()
        onNodeWithText("Your key, 1 model").assertExists()
        assertEquals("large", bots.server.main?.modelId)
    }

    @Test
    fun aConnectedProviderNoBotUsesIsListed() = runComposeUiTest {
        val bots = ModelBots().apply { connected = ConnectedProviders(setOf("deepseek", "mistral"), known = true) }
        show(bots)
        onNodeWithText("Mistral").performClick()
        onNodeWithText("Your key, 1 model").assertExists()
        onNodeWithText("Mistral Large").performClick()
        waitForIdle()
        assertEquals("large", bots.server.main?.modelId)
    }

    @Test
    fun aProviderThatIsNotConnectedOpensTheWebInsteadOfItsModels() = runComposeUiTest {
        val bots = ModelBots().apply { connected = ConnectedProviders(setOf("deepseek"), known = true) }
        val opened = mutableListOf<String>()
        show(bots, opened = opened)
        onNodeWithText("Mistral").assertDoesNotExist()
        onNode(hasSetTextAction()).performTextInput("mistral")
        onNodeWithText("Mistral Large").assertDoesNotExist()
        onNodeWithContentDescription("Add a provider").performClick()
        onNodeWithText("Mistral").performClick()
        assertEquals(listOf("https://example.test/models"), opened)
        onNodeWithText("Mistral Large").assertDoesNotExist()
        assertTrue(bots.saves.isEmpty())
    }

    @Test
    fun theDefaultCanBePickedWithNothingConnected() = runComposeUiTest {
        val bots = ModelBots(BotModels(OWN.main)).apply {
            connected = ConnectedProviders(emptySet(), known = true)
            offered = offered.map { it.copy(credit = false, managed = false) }
        }
        show(bots)
        onNodeWithText("Default (Claude Sonnet 5.5)").performClick()
        waitForIdle()
        assertTrue(bots.saves.single().followsDefault)
    }

    @Test
    fun aBackupIsAddedFromThePage() = runComposeUiTest {
        val bots = ModelBots()
        show(bots, target = null)
        onNodeWithText("Add model").performClick()
        onNodeWithText("Claude Opus 5.5").assertDoesNotExist()
        onNodeWithText("1 model").assertExists()
        onNodeWithText("Claude Sonnet 5.5").performClick()
        waitForIdle()
        assertEquals(listOf("gemini", "v4", "sonnet"), bots.server.backups.map { it.modelId })
        onNodeWithText("Off").performClick()
        waitForIdle()
        assertEquals("off", bots.server.backups.last().thinking)
        assertEquals(OWN.main, bots.server.main)
    }
}
