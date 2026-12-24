package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.MAX_ROLE_BACKUPS
import com.nadi2.client.data.models.ConnectionKind
import com.nadi2.client.data.models.ModelRole
import com.nadi2.client.data.models.ProviderConnection
import com.nadi2.client.data.models.ProviderModel
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

@OptIn(ExperimentalTestApi::class)
class SpaceModelsUiTest {
    private val cleared = mutableListOf<String>()

    private fun ComposeUiTest.show(formFactor: Nadi2FormFactor) {
        val vm = SpaceModelsViewModel(
            loadCatalog = { Nadi2Result.Success(RoleCatalog) },
            loadOwnModels = { Nadi2Result.Success(listOf(OwnModelBot("w", "Writer"), OwnModelBot("r", "Researcher"))) },
            clearModel = { _, bot -> Nadi2Result.Success(cleared.add(bot)) },
            rolesIn = { roles },
            scope = CoroutineScope(Dispatchers.Unconfined),
        ).also { it.load(null) }
        val manage = ManageModels(connection = { id -> connection.takeIf { it.id == id } }, openProvider = { opened += it.id }, openModel = { at, model -> opened += "${at.id} ${model.id}" })
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = formFactor) {
                val state by vm.state.collectAsState()
                Box {
                    Column { SpaceModelsContent(vm, state, manage) }
                    KeepOwnNotice(vm, state)
                }
            }
        }
        waitForIdle()
        onNodeWithText("Claude Sonnet 5.5").assertExists()
    }

    private val roles = FakeModelRoles()
    private val opened = mutableListOf<String>()
    private val connection = ProviderConnection("c1", "openrouter", "OpenRouter", "Work", ConnectionKind.API_KEY, catalog = listOf(ProviderModel("haiku", "Claude Haiku 5.5")))
    private val main get() = roles.roles.getValue(ModelRole.MAIN).chosen

    @Test
    fun aComputerPicksTheMainModel() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        onAllNodesWithText("Coming soon").assertCountEquals(0)
        onNodeWithText("Claude Sonnet 5.5").performClick()
        waitForIdle()
        onNodeWithText("Main model for all your bots").assertExists()
        onNodeWithText("Claude Opus 5.5").performClick()
        waitForIdle()
        assertEquals("opus", main.main?.modelId)
    }

    @Test
    fun aComputerOrdersTheFallbacksAndOpensTheirProvider() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        onNodeWithText("2 fallbacks").performClick()
        onAllNodesWithText("OpenRouter (Work)").assertCountEquals(2)
        onNodeWithContentDescription("Move GPT-6.1 Sol up").performClick()
        waitForIdle()
        assertEquals(listOf(OnSol, OnHaiku), main.backups)
        onNodeWithContentDescription("Claude Haiku 5.5 options").performClick()
        onNodeWithText("Manage model").performClick()
        onNodeWithContentDescription("Claude Haiku 5.5 options").performClick()
        onNodeWithText("Manage provider").performClick()
        assertEquals(listOf("c1 haiku", "c1"), opened)
        onNodeWithContentDescription("Remove GPT-6.1 Sol").performClick()
        waitForIdle()
        onNodeWithText("1 fallback").assertExists()
    }

    @Test
    fun theMenuSetsThinkingAndRemoves() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH)
        onNodeWithText("Nadi Bot Credit, Thinking: Default").assertExists()
        onNodeWithContentDescription("Claude Sonnet 5.5 options").performClick()
        onNodeWithText("Manage provider").assertDoesNotExist()
        onNodeWithText("Thinking").performClick()
        onNodeWithText("High").performClick()
        waitForIdle()
        assertEquals("high", main.main?.thinking)
        onNodeWithContentDescription("Claude Sonnet 5.5 options").performClick()
        onNodeWithText("Thinking").performClick()
        onNodeWithText("Default").performClick()
        waitForIdle()
        assertEquals(null, main.main?.thinking)
        onNodeWithContentDescription("Claude Sonnet 5.5 options").performClick()
        onNodeWithText("Remove").performClick()
        waitForIdle()
        assertEquals(OnHaiku, main.main)
    }

    @Test
    fun theApprovalModelShowsOnlyWhileAModelApproves() = runComposeUiTest {
        roles.approvesByModel = false
        show(Nadi2FormFactor.DESKTOP)
        onNodeWithText("Approval model").assertDoesNotExist()
    }

    @Test
    fun theOtherRolesSayWhatRunsUntilOneIsChosen() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        onNodeWithText("Default (Claude Opus 5.5)").assertExists()
        // The main model sees the screen, so this one is only there when asked for.
        onNodeWithText("Same as main model").assertDoesNotExist()
        onNodeWithContentDescription("Claude Sonnet 5.5 options").performClick()
        onNodeWithText("Computer-use model…").performClick()
        onNodeWithText("Same as main model").performClick()
        waitForIdle()
        onNodeWithText("GPT-6.1 Sol").assertDoesNotExist()
        onNodeWithText("Claude Opus 5.5").performClick()
        waitForIdle()
        assertEquals("opus", roles.roles.getValue(ModelRole.COMPUTER).chosen.main?.modelId)
    }

    @Test
    fun aMainModelThatSeesNoScreenBringsTheComputerModel() = runComposeUiTest {
        roles.roles[ModelRole.MAIN] = roles.roles.getValue(ModelRole.MAIN).copy(seesImages = false)
        show(Nadi2FormFactor.TOUCH)
        onNodeWithText("Computer-use model").assertExists()
    }

    @Test
    fun theServersOwnModelTakesFallbacks() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        onNodeWithContentDescription("Claude Opus 5.5 options").performClick()
        onNodeWithText("Remove").assertDoesNotExist()
        onNodeWithText("Add fallback").performClick()
        waitForIdle()
        // In the main row, and offered by the open picker.
        onAllNodesWithText("Claude Sonnet 5.5", substring = true).assertCountEquals(2)
    }

    @Test
    fun aComputerChoosesTheImageModel() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP)
        onNodeWithText("Video model").assertDoesNotExist()
        onNodeWithText("GPT Image 2 OpenRouter (Work)").performClick()
        onNodeWithText("Flux OpenRouter (Work)").performClick()
        waitForIdle()
        assertEquals(roles.otherImage, roles.shownMedia.image.chosen)
    }

    @Test
    fun aRoleOffersASixthFallbackAndStopsAtTen() = runComposeUiTest {
        fun with(count: Int) = roles.roles.getValue(ModelRole.MAIN).let { it.copy(chosen = it.chosen.copy(backups = List(count) { n -> BotModel("openrouter", "m$n") }, maxBackups = MAX_ROLE_BACKUPS)) }
        roles.roles[ModelRole.MAIN] = with(9)
        show(Nadi2FormFactor.DESKTOP)
        onNodeWithText("9 fallbacks").performClick()
        onNodeWithText("Fallbacks, 9 of 10").assertExists()
        onNodeWithText("Add fallback").performClick()
        waitForIdle()
        onNodeWithText("Claude Opus 5.5").performClick()
        waitForIdle()
        assertEquals(10, main.backups.size)
        onNodeWithText("Add fallback").assertDoesNotExist()
    }

    @Test
    fun theImageModelCanBeCleared() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH)
        onNodeWithText("GPT Image 2").performClick()
        onNodeWithText("None").performClick()
        waitForIdle()
        assertEquals(null, roles.shownMedia.image.chosen)
        onNodeWithText("None").assertExists()
    }

    @Test
    fun withNoImageModelTheMainOneIsNamedWhereItMakesThem() = runComposeUiTest {
        roles.shownMedia = roles.shownMedia.copy(image = roles.shownMedia.image.choose(null).copy(usesMainModel = true))
        show(Nadi2FormFactor.TOUCH)
        onAllNodesWithText("Same as main model").assertCountEquals(1)
        onNodeWithText("None").assertDoesNotExist()
    }

    @Test
    fun theBotsThatKeepTheirOwnModelAreNamedAndMovedAtOnce() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH)
        onNodeWithText("Writer and Researcher keep their own model").assertDoesNotExist()
        // The first fallback steps up.
        onNodeWithContentDescription("Claude Sonnet 5.5 options").performClick()
        onNodeWithText("Remove").performClick()
        onNodeWithText("Writer and Researcher keep their own model").assertExists()
        onNodeWithText("Use main model").performClick()
        waitForIdle()
        assertEquals(listOf("w", "r"), cleared)
        onNodeWithText("Writer and Researcher keep their own model").assertDoesNotExist()
    }

    private fun ComposeUiTest.confirm() {
        onNodeWithText("Switch 2 bots to the space default?").assertExists()
        onNodeWithText("Their own model and backup models are cleared. You can pick them again in each bot.").assertExists()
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
