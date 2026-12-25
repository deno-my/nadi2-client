package com.nadi2.client.ui.spaces

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.spaces.SpaceComputerSize
import com.nadi2.client.data.spaces.SpacesApi
import com.nadi2.client.ui.AccountViewModel
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.memory.MemorySettingsState
import com.nadi2.client.ui.memory.MemorySettingsViewModel
import com.nadi2.client.ui.memory.ProviderFormPage
import com.nadi2.client.ui.memory.ProviderSection
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_delete
import com.nadi2.client.ui.resources.memory_disconnect
import com.nadi2.client.ui.resources.memory_provider
import com.nadi2.client.ui.resources.own_approvals
import com.nadi2.client.ui.resources.own_computer_size
import com.nadi2.client.ui.resources.own_models
import com.nadi2.client.ui.resources.own_settings_footer
import com.nadi2.client.ui.resources.own_settings_own
import com.nadi2.client.ui.resources.own_size_as_yours
import com.nadi2.client.ui.resources.own_size_large
import com.nadi2.client.ui.resources.own_size_next
import com.nadi2.client.ui.resources.own_size_standard
import com.nadi2.client.ui.resources.own_size_xlarge
import com.nadi2.client.ui.resources.own_voice
import com.nadi2.client.ui.resources.settings_vault
import com.nadi2.client.ui.resources.spaces_as_account
import com.nadi2.client.ui.resources.spaces_customize
import com.nadi2.client.ui.resources.spaces_delete_body
import com.nadi2.client.ui.resources.spaces_drop_provider
import com.nadi2.client.ui.resources.spaces_drop_vault
import com.nadi2.client.ui.resources.spaces_own_settings
import com.nadi2.client.ui.resources.spaces_use_account
import com.nadi2.client.ui.text
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.userText
import com.nadi2.client.ui.vault.VaultArea
import com.nadi2.client.ui.vault.VaultViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal enum class OwnSetting(val wire: String? = null) { VAULT(SpacesApi.OWN_VAULT), MEMORY, MODELS(SpacesApi.OWN_MODELS), APPROVALS(SpacesApi.OWN_APPROVALS), VOICE(SpacesApi.OWN_VOICE) }

internal data class SpaceOwnState(
    val spaceId: String? = null,
    /** The settings the space has of its own; null until they are read. */
    val own: List<String>? = null,
    val unread: Nadi2Error? = null,
    /** The setting whose page is open. */
    val open: OwnSetting? = null,
    /** Deleting the space's vault is being asked about. */
    val dropping: Boolean = false,
    val busy: Boolean = false,
    val problem: Nadi2Error? = null,
    /** How large the space's computers start; null where the server does not say. */
    val size: SpaceComputerSize? = null,
)

/** What a space can have of its own, in place of the account's: a vault, a memory provider, and the like of its [areasOf]. */
class SpaceOwnSettings(
    private val api: SpacesApi,
    private val vaultOf: (spaceId: String) -> VaultViewModel,
    private val memoryOf: (spaceId: String) -> MemorySettingsViewModel,
    private val scope: CoroutineScope,
    internal val parts: SpaceParts = SpaceParts(),
    /** The pages of the settings that are the same for a space as for the account. */
    private val areasOf: (spaceId: String, setting: String) -> SettingsArea? = { _, _ -> null },
) {
    private val mutableState = MutableStateFlow(SpaceOwnState())

    internal val state: StateFlow<SpaceOwnState> = mutableState.asStateFlow()

    internal var vault: VaultViewModel? = null
        private set
    internal var memory: MemorySettingsViewModel? = null
        private set

    /** The pages of the setting that is open, where [areasOf] has them. */
    internal var area: SettingsArea? by mutableStateOf(null)
        private set

    /** Reads the settings of a space. Its memory provider is everyone's there, so only its owner is asked about it. */
    fun open(spaceId: String, owned: Boolean) {
        leave()
        vault = vaultOf(spaceId)
        memory = if (owned) memoryOf(spaceId).also { it.loadProvider() } else null
        mutableState.value = SpaceOwnState(spaceId)
        load()
    }

    fun load() {
        val spaceId = state.value.spaceId ?: return
        scope.launch {
            val answer = api.ownSettings(spaceId)
            update(spaceId) {
                when (answer) {
                    is Nadi2Result.Success -> it.copy(own = answer.value, unread = null)
                    is Nadi2Result.Failure -> it.copy(unread = answer.error)
                }
            }
        }
        if (parts.computerSize) scope.launch { readSize(spaceId) }
    }

    private suspend fun readSize(spaceId: String) {
        val size = api.computerSize(spaceId).getOrNull()
        update(spaceId) { it.copy(size = size) }
    }

    /** Null follows the size of the person's own computers again. */
    internal fun setSize(size: String?) {
        val now = state.value
        val spaceId = now.spaceId?.takeIf { !now.busy } ?: return
        update(spaceId) { it.copy(busy = true, problem = null) }
        scope.launch {
            val answer = api.setComputerSize(spaceId, size)
            update(spaceId) { it.copy(busy = false, problem = (answer as? Nadi2Result.Failure)?.error, size = if (answer is Nadi2Result.Success) it.size?.copy(size = size) else it.size) }
            if (answer is Nadi2Result.Success) readSize(spaceId)
        }
    }

    /** The section went out of sight: nothing protected stays on it. */
    fun leave() {
        vault?.leave()
        area?.leave()
    }

    fun close() {
        leave()
        vault = null
        memory = null
        area = null
        mutableState.value = SpaceOwnState()
    }

    /** Goes back within a setting's pages, and from its first one to the space's. */
    fun back(): Boolean {
        if (memory?.back() == true) return true
        val open = state.value.open ?: return false
        if (open == OwnSetting.VAULT && vault?.back() == true) return true
        if (area?.back() == true) return true
        area?.leave()
        area = null
        mutableState.update { it.copy(open = null) }
        return true
    }

    internal fun show(setting: OwnSetting) {
        mutableState.update { it.copy(open = setting, problem = null) }
        if (setting == OwnSetting.VAULT) vault?.load()
        area = state.value.spaceId?.let { id -> setting.wire?.let { areasOf(id, it) } }?.also { it.open() }
    }

    fun customizeVault() = setOwn(OwnSetting.VAULT, own = true)

    internal fun customize(setting: OwnSetting) = setOwn(setting, own = true)

    /** Goes back to the account's settings. A vault holds things of its own, so that is asked about first. */
    internal fun useAccount(setting: OwnSetting) = if (setting == OwnSetting.VAULT) askToDrop() else setOwn(setting, own = false)

    fun askToDrop() = mutableState.update { it.copy(dropping = true, problem = null) }

    fun keep() = mutableState.update { if (it.busy) it else it.copy(dropping = false, problem = null) }

    /** Deletes the space's vault with all in it, so that its bots use the account's again. */
    fun dropVault() = setOwn(OwnSetting.VAULT, own = false)

    private fun setOwn(setting: OwnSetting, own: Boolean) {
        val wire = setting.wire ?: return
        val spaceId = state.value.spaceId?.takeIf { !state.value.busy } ?: return
        update(spaceId) { it.copy(busy = true, problem = null) }
        scope.launch {
            when (val answer = api.setOwn(spaceId, wire, own)) {
                is Nadi2Result.Failure -> update(spaceId) { it.copy(busy = false, problem = answer.error) }
                is Nadi2Result.Success -> {
                    update(spaceId) { it.copy(own = answer.value, busy = false, dropping = false, open = null) }
                    if (state.value.spaceId != spaceId) return@launch
                    area?.leave()
                    area = null
                    if (own) show(setting)
                }
            }
        }
    }

    /** An answer about a space that is no longer open changes nothing. */
    private fun update(spaceId: String, change: (SpaceOwnState) -> SpaceOwnState) =
        mutableState.update { if (it.spaceId == spaceId) change(it) else it }
}

/** The settings a space can have of its own, on its page. */
@Composable
internal fun SpaceOwnSection(model: SpaceOwnSettings) {
    val state by model.state.collectAsStateWithLifecycle()
    val memory = model.memory
    val provider = memory?.state?.collectAsStateWithLifecycle()?.value
    val own = state.own
    if (own == null) {
        state.unread?.let { RetryLine(it.userText(), model::load) }
        return
    }
    val vault = stringResource(Res.string.settings_vault)
    val memoryProvider = stringResource(Res.string.memory_provider)
    val asAccount = stringResource(Res.string.spaces_as_account)
    val customize = stringResource(Res.string.spaces_customize)
    val its = stringResource(Res.string.own_settings_own)
    val models = stringResource(Res.string.own_models)
    val approvals = stringResource(Res.string.own_approvals)
    val voice = stringResource(Res.string.own_voice)
    val parts = model.parts
    val size = state.size
    val sizeName = stringResource(Res.string.own_computer_size)
    val sizeValue = size?.let { sizeText(it.size) }.orEmpty()
    val next = stringResource(Res.string.own_size_next)
    val sizes = size?.takeIf { it.canManage }?.available.orEmpty().map { it to sizeText(it) }
    val asYours = stringResource(Res.string.own_size_as_yours)
    var sizing by remember { mutableStateOf(false) }
    SettingsSection(stringResource(Res.string.spaces_own_settings), footer = stringResource(Res.string.own_settings_footer)) {
        fun setting(title: String, icon: ImageVector, setting: OwnSetting) =
            if (setting.wire in own) row(title, icon = icon, subtitle = its, trailing = SettingsTrailing.Chevron, onClick = { model.show(setting) })
            else row(title, icon = icon, subtitle = asAccount, trailing = SettingsTrailing.Button(customize) { model.customize(setting) })
        if (parts.models) setting(models, Nadi2Icons.Cpu, OwnSetting.MODELS)
        if (parts.approvals) setting(approvals, Nadi2Icons.ShieldCheck, OwnSetting.APPROVALS)
        setting(vault, Nadi2Icons.KeyRound, OwnSetting.VAULT)
        val options = provider?.options.orEmpty()
        val config = provider?.config
        if (memory != null && config != null) {
            val name = options.firstOrNull { it.id == config.provider }?.displayName ?: config.provider
            row(memoryProvider, icon = Nadi2Icons.Brain, trailing = SettingsTrailing.ValueChevron(name), onClick = { model.show(OwnSetting.MEMORY) })
        } else if (memory != null && options.isNotEmpty()) {
            row(memoryProvider, icon = Nadi2Icons.Brain, subtitle = asAccount, trailing = SettingsTrailing.Button(customize, memory::openForm))
        }
        if (parts.voice) setting(voice, Nadi2Icons.Volume, OwnSetting.VOICE)
        if (size != null) row(
            sizeName, icon = Nadi2Icons.Monitor, subtitle = next.takeIf { size.size != null },
            trailing = if (sizes.isEmpty()) SettingsTrailing.Value(sizeValue) else SettingsTrailing.ValueChevron(sizeValue),
            onClick = { sizing = true }.takeIf { sizes.isNotEmpty() && !state.busy },
        ) {
            Nadi2Dropdown(sizing, { sizing = false }) {
                for ((value, title) in listOf<Pair<String?, String>>(null to asYours) + sizes) DropdownChoice(title, checked = value == size.size, picks = true) {
                    sizing = false
                    if (value != size.size) model.setSize(value)
                }
            }
        }
    }
    // Without an answer the space's own provider could go unseen.
    if (memory != null && provider?.loadError != null) RetryLine(provider.loadError.text(), memory::loadProvider)
    if (!state.dropping) state.problem?.let { ErrorLine(it.userText()) }
}

@Composable
private fun sizeText(size: String?): String = when (size) {
    null -> stringResource(Res.string.own_size_as_yours)
    "standard" -> stringResource(Res.string.own_size_standard)
    "large" -> stringResource(Res.string.own_size_large)
    "xlarge" -> stringResource(Res.string.own_size_xlarge)
    else -> size
}

/** The pages open from [SpaceOwnSection]. [account] knows how the person can say who they are. */
@Composable
internal fun ownSettingPages(model: SpaceOwnSettings, account: AccountViewModel): List<SettingsAreaPage> {
    val state by model.state.collectAsStateWithLifecycle()
    val vault = model.vault
    val memory = model.memory
    val provider: MemorySettingsState? = memory?.state?.collectAsStateWithLifecycle()?.value
    val vaultState = vault?.state?.collectAsStateWithLifecycle()?.value
    val shared = model.area?.takeIf { state.open != OwnSetting.VAULT }?.pages()
    return buildList {
        val open = state.open
        if (open != null && shared != null) {
            val first = shared.first()
            add(SettingsAreaPage("own ${first.id}", first.title) {
                Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
                    first.content()
                    UseAccount(enabled = !state.busy) { model.useAccount(open) }
                }
            })
            addAll(shared.drop(1))
        }
        if (state.open == OwnSetting.VAULT && vault != null) {
            val pages = VaultArea(vault, account).pages()
            val items = pages.first()
            add(SettingsAreaPage("own-vault", items.title) {
                Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
                    items.content()
                    UseAccount(enabled = vaultState?.busy != true, model::askToDrop)
                }
            })
            addAll(pages.drop(1))
        }
        if (memory == null || provider == null) return@buildList
        if (state.open == OwnSetting.MEMORY && provider.config != null) {
            add(SettingsAreaPage("own-memory", stringResource(Res.string.memory_provider)) { ProviderSection(memory, provider, ofSpace = true) })
        }
        provider.form?.let { form -> add(SettingsAreaPage("own-provider", stringResource(Res.string.memory_provider)) { ProviderFormPage(memory, provider, form) }) }
    }
}

@Composable
private fun UseAccount(enabled: Boolean, onClick: () -> Unit) {
    val label = stringResource(Res.string.spaces_use_account)
    val destructive = Nadi2Theme.colors.destructive
    SettingsSection(null) { row(label, titleColor = destructive, onClick = onClick.takeIf { enabled }) }
}

@Composable
internal fun OwnSettingQuestions(model: SpaceOwnSettings, account: AccountViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val vault = model.vault
    if (state.open == OwnSetting.VAULT && vault != null) VaultArea(vault, account).Questions()
    model.area?.takeIf { state.open != OwnSetting.VAULT }?.Questions()
    if (state.dropping) Nadi2Dialog(model::keep) {
        ConfirmContent(
            stringResource(Res.string.spaces_drop_vault), stringResource(Res.string.spaces_delete_body), stringResource(Res.string.home_delete),
            onConfirm = model::dropVault, onDismiss = model::keep, destructive = true, busy = state.busy, error = state.problem?.userText(),
        )
    }
    val memory = model.memory ?: return
    val provider by memory.state.collectAsStateWithLifecycle()
    if (provider.askingToDisconnect) ConfirmDialog(
        stringResource(Res.string.spaces_drop_provider), stringResource(Res.string.spaces_delete_body), stringResource(Res.string.memory_disconnect),
        onConfirm = memory::disconnect, onDismiss = memory::keep, destructive = true,
    )
}
