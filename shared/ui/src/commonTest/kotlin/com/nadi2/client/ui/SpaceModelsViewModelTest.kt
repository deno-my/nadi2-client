package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.ModelCatalog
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
        loadCatalog = { Nadi2Result.Success(ModelCatalog(emptyList(), null, null)) },
        loadOwnModels = { Nadi2Result.Success(bots.getValue(it)) },
        clearModel = { space, bot ->
            cleared += space to bot
            if (bot in refused) Nadi2Result.Failure(Nadi2Error.Unexpected("")) else Nadi2Result.Success(Unit)
        },
        scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
    ).also { it.load("personal") }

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
