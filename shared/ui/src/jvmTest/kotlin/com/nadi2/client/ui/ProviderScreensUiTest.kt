package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ProviderScreensUiTest {
    private val providers = FakeProviderRepository()
    private val opened = mutableListOf<String>()

    private fun ComposeUiTest.show(root: ProviderPage = ProviderPage.Connected): ProvidersViewModel {
        val vm = ProvidersViewModel(providers, root, CoroutineScope(Dispatchers.Unconfined)).also { it.load() }
        val browser = object : UriHandler {
            override fun openUri(uri: String) { opened += uri }
        }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                val state by vm.state.collectAsState()
                CompositionLocalProvider(LocalUriHandler provides browser) {
                    Box(Modifier.requiredSize(900.dp, 760.dp)) { ProviderPageContent(vm, state) }
                }
            }
        }
        waitForIdle()
        return vm
    }

    @Test
    fun nadi2CreditShowsItsBalanceAndNothingToPress() = runComposeUiTest {
        show()
        onNodeWithText("$12.40 left").assertExists()
        onNodeWithText("Connect provider").performClick()
        onNodeWithText("Custom server").assertExists()
        assertTrue(opened.isEmpty())
    }

    @Test
    fun aKeyIsTypedHiddenAndConnected() = runComposeUiTest {
        val vm = show(ProviderPage.Choose)
        onNodeWithText("OpenRouter").performClick()
        onNodeWithText("Connect").assertIsNotEnabled()
        onNodeWithContentDescription("API key").performTextInput(FAKE_KEY)
        val shown = onNodeWithContentDescription("API key").fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
        assertFalse(FAKE_KEY in shown)
        onNodeWithText("Connect").performClick()
        waitForIdle()
        assertEquals(FAKE_KEY, providers.requests.single().apiKey)
        assertEquals("new", vm.state.value.connected?.id)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun signingInWithAPastedCodeOpensTheProvidersPageOnce() = runComposeUiTest {
        providers.userCode = null
        show(ProviderPage.Choose)
        onNodeWithText("Claude").performClick()
        onNodeWithText("Sign in with Claude").performClick()
        waitForIdle()
        assertEquals(listOf("https://example.test/device"), opened)
        onNodeWithText("Paste the code it shows you").assertExists()
        onNodeWithText("Submit").assertIsNotEnabled()
    }

    @Test
    fun aConnectionIsDisconnectedAfterAQuestion() = runComposeUiTest {
        show()
        onNodeWithText("OpenRouter").performClick()
        onNodeWithText("Remove provider").performClick()
        onNodeWithText("This removes the connection from every space. Writer and Researcher may stop until you reconnect.").assertExists()
        onNodeWithText("Cancel").performClick()
        assertEquals(1, providers.connections.size)
    }
}
