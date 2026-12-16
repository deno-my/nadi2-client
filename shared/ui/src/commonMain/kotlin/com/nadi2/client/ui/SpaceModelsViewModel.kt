package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.bots.ModelCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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

@Immutable
data class SpaceModelsUiState(
    /** The models, with the default among them; null until loaded. */
    val catalog: ModelCatalog? = null,
    /** The shown space's bots that do not follow the main model. */
    val ownModels: List<OwnModelBot> = emptyList(),
    /** Asking before their models are cleared. */
    val confirming: Boolean = false,
    val busy: Boolean = false,
    val result: OwnModelsResult? = null,
)

/** The default models under Settings' providers, and the bots of the shown space that have a model of their own. */
class SpaceModelsViewModel(
    private val loadCatalog: suspend (spaceId: String?) -> Nadi2Result<ModelCatalog>,
    private val loadOwnModels: suspend (spaceId: String?) -> Nadi2Result<List<OwnModelBot>>,
    private val clearModel: suspend (spaceId: String?, botId: String) -> Nadi2Result<*>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(SpaceModelsUiState())

    val state: StateFlow<SpaceModelsUiState> = mutableState.asStateFlow()

    private var spaceId: String? = null
    private var loading: Job? = null

    fun load(spaceId: String?) {
        if (state.value.busy) return
        // Another space's bots must not be listed, or switched, as this one's.
        if (spaceId != this.spaceId) mutableState.value = SpaceModelsUiState()
        this.spaceId = spaceId
        mutableState.update { it.copy(result = null) }
        loading?.cancel()
        loading = scope.launch {
            launch { loadCatalog(spaceId).getOrNull()?.let { catalog -> mutableState.update { it.copy(catalog = catalog) } } }
            loadOwnModels(spaceId).getOrNull()?.let { bots -> mutableState.update { it.copy(ownModels = bots) } }
        }
    }

    fun askToSwitch() = mutableState.update { if (it.ownModels.isEmpty() || it.busy) it else it.copy(confirming = true, result = null) }

    fun cancelSwitch() = mutableState.update { if (it.busy) it else it.copy(confirming = false) }

    /** Puts every listed bot back on the default. One that fails stays listed, to try again. */
    fun switchToDefault() {
        val before = state.value
        if (!before.confirming || before.busy) return
        loading?.cancel()
        mutableState.update { it.copy(busy = true) }
        scope.launch {
            val failed = before.ownModels.filter { clearModel(spaceId, it.id) is Nadi2Result.Failure }
            mutableState.update {
                it.copy(ownModels = failed, confirming = false, busy = false, result = OwnModelsResult(before.ownModels.size - failed.size, failed.map(OwnModelBot::name)))
            }
        }
    }
}
