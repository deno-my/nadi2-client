package com.nadi2.client.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import com.nadi2.client.data.models.OwnModel
import com.nadi2.client.data.models.OwnModels
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.own_models_all
import com.nadi2.client.ui.resources.own_models_all_detail
import com.nadi2.client.ui.resources.own_models_all_none
import com.nadi2.client.ui.resources.own_models_routine_of
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Every bot and routine with a model of its own, in all Spaces; null until it is read. */
class OwnModelsViewModel(
    private val read: suspend () -> OwnModels,
    /** Shows the bot, or its routines, where the model is set. */
    val onOpen: (OwnModel) -> Unit = {},
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow<OwnModels?>(null)

    val state: StateFlow<OwnModels?> = mutableState.asStateFlow()

    private var reading: Job? = null

    /** Reads it again; the last answer stays until the new one comes. */
    fun load() {
        reading?.cancel()
        reading = scope.launch { mutableState.value = read() }
    }
}

/** The way to the list from Models, with how many there are. Nothing while there are none. */
@Composable
internal fun OwnModelsRow(viewModel: OwnModelsViewModel, onOpen: () -> Unit) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.load() }
    val count = state?.count?.takeIf { it > 0 } ?: return
    val title = stringResource(Res.string.own_models_all)
    val detail = stringResource(Res.string.own_models_all_detail)
    SettingsSection(null) { row(title, subtitle = detail, trailing = SettingsTrailing.ValueChevron("$count"), onClick = onOpen) }
}

/** The list itself, a section for each Space. */
@Composable
internal fun OwnModelsPage(viewModel: OwnModelsViewModel) {
    val state by viewModel.state.collectAsState()
    val models = state ?: return Spinner()
    models.error?.let { RetryLine(it.botLoadText().text(), viewModel::load) }
    if (models.spaces.isEmpty() && models.error == null) EmptyState(stringResource(Res.string.own_models_all_none), "", Modifier.fillMaxWidth(), icon = Nadi2Icons.Cpu)
    for (space in models.spaces) {
        val rows = space.rows.map { it to if (it.routineId == null) it.model else stringResource(Res.string.own_models_routine_of, it.botName, it.model) }
        SettingsSection(space.spaceName) {
            for ((own, detail) in rows) row(
                own.routineName ?: own.botName, icon = if (own.routineId == null) Nadi2Icons.Bot else Nadi2Icons.AlarmClock,
                subtitle = detail, trailing = SettingsTrailing.Chevron, onClick = { viewModel.onOpen(own) },
            )
        }
    }
}
