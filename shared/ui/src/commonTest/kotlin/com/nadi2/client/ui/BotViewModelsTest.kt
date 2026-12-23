package com.nadi2.client.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.ArchivedBot
import com.nadi2.client.data.bots.BotChanges
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.BotSwitch
import com.nadi2.client.data.bots.InstructionVersion
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChange
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.bots.NewBot
import com.nadi2.client.data.bots.SwitchChange
import com.nadi2.client.ui.components.avatarFamily
import com.nadi2.client.ui.components.avatarSeed
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_error_network
import com.nadi2.client.ui.resources.bot_photo_refused
import com.nadi2.client.ui.theme.Nadi2Brand
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val WRITER = BotProfile(
    id = "b1",
    name = "Writer",
    description = "Drafts emails",
    instructions = "Write in a warm voice.",
    color = "#A27952",
    modelProvider = null,
    modelId = null,
    notifyOnFinish = true,
)

private val CATALOG = ModelCatalog(
    listOf(ModelChoice("anthropic", "claude-sonnet-5-5", "Claude Sonnet 5.5", true), ModelChoice("openai", "gpt-6", "GPT-6", false)),
    defaultProvider = "anthropic",
    defaultModel = "claude-sonnet-5-5",
)

/** Answers from memory; [writeError] makes every create, update, archive and restore fail. */
internal class FakeBots : BotRepository {
    var profile: Nadi2Result<BotProfile> = Nadi2Result.Success(WRITER)
    var writeError: Nadi2Error? = null
    val updates = mutableListOf<BotChanges>()
    val created = mutableListOf<NewBot>()
    val archivedIds = mutableListOf<String>()
    val restoredIds = mutableListOf<String>()
    var archivedList: Nadi2Result<List<ArchivedBot>> = Nadi2Result.Success(
        listOf(ArchivedBot("b7", "Travel planner", "#3EC5A8", "Booked", "2026-12-01T10:00:00Z"), ArchivedBot("b8", "Researcher", "#F5A03C", "", null)),
    )

    override suspend fun archive(botId: String): Nadi2Result<Unit> {
        archivedIds += botId
        return writeError?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(Unit)
    }

    override suspend fun restore(botId: String): Nadi2Result<Unit> {
        restoredIds += botId
        return writeError?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(Unit)
    }

    override suspend fun archived(): Nadi2Result<List<ArchivedBot>> = archivedList

    override suspend fun removePreview(botId: String): Nadi2Result<List<String>> = Nadi2Result.Success(emptyList())

    override suspend fun remove(botId: String, deleteMemories: Boolean): Nadi2Result<Set<String>> = Nadi2Result.Success(emptySet())

    override suspend fun photo(path: String): Nadi2Result<ByteArray> = Nadi2Result.Failure(Nadi2Error.Network("offline"))

    override suspend fun profile(botId: String) = profile

    override suspend fun models(): Nadi2Result<ModelCatalog> = Nadi2Result.Success(CATALOG)

    override suspend fun botModels(botId: String): Nadi2Result<BotModels> = Nadi2Result.Success(BotModels(null))

    override suspend fun saveModels(botId: String, models: BotModels): Nadi2Result<BotModels> = Nadi2Result.Success(models)

    override suspend fun create(bot: NewBot): Nadi2Result<BotProfile> {
        created += bot
        writeError?.let { return Nadi2Result.Failure(it) }
        return Nadi2Result.Success(WRITER.copy(id = "b9", name = bot.name, description = "", color = bot.color, instructions = bot.instructions))
    }

    override suspend fun restoreInstructions(botId: String, versionId: String, expected: String): Nadi2Result<BotProfile> {
        val current = (profile as Nadi2Result.Success).value
        if (current.instructions != expected) return Nadi2Result.Failure(Nadi2Error.Http(409, "Instructions changed"))
        return Nadi2Result.Success(current.copy(instructions = "From $versionId")).also { profile = it }
    }

    override suspend fun update(botId: String, changes: BotChanges): Nadi2Result<BotProfile> {
        updates += changes
        val off = (profile as? Nadi2Result.Success)?.value?.settings?.disabledBuiltinTools.orEmpty()
        if (changes.tools != null && changes.tools?.expected != off) return Nadi2Result.Failure(Nadi2Error.Http(409, "Changed"))
        writeError?.let { return Nadi2Result.Failure(it) }
        val current = (profile as Nadi2Result.Success).value
        val next = current.copy(
            name = changes.name ?: current.name,
            description = changes.description ?: current.description,
            instructions = changes.instructions ?: current.instructions,
            color = changes.color ?: current.color,
            notifyOnFinish = changes.notifyOnFinish ?: current.notifyOnFinish,
            modelProvider = when (val m = changes.model) { null -> current.modelProvider; ModelChange.Default -> null; is ModelChange.To -> m.provider },
            modelId = when (val m = changes.model) { null -> current.modelId; ModelChange.Default -> null; is ModelChange.To -> m.id },
            thinkingLevel = changes.thinking?.let { it.level } ?: current.thinkingLevel,
            settings = current.settings.let { now -> changes.switch?.let { now.with(it.switch, it.on) } ?: now }.let { now -> changes.privateChats?.let(now::withPrivateChats) ?: now }
                .let { now -> changes.tools?.let { now.copy(disabledBuiltinTools = it.off) } ?: now },
        )
        profile = Nadi2Result.Success(next)
        return Nadi2Result.Success(next)
    }
}

private val REFUSED = Nadi2Error.Http(422, "Name is taken")

private val REFUSED_TEXT = BotMessage.Server("Name is taken")

private val PHOTO = "data:image/webp;base64,UklGRg=="

class BotProfileViewModelTest {
    private fun TestScope.loaded(bots: FakeBots = FakeBots()): BotProfileViewModel =
        BotProfileViewModel(bots, "b1", this).also { advanceUntilIdle() }

    @Test
    fun loadsTheBot() = runTest {
        val state = loaded().state.value
        assertFalse(state.loading)
        assertEquals("Writer", state.profile?.name)
    }

    @Test
    fun aServerRefusalKeepsItsOwnWords() = runTest {
        val bots = FakeBots().apply { writeError = Nadi2Error.Http(422, "Name is taken") }
        val vm = loaded(bots)
        vm.setNotifications(false)
        advanceUntilIdle()
        assertEquals(BotMessage.Server("Name is taken"), vm.state.value.notice)
    }

    @Test
    fun aSwitchMovesAtOnceAndGoesBackWhenItIsNotSaved() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.setSwitch(BotSwitch.OTHER_BOTS, false)
        assertEquals(false, vm.state.value.profile?.settings?.fleetManagement)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.savedChanges)
        bots.writeError = REFUSED
        vm.setSwitch(BotSwitch.READ_ALOUD, true)
        assertEquals(true, vm.state.value.profile?.settings?.autoSpeak)
        advanceUntilIdle()
        assertEquals(false, vm.state.value.profile?.settings?.autoSpeak)
        assertEquals(false, vm.state.value.profile?.settings?.fleetManagement)
        assertEquals(REFUSED_TEXT, vm.state.value.notice)
    }

    @Test
    fun switchesMovedInARowAreAllSaved() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.setSwitch(BotSwitch.CHECK_INS, false)
        vm.setSwitch(BotSwitch.SHORT_TEXTS, true)
        vm.setPrivateChats(true)
        advanceUntilIdle()
        assertEquals(listOf(SwitchChange(BotSwitch.CHECK_INS, false), SwitchChange(BotSwitch.SHORT_TEXTS, true), null), bots.updates.map { it.switch })
        val settings = vm.state.value.profile!!.settings
        assertEquals(listOf(false, true, true), listOf(settings.isOn(BotSwitch.CHECK_INS), settings.isOn(BotSwitch.SHORT_TEXTS), settings.privateChats))
    }

    @Test
    fun aToolGoesOnTopOfWhatWasChangedElsewhere() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.setTool("web_search", false)
        vm.setTool("web_fetch", false)
        advanceUntilIdle()
        assertEquals(listOf("web_search", "web_fetch"), vm.state.value.profile?.settings?.disabledBuiltinTools)
        // Another device turned the search on again and put a skill aside.
        val now = (bots.profile as Nadi2Result.Success).value
        bots.profile = Nadi2Result.Success(now.copy(settings = now.settings.copy(disabledBuiltinTools = listOf("skill:s1", "web_fetch"))))
        vm.setTool("web_fetch", true)
        advanceUntilIdle()
        assertEquals(listOf("skill:s1"), vm.state.value.profile?.settings?.disabledBuiltinTools)
        assertNull(vm.state.value.notice)
        bots.writeError = REFUSED
        vm.setTool("web_search", false)
        advanceUntilIdle()
        assertEquals(listOf("skill:s1"), vm.state.value.profile?.settings?.disabledBuiltinTools)
        assertEquals(REFUSED_TEXT, vm.state.value.notice)
    }

    @Test
    fun theDescriptionIsSavedFromEditOnlyWhenItChanged() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startEdit()
        val description = assertNotNull(vm.state.value.editing?.description)
        assertEquals(WRITER.description, description.text.toString())
        description.setTextAndPlaceCursorAtEnd("Writes the bakery's posts ")
        vm.saveEdit()
        advanceUntilIdle()
        assertEquals("Writes the bakery's posts", bots.updates.single().description)
        assertEquals("Writes the bakery's posts", vm.state.value.profile?.description)
    }

    @Test
    fun earlierInstructionsGoIntoTheOpenForm() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startEdit()
        val form = assertNotNull(vm.state.value.editing)
        form.name.setTextAndPlaceCursorAtEnd("Scribe")
        vm.restoreInstructions(InstructionVersion("v1", "", "Manual edit", ""))
        advanceUntilIdle()
        assertEquals("From v1", form.instructions.text.toString())
        assertEquals("Scribe", form.name.text.toString())
        vm.saveEdit()
        advanceUntilIdle()
        // They are the bot's already, so only the name is left to save.
        assertEquals(BotChanges(name = "Scribe"), bots.updates.single())
    }

    @Test
    fun instructionsChangedElsewhereAreBroughtInWithReload() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startEdit()
        bots.profile = Nadi2Result.Success(WRITER.copy(instructions = "Changed on the web"))
        vm.restoreInstructions(InstructionVersion("v1", "", "Manual edit", ""))
        advanceUntilIdle()
        val refused = assertNotNull(vm.state.value.editing)
        assertTrue(refused.conflict)
        assertFalse(refused.busy)
        assertEquals("Write in a warm voice.", refused.instructions.text.toString())
        vm.reloadInstructions()
        advanceUntilIdle()
        val reloaded = assertNotNull(vm.state.value.editing)
        assertFalse(reloaded.conflict)
        assertNull(reloaded.error)
        assertEquals("Changed on the web", reloaded.instructions.text.toString())
    }

    @Test
    fun aFailedLoadCanBeTriedAgain() = runTest {
        val bots = FakeBots().apply { profile = Nadi2Result.Failure(Nadi2Error.Network("offline")) }
        val vm = loaded(bots)
        assertEquals(BotMessage.Known(Res.string.bot_error_network), vm.state.value.error)
        bots.profile = Nadi2Result.Success(WRITER)
        vm.load()
        advanceUntilIdle()
        assertNull(vm.state.value.error)
        assertEquals("Writer", vm.state.value.profile?.name)
    }

    @Test
    fun notificationsSwitchSaves() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.setNotifications(false)
        assertFalse(vm.state.value.profile!!.notifyOnFinish, "the switch moves at once")
        advanceUntilIdle()
        assertEquals(listOf(BotChanges(notifyOnFinish = false)), bots.updates)
        assertEquals(1, vm.state.value.savedChanges)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun aRefusedChangeIsPutBackAndExplained() = runTest {
        val bots = FakeBots().apply { writeError = REFUSED }
        val vm = loaded(bots)
        vm.setNotifications(false)
        advanceUntilIdle()
        assertTrue(vm.state.value.profile!!.notifyOnFinish)
        assertEquals(REFUSED_TEXT, vm.state.value.notice)
        assertEquals(0, vm.state.value.savedChanges)
    }

    @Test
    fun editSendsOnlyWhatChangedWithTheInstructionsItOpened() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startEdit()
        val form = assertNotNull(vm.state.value.editing)
        assertEquals("Writer", form.name.text.toString())
        assertNull(form.look, "an existing bot keeps its body")
        form.name.setTextAndPlaceCursorAtEnd("Scribe")
        form.instructions.setTextAndPlaceCursorAtEnd("Keep it short.")
        vm.setEditColor("#3EC5A8")
        assertEquals("Scribe", vm.state.value.editing!!.name.text.toString(), "a colour change keeps what was typed")
        vm.saveEdit()
        assertTrue(vm.state.value.editing!!.busy)
        advanceUntilIdle()
        assertEquals(
            BotChanges(name = "Scribe", instructions = "Keep it short.", expectedInstructions = "Write in a warm voice.", color = "#3EC5A8"),
            bots.updates.single(),
        )
        assertNull(vm.state.value.editing)
        assertEquals("Scribe", vm.state.value.profile?.name)
        assertEquals(1, vm.state.value.savedChanges)
    }

    @Test
    fun aColourFromOutsideThePaletteStaysOnOfferAfterAnotherIsPicked() = runTest {
        val bots = FakeBots().apply { profile = Nadi2Result.Success(WRITER.copy(color = "#123456")) }
        val vm = loaded(bots)
        vm.startEdit()
        val own = vm.state.value.profile!!.color!!
        assertFalse(Nadi2Brand.botColorValues.any { it.equals(own, ignoreCase = true) }, "the fixture's colour is not in the palette")
        assertEquals(own, vm.state.value.editing!!.colors.first())
        vm.setEditColor(Nadi2Brand.botColorValues[1])
        assertEquals(own, vm.state.value.editing!!.colors.first(), "the bot's own colour can still be picked again")
    }

    @Test
    fun anotherColourKeepsTheShapeTheBotWasGiven() = runTest {
        val bots = FakeBots().apply { profile = Nadi2Result.Success(WRITER.copy(color = "#123456::shape_3")) }
        val vm = loaded(bots)
        vm.startEdit()
        assertEquals("#123456", vm.state.value.editing!!.colors.first(), "the colours on offer have no shape in them")
        vm.setEditColor("#3EC5A8")
        vm.saveEdit()
        advanceUntilIdle()
        assertEquals(BotChanges(color = "#3EC5A8::shape_3"), bots.updates.single())
    }

    @Test
    fun anEditWithNoChangesJustCloses() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startEdit()
        vm.saveEdit()
        advanceUntilIdle()
        assertNull(vm.state.value.editing)
        assertTrue(bots.updates.isEmpty())
    }

    @Test
    fun aRefusedEditStaysOpenWithTheReason() = runTest {
        val bots = FakeBots().apply { writeError = REFUSED }
        val vm = loaded(bots)
        vm.startEdit()
        vm.state.value.editing!!.instructions.setTextAndPlaceCursorAtEnd("Emails only")
        vm.saveEdit()
        advanceUntilIdle()
        val form = assertNotNull(vm.state.value.editing)
        assertFalse(form.busy)
        assertEquals("Emails only", form.instructions.text.toString())
        assertEquals(REFUSED_TEXT, form.error)
        assertEquals("Write in a warm voice.", vm.state.value.profile?.instructions)
    }

    @Test
    fun aNewPhotoIsSavedInPlaceOfTheColour() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startEdit()
        vm.setEditPhoto(PHOTO)
        assertEquals(PHOTO, vm.state.value.editing!!.avatarValue)
        vm.saveEdit()
        advanceUntilIdle()
        assertEquals(BotChanges(color = PHOTO), bots.updates.single())
        assertEquals(PHOTO, vm.state.value.profile?.photo)
    }

    @Test
    fun removingThePhotoGoesBackToAColour() = runTest {
        val bots = FakeBots().apply { profile = Nadi2Result.Success(WRITER.copy(color = "/api/v1/bot-avatars/s/b1/0123456789abcdef0123456789abcdef")) }
        val vm = loaded(bots)
        vm.startEdit()
        val form = vm.state.value.editing!!
        assertNotNull(form.photo)
        assertEquals(Nadi2Brand.DEFAULT_BOT_COLOR, form.color, "a bot with a photo starts from the default colour")
        vm.setEditPhoto(null)
        vm.saveEdit()
        advanceUntilIdle()
        assertEquals(BotChanges(color = Nadi2Brand.DEFAULT_BOT_COLOR), bots.updates.single())
    }

    @Test
    fun aRefusedPhotoSaysSoInTheAppsWords() = runTest {
        val bots = FakeBots().apply { writeError = Nadi2Error.Http(400, "Invalid input") }
        val vm = loaded(bots)
        vm.startEdit()
        vm.setEditPhoto(PHOTO)
        vm.saveEdit()
        advanceUntilIdle()
        assertEquals(BotMessage.Known(Res.string.bot_photo_refused), vm.state.value.editing?.error)
        assertEquals(PHOTO, vm.state.value.editing?.photo, "the photo stays picked, to try again or remove")
    }

    @Test
    fun archiveAsksFirstThenTellsTheApp() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startEdit()
        vm.askArchive()
        assertTrue(vm.state.value.confirmingArchive)
        vm.cancelArchive()
        assertFalse(vm.state.value.confirmingArchive)
        assertTrue(bots.archivedIds.isEmpty())
        vm.askArchive()
        vm.archive()
        advanceUntilIdle()
        assertEquals(listOf("b1"), bots.archivedIds)
        assertTrue(vm.state.value.archived)
        assertNull(vm.state.value.editing)
    }

    @Test
    fun aRefusedArchiveKeepsTheFormOpenWithTheReason() = runTest {
        val bots = FakeBots().apply { writeError = REFUSED }
        val vm = loaded(bots)
        vm.startEdit()
        vm.archive()
        advanceUntilIdle()
        assertFalse(vm.state.value.archived)
        assertEquals(REFUSED_TEXT, vm.state.value.editing?.error)
        assertFalse(vm.state.value.editing!!.busy)
    }

    @Test
    fun aBlankNameCannotBeSaved() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startEdit()
        vm.state.value.editing!!.name.setTextAndPlaceCursorAtEnd("   ")
        assertFalse(vm.state.value.editing!!.canSubmit)
        vm.saveEdit()
        advanceUntilIdle()
        assertTrue(bots.updates.isEmpty())
    }
}

class NewBotViewModelTest {
    @Test
    fun startsWithTheFirstColourAndTheMockupLook() = runTest {
        val form = NewBotViewModel(FakeBots(), this).state.value.form
        assertEquals(Nadi2Brand.DEFAULT_BOT_COLOR, form.color)
        assertEquals(DEFAULT_LOOK, form.look)
        assertFalse(form.canSubmit, "a name is needed")
    }

    @Test
    fun createSendsTheChoicesAndHandsOverTheNewBot() = runTest {
        val bots = FakeBots()
        val vm = NewBotViewModel(bots, this)
        vm.state.value.form.name.setTextAndPlaceCursorAtEnd(" Meal planner ")
        vm.state.value.form.instructions.setTextAndPlaceCursorAtEnd(" Plan meals for the week ")
        vm.setColor("#F5A03C")
        vm.setLook(1)
        vm.setModel(ModelChange.To("openai", "gpt-6"))
        vm.setThinking("high")
        vm.create()
        assertTrue(vm.state.value.form.busy)
        advanceUntilIdle()
        assertEquals(
            NewBot("Meal planner", "#F5A03C", AvatarLooks[1].family, "Plan meals for the week", ModelChange.To("openai", "gpt-6"), "high"),
            bots.created.single(),
        )
        assertEquals("b9", vm.state.value.created?.id)
        vm.consumeCreated()
        assertNull(vm.state.value.created)
        assertEquals("", vm.state.value.form.name.text.toString(), "the next New bot starts empty")
    }

    @Test
    fun aRefusedCreateKeepsTheFormAndSaysWhy() = runTest {
        val bots = FakeBots().apply { writeError = REFUSED }
        val vm = NewBotViewModel(bots, this)
        vm.state.value.form.name.setTextAndPlaceCursorAtEnd("Meal planner")
        vm.create()
        advanceUntilIdle()
        assertNull(vm.state.value.created)
        assertEquals("Meal planner", vm.state.value.form.name.text.toString())
        assertEquals(REFUSED_TEXT, vm.state.value.form.error)
        assertTrue(vm.state.value.form.canSubmit, "it can be tried again")
    }

    @Test
    fun eachLookPreviewDrawsItsOwnBody() {
        assertEquals(listOf(0, 2, 1, 3), AvatarLooks.map { it.family })
        AvatarLooks.forEach { assertEquals(it.family, avatarFamily(avatarSeed(it.previewId))) }
    }
}

class ArchivedBotsViewModelTest {
    @Test
    fun listsTheArchivedBots() = runTest {
        val vm = ArchivedBotsViewModel({ FakeBots() }, scope = this)
        advanceUntilIdle()
        assertFalse(vm.state.value.loading)
        assertEquals(listOf("Travel planner", "Researcher"), vm.state.value.bots.map { it.name })
    }

    @Test
    fun restoreTakesTheBotOffTheListAndSaysSo() = runTest {
        val bots = FakeBots()
        val vm = ArchivedBotsViewModel({ bots }, scope = this)
        advanceUntilIdle()
        val travel = vm.state.value.bots.first()
        vm.restore(travel)
        assertTrue(travel.id in vm.state.value.restoring)
        vm.restore(travel)
        advanceUntilIdle()
        assertEquals(listOf("b7"), bots.restoredIds, "a second tap while it works sends nothing")
        assertEquals(listOf("Researcher"), vm.state.value.bots.map { it.name })
        assertEquals("Travel planner", vm.state.value.restored)
        assertEquals(1, vm.state.value.restoredCount)
        vm.dismissRestored()
        assertNull(vm.state.value.restored)
    }

    @Test
    fun aDeletedBotLeavesTheListAtOnce() = runTest {
        val bots = FakeBots()
        val vm = ArchivedBotsViewModel({ bots }, scope = this)
        advanceUntilIdle()
        bots.archivedList = Nadi2Result.Failure(Nadi2Error.Network("offline"))
        vm.onDeleted("b7")
        assertEquals(listOf("Researcher"), vm.state.value.bots.map { it.name })
        advanceUntilIdle()
        assertEquals(listOf("Researcher"), vm.state.value.bots.map { it.name })
    }

    @Test
    fun aFailedRestoreKeepsTheBotAndExplains() = runTest {
        val bots = FakeBots()
        val vm = ArchivedBotsViewModel({ bots }, scope = this)
        advanceUntilIdle()
        bots.writeError = REFUSED
        vm.restore(vm.state.value.bots.first())
        advanceUntilIdle()
        assertEquals(2, vm.state.value.bots.size)
        assertEquals(REFUSED_TEXT, vm.state.value.notice)
        assertTrue(vm.state.value.restoring.isEmpty())
    }

    @Test
    fun aFailedLoadCanBeTriedAgain() = runTest {
        val bots = FakeBots().apply { archivedList = Nadi2Result.Failure(Nadi2Error.Network("offline")) }
        val vm = ArchivedBotsViewModel({ bots }, scope = this)
        advanceUntilIdle()
        assertEquals(BotMessage.Known(Res.string.bot_error_network), vm.state.value.error)
        bots.archivedList = Nadi2Result.Success(emptyList())
        vm.load()
        advanceUntilIdle()
        assertNull(vm.state.value.error)
        assertTrue(vm.state.value.bots.isEmpty())
    }
}
