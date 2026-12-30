package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.core.currentClientKind
import com.nadi2.client.core.getOrNull
import com.nadi2.client.core.map
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.approvals.AppApiApprovals
import com.nadi2.client.data.audit.AppApiActivityLog
import com.nadi2.client.data.auth.AppApiAccountData
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.memory.AppApiMemory
import com.nadi2.client.data.memory.AppApiMemoryProvider
import com.nadi2.client.data.models.AppApiProviderRepository
import com.nadi2.client.data.models.ProviderRepository
import com.nadi2.client.data.organizations.OrganizationsApi
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.spaces.SpacesApi
import com.nadi2.client.data.storage.storageUsage
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.vault.AppApiVault
import com.nadi2.client.data.vault.VaultBot
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.ui.approvals.ApprovalsArea
import com.nadi2.client.ui.approvals.ApprovalsViewModel
import com.nadi2.client.ui.audit.ActivityLogArea
import com.nadi2.client.ui.audit.ActivityLogViewModel
import com.nadi2.client.ui.computers.ComputersArea
import com.nadi2.client.ui.memory.MemorySettingsArea
import com.nadi2.client.ui.memory.MemorySettingsViewModel
import com.nadi2.client.ui.memory.MemorySpace
import com.nadi2.client.ui.organization.OrganizationArea
import com.nadi2.client.ui.organization.OrganizationParts
import com.nadi2.client.ui.organization.OrganizationSettings
import com.nadi2.client.ui.spaces.Organizations
import com.nadi2.client.ui.spaces.SpaceModelsArea
import com.nadi2.client.ui.spaces.SpaceOwnSettings
import com.nadi2.client.ui.spaces.SpaceParts
import com.nadi2.client.ui.speech.LocalSpeechSpeed
import com.nadi2.client.ui.speech.ReadAloud
import com.nadi2.client.ui.spaces.SpacesArea
import com.nadi2.client.ui.spaces.SpacesViewModel
import com.nadi2.client.ui.storage.StorageArea
import com.nadi2.client.ui.storage.StorageViewModel
import com.nadi2.client.ui.updates.LocalAppUpdates
import com.nadi2.client.ui.updates.UpdatesArea
import com.nadi2.client.ui.vault.VaultArea
import com.nadi2.client.ui.vault.VaultViewModel
import com.nadi2.client.ui.computers.DeviceSettings
import com.nadi2.client.data.computers.PairedDevicesApi
import com.nadi2.client.data.computers.ComputersStore
import com.nadi2.client.data.computers.CloudComputersApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/** The sections of Settings that this server and this app have, each with its view model. */
@Composable
internal fun rememberSettingsAreas(
    session: SessionManager,
    store: ChatListStore,
    preferences: LocalPreferences,
    routes: Set<ServerRoute>,
    accountModel: AccountViewModel,
    /** This computer and the person's others; null where there is nothing of them. */
    computers: ComputersArea?,
    /** The sections features bring. */
    more: Map<SettingsPage, SettingsArea>,
    /** The space whose chats show. */
    shownSpace: () -> String?,
    onShowSpace: (String) -> Unit,
    /** A space was deleted or left, and another is to show if it was the one shown. */
    onSpaceRemoved: (removed: String, next: String) -> Unit,
    organizations: Organizations,
    /** Where a model can be shared from. */
    providers: ProviderRepository,
    /** The models of one space, for the settings it has of its own. */
    spaceModels: (CoroutineScope) -> SpaceModelsViewModel,
    catalogIn: suspend (spaceId: String) -> ModelCatalog?,
    onArtifacts: () -> Unit,
): Map<SettingsPage, SettingsArea> {
    val memorySettings = viewModel(key = "memory-settings") {
        MemorySettingsViewModel(
            spaces = { store.state.value.list.spaces.map { MemorySpace(it.spaceId, it.title) } },
            memoryIn = { space -> AppApiMemory(session.appTransport { space }) },
            provider = AppApiMemoryProvider(session.appTransport()),
        )
    }
    val approvals = viewModel(key = "approvals") { ApprovalsViewModel(AppApiApprovals(session.appTransport()), preferences) }
    val vault = viewModel(key = "vault") {
        VaultViewModel(AppApiVault(session.appTransport()), identity = { scope -> AccountDataViewModel(AppApiAccountData(session.appTransport()), session::signInAgain, openUrl = {}, scope) })
    }
    val activityLog = viewModel(key = "activity-log") { ActivityLogViewModel(AppApiActivityLog(session.appTransport())) }
    val speechSpeed = LocalSpeechSpeed.current
    val voice = viewModel(key = "voice-settings") {
        val transport = session.appTransport()
        VoiceSettingsViewModel(VoiceApi(transport), { ReadAloud(ChatApi(transport), it, speechSpeed::value) }, onChanged = { session.consent.forget() })
    }
    val spaceParts = remember(routes) { SpaceParts(routes) }
    val spacesModel = viewModel(key = "spaces-settings-${spaceParts.hashCode()}") {
        SpacesViewModel(
            store, shown = shownSpace, onShow = onShowSpace,
            onRemoved = onSpaceRemoved,
            ownSettings = { scope ->
                SpaceOwnSettings(
                    store.spaces,
                    vaultOf = { id ->
                        val bots = { store.state.value.list.spaces.firstOrNull { it.spaceId == id }?.rows.orEmpty().filter { it.kind == ChatRow.Kind.BOT }.map { VaultBot(it.id, it.name, it.color, id) } }
                        VaultViewModel(
                            AppApiVault(session.appTransport { id }, bots),
                            identity = { AccountDataViewModel(AppApiAccountData(session.appTransport()), session::signInAgain, openUrl = {}, it) }, scope = scope,
                        )
                    },
                    memoryOf = { id -> MemorySettingsViewModel({ emptyList() }, { AppApiMemory(session.appTransport { id }) }, AppApiMemoryProvider(session.appTransport { id }, ofSpace = true), scope) },
                    scope, spaceParts,
                    areasOf = { id, setting ->
                        val transport = session.appTransport { id }
                        when (setting) {
                            SpacesApi.OWN_MODELS -> SpaceModelsArea(AppApiProviderRepository(transport, currentClientKind().removeSuffix("-native"), ofSpace = true), spaceModels(scope), id, scope)
                            SpacesApi.OWN_APPROVALS -> ApprovalsArea(ApprovalsViewModel(AppApiApprovals(transport, ofSpace = true), preferences, scope))
                            SpacesApi.OWN_VOICE -> VoiceArea(VoiceSettingsViewModel(VoiceApi(transport, ofSpace = true), { ReadAloud(ChatApi(transport), it, speechSpeed::value) }, onChanged = { session.consent.forget() }, scope), speechSpeed)
                            else -> null
                        }
                    },
                )
            },
            parts = spaceParts,
            catalogOf = { id -> catalogIn(id) },
        )
    }
    val organization by organizations.state.collectAsStateWithLifecycle()
    val parts = remember(routes) { OrganizationParts(routes) }
    val organizationModel = if (!parts.any) null else viewModel(key = "organization-${parts.hashCode()}") {
        OrganizationSettings(OrganizationsApi(session.appTransport()), organizations, parts, loadOffers = { providers.load().getOrNull()?.offers })
    }
    // Only an owner or admin is told what the organization's bots keep.
    val administered = organization.active?.takeIf { it.administers && ServerRoute.STORAGE_USAGE in routes }?.id
    val storage = administered?.let { id -> viewModel(key = "storage-$id") { StorageViewModel({ session.appTransport().storageUsage(id) }) } }
    val showArtifacts by rememberUpdatedState(onArtifacts)
    val lookOf: (String) -> String? = remember(store) { { id -> store.state.value.list.botRow(id)?.color } }
    val updates = LocalAppUpdates.current
    return remember(voice, routes, memorySettings, approvals, vault, activityLog, accountModel, spacesModel, updates, computers, more, organizationModel, organization.active == null, storage) {
        buildMap<SettingsPage, SettingsArea> {
            if (ServerRoute.APPROVAL_RULES in routes) put(SettingsPage.APPROVALS, ApprovalsArea(approvals))
            if (ServerRoute.VAULT in routes) put(SettingsPage.VAULT, VaultArea(vault, accountModel))
            if (ServerRoute.RENAME_SPACE in routes) put(SettingsPage.SPACES, SpacesArea(spacesModel, accountModel))
            if (ServerRoute.MEMORY in routes) put(SettingsPage.MEMORY, MemorySettingsArea(memorySettings))
            if (ServerRoute.VOICE_SETTINGS in routes) put(SettingsPage.VOICE, VoiceArea(voice, speechSpeed))
            if (computers != null && (ServerRoute.PAIR_COMPUTER in routes || ServerRoute.PAIRED_DEVICES in routes || ServerRoute.CLOUD_COMPUTERS in routes)) put(SettingsPage.COMPUTERS, computers)
            if (ServerRoute.ACTIVITY_LOG in routes) put(SettingsPage.ACTIVITY_LOG, ActivityLogArea(activityLog))
            if (organizationModel != null && organization.active != null) put(SettingsPage.ORGANIZATION, OrganizationArea(organizationModel, lookOf))
            if (storage != null) put(SettingsPage.STORAGE, StorageArea(storage, { showArtifacts() }, lookOf))
            if (updates != null) put(SettingsPage.UPDATES, UpdatesArea(updates))
            putAll(more)
        }
    }
}

/** The person's devices and the hosted computers of the space that shows; null where the server gives neither. */
@Composable
internal fun rememberDeviceSettings(session: SessionManager, routes: Set<ServerRoute>, shownSpace: () -> String?): DeviceSettings? {
    val devices = ServerRoute.PAIRED_DEVICES in routes
    val cloud = ServerRoute.CLOUD_COMPUTERS in routes
    if (!devices && !cloud) return null
    val space by rememberUpdatedState(shownSpace)
    val bots = ServerRoute.DEVICE_BOT_ACCESS in routes
    return viewModel(key = "device-settings-$devices-$cloud-$bots") {
        DeviceSettings(
            ComputersStore(if (devices) PairedDevicesApi(session.appTransport()) else null, bots) {
                if (cloud) space()?.let { id -> CloudComputersApi(session.appTransport { id }, id) } else null
            },
            devices, cloud, bots,
        )
    }
}
