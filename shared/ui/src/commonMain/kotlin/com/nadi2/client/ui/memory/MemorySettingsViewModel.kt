package com.nadi2.client.ui.memory

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.memory.MemoryApi
import com.nadi2.client.data.memory.MemoryOwner
import com.nadi2.client.data.memory.MemoryProviderApi
import com.nadi2.client.data.memory.MemoryProviderConfig
import com.nadi2.client.data.memory.MemoryProviderOption
import com.nadi2.client.data.memory.ProviderFormRules
import com.nadi2.client.data.memory.ProviderSetting
import com.nadi2.client.ui.BotMessage
import com.nadi2.client.ui.botLoadText
import com.nadi2.client.ui.botWriteText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MemorySpace(val id: String, val name: String)

/** What is typed and chosen in a provider's form. */
@Stable
class ProviderForm(val option: MemoryProviderOption, saved: Map<String, String>?) {
    val rules = ProviderFormRules(option.fields, saved)
    private val start = rules.start()
    private val texts = option.fields.filter { !it.isToggle && !it.isSelect }.associate { it.key to TextFieldState(start[it.key].orEmpty()) }
    private val choices = mutableStateMapOf<String, String>().apply { option.fields.filter { it.isToggle || it.isSelect }.forEach { put(it.key, start[it.key].orEmpty()) } }

    /** The fields that were empty when the form was sent. */
    private val missing = mutableStateMapOf<String, Boolean>()

    val values: Map<String, String> get() = texts.mapValues { it.value.text.toString() } + choices

    fun text(field: ProviderSetting): TextFieldState = texts.getValue(field.key)

    fun choose(field: ProviderSetting, value: String) = choices.set(field.key, value)

    fun saysMissing(field: ProviderSetting): Boolean = field.key in missing

    /** Marks what is missing, and answers whether nothing is. */
    fun check(): Boolean {
        val values = values
        missing.clear()
        rules.visible(values).filter { rules.problem(it, values) is ProviderFormRules.Problem.Missing }.forEach { missing[it.key] = true }
        return missing.isEmpty()
    }

    fun clearSecrets() = option.fields.filter { it.isSecret }.forEach { texts.getValue(it.key).clearText() }
}

data class MemorySettingsState(
    val spaces: List<MemorySpace> = emptyList(),
    /** The space whose notes are open. */
    val space: MemorySpace? = null,
    /** The open space has one note, which stands in for its list. */
    val lone: Boolean = false,
    /** Null until they are read, and empty where the server has none. */
    val options: List<MemoryProviderOption>? = null,
    val config: MemoryProviderConfig? = null,
    val loadError: BotMessage? = null,
    /** The provider's form, while it is open. */
    val form: ProviderForm? = null,
    /** The scope a new connection starts with. */
    val newScope: String = MemoryProviderConfig.ISOLATED,
    val busy: Boolean = false,
    val problem: BotMessage? = null,
    val askingToDisconnect: Boolean = false,
)

/** Settings, Memory: what each space's bots share, and the account's memory provider. */
class MemorySettingsViewModel(
    private val spaces: () -> List<MemorySpace>,
    private val memoryIn: (spaceId: String) -> MemoryApi,
    private val provider: MemoryProviderApi,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(MemorySettingsState())

    val state: StateFlow<MemorySettingsState> = mutableState.asStateFlow()

    private val memories = HashMap<String, MemoryViewModel>()
    private var watching: Job? = null

    fun memory(space: MemorySpace): MemoryViewModel = memories.getOrPut(space.id) { MemoryViewModel(memoryIn(space.id), MemoryOwner.SPACE, null, scope) }

    fun load() {
        mutableState.update { it.copy(spaces = spaces()) }
        state.value.spaces.forEach { memory(it).load() }
        loadProvider()
    }

    fun loadProvider() {
        if (state.value.busy) return
        scope.launch {
            val options = provider.options()
            val config = provider.connected()
            mutableState.update {
                val error = (options as? Nadi2Result.Failure)?.error ?: (config as? Nadi2Result.Failure)?.error
                if (it.busy) it
                // A server from before has none to describe.
                else if ((error as? Nadi2Error.Http)?.status == NOT_FOUND) it.copy(options = emptyList(), config = null, loadError = null)
                else if (error != null) it.copy(loadError = error.botLoadText())
                else it.copy(options = (options as Nadi2Result.Success).value, config = (config as Nadi2Result.Success).value, loadError = null)
            }
        }
    }

    fun openSpace(space: MemorySpace) {
        mutableState.update { it.copy(space = space, lone = false) }
        val memory = memory(space)
        memory.load()
        watching?.cancel()
        watching = scope.launch {
            val only = memory.state.first { it.documents != null || it.loadFailed }.documents?.singleOrNull() ?: return@launch
            memory.open(only)
            mutableState.update { it.copy(lone = true) }
            memory.state.first { it.open == null }
            closeSpace()
        }
    }

    private fun closeSpace() = mutableState.update { it.copy(space = null, lone = false) }

    /** One page back: from a note to its list, and from a space or the form to the section. */
    fun back(): Boolean {
        val now = state.value
        now.space?.let { space ->
            val memory = memory(space)
            if (memory.state.value.open != null) memory.close() else {
                watching?.cancel()
                closeSpace()
            }
            return true
        }
        if (now.form == null) return false
        if (!now.busy) mutableState.update { it.copy(form = null, problem = null) }
        return true
    }

    /** Opens the form: the connected provider's, or that of a new one. */
    fun openForm() = mutableState.update {
        val option = if (it.config != null) it.options?.firstOrNull { option -> option.id == it.config.provider } else it.options?.firstOrNull()
        if (option == null) it else it.copy(form = ProviderForm(option, it.config?.settings), problem = null, newScope = MemoryProviderConfig.ISOLATED)
    }

    fun choose(provider: String) = mutableState.update { state -> state.options?.firstOrNull { it.id == provider }?.let { state.copy(form = ProviderForm(it, null), problem = null) } ?: state }

    fun submit() {
        val form = state.value.form ?: return
        val values = form.values
        if (state.value.busy || !form.rules.ready(values) || !form.check()) return
        val sent = form.rules.submission(values)
        val editing = state.value.config != null
        change({ it.copy(form = null) }) {
            (if (editing) provider.update(sent) else provider.connect(form.option.id, sent, state.value.newScope)).also { if (it is Nadi2Result.Success) form.clearSecrets() }
        }
    }

    /** The connected provider's scope, or the one the new connection starts with. */
    fun setScope(scope: String) {
        val config = state.value.config
        if (config == null) mutableState.update { it.copy(newScope = scope) }
        else if (config.defaultMemoryScope != scope && !state.value.busy) {
            mutableState.update { it.copy(config = config.copy(defaultMemoryScope = scope)) }
            change(undo = { it.copy(config = config) }) { provider.setScope(scope) }
        }
    }

    fun askToDisconnect() = mutableState.update { it.copy(askingToDisconnect = true) }

    fun keep() = mutableState.update { it.copy(askingToDisconnect = false) }

    fun disconnect() = change {
        when (val gone = provider.disconnect()) {
            is Nadi2Result.Success -> Nadi2Result.Success(null)
            is Nadi2Result.Failure -> gone
        }
    }

    private fun change(done: (MemorySettingsState) -> MemorySettingsState = { it }, undo: (MemorySettingsState) -> MemorySettingsState = { it }, save: suspend () -> Nadi2Result<MemoryProviderConfig?>) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, problem = null, askingToDisconnect = false) }
        scope.launch {
            when (val result = save()) {
                is Nadi2Result.Success -> {
                    mutableState.update { done(it).copy(config = result.value, busy = false) }
                    // What is remembered is read through the provider.
                    state.value.spaces.forEach { memory(it).load() }
                }
                is Nadi2Result.Failure -> mutableState.update { undo(it).copy(busy = false, problem = result.error.botWriteText()) }
            }
        }
    }

    private companion object {
        const val NOT_FOUND = 404
    }
}
