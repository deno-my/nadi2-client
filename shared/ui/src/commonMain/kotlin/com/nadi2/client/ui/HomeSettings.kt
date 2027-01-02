package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.core.currentClientKind
import com.nadi2.client.core.getOrNull
import com.nadi2.client.core.map
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.affiliate.AppApiAffiliate
import com.nadi2.client.data.approvals.AppApiApprovals
import com.nadi2.client.data.audit.AppApiActivityLog
import com.nadi2.client.data.auth.AppApiAccountData
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.memory.AppApiMemory
import com.nadi2.client.data.memory.AppApiMemoryProvider
import com.nadi2.client.data.memory.MemoryOwner
import com.nadi2.client.data.models.AppApiProviderRepository
import com.nadi2.client.data.models.ProviderRepository
import com.nadi2.client.data.onboarding.AppApiOnboarding
import com.nadi2.client.data.organizations.OrganizationsApi
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.spaces.SpacesApi
import com.nadi2.client.data.storage.storageUsage
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.vault.AppApiVault
import com.nadi2.client.data.vault.VaultBot
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.ui.affiliate.AffiliateArea
import com.nadi2.client.ui.affiliate.AffiliateViewModel
import com.nadi2.client.ui.affiliate.Payouts
import com.nadi2.client.ui.approvals.ApprovalsArea
import com.nadi2.client.ui.approvals.ApprovalsViewModel
import com.nadi2.client.ui.audit.ActivityLogArea
import com.nadi2.client.ui.audit.ActivityLogViewModel
import com.nadi2.client.ui.computers.ComputersArea
import com.nadi2.client.ui.memory.MemoryProviderArea
import com.nadi2.client.ui.memory.MemorySettingsViewModel
import com.nadi2.client.ui.memory.MemoryViewModel
import com.nadi2.client.ui.organization.OrganizationArea
import com.nadi2.client.ui.organization.OrganizationParts
import com.nadi2.client.ui.organization.OrganizationSettings
import com.nadi2.client.ui.spaces.Organizations
import com.nadi2.client.ui.spaces.SpaceModelsArea
import com.nadi2.client.ui.spaces.SpaceOwnSettings
import com.nadi2.client.ui.spaces.SpaceParts
import com.nadi2.client.ui.spaces.SpaceSettingsViewModel
import com.nadi2.client.ui.speech.LocalSpeechSpeed
import com.nadi2.client.ui.speech.ReadAloud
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
    organizations: Organizations,
    /** Null while it is not known whose are in doubt, so that none is made a second time. */
    payouts: Payouts?,
    /** Where a model can be shared from. */
    providers: ProviderRepository,
    onArtifacts: () -> Unit,
    /** Shows the plans to choose from. */
    onPlans: () -> Unit,
    /** What shows the credit is out of date. */
    onCreditAdded: () -> Unit,
    /** Settings is open. */
    open: Boolean,
): Map<SettingsPage, SettingsArea> {
    val memoryProvider = viewModel(key = "memory-settings") { MemorySettingsViewModel(AppApiMemoryProvider(session.appTransport())) }
    // The section is only there where the server has providers to choose from.
    if (open && ServerRoute.MEMORY in routes) LaunchedEffect(memoryProvider) { memoryProvider.loadProvider() }
    val memory by memoryProvider.state.collectAsStateWithLifecycle()
    val provides = memory.config != null || !memory.options.isNullOrEmpty()
    val approvals = viewModel(key = "approvals") { ApprovalsViewModel(AppApiApprovals(session.appTransport()), preferences) }
    val vault = viewModel(key = "vault") {
        VaultViewModel(AppApiVault(session.appTransport()), identity = { scope -> AccountDataViewModel(AppApiAccountData(session.appTransport()), session::signInAgain, openUrl = {}, scope) })
    }
    val activityLog = viewModel(key = "activity-log") { ActivityLogViewModel(AppApiActivityLog(session.appTransport())) }
    val speechSpeed = LocalSpeechSpeed.current
    val voice = viewModel(key = "voice-settings") {
        val transport = session.appTransport()
        VoiceSettingsViewModel(VoiceApi(transport), { ReadAloud(ChatApi(transport), it, speechSpeed::value) }, onChanged = session::voiceChanged)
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
    val showPlans by rememberUpdatedState(onPlans)
    val creditAdded by rememberUpdatedState(onCreditAdded)
    // Each organization has an owner's page of its own, and what is asked there stays in it whatever is chosen next.
    // Before it is known which one shows there is no page, so that a form never changes under what it sent.
    val unknown = organization.active == null && ServerRoute.CREATE_ORGANIZATION in routes
    val affiliate = if (ServerRoute.AFFILIATE !in routes || unknown || payouts == null) null else organization.active.let { of ->
        viewModel(key = "affiliate-${of?.id}") {
            val transport = session.appTransport { of?.home }
            val api = AppApiAffiliate(transport)
            AffiliateViewModel(api, AppApiOnboarding(transport)::plan, onCreditAdded = { creditAdded() }, forms = payouts.of(of?.id) { api })
        }
    }
    if (affiliate != null) LaunchedEffect(affiliate, open) { affiliate.check() }
    val has = affiliate?.state?.collectAsStateWithLifecycle()?.value?.offered == true
    // Whose the payouts are is known before there is a page to make one on, as the session may end at any time.
    val offered = has && payouts?.owner != null
    if (has && payouts != null) LaunchedEffect(payouts) { payouts.know { session.appApi().me().getOrNull()?.userId } }
    val lookOf: (String) -> String? = remember(store) { { id -> store.state.value.list.botRow(id)?.color } }
    val updates = LocalAppUpdates.current
    return remember(voice, routes, memoryProvider, provides, approvals, vault, activityLog, accountModel, updates, computers, more, organizationModel, organization.active == null, storage, affiliate, offered) {
        buildMap<SettingsPage, SettingsArea> {
            if (ServerRoute.APPROVAL_RULES in routes) put(SettingsPage.APPROVALS, ApprovalsArea(approvals))
            if (ServerRoute.VAULT in routes) put(SettingsPage.VAULT, VaultArea(vault, accountModel))
            if (provides && ServerRoute.MEMORY in routes) put(SettingsPage.MEMORY, MemoryProviderArea(memoryProvider))
            if (ServerRoute.VOICE_SETTINGS in routes) put(SettingsPage.VOICE, VoiceArea(voice, speechSpeed))
            if (computers != null && (ServerRoute.PAIR_COMPUTER in routes || ServerRoute.PAIRED_DEVICES in routes)) put(SettingsPage.COMPUTERS, computers)
            if (ServerRoute.ACTIVITY_LOG in routes) put(SettingsPage.ACTIVITY_LOG, ActivityLogArea(activityLog))
            if (organizationModel != null && organization.active != null) put(SettingsPage.ORGANIZATION, OrganizationArea(organizationModel, lookOf, onPlans = { showPlans() }))
            if (affiliate != null && offered) put(SettingsPage.AFFILIATE, AffiliateArea(affiliate))
            if (storage != null) put(SettingsPage.STORAGE, StorageArea(storage, { showArtifacts() }, lookOf))
            if (updates != null) put(SettingsPage.UPDATES, UpdatesArea(updates))
            putAll(more)
        }
    }
}

/** The settings of the Space that shows, apart from the account's: each part asks for that Space alone. */
@Composable
internal fun rememberSpaceSettings(
    session: SessionManager,
    store: ChatListStore,
    preferences: LocalPreferences,
    routes: Set<ServerRoute>,
    /** A space was deleted or left, and another is to show if it was the one shown. */
    onSpaceRemoved: (removed: String, next: String) -> Unit,
    /** The models of one space, for the settings it has of its own. */
    spaceModels: (CoroutineScope) -> SpaceModelsViewModel,
    catalogIn: suspend (spaceId: String) -> ModelCatalog?,
): SpaceSettingsViewModel {
    val speechSpeed = LocalSpeechSpeed.current
    val spaceParts = remember(routes) { SpaceParts(routes) }
    return viewModel(key = "space-settings-${routes.hashCode()}") {
        val areas = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        SpaceSettingsViewModel(
            store,
            onRemoved = onSpaceRemoved,
            ownSettings = if (ServerRoute.RENAME_SPACE !in routes) null else { scope ->
                SpaceOwnSettings(
                    store.spaces,
                    vaultOf = { id ->
                        val bots = { store.state.value.list.spaces.firstOrNull { it.spaceId == id }?.rows.orEmpty().filter { it.kind == ChatRow.Kind.BOT }.map { VaultBot(it.id, it.name, it.color, id) } }
                        VaultViewModel(
                            AppApiVault(session.appTransport { id }, bots),
                            identity = { AccountDataViewModel(AppApiAccountData(session.appTransport()), session::signInAgain, openUrl = {}, it) }, scope = scope,
                        )
                    },
                    memoryOf = { id -> MemorySettingsViewModel(AppApiMemoryProvider(session.appTransport { id }, ofSpace = true), scope) },
                    scope, spaceParts,
                    areasOf = { id, setting ->
                        val transport = session.appTransport { id }
                        when (setting) {
                            SpacesApi.OWN_MODELS -> SpaceModelsArea(AppApiProviderRepository(transport, currentClientKind().removeSuffix("-native"), ofSpace = true), spaceModels(scope), id, scope)
                            SpacesApi.OWN_APPROVALS -> ApprovalsArea(ApprovalsViewModel(AppApiApprovals(transport, ofSpace = true), preferences, scope))
                            SpacesApi.OWN_VOICE -> VoiceArea(VoiceSettingsViewModel(VoiceApi(transport, ofSpace = true), { ReadAloud(ChatApi(transport), it, speechSpeed::value) }, onChanged = session::voiceChanged, scope), speechSpeed)
                            else -> null
                        }
                    },
                )
            },
            parts = spaceParts,
            catalogOf = { id -> catalogIn(id) },
            memoryOf = if (ServerRoute.MEMORY in routes) ({ id -> MemoryViewModel(AppApiMemory(session.appTransport { id }), MemoryOwner.SPACE, null, areas) }) else null,
            computersOf = if (ServerRoute.CLOUD_COMPUTERS in routes) ({ id ->
                DeviceSettings(ComputersStore(null, false) { CloudComputersApi(session.appTransport { id }, id) }, showsDevices = false, showsCloud = true, canSetBots = false, areas)
            }) else null,
            scope = areas,
        )
    }
}

/** The person's devices; null where the server does not give them. */
@Composable
internal fun rememberDeviceSettings(session: SessionManager, routes: Set<ServerRoute>): DeviceSettings? {
    if (ServerRoute.PAIRED_DEVICES !in routes) return null
    val bots = ServerRoute.DEVICE_BOT_ACCESS in routes
    return viewModel(key = "device-settings-$bots") {
        DeviceSettings(ComputersStore(PairedDevicesApi(session.appTransport()), bots) { null }, showsDevices = true, showsCloud = false, bots)
    }
}
