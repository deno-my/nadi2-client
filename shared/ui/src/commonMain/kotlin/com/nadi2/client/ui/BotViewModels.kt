package com.nadi2.client.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.bots.ArchivedBot
import com.nadi2.client.data.bots.BotChanges
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.BotSettings
import com.nadi2.client.data.bots.BotSwitch
import com.nadi2.client.data.bots.BotVoice
import com.nadi2.client.data.bots.InstructionVersion
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChange
import com.nadi2.client.data.bots.NewBot
import com.nadi2.client.data.bots.OwnersComputerTools
import com.nadi2.client.data.bots.SwitchChange
import com.nadi2.client.data.bots.ToolsChange
import com.nadi2.client.data.bots.isBotPhoto
import com.nadi2.client.data.memory.MemoryOwner
import com.nadi2.client.ui.components.avatarFamily
import com.nadi2.client.ui.components.avatarSeed
import com.nadi2.client.ui.components.lookColor
import com.nadi2.client.ui.components.lookWithColor
import com.nadi2.client.ui.memory.MemoryViewModel
import com.nadi2.client.ui.memory.SuggestedMemories
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_error_network
import com.nadi2.client.ui.resources.bot_look_cloud
import com.nadi2.client.ui.resources.bot_look_drop
import com.nadi2.client.ui.resources.bot_look_flower
import com.nadi2.client.ui.resources.bot_look_round
import com.nadi2.client.ui.resources.bot_photo_refused
import com.nadi2.client.ui.theme.Nadi2Brand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.StringResource

/** What the bot profile shows. */
@Immutable
data class BotProfileUiState(
    val loading: Boolean = true,
    val profile: BotProfile? = null,
    /** The profile could not be loaded; shown with Try again. */
    val error: BotMessage? = null,
    /** A change could not be saved; shown above the sections. */
    val notice: BotMessage? = null,
    val saving: Boolean = false,
    /** The edit form, while it is open. */
    val editing: BotForm? = null,
    /** "Archive Writer?" is asked. */
    val confirmingArchive: Boolean = false,
    /** The bot was archived: the app closes its profile and chat. */
    val archived: Boolean = false,
    /** Counts saved changes, so the app can reload the chat list after each. */
    val savedChanges: Int = 0,
)

/**
 * The fields of the New bot and Edit bot forms. The text fields are hoisted here so the view model
 * reads exactly what the person typed; the rest is chosen.
 */
@Stable
class BotForm private constructor(
    val name: TextFieldState,
    val instructions: TextFieldState,
    /** What other bots read about it; null for a new bot, which has none to change yet. */
    val description: TextFieldState?,
    val color: String,
    /** The look's index in [AvatarLooks]; null when editing, since a bot's body comes from its id. */
    val look: Int?,
    /** The photo, which replaces the colour and look: a new `data:` URL, or the bot's own. */
    val photo: String?,
    /** The bot's own model; null follows the account's default. */
    val model: ModelChange.To?,
    /** How hard [model] thinks; null leaves it to the model. */
    val thinking: String?,
    val busy: Boolean,
    val error: BotMessage?,
    /** The bot is in the logo avatar set, for its picture in the form. */
    val logoAvatar: Boolean,
    /** The colours on offer, fixed when the form opens: the palette, led by the bot's own colour if it is not in it. */
    val colors: List<String>,
    /** The instructions were changed elsewhere since the form opened; Reload brings them in. */
    val conflict: Boolean = false,
) {
    constructor(
        name: String = "",
        instructions: String = "",
        color: String,
        look: Int?,
        photo: String? = null,
        model: ModelChange.To? = null,
        thinking: String? = null,
        logoAvatar: Boolean = false,
        description: String? = null,
    ) : this(TextFieldState(name), TextFieldState(instructions), description?.let { TextFieldState(it) }, color, look, photo, model, thinking, busy = false, error = null, logoAvatar = logoAvatar, colors = colorsFor(lookColor(color)))

    val canSubmit: Boolean get() = !busy && name.text.isNotBlank()

    /** What the bot's avatar value becomes: the photo, or else the colour. */
    val avatarValue: String get() = photo ?: color

    /** The same text fields (and what is typed in them) with other choices. */
    fun copy(
        color: String = this.color,
        look: Int? = this.look,
        photo: String? = this.photo,
        model: ModelChange.To? = this.model,
        thinking: String? = this.thinking,
        busy: Boolean = this.busy,
        error: BotMessage? = this.error,
        conflict: Boolean = this.conflict,
    ): BotForm = BotForm(name, instructions, description, color, look, photo, model, thinking, busy, error, logoAvatar, colors, conflict)

    private companion object {
        fun colorsFor(own: String): List<String> = Nadi2Brand.botColorValues.let { palette ->
            if (palette.any { it.equals(own, ignoreCase = true) }) palette else listOf(own) + palette
        }
    }
}

/**
 * What the bot screens say about a failure: a known case worded by the app, or the server's own
 * message, shown as it came.
 */
@Immutable
sealed interface BotMessage {
    data class Known(val text: StringResource) : BotMessage

    data class Server(val text: String) : BotMessage
}

/** One of the body shapes the New bot form offers, and an id that draws it for the preview. */
@Immutable
data class AvatarLook(val label: StringResource, val family: Int) {
    /** An id whose seed picks [family], so the preview draws the shape the server will give the bot. */
    val previewId: String = (0..10_000).asSequence().map { "look-$it" }.first { avatarFamily(avatarSeed(it)) == family }
}

/** Cloud, round, drop and flower: the looks of the approved New bot mockup. */
val AvatarLooks: List<AvatarLook> = listOf(
    AvatarLook(Res.string.bot_look_cloud, 0),
    AvatarLook(Res.string.bot_look_round, 2),
    AvatarLook(Res.string.bot_look_drop, 1),
    AvatarLook(Res.string.bot_look_flower, 3),
)

/** The look the New bot form starts with. */
const val DEFAULT_LOOK: Int = 3

/**
 * What a failed save says. A photo the server refuses (400, such as one over its size limit) gets
 * the app's own words; anything else is a failed load's text.
 */
internal fun Nadi2Error.botWriteText(sentPhoto: Boolean = false): BotMessage = when {
    sentPhoto && this is Nadi2Error.Http && status == 400 -> BotMessage.Known(Res.string.bot_photo_refused)
    else -> botLoadText()
}

/** What a failed load says. */
internal fun Nadi2Error.botLoadText(): BotMessage = when (this) {
    is Nadi2Error.Network -> BotMessage.Known(Res.string.bot_error_network)
    else -> BotMessage.Server(message)
}

/**
 * The bot profile: loads the bot, saves changes (notifications, and the edit form's name, photo or
 * colour and instructions), and archives the bot. A switch moves at once and is put back if the
 * server refuses it. The bot's models are a [BotModelsViewModel]'s.
 */
class BotProfileViewModel(
    private val repository: BotRepository,
    val botId: String,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(BotProfileUiState())

    val state: StateFlow<BotProfileUiState> = mutableState.asStateFlow()

    /** What the bot remembers, and what it keeps for this person alone. */
    val memory: MemoryViewModel? = repository.memory()?.let { MemoryViewModel(it, MemoryOwner.BOT, botId, scope) }
    val ownMemory: MemoryViewModel? = repository.memory()?.let { MemoryViewModel(it, MemoryOwner.MEMBER, botId, scope) }

    /** What it suggests to remember for everyone, from the chats of a shared Space. */
    val suggestions: SuggestedMemories? = repository.memorySuggestions()?.let { SuggestedMemories(it, botId, scope, onKept = { memory?.load() }) }

    init {
        load()
    }

    fun load() {
        mutableState.update { it.copy(loading = true, error = null) }
        scope.launch {
            when (val result = repository.profile(botId)) {
                is Nadi2Result.Success -> {
                    toolsSaved = result.value.settings.disabledBuiltinTools.orEmpty()
                    mutableState.update { it.copy(loading = false, profile = result.value) }
                }
                is Nadi2Result.Failure -> mutableState.update {
                    it.copy(loading = false, error = result.error.botLoadText())
                }
            }
        }
    }

    fun setNotifications(on: Boolean) {
        val before = state.value.profile ?: return
        if (before.notifyOnFinish == on) return
        save(BotChanges(notifyOnFinish = on), optimistic = before.copy(notifyOnFinish = on))
    }

    /** Turns a switch at once; one that is not saved goes back, and leaves what else changed meanwhile. */
    fun setSwitch(switch: BotSwitch, on: Boolean, onSaved: () -> Unit = {}) = settle(
        { it.with(switch, on) }, onSaved = onSaved, saved = { settings, answer -> settings.with(switch, answer.isOn(switch) ?: on) }, back = { it.with(switch, !on) },
    ) { repository.setSwitch(botId, SwitchChange(switch, on)) }

    /** Gives each member a chat of their own with the bot, or one that all share. */
    /** Speaks in the voice [id], or in the account's with null. */
    fun setVoice(id: String?) {
        val before = state.value.profile?.settings?.voiceId
        settle({ it.copy(voiceId = id) }, saved = { settings, answer -> settings.copy(voiceId = answer.voiceId) }, back = { it.copy(voiceId = before) }) {
            repository.update(botId, BotChanges(voice = BotVoice(id)))
        }
    }

    fun setPrivateChats(on: Boolean) = settle(
        { it.withPrivateChats(on) }, saved = { settings, answer -> settings.withPrivateChats(answer.privateChats) }, back = { it.withPrivateChats(!on) },
    ) { repository.update(botId, BotChanges(privateChats = on)) }

    /** Turns a tool on or off. What the list held when it was last read goes with it, so a change made elsewhere is not lost. */
    fun setTool(name: String, on: Boolean) = setTools(listOf(name), on)

    /** The tools for the person's own computers go on and off together. */
    fun setOwnersComputer(on: Boolean) = setTools(OwnersComputerTools, on)

    private fun setTools(names: List<String>, on: Boolean) {
        fun List<String>.changed(on: Boolean) = if (on) this - names.toSet() else this + (names - toSet())
        settle(
            { it.copy(disabledBuiltinTools = it.disabledBuiltinTools.orEmpty().changed(on)) },
            saved = { settings, answer -> settings.copy(disabledBuiltinTools = settings.disabledBuiltinTools).also { toolsSaved = answer.disabledBuiltinTools ?: toolsSaved } },
            back = { it.copy(disabledBuiltinTools = it.disabledBuiltinTools.orEmpty().changed(!on)) },
        ) {
            suspend fun save() = repository.update(botId, BotChanges(tools = ToolsChange(toolsSaved.changed(on), expected = toolsSaved)))
            val first = save()
            val now = if ((first as? Nadi2Result.Failure)?.error?.isConflict == true) repository.profile(botId).getOrNull() else null
            // Changed elsewhere meanwhile: this change goes on top of what the list holds now.
            if (now == null) first else {
                toolsSaved = now.settings.disabledBuiltinTools.orEmpty()
                save().also { if (it is Nadi2Result.Success) settings { shown -> shown.copy(disabledBuiltinTools = toolsSaved.changed(on)) } }
            }
        }
    }

    /** What the server last said is off. */
    private var toolsSaved: List<String> = emptyList()

    /** The saves of the switches, one after another, so an answer never tells of the one before. */
    private val switching = Mutex()

    private fun settle(change: (BotSettings) -> BotSettings, saved: (BotSettings, BotSettings) -> BotSettings, back: (BotSettings) -> BotSettings, onSaved: () -> Unit = {}, save: suspend () -> Nadi2Result<BotProfile>) {
        settings(change)
        mutableState.update { it.copy(notice = null) }
        scope.launch {
            switching.withLock {
                when (val result = save()) {
                    is Nadi2Result.Success -> {
                        settings { saved(it, result.value.settings) }
                        mutableState.update { it.copy(savedChanges = it.savedChanges + 1) }
                        onSaved()
                    }
                    is Nadi2Result.Failure -> {
                        settings(back)
                        mutableState.update { it.copy(notice = result.error.botWriteText()) }
                    }
                }
            }
        }
    }

    private fun settings(change: (BotSettings) -> BotSettings) = mutableState.update { state -> state.copy(profile = state.profile?.let { it.copy(settings = change(it.settings)) }) }

    fun startEdit() {
        val profile = state.value.profile ?: return
        mutableState.update {
            it.copy(
                editing = BotForm(
                    name = profile.name,
                    instructions = profile.instructions,
                    color = profile.color?.takeUnless(::isBotPhoto) ?: Nadi2Brand.DEFAULT_BOT_COLOR,
                    look = null,
                    photo = profile.photo,
                    logoAvatar = profile.logoAvatar,
                    description = profile.description,
                ),
            )
        }
    }

    /** Another colour for the same body: a chosen shape stays. */
    fun setEditColor(color: String) = editForm { it.copy(color = lookWithColor(it.color, color)) }

    /** A new photo (`data:` URL), or null to go back to the colour. */
    fun setEditPhoto(photo: String?) = editForm { it.copy(photo = photo, error = null) }

    /** A problem with a picked photo, shown in the form. */
    fun showEditProblem(problem: BotMessage) = editForm { it.copy(error = problem) }

    fun cancelEdit() = mutableState.update { it.copy(editing = null) }

    /** Saves the edit form; it stays open with the problem shown if the server refuses. */
    fun saveEdit() {
        val form = state.value.editing ?: return
        val profile = state.value.profile ?: return
        if (!form.canSubmit) return
        val name = form.name.text.toString().trim()
        val instructions = form.instructions.text.toString().trim()
        val changes = BotChanges(
            name = name.takeIf { it != profile.name },
            description = form.description?.text?.toString()?.trim()?.takeIf { it != profile.description },
            instructions = instructions.takeIf { it != profile.instructions },
            expectedInstructions = profile.instructions.takeIf { instructions != profile.instructions },
            color = form.avatarValue.takeIf { it != profile.color },
        )
        if (changes.isEmpty) {
            cancelEdit()
            return
        }
        mutableState.update { it.copy(editing = form.copy(busy = true, error = null)) }
        scope.launch {
            when (val result = repository.update(botId, changes)) {
                is Nadi2Result.Success -> mutableState.update {
                    it.copy(profile = result.value, editing = null, notice = null, savedChanges = it.savedChanges + 1)
                }
                is Nadi2Result.Failure -> {
                    val sentPhoto = changes.color?.let(::isBotPhoto) == true
                    val conflict = changes.instructions != null && result.error.isConflict
                    editForm { it.copy(busy = false, error = result.error.botWriteText(sentPhoto), conflict = conflict || it.conflict) }
                }
            }
        }
    }

    /** Puts earlier instructions back at once, in the open form too; what else is typed there stays. */
    fun restoreInstructions(version: InstructionVersion) {
        val current = state.value.profile?.instructions ?: return
        takeInstructions { repository.restoreInstructions(botId, version.id, expected = current) }
    }

    /** Takes in instructions changed elsewhere, in place of what was typed over the old ones. */
    fun reloadInstructions() = takeInstructions { repository.profile(botId) }

    private fun takeInstructions(ask: suspend () -> Nadi2Result<BotProfile>) {
        val form = state.value.editing ?: return
        if (form.busy) return
        editForm { it.copy(busy = true, error = null) }
        scope.launch {
            when (val result = ask()) {
                is Nadi2Result.Success -> {
                    form.instructions.setTextAndPlaceCursorAtEnd(result.value.instructions)
                    mutableState.update { it.copy(profile = result.value, savedChanges = it.savedChanges + 1) }
                    editForm { it.copy(busy = false, conflict = false) }
                }
                is Nadi2Result.Failure -> editForm { it.copy(busy = false, error = result.error.botWriteText(), conflict = it.conflict || result.error.isConflict) }
            }
        }
    }

    fun askArchive() = mutableState.update { it.copy(confirmingArchive = true) }

    fun cancelArchive() = mutableState.update { it.copy(confirmingArchive = false) }

    /** Archives the bot; on success the app closes the profile and the chat. */
    fun archive() {
        mutableState.update { it.copy(confirmingArchive = false, editing = it.editing?.copy(busy = true, error = null)) }
        scope.launch {
            when (val result = repository.archive(botId)) {
                is Nadi2Result.Success -> mutableState.update { it.copy(archived = true, editing = null) }
                is Nadi2Result.Failure -> mutableState.update { state ->
                    val text = result.error.botWriteText()
                    if (state.editing != null) state.copy(editing = state.editing.copy(busy = false, error = text)) else state.copy(notice = text)
                }
            }
        }
    }

    fun dismissNotice() = mutableState.update { it.copy(notice = null) }

    private fun editForm(change: (BotForm) -> BotForm) = mutableState.update { state -> state.copy(editing = state.editing?.let(change)) }

    private fun save(changes: BotChanges, optimistic: BotProfile) {
        val before = state.value.profile ?: return
        mutableState.update { it.copy(profile = optimistic, saving = true, notice = null) }
        scope.launch {
            when (val result = repository.update(botId, changes)) {
                is Nadi2Result.Success -> mutableState.update {
                    it.copy(profile = result.value, saving = false, savedChanges = it.savedChanges + 1)
                }
                is Nadi2Result.Failure -> mutableState.update {
                    // Put back only what this change touched, in case another change landed meanwhile.
                    it.copy(profile = before, saving = false, notice = result.error.botWriteText())
                }
            }
        }
    }
}

/** What the New bot form shows. */
@Immutable
data class NewBotUiState(
    val form: BotForm = BotForm(color = Nadi2Brand.DEFAULT_BOT_COLOR, look = DEFAULT_LOOK),
    /** The models for the Models list, loaded when the form opens. */
    val catalog: ModelCatalog = ModelCatalog.EMPTY,
    /** The bot the server created; the app opens its chat, then calls [NewBotViewModel.consumeCreated]. */
    val created: BotProfile? = null,
)

/**
 * The New bot form: photo or colour and look, name, instructions and model; Create asks the
 * server for the bot.
 */
class NewBotViewModel(
    private val repository: BotRepository,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(NewBotUiState())

    val state: StateFlow<NewBotUiState> = mutableState.asStateFlow()

    /** Reads the models and the connected providers again, as when the form opens or the app is back in front. */
    fun loadModels() {
        scope.launch {
            (repository.models() as? Nadi2Result.Success)?.let { result -> mutableState.update { it.copy(catalog = result.value) } }
        }
    }

    fun setColor(color: String) = form { it.copy(color = color) }

    fun setLook(look: Int) = form { it.copy(look = look) }

    /** A new photo (`data:` URL), or null to go back to the colour and look. */
    fun setPhoto(photo: String?) = form { it.copy(photo = photo, error = null) }

    fun setModel(model: ModelChange.To?) = form { if (it.model == model) it else it.copy(model = model, thinking = null) }

    fun setThinking(level: String?) = form { it.copy(thinking = level) }

    fun showProblem(problem: BotMessage) = form { it.copy(error = problem) }

    fun create() {
        val form = state.value.form
        if (!form.canSubmit) return
        val bot = NewBot(
            name = form.name.text.toString().trim(),
            color = form.avatarValue,
            // A photo replaces the body, so the look is not sent with one.
            avatarFamily = form.look?.takeIf { form.photo == null }?.let { AvatarLooks[it].family },
            instructions = form.instructions.text.toString().trim(),
            model = form.model,
            thinkingLevel = form.thinking.takeIf { form.model != null },
        )
        mutableState.update { it.copy(form = form.copy(busy = true, error = null)) }
        scope.launch {
            when (val result = repository.create(bot)) {
                is Nadi2Result.Success -> mutableState.update { it.copy(form = it.form.copy(busy = false), created = result.value) }
                is Nadi2Result.Failure -> form { it.copy(busy = false, error = result.error.botWriteText(sentPhoto = form.photo != null)) }
            }
        }
    }

    /** Starts a fresh form after the created bot was opened; the models stay loaded. */
    fun consumeCreated() = mutableState.update { NewBotUiState(catalog = it.catalog) }

    private fun form(change: (BotForm) -> BotForm) = mutableState.update { it.copy(form = change(it.form)) }
}

/** What the archived list shows. */
@Immutable
data class ArchivedBotsUiState(
    val loading: Boolean = true,
    val bots: List<ArchivedBot> = emptyList(),
    /** The list could not be loaded; shown with Try again. */
    val error: BotMessage? = null,
    /** A restore failed; shown above the list. */
    val notice: BotMessage? = null,
    /** Bots being restored, whose Restore button waits. */
    val restoring: Set<String> = emptySet(),
    /** The name of the bot just restored, for the "restored" toast. */
    val restored: String? = null,
    /** Counts restores, so the app can reload the chat list after each. */
    val restoredCount: Int = 0,
)

/** The archived bots of every space, each with Restore. */
class ArchivedBotsViewModel(
    /** The bots of the space with that id, or of the one the session opened for null. */
    private val botsIn: (String?) -> BotRepository,
    /** The spaces to look in. */
    private val spaces: () -> List<String?> = { listOf(null) },
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(ArchivedBotsUiState())
    private var loading: Job? = null

    val state: StateFlow<ArchivedBotsUiState> = mutableState.asStateFlow()

    init {
        load()
    }

    fun load() {
        loading?.cancel()
        mutableState.update { it.copy(loading = true, error = null) }
        loading = scope.launch {
            val results = spaces().map { space -> async { botsIn(space).archived() } }.awaitAll()
            // One space that cannot be read does not hide the others.
            val bots = results.filterIsInstance<Nadi2Result.Success<List<ArchivedBot>>>().flatMap { it.value }.distinctBy { it.id }.sortedByDescending { it.updatedAt }
            val failure = results.firstNotNullOfOrNull { it as? Nadi2Result.Failure }
            mutableState.update {
                if (failure != null && bots.isEmpty()) it.copy(loading = false, error = failure.error.botLoadText()) else it.copy(loading = false, bots = bots)
            }
        }
    }

    fun restore(bot: ArchivedBot) {
        if (bot.id in state.value.restoring) return
        mutableState.update { it.copy(restoring = it.restoring + bot.id, notice = null) }
        scope.launch {
            when (val result = botsIn(bot.spaceId).restore(bot.id)) {
                is Nadi2Result.Success -> mutableState.update {
                    it.copy(
                        bots = it.bots.filterNot { b -> b.id == bot.id },
                        restoring = it.restoring - bot.id,
                        restored = bot.name,
                        restoredCount = it.restoredCount + 1,
                    )
                }
                is Nadi2Result.Failure -> mutableState.update {
                    it.copy(restoring = it.restoring - bot.id, notice = result.error.botWriteText())
                }
            }
        }
    }

    /** Takes a bot that was deleted off the list. */
    fun onDeleted(botId: String) {
        mutableState.update { it.copy(bots = it.bots.filterNot { b -> b.id == botId }) }
        load()
    }

    fun dismissRestored() = mutableState.update { it.copy(restored = null) }
}

private val Nadi2Error.isConflict: Boolean get() = (this as? Nadi2Error.Http)?.status == 409
