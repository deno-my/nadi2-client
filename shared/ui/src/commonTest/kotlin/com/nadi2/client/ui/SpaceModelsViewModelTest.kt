package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.models.MediaKind
import com.nadi2.client.data.models.ModelRole
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpaceModelsViewModelTest {
    private val writer = OwnModelBot("w", "Writer")
    private val researcher = OwnModelBot("r", "Researcher")
    private val bots = mutableMapOf<String?, List<OwnModelBot>>("personal" to listOf(writer, researcher), "work" to emptyList())
    private val cleared = mutableListOf<Pair<String?, String>>()
    private val refused = mutableSetOf<String>()

    private fun TestScope.model() = SpaceModelsViewModel(
        loadCatalog = { Nadi2Result.Success(RoleCatalog) },
        loadOwnModels = { Nadi2Result.Success(bots.getValue(it)) },
        clearModel = { space, bot ->
            cleared += space to bot
            if (bot in refused) Nadi2Result.Failure(Nadi2Error.Unexpected("")) else Nadi2Result.Success(Unit)
        },
        rolesIn = { if (it == "personal") roles else otherRoles },
        onMainChanged = { mainChanges++ },
        scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
    ).also { it.load("personal") }

    private val roles = FakeModelRoles()
    private val otherRoles = FakeModelRoles(BotModels(null))
    private var mainChanges = 0

    private fun SpaceModelsViewModel.chosen(role: ModelRole = ModelRole.MAIN) = state.value.roles.getValue(role).models.chosen

    @Test
    fun changesTheMainModelAndItsThinking() = runTest {
        val model = model()
        model.readOptions(ModelRole.MAIN)
        model.setMain(ModelRole.MAIN, Opus)
        model.setThinking(ModelRole.MAIN, "high")
        assertEquals(BotModel("anthropic", "opus", thinking = "high", creditOfferingId = "o2"), model.chosen().main)
        // A level is kept even when the model starts at it; only Default leaves it to the model.
        model.setThinking(ModelRole.MAIN, "medium")
        assertEquals("medium", roles.saves.last().second.main?.thinking)
        model.setThinking(ModelRole.MAIN, null)
        assertEquals(null, roles.saves.last().second.main?.thinking)
        assertEquals(listOf(OnHaiku, OnSol), model.chosen().backups)
        assertEquals(4, mainChanges)
    }

    @Test
    fun knowsTheApprovalModelsNameBeforeItsPickerOpens() = runTest {
        assertEquals("Jev 1.14", model().state.value.options[ModelRole.APPROVAL]?.find("openrouter", "jev")?.label)
    }

    @Test
    fun ordersAndReplacesTheFallbacks() = runTest {
        val model = model()
        model.moveFallback(ModelRole.MAIN, 1, 0)
        assertEquals(listOf(OnSol, OnHaiku), model.chosen().backups)
        model.setFallback(ModelRole.MAIN, 0, Opus)
        assertEquals(BotModel("anthropic", "opus", creditOfferingId = "o2"), model.chosen().backups.first())
        model.removeFallback(ModelRole.MAIN, 1)
        model.setFallback(ModelRole.MAIN, 1, Sol)
        assertEquals(listOf("opus", "sol"), model.chosen().backups.map { it.modelId })
        assertEquals(0, mainChanges)
    }

    @Test
    fun theFirstFallbackStepsUpWhenTheModelIsRemoved() = runTest {
        val model = model()
        model.removeMain(ModelRole.MAIN)
        assertEquals(BotModels(OnHaiku, listOf(OnSol)), model.chosen())
        model.setMain(ModelRole.COMPUTER, Opus)
        model.useDefault(ModelRole.COMPUTER)
        assertEquals(BotModels(null), model.chosen(ModelRole.COMPUTER))
    }

    @Test
    fun aRefusedChangeIsPutBackWithTheReason() = runTest {
        val model = model()
        val before = model.chosen()
        roles.failure = Nadi2Error.Http(400, "Connect that model provider first")
        model.setMain(ModelRole.MAIN, Opus)
        assertEquals(before, model.chosen())
        assertEquals(BotMessage.Server("Connect that model provider first"), model.state.value.roles.getValue(ModelRole.MAIN).notice)
        model.setMedia(MediaKind.IMAGE, roles.otherImage)
        assertEquals(roles.image, model.state.value.media?.image?.chosen)
        assertEquals(BotMessage.Server("Connect that model provider first"), model.state.value.mediaNotice)
    }

    @Test
    fun aSaveNeverReachesTheNextSpace() = runTest {
        val model = model()
        val gate = CompletableDeferred<Unit>()
        roles.gate = gate
        model.setMain(ModelRole.MAIN, Opus)
        model.load("work")
        gate.complete(Unit)
        assertEquals("opus", roles.roles.getValue(ModelRole.MAIN).chosen.main?.modelId)
        assertEquals(BotModels(null), model.chosen())
        assertTrue(otherRoles.saves.isEmpty())
    }

    @Test
    fun anOlderServerOnlyShowsTheMainModel() = runTest {
        roles.failure = Nadi2Error.Http(404, "Not found")
        val state = model().state.value
        assertTrue(state.fixed)
        assertEquals(null, state.error)
        assertEquals(Sonnet, state.catalog?.default)
    }

    @Test
    fun choosesAnImageModel() = runTest {
        val model = model()
        model.setMedia(MediaKind.IMAGE, roles.otherImage)
        assertEquals(roles.otherImage, model.state.value.media?.image?.chosen)
        assertEquals(roles.otherImage, roles.shownMedia.image.chosen)
    }

    @Test
    fun clearsTheImageModelAndPutsItBackWhenRefused() = runTest {
        val model = model()
        model.setMedia(MediaKind.IMAGE, null)
        assertEquals(null, model.state.value.media?.image?.chosen)
        assertEquals(null, roles.shownMedia.image.chosen)
        model.setMedia(MediaKind.IMAGE, roles.image)
        roles.failure = Nadi2Error.Unexpected("")
        model.setMedia(MediaKind.IMAGE, null)
        assertEquals(roles.image, model.state.value.media?.image?.chosen)
        assertTrue(model.state.value.mediaNotice != null)
    }

    @Test
    fun nothingIsClearedBeforeItIsConfirmed() = runTest {
        val model = model()
        assertEquals(listOf(writer, researcher), model.state.value.ownModels)
        model.switchToDefault()
        model.askToSwitch()
        assertTrue(model.state.value.confirming)
        model.cancelSwitch()
        assertFalse(model.state.value.confirming)
        assertTrue(cleared.isEmpty())
    }

    @Test
    fun everyListedBotGoesBackToTheDefault() = runTest {
        val model = model()
        model.askToSwitch()
        model.switchToDefault()
        assertEquals(listOf<Pair<String?, String>>("personal" to "w", "personal" to "r"), cleared)
        assertEquals(OwnModelsResult(2, emptyList()), model.state.value.result)
        assertTrue(model.state.value.ownModels.isEmpty())
        assertFalse(model.state.value.confirming || model.state.value.busy)
    }

    @Test
    fun aNewMainModelNamesTheBotsThatKeepTheirOwnAndMovesThemWhenAsked() = runTest {
        val model = model()
        model.setThinking(ModelRole.MAIN, "high")
        model.removeFallback(ModelRole.MAIN, 0)
        assertTrue(model.state.value.keepOwn.isEmpty())
        model.setMain(ModelRole.MAIN, Opus)
        assertEquals(listOf(writer, researcher), model.state.value.keepOwn)
        assertTrue(cleared.isEmpty())
        model.useMainModel()
        assertEquals(listOf<Pair<String?, String>>("personal" to "w", "personal" to "r"), cleared)
        assertTrue(model.state.value.keepOwn.isEmpty() && model.state.value.ownModels.isEmpty())
        assertEquals(OwnModelsResult(2, emptyList()), model.state.value.result)
    }

    @Test
    fun nobodyIsNamedWhenEveryBotFollowsOrTheChangeIsRefused() = runTest {
        val model = model()
        roles.failure = Nadi2Error.Unexpected("")
        model.setMain(ModelRole.MAIN, Opus)
        assertTrue(model.state.value.keepOwn.isEmpty())
        roles.failure = null
        bots["personal"] = emptyList()
        model.setMain(ModelRole.MAIN, Opus)
        assertTrue(model.state.value.keepOwn.isEmpty())
    }

    @Test
    fun aBotThatFailsStaysToTryAgain() = runTest {
        refused += "r"
        val model = model()
        model.askToSwitch()
        model.switchToDefault()
        assertEquals(OwnModelsResult(1, listOf("Researcher")), model.state.value.result)
        assertEquals(listOf(researcher), model.state.value.ownModels)
        refused.clear()
        model.askToSwitch()
        model.switchToDefault()
        assertEquals(OwnModelsResult(1, emptyList()), model.state.value.result)
    }

    @Test
    fun anotherSpaceHasItsOwnBots() = runTest {
        val model = model()
        model.load("work")
        assertTrue(model.state.value.ownModels.isEmpty())
        model.askToSwitch()
        assertFalse(model.state.value.confirming)
    }
}
