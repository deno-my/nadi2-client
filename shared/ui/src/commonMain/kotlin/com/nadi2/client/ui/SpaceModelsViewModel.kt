package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.models.MediaKind
import com.nadi2.client.data.models.MediaModel
import com.nadi2.client.data.models.MediaModels
import com.nadi2.client.data.models.ModelRole
import com.nadi2.client.data.models.ModelRolesApi
import com.nadi2.client.data.models.RoleModels
import com.nadi2.client.data.models.forRole
import com.nadi2.client.data.models.withoutChoice
import com.nadi2.client.data.models.withoutMain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class OwnModelBot(val id: String, val name: String)

/** What became of switching the bots to the default. */
@Immutable
data class OwnModelsResult(val switched: Int, val failed: List<String>)

/** One role's model and fallbacks, as they are shown. */
@Immutable
data class RoleState(
    val models: RoleModels,
    /** Why the last change was put back. */
    val notice: BotMessage? = null,
)

@Immutable
data class SpaceModelsUiState(
    /** The models, with the default among them; null until loaded. */
    val catalog: ModelCatalog? = null,
    /** The shown space's bots that do not follow the main model. */
    val ownModels: List<OwnModelBot> = emptyList(),
    /** Those of them to name after the main model changed, as it does not change theirs. */
    val keepOwn: List<OwnModelBot> = emptyList(),
    /** A role's picker is open. It would cover [keepOwn]'s notice. */
    val picking: Boolean = false,
    /** Asking before their models are cleared. */
    val confirming: Boolean = false,
    val busy: Boolean = false,
    val result: OwnModelsResult? = null,
    /** Each role once it is read. */
    val roles: Map<ModelRole, RoleState> = emptyMap(),
    /** What each role can be set to, read when its picker opens. */
    val options: Map<ModelRole, ModelCatalog> = emptyMap(),
    /** The roles could not be read. */
    val error: BotMessage? = null,
    /** An older server, which cannot change them. */
    val fixed: Boolean = false,
    val media: MediaModels? = null,
    /** A model decides which actions need the person. Also true on a server that does not say. */
    val approvesByModel: Boolean = false,
    val mediaNotice: BotMessage? = null,
)

/** The default models under Settings' providers, and the bots of the shown space that have a model of their own. */
class SpaceModelsViewModel(
    private val loadCatalog: suspend (spaceId: String?) -> Nadi2Result<ModelCatalog>,
    private val loadOwnModels: suspend (spaceId: String?) -> Nadi2Result<List<OwnModelBot>>,
    private val clearModel: suspend (spaceId: String?, botId: String) -> Nadi2Result<*>,
    private val rolesIn: (spaceId: String?) -> ModelRolesApi,
    private val onMainChanged: () -> Unit = {},
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(SpaceModelsUiState())

    val state: StateFlow<SpaceModelsUiState> = mutableState.asStateFlow()

    private var spaceId: String? = null
    private var loading: Job? = null
    private var editors = editorsOf(null)
    private var savingMedia: Job? = null

    fun load(spaceId: String?) {
        if (state.value.busy) return
        // Another space's bots and models must not be shown, or changed, as this one's.
        if (spaceId != this.spaceId) {
            mutableState.value = SpaceModelsUiState()
            editors = editorsOf(spaceId)
        }
        this.spaceId = spaceId
        mutableState.update { it.copy(result = null, keepOwn = emptyList(), error = null, mediaNotice = null, options = emptyMap()) }
        loading?.cancel()
        loading = scope.launch {
            val catalog = async { readCatalog() }
            launch { rolesIn(spaceId).approvesByModel().let { answer -> mutableState.update { it.copy(approvesByModel = answer.getOrNull() ?: true) } } }
            for ((role, editor) in editors) launch {
                editor.load()
                // Some models only approve, so no other list has their names.
                if (role == ModelRole.APPROVAL) rolesIn(spaceId).options(role).getOrNull()?.let { models -> catalog.await()?.let { publishOptions(role, it, models) } }
            }
            if (savingMedia?.isActive != true) launch { rolesIn(spaceId).media().getOrNull()?.let { media -> mutableState.update { it.copy(media = media) } } }
            loadOwnModels(spaceId).getOrNull()?.let { bots -> mutableState.update { it.copy(ownModels = bots) } }
        }
    }

    fun retry() = load(spaceId)

    private suspend fun readCatalog(): ModelCatalog? {
        val space = spaceId
        val catalog = loadCatalog(space).getOrNull()
        if (space != spaceId) return null
        if (catalog != null) mutableState.update { it.copy(catalog = catalog) }
        return catalog ?: state.value.catalog
    }

    /** Reads what [role] can be set to, as when its picker opens or a provider was connected from it. */
    fun readOptions(role: ModelRole) {
        val space = spaceId
        mutableState.update { state -> state.copy(roles = state.roles.mapValues { (key, value) -> if (key == role) value.copy(notice = null) else value }) }
        scope.launch {
            val catalog = readCatalog() ?: return@launch
            val result = rolesIn(space).options(role)
            if (space != spaceId) return@launch
            when (result) {
                is Nadi2Result.Success -> publishOptions(role, catalog, result.value)
                is Nadi2Result.Failure -> mutableState.update { state -> state.copy(roles = state.roles.mapValues { (key, value) -> if (key == role) value.copy(notice = result.error.botLoadText()) else value }) }
            }
        }
    }

    private fun publishOptions(role: ModelRole, catalog: ModelCatalog, models: List<ModelChoice>) = mutableState.update { state ->
        state.copy(options = state.options + (role to catalog.forRole(role, models, state.roles[role]?.models?.serverDefault)))
    }

    /** [credentialId] names the connection to run it on, when its provider has several. */
    fun setMain(role: ModelRole, model: ModelChoice, credentialId: String? = null) = change(role) { it.withMain(model.toSave(credentialId)) }

    /** Back on what the server runs by itself. The fallbacks stay. */
    fun useDefault(role: ModelRole) = change(role) { it.withoutChoice() }

    /** Takes the model out, and the first fallback steps up. */
    fun removeMain(role: ModelRole) = change(role) { it.withoutMain() }

    /** A null [level] leaves it to the model. */
    fun setThinking(role: ModelRole, level: String?) = change(role) { if (it.main == null) it else it.withThinking(level) }

    /** Puts a model at [index] of the fallbacks, at the end when that is one past the last. */
    fun setFallback(role: ModelRole, index: Int, model: ModelChoice, credentialId: String? = null) = change(role) { models ->
        val next = model.toSave(credentialId)
        val old = models.backups.getOrNull(index)
        when {
            old == null -> models.addBackup(next)
            old.sameModel(next) -> if (next.namesPayer) models.replaceBackup(index, old.paidAs(next)) else models
            else -> models.replaceBackup(index, next)
        }
    }

    fun setFallbackThinking(role: ModelRole, index: Int, level: String?) = change(role) { models ->
        val fallback = models.backups.getOrNull(index) ?: return@change models
        models.replaceBackup(index, fallback.copy(thinking = level))
    }

    fun moveFallback(role: ModelRole, from: Int, to: Int) = change(role) { it.moveBackup(from, to) }

    fun removeFallback(role: ModelRole, index: Int) = change(role) { it.removeBackup(index) }

    private fun change(role: ModelRole, edit: (BotModels) -> BotModels) = editors.getValue(role).change(edit)

    private fun ModelChoice.toSave(credentialId: String?) = BotModel(provider, id, credentialId, creditOfferingId = creditOfferingId.takeIf { credentialId == null })

    /** Shows the choice at once, and puts it back with the reason when the server refuses. A null [model] chooses none. */
    fun setMedia(kind: MediaKind, model: MediaModel?) {
        val before = state.value.media ?: return
        if (savingMedia?.isActive == true || before[kind].chosen == model) return
        val space = spaceId
        mutableState.update { it.copy(media = before.with(kind, before[kind].choose(model)), mediaNotice = null) }
        savingMedia = scope.launch {
            val result = rolesIn(space).setMedia(kind, model)
            if (space != spaceId) return@launch
            mutableState.update {
                when (result) {
                    is Nadi2Result.Success -> it.copy(media = result.value)
                    is Nadi2Result.Failure -> it.copy(media = before, mediaNotice = result.error.botWriteText())
                }
            }
        }
    }

    private fun editorsOf(spaceId: String?) = ModelRole.entries.associateWith { RoleEditor(spaceId, it) }

    /**
     * Saves one role's changes one at a time, the newest last. One of a space no longer shown
     * finishes its save and shows nothing.
     */
    private inner class RoleEditor(private val space: String?, private val role: ModelRole) {
        /** What the server has. */
        private var saved: RoleModels? = null
        private var wanted: BotModels? = null
        private var saving: Job? = null

        /** Counts changes, so a load that began before one does not undo it. */
        private var changes = 0

        private val shown: Boolean get() = editors[role] === this

        suspend fun load() {
            if (saving?.isActive == true) return
            val before = changes
            val result = rolesIn(space).role(role)
            if (changes != before || !shown) return
            when (result) {
                is Nadi2Result.Success -> show(result.value)
                is Nadi2Result.Failure -> {
                    val error = result.error
                    if (error is Nadi2Error.Http && error.status == 404) mutableState.update { it.copy(fixed = true) }
                    else if (saved == null) mutableState.update { it.copy(error = error.botLoadText()) }
                }
            }
        }

        private fun show(models: RoleModels) {
            saved = models
            publish(models)
        }

        private fun publish(models: RoleModels, notice: BotMessage? = null) {
            if (shown) mutableState.update { it.copy(roles = it.roles + (role to RoleState(models, notice))) }
        }

        fun change(edit: (BotModels) -> BotModels) {
            val now = state.value.roles[role]?.models ?: return
            val next = edit(now.chosen)
            if (next == now.chosen) return
            changes++
            wanted = next
            publish(now.copy(chosen = next))
            if (saving?.isActive != true) saving = scope.launch { saveWanted() }
        }

        private suspend fun saveWanted() {
            while (true) {
                val next = wanted ?: return
                val before = saved ?: return
                when (val result = rolesIn(space).save(role, before.chosen, next)) {
                    is Nadi2Result.Success -> {
                        saved = result.value
                        if (role == ModelRole.MAIN && result.value.chosen.main != before.chosen.main) {
                            onMainChanged()
                            scope.launch { readCatalog() }
                            val main = result.value.chosen.main
                            if (main != null && before.chosen.main?.sameModel(main) != true) scope.launch { nameThoseThatKeepTheirOwn() }
                        }
                        // A newer change goes out next.
                        if (wanted === next) {
                            wanted = null
                            publish(result.value)
                        }
                    }
                    is Nadi2Result.Failure -> {
                        wanted = null
                        changes++
                        publish(before, result.error.botWriteText())
                    }
                }
            }
        }
    }

    /** The main model changed, and the bots with a model of their own did not follow. */
    private suspend fun nameThoseThatKeepTheirOwn() {
        val space = spaceId
        val bots = loadOwnModels(space).getOrNull() ?: return
        if (space != spaceId || state.value.busy) return
        mutableState.update { it.copy(ownModels = bots, keepOwn = bots, result = null) }
    }

    fun setPicking(open: Boolean) = mutableState.update { it.copy(picking = open) }

    fun dismissKeepOwn() = mutableState.update { it.copy(keepOwn = emptyList()) }

    /** Puts the bots just named on the main model. The button says so, and nothing more is asked, as on the web. */
    fun useMainModel() {
        val bots = state.value.keepOwn
        if (bots.isNotEmpty() && !state.value.busy) clearOwnModels(bots)
    }

    fun askToSwitch() = mutableState.update { if (it.ownModels.isEmpty() || it.busy) it else it.copy(confirming = true, result = null) }

    fun cancelSwitch() = mutableState.update { if (it.busy) it else it.copy(confirming = false) }

    /** Puts every listed bot back on the default. One that fails stays listed, to try again. */
    fun switchToDefault() {
        val before = state.value
        if (before.confirming && !before.busy) clearOwnModels(before.ownModels)
    }

    private fun clearOwnModels(bots: List<OwnModelBot>) {
        loading?.cancel()
        mutableState.update { it.copy(busy = true, keepOwn = emptyList(), result = null) }
        scope.launch {
            val failed = bots.filter { clearModel(spaceId, it.id) is Nadi2Result.Failure }
            mutableState.update {
                it.copy(ownModels = failed, confirming = false, busy = false, result = OwnModelsResult(bots.size - failed.size, failed.map(OwnModelBot::name)))
            }
        }
    }
}
