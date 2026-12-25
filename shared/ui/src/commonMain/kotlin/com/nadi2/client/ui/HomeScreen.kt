package com.nadi2.client.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.api.app.PreferencesUpdateRequest
import com.nadi2.client.api.downloadFile
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.currentClientKind
import com.nadi2.client.core.getOrNull
import com.nadi2.client.core.map
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.approvals.AppApiApprovals
import com.nadi2.client.data.apps.AppLogos
import com.nadi2.client.data.apps.AppsApi
import com.nadi2.client.data.apps.AppsStore
import com.nadi2.client.data.artifacts.Artifact
import com.nadi2.client.data.artifacts.ArtifactsApi
import com.nadi2.client.data.audit.AppApiActivityLog
import com.nadi2.client.data.auth.AiSharingApi
import com.nadi2.client.data.auth.AppApiAccountAccess
import com.nadi2.client.data.auth.AppApiAccountData
import com.nadi2.client.data.auth.AppApiAccountSettings
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SocialProvider
import com.nadi2.client.data.auth.SocialSignIn
import com.nadi2.client.data.billing.AppApiBilling
import com.nadi2.client.data.billing.Referral
import com.nadi2.client.data.billing.creditBalance
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.bots.ArchivedBot
import com.nadi2.client.data.bots.AvatarDesigner
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.BotTemplatesApi
import com.nadi2.client.data.bots.BotTemplatesStore
import com.nadi2.client.data.bots.TemplateBot
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSearch
import com.nadi2.client.data.chats.SearchTarget
import com.nadi2.client.data.chats.SpaceOrganization
import com.nadi2.client.data.links.LinkPreference
import com.nadi2.client.data.links.TrustedLinks
import com.nadi2.client.data.memory.AppApiMemory
import com.nadi2.client.data.memory.AppApiMemoryProvider
import com.nadi2.client.data.models.AppApiModelRoles
import com.nadi2.client.data.models.AppApiProviderRepository
import com.nadi2.client.data.models.OwnModel
import com.nadi2.client.data.models.OwnModelsReader
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.onboarding.AppApiOnboarding
import com.nadi2.client.data.onboarding.FirstStep
import com.nadi2.client.data.onboarding.checklist
import com.nadi2.client.data.links.AppLink
import com.nadi2.client.data.links.AppPlace
import com.nadi2.client.data.pages.readPage
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.serverRoutes
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.data.settings.ListDensity
import com.nadi2.client.data.spaces.InviteLink
import com.nadi2.client.data.spaces.InviteLinksApi
import com.nadi2.client.data.thread.AttachmentLimits
import com.nadi2.client.data.thread.ChatApi
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.HelperStatus
import com.nadi2.client.data.thread.LiveHelper
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.PinsStore
import com.nadi2.client.data.thread.SideChatsStore
import com.nadi2.client.data.thread.SlashAction
import com.nadi2.client.data.thread.SpaceFiles
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ThreadStores
import com.nadi2.client.data.thread.appApiFileUploader
import com.nadi2.client.data.thread.sideChatStart
import com.nadi2.client.data.vault.AppApiVault
import com.nadi2.client.data.vault.VaultBot
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.ui.approvals.ApprovalsArea
import com.nadi2.client.ui.approvals.ApprovalsViewModel
import com.nadi2.client.ui.apps.AppCards
import com.nadi2.client.ui.apps.AppConnectPage
import com.nadi2.client.ui.apps.AppLogoPainters
import com.nadi2.client.ui.apps.AppsTab
import com.nadi2.client.ui.apps.ConnectPages
import com.nadi2.client.ui.apps.loopbackReturn
import com.nadi2.client.ui.apps.AppsViewModel
import com.nadi2.client.ui.apps.LocalAppCards
import com.nadi2.client.ui.apps.LocalAppLogos
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.apps.PhoneAppCategoryPage
import com.nadi2.client.ui.apps.PhoneAppConnectPage
import com.nadi2.client.ui.apps.PhoneAppPage
import com.nadi2.client.ui.apps.appSignInMode
import com.nadi2.client.ui.apps.toastText
import com.nadi2.client.ui.artifacts.ArtifactBots
import com.nadi2.client.ui.artifacts.ArtifactNotice
import com.nadi2.client.ui.artifacts.ArtifactsPage
import com.nadi2.client.ui.artifacts.ArtifactsViewModel
import com.nadi2.client.ui.artifacts.PhoneArtifactViewer
import com.nadi2.client.ui.artifacts.PhoneArtifactsContent
import com.nadi2.client.ui.artifacts.PhoneBotArtifactsPage
import com.nadi2.client.ui.audit.ActivityLogArea
import com.nadi2.client.ui.audit.ActivityLogViewModel
import com.nadi2.client.ui.cards.CardPlace
import com.nadi2.client.ui.cards.ChatCards
import com.nadi2.client.ui.cards.HelperActions
import com.nadi2.client.ui.cards.HelperPane
import com.nadi2.client.ui.cards.NewRoutine
import com.nadi2.client.ui.cards.OpenHelper
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.ListOffline
import com.nadi2.client.ui.components.LocalListOffline
import com.nadi2.client.ui.components.LocalTextSelecting
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.ServerUnreachable
import com.nadi2.client.ui.components.TextSelecting
import com.nadi2.client.ui.components.cannotReach
import com.nadi2.client.ui.components.endsTextSelection
import com.nadi2.client.ui.computers.ComputerAsker
import com.nadi2.client.ui.computers.ComputersArea
import com.nadi2.client.ui.computers.LocalBotComputer
import com.nadi2.client.ui.drawings.LocalMessageDrawings
import com.nadi2.client.ui.drawings.MessageDrawings
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.ImageViewerHost
import com.nadi2.client.ui.files.ImageViewerLayer
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.LocalImageViewerHost
import com.nadi2.client.ui.files.platformFileCacheDisk
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.memory.MemorySettingsArea
import com.nadi2.client.ui.memory.MemorySettingsViewModel
import com.nadi2.client.ui.memory.MemorySpace
import com.nadi2.client.ui.pages.ChatPagePreviews
import com.nadi2.client.ui.pages.ChatWidthBesidePage
import com.nadi2.client.ui.pages.CoversNativeViews
import com.nadi2.client.ui.pages.LayersOverNativeViews
import com.nadi2.client.ui.pages.LocalAllPagePreviews
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.pages.LocalPageHost
import com.nadi2.client.ui.pages.LocalPagePreviews
import com.nadi2.client.ui.pages.PageContent
import com.nadi2.client.ui.pages.PageHost
import com.nadi2.client.ui.pages.PhonePageBar
import com.nadi2.client.ui.pages.PageMinWidth
import com.nadi2.client.ui.pages.PagePanel
import com.nadi2.client.ui.pages.PagePreviews
import com.nadi2.client.ui.pages.PageReads
import com.nadi2.client.ui.pages.PageRequest
import com.nadi2.client.ui.pages.rememberHiddenWebs
import com.nadi2.client.ui.pages.rememberPagePreviewRenderer
import com.nadi2.client.ui.photo.BotPhotos
import com.nadi2.client.ui.photo.LocalBotPhotos
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_model
import com.nadi2.client.ui.resources.chat_bot_profile
import com.nadi2.client.ui.resources.home_chats
import com.nadi2.client.ui.resources.home_choose_chat
import com.nadi2.client.ui.resources.home_new_bot
import com.nadi2.client.ui.resources.home_no_chats
import com.nadi2.client.ui.resources.home_no_chats_body
import com.nadi2.client.ui.resources.home_offline
import com.nadi2.client.ui.resources.rail_artifacts
import com.nadi2.client.ui.resources.rail_connect
import com.nadi2.client.ui.resources.rail_usage
import com.nadi2.client.ui.resources.settings_close
import com.nadi2.client.ui.resources.settings_style_request
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.resources.templates_add_from
import com.nadi2.client.ui.spaces.JoinQuestion
import com.nadi2.client.ui.spaces.Organizations
import com.nadi2.client.ui.spaces.SpaceOwnSettings
import com.nadi2.client.ui.spaces.SwitchFailed
import com.nadi2.client.ui.speech.Dictation
import com.nadi2.client.ui.speech.LocalSpeechSpeed
import com.nadi2.client.ui.speech.LocalVoiceRecorder
import com.nadi2.client.ui.speech.ReadAloud
import com.nadi2.client.ui.speech.ReadNewReplies
import com.nadi2.client.ui.speech.SpeechSpeed
import com.nadi2.client.ui.speech.recordingAvailable
import com.nadi2.client.ui.speech.speechPlaybackAvailable
import com.nadi2.client.ui.templates.BotTemplatesFlow
import com.nadi2.client.ui.templates.BotTemplatesViewModel
import com.nadi2.client.ui.spaces.SpacesArea
import com.nadi2.client.ui.spaces.SpacesViewModel
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.updates.LocalAppUpdates
import com.nadi2.client.ui.updates.UpdatesArea
import com.nadi2.client.ui.vault.VaultArea
import com.nadi2.client.ui.vault.VaultViewModel
import com.nadi2.client.ui.video.LocalVideoHost
import com.nadi2.client.ui.video.VideoHost
import com.nadi2.client.ui.video.VideoLayer
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonObject
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The places of the signed-in home: a computer's icon bar has them all. On a phone Settings is a
 * sheet over the chat list.
 */
enum class Destination(val title: StringResource) {
    CHATS(Res.string.home_chats),
    ARTIFACTS(Res.string.rail_artifacts),
    USAGE(Res.string.rail_usage),
    CONNECT(Res.string.rail_connect),
    SETTINGS(Res.string.settings_title),
    ;

    /** On a computer, has a second sidebar beside the icon bar: the chat list, or the pages of Usage or Settings. */
    val hasSecondSidebar: Boolean get() = this == CHATS || this == USAGE || this == SETTINGS
}

/**
 * The signed-in home. On a phone the chat list fills the screen, and a chat slides in over
 * it ([PhonePages]); Settings is a sheet ([PhoneSettingsSheet]). A wide window is grey with rounded panels on it:
 * a strip runs across the top (the sidebar button, the open chat's name, the profile button; in
 * Settings only a close button), the icon bar sits at the left under it and always stays, beside
 * it a second sidebar follows the chosen place (the chat list for Bots, which can collapse; the
 * sections for Settings), and the open chat or page fills the rest.
 */
@Composable
fun HomeScreen(
    session: SessionManager,
    signedIn: SessionState.SignedIn,
    /** The theme and language chosen in Settings. */
    settings: AppSettingsStore = remember { AppSettingsStore(InMemoryLocalPreferences(), null) },
    initialDestination: Destination = Destination.CHATS,
    /** What the wide layout shows beside the chat list; the empty pane when null. The chat screen plugs in here. */
    chatPane: (@Composable () -> Unit)? = null,
    /** The name and avatar the top strip shows over [chatPane]. */
    chatPaneHeader: ChatHeader? = null,
    /** Where the wide layout's open or collapsed chat list is remembered between launches. */
    preferences: LocalPreferences = remember { InMemoryLocalPreferences() },
    /** Where the home starts: a bot's chat (by bot id), its profile beside it, or the New bot form. */
    start: HomeStart = HomeStart(),
    /** System notifications for chat news while the app is in the background. */
    notifications: AppNotifications = AppNotifications.None,
    /** Menu commands and shortcuts from the platform shell. */
    commands: AppCommands = remember { AppCommands() },
    /** Where this app sells a plan. */
    sale: PlanSale = PlanSale.None,
    /** Goes up when a store purchase arrived by itself, which may have started the plan. */
    purchases: Int = 0,
    /** Google's own sign-in on this device, to link it to the account. */
    social: SocialSignIn = SocialSignIn.None,
) {
    val scope = rememberCoroutineScope()
    val organizations = remember(signedIn) { Organizations(session, preferences, scope) }
    val organization by organizations.state.collectAsStateWithLifecycle()
    LaunchedEffect(organizations) { organizations.load() }
    // The server sends this session's news to the device from here on, also while the app is closed.
    LaunchedEffect(signedIn, notifications) { notifications.push?.register(session.appApi()) }
    DisposableEffect(organizations) {
        onDispose {
            session.actIn(null)
            if (session.state.value !is SessionState.SignedIn) organizations.forget()
        }
    }
    // What waits in the composers outlives a look into another organization.
    val drafts = remember(signedIn) { ChatDrafts(scope) { row -> appApiFileUploader(session.appTransport { row.spaceId }) } }
    // Signed out, nothing more is sent.
    DisposableEffect(drafts) { onDispose { drafts.stores.close() } }
    val switched = organization.turn > 0
    key(organization.turn) {
        OrganizationHome(
            session, signedIn, organizations, drafts, settings, if (switched) Destination.CHATS else initialDestination, chatPane, chatPaneHeader, preferences,
            if (switched) HomeStart(found = organization.target) else start, notifications, commands, sale, purchases, social,
        )
    }
    SwitchFailed(organizations, organization)
}

/** The home in one organization. Another starts it over, so that nothing read in one shows in the other. */
@Composable
private fun OrganizationHome(
    session: SessionManager,
    signedIn: SessionState.SignedIn,
    organizations: Organizations,
    drafts: ChatDrafts,
    settings: AppSettingsStore,
    initialDestination: Destination,
    chatPane: (@Composable () -> Unit)?,
    chatPaneHeader: ChatHeader?,
    preferences: LocalPreferences,
    start: HomeStart,
    notifications: AppNotifications,
    commands: AppCommands,
    sale: PlanSale,
    purchases: Int,
    social: SocialSignIn,
) {
    // View models live as long as this signed-in session: signing out clears them.
    val owner = remember(signedIn) {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(owner) {
        onDispose { owner.viewModelStore.clear() }
    }
    // Bot photos are read with this session's token, and kept while it lasts.
    val photos = remember(signedIn) {
        val transport = session.appTransport()
        BotPhotos(transport::bytes)
    }
    // Chat files are read with this session's token and kept on disk by id; signing out empties the store.
    val chatFiles = remember(signedIn) {
        val transport = session.appTransport()
        platformFileCacheDisk()?.let { disk ->
            ChatFiles(
                ChatFileCache(disk, { id, source, onChunk ->
                    when (source) {
                        is SpaceFiles -> source.api.download(id, onChunk)
                        is ChatTarget -> transport.downloadFile(id, source.botId, source.groupId, onChunk = onChunk)
                        null -> Nadi2Result.Failure(Nadi2Error.Unexpected(AppMessages.FILE_CANNOT_OPEN))
                    }
                }),
            )
        }
    }
    DisposableEffect(chatFiles) {
        onDispose { if (session.state.value !is SessionState.SignedIn) chatFiles?.clear() }
    }
    val viewer = remember(signedIn) { ImageViewerHost() }
    val videos = remember(signedIn) { VideoHost() }
    val pageReads = remember(signedIn) { PageReads { request -> readPage(session.appTransport { request.spaceId }, request.pageId) } }
    val pages = remember(pageReads) { PageHost(pageReads) }
    val previewRenderer = rememberPagePreviewRenderer()
    val pagePreviews = remember(pageReads, previewRenderer) { previewRenderer?.let { PagePreviews(pageReads, it) } }
    val webs = rememberHiddenWebs()
    val drawingsScope = rememberCoroutineScope()
    val drawings = remember(webs) { webs?.let { MessageDrawings(it, drawingsScope) } }
    val menus = remember(signedIn) { MenuHost() }
    val connect = remember(signedIn) { ProviderConnect(AppApiProviderRepository(session.appTransport(), currentClientKind().removeSuffix("-native"))) }
    // App Connect: the person's apps and accounts, and the catalog's logos kept on disk.
    val appsScope = rememberCoroutineScope()
    val browser = LocalUriHandler.current
    val appCards = remember(signedIn) {
        val api = AppsApi(session.appTransport())
        val openPage = { url: String -> runCatching { browser.openUri(url) }.isSuccess }
        AppCards(AppsViewModel(AppsStore(api, appSignInMode(openPage)), appsScope, ConnectPages(openPage, loopbackReturn(openPage))))
    }
    val appSettings by settings.settings.collectAsStateWithLifecycle()
    val speechSpeed = remember { SpeechSpeed(preferences) }
    val appLogos = remember(signedIn) {
        AppLogoPainters(AppLogos(AppsApi(session.appTransport()), platformFileCacheDisk() ?: MemoryFileCacheDisk()))
    }
    CompositionLocalProvider(
        LocalViewModelStoreOwner provides owner,
        LocalBotPhotos provides photos,
        LocalChatFiles provides chatFiles,
        LocalImageViewerHost provides viewer,
        LocalVideoHost provides videos,
        LocalPageHost provides pages,
        LocalAllPagePreviews provides pagePreviews,
        LocalMessageDrawings provides drawings,
        LocalMenuHost provides menus,
        LocalProviderConnect provides connect,
        LocalAppCards provides appCards,
        LocalAppLogos provides appLogos,
        LocalChatChoices provides appSettings.chat,
        LocalSpeechSpeed provides speechSpeed,
        LocalThreadStores provides drafts.stores,
    ) {
        Box(Modifier.fillMaxSize()) {
            // While the viewer or a menu is open, a screen reader reads only that.
            Box(if (viewer.request != null || videos.request != null || menus.request != null) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) {
                HomeContent(session, signedIn, organizations, drafts, connect, settings, initialDestination, chatPane, chatPaneHeader, preferences, start, notifications, commands, sale, purchases, social)
            }
            if (pages.fullSize) FullSizePage(pages)
            ImageViewerLayer(viewer)
            VideoLayer(videos)
            MenuLayer(menus)
            if (viewer.request != null || videos.request != null || menus.request != null) CoversNativeViews()
        }
    }
}

@Composable
private fun HomeContent(
    session: SessionManager,
    signedIn: SessionState.SignedIn,
    organizations: Organizations,
    drafts: ChatDrafts,
    connect: ProviderConnect,
    settings: AppSettingsStore,
    initialDestination: Destination,
    chatPane: (@Composable () -> Unit)?,
    chatPaneHeader: ChatHeader?,
    preferences: LocalPreferences,
    start: HomeStart,
    notifications: AppNotifications,
    commands: AppCommands,
    sale: PlanSale,
    purchases: Int,
    social: SocialSignIn,
) {
    val scope = rememberCoroutineScope()
    val store = remember(signedIn) {
        ChatListStore({ space -> session.appTransport { space } }, scope, onSessionRefused = { session.onSessionRefused(signedIn.token) })
    }
    DisposableEffect(store) {
        store.start()
        onDispose { store.stop() }
    }
    AppInSight(store::left, store::returned) { scope.launch { store.reconnect() } }
    // The list hears first that the server is back, also for chats that are not open.
    LaunchedEffect(store, drafts) {
        store.state.map { it.live && !it.unreachable }.distinctUntilChanged().filter { it }.collect { drafts.stores.online() }
    }
    // What opens the bot that draws the others, once the rest of the home is there to open it in.
    val openDesigner = remember(signedIn) { arrayOfNulls<suspend (String) -> Boolean>(1) }
    val shownSpaceId = { preferences.string(SPACE_KEY) }
    val settingsModel = viewModel {
        SettingsViewModel(
            settings,
            server = signedIn.config.host,
            loadAccount = {
                val inSeveral = (session.appApi().organizationsList() as? Nadi2Result.Success)?.value?.organizations.orEmpty().size > 1
                val openLinks = LinkPreference(session.appTransport()).openAll()
                (session.appApi().me() as? Nadi2Result.Success)?.value?.let { Account(it.name, it.email, signedIn.config.host, pictureUrl = it.image, timeZone = it.timezone, language = it.locale, id = it.userId, chat = it.chatPreferences?.let { chat -> AccountChat(chat.composerModelPicker, chat.streamReplies, chat.notificationSounds, chat.unifiedInbox.takeIf { inSeveral }, openLinks) }) }
            },
            signOut = { session.signOut() },
            saveZone = { zone ->
                val saved = session.appApi().preferencesUpdate(PreferencesUpdateRequest(timezone = zone)) is Nadi2Result.Success
                if (saved) HomeNoticesViewModel.keep(preferences, TimeZone.currentSystemDefault().id, zone)
                saved
            },
            saveChat = { change ->
                change.openLinks?.let { LinkPreference(session.appTransport()).save(it) } ?: saveChatSwitches(session, change)
            },
            loadCustomStyle = {
                serverRoutes(session.appTransport())?.contains(ServerRoute.AVATAR_DESIGNER) == true &&
                    (AvatarDesigner(session.appTransport(spaceId = shownSpaceId)).available() as? Nadi2Result.Success)?.value == true
            },
            designBots = { request -> (AvatarDesigner(session.appTransport(spaceId = shownSpaceId)).create(request) as? Nadi2Result.Success)?.let { openDesigner[0]?.invoke(it.value) } == true },
            saveLanguage = { session.appApi().preferencesUpdate(PreferencesUpdateRequest(locale = it.tag)) is Nadi2Result.Success },
        )
    }
    val settingsState by settingsModel.state.collectAsStateWithLifecycle()
    val account = settingsState.account
    val browser = LocalUriHandler.current
    val accountModel = viewModel(key = "account") {
        // Changing the password starts the home over with a new token, so it opens where the person was.
        if (signedIn.passwordChanged) settingsModel.openPage(SettingsPage.ACCOUNT)
        AccountViewModel(
            AppApiAccountSettings(session.appTransport()),
            linkable = { session.signInOptions().getOrNull()?.let { it.providers intersect social.providers }.orEmpty() },
            ask = { provider ->
                when (val options = session.signInOptions()) {
                    is Nadi2Result.Failure -> options
                    is Nadi2Result.Success -> social.credential(provider, options.value)
                }
            },
            onNameChanged = settingsModel::readAccount,
            onPasswordChanged = session::onPasswordChanged,
            onDeleted = { session.onAccountDeleted(signedIn.token) },
            passwordChanged = signedIn.passwordChanged,
            access = AppApiAccountAccess(session.appTransport()),
            devicePasskeys = social.passkeys,
            dataApi = AppApiAccountData(session.appTransport()),
            askToSignIn = session::signInAgain,
            webUrl = signedIn.config.baseUrl.trimEnd('/'),
            sharing = { AiSharingViewModel(AiSharingApi(session.appTransport()), session.consent, it) },
            openUrl = { runCatching { browser.openUri(it) } },
        )
    }
    val noticesModel = viewModel {
        HomeNoticesViewModel(
            loadPerson = { session.appApi().me().map { NoticePerson(it.email, it.emailVerified, it.timezone) } },
            resendEmail = session::resendVerification,
            saveZone = { zone -> session.appApi().preferencesUpdate(PreferencesUpdateRequest(timezone = zone)).map { } },
            deviceZone = { TimeZone.currentSystemDefault().id },
            preferences = preferences,
            loadCredit = { session.appTransport().creditBalance().map { CreditStatus(it.balanceUsd, it.access, it.canManage == true, it.creditPurchasesEnabled) } },
            loadPlan = { AppApiOnboarding(session.appTransport()).plan() },
        )
    }
    val notices by noticesModel.state.collectAsStateWithLifecycle()
    val window = LocalWindowInfo.current
    LaunchedEffect(noticesModel) { snapshotFlow { window.isWindowFocused }.drop(1).collect {
        if (it) {
            noticesModel.returned()
            settingsModel.returned()
        }
    } }
    // Add credit, from the low credit notice or a chat's credit card: the billing page, asking how much at once.
    var addCreditAsked by remember { mutableStateOf(0) }
    val addCredit: () -> Unit = { addCreditAsked++ }
    val banner: @Composable () -> Unit = {
        Column {
            LowCreditBanner(notices, addCredit)
            EmailBanner(notices, noticesModel::resend, noticesModel::dismissEmail)
        }
    }
    val providers = viewModel(key = "providers") { ProvidersViewModel(connect.repository) }
    val state by store.state.collectAsStateWithLifecycle()
    val sidebar = viewModel { SidebarViewModel(preferences) }
    val sidebarState by sidebar.state.collectAsStateWithLifecycle()
    val splitWidths = viewModel { SplitWidthsViewModel(preferences) }
    val splitWidthsState by splitWidths.state.collectAsStateWithLifecycle()
    var destination by remember { mutableStateOf(if (signedIn.passwordChanged || signedIn.redeeming != null) Destination.SETTINGS else initialDestination) }
    var openChat by remember { mutableStateOf<ChatRow?>(null) }
    // The space whose chats show, kept between launches, and the chat left open in each of the others.
    var shownSpace by remember { mutableStateOf(preferences.string(SPACE_KEY)) }
    val leftOpen = remember { HashMap<String?, ChatRow?>() }
    // With the unified inbox on, its "All" tab is the one chosen until the person picks a space.
    var allChats by remember { mutableStateOf(organizations.state.value.turn == 0) }
    // Asked for each time, as commands are heard by a composition long past.
    fun spaceNow() = state.list.spaces.let { all -> all.firstOrNull { it.spaceId == shownSpace } ?: all.firstOrNull { it.isCurrent } ?: all.firstOrNull() }
    val space = spaceNow()
    val showSpace: (String?) -> Unit = { id ->
        val from = spaceNow()?.spaceId
        if (id != null && id != from) {
            leftOpen[from] = openChat
            openChat = leftOpen[id]
            shownSpace = id
            preferences.setString(SPACE_KEY, id)
            state.list.spaces.firstOrNull { it.spaceId == id }?.let(organizations::follow)
        }
    }
    // From the tabs: a space, or null for "All".
    val selectSpace: (String?) -> Unit = { id ->
        allChats = id == null
        showSpace(id)
    }
    // A chat opens in its own space.
    val openRow: (ChatRow) -> Unit = { row ->
        showSpace(row.spaceId)
        openChat = row
    }
    LaunchedEffect(openChat?.key) {
        openChat?.takeIf { it.kind == ChatRow.Kind.BOT }?.let { row -> (row.spaceId ?: space?.spaceId)?.let { preferences.setString(LAST_CHAT_KEY, "$it/${row.id}") } }
    }
    // Goes up when a chat was cleared, so the open one is read again.
    var cleared by remember { mutableStateOf(0) }
    // The bots of each space, as a change to a bot names its space.
    val botsIn = remember(signedIn) {
        val spaces = HashMap<String?, BotRepository>();
        { space: String? -> spaces.getOrPut(space) { AppApiBotRepository(session.appTransport { space }) } }
    }
    val spaceModels = viewModel(key = "space-models") {
        SpaceModelsViewModel(
            loadCatalog = { botsIn(it).models() },
            loadOwnModels = { space ->
                session.appApi { space }.botsList().map { bots ->
                    bots.filter { it.modelProvider != null && it.modelId != null && it.archivedAt == null }.map { OwnModelBot(it.id, it.name) }
                }
            },
            clearModel = { space, botId -> botsIn(space).saveModels(botId, BotModels(main = null)) },
            rolesIn = { space -> AppApiModelRoles(session.appTransport { space }) },
            onMainChanged = { for (space in store.state.value.list.spaces.map { it.spaceId } + null) botsIn(space).mainModelChanged() },
        )
    }
    // The place a bot's or a routine's own model is set, which needs what is remembered further down.
    val openOwnModel = remember { arrayOf<(OwnModel) -> Unit>({}) }
    val ownModels = viewModel(key = "own-models") {
        val reader = OwnModelsReader(
            spaces = { store.state.value.list.spaces.map { it.spaceId to it.title } },
            apiIn = { space -> session.appApi { space } },
            modelsIn = { space -> botsIn(space).models() },
        )
        OwnModelsViewModel(reader::read, onOpen = { openOwnModel[0](it) })
    }
    val billing = viewModel(key = "billing") {
        BillingViewModel(
            AppApiOnboarding(session.appTransport()),
            AppApiBilling(session.appTransport()),
            loadBalance = { session.appTransport().creditBalance().map { it.balanceUsd } },
            loadRoutes = { serverRoutes(session.appTransport()) },
            sale = sale,
            openUrl = { runCatching { browser.openUri(it) } },
            loadCatalog = { botsIn(spaceNow()?.spaceId).models().getOrNull() },
            address = AddressCheck(
                send = { session.sendSignInCode(settingsModel.state.value.account.email.orEmpty()) },
                verify = { code, redeeming -> session.verifyToRedeem(settingsModel.state.value.account.email.orEmpty(), code, redeeming) },
            ),
            signedInAs = { session.state.value to session.homeSpace.value },
        ).also { model ->
            // Verifying the address started the home over with a new token, so it goes on where the person was.
            signedIn.redeeming?.let {
                model.redeemOnOpening(it)
                settingsModel.openPage(SettingsPage.BILLING)
            }
        }
    }
    // Resubscribe, from a chat whose bots are paused.
    val openBilling: () -> Unit = {
        billing.back()
        settingsModel.openPage(SettingsPage.BILLING)
        destination = Destination.SETTINGS
    }
    LaunchedEffect(purchases) {
        if (purchases > 0) {
            billing.load()
            noticesModel.checkCredit()
        }
    }
    // Back at the chats, as from Billing after adding credit: the low credit notice may be out of date.
    var wasAway by remember { mutableStateOf(false) }
    LaunchedEffect(destination) {
        if (destination != Destination.CHATS) wasAway = true
        else if (wasAway) noticesModel.checkCredit()
    }
    LaunchedEffect(addCreditAsked) {
        if (addCreditAsked == 0) return@LaunchedEffect
        billing.askForCreditOnOpening()
        settingsModel.openPage(SettingsPage.BILLING)
        destination = Destination.SETTINGS
    }
    val usage = viewModel(key = "usage") {
        UsageViewModel(
            AppApiBilling(session.appTransport()),
            loadBalance = {
                val readable = ServerRoute.CREDIT_USAGE in serverRoutes(session.appTransport()).orEmpty() && AppApiOnboarding(session.appTransport()).plan().getOrNull()?.canManage == true
                if (readable) session.appTransport().creditBalance().getOrNull()?.balanceUsd else null
            },
            loadCatalog = { botsIn(spaceNow()?.spaceId).models().getOrNull() },
        )
    }
    val usageState by usage.state.collectAsStateWithLifecycle()
    LaunchedEffect(destination) { if (destination == Destination.USAGE) usage.open() }
    // How many files a message may carry and how large, as the server says; its defaults until it answers.
    LaunchedEffect(signedIn) {
        (session.appApi().me() as? Nadi2Result.Success)?.value?.let {
            drafts.limits = AttachmentLimits.of(it.maxUploadSizeBytes, it.maxAttachmentsPerMessage)
        }
    }
    // The bot whose profile is open (the inspector on a computer, a page on a phone), and the New bot form.
    var profileBot by remember { mutableStateOf(start.profileOfBot) }
    // The bot whose profile opens with its edit form, from the chat list's menu.
    var editBot by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(profileBot) { if (profileBot != editBot) editBot = null }
    // The Artifacts of the space that shows.
    val artifactsSpace = space?.spaceId
    val artifacts = viewModel(key = "artifacts-$artifactsSpace") { ArtifactsViewModel(ArtifactsApi(session.appTransport { artifactsSpace })) }
    val artifactBots = remember(space) { ArtifactBots(space?.rows.orEmpty().filter { it.kind == ChatRow.Kind.BOT }) }
    // App Connect, opened from the icon bar, the chat list, a bot's apps or a chat card.
    val appCards = LocalAppCards.current!!
    val apps = appCards.model
    val appsOpen by apps.open.collectAsState()
    val appsCategory by apps.category.collectAsState()
    // The unified inbox moves between organizations without starting over.
    val organization by organizations.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        snapshotFlow { organization.home }.drop(1).collect {
            noticesModel.checkCredit()
            apps.refresh()
        }
    }
    // App Connect goes back to where a phone opened it: Settings, or the chats.
    var connectFromSettings by remember { mutableStateOf(false) }
    val leaveConnect = { destination = if (connectFromSettings) Destination.SETTINGS else Destination.CHATS }
    val settingsScroll = rememberScrollState()
    LaunchedEffect(destination) {
        if (destination != Destination.CONNECT) {
            apps.forBot(null)
            connectFromSettings = false
        }
        if (destination != Destination.CONNECT && destination != Destination.SETTINGS) settingsScroll.scrollTo(0)
    }
    SideEffect {
        appCards.openApp = { appId ->
            apps.showTab(AppsTab.ALL)
            apps.open(appId)
            destination = Destination.CONNECT
        }
        appCards.openWeb = { botId -> runCatching { browser.openUri(signedIn.config.webChatUrl(botId)) } }
        appCards.botName = { botId -> state.list.botRow(botId)?.name }
    }
    // On a phone: the file open full screen, from the list it was opened in, and the bot whose files its profile opened.
    var phoneArtifact by remember { mutableStateOf<Pair<ArtifactsViewModel, Artifact>?>(null) }
    var botArtifacts by remember { mutableStateOf<String?>(null) }
    val openBotOfArtifact: (String) -> Unit = { botId ->
        phoneArtifact = null
        botArtifacts = null
        profileBot = null
        settingsModel.closePage()
        state.list.botRow(botId)?.let(openRow)
        destination = Destination.CHATS
    }
    var newBot by remember { mutableStateOf(start.newBot) }
    // The archived bots: their count ends the chat list, and the list replaces it when open.
    val archived = viewModel(key = "archived") {
        ArchivedBotsViewModel(botsIn, spaces = { store.state.value.list.spaces.map { it.spaceId }.ifEmpty { listOf(null) } })
    }
    val spaceIds = state.list.spaces.map { it.spaceId }
    LaunchedEffect(spaceIds) { if (spaceIds.size > 1) archived.load() }
    val archivedState by archived.state.collectAsStateWithLifecycle()
    var showArchived by remember { mutableStateOf(false) }
    // The archived bot whose chat is open to read (computer), and the chat to open once it is restored from there.
    var archivedOpen by remember { mutableStateOf<ArchivedBot?>(null) }
    var reopenAfterRestore by remember { mutableStateOf<ChatRow?>(null) }
    val openArchived: () -> Unit = {
        showArchived = true
        archivedOpen = null
        archived.load()
    }
    val closeArchived: () -> Unit = {
        showArchived = false
        archivedOpen = null
    }
    val onRestored: () -> Unit = {
        scope.launch { store.refresh() }
        reopenAfterRestore?.let {
            openRow(it)
            reopenAfterRestore = null
            closeArchived()
        }
    }
    // The bot whose profile opens with its routines, and the one of them to open.
    var routinesOf by remember { mutableStateOf<String?>(null) }
    var routineToOpen by remember { mutableStateOf<String?>(null) }
    // A message to show when its chat opens: the chat's key and the message.
    var jumpToMessage by remember { mutableStateOf<Pair<Any, String>?>(null) }
    val finder = remember { ChatSearch({ session.appTransport { it } }, organizations::spacesElsewhere, scope) { organizations.state.value.list.organizations.flatMapTo(HashSet()) { it.pausedSpaceIds } } }
    val openFoundRow: (SearchTarget, ChatRow?) -> Unit = { found, row ->
        if (row != null) {
            found.messageId?.let { jumpToMessage = row.key to it }
            openRow(row)
            destination = Destination.CHATS
            if (found.routineId != null) {
                routinesOf = row.id
                routineToOpen = found.routineId
                profileBot = row.id
            }
        } else if (state.list.spaces.none { it.spaceId == found.spaceId }) {
            organizations.enter(found.spaceId, found)
        }
    }
    val openFound: (SearchTarget) -> Unit = { openFoundRow(it, state.list.foundRow(it)) }
    var startFound by remember { mutableStateOf(start.found) }
    LaunchedEffect(state.list, startFound) {
        val found = startFound?.takeIf { state.list.foundRow(it) != null } ?: return@LaunchedEffect
        startFound = null
        openFound(found)
    }
    // The start chat opens once, as soon as the list has it.
    var startChatPending by remember { mutableStateOf(start.chatWithBot != null) }
    LaunchedEffect(state.list, startChatPending) {
        if (!startChatPending) return@LaunchedEffect
        state.list.botRow(start.chatWithBot ?: return@LaunchedEffect)?.let {
            openRow(it)
            startChatPending = false
        }
    }
    // An open profile follows the chat: another bot's chat shows that bot, a group closes it.
    LaunchedEffect(Unit) {
        snapshotFlow { openChat?.key }.drop(1).collect {
            if (profileBot != null) profileBot = openChat?.takeIf { it.kind == ChatRow.Kind.BOT }?.id
        }
    }
    // The open chat as the list now has it, so a rename or new colour shows at once.
    // The same row as before while nothing in it changed: news of another chat must not draw the open one again.
    val open = openChat?.let { o -> state.list.row(o.kind, o.id) ?: o }.let { remember(it) { it } }
    val unreadElsewhere = remember(state.list, space?.spaceId) {
        val now = Clock.System.now()
        state.list.spaces.filter { it.spaceId != space?.spaceId }.sumOf { it.unread(now) }
    }
    val pages = LocalPageHost.current
    // A computer has room for one thing beside the chat: the page or the profile.
    LaunchedEffect(pages?.request) { if (pages?.request != null) profileBot = null }
    LaunchedEffect(profileBot) { if (profileBot != null) pages?.close() }
    val routes = store.routes.collectAsState().value
    // The open chat's pinned messages: on a computer their button is in the window's top strip.
    var chatPins by remember { mutableStateOf<PinsStore?>(null) }
    val canReadPages = ServerRoute.READ_PAGE in routes
    // The routine a skill's card asked for, which its bot's profile opens.
    var newRoutine by remember { mutableStateOf<Pair<String, NewRoutine>?>(null) }
    var joining by remember { mutableStateOf<InviteLink?>(null) }
    val trusted = remember(routes) { TrustedLinks(session.appTransport(), routes) }
    // Kept, as everything in the chat is drawn again for new ones.
    val opensAll = account.chat?.openLinks == true
    val links = remember(signedIn, trusted, opensAll, routes) {
        ChatLinks(signedIn.config.baseUrl, trusted, openAll = opensAll, onInvite = { link: InviteLink -> joining = link }.takeIf { ServerRoute.PREVIEW_INVITE in routes })
    }
    val openVoice: (() -> Unit)? = if (ServerRoute.VOICE_SETTINGS in routes) ({
        settingsModel.openPage(SettingsPage.VOICE)
        destination = Destination.SETTINGS
    }) else null
    val selecting = remember { TextSelecting() }
    val askingLinks: @Composable (@Composable () -> Unit) -> Unit = { content ->
        CompositionLocalProvider(LocalChatLinks provides links, LocalOpenVoiceSettings provides openVoice, LocalTextSelecting provides selecting) { LinkPrompt(content) }
    }
    val chat: @Composable (ChatRow, Boolean) -> Unit = { row, wide ->
        askingLinks { key(cleared) { OpenChat(
            session, signedIn, row, wide,
            unreadElsewhere = unreadElsewhere,
            canReadPages = canReadPages,
            routes = routes,
            onPins = { chatPins = it },
            onOpenBot = { id -> state.list.botRow(id)?.let(openRow) },
            knownBots = state.list.botsOf(row.spaceId).let { remember(it) { it } },
            onAddCredit = if (notices.canAddCredit) addCredit else null,
            onResubscribe = if (notices.canManagePlan) openBilling else null,
            onConnectModel = {
                providers.toRoot()
                settingsModel.openPage(SettingsPage.MODELS)
                destination = Destination.SETTINGS
            },
            onSlashAction = { action ->
                when (action) {
                    SlashAction.CHAT_SETTINGS -> profileBot = row.id
                    SlashAction.USAGE -> if (wide) {
                        usage.turnTo(UsagePage.ACTIVITY)
                        destination = Destination.USAGE
                    } else {
                        settingsModel.openPage(SettingsPage.USAGE)
                        destination = Destination.SETTINGS
                    }
                    else -> {
                        settingsModel.openPage(SettingsPage.GENERAL)
                        destination = Destination.SETTINGS
                    }
                }
            },
            draft = drafts.of(row),
            sideDraft = { drafts.ofSide(row, it) },
            profileOpen = wide && profileBot != null,
            onSideChat = { if (wide) profileBot = null },
            onAddRoutine = { botId, routine ->
                newRoutine = botId to routine
                profileBot = botId
            },
            onOpenPlace = { botId, place ->
                when (place) {
                    CardPlace.Models, CardPlace.Approvals -> {
                        settingsModel.openPage(if (place == CardPlace.Models) SettingsPage.MODELS else SettingsPage.APPROVALS)
                        destination = Destination.SETTINGS
                    }
                    CardPlace.Routines, is CardPlace.Routine -> {
                        routinesOf = botId
                        routineToOpen = (place as? CardPlace.Routine)?.routineId
                        profileBot = botId
                    }
                    is CardPlace.Server -> {
                        destination = Destination.CONNECT
                        apps.state.value.accounts.firstOrNull { it.id == place.serverId }?.let(apps::openAccount)
                    }
                }
            },
            onBack = { openChat = null },
            onOpenProfile = if (row.kind == ChatRow.Kind.BOT) ({ profileBot = if (wide && profileBot == row.id) null else row.id }) else null,
            bots = botsIn(row.spaceId),
            commands = commands,
            jumpRequest = jumpToMessage?.takeIf { it.first == row.key }?.second,
            onJumpHandled = { jumpToMessage = null },
        ) } }
    }
    val onArchived: (String) -> Unit = { botId ->
        if (profileBot == botId) profileBot = null
        if (openChat?.kind == ChatRow.Kind.BOT && openChat?.id == botId) openChat = null
        scope.launch { store.refresh() }
        archived.load()
    }
    // The bot that "Delete Writer?" asks about.
    var deleting by remember { mutableStateOf<ChatRow?>(null) }
    // Its chat closes, as does the chat of a group deleted with it.
    val onDeleted: (String, Set<String>) -> Unit = { botId, groupIds ->
        deleting = null
        if (profileBot == botId) profileBot = null
        openChat?.let { if (if (it.kind == ChatRow.Kind.BOT) it.id == botId else it.id in groupIds) openChat = null }
        if (archivedOpen?.id == botId) archivedOpen = null
        scope.launch { store.refresh() }
        archived.onDeleted(botId)
    }
    val profile: @Composable (String, Boolean, Modifier) -> Unit = { botId, wide, modifier ->
        BotProfilePane(
            botsIn(state.list.botRow(botId)?.spaceId),
            botId,
            wide,
            onClose = { profileBot = null },
            onChanged = { scope.launch { store.refresh() } },
            onArchived = { onArchived(botId) },
            openEdit = editBot == botId,
            openRoutines = routinesOf == botId,
            openRoutine = routineToOpen,
            onRoutinesOpened = {
                routinesOf = null
                routineToOpen = null
            },
            newRoutine = newRoutine?.takeIf { it.first == botId }?.second,
            onNewRoutineOpened = { newRoutine = null },
            onEditOpened = { editBot = null },
            routineChanges = store.routineChanges,
            onOpenRun = { groupId, messageId ->
                val row = groupId?.let { state.list.row(ChatRow.Kind.GROUP, it) } ?: state.list.botRow(botId)
                if (row != null) {
                    jumpToMessage = row.key to messageId
                    openRow(row)
                    destination = Destination.CHATS
                    if (!wide) profileBot = null
                }
            },
            onOpenGroup = { groupId ->
                state.list.row(ChatRow.Kind.GROUP, groupId)?.let { row ->
                    openRow(row)
                    destination = Destination.CHATS
                    if (!wide) profileBot = null
                }
            },
            apps = apps,
            appBots = artifactBots.rows,
            onConnectAnotherApp = { name ->
                apps.showTab(AppsTab.ALL)
                destination = Destination.CONNECT
                apps.forBot(botId to name)
            },
            onOpenArtifacts = {
                if (wide) {
                    artifacts.showBot(botId)
                    destination = Destination.ARTIFACTS
                } else {
                    botArtifacts = botId
                }
            },
            routes = routes,
            readVoices = if (ServerRoute.VOICE_SETTINGS in routes) ({ VoiceApi(session.appTransport()).voices().getOrNull().orEmpty() }) else null,
            sharedSpace = state.list.spaces.firstOrNull { it.spaceId == state.list.botRow(botId)?.spaceId }?.shared != false,
            modifier = modifier,
        )
    }
    val openNewBot: () -> Unit = { newBot = true }
    // The bot templates, on a server that has them.
    var templatesOpen by remember { mutableStateOf(false) }
    val openTemplates: (() -> Unit)? = if (ServerRoute.BOT_TEMPLATES in routes) ({ templatesOpen = true }) else null
    // The menu command outlives the first composition, when the server's routes are not read yet.
    val currentOpenTemplates by rememberUpdatedState(openTemplates)
    val onCleared: (ChatRow) -> Unit = { if (openChat?.key == it.key) cleared++ }
    val searchFocus = remember { FocusRequester() }
    var focusSearch by remember { mutableStateOf(0) }
    val shell = LocalAppShell.current
    val photos = LocalBotPhotos.current
    DisposableEffect(shell, store) {
        shell.faceOf = { id -> store.state.value.list.botRow(id)?.let { row -> BotFace(id, row.color, row.logoAvatar, row.color?.let { photos?.image(it) }) } }
        onDispose { shell.clear() }
    }
    LaunchedEffect(shell, state.list) { shell.mutableRecentBots.value = recentBots(state.list.spaces.flatMap { space -> space.rows.map { if (it.spaceId == null) it.copy(spaceId = space.spaceId) else it } }, Clock.System.now()) }
    SideEffect { shell.busy = openChat?.let { open -> state.list.spaces.any { space -> space.rows.any { it.key == open.key && it.working } } } == true }
    // Chat news becomes a system notification, but for the chat the person is looking at.
    LaunchedEffect(store, notifications) {
        notifications.deliver(store.alerts, isOpen = { destination == Destination.CHATS && openChat?.isOf(it) == true }) { settingsModel.state.value.account.chat?.sounds ?: true }
    }
    // The app icon counts the unread chats of every space. A snoozed chat joins them as it comes back.
    LaunchedEffect(store, notifications) {
        val minutes = flow { while (true) { emit(Unit); delay(1.minutes) } }
        notifications.showUnread(combine(store.state, minutes) { s, _ -> s.list.unread(Clock.System.now()) }) { store.refresh() }
    }
    val searchChats: () -> Unit = {
        destination = Destination.CHATS
        if (!sidebarState.expanded) sidebar.toggle()
        focusSearch++
    }
    // Whether the window shows the chat list and the chat side by side, set where that is decided below.
    var wide by remember { mutableStateOf(true) }
    // What is asked for from outside the app takes the place of what covers the chats.
    val uncover: () -> Unit = {
        phoneArtifact = null
        botArtifacts = null
        profileBot = null
        settingsModel.closePage()
        pages?.close()
    }
    val showCommanded: (SearchTarget, ChatRow) -> Unit = { found, row ->
        uncover()
        openFoundRow(found, row)
    }
    // A saved page a link named: beside its bot's chat once that is open, or on its own.
    var pageToOpen by remember { mutableStateOf<LinkedPage?>(null) }
    LaunchedEffect(openChat?.key, pageToOpen) {
        val linked = pageToOpen?.takeIf { it.chat == null || it.chat == openChat?.key } ?: return@LaunchedEffect
        pages?.open(linked.page, beside = linked.chat)
        // With no chat to stand beside, a computer shows it over the window. A phone always does.
        pages?.fullSize = wide && openChat == null
        if (linked.chat != null || wide) pageToOpen = null
    }
    val linkedPageAlone = !wide && pageToOpen?.chat == null && pageToOpen != null && pages?.request == pageToOpen?.page
    fun showPlace(place: AppPlace) {
        uncover()
        fun settings(page: SettingsPage) {
            if (page in ServedSettingsPages && page !in settingsModel.state.value.served) settingsModel.closePage() else settingsModel.openPage(page)
            destination = Destination.SETTINGS
        }
        when (place) {
            AppPlace.HOME -> if (!wide) openChat = null
            AppPlace.SEARCH -> {
                if (!wide) openChat = null
                searchChats()
            }
            AppPlace.NEW_BOT -> openNewBot()
            AppPlace.BOT_TEMPLATES -> currentOpenTemplates?.invoke()
            AppPlace.ARCHIVED_BOTS -> {
                if (!wide) openChat = null
                openArchived()
            }
            AppPlace.ARTIFACTS -> if (wide) destination = Destination.ARTIFACTS else settings(SettingsPage.ARTIFACTS)
            AppPlace.APPS -> destination = Destination.CONNECT
            AppPlace.USAGE -> if (wide) destination = Destination.USAGE else settings(SettingsPage.USAGE)
            AppPlace.SETTINGS -> destination = Destination.SETTINGS
            AppPlace.GENERAL -> settings(SettingsPage.GENERAL)
            AppPlace.LANGUAGE -> {
                settings(SettingsPage.GENERAL)
                if (!wide) settingsModel.openGeneral(GeneralPage.LANGUAGE)
            }
            AppPlace.ACCOUNT -> settings(if (wide) SettingsPage.GENERAL else SettingsPage.ACCOUNT)
            AppPlace.MODELS -> settings(SettingsPage.MODELS)
            AppPlace.APPROVALS -> settings(SettingsPage.APPROVALS)
            AppPlace.VAULT -> settings(SettingsPage.VAULT)
            AppPlace.SPACES -> settings(SettingsPage.SPACES)
            AppPlace.MEMORY -> settings(SettingsPage.MEMORY)
            AppPlace.VOICE -> settings(SettingsPage.VOICE)
            AppPlace.BILLING -> settings(SettingsPage.BILLING)
            AppPlace.ACTIVITY_LOG -> settings(SettingsPage.ACTIVITY_LOG)
        }
        if (place == AppPlace.HOME || place == AppPlace.ARCHIVED_BOTS) destination = Destination.CHATS
    }
    // What the Mac's shortcuts do. An open dialog keeps the keyboard, but for the two it can be closed with.
    var openNew by remember { mutableStateOf(0) }
    var shortcutsOpen by remember { mutableStateOf(false) }
    val commandMenu = remember { CommandMenuState() }
    val covered = { LayersOverNativeViews.count > 0 }
    // The bots in the order the list shows them, without the snoozed ones.
    val latestShownBots by rememberUpdatedState(state.list.let { list ->
        val now = Clock.System.now()
        val layout = if (allChats && list.origins.isNotEmpty()) unifiedChatLayout(list.spaces, list.origins, now) else chatListLayout(space, "", now)
        (layout.pinned + layout.groups.flatMap { it.rows }).filter { it.kind == ChatRow.Kind.BOT }
    })
    val shownBots = object : AbstractList<ChatRow>() {
        override val size get() = latestShownBots.size
        override fun get(index: Int) = latestShownBots[index]
    }
    val goToBot: (ChatRow) -> Unit = {
        showArchived = false
        openRow(it)
        destination = Destination.CHATS
    }
    val cycleBot: (Int) -> Unit = { step -> nextBot(latestShownBots, openChat?.takeIf { destination == Destination.CHATS }?.id, step)?.let(goToBot) }
    val history = remember { HomeHistory() }
    val here = HomePlace(destination, openChat?.takeIf { destination == Destination.CHATS }?.let { it.kind to it.id }, settingsState.openPage.takeIf { destination == Destination.SETTINGS })
    LaunchedEffect(here) { history.show(here) }
    val goBack: (Int) -> Unit = { step ->
        fun row(place: HomePlace) = place.chat?.let { (kind, id) -> store.state.value.list.row(kind, id) }
        history.go(step) { it.chat == null || row(it) != null }?.let { place ->
            if (place.destination == Destination.CHATS) row(place)?.let(openRow) ?: run { openChat = null }
            place.settings?.let(settingsModel::openPage)
            destination = place.destination
        }
    }
    LaunchedEffect(commands) {
        var opening: Job? = null
        // The list may still be on its way when a notification or a link started the app, and may not have a new chat yet.
        suspend fun find(found: SearchTarget): ChatRow? {
            store.state.first { it.loaded && !it.unreachable || it.list.foundRow(found) != null }
            if (store.state.value.list.foundRow(found) == null) store.refresh()
            return store.state.value.list.foundRow(found)
        }
        // Another organization is entered only when the person is in it.
        suspend fun openChatOf(found: SearchTarget) {
            val row = find(found)
            if (row != null) showCommanded(found, row)
            else if (organizations.has(found.spaceId.ifEmpty { null })) organizations.enter(found.spaceId, found)
        }
        // What is asked for last is what opens.
        fun outside(open: suspend () -> Unit) {
            opening?.cancel()
            opening = launch { withTimeoutOrNull(OPEN_CHAT_WAIT) { open() } }
        }
        commands.commands.collect { command ->
            when (command) {
                AppCommand.New -> {
                    destination = Destination.CHATS
                    showArchived = false
                    sidebar.setExpanded(true)
                    openNew++
                }
                AppCommand.NewFromTemplate -> currentOpenTemplates?.invoke()
                AppCommand.Search -> searchChats()
                // The open chat opens its find bar; with none open, Command-F searches the list.
                AppCommand.FindInChat -> if (destination != Destination.CHATS || openChat == null) searchChats()
                // Only the chat list collapses. From any other place this leads to it, open.
                AppCommand.ToggleSidebar -> if (destination == Destination.CHATS) {
                    sidebar.toggle()
                } else {
                    destination = Destination.CHATS
                    sidebar.setExpanded(true)
                }
                AppCommand.Settings -> destination = Destination.SETTINGS
                AppCommand.CommandMenu -> {
                    shortcutsOpen = false
                    commandMenu.open = !commandMenu.open
                }
                AppCommand.Shortcuts -> {
                    commandMenu.open = false
                    shortcutsOpen = !shortcutsOpen
                }
                AppCommand.Back -> goBack(-1)
                AppCommand.Forward -> goBack(1)
                AppCommand.ConnectApps -> if (!covered()) destination = Destination.CONNECT
                AppCommand.NextBot -> if (!covered()) cycleBot(1)
                AppCommand.PreviousBot -> if (!covered()) cycleBot(-1)
                is AppCommand.OpenBot -> if (commandMenu.open) commandMenu.pick(command.index) else if (!covered()) shownBots.getOrNull(command.index)?.let(goToBot)
                AppCommand.ChatDetails -> if (!covered() && destination == Destination.CHATS && editBot == null) {
                    openChat?.takeIf { it.kind == ChatRow.Kind.BOT }?.let { profileBot = if (profileBot == it.id) null else it.id }
                }
                // The open chat answers these.
                AppCommand.ModelPicker, AppCommand.NextThinking, is AppCommand.FocusMessage, AppCommand.QuoteSelection, AppCommand.Dictate -> Unit
                is AppCommand.OpenChat -> outside {
                    openChatOf(SearchTarget(command.spaceId.orEmpty(), command.botId.orEmpty(), command.messageId, groupId = command.groupId))
                }
                AppCommand.EmailVerified -> noticesModel.returned()
                is AppCommand.OpenLink -> outside {
                    when (val link = command.link) {
                        is AppLink.Chat -> openChatOf(SearchTarget(link.spaceId.orEmpty(), link.botId, link.messageId))
                        is AppLink.Group -> openChatOf(SearchTarget(link.spaceId.orEmpty(), "", link.messageId, groupId = link.groupId))
                        is AppLink.Routines -> if (link.routineId != null) openChatOf(SearchTarget("", link.botId, routineId = link.routineId)) else {
                            val found = SearchTarget("", link.botId)
                            find(found)?.let {
                                showCommanded(found, it)
                                routinesOf = it.id
                                profileBot = it.id
                            }
                        }
                        is AppLink.BotProfile -> {
                            val found = SearchTarget("", link.botId)
                            find(found)?.let {
                                showCommanded(found, it)
                                profileBot = it.id
                            }
                        }
                        is AppLink.BotArtifacts -> find(SearchTarget("", link.botId))?.let {
                            uncover()
                            if (wide) {
                                artifacts.showBot(it.id)
                                destination = Destination.ARTIFACTS
                            } else {
                                destination = Destination.CHATS
                                botArtifacts = it.id
                            }
                        }
                        is AppLink.Page -> if (link.isOf(signedIn.config.baseUrl)) {
                            val bot = link.botId?.let { SearchTarget("", it) }
                            val row = bot?.let { find(it) }
                            store.routes.first { it.isNotEmpty() }
                            when {
                                ServerRoute.READ_PAGE !in store.routes.value -> Unit
                                row != null -> {
                                    showCommanded(bot, row)
                                    pageToOpen = LinkedPage(PageRequest(link.pageId, "", row.spaceId), row.key)
                                }
                                bot == null -> {
                                    uncover()
                                    if (!wide) openChat = null
                                    destination = Destination.CHATS
                                    pageToOpen = LinkedPage(PageRequest(link.pageId, "", null), null)
                                }
                            }
                        }
                        is AppLink.Place -> {
                            store.state.first { it.loaded || it.unreachable }
                            showPlace(link.place)
                        }
                    }
                }
            }
        }
    }
    // The first things to do in a new account, read again as the person moves about.
    val started = remember(signedIn, account.id) { account.id?.let { GetStarted(preferences, it) { session.appTransport().checklist() } } }
    LaunchedEffect(started, routes, destination, openChat?.key, newBot, profileBot) { if (ServerRoute.CHECKLIST in routes) started?.refresh() }
    LaunchedEffect(started) { snapshotFlow { window.isWindowFocused }.drop(1).collect { if (it && ServerRoute.CHECKLIST in routes) started?.refresh() } }
    val firstSteps: @Composable () -> Unit = {
        val steps = started?.state?.collectAsStateWithLifecycle()?.value ?: GetStartedState()
        // The bot whose chat is open, or the first there is.
        fun bot() = openChat?.takeIf { it.kind == ChatRow.Kind.BOT } ?: space?.rows?.firstOrNull { it.kind == ChatRow.Kind.BOT }
        val offerKey = "passkeyOffer.dismissed.${account.id}"
        var closed by remember(account.id) { mutableStateOf(preferences.boolean(offerKey) == true) }
        val accountState by accountModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(account.id) { if (!closed && account.id != null && social.passkeys != null) accountModel.load() }
        if (accountState.offersPasskey && !closed) PasskeyOffer(accountState, accountModel::addPasskey, onDismiss = {
            preferences.setBoolean(offerKey, true)
            closed = true
        }, modifier = Modifier.padding(horizontal = if (Nadi2Theme.isDesktop) 9.dp else Nadi2Spacing.lg, vertical = Nadi2Spacing.sm))
        GetStartedCard(steps, onFold = { started?.fold() }, onDismiss = { started?.dismiss() }, onStep = { step ->
            when (step) {
                FirstStep.MESSAGE -> bot()?.let(openRow)
                FirstStep.APP -> destination = Destination.CONNECT
                FirstStep.ROUTINE -> bot()?.let {
                    openRow(it)
                    routinesOf = it.id
                    profileBot = it.id
                }
                FirstStep.SECOND_BOT -> openNewBot()
            }
        }, modifier = Modifier.padding(horizontal = if (Nadi2Theme.isDesktop) 9.dp else Nadi2Spacing.lg, vertical = Nadi2Spacing.sm))
    }
    SideEffect {
        openOwnModel[0] = { own ->
            state.list.botRow(own.botId)?.let { row ->
                openRow(row)
                if (own.routineId != null) routinesOf = row.id
                profileBot = row.id
                destination = Destination.CHATS
            }
        }
    }
    // The person's link for a friend, read again each time the place that offers it opens.
    var referral by remember { mutableStateOf<Referral?>(null) }
    var inviting by remember { mutableStateOf(false) }
    val readReferral: () -> Unit = {
        if (ServerRoute.REFERRAL in routes) scope.launch { (AppApiBilling(session.appTransport()).referral() as? Nadi2Result.Success)?.let { referral = it.value } }
    }
    LaunchedEffect(routes, destination == Destination.SETTINGS) { readReferral() }
    val invite: (() -> Unit)? = if (referral != null) ({ inviting = true }) else null
    val designRequest = stringResource(Res.string.settings_style_request)
    SideEffect {
        openDesigner[0] = { botId ->
            store.refresh()
            // The web leaves the request to send, or to say more in first.
            store.state.value.list.botRow(botId)?.let { row ->
                drafts.of(row).text.setTextAndPlaceCursorAtEnd(designRequest)
                openRow(row)
                profileBot = null
                destination = Destination.CHATS
            } != null
        }
    }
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
    val spacesModel = viewModel(key = "spaces-settings") {
        SpacesViewModel(
            store, shown = { spaceNow()?.spaceId }, onShow = selectSpace,
            onRemoved = { gone, next ->
                leftOpen.remove(gone)
                if (openChat?.spaceId == gone) {
                    openChat = null
                    profileBot = null
                }
                if (shownSpace == gone) {
                    openChat = leftOpen[next]
                    shownSpace = next
                    preferences.setString(SPACE_KEY, next)
                }
            },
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
                    scope,
                )
            },
        )
    }
    val updates = LocalAppUpdates.current
    val computer = LocalBotComputer.current
    // Also where the server has no Computers page: a bot that reaches this Mac can still ask.
    val computers = remember(computer) { computer?.let(::ComputersArea) }
    val settingsAreas = remember(voice, routes, memorySettings, approvals, vault, activityLog, accountModel, spacesModel, updates, computers) {
        buildMap<SettingsPage, SettingsArea> {
            if (ServerRoute.APPROVAL_RULES in routes) put(SettingsPage.APPROVALS, ApprovalsArea(approvals))
            if (ServerRoute.VAULT in routes) put(SettingsPage.VAULT, VaultArea(vault, accountModel))
            if (ServerRoute.RENAME_SPACE in routes) put(SettingsPage.SPACES, SpacesArea(spacesModel, accountModel))
            if (ServerRoute.MEMORY in routes) put(SettingsPage.MEMORY, MemorySettingsArea(memorySettings))
            if (ServerRoute.VOICE_SETTINGS in routes) put(SettingsPage.VOICE, VoiceArea(voice, speechSpeed))
            if (computers != null && ServerRoute.PAIR_COMPUTER in routes) put(SettingsPage.COMPUTERS, computers)
            if (ServerRoute.ACTIVITY_LOG in routes) put(SettingsPage.ACTIVITY_LOG, ActivityLogArea(activityLog))
            if (updates != null) put(SettingsPage.UPDATES, UpdatesArea(updates))
        }
    }
    LaunchedEffect(settingsAreas) { settingsModel.serve(settingsAreas.keys) }
    val settingsPage: @Composable () -> Unit = {
        val settingsModels = SettingsModels(settingsModel, accountModel, providers, spaceModels, billing, usage, showCredit = {
            usage.turnTo(UsagePage.CREDIT)
            destination = Destination.USAGE
        }, areas = settingsAreas, ownModels = ownModels)
        SettingsScreen(settingsModels, space?.spaceId, onClose = { destination = Destination.CHATS })
    }

    // "+ Provider" on a computer leads here, and what the New bot form holds is kept.
    SideEffect {
        connect.openSettings = {
            newBot = false
            providers.startConnecting()
            settingsModel.openPage(SettingsPage.MODELS)
            destination = Destination.SETTINGS
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().endsTextSelection(selecting)) {
        val expanded = WindowWidthClass.of(maxWidth) == WindowWidthClass.EXPANDED
        SideEffect { wide = expanded }
        if (expanded) {
            val colors = Nadi2Theme.colors
            val gap = Nadi2Layout.panelGap
            val showChat: (ChatRow) -> Unit = {
                openRow(it)
                destination = Destination.CHATS
            }
            // Only collapsing and expanding the chat list animate; another place applies at once.
            val listShown by animateFloatAsState(if (sidebarState.expanded) 1f else 0f, tween(Nadi2Motion.PANEL_MS), label = "chat list")
            val windowWidth = maxWidth
            val splitScreen = when (destination) {
                Destination.CHATS -> SplitScreen.BOTS
                Destination.SETTINGS -> SplitScreen.SETTINGS
                Destination.USAGE -> SplitScreen.USAGE
                else -> null
            }
            val leftShown = if (splitScreen == SplitScreen.BOTS) listShown else 1f
            val leftWidth = splitScreen?.let { splitWidthsState.widthOf(it) } ?: 0.dp
            val rightPaneStart = if (splitScreen == null) 0.dp else splitRightPaneStart(leftWidth, windowWidth, leftShown)
            // The bot profile joins the chat's panel at its right. It keeps drawing the last bot while it closes.
            val profileId = if (open != null) profileBot else null
            var lastProfileId by remember { mutableStateOf(profileId) }
            if (profileId != null) lastProfileId = profileId
            val profileShown by animateFloatAsState(if (profileId != null) 1f else 0f, tween(Nadi2Motion.PANEL_MS), label = "bot profile")
            val readingArchived = archivedOpen?.takeIf { showArchived && destination == Destination.CHATS }
            val toggleProfile: (() -> Unit)? = if (readingArchived != null) null else open?.takeIf { it.kind == ChatRow.Kind.BOT }?.let { row -> { profileBot = if (profileBot == row.id) null else row.id } }
            Column(Modifier.fillMaxSize().background(colors.rail)) {
                WindowStrip(
                    // The chat's name starts over the right pane, and follows the divider as it is dragged.
                    titleStart = RailWidth + rightPaneStart + Nadi2Spacing.md,
                    sidebarOpen = sidebarState.expanded,
                    onToggleSidebar = if (destination == Destination.CHATS) sidebar::toggle else null,
                    trailing = {
                        when {
                            destination == Destination.SETTINGS ->
                                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.settings_close), { destination = Destination.CHATS }, tint = colors.mutedForeground, iconSize = 17.dp, square = true)
                            destination == Destination.CHATS -> Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
                                if (open != null) chatPins?.let { PinnedMessagesButton(it) }
                                if (toggleProfile != null) Nadi2IconButton(Nadi2Icons.PanelRight, stringResource(Res.string.chat_bot_profile), toggleProfile, tint = colors.mutedForeground, square = true)
                            }
                        }
                    },
                ) {
                    if (destination == Destination.CHATS) {
                        if (readingArchived != null) ChatTitle(readingArchived.toChatRow().header(), 24.dp, null)
                        else if (open != null) ChatTitle(open.header(), 24.dp, toggleProfile) else if (chatPaneHeader != null) ChatTitle(chatPaneHeader, 24.dp, null)
                    }
                }
                Row(Modifier.weight(1f).fillMaxWidth().padding(end = gap, bottom = gap)) {
                    AppRail(
                        selected = destination,
                        account = account,
                        onSelect = {
                            if (it == Destination.SETTINGS && destination != Destination.SETTINGS) settingsModel.openPage(SettingsPage.GENERAL)
                            destination = it
                        },
                        usage = usageState,
                        menu = AccountMenuActions(
                            onOpen = {
                                usage.readLimits()
                                readReferral()
                                scope.launch { organizations.load() }
                            },
                            organizations = organization.choices,
                            organization = organization.active,
                            onOrganization = organizations::switch,
                            onInvite = invite,
                            onCredit = {
                                settingsModel.openPage(SettingsPage.BILLING)
                                destination = Destination.SETTINGS
                            },
                            onUsage = {
                                usage.turnTo(UsagePage.ACTIVITY)
                                destination = Destination.USAGE
                            },
                            onSettings = {
                                if (destination != Destination.SETTINGS) settingsModel.openPage(SettingsPage.GENERAL)
                                destination = Destination.SETTINGS
                            },
                            onSignOut = settingsModel::requestSignOut,
                        ),
                    )
                    val page = Modifier.weight(1f).fillMaxHeight()
                    // The chat list and the chat, or the Settings sections and the page: one panel, split by a line that can be dragged.
                    val split: @Composable (SplitScreen, Modifier, SplitEnd?, @Composable () -> Unit, @Composable () -> Unit) -> Unit = { screen, modifier, end, left, right ->
                        SplitPanel(
                            leftWidth = leftWidth,
                            windowWidth = windowWidth,
                            onDrag = { splitWidths.drag(screen, it) },
                            onDragEnd = { splitWidths.commit(screen) },
                            onReset = { splitWidths.reset(screen) },
                            leftShown = leftShown,
                            modifier = modifier,
                            end = end,
                            left = left,
                            right = right,
                        )
                    }
                    when {
                        destination == Destination.CHATS -> split(
                            SplitScreen.BOTS,
                            page,
                            lastProfileId?.takeIf { profileShown > 0f }?.let { id ->
                                SplitEnd(
                                    width = splitWidthsState.endWidthOf(SplitScreen.BOTS),
                                    shown = profileShown,
                                    onDrag = { splitWidths.dragEnd(SplitScreen.BOTS, it) },
                                    onDragEnd = { splitWidths.commitEnd(SplitScreen.BOTS) },
                                    onReset = { splitWidths.resetEnd(SplitScreen.BOTS) },
                                ) { profile(id, true, Modifier) }
                            },
                            {
                                if (showArchived) {
                                    ArchivedPane(
                                        archived,
                                        wide = true,
                                        onBack = closeArchived,
                                        onRestored = onRestored,
                                        selected = archivedOpen?.id,
                                        spaceId = space?.spaceId,
                                        onOpen = { archivedOpen = it },
                                    )
                                } else {
                                    ChatListPane(
                                        store,
                                        wide = true,
                                        onNewBot = openNewBot,
                                        onFromTemplate = openTemplates,
                                        spaceId = space?.spaceId,
                                        onSelectSpace = selectSpace,
                                        allChats = allChats,
                                        compact = settingsState.density == ListDensity.COMPACT,
                                        selected = open?.key,
                                        onOpenChat = showChat,
                                        searchFocus = searchFocus,
                                        focusSearch = focusSearch,
                                        openNew = openNew,
                                        finder = finder,
                                        organization = organization.active?.let { SpaceOrganization(it.id, it.name) },
                                        onOpenFound = openFound,
                                        archivedCount = archivedState.bots.inSpace(space?.spaceId).size,
                                        onOpenArchived = openArchived,
                                        onEditProfile = { row ->
                                            showChat(row)
                                            profileBot = row.id
                                            editBot = row.id
                                        },
                                        onArchived = { onArchived(it.id) },
                                        onCleared = onCleared,
                                        onDelete = { deleting = it },
                                        banner = banner,
                                        bottom = firstSteps,
                                    )
                                }
                            },
                            {
                                val listOffline = if (state.offline) ListOffline(state.trying) { scope.launch { store.refresh(userInitiated = true) } } else null
                                CompositionLocalProvider(LocalListOffline provides listOffline) { when {
                                    readingArchived != null -> askingLinks { OpenChat(
                                        session, signedIn, readingArchived.toChatRow(), wide = true,
                                        onBack = { archivedOpen = null },
                                        onOpenProfile = null,
                                        readOnlyBanner = {
                                            ArchivedBanner(
                                                busy = readingArchived.id in archivedState.restoring,
                                                onRestore = {
                                                    reopenAfterRestore = readingArchived.toChatRow()
                                                    archived.restore(readingArchived)
                                                },
                                                onDelete = { deleting = readingArchived.toChatRow() },
                                            )
                                        },
                                    ) }
                                    open != null -> chat(open, true)
                                    chatPane != null -> chatPane()
                                    else -> ChatPane(
                                        empty = state.empty,
                                        offline = state.offline,
                                        nothingLoaded = state.unreachable && state.list.spaces.isEmpty(),
                                        trying = state.trying,
                                        onRetry = { scope.launch { store.refresh(userInitiated = true) } },
                                        onNewBot = openNewBot,
                                        onFromTemplate = openTemplates,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } }
                            },
                        )
                        destination == Destination.ARTIFACTS -> ArtifactsPage(artifacts, artifactBots, onOpenBot = openBotOfArtifact, modifier = page.panel())
                        destination == Destination.CONNECT -> AppConnectPage(apps, artifactBots.rows, page.panel())
                        destination == Destination.USAGE -> split(SplitScreen.USAGE, page, null, { UsageSidebar(usageState, usage::open) }, { UsageScreen(usage, usageState) })
                        else -> split(
                            SplitScreen.SETTINGS,
                            page,
                            null,
                            {
                                SettingsSectionsSidebar(settingsState.pages, settingsState.shownPage, onSelect = {
                                    // Models, pressed while one of its pages is open, goes back to its list.
                                    if (it == SettingsPage.MODELS && settingsState.shownPage == it) providers.toRoot()
                                    if (it == SettingsPage.BILLING) billing.back()
                                    // The same for a section with pages of its own.
                                    settingsAreas[it]?.let { area -> if (settingsState.shownPage == it) while (area.back()) Unit }
                                    settingsModel.openPage(it)
                                })
                            },
                            { settingsPage() },
                        )
                    }
                }
            }
        } else {
            // Each page keeps clear of the status bar and the keyboard by itself, so its background reaches the edges.
            fun page(id: Any, content: @Composable () -> Unit) = PhonePage(id) { Box(Modifier.fillMaxSize().safeDrawingPadding()) { content() } }
            val phonePages = buildList {
                add(
                    page("chats") {
                        ChatListPane(
                            store,
                            wide = false,
                            onNewBot = openNewBot,
                            onFromTemplate = openTemplates,
                            spaceId = space?.spaceId,
                            onSelectSpace = selectSpace,
                            allChats = allChats,
                            account = account,
                            onOpenSettings = {
                                settingsModel.closePage()
                                billing.back()
                                usage.back()
                                destination = Destination.SETTINGS
                            },
                            onAppConnect = { destination = Destination.CONNECT },
                            onOpenChat = openRow,
                            finder = finder,
                            organization = organization.active?.let { SpaceOrganization(it.id, it.name) },
                            onOpenFound = openFound,
                            onEditProfile = {
                                profileBot = it.id
                                editBot = it.id
                            },
                            archivedCount = archivedState.bots.inSpace(space?.spaceId).size,
                            onOpenArchived = openArchived,
                            onArchived = { onArchived(it.id) },
                            onCleared = onCleared,
                            onDelete = { deleting = it },
                            banner = banner,
                            bottom = firstSteps,
                        )
                    },
                )
                if (showArchived) add(page("archived") { ArchivedPane(archived, wide = false, onBack = closeArchived, onRestored = onRestored, spaceId = space?.spaceId) })
                // A chat reaches the end of the screen, behind its message box, and keeps clear of the keyboard by itself.
                if (open != null) add(PhonePage(open.key) { Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))) { chat(open, false) } })
                profileBot?.let { id -> add(page("profile $id") { profile(id, false, Modifier) }) }
                botArtifacts?.let { id ->
                    add(
                        page("artifacts $id") {
                            val ofBot = viewModel(key = "artifacts-$artifactsSpace-$id") { ArtifactsViewModel(ArtifactsApi(session.appTransport { artifactsSpace }), botId = id) }
                            PhoneBotArtifactsPage(ofBot, artifactBots, onBack = { botArtifacts = null }, onOpen = { phoneArtifact = ofBot to it })
                        },
                    )
                }
                phoneArtifact?.let { (model, file) ->
                    add(page("artifact ${file.id}") { PhoneArtifactViewer(model, file, artifactBots, onBack = { phoneArtifact = null }, onOpenBot = openBotOfArtifact) })
                }
                if (linkedPageAlone && pages != null) add(page("saved page") { PhoneSavedPage(pages) })
                if (destination == Destination.CONNECT) {
                    add(page("connect") { PhoneAppConnectPage(apps, artifactBots.rows, onBack = leaveConnect) })
                    appsCategory?.let { id -> add(page("connect category $id") { PhoneAppCategoryPage(apps, id, onBack = { apps.showCategory(null) }) }) }
                    appsOpen?.let { key -> add(page("connect app $key") { PhoneAppPage(apps, key, artifactBots.rows, onBack = apps::back) }) }
                }
            }
            PhonePages(
                phonePages,
                onBack = {
                    when {
                        phoneArtifact != null -> phoneArtifact = null
                        destination == Destination.CONNECT && appsOpen != null -> apps.back()
                        destination == Destination.CONNECT && appsCategory != null -> apps.showCategory(null)
                        destination == Destination.CONNECT -> leaveConnect()
                        linkedPageAlone -> pages?.close()
                        botArtifacts != null -> botArtifacts = null
                        profileBot != null -> profileBot = null
                        openChat != null -> openChat = null
                        else -> closeArchived()
                    }
                },
                // A saved page open in the chat goes back to the chat first, and text being selected is let go first.
                swipes = !selecting.on && (pages?.request == null || phonePages.last().id != open?.key),
            )
            val settingsModels = SettingsModels(settingsModel, accountModel, providers, spaceModels, billing, usage, showCredit = { usage.open(UsagePage.CREDIT) }, onInvite = invite, areas = settingsAreas, ownModels = ownModels, organizations = organizations, onAppConnect = {
                connectFromSettings = true
                destination = Destination.CONNECT
            }, homeScroll = settingsScroll) {
                PhoneArtifactsContent(artifacts, artifactBots, fixedBot = false, onOpen = { phoneArtifact = artifacts to it })
            }
            // A file opens full screen, which the sheet would cover; the sheet is back, on Artifacts, when it closes.
            if (destination == Destination.SETTINGS && phoneArtifact == null) PhoneSettingsSheet(settingsModels, space?.spaceId, height = maxHeight, onClosed = { destination = Destination.CHATS })
        }
    }

    var newQuestion by remember { mutableStateOf<ListQuestion?>(null) }
    if (commandMenu.open) CommandMenu(
        commandMenu, shownBots.toList(),
        menuActions(
            settingsState, settingsModel::setAppearance,
            onNewBot = openNewBot,
            onNewSection = { newQuestion = ListQuestion.NewSection(null) }.takeIf { ServerRoute.CREATE_SECTION in routes },
            onNewSpace = { newQuestion = ListQuestion.NewSpace }.takeIf { ServerRoute.CREATE_SPACE in routes },
            onApps = { tab ->
                apps.showTab(tab)
                destination = Destination.CONNECT
            },
            onTemplates = openTemplates,
            onShortcuts = { shortcutsOpen = true },
            onSettings = {
                settingsModel.openPage(it)
                destination = Destination.SETTINGS
            },
        ),
        goToBot,
    )
    if (shortcutsOpen) ShortcutsDialog(dictates = ServerRoute.TRANSCRIBE in routes, picksModel = settingsState.chat.modelPicker, onDismiss = { shortcutsOpen = false })
    newQuestion?.let { ListQuestionDialog(it, store, space?.spaceId, { send -> scope.launch { send() } }, onDone = { newQuestion = null }, onArchived = {}, onCleared = {}, onSpaceMade = { made -> selectSpace(made) }) }
    SignOutQuestion(settingsModel, settingsState)
    // A bot the chat list does not have, as one of another Space, is "A bot".
    computers?.BotQuestion { id -> state.list.botRow(id)?.let { ComputerAsker(id, it.name, it.color) } ?: ComputerAsker() }
    joining?.let { link ->
        val invites = remember { InviteLinksApi(session.appTransport()) }
        JoinQuestion(invites, link, onJoined = {
            joining = null
            organizations.enter(it)
        }, onDismiss = { joining = null })
    }
    referral?.takeIf { inviting }?.let { InviteFriend(it, onDismiss = { inviting = false }) }
    ZoneDialog(notices, noticesModel::switchZone, noticesModel::keepZone)
    deleting?.let { row ->
        DeleteBotDialog(
            row.name,
            groupsToo = { botsIn(row.spaceId).removePreview(row.id) },
            delete = { deleteMemories -> store.remove(row, deleteMemories) },
            onDeleted = { groupIds -> onDeleted(row.id, groupIds) },
            onDismiss = { deleting = null },
        )
    }
    if (templatesOpen) {
        val spaceId = space?.spaceId
        val templates = viewModel(key = "templates-$spaceId") {
            BotTemplatesViewModel(BotTemplatesStore(BotTemplatesApi(session.appApi { spaceId }, deviceZone = { TimeZone.currentSystemDefault().id })))
        }
        BotTemplatesFlow(
            templates,
            wide = Nadi2Theme.isDesktop,
            onDismiss = { templatesOpen = false },
            openBot = { bot ->
                // The server's answer to a create describes the bot, which the list may not have yet. A
                // bot known only by its id, from the template list, must be in the list read again.
                val described = bot.color != null
                val row = state.list.botRow(bot.id)
                    ?: if (described) bot.toChatRow() else store.refresh().let { store.state.value.list.botRow(bot.id) }
                if (row != null) {
                    templatesOpen = false
                    openRow(row)
                    profileBot = null
                    destination = Destination.CHATS
                    if (described) scope.launch { store.refresh() }
                }
                row != null
            },
        )
    }
    if (newBot) {
        NewBotFlow(
            // In the space that shows.
            botsIn(space?.spaceId),
            onDismiss = { newBot = false },
            onCreated = { bot ->
                newBot = false
                openChat = bot.toChatRow().copy(spaceId = space?.spaceId)
                destination = Destination.CHATS
                scope.launch { store.refresh() }
            },
        )
    }
}

/** The open page over the whole window. Escape puts it back beside the chat. */
@Composable
private fun FullSizePage(pages: PageHost) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    NoticedPage(
        pages,
        Modifier.fillMaxSize().focusRequester(focus).onKeyEvent {
            if (it.key != Key.Escape || it.type != KeyEventType.KeyDown) return@onKeyEvent false
            pages.fullSize = false
            true
        }.focusable(),
    )
}

/** The open page, with a line under it for how saving it went. */
@Composable
private fun NoticedPage(pages: PageHost, modifier: Modifier) {
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(PAGE_NOTICE_MS)
        notice = null
    }
    Column(modifier) {
        PagePanel(pages, { notice = it }, Modifier.weight(1f))
        notice?.let {
            Text(it, Modifier.fillMaxWidth().background(Nadi2Theme.colors.muted).padding(horizontal = 14.dp, vertical = Nadi2Spacing.sm), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.caption)
        }
    }
}

private const val PAGE_NOTICE_MS = 3_500L

/**
 * Tells a store that follows the server when the app goes out of sight and comes back. Back in the
 * app or its window, nobody waits out the pause between two tries.
 */
@Composable
private fun AppInSight(onLeft: () -> Unit, onReturned: () -> Unit, onReconnect: () -> Unit) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onLeft() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { onReturned() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onReconnect() }
}

/** Where the open chats' stores are kept. */
private val LocalThreadStores = staticCompositionLocalOf<ThreadStores> { error("No chats outside the home") }

/** One open chat: its store follows the chat live while it is shown. */
@Composable
private fun OpenChat(
    session: SessionManager,
    signedIn: SessionState.SignedIn,
    row: ChatRow,
    wide: Boolean,
    onBack: () -> Unit,
    onOpenProfile: (() -> Unit)?,
    /** What waits in the composer; null for a chat that can only be read. */
    draft: ChatDraft? = null,
    readOnlyBanner: (@Composable () -> Unit)? = null,
    unreadElsewhere: Int = 0,
    canReadPages: Boolean = false,
    /** The routes the server has, for what the chat offers. */
    routes: Set<ServerRoute> = emptySet(),
    /** Told of the open chat's pinned messages, for the window's top strip; null as it closes. */
    onPins: (PinsStore?) -> Unit = {},
    /** Opens another bot's chat. */
    onOpenBot: ((String) -> Unit)? = null,
    /** The bots of the chat's space. */
    knownBots: List<ChatMember> = emptyList(),
    /** Opens the billing page to add credit; null for someone who does not manage billing. */
    onAddCredit: (() -> Unit)? = null,
    /** Opens the billing page to take the plan again; null for someone who does not manage billing. */
    onResubscribe: (() -> Unit)? = null,
    onConnectModel: (() -> Unit)? = null,
    /** Reads and changes the bot's models; null when the chat is only read. */
    bots: BotRepository? = null,
    commands: AppCommands? = null,
    /** A message to show as the chat opens; [onJumpHandled] clears it. */
    jumpRequest: String? = null,
    onJumpHandled: () -> Unit = {},
    /** Does what the `/` menu's Chat Settings and Settings lines say. */
    onSlashAction: ((SlashAction) -> Unit)? = null,
    /** What waits in the composer of one of the chat's side chats. */
    sideDraft: (sideChatId: String) -> ChatDraft = { ChatDraft() },
    /** A computer has room for one thing beside the chat: the profile, a page or a side chat. */
    profileOpen: Boolean = false,
    onSideChat: () -> Unit = {},
    /** Opens a new routine of the bot, from the card of a skill it was taught. */
    onAddRoutine: (botId: String, NewRoutine) -> Unit = { _, _ -> },
    /** Opens where a card of the chat leads. */
    onOpenPlace: (botId: String, CardPlace) -> Unit = { _, _ -> },
) {
    key(row.key) {
        val scope = rememberCoroutineScope()
        val stores = LocalThreadStores.current
        val store = remember {
            stores.open(row.key to (readOnlyBanner != null)) { life -> ThreadStore(
                session.appApi { row.spaceId }, row.target, life,
                onSessionRefused = { session.onSessionRefused(signedIn.token) }, files = draft?.files, readOnly = readOnlyBanner != null,
                onboarding = AppApiOnboarding(session.appTransport { row.spaceId }),
                reactions = ServerRoute.REACT in routes && readOnlyBanner == null,
                chat = ChatApi(session.appTransport { row.spaceId }),
            ) }
        }
        DisposableEffect(store) {
            store.start()
            onDispose { stores.leave(store) }
        }
        AppInSight(store::left, store::returned, store::reconnect)
        val pins = remember { if (ServerRoute.PINS in routes) PinsStore(session.appApi { row.spaceId }, row.target) else null }
        DisposableEffect(pins) {
            onPins(pins)
            onDispose { onPins(null) }
        }
        val appCards = LocalAppCards.current
        val offers = if (readOnlyBanner != null) ComposerOffers() else rememberComposerOffers(
            remember { ChatApi(session.appTransport { row.spaceId }) }.takeIf { ServerRoute.SKILLS in routes },
            appCards?.model, row.target.botId,
            actions = if (onSlashAction == null) emptyList() else SlashAction.entries.filter {
                // The chat adds Compact and Side chat itself where it has them.
                it != SlashAction.COMPACT && it != SlashAction.SIDE_CHAT && (it != SlashAction.CHAT_SETTINGS || row.kind == ChatRow.Kind.BOT)
            },
            onAction = { onSlashAction?.invoke(it) },
        )
        val pages = LocalPageHost.current
        DisposableEffect(pages) { onDispose { pages?.chatLeft(row.key) } }
        val sideChats = remember {
            row.target.botId?.takeIf { ServerRoute.SIDE_CHATS in routes && readOnlyBanner == null }
                ?.let { SideChatHost(SideChatsStore(ChatApi(session.appTransport { row.spaceId }), it)) }
        }
        val openWeb = appCards?.let { { botId: String -> it.openWeb(botId) } }
        val latestAddRoutine by rememberUpdatedState(onAddRoutine)
        val latestOpenPlace by rememberUpdatedState(onOpenPlace)
        val cards = remember {
            if (readOnlyBanner != null) null
            else ChatCards(ChatApi(session.appTransport { row.spaceId }), store, scope, routes, appCards?.model, { botId, routine -> latestAddRoutine(botId, routine) }, openWeb, { botId, place -> latestOpenPlace(botId, place) })
        }
        val readAloud = rememberReadAloud(session, routes, scope, row, sideThreadId = null)
        val dictation = if (readOnlyBanner != null) null else rememberDictation(session, routes, scope, row)
        val botId = row.target.botId
        if (readAloud != null && botId != null && bots != null && readOnlyBanner == null) {
            ReadNewReplies(store.state, readAloud, botId, { dictation?.active == true }) { bots.profile(botId).getOrNull()?.settings?.autoSpeak == true }
        }
        val sideOpen = sideChats?.open
        var openHelper by remember { mutableStateOf<OpenHelper?>(null) }
        LaunchedEffect(sideOpen?.id, wide) {
            if (sideOpen != null && wide) {
                pages?.close()
                openHelper = null
                onSideChat()
            }
        }
        LaunchedEffect(openHelper, wide) {
            if (openHelper != null && wide) {
                pages?.close()
                sideChats?.close()
                onSideChat()
            }
        }
        LaunchedEffect(pages?.request, profileOpen) {
            if (wide && (pages?.request != null || profileOpen)) {
                sideChats?.close()
                openHelper = null
            }
        }
        // What the helper's work asks of the chat: to answer it, or to show the message with its files.
        var replyTo by remember { mutableStateOf<String?>(null) }
        var showMessage by remember { mutableStateOf<String?>(null) }
        val thread by store.state.collectAsState()
        val helper = openHelper?.let { thread.helper(it.messageId, it.agentId) }
        val helperPane: @Composable (MessagePart.Helper, OpenHelper) -> Unit = { shown, open ->
            key(open) {
                HelperPane(
                    shown, open.messageId,
                    HelperActions(
                        onReply = if (readOnlyBanner != null || LiveHelper.isLive(open.messageId)) null else ({
                            replyTo = open.messageId
                            if (!wide) openHelper = null
                        }),
                        onStop = if (readOnlyBanner != null || ServerRoute.STOP_HELPER !in routes || shown.status != HelperStatus.RUNNING || LiveHelper.isLive(open.messageId)) null else ({ scope.launch { store.stopHelper(open.messageId) } }),
                        onShowFiles = { id ->
                            openHelper = null
                            showMessage = id
                        },
                    ),
                    wide, onClose = { openHelper = null },
                )
            }
        }
        val sideChat: @Composable (OpenSideChat, narrow: Boolean) -> Unit = { open, narrow ->
            key(open.id) {
                SideChatPane(session, signedIn, row, open, sideChats!!, sideDraft(open.id), wide, narrow, offers, routes, knownBots, onAddCredit, onResubscribe, onOpenBot, chooseModel = onOpenProfile?.let { { _: String? -> it() } }, onConnectModel, onAddRoutine, onOpenPlace)
            }
        }
        val openPage: ((String, String) -> Unit)? = if (pages != null && canReadPages) ({ id, title -> pages.open(PageRequest(id, title, row.spaceId)) }) else null
        val allPreviews = LocalAllPagePreviews.current
        val previews = remember(allPreviews) { allPreviews?.let { ChatPagePreviews(it, row.spaceId) } }
        CompositionLocalProvider(LocalOpenPage provides openPage, LocalPagePreviews provides previews, LocalChatBot provides row.target.botId) {
            BoxWithConstraints {
                val pageBeside = wide && pages?.request != null
                val sideBeside = wide && !pageBeside && sideOpen != null
                val helperBeside = wide && !pageBeside && !sideBeside && helper != null
                val beside = pageBeside || sideBeside || helperBeside
                val fits = maxWidth >= ChatWidthBesidePage + PageMinWidth
                val main: @Composable () -> Unit = {
                        val chatDraft = draft ?: remember { ChatDraft() }
                        WithBotModels(row, bots, commands) { modelButton, modelMenu, modelNotice, pickModel ->
                            ChatScreen(
                                store, row.header(), wide, onBack, unreadElsewhere, chatDraft,
                                onOpenProfile = onOpenProfile, showHeader = !wide, narrow = beside && fits, readOnlyBanner = readOnlyBanner,
                                modelButton = modelButton, modelMenu = modelMenu, modelNotice = modelNotice, commands = commands,
                                canReact = ServerRoute.REACT in routes && readOnlyBanner == null,
                                pins = pins,
                                canStopHelpers = ServerRoute.STOP_HELPER in routes,
                                onOpenHelper = { openHelper = it },
                                replyRequest = replyTo,
                                onReplyHandled = { replyTo = null },
                                onOpenBot = onOpenBot,
                                knownBots = knownBots,
                                onAddCredit = onAddCredit,
                                onResubscribe = onResubscribe,
                                // The picker, or the profile where the message box has none. In a group, the bot's own chat.
                                onChooseModel = (pickModel ?: onOpenProfile)?.let { { _: String? -> it() } } ?: onOpenBot?.let { { id: String? -> if (id != null) it(id) } },
                                onConnectModel = onConnectModel,
                                jumpRequest = jumpRequest ?: showMessage,
                                onJumpHandled = {
                                    showMessage = null
                                    onJumpHandled()
                                },
                                offers = offers,
                                cards = cards,
                                readAloud = readAloud,
                                dictation = dictation,
                                onVoiceSettings = LocalOpenVoiceSettings.current,
                                sideChats = sideChats,
                                onConnectApp = { message, card -> appCards?.connect(card.appId, message.botId ?: row.target.botId, message.id) },
                            )
                        }
                }
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        // On a computer the window's top strip shows the chat's name.
                        Box(if (pageBeside && fits) Modifier.width(ChatWidthBesidePage) else Modifier.weight(1f)) { main() }
                        if (beside && fits) {
                            Box(Modifier.width(Nadi2Layout.hairline).fillMaxHeight().background(Nadi2Theme.colors.paneDivider))
                            if (sideBeside) Box(Modifier.width(ChatWidthBesidePage)) { sideChat(sideOpen!!, true) }
                            else if (helperBeside) Box(Modifier.width(ChatWidthBesidePage)) { helperPane(helper!!, openHelper!!) }
                            else if (!pages!!.fullSize) NoticedPage(pages, Modifier.weight(1f))
                            else Spacer(Modifier.weight(1f))
                        }
                    }
                    // With no room beside the chat, the page or side chat covers it.
                    if (sideBeside && !fits) sideChat(sideOpen!!, false)
                    if (helperBeside && !fits) helperPane(helper!!, openHelper!!)
                    if (pageBeside && !fits && !pages!!.fullSize) NoticedPage(pages, Modifier.fillMaxSize())
                } else {
                    PhonePages(
                        listOfNotNull(PhonePage("chat") { main() }, sideOpen?.let { open -> PhonePage("side-${open.id}") { sideChat(open, false) } }, helper?.let { PhonePage("helper") { helperPane(it, openHelper ?: return@PhonePage) } }),
                        onBack = { if (helper != null) openHelper = null else sideChats?.close() },
                        swipes = LocalTextSelecting.current?.on != true,
                    )
                }
                // "Linear is connected. Nadi can use it now.", after a card's sign-in.
                if (appCards != null) {
                    val toast = toastText(appCards.model)
                    ArtifactNotice(toast.first, toast.second, Modifier.align(Alignment.TopCenter).padding(top = if (wide) 16.dp else 64.dp))
                }
            }
        }
    }
}

/** A side chat beside [row]'s chat: a chat of its own with the same bot, which asks the question it was opened with. */
@Composable
private fun SideChatPane(
    session: SessionManager,
    signedIn: SessionState.SignedIn,
    row: ChatRow,
    open: OpenSideChat,
    host: SideChatHost,
    draft: ChatDraft,
    wide: Boolean,
    narrow: Boolean,
    offers: ComposerOffers,
    routes: Set<ServerRoute>,
    knownBots: List<ChatMember>,
    onAddCredit: (() -> Unit)?,
    onResubscribe: (() -> Unit)?,
    onOpenBot: ((String) -> Unit)?,
    chooseModel: ((String?) -> Unit)?,
    onConnectModel: (() -> Unit)?,
    onAddRoutine: (botId: String, NewRoutine) -> Unit,
    onOpenPlace: (botId: String, CardPlace) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val appCards = LocalAppCards.current
    val stores = LocalThreadStores.current
    val store = remember {
        stores.open("side-${open.id}") { life -> ThreadStore(
            session.appApi(open.id) { row.spaceId }, row.target, life,
            onSessionRefused = { session.onSessionRefused(signedIn.token) }, files = draft.files,
            onboarding = AppApiOnboarding(session.appTransport { row.spaceId }),
            reactions = ServerRoute.REACT in routes,
            chat = ChatApi(session.appTransport(open.id) { row.spaceId }),
        ) }
    }
    val cards = remember(store) {
        ChatCards(ChatApi(session.appTransport(open.id) { row.spaceId }), store, scope, routes, appCards?.model, onAddRoutine, appCards?.let { { botId: String -> it.openWeb(botId) } }, onOpenPlace)
    }
    DisposableEffect(store) {
        store.start()
        onDispose { stores.leave(store) }
    }
    AppInSight(store::left, store::returned, store::reconnect)
    LaunchedEffect(store) {
        open.question?.let {
            host.asked()
            store.send(it.text, connectionIds = it.connectionIds)
        }
        // Its line under the message shows the first question, once the server has that.
        store.state.first { it.sideChatStart() != null }
        host.store.load()
    }
    ChatScreen(
        store, row.header(), wide, onBack = host::close, draft = draft, narrow = narrow,
        canReact = ServerRoute.REACT in routes, canStopHelpers = ServerRoute.STOP_HELPER in routes,
        onOpenBot = onOpenBot, knownBots = knownBots, onAddCredit = onAddCredit, onResubscribe = onResubscribe,
        onChooseModel = chooseModel, onConnectModel = onConnectModel, offers = offers, cards = cards, readAloud = rememberReadAloud(session, routes, scope, row, open.id), dictation = rememberDictation(session, routes, scope, row), onVoiceSettings = LocalOpenVoiceSettings.current, sidePane = SidePane(host::close),
    )
}

/**
 * A bot's chat gets its model in the message box, and the picker the button or Shift-Command-M
 * opens. A group, or a chat that can only be read ([bots] null), gets none.
 */
@Composable
private fun WithBotModels(
    row: ChatRow,
    bots: BotRepository?,
    commands: AppCommands?,
    content: @Composable (modelButton: @Composable () -> Unit, modelMenu: @Composable () -> Unit, modelNotice: String?, pickModel: (() -> Unit)?) -> Unit,
) {
    // Turned off in Settings, its shortcuts go with it.
    if (bots == null || row.kind != ChatRow.Kind.BOT || !LocalChatChoices.current.modelPicker) {
        content({}, {}, null, null)
        return
    }
    val models = viewModel(key = "bot-models-${row.id}") { BotModelsViewModel(bots, row.id) }
    val modelsState by models.state.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    // They may have changed on the web since this chat was last open; the picker reads them itself.
    LaunchedEffect(Unit) { if (modelsState.models != null) models.load() }
    LaunchedEffect(commands) {
        commands?.commands?.collect { command ->
            when (command) {
                AppCommand.ModelPicker -> picking = !picking
                AppCommand.NextThinking -> models.nextThinking()
                else -> Unit
            }
        }
    }
    content(
        { ModelChip(modelsState.modelName ?: stringResource(Res.string.bot_model), onClick = { picking = true }) },
        { if (picking) BotModelPicker(models, modelsState, row.name, ModelTarget.Main, onDismiss = { picking = false }, above = true, showShortcuts = true) },
        modelsState.notice.takeUnless { picking }?.text(),
        { picking = true },
    )
}

/** The wide layout's chat panel while no chat is open: offline notice, or what to do next. */
@Composable
private fun ChatPane(empty: Boolean, offline: Boolean, nothingLoaded: Boolean, trying: Boolean, onRetry: () -> Unit, onNewBot: () -> Unit, onFromTemplate: (() -> Unit)?, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    if (nothingLoaded) return ServerUnreachable(trying, onRetry, modifier)
    Column(modifier) {
        if (offline) OfflineBanner(stringResource(Res.string.home_offline, cannotReach()), trying = trying, onRetry = onRetry)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (empty) {
                EmptyState(
                    stringResource(Res.string.home_no_chats),
                    stringResource(Res.string.home_no_chats_body),
                    actionLabel = stringResource(Res.string.home_new_bot),
                    onAction = onNewBot,
                    linkLabel = onFromTemplate?.let { stringResource(Res.string.templates_add_from) },
                    onLink = { onFromTemplate?.invoke() },
                )
            } else {
                Text(stringResource(Res.string.home_choose_chat), color = colors.faintForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Where [HomeScreen] starts. Each field is optional; the default is the chat list. */
@Immutable
data class HomeStart(
    /** Open this bot's chat once the list has it. */
    val chatWithBot: String? = null,
    /** Show this bot's profile. */
    val profileOfBot: String? = null,
    /** Open the New bot form. */
    val newBot: Boolean = false,
    /** Open something a search found in another organization, once the list has its chat. */
    val found: SearchTarget? = null,
)

/** How long a tapped notification waits for the list to have its chat. */
private val OPEN_CHAT_WAIT = 20.seconds

/** A saved page a link named, and the key of the chat it opens beside; null for one on its own. */
private class LinkedPage(val page: PageRequest, val chat: Any?)

/** A saved page on a phone with no chat behind it. */
@Composable
private fun PhoneSavedPage(pages: PageHost) {
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(PAGE_NOTICE_MS)
        notice = null
    }
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        PhonePageBar(pages, { notice = it })
        PageContent(pages, Modifier.weight(1f).fillMaxWidth())
        notice?.let { Text(it, Modifier.fillMaxWidth().background(Nadi2Theme.colors.muted).padding(horizontal = 14.dp, vertical = Nadi2Spacing.sm).navigationBarsPadding(), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.caption) }
    }
}

/** The preference that remembers the space whose chats show. */
internal const val SPACE_KEY = "spaces.shown"

/** The preference with the bot whose chat was opened last, as `spaceId/botId`; empty when nobody is signed in. For Siri. */
internal const val LAST_CHAT_KEY = "chat.last"

/** The list's row for a bot's chat, if the list has it yet. */
private fun ChatList.botRow(botId: String): ChatRow? = row(ChatRow.Kind.BOT, botId)

private fun ChatList.foundRow(found: SearchTarget): ChatRow? = found.groupId?.let { row(ChatRow.Kind.GROUP, it) } ?: botRow(found.botId).takeIf { found.groupId == null }

/** Whether this is the chat [alert] is about. */
private fun ChatRow.isOf(alert: ChatAlert): Boolean = !alert.elsewhere && if (alert.groupId != null) kind == ChatRow.Kind.GROUP && id == alert.groupId else kind == ChatRow.Kind.BOT && id == alert.botId

/** How the bots of a space look, for a chat that another of them works in. */
private fun ChatList.botsOf(spaceId: String?): List<ChatMember> = spaces.firstOrNull { it.spaceId == spaceId }?.rows.orEmpty()
    .filter { it.kind == ChatRow.Kind.BOT }.map { ChatMember(it.id, it.name, it.color.orEmpty(), it.logoAvatar) }

/** An archived bot as a chat row, for its read-only chat. */
internal fun ArchivedBot.toChatRow() = ChatRow(
    id = id,
    kind = ChatRow.Kind.BOT,
    name = name,
    preview = preview,
    updatedAt = null,
    color = color,
    memberColors = emptyList(),
    pinned = false,
    unread = false,
    spaceId = spaceId,
    logoAvatar = logoAvatar,
)

/** A chat row for a bot a template just made, which the list may not have yet. */
private fun TemplateBot.toChatRow() = ChatRow(
    id = id,
    kind = ChatRow.Kind.BOT,
    name = name,
    preview = "",
    updatedAt = null,
    color = color,
    memberColors = emptyList(),
    pinned = false,
    unread = false,
    spaceId = spaceId,
    logoAvatar = logoAvatar,
)

/** A chat row for a bot the list may not have yet, such as one just created. */
internal fun BotProfile.toChatRow() = ChatRow(
    id = id,
    kind = ChatRow.Kind.BOT,
    name = name,
    preview = "",
    updatedAt = null,
    color = color,
    memberColors = emptyList(),
    pinned = false,
    unread = false,
    logoAvatar = logoAvatar,
)

/** Types what the person says in the chat, where the server transcribes and this device records. */
@Composable
private fun rememberDictation(session: SessionManager, routes: Set<ServerRoute>, scope: CoroutineScope, row: ChatRow): Dictation? {
    if (!recordingAvailable || ServerRoute.TRANSCRIBE !in routes) return null
    val language by rememberUpdatedState(LocalAppLanguage.current)
    val recorder = LocalVoiceRecorder.current
    val dictation = remember(row.key) {
        val transport = session.appTransport { row.spaceId }
        val voice = VoiceApi(transport)
        Dictation(
            scope, ready = { voice.settings().map { it.transcribe } }, consent = { session.consent.check(transport, row.spaceId, "POST", "/voice/transcribe", JsonObject(emptyMap())) },
            transcribe = { voice.transcribe(it, language.substringBefore('-')) }, recorder,
        )
    }
    DisposableEffect(dictation) { onDispose { dictation.leave() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { dictation.leave() }
    return dictation
}

/** Reads the chat's messages aloud while it is open, where the server speaks and this device plays it. */
@Composable
private fun rememberReadAloud(session: SessionManager, routes: Set<ServerRoute>, scope: CoroutineScope, row: ChatRow, sideThreadId: String?): ReadAloud? {
    if (!speechPlaybackAvailable || ServerRoute.SPEAK !in routes) return null
    val speed = LocalSpeechSpeed.current
    val aloud = remember(sideThreadId) { ReadAloud(ChatApi(session.appTransport(sideThreadId) { row.spaceId }), scope, speed::value) }
    LaunchedEffect(aloud) { aloud.check(row.id.takeIf { row.kind == ChatRow.Kind.BOT }) }
    DisposableEffect(aloud) { onDispose { aloud.stop() } }
    return aloud
}

private suspend fun saveChatSwitches(session: SessionManager, change: AccountChat): Boolean {
    val switches = PreferencesUpdateRequest.ChatPreferences(change.modelPicker, change.streamReplies, change.sounds, change.unifiedInbox)
    return session.appApi().preferencesUpdate(PreferencesUpdateRequest(chatPreferences = switches)) is Nadi2Result.Success
}
