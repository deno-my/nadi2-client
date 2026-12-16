package com.nadi2.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SpaceModelsUiTest {
    private val cleared = mutableListOf<String>()

    private fun ComposeUiTest.show(formFactor: Nadi2FormFactor) {
        val vm = SpaceModelsViewModel(
            loadCatalog = { Nadi2Result.Success(ModelCatalog(listOf(ModelChoice("anthropic", "sonnet", "Claude Sonnet 5.5", true)), "anthropic", "sonnet")) },
            loadOwnModels = { Nadi2Result.Success(listOf(OwnModelBot("w", "Writer"), OwnModelBot("r", "Researcher"))) },
            clearModel = { _, bot -> Nadi2Result.Success(cleared.add(bot)) },
            scope = CoroutineScope(Dispatchers.Unconfined),
        ).also { it.load(null) }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = formFactor) {
                val state by vm.state.collectAsState()
                Column { SpaceModelsContent(vm, state) }
            }
        }
        waitForIdle()
        onNodeWithText("Claude Sonnet 5.5").assertExists()
    }

    private fun ComposeUiTest.confirm() {
        onNodeWithText("Switch 2 bots to the space default?").assertExists()
        assertTrue(cleared.isEmpty())
        onNodeWithText("Switch").performClick()
        waitForIdle()
        assertEquals(listOf("w", "r"), cleared)
        onNodeWithText("2 bots now use the space default.").assertExists()
    }

    @Test
    fun aComputerAsksBeforeClearingTheBotsModels() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        onNodeWithContentDescription("Bots with their own model").performClick()
        onNodeWithText("Writer").assertExists()
        onNodeWithText("Use main model").performClick()
        confirm()
        onNodeWithContentDescription("Bots with their own model").assertDoesNotExist()
    }

    @Test
    fun aPhoneAsksBeforeClearingTheBotsModels() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH)
        onNodeWithText("2 bots have their own model: Writer, Researcher").assertExists()
        onNodeWithText("Use space default").performClick()
        confirm()
        onNodeWithText("Use space default").assertDoesNotExist()
    }
}
