package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.ArchivedBot
import com.nadi2.client.data.bots.BotChanges
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.ConnectedProviders
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.bots.NewBot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val LEVELS = listOf("off", "low", "medium", "high")
private val SONNET = ModelChoice("openrouter", "sonnet", "Claude Sonnet 5.5", recommended = true, credit = true, thinkingLevels = LEVELS)
private val OPUS = ModelChoice("openrouter", "opus", "Claude Opus 5.5", recommended = false, credit = true, thinkingLevels = LEVELS)
private val GEMINI = ModelChoice("openrouter", "gemini", "Gemini 3 Pro", recommended = false, credit = true, thinkingLevels = LEVELS)
private val DEEPSEEK = ModelChoice("deepseek", "v4", "DeepSeek V4", recommended = false, thinkingLevels = listOf("high"))
private val MISTRAL = ModelChoice("mistral", "large", "Mistral Large", recommended = false)

private fun ModelChoice.model(credential: String? = null, thinking: String? = null) = BotModel(provider, id, credential, thinking)

internal val OWN = BotModels(OPUS.model("c1", "high"), listOf(GEMINI.model("c1", "low"), DEEPSEEK.model("c2")))

internal class ModelBots(var server: BotModels = OWN) : BotRepository {
    val saves = mutableListOf<BotModels>()
    val updates = mutableListOf<BotChanges>()
    var refuse: Nadi2Error? = null
    var loads: Nadi2Error? = null

    /** When set, a save waits for it. */
    var gate: CompletableDeferred<Unit>? = null

    /** A server that does not list connections, unless a test says what is connected. */
    var connected = ConnectedProviders.UNKNOWN
    var offered = listOf(SONNET, OPUS, GEMINI, DEEPSEEK, MISTRAL)

    override suspend fun models() = Nadi2Result.Success(ModelCatalog(offered, "openrouter", "sonnet", connected))

    override suspend fun botModels(botId: String): Nadi2Result<BotModels> = loads?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(server)

    override suspend fun saveModels(botId: String, models: BotModels): Nadi2Result<BotModels> {
        saves += models
        gate?.await()
        refuse?.let { return Nadi2Result.Failure(it) }
        server = if (models.followsDefault) BotModels(null) else models
        return Nadi2Result.Success(server)
    }

    override suspend fun update(botId: String, changes: BotChanges): Nadi2Result<BotProfile> {
        updates += changes
        refuse?.let { return Nadi2Result.Failure(it) }
        server = server.withThinking(changes.thinking?.level)
        return Nadi2Result.Success(BotProfile("b1", "Writer", "", "", null, null, null, thinkingLevel = server.thinking, notifyOnFinish = true))
    }

    override suspend fun profile(botId: String) = error("not used")
    override suspend fun create(bot: NewBot) = error("not used")
    override suspend fun archive(botId: String) = error("not used")
    override suspend fun restore(botId: String) = error("not used")
    override suspend fun archived(): Nadi2Result<List<ArchivedBot>> = error("not used")
    override suspend fun removePreview(botId: String) = error("not used")
    override suspend fun remove(botId: String, deleteMemories: Boolean) = error("not used")
    override suspend fun photo(path: String) = error("not used")
}

@OptIn(ExperimentalCoroutinesApi::class)
class BotModelsViewModelTest {
    private fun TestScope.loaded(bots: ModelBots) = BotModelsViewModel(bots, "b1", this).also { advanceUntilIdle() }

    @Test
    fun namesTheModelTheBotRunsOn() = runTest {
        assertEquals("Claude Opus 5.5", loaded(ModelBots()).state.value.modelName)
        assertEquals("Claude Sonnet 5.5", loaded(ModelBots(BotModels(null))).state.value.modelName)
        assertEquals("DeepSeek V4.1 Flash 1017", loaded(ModelBots(BotModels(BotModel("openrouter", "deepseek/deepseek-v4.1-flash-1017")))).state.value.modelName, "one no longer listed")
    }

    @Test
    fun aNewMainIsSentWithTheBackups() = runTest {
        val bots = ModelBots()
        val vm = loaded(bots)
        vm.setMain(SONNET)
        assertEquals("Claude Sonnet 5.5", vm.state.value.modelName, "the change shows at once")
        advanceUntilIdle()
        assertEquals(listOf(SONNET.model(), GEMINI.model("c1", "low"), DEEPSEEK.model("c2")), bots.saves.single().toSave)
        vm.setMain(SONNET)
        advanceUntilIdle()
        assertEquals(1, bots.saves.size, "picking it again saves nothing")
    }

    @Test
    fun aBackupPickedAsTheMainIsNotSentTwice() = runTest {
        val bots = ModelBots()
        loaded(bots).setMain(GEMINI)
        advanceUntilIdle()
        assertEquals(listOf(GEMINI.model("c1"), DEEPSEEK.model("c2")), bots.saves.single().toSave)
    }

    @Test
    fun nothingIsSavedBeforeTheBackupsAreKnown() = runTest {
        val bots = ModelBots().apply { loads = Nadi2Error.Network("offline") }
        val vm = loaded(bots)
        assertNotNull(vm.state.value.error)
        vm.setMain(SONNET)
        vm.useDefault()
        advanceUntilIdle()
        assertTrue(bots.saves.isEmpty())
        bots.loads = null
        vm.load()
        advanceUntilIdle()
        assertNull(vm.state.value.error)
        assertEquals(OWN, vm.state.value.models)
    }

    @Test
    fun aRefusedChangeIsPutBackAndExplained() = runTest {
        val bots = ModelBots().apply { refuse = Nadi2Error.Http(400, "Connect that model provider first") }
        val vm = loaded(bots)
        vm.setMain(MISTRAL)
        advanceUntilIdle()
        assertEquals(OWN, vm.state.value.models)
        assertEquals(BotMessage.Server("Connect that model provider first"), vm.state.value.notice)
    }

    @Test
    fun quickChangesAreSavedInOrderTheNewestLast() = runTest {
        val bots = ModelBots().apply { gate = CompletableDeferred() }
        val vm = loaded(bots)
        vm.removeBackup(0)
        testScheduler.runCurrent()
        vm.removeBackup(0)
        vm.setThinking("low")
        bots.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(2, bots.saves.size)
        assertEquals(BotModels(OPUS.model("c1", "low")), bots.server)
        assertEquals(bots.server, vm.state.value.models)
    }

    @Test
    fun aLoadThatBeganBeforeAChangeDoesNotUndoIt() = runTest {
        val bots = ModelBots()
        val vm = loaded(bots)
        vm.load()
        vm.setMain(SONNET)
        advanceUntilIdle()
        assertEquals("sonnet", vm.state.value.models?.main?.modelId)
    }

    @Test
    fun theDefaultSendsAnEmptyList() = runTest {
        val bots = ModelBots()
        val vm = loaded(bots)
        vm.useDefault()
        advanceUntilIdle()
        assertTrue(bots.saves.single().toSave.isEmpty())
        assertEquals(true, vm.state.value.models?.followsDefault)
    }

    @Test
    fun aBotOnTheDefaultSavesOnlyItsThinkingLevel() = runTest {
        val bots = ModelBots(BotModels(null))
        val vm = loaded(bots)
        vm.setThinking("low")
        advanceUntilIdle()
        assertTrue(bots.saves.isEmpty())
        assertEquals("low", bots.updates.single().thinking?.level)
        assertEquals("low", vm.state.value.models?.thinking)
        vm.setThinking("medium")
        advanceUntilIdle()
        assertNull(bots.updates.last().thinking?.level, "the model's own level is not pinned")
    }

    @Test
    fun theThinkingKeyStepsThroughTheLevels() = runTest {
        val vm = loaded(ModelBots(BotModels(OPUS.model())))
        val seen = List(4) {
            vm.nextThinking()
            advanceUntilIdle()
            vm.state.value.models?.thinking ?: "medium"
        }
        assertEquals(listOf("high", "off", "low", "medium"), seen)
    }

    @Test
    fun backupsAreAddedChangedAndMoved() = runTest {
        val bots = ModelBots()
        val vm = loaded(bots)
        vm.setBackup(2, SONNET)
        vm.setBackupThinking(2, "high")
        vm.moveBackup(2, 0)
        vm.setBackup(1, MISTRAL)
        advanceUntilIdle()
        assertEquals(listOf(OPUS.model("c1", "high"), SONNET.model(thinking = "high"), MISTRAL.model(), DEEPSEEK.model("c2")), bots.server.toSave)
        val before = bots.saves.size
        vm.setBackup(0, SONNET)
        advanceUntilIdle()
        assertEquals(before, bots.saves.size, "the same model keeps its thinking level")
    }

    @Test
    fun theBotsOwnProvidersCountAsConnectedWhenTheServerDoesNotSay() = runTest {
        val bots = ModelBots()
        val vm = loaded(bots)
        fun accounts() = vm.state.value.let { it.catalog.accountsToPick(it.inUse) }.map { it.name }
        assertEquals(listOf("Nadi Bot Credit", "DeepSeek"), accounts())
        bots.connected = ConnectedProviders(setOf("mistral"), known = true)
        vm.load()
        advanceUntilIdle()
        assertEquals(listOf("Nadi Bot Credit", "Mistral"), accounts())
    }
}
