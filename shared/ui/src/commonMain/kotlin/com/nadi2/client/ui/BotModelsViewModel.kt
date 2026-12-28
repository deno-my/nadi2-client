package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.bots.BotChanges
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.bots.ThinkingChange
import com.nadi2.client.data.bots.defaultThinking
import com.nadi2.client.data.bots.savedThinking
import com.nadi2.client.data.bots.thinkingOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The models of one bot, as the message box, its profile and the Backup models page show them. */
@Immutable
data class BotModelsUiState(
    /** Null until they are loaded; nothing can be changed before that, as a save replaces the whole list. */
    val models: BotModels? = null,
    val catalog: ModelCatalog = ModelCatalog.EMPTY,
    /** They could not be loaded; shown with Try again. */
    val error: BotMessage? = null,
    /** A change could not be saved and was put back. */
    val notice: BotMessage? = null,
) {
    /** The catalog's entry for the model the bot runs on: its own, or the default. */
    val running: ModelChoice?
        get() = models?.let { models -> models.main?.let { catalog.find(it.provider, it.modelId) } ?: if (models.followsDefault) catalog.default else null }

    /** The name of the model the bot runs on. Null while it is not known, or when the server does not name the default. */
    val modelName: String? get() = models?.let { models -> models.main?.let(catalog::nameOf) ?: catalog.defaultName.takeIf { models.followsDefault } }

    /** That model, whose logo stands beside its name, also when the catalog does not list it. Null while it is not known. */
    val shownModel: ModelChoice?
        get() {
            // Before the catalog is there, a model whose label names its maker would pass for its provider's.
            if (catalog === ModelCatalog.EMPTY && error == null) return null
            return models?.let { models -> models.main?.let { catalog.choiceOf(it.provider, it.modelId) } ?: catalog.defaultChoice.takeIf { models.followsDefault } }
        }

    /** The providers the bot uses, which the picker counts as connected when the server does not say. */
    val inUse: Set<String> get() = models?.toSave.orEmpty().mapTo(LinkedHashSet()) { it.provider }
}

/**
 * Loads and changes one bot's models. A change shows at once. Changes are saved one at a time,
 * the newest last, and put back with the reason when the server refuses.
 */
class BotModelsViewModel(
    private val repository: BotRepository,
    val botId: String,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(BotModelsUiState())

    val state: StateFlow<BotModelsUiState> = mutableState.asStateFlow()

    /** What the server has. */
    private var saved: BotModels? = null

    /** What is still to be saved. */
    private var wanted: BotModels? = null
    private var saving: Job? = null

    /** Counts changes, so a load that began before one does not undo it. */
    private var changes = 0

    init {
        load()
    }

    /** Reads everything again, as when the picker or the profile opens. */
    fun load() {
        mutableState.update { it.copy(error = null, notice = null) }
        scope.launch {
            when (val result = repository.models()) {
                is Nadi2Result.Success -> mutableState.update { it.copy(catalog = result.value) }
                is Nadi2Result.Failure -> mutableState.update { it.copy(error = if (it.catalog === ModelCatalog.EMPTY) result.error.botLoadText() else null) }
            }
        }
        // What is being saved is newer than anything read now.
        if (saving?.isActive == true) return
        val before = changes
        scope.launch {
            val result = repository.botModels(botId)
            if (changes != before) return@launch
            when (result) {
                is Nadi2Result.Success -> {
                    saved = result.value
                    mutableState.update { it.copy(models = result.value) }
                }
                is Nadi2Result.Failure -> mutableState.update { it.copy(error = if (it.models == null) result.error.botLoadText() else null) }
            }
        }
    }

    /** [credentialId] names the connection to run it on, when its provider has several. */
    fun setMain(model: ModelChoice, credentialId: String? = null) = change { it.withMain(BotModel(model.provider, model.id, credentialId)) }

    /** Back on the default model, which drops the bot's backups; the screen asks first when it has some. */
    fun useDefault() = change { it.withDefault() }

    fun setThinking(level: String) {
        val model = state.value.running ?: return
        change { it.withThinking(model.savedThinking(level)) }
    }

    /** The next thinking level, and the first after the last. */
    fun nextThinking() {
        val model = state.value.running ?: return
        val now = state.value.models?.thinking ?: model.defaultThinking()
        val levels = model.thinkingOptions(now).ifEmpty { return }
        setThinking(levels[(levels.indexOf(now) + 1) % levels.size])
    }

    /** Puts a model at [index] of the backups, at the end when that is one past the last. */
    fun setBackup(index: Int, model: ModelChoice, credentialId: String? = null) = change { models ->
        val next = BotModel(model.provider, model.id, credentialId)
        val old = models.backups.getOrNull(index)
        when {
            old == null -> models.addBackup(next)
            old.sameModel(next) -> if (credentialId == null) models else models.replaceBackup(index, old.copy(credentialId = credentialId))
            else -> models.replaceBackup(index, next)
        }
    }

    fun setBackupThinking(index: Int, level: String) = change { models ->
        val backup = models.backups.getOrNull(index) ?: return@change models
        val choice = state.value.catalog.find(backup.provider, backup.modelId)
        models.replaceBackup(index, backup.copy(thinking = if (choice == null) level else choice.savedThinking(level)))
    }

    fun moveBackup(from: Int, to: Int) = change { it.moveBackup(from, to) }

    fun removeBackup(index: Int) = change { it.removeBackup(index) }

    fun clearNotice() = mutableState.update { it.copy(notice = null) }

    private fun change(edit: (BotModels) -> BotModels) {
        val now = state.value.models ?: return
        val next = edit(now)
        if (next == now) return
        changes++
        wanted = next
        mutableState.update { it.copy(models = next, notice = null) }
        if (saving?.isActive != true) saving = scope.launch { saveWanted() }
    }

    private suspend fun saveWanted() {
        while (true) {
            val next = wanted ?: return
            val before = saved ?: return
            when (val result = save(before, next)) {
                is Nadi2Result.Success -> {
                    saved = result.value
                    // A newer change goes out next.
                    if (wanted === next) {
                        wanted = null
                        mutableState.update { it.copy(models = result.value) }
                    }
                }
                is Nadi2Result.Failure -> {
                    wanted = null
                    changes++
                    // The default may be gone while its thinking level was refused, so what the server has is read again.
                    (repository.botModels(botId) as? Nadi2Result.Success)?.let { saved = it.value }
                    if (wanted == null) mutableState.update { it.copy(models = saved, notice = result.error.botWriteText()) }
                }
            }
        }
    }

    private suspend fun save(before: BotModels, next: BotModels): Nadi2Result<BotModels> {
        if (!next.followsDefault) return repository.saveModels(botId, next)
        if (!before.followsDefault) {
            val result = repository.saveModels(botId, next)
            if (result is Nadi2Result.Failure || next.defaultThinking == null) return result
        }
        // A bot on the default has no model to save, only its thinking level.
        return repository.update(botId, BotChanges(thinking = ThinkingChange(next.defaultThinking))).map { BotModels(null, defaultThinking = it.thinkingLevel) }
    }
}
