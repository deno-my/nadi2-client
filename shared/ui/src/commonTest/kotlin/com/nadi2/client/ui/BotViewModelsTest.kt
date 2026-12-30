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
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_error_network
import com.nadi2.client.ui.resources.bot_photo_refused
import com.nadi2.client.ui.bots.BotShape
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
        if (changes.instructions != null && changes.expectedInstructions != current.instructions) return Nadi2Result.Failure(Nadi2Error.Http(409, "Instructions changed"))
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
    fun theDescriptionIsSavedFromTheInstructionsPageOnlyWhenItChanged() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startInstructions()
        val form = assertNotNull(vm.state.value.instructing)
        assertEquals(WRITER.description, form.description.text.toString())
        form.description.setTextAndPlaceCursorAtEnd("Writes the bakery's posts ")
        vm.saveInstructions()
        advanceUntilIdle()
        assertEquals(BotChanges(description = "Writes the bakery's posts"), bots.updates.single())
        assertEquals("Writes the bakery's posts", vm.state.value.profile?.description)
        vm.startInstructions()
        vm.state.value.instructing!!.instructions.setTextAndPlaceCursorAtEnd("Emails only")
        vm.saveInstructions()
        advanceUntilIdle()
        assertNull(bots.updates.last().description)
    }

    @Test
    fun earlierInstructionsGoIntoTheOpenPage() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startInstructions()
        val form = assertNotNull(vm.state.value.instructing)
        form.description.setTextAndPlaceCursorAtEnd("Writes posts")
        vm.restoreInstructions(InstructionVersion("v1", "", "Manual edit", ""))
        advanceUntilIdle()
        assertEquals("From v1", form.instructions.text.toString())
        assertEquals("Writes posts", form.description.text.toString())
        assertEquals("From v1", vm.state.value.profile?.instructions)
        vm.saveInstructions()
        advanceUntilIdle()
        // They are the bot's already, so only the description is left to save.
        assertEquals(BotChanges(description = "Writes posts"), bots.updates.single())
    }

    @Test
    fun instructionsChangedElsewhereAreBroughtInWithReload() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startInstructions()
        bots.profile = Nadi2Result.Success(WRITER.copy(instructions = "Changed on the web"))
        vm.restoreInstructions(InstructionVersion("v1", "", "Manual edit", ""))
        advanceUntilIdle()
        val form = assertNotNull(vm.state.value.instructing)
        assertTrue(form.conflict)
        assertFalse(form.busy)
        assertEquals("Write in a warm voice.", form.instructions.text.toString())
        vm.reloadInstructions()
        advanceUntilIdle()
        assertFalse(form.conflict)
        assertNull(form.error)
        assertEquals("Changed on the web", form.instructions.text.toString())
        assertFalse(form.changed, "there is nothing to save")
    }

    /** The server refuses a save over instructions that are not the ones it was typed over, and what was typed stays until Reload. */
    @Test
    fun aSaveOverInstructionsChangedElsewhereIsRefusedAndKeepsWhatWasTyped() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startInstructions()
        val form = assertNotNull(vm.state.value.instructing)
        form.instructions.setTextAndPlaceCursorAtEnd("Emails only")
        bots.profile = Nadi2Result.Success(WRITER.copy(instructions = "Changed on the web"))
        vm.saveInstructions()
        advanceUntilIdle()
        assertTrue(form.conflict)
        assertEquals("Emails only", form.instructions.text.toString())
        vm.reloadInstructions()
        advanceUntilIdle()
        assertEquals("Changed on the web", form.instructions.text.toString())
        form.instructions.setTextAndPlaceCursorAtEnd("Changed again")
        vm.saveInstructions()
        advanceUntilIdle()
        assertEquals("Changed on the web", bots.updates.last().expectedInstructions)
        assertEquals("Changed again", vm.state.value.profile?.instructions)
        assertNull(vm.state.value.instructing)
    }

    @Test
    fun thereIsNothingToSaveUntilSomethingChanged() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startInstructions()
        val form = assertNotNull(vm.state.value.instructing)
        assertFalse(form.changed)
        form.instructions.setTextAndPlaceCursorAtEnd("${WRITER.instructions} \n")
        assertFalse(form.changed, "spaces at the end are not kept, so they are no change")
        vm.saveInstructions()
        advanceUntilIdle()
        assertTrue(bots.updates.isEmpty())
        form.instructions.setTextAndPlaceCursorAtEnd("")
        assertTrue(form.changed, "no instructions are a change too")
        vm.saveInstructions()
        assertTrue(form.busy)
        advanceUntilIdle()
        assertEquals(BotChanges(instructions = "", expectedInstructions = WRITER.instructions), bots.updates.single())
    }

    /** The page went away without a question, and the view model with it, as when the session is renewed. */
    @Test
    fun whatWasTypedAndNotSavedIsThereAgainForThatBotAlone() = runTest {
        val unsaved = UnsavedInstructions()
        val bots = FakeBots()
        fun open(botId: String) = BotProfileViewModel(bots, botId, this, unsaved).also {
            advanceUntilIdle()
            it.startInstructions()
        }
        open("b1").state.value.instructing!!.instructions.setTextAndPlaceCursorAtEnd("Emails only")
        assertEquals(WRITER.instructions, open("b2").state.value.instructing!!.instructions.text.toString())
        // Meanwhile both texts changed elsewhere: the one that was not touched here is taken in.
        bots.profile = Nadi2Result.Success(WRITER.copy(instructions = "Changed on the web", description = "New on the web"))
        val again = open("b1")
        val form = again.state.value.instructing!!
        assertEquals("Emails only", form.instructions.text.toString())
        assertEquals("New on the web", form.description.text.toString())
        // It was typed over the old ones, so the server has to refuse it.
        again.saveInstructions()
        advanceUntilIdle()
        assertEquals(BotChanges(instructions = "Emails only", expectedInstructions = WRITER.instructions), bots.updates.single())
        assertTrue(form.conflict)
        again.closeInstructions()
        assertEquals("Changed on the web", open("b1").state.value.instructing!!.instructions.text.toString(), "it was given up")
    }

    @Test
    fun aSaveThatEndsAfterThePageClosedLeavesNothingBehind() = runTest {
        val unsaved = UnsavedInstructions()
        val bots = FakeBots()
        val vm = BotProfileViewModel(bots, "b1", this, unsaved).also { advanceUntilIdle() }
        vm.startInstructions()
        vm.state.value.instructing!!.instructions.setTextAndPlaceCursorAtEnd("Emails only")
        vm.saveInstructions()
        vm.startInstructions()
        assertTrue(vm.state.value.instructing!!.busy, "it is still on its way")
        advanceUntilIdle()
        assertNull(vm.state.value.instructing)
        vm.startInstructions()
        val form = vm.state.value.instructing!!
        assertEquals("Emails only", form.instructions.text.toString())
        assertFalse(form.changed)
        assertFalse(form.busy)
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
    fun editSendsOnlyWhatChanged() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startEdit()
        val form = assertNotNull(vm.state.value.editing)
        assertEquals("Writer", form.name.text.toString())
        form.name.setTextAndPlaceCursorAtEnd("Scribe")
        vm.setEditColor("#3EC5A8")
        assertEquals("Scribe", vm.state.value.editing!!.name.text.toString(), "a colour change keeps what was typed")
        vm.saveEdit()
        assertTrue(vm.state.value.editing!!.busy)
        advanceUntilIdle()
        assertEquals(BotChanges(name = "Scribe", color = "#3EC5A8"), bots.updates.single())
        assertNull(vm.state.value.editing)
        assertEquals("Scribe", vm.state.value.profile?.name)
        assertEquals(1, vm.state.value.savedChanges)
    }

    @Test
    fun instructionsAreSavedWithTheOnesTheyWereTypedOver() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startInstructions()
        val form = assertNotNull(vm.state.value.instructing)
        form.instructions.setTextAndPlaceCursorAtEnd("Keep it short.")
        vm.saveInstructions()
        assertTrue(form.busy)
        advanceUntilIdle()
        assertEquals(BotChanges(instructions = "Keep it short.", expectedInstructions = "Write in a warm voice."), bots.updates.single())
        assertNull(vm.state.value.instructing, "saved, the page closes")
        assertEquals("Keep it short.", vm.state.value.profile?.instructions)
        assertEquals(1, vm.state.value.savedChanges)
    }

    /** The bot was given other instructions, another description and another model on the web while Edit bot was open here. */
    @Test
    fun savingTheLookLeavesTheInstructionsDescriptionAndModelAlone() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startEdit()
        val elsewhere = WRITER.copy(instructions = "Changed on the web", description = "Also new", modelProvider = "openai", modelId = "gpt-6", thinkingLevel = "high")
        bots.profile = Nadi2Result.Success(elsewhere)
        vm.state.value.editing!!.name.setTextAndPlaceCursorAtEnd("Scribe")
        vm.setEditShape(BotShape.CAT)
        vm.saveEdit()
        advanceUntilIdle()
        val color = "${WRITER.color}::shape_810"
        assertEquals(BotChanges(name = "Scribe", color = color), bots.updates.single())
        assertEquals(elsewhere.copy(name = "Scribe", color = color), vm.state.value.profile)
    }

    @Test
    fun anotherColourKeepsTheShapeNumberTheBotHas() = runTest {
        for (number in listOf("3", "11", "810")) {
            val bots = FakeBots().apply { profile = Nadi2Result.Success(WRITER.copy(color = "#123456::shape_$number")) }
            val vm = loaded(bots)
            vm.startEdit()
            vm.setEditColor("#3EC5A8")
            vm.saveEdit()
            advanceUntilIdle()
            assertEquals(BotChanges(color = "#3EC5A8::shape_$number"), bots.updates.single())
        }
    }

    @Test
    fun anotherShapeKeepsTheColourTheBotHas() = runTest {
        val bots = FakeBots().apply { profile = Nadi2Result.Success(WRITER.copy(color = "#123456")) }
        val vm = loaded(bots)
        vm.startEdit()
        vm.setEditShape(BotShape.GHOST)
        vm.saveEdit()
        advanceUntilIdle()
        assertEquals(BotChanges(color = "#123456::shape_811"), bots.updates.single())
    }

    @Test
    fun theShapeItHasAlreadyIsNoChange() = runTest {
        val bots = FakeBots().apply { profile = Nadi2Result.Success(WRITER.copy(color = "#123456::shape_11")) }
        val vm = loaded(bots)
        vm.startEdit()
        vm.setEditShape(BotShape.PILL)
        vm.saveEdit()
        advanceUntilIdle()
        assertTrue(bots.updates.isEmpty())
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
        vm.state.value.editing!!.name.setTextAndPlaceCursorAtEnd("Scribe")
        vm.saveEdit()
        advanceUntilIdle()
        val form = assertNotNull(vm.state.value.editing)
        assertFalse(form.busy)
        assertEquals("Scribe", form.name.text.toString())
        assertEquals(REFUSED_TEXT, form.error)
        assertEquals("Writer", vm.state.value.profile?.name)
    }

    @Test
    fun refusedInstructionsStayOpenWithTheReason() = runTest {
        val bots = FakeBots().apply { writeError = REFUSED }
        val vm = loaded(bots)
        vm.startInstructions()
        vm.state.value.instructing!!.instructions.setTextAndPlaceCursorAtEnd("Emails only")
        vm.saveInstructions()
        advanceUntilIdle()
        val form = assertNotNull(vm.state.value.instructing)
        assertFalse(form.busy)
        assertFalse(form.conflict)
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
    fun startsWithTheMockupsLook() = runTest {
        val form = NewBotViewModel(FakeBots(), this).state.value.form
        assertEquals("#8457FF::shape_815", form.color)
        assertFalse(form.canSubmit, "a name is needed")
    }

    /** It sends no model and no instructions, so the bot follows the account's default model. */
    @Test
    fun createSendsTheLookAloneAndHandsOverTheNewBot() = runTest {
        val bots = FakeBots()
        val vm = NewBotViewModel(bots, this)
        vm.state.value.form.name.setTextAndPlaceCursorAtEnd(" Meal planner ")
        vm.setColor("#F5A03C")
        vm.setShape(BotShape.CIRCLE)
        vm.create()
        assertTrue(vm.state.value.form.busy)
        advanceUntilIdle()
        assertEquals(NewBot("Meal planner", "#F5A03C::shape_5", instructions = "", model = null, thinkingLevel = null), bots.created.single())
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
