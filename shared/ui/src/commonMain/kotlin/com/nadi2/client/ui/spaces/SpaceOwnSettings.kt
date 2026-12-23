package com.nadi2.client.ui.spaces

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.spaces.SpacesApi
import com.nadi2.client.ui.AccountViewModel
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Dialog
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

internal enum class OwnSetting { VAULT, MEMORY }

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
)

/** The vault and the memory provider a space can have of its own, in place of the account's. */
class SpaceOwnSettings(
    private val api: SpacesApi,
    private val vaultOf: (spaceId: String) -> VaultViewModel,
    private val memoryOf: (spaceId: String) -> MemorySettingsViewModel,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(SpaceOwnState())

    internal val state: StateFlow<SpaceOwnState> = mutableState.asStateFlow()

    internal var vault: VaultViewModel? = null
        private set
    internal var memory: MemorySettingsViewModel? = null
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
    }

    /** The section went out of sight: nothing protected stays on it. */
    fun leave() {
        vault?.leave()
    }

    fun close() {
        leave()
        vault = null
        memory = null
        mutableState.value = SpaceOwnState()
    }

    /** Goes back within a setting's pages, and from its first one to the space's. */
    fun back(): Boolean {
        if (memory?.back() == true) return true
        val open = state.value.open ?: return false
        if (open == OwnSetting.VAULT && vault?.back() == true) return true
        mutableState.update { it.copy(open = null) }
        return true
    }

    internal fun show(setting: OwnSetting) {
        mutableState.update { it.copy(open = setting, problem = null) }
        if (setting == OwnSetting.VAULT) vault?.load()
    }

    fun customizeVault() = setVault(own = true)

    fun askToDrop() = mutableState.update { it.copy(dropping = true, problem = null) }

    fun keep() = mutableState.update { if (it.busy) it else it.copy(dropping = false, problem = null) }

    /** Deletes the space's vault with all in it, so that its bots use the account's again. */
    fun dropVault() = setVault(own = false)

    private fun setVault(own: Boolean) {
        val spaceId = state.value.spaceId?.takeIf { !state.value.busy } ?: return
        update(spaceId) { it.copy(busy = true, problem = null) }
        scope.launch {
            when (val answer = api.setOwn(spaceId, SpacesApi.OWN_VAULT, own)) {
                is Nadi2Result.Failure -> update(spaceId) { it.copy(busy = false, problem = answer.error) }
                is Nadi2Result.Success -> {
                    update(spaceId) { it.copy(own = answer.value, busy = false, dropping = false, open = null) }
                    if (own && state.value.spaceId == spaceId) show(OwnSetting.VAULT)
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
    SettingsSection(stringResource(Res.string.spaces_own_settings)) {
        if (SpacesApi.OWN_VAULT in own) row(vault, icon = Nadi2Icons.KeyRound, trailing = SettingsTrailing.Chevron, onClick = { model.show(OwnSetting.VAULT) })
        else row(vault, icon = Nadi2Icons.KeyRound, subtitle = asAccount, trailing = SettingsTrailing.Button(customize, model::customizeVault))
        val options = provider?.options.orEmpty()
        val config = provider?.config
        if (memory != null && config != null) {
            val name = options.firstOrNull { it.id == config.provider }?.displayName ?: config.provider
            row(memoryProvider, icon = Nadi2Icons.Brain, trailing = SettingsTrailing.ValueChevron(name), onClick = { model.show(OwnSetting.MEMORY) })
        } else if (memory != null && options.isNotEmpty()) {
            row(memoryProvider, icon = Nadi2Icons.Brain, subtitle = asAccount, trailing = SettingsTrailing.Button(customize, memory::openForm))
        }
    }
    // Without an answer the space's own provider could go unseen.
    if (memory != null && provider?.loadError != null) RetryLine(provider.loadError.text(), memory::loadProvider)
    if (!state.dropping) state.problem?.let { ErrorLine(it.userText()) }
}

/** The pages open from [SpaceOwnSection]. [account] knows how the person can say who they are. */
@Composable
internal fun ownSettingPages(model: SpaceOwnSettings, account: AccountViewModel): List<SettingsAreaPage> {
    val state by model.state.collectAsStateWithLifecycle()
    val vault = model.vault
    val memory = model.memory
    val provider: MemorySettingsState? = memory?.state?.collectAsStateWithLifecycle()?.value
    val vaultState = vault?.state?.collectAsStateWithLifecycle()?.value
    return buildList {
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
