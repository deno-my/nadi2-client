package com.nadi2.client.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BotChanges
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChange
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.bots.NewBot
import com.nadi2.client.ui.components.avatarFamily
import com.nadi2.client.ui.components.avatarSeed
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_error_network
import com.nadi2.client.ui.resources.bot_error_no_route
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

/** Answers from memory; [writeError] makes every create and update fail. */
private class FakeBots : BotRepository {
    var profile: Nadi2Result<BotProfile> = Nadi2Result.Success(WRITER)
    var writeError: Nadi2Error? = null
    val updates = mutableListOf<BotChanges>()
    val created = mutableListOf<NewBot>()

    override suspend fun profile(botId: String) = profile

    override suspend fun models(): Nadi2Result<ModelCatalog> = Nadi2Result.Success(CATALOG)

    override suspend fun create(bot: NewBot): Nadi2Result<BotProfile> {
        created += bot
        writeError?.let { return Nadi2Result.Failure(it) }
        return Nadi2Result.Success(WRITER.copy(id = "b9", name = bot.name, description = bot.description, color = bot.color, instructions = ""))
    }

    override suspend fun update(botId: String, changes: BotChanges): Nadi2Result<BotProfile> {
        updates += changes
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
        )
        profile = Nadi2Result.Success(next)
        return Nadi2Result.Success(next)
    }
}

private val MISSING_ROUTE = Nadi2Error.Http(404, "Not found", code = "NOT_FOUND")

private val NO_ROUTE_TEXT = BotMessage.Known(Res.string.bot_error_no_route)

class BotProfileViewModelTest {
    private fun TestScope.loaded(bots: FakeBots = FakeBots()): BotProfileViewModel =
        BotProfileViewModel(bots, "b1", this).also { advanceUntilIdle() }

    @Test
    fun loadsTheBotAndNamesTheDefaultModel() = runTest {
        val state = loaded().state.value
        assertFalse(state.loading)
        assertEquals("Writer", state.profile?.name)
        assertEquals("Claude Sonnet 5.5", state.modelLabel)
        assertTrue(state.modelIsDefault)
    }

    @Test
    fun aDefaultTheServerDoesNotNameIsLeftToTheScreen() = runTest {
        val state = loaded().state.value.copy(catalog = ModelCatalog.EMPTY)
        assertNull(state.modelLabel)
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
        val bots = FakeBots().apply { writeError = MISSING_ROUTE }
        val vm = loaded(bots)
        vm.setNotifications(false)
        advanceUntilIdle()
        assertTrue(vm.state.value.profile!!.notifyOnFinish)
        assertEquals(NO_ROUTE_TEXT, vm.state.value.notice)
        assertEquals(0, vm.state.value.savedChanges)
    }

    @Test
    fun choosingAModelClosesTheListAndSaves() = runTest {
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.openModels()
        assertTrue(vm.state.value.choosingModel)
        vm.chooseModel(ModelChange.To("openai", "gpt-6"))
        assertFalse(vm.state.value.choosingModel)
        advanceUntilIdle()
        assertEquals("GPT-6", vm.state.value.modelLabel)
        assertFalse(vm.state.value.modelIsDefault)
        // Choosing the default again when it is already the default sends nothing.
        vm.chooseModel(ModelChange.Default)
        advanceUntilIdle()
        vm.chooseModel(ModelChange.Default)
        advanceUntilIdle()
        assertEquals(2, bots.updates.size)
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
        form.instructions!!.setTextAndPlaceCursorAtEnd("Keep it short.")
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
        val bots = FakeBots()
        val vm = loaded(bots)
        vm.startEdit()
        val own = vm.state.value.profile!!.color!!
        assertFalse(Nadi2Brand.botColorValues.any { it.equals(own, ignoreCase = true) }, "the fixture's colour is not in the palette")
        assertEquals(own, vm.state.value.editing!!.colors.first())
        vm.setEditColor(Nadi2Brand.botColorValues[1])
        assertEquals(own, vm.state.value.editing!!.colors.first(), "the bot's own colour can still be picked again")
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
        val bots = FakeBots().apply { writeError = MISSING_ROUTE }
        val vm = loaded(bots)
        vm.startEdit()
        vm.state.value.editing!!.description.setTextAndPlaceCursorAtEnd("Emails only")
        vm.saveEdit()
        advanceUntilIdle()
        val form = assertNotNull(vm.state.value.editing)
        assertFalse(form.busy)
        assertEquals("Emails only", form.description.text.toString())
        assertEquals(NO_ROUTE_TEXT, form.error)
        assertEquals("Drafts emails", vm.state.value.profile?.description)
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
        assertEquals(Nadi2Brand.botColorValues.first(), form.color)
        assertEquals(DEFAULT_LOOK, form.look)
        assertFalse(form.canSubmit, "a name is needed")
    }

    @Test
    fun createSendsTheChoicesAndHandsOverTheNewBot() = runTest {
        val bots = FakeBots()
        val vm = NewBotViewModel(bots, this)
        vm.state.value.form.name.setTextAndPlaceCursorAtEnd(" Meal planner ")
        vm.state.value.form.description.setTextAndPlaceCursorAtEnd("Plans meals for the week")
        vm.setColor("#F5A03C")
        vm.setLook(1)
        vm.create()
        assertTrue(vm.state.value.form.busy)
        advanceUntilIdle()
        assertEquals(NewBot("Meal planner", "Plans meals for the week", "#F5A03C", avatarFamily = AvatarLooks[1].family), bots.created.single())
        assertEquals("b9", vm.state.value.created?.id)
        vm.consumeCreated()
        assertNull(vm.state.value.created)
        assertEquals("", vm.state.value.form.name.text.toString(), "the next New bot starts empty")
    }

    @Test
    fun aRefusedCreateKeepsTheFormAndSaysWhy() = runTest {
        val bots = FakeBots().apply { writeError = MISSING_ROUTE }
        val vm = NewBotViewModel(bots, this)
        vm.state.value.form.name.setTextAndPlaceCursorAtEnd("Meal planner")
        vm.create()
        advanceUntilIdle()
        assertNull(vm.state.value.created)
        assertEquals("Meal planner", vm.state.value.form.name.text.toString())
        assertEquals(NO_ROUTE_TEXT, vm.state.value.form.error)
        assertTrue(vm.state.value.form.canSubmit, "it can be tried again")
    }

    @Test
    fun eachLookPreviewDrawsItsOwnBody() {
        assertEquals(listOf(0, 2, 1, 3), AvatarLooks.map { it.family })
        AvatarLooks.forEach { assertEquals(it.family, avatarFamily(avatarSeed(it.previewId))) }
    }
}
