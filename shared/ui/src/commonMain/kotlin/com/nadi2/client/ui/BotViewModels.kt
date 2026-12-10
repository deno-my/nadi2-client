package com.nadi2.client.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BotChanges
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChange
import com.nadi2.client.data.bots.NewBot
import com.nadi2.client.data.bots.isMissingRoute
import com.nadi2.client.ui.components.avatarFamily
import com.nadi2.client.ui.components.avatarSeed
import com.nadi2.client.ui.theme.Nadi2Brand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_error_network
import com.nadi2.client.ui.resources.bot_error_no_route
import com.nadi2.client.ui.resources.bot_look_cloud
import com.nadi2.client.ui.resources.bot_look_drop
import com.nadi2.client.ui.resources.bot_look_flower
import com.nadi2.client.ui.resources.bot_look_round

/** What the bot profile shows. */
@Immutable
data class BotProfileUiState(
    val loading: Boolean = true,
    val profile: BotProfile? = null,
    val catalog: ModelCatalog = ModelCatalog.EMPTY,
    /** The profile could not be loaded; shown with Try again. */
    val error: BotMessage? = null,
    /** A change could not be saved; shown above the sections. */
    val notice: BotMessage? = null,
    val saving: Boolean = false,
    /** The model list is open. */
    val choosingModel: Boolean = false,
    /** The edit form, while it is open. */
    val editing: BotForm? = null,
    /** Counts saved changes, so the app can reload the chat list after each. */
    val savedChanges: Int = 0,
) {
    /**
     * The name of the model the bot runs on: its own, or the account's default. Null when the bot
     * follows a default the server has not named; the screen then says Account default.
     */
    val modelLabel: String?
        get() {
            val profile = profile ?: return ""
            if (profile.followsDefaultModel) return catalog.default?.label
            return catalog.find(profile.modelProvider, profile.modelId)?.label ?: profile.modelId.orEmpty()
        }

    val modelIsDefault: Boolean get() = profile?.followsDefaultModel == true
}

/**
 * The fields of the New bot and Edit bot forms. The text fields are hoisted here so the view model
 * reads exactly what the person typed; colour and look are chosen from fixed lists.
 */
@Stable
class BotForm private constructor(
    val name: TextFieldState,
    val description: TextFieldState,
    /** Null in the New bot form, which leaves instructions for later. */
    val instructions: TextFieldState?,
    val color: String,
    /** The look's index in [AvatarLooks]; null when editing, since a bot's body comes from its id. */
    val look: Int?,
    val busy: Boolean,
    val error: BotMessage?,
    /** The colours on offer, fixed when the form opens: the palette, led by the bot's own colour if it is not in it. */
    val colors: List<String>,
) {
    constructor(
        name: String = "",
        description: String = "",
        instructions: String? = null,
        color: String,
        look: Int?,
    ) : this(TextFieldState(name), TextFieldState(description), instructions?.let(::TextFieldState), color, look, busy = false, error = null, colors = colorsFor(color))

    val canSubmit: Boolean get() = !busy && name.text.isNotBlank()

    /** The same text fields (and what is typed in them) with other choices. */
    fun copy(color: String = this.color, look: Int? = this.look, busy: Boolean = this.busy, error: BotMessage? = this.error): BotForm =
        BotForm(name, description, instructions, color, look, busy, error, colors)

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

/** What a failed save says. */
internal fun Nadi2Error.botWriteText(): BotMessage = when {
    isMissingRoute -> BotMessage.Known(Res.string.bot_error_no_route)
    else -> botLoadText()
}

/** What a failed load says. */
internal fun Nadi2Error.botLoadText(): BotMessage = when (this) {
    is Nadi2Error.Network -> BotMessage.Known(Res.string.bot_error_network)
    else -> BotMessage.Server(message)
}

/**
 * The bot profile: loads the bot and the models, and saves changes (notifications, model,
 * name, colour, description and instructions). A switch or model change shows at once and is
 * put back if the server refuses it.
 */
class BotProfileViewModel(
    private val repository: BotRepository,
    val botId: String,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(BotProfileUiState())

    val state: StateFlow<BotProfileUiState> = mutableState.asStateFlow()

    init {
        load()
    }

    fun load() {
        mutableState.update { it.copy(loading = true, error = null) }
        scope.launch {
            launch {
                (repository.models() as? Nadi2Result.Success)?.let { result -> mutableState.update { it.copy(catalog = result.value) } }
            }
            when (val result = repository.profile(botId)) {
                is Nadi2Result.Success -> mutableState.update { it.copy(loading = false, profile = result.value) }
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

    fun openModels() = mutableState.update { it.copy(choosingModel = true) }

    fun closeModels() = mutableState.update { it.copy(choosingModel = false) }

    fun chooseModel(change: ModelChange) {
        val before = state.value.profile ?: return
        mutableState.update { it.copy(choosingModel = false) }
        val after = when (change) {
            ModelChange.Default -> before.copy(modelProvider = null, modelId = null)
            is ModelChange.To -> before.copy(modelProvider = change.provider, modelId = change.id)
        }
        if (after == before) return
        save(BotChanges(model = change), optimistic = after)
    }

    fun startEdit() {
        val profile = state.value.profile ?: return
        mutableState.update {
            it.copy(editing = BotForm(profile.name, profile.description, profile.instructions, profile.color ?: Nadi2Brand.botColorValues.first(), look = null))
        }
    }

    fun setEditColor(color: String) = mutableState.update { it.copy(editing = it.editing?.copy(color = color)) }

    fun cancelEdit() = mutableState.update { it.copy(editing = null) }

    /** Saves the edit form; it stays open with the problem shown if the server refuses. */
    fun saveEdit() {
        val form = state.value.editing ?: return
        val profile = state.value.profile ?: return
        if (!form.canSubmit) return
        val name = form.name.text.toString().trim()
        val description = form.description.text.toString().trim()
        val instructions = form.instructions?.text?.toString()?.trim()
        val changes = BotChanges(
            name = name.takeIf { it != profile.name },
            description = description.takeIf { it != profile.description },
            instructions = instructions?.takeIf { it != profile.instructions },
            expectedInstructions = profile.instructions.takeIf { instructions != null && instructions != profile.instructions },
            color = form.color.takeIf { it != profile.color },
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
                is Nadi2Result.Failure -> mutableState.update { it.copy(editing = it.editing?.copy(busy = false, error = result.error.botWriteText())) }
            }
        }
    }

    fun dismissNotice() = mutableState.update { it.copy(notice = null) }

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
    val form: BotForm = BotForm(color = Nadi2Brand.botColorValues.first(), look = DEFAULT_LOOK),
    /** The bot the server created; the app opens its chat, then calls [NewBotViewModel.consumeCreated]. */
    val created: BotProfile? = null,
)

/** The New bot form: name, colour, look and what it does; Create asks the server for the bot. */
class NewBotViewModel(
    private val repository: BotRepository,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(NewBotUiState())

    val state: StateFlow<NewBotUiState> = mutableState.asStateFlow()

    fun setColor(color: String) = mutableState.update { it.copy(form = it.form.copy(color = color)) }

    fun setLook(look: Int) = mutableState.update { it.copy(form = it.form.copy(look = look)) }

    fun create() {
        val form = state.value.form
        if (!form.canSubmit) return
        val bot = NewBot(
            name = form.name.text.toString().trim(),
            description = form.description.text.toString().trim(),
            color = form.color,
            avatarFamily = form.look?.let { AvatarLooks[it].family },
        )
        mutableState.update { it.copy(form = form.copy(busy = true, error = null)) }
        scope.launch {
            when (val result = repository.create(bot)) {
                is Nadi2Result.Success -> mutableState.update { it.copy(form = it.form.copy(busy = false), created = result.value) }
                is Nadi2Result.Failure -> mutableState.update { it.copy(form = it.form.copy(busy = false, error = result.error.botWriteText())) }
            }
        }
    }

    /** Starts a fresh form after the created bot was opened. */
    fun consumeCreated() = mutableState.update { NewBotUiState() }
}
