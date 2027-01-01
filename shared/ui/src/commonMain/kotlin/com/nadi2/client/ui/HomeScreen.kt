package com.nadi2.client.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.api.app.PreferencesUpdateRequest
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.downloadFile
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.currentClientKind
import com.nadi2.client.core.getOrNull
import com.nadi2.client.core.map
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.apps.AppLogos
import com.nadi2.client.data.apps.AppsApi
import com.nadi2.client.data.apps.AppsStore
import com.nadi2.client.data.apps.TeamChatsApi
import com.nadi2.client.data.apps.TeamChatsStore
import com.nadi2.client.data.artifacts.Artifact
import com.nadi2.client.data.artifacts.ArtifactsApi
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.auth.AiSharingApi
import com.nadi2.client.data.auth.AppApiAccountAccess
import com.nadi2.client.data.auth.AppApiAccountData
import com.nadi2.client.data.auth.AppApiAccountSettings
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SocialSignIn
import com.nadi2.client.data.billing.AppApiBilling
import com.nadi2.client.data.billing.Referral
import com.nadi2.client.data.billing.creditBalance
import com.nadi2.client.data.boards.BoardsApi
import com.nadi2.client.data.boards.BoardsStore
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.bots.ArchivedBot
import com.nadi2.client.data.bots.AvatarDesigner
import com.nadi2.client.data.bots.BotAccessApi
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.data.bots.BotTemplatesApi
import com.nadi2.client.data.bots.BotTemplatesStore
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.GroupEnd
import com.nadi2.client.data.chats.endOf
import com.nadi2.client.data.vault.savedContacts
import com.nadi2.client.data.chats.ChatSearch
import com.nadi2.client.data.chats.SearchTarget
import com.nadi2.client.data.chats.SpaceOrganization
import com.nadi2.client.data.computers.ComputersApi
import com.nadi2.client.data.links.AppLink
import com.nadi2.client.data.links.AppPlace
import com.nadi2.client.data.links.NewerChatSwitches
import com.nadi2.client.data.links.TrustedLinks
import com.nadi2.client.data.models.AppApiModelRoles
import com.nadi2.client.data.models.AppApiProviderRepository
import com.nadi2.client.data.models.OwnModel
import com.nadi2.client.data.models.OwnModelsReader
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.offline.KeptFiles
import com.nadi2.client.data.offline.KeptList
import com.nadi2.client.data.offline.KeptValue
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.data.offline.OfflineFill
import com.nadi2.client.data.onboarding.AppApiOnboarding
import com.nadi2.client.data.onboarding.FirstStep
import com.nadi2.client.data.onboarding.checklist
import com.nadi2.client.data.pages.PinnedPage
import com.nadi2.client.data.pages.readPage
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.point.PointChat
import com.nadi2.client.data.point.PointComputer
import com.nadi2.client.data.point.pointBots
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.serverRoutes
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.data.settings.ListDensity
import com.nadi2.client.data.spaces.InviteLink
import com.nadi2.client.data.spaces.InviteLinksApi
import com.nadi2.client.data.spaces.SpacesApi
import com.nadi2.client.data.thread.AttachmentLimits
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.FileSource
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.data.thread.PinsStore
import com.nadi2.client.data.thread.SlashAction
import com.nadi2.client.data.thread.SpaceFiles
import com.nadi2.client.data.thread.appApiFileUploader
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.ui.apps.AppCards
import com.nadi2.client.ui.apps.AppConnectPage
import com.nadi2.client.ui.apps.AppLogoPainters
import com.nadi2.client.ui.apps.AppsTab
import com.nadi2.client.ui.apps.AppsViewModel
import com.nadi2.client.ui.apps.ConnectPages
import com.nadi2.client.ui.apps.LocalAppCards
import com.nadi2.client.ui.apps.LocalAppLogos
import com.nadi2.client.ui.apps.LocalTeamChats
import com.nadi2.client.ui.apps.PhoneAppCategoryPage
import com.nadi2.client.ui.apps.PhoneAppConnectPage
import com.nadi2.client.ui.apps.addCustomChoices
import com.nadi2.client.ui.apps.PhoneAppPage
import com.nadi2.client.ui.apps.appSignInMode
import com.nadi2.client.ui.apps.loopbackReturn
import com.nadi2.client.ui.apps.title
import com.nadi2.client.ui.artifacts.ArtifactBots
import com.nadi2.client.ui.artifacts.ArtifactNotice
import com.nadi2.client.ui.artifacts.ArtifactsPage
import com.nadi2.client.ui.artifacts.ArtifactsViewModel
import com.nadi2.client.ui.artifacts.PhoneArtifactViewer
import com.nadi2.client.ui.artifacts.PhoneArtifactsContent
import com.nadi2.client.ui.artifacts.PhoneArtifactsPage
import com.nadi2.client.ui.artifacts.PhoneBotArtifactsPage
import com.nadi2.client.ui.boards.ChatDocks
import com.nadi2.client.ui.boards.ChatWidthModel
import com.nadi2.client.ui.boards.DockPlace
import com.nadi2.client.ui.boards.LocalDockPlace
import com.nadi2.client.ui.boards.PhoneBoards
import com.nadi2.client.ui.bots.BotStates
import com.nadi2.client.ui.bots.FollowBots
import com.nadi2.client.ui.bots.LocalBotStates
import com.nadi2.client.ui.boards.BoardItemPane
import com.nadi2.client.ui.boards.BoardsDialogs
import com.nadi2.client.ui.boards.BoardsPane
import com.nadi2.client.ui.boards.BoardsSidebar
import com.nadi2.client.ui.boards.BoardsViewModel
import com.nadi2.client.ui.boards.ReadsBoards
import com.nadi2.client.ui.boards.listFitsBesideBoardItem
import com.nadi2.client.ui.boards.phoneBoardsPages
import com.nadi2.client.ui.calls.CallBarUnder
import com.nadi2.client.ui.calls.callBar
import com.nadi2.client.ui.calls.CallHome
import com.nadi2.client.ui.calls.CallLayer
import com.nadi2.client.ui.calls.CallNeeds
import com.nadi2.client.ui.calls.LocalCalls
import com.nadi2.client.ui.calls.failuresAloud
import com.nadi2.client.ui.cards.CardPlace
import com.nadi2.client.ui.cards.NewRoutine
import com.nadi2.client.ui.chat.LocalMarkHost
import com.nadi2.client.ui.chat.MarkHost
import com.nadi2.client.ui.chat.MarkPictureLayer
import com.nadi2.client.ui.chat.TeamChatQuestions
import com.nadi2.client.ui.chat.TeamChatQuestionsPage
import com.nadi2.client.ui.chat.TeamChatQuestionsPane
import com.nadi2.client.ui.chat.WaitingTeamChat
import com.nadi2.client.ui.chat.WaitingTeamChatsSection
import com.nadi2.client.ui.components.ListOffline
import com.nadi2.client.ui.components.LocalListOffline
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.LocalServerHost
import com.nadi2.client.ui.components.LocalTextSelecting
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.TextSelecting
import com.nadi2.client.ui.components.endsTextSelection
import com.nadi2.client.ui.computers.BotComputers
import com.nadi2.client.ui.computers.ComputerAppRequests
import com.nadi2.client.ui.computers.ComputerAsker
import com.nadi2.client.ui.computers.ComputerProfileRow
import com.nadi2.client.ui.computers.ComputersArea
import com.nadi2.client.ui.computers.FullComputer
import com.nadi2.client.ui.computers.LocalBotComputer
import com.nadi2.client.ui.computers.LocalBotComputers
import com.nadi2.client.ui.computers.LocalScreenDrawing
import com.nadi2.client.ui.computers.PhoneComputerPage
import com.nadi2.client.ui.computers.listFitsBesideOpenChat
import com.nadi2.client.ui.computers.screenWebAvailable
import com.nadi2.client.ui.drawings.LocalMessageDrawings
import com.nadi2.client.ui.drawings.MessageDrawings
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.ImageViewerHost
import com.nadi2.client.ui.files.ImageViewerLayer
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.LocalImageViewerHost
import com.nadi2.client.ui.files.LocalPictureReader
import com.nadi2.client.ui.files.PictureReader
import com.nadi2.client.ui.files.platformFileCacheDisk
import com.nadi2.client.ui.files.rememberPictureClipboard
import com.nadi2.client.ui.groups.DeleteGroupDialog
import com.nadi2.client.ui.groups.GroupSettingsPane
import com.nadi2.client.ui.groups.NewGroupFlow
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.meetings.ClosesMeetingPage
import com.nadi2.client.ui.meetings.LocalMeetings
import com.nadi2.client.ui.meetings.LocalOpenMeeting
import com.nadi2.client.ui.meetings.MeetingScreen
import com.nadi2.client.ui.offline.LocalOfflineFill
import com.nadi2.client.ui.offline.LocalOfflineStore
import com.nadi2.client.ui.offline.rememberOfflineDisk
import com.nadi2.client.ui.offline.rememberOfflineStore
import com.nadi2.client.ui.pages.AllSpacesTitle
import com.nadi2.client.ui.pages.CoversNativeViews
import com.nadi2.client.ui.pages.LayersOverNativeViews
import com.nadi2.client.ui.pages.LocalAllPagePreviews
import com.nadi2.client.ui.pages.LocalPageHost
import com.nadi2.client.ui.pages.PageDesk
import com.nadi2.client.ui.pages.PageHost
import com.nadi2.client.ui.pages.PageLayers
import com.nadi2.client.ui.pages.PagePins
import com.nadi2.client.ui.pages.PagePreviews
import com.nadi2.client.ui.pages.PageReads
import com.nadi2.client.ui.pages.PageRequest
import com.nadi2.client.ui.pages.PagesPane
import com.nadi2.client.ui.pages.PagesSidebar
import com.nadi2.client.ui.pages.PagesWay
import com.nadi2.client.ui.pages.PhoneListedPage
import com.nadi2.client.ui.pages.PhonePagesPage
import com.nadi2.client.ui.pages.PhonePagesPlace
import com.nadi2.client.ui.pages.PinnedPagesSection
import com.nadi2.client.ui.pages.SharedPagePane
import com.nadi2.client.ui.pages.SharedPagesSidebar
import com.nadi2.client.ui.pages.pagesPlace
import com.nadi2.client.ui.pages.phoneListedPages
import com.nadi2.client.ui.pages.rememberHiddenWebs
import com.nadi2.client.ui.pages.rememberPagePreviewRenderer
import com.nadi2.client.ui.pages.sharedPages
import com.nadi2.client.ui.photo.BotPhotos
import com.nadi2.client.ui.photo.LocalBotPhotos
import com.nadi2.client.ui.phone.PhoneSystemLinks
import com.nadi2.client.data.apps.TeamChat
import com.nadi2.client.data.needsyou.NeedsYouState
import com.nadi2.client.data.needsyou.WaitingCard
import com.nadi2.client.ui.components.overKeyboard
import com.nadi2.client.ui.needsyou.LocalNeedsYou
import com.nadi2.client.ui.needsyou.NeedsYou
import com.nadi2.client.ui.needsyou.NeedsYouButton
import com.nadi2.client.ui.needsyou.NeedsYouPage
import com.nadi2.client.ui.needsyou.NeedsYouPane
import com.nadi2.client.ui.needsyou.NeedsYouTitle
import com.nadi2.client.ui.pointask.LocalPointAsk
import com.nadi2.client.ui.pointask.PointAskOffer
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.boards_new
import com.nadi2.client.ui.resources.boards_title
import com.nadi2.client.ui.resources.chat_bot_profile
import com.nadi2.client.ui.resources.group_deleted
import com.nadi2.client.ui.resources.group_settings
import com.nadi2.client.ui.resources.group_too_few_bots
import com.nadi2.client.ui.resources.home_all_spaces
import com.nadi2.client.ui.resources.page_pins_title
import com.nadi2.client.ui.resources.page_shared_tab
import com.nadi2.client.ui.resources.place_bots
import com.nadi2.client.ui.resources.rail_artifacts
import com.nadi2.client.ui.resources.rail_connect
import com.nadi2.client.ui.resources.rail_usage
import com.nadi2.client.ui.resources.settings_style_request
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.resources.settings_your_account
import com.nadi2.client.ui.resources.space_settings
import com.nadi2.client.ui.resources.split_resize_item
import com.nadi2.client.ui.resources.team_asks_close
import com.nadi2.client.ui.resources.usage_credit
import com.nadi2.client.ui.spaces.JoinQuestion
import com.nadi2.client.ui.spaces.LocalSpaceName
import com.nadi2.client.ui.spaces.Organizations
import com.nadi2.client.ui.spaces.PhoneSpaceSettings
import com.nadi2.client.ui.spaces.PhoneSpaceSettingsPage
import com.nadi2.client.ui.spaces.SpaceSettingsPage
import com.nadi2.client.ui.spaces.SpaceSettingsPane
import com.nadi2.client.ui.spaces.SpaceSettingsQuestions
import com.nadi2.client.ui.spaces.SpaceSettingsSidebar
import com.nadi2.client.ui.spaces.SwitchFailed
import com.nadi2.client.ui.spaces.spaceSettingsPages
import com.nadi2.client.ui.speech.LocalSpeechSpeed
import com.nadi2.client.ui.speech.LocalSystemSpeech
import com.nadi2.client.ui.speech.LocalVoiceRecorder
import com.nadi2.client.ui.speech.SpeechSpeed
import com.nadi2.client.ui.speech.VoiceTyping
import com.nadi2.client.ui.templates.BotTemplatesFlow
import com.nadi2.client.ui.templates.BotTemplatesViewModel
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Motion
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.video.LocalVideoHost
import com.nadi2.client.ui.video.VideoHost
import com.nadi2.client.ui.video.VideoLayer
import kotlin.reflect.KProperty
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The places of the signed-in home: a computer's icon bar has them all. On a phone Settings is a
 * sheet over the chat list.
 */
enum class Destination(val title: StringResource) {
    CHATS(Res.string.place_bots),

    /** The pages of the shown Space. On a computer only. */
    PAGES(Res.string.page_pins_title),
    ARTIFACTS(Res.string.rail_artifacts),
    BOARDS(Res.string.boards_title),
    USAGE(Res.string.rail_usage),
    CONNECT(Res.string.rail_connect),
    SPACE_SETTINGS(Res.string.space_settings),

    /** The pages others shared with the person, which are of no Space. On a computer only: a phone has them in Artifacts. */
    SHARED_PAGES(Res.string.page_shared_tab),
    SETTINGS(Res.string.settings_title),
    ;

    /** On a computer, has a second sidebar beside the icon bar: the chat list, the pages, the boards, or the pages of Usage or of settings. */
    val hasSecondSidebar: Boolean get() = this == CHATS || this == PAGES || this == SHARED_PAGES || this == BOARDS || this == USAGE || this == SPACE_SETTINGS || this == SETTINGS
}

/**
 * The signed-in home. On a phone the chat list fills the screen, and a chat slides in over
 * it ([PhonePages]); Settings is a sheet ([PhoneSettingsSheet]). A wide window is grey with rounded panels on it:
 * a strip runs across the top (the sidebar button, the open chat's name, the profile button; in
 * Settings only a close button), the icon bar sits at the left under it and always stays, beside
 * it a second sidebar follows the chosen place (the chat list for Bots and the boards for Boards, which
 * can collapse; the sections for Settings), and the open chat or page fills the rest.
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
    /** Where chats and files are kept for reading without a connection; null keeps nothing. */
    offlineDisk: OfflineDisk? = rememberOfflineDisk(),
    /** Has what the session before this one left unsent, when it was the same account's. */
    keeper: DraftsKeeper = remember(session) { DraftsKeeper() },
) {
    val scope = rememberCoroutineScope()
    val offline = rememberOfflineStore(session, signedIn, preferences, offlineDisk)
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
    val drafts = remember(signedIn) { keeper.drafts(scope) { row -> appApiFileUploader(session.appTransport { row.spaceId }) } }
    // Signed out, nothing more is sent.
    DisposableEffect(drafts) {
        keeper.opened()
        onDispose { keeper.closed(drafts, signedIn, session.state.value) }
    }
    LaunchedEffect(drafts) {
        drafts.sendWaiting { row, sideChatId, draft, life -> chatStore(session, signedIn, row, sideChatId, life, draft.files, offline) }
        // The device knows whose this is also without a connection.
        offline?.user()?.let { drafts.owner = it }
    }
    val switched = organization.turn > 0
    key(organization.turn) {
        CompositionLocalProvider(LocalOfflineStore provides offline) {
            OrganizationHome(
                session, signedIn, organizations, drafts, settings, if (switched) Destination.CHATS else initialDestination, chatPane, chatPaneHeader, preferences,
                if (switched) HomeStart(found = organization.target) else start, notifications, commands, sale, purchases, social,
            )
        }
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
    val offline = LocalOfflineStore.current
    val fillScope = rememberCoroutineScope()
    val fill = remember(offline) { offline?.let { OfflineFill(it, fillScope) { space -> session.appApi { space } } } }
    // Bot photos are read with this session's token, and kept while it lasts.
    val photos = remember(signedIn) {
        val transport = session.appTransport()
        BotPhotos { path ->
            if (offline == null) transport.bytes(path) else offline.bytes(path, { Nadi2Result.Success(it) }) { transport.bytes(path).let { it to it.getOrNull() } }
        }
    }
    // Chat files are read with this session's token and kept on disk by id; signing out empties the store.
    val download = remember(signedIn) {
        val inSpaces = HashMap<String?, AppApiTransport>()
        val read: suspend (String, FileSource?, suspend (ByteArray, Int) -> Unit) -> Nadi2Result<*> = { id, source, onChunk ->
            when (source) {
                is SpaceFiles -> source.api.download(id, onChunk)
                is ChatTarget -> inSpaces.getOrPut(source.spaceId) { session.appTransport { source.spaceId } }.downloadFile(id, source.botId, source.groupId, onChunk = onChunk)
                null -> Nadi2Result.Failure(Nadi2Error.Unexpected(AppMessages.FILE_CANNOT_OPEN))
            }
        }
        read
    }
    val chatFiles = remember(download) {
        platformFileCacheDisk()?.let { KeptFiles(it, offline) }?.let { ChatFiles(ChatFileCache(it, download)) }
    }
    // Where no file is kept, a picture is read when it is copied.
    val pictureReader = remember(download) {
        PictureReader { id, source ->
            val once = ChatFileCache(MemoryFileCacheDisk(), download)
            once.file(id, source).map { once.read(it) ?: ByteArray(0) }
        }
    }
    val pictureClipboard = rememberPictureClipboard()
    DisposableEffect(chatFiles, pictureClipboard) {
        onDispose {
            if (session.state.value !is SessionState.SignedIn) {
                chatFiles?.clear()
                pictureClipboard?.forget()
            }
        }
    }
    val viewer = remember(signedIn) { ImageViewerHost() }
    val marking = remember(signedIn) { MarkHost() }
    val videos = remember(signedIn) { VideoHost() }
    val language by rememberUpdatedState(LocalAppLanguage.current.substringBefore('-'))
    val pageReads = remember(signedIn) { PageReads { request -> readPage(session.appTransport { request.spaceId }, request.pageId, language) } }
    val pages = remember(pageReads) { PageHost(pageReads) }
    val previewRenderer = rememberPagePreviewRenderer()
    val pagePreviews = remember(pageReads, previewRenderer) { previewRenderer?.let { PagePreviews(pageReads, it) } }
    val webs = rememberHiddenWebs()
    val drawingsScope = rememberCoroutineScope()
    val drawings = remember(webs) { webs?.let { MessageDrawings(it, drawingsScope) } }
    val menus = remember(signedIn) { MenuHost() }
    val connect = remember(signedIn) { ProviderConnect(AppApiProviderRepository(session.appTransport(), currentClientKind().removeSuffix("-native"), ofSpace = false)) }
    // App Connect: the apps and accounts of each Space, and the catalog's logos kept on disk.
    val appsScope = rememberCoroutineScope()
    val browser = LocalUriHandler.current
    val appCards = remember(signedIn) {
        val openPage = { url: String -> runCatching { browser.openUri(url) }.isSuccess }
        val connectPages = ConnectPages(openPage, loopbackReturn(openPage))
        AppCards { space -> AppsViewModel(AppsStore(AppsApi(session.appTransport { space }), appSignInMode(openPage)), appsScope, connectPages) }
    }
    val appSettings by settings.settings.collectAsStateWithLifecycle()
    val speechSpeed = remember { SpeechSpeed(preferences) }
    val stateScope = rememberCoroutineScope()
    val botStates = remember(signedIn) { BotStates(stateScope) }
    val appLogos = remember(signedIn) {
        AppLogoPainters(AppLogos(AppsApi(session.appTransport()), KeptFiles(platformFileCacheDisk() ?: MemoryFileCacheDisk(), offline)))
    }
    CompositionLocalProvider(
        LocalViewModelStoreOwner provides owner,
        LocalBotPhotos provides photos,
        LocalChatFiles provides chatFiles,
        LocalPictureReader provides pictureReader,
        LocalImageViewerHost provides viewer,
        LocalMarkHost provides marking,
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
        LocalBotStates provides botStates,
        LocalOfflineFill provides fill,
    ) {
        val shows = LocalScreenDrawing.current != null || screenWebAvailable
        val computers = viewModel(key = "bot-computers") { BotComputers(shows, preferences) { space -> ComputersApi(session.appTransport { space }) } }
        val density = LocalDensity.current
        CompositionLocalProvider(LocalBotComputers provides computers) { Box(Modifier.fillMaxSize().onSizeChanged { computers.windowWidth = with(density) { it.width.toDp() } }) {
            // While the viewer or a menu is open, a screen reader reads only that.
            val covered = viewer.request != null || marking.request != null || videos.request != null || menus.request != null
            Box(if (covered) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) {
                HomeContent(session, signedIn, organizations, drafts, connect, settings, initialDestination, chatPane, chatPaneHeader, preferences, start, notifications, commands, sale, purchases, social)
            }
            if (pages.fullSize) FullSizePage(pages)
            computers.open?.takeIf { computers.full }?.let { FullComputer(computers, it) }
            PageLayers(pages)
            LocalCalls.current?.let { CallLayer(it) }
            ImageViewerLayer(viewer)
            MarkPictureLayer(marking)
            VideoLayer(videos)
            MenuLayer(menus)
            if (covered) CoversNativeViews()
        } }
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
    val offline = LocalOfflineStore.current
    val fill = LocalOfflineFill.current
    val store = remember(signedIn) {
        val kept = offline?.let { KeptList(it, organizations.state.value.home, fill) }
        ChatListStore({ space -> session.appTransport { space } }, scope, onSessionRefused = { session.onSessionRefused(signedIn.token) }, kept = kept)
    }
    DisposableEffect(store) {
        store.start()
        onDispose { store.stop() }
    }
    AppInSight(store::left, store::returned) { scope.launch { store.reconnect() } }
    FollowBots(store)
    // The list hears first that the server is back, also for chats that are not open.
    LaunchedEffect(store, drafts) {
        store.state.map { it.live && !it.unreachable }.distinctUntilChanged().filter { it }.collect { drafts.stores.online() }
    }
    // What was shown before the person looked away is read; what comes after is not.
    LaunchedEffect(store, notifications) {
        notifications.appActive.collect { active ->
            drafts.stores.inFront(active)
            store.inFront(active)
        }
    }
    // What opens the bot that draws the others, once the rest of the home is there to open it in.
    val openDesigner = remember(signedIn) { arrayOfNulls<suspend (String) -> Boolean>(1) }
    // The same for the settings of Point and Ask.
    val openPointAsk = remember(signedIn) { arrayOf({}) }
    val shownSpaceId = { preferences.string(SPACE_KEY) }
    val recorder = LocalMeetings.current
    val calls = LocalCalls.current
    val settingsModel = viewModel {
        SettingsViewModel(
            settings,
            server = signedIn.config.host,
            loadAccount = {
                val inSeveral = (session.appApi().organizationsList() as? Nadi2Result.Success)?.value?.organizations.orEmpty().size > 1
                val newer = NewerChatSwitches(session.appTransport()).read()
                (session.appApi().me() as? Nadi2Result.Success)?.value?.let { Account(it.name, it.email, signedIn.config.host, pictureUrl = it.image, timeZone = it.timezone, language = it.locale, id = it.userId, chat = it.chatPreferences?.let { chat -> AccountChat(chat.composerModelPicker, chat.streamReplies, chat.notificationSounds, chat.unifiedInbox.takeIf { inSeveral }, newer.openLinks, newer.shortReplies) }, calls = it.phoneCallsEnabled) }
            },
            // What is recorded is saved, and a call ended, while the app is still theirs.
            signOut = {
                calls?.signingOut()
                recorder?.signedOut()
                session.signOut()
            },
            saveZone = { zone ->
                val saved = session.appApi().preferencesUpdate(PreferencesUpdateRequest(timezone = zone)) is Nadi2Result.Success
                if (saved) HomeNoticesViewModel.keep(preferences, TimeZone.currentSystemDefault().id, zone)
                saved
            },
            saveChat = { change ->
                val newer = NewerChatSwitches(session.appTransport())
                change.openLinks?.let { newer.saveOpenLinks(it) } ?: change.shortReplies?.let { newer.saveShortReplies(it) } ?: saveChatSwitches(session, change)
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
    LaunchedEffect(account.id) { account.id?.let { drafts.owner = it } }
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
            onDeleted = {
                recorder?.accountDeleted()
                session.onAccountDeleted(signedIn.token)
            },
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
    val boardsSidebar = viewModel(key = "boards-sidebar") { SidebarViewModel(preferences, SidebarViewModel.KEY_BOARDS_EXPANDED) }
    val boardsSidebarState by boardsSidebar.state.collectAsStateWithLifecycle()
    val pagesSidebar = viewModel(key = "pages-sidebar") { SidebarViewModel(preferences, SidebarViewModel.KEY_PAGES_EXPANDED) }
    val pagesSidebarState by pagesSidebar.state.collectAsStateWithLifecycle()
    val settingsSidebar = viewModel(key = "settings-sidebar") { SidebarViewModel(preferences, SidebarViewModel.KEY_SETTINGS_EXPANDED) }
    val settingsSidebarState by settingsSidebar.state.collectAsStateWithLifecycle()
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
    val appCards = LocalAppCards.current!!
    val showSpace: (String?) -> Unit = { id ->
        val from = spaceNow()?.spaceId
        if (id != null && id != from) {
            leftOpen[from] = openChat
            openChat = leftOpen[id]
            // The place stays, and what was open in it for the other space closes.
            appCards.modelIn(id).showTab(appCards.modelIn(from).tab.value)
            appCards.modelIn(from).run {
                open(null)
                showCategory(null)
                forBot(null)
            }
            shownSpace = id
            preferences.setString(SPACE_KEY, id)
            state.list.spaces.firstOrNull { it.spaceId == id }?.let(organizations::follow)
        }
    }
    // From the tabs or a phone's menu: a space, or null for "All".
    val selectSpace: (String?) -> Unit = { id ->
        allChats = id == null
        showSpace(id)
    }
    // A chat opens in its own space.
    // The team chat whose questions stand in the chat's place, on a computer.
    var teamChat by remember { mutableStateOf<WaitingTeamChat?>(null) }
    // Whether the window shows the chat list and the chat side by side, set where that is decided below.
    var wide by remember { mutableStateOf(true) }
    // The page of what needs the person stands there too. On a phone a chat opened from it lies over it.
    var needsYouOpen by remember { mutableStateOf(false) }
    val openRow: (ChatRow) -> Unit = { row ->
        recorder?.close()
        teamChat = null
        needsYouOpen = false
        showSpace(row.spaceId)
        store.chosen(row)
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
    // With a scope of its own these are the models one space has instead of the account's.
    val spaceModelsIn: (CoroutineScope?) -> SpaceModelsViewModel = { own ->
        SpaceModelsViewModel(
            loadCatalog = { botsIn(it).models() },
            loadOwnModels = { space ->
                session.appApi { space }.botsList().map { bots ->
                    bots.filter { it.modelProvider != null && it.modelId != null && it.archivedAt == null }.map { OwnModelBot(it.id, it.name) }
                }
            },
            clearModel = { space, botId -> botsIn(space).saveModels(botId, BotModels(main = null)) },
            rolesIn = { space -> AppApiModelRoles(session.appTransport { space }, ofSpace = own != null) },
            onMainChanged = { for (space in store.state.value.list.spaces.map { it.spaceId } + null) botsIn(space).mainModelChanged() },
            scope = own ?: CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        )
    }
    val spaceModels = viewModel(key = "space-models") { spaceModelsIn(null) }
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
            loadCatalog = { botsIn(it).models().getOrNull() },
            home = session.homeSpace,
            activityIn = { space -> AppApiBilling(session.appTransport { space }) },
        )
    }
    val usageState = usage.state.collectAsStateWithLifecycle().value.inSpace(space?.spaceId)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(usage, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { usage.followLimits() } }
    LaunchedEffect(usage, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { usage.dropOldLimits() } }
    LaunchedEffect(destination, space?.spaceId) {
        usage.showSpace(space?.spaceId)
        if (destination == Destination.USAGE) usage.open()
    }
    // How many files a message may carry and how large, as the server says; its defaults until it answers.
    LaunchedEffect(signedIn) {
        (session.appApi().me() as? Nadi2Result.Success)?.value?.let {
            drafts.owner = it.userId
            drafts.limits = AttachmentLimits.of(it.maxUploadSizeBytes, it.maxAttachmentsPerMessage)
        }
    }
    // The chat whose profile or settings are open (the inspector on a computer, a page on a phone), and the New bot form.
    val panelState = remember { mutableStateOf(start.profileOfBot?.let { ChatKey(ChatRow.Kind.BOT, it) }) }
    var panel by panelState
    // The bot among them. Null closes also the settings of a group, whose id never gets in here.
    val panelOfBot = remember { PanelOfBot(panelState) }
    var profileBot by panelOfBot
    // The bot whose profile opens with its edit form, from the chat list's menu.
    var editBot by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(profileBot) { if (profileBot != editBot) editBot = null }
    // The Artifacts of the space that shows.
    val artifactsSpace = space?.spaceId
    val artifacts = viewModel(key = "artifacts-$artifactsSpace") { ArtifactsViewModel(ArtifactsApi(session.appTransport { artifactsSpace })) }
    val artifactBots = remember(space) { ArtifactBots(space?.rows.orEmpty().filter { it.kind == ChatRow.Kind.BOT }) }
    // App Connect of that space, opened from the icon bar, the chat list, a bot's apps or a chat card.
    val apps = appCards.modelIn(artifactsSpace)
    val appsOpen by apps.open.collectAsState()
    val appsCategory by apps.category.collectAsState()
    // The unified inbox moves between organizations without starting over.
    val organization by organizations.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        snapshotFlow { organization.home }.drop(1).collect { noticesModel.checkCredit() }
    }
    // The boards of that space.
    val boards = viewModel(key = "boards-$artifactsSpace") {
        BoardsViewModel(
            BoardsStore(BoardsApi(session.appTransport { artifactsSpace }), offline?.let { kept -> { name -> KeptValue(kept, "boards:$artifactsSpace:$name") } }),
            preferences, artifactsSpace, store.boardChanges,
        )
    }
    val boardsState = boards.state.collectAsState()
    val docks = viewModel(key = "docks-$artifactsSpace") { ChatDocks(boards, preferences) }
    val besideWidth = viewModel(key = "dock-width") { ChatWidthModel(preferences) }
    val dockBots = rememberUpdatedState(artifactBots)
    val dockPlace = remember(docks, besideWidth, account.id) {
        DockPlace(docks, artifactsSpace, besideWidth, dockBots, account.id, onFullSize = { boardId, item ->
            boards.show(boardId, item)
            destination = Destination.BOARDS
        })
    }
    val boardsNeedList by remember(boards) { derivedStateOf { boards.needsList(boardsState.value) } }
    // Collapses or expands the list of the shown place. None where there is no such list, or it has to stay.
    val toggleSidebar: (() -> Unit)? = when (destination) {
        Destination.CHATS -> sidebar::toggle
        Destination.BOARDS -> if (boardsNeedList) null else boardsSidebar::toggle
        Destination.PAGES, Destination.SHARED_PAGES -> pagesSidebar::toggle
        Destination.SETTINGS, Destination.SPACE_SETTINGS -> settingsSidebar::toggle
        else -> null
    }
    val currentToggleSidebar by rememberUpdatedState(toggleSidebar)
    LaunchedEffect(destination) { if (destination != Destination.CONNECT) apps.forBot(null) }
    SideEffect {
        appCards.openApp = { appId ->
            apps.showTab(AppsTab.ALL)
            apps.open(appId)
            destination = Destination.CONNECT
        }
        appCards.openWeb = { botId -> runCatching { browser.openUri(signedIn.config.webChatUrl(botId)) } }
        appCards.botName = { botId -> state.list.botRow(botId)?.name }
        appCards.spaceOf = { botId -> state.list.botRow(botId)?.spaceId }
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
    var jumpToMessage by remember { mutableStateOf<Pair<Any, ChatJump>?>(null) }
    val finder = remember { ChatSearch({ session.appTransport { it } }, organizations::spacesElsewhere, scope) { organizations.state.value.list.organizations.flatMapTo(HashSet()) { it.pausedSpaceIds } } }
    val openFoundRow: (SearchTarget, ChatRow?) -> Unit = { found, row ->
        if (row != null) {
            found.messageId?.let { jumpToMessage = row.key to ChatJump(it) }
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
    val openFound: (SearchTarget) -> Unit = { found ->
        val row = state.list.foundRow(found)
        // The server can find a chat made elsewhere before the list has it.
        if (row == null && state.list.spaces.any { it.spaceId == found.spaceId }) scope.launch {
            store.refresh()
            store.state.value.list.foundRow(found)?.let { openFoundRow(found, it) }
        } else openFoundRow(found, row)
    }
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
    // An open profile follows the chat: another bot's chat shows that bot, and a group's its settings.
    LaunchedEffect(Unit) {
        snapshotFlow { openChat?.key }.drop(1).collect {
            if (panel != null) panel = openChat?.key
        }
    }
    // The open chat as the list now has it, so a rename or new colour shows at once.
    // The same row as before while nothing in it changed: news of another chat must not draw the open one again.
    val open = openChat?.takeIf { teamChat == null && !(needsYouOpen && wide) }?.let { o -> state.list.row(o.kind, o.id) ?: o }.let { remember(it) { it } }
    val unreadElsewhere = remember(state.list, space?.spaceId) {
        val now = Clock.System.now()
        state.list.spaces.filter { it.spaceId != space?.spaceId }.sumOf { it.unread(now) }
    }
    val pages = LocalPageHost.current
    // A computer has room for one thing beside the chat: the page or the profile.
    LaunchedEffect(pages?.request) { if (pages?.request != null) profileBot = null }
    LaunchedEffect(panel) { if (panel != null) pages?.close() }
    val routes = store.routes.collectAsState().value
    val needsYou = if (ServerRoute.WAITING_CARDS in routes) viewModel(key = "needs-you") { NeedsYou({ space, sideChat -> session.appTransport(sideChat) { space } }, store.cardChanges) } else null
    needsYou?.KeepRead(remember(state.list) { state.list.spaces.map { it.spaceId } })
    val needsYouState = needsYou?.store?.state?.collectAsState()?.value ?: NeedsYouState()
    val anySpaceNeedsYou = remember(needsYouState, state.list) { state.list.spaces.any(needsYouState::needsYou) }
    // The bot's computer opens in the same place. On a phone it is a page over the profile.
    val botComputers = LocalBotComputers.current!!
    SideEffect { botComputers.routes = routes }
    val desktop = Nadi2Theme.isDesktop
    LaunchedEffect(pages?.request, panel) { if (desktop && (pages?.request != null || panel != null)) botComputers.close() }
    LaunchedEffect(botComputers.beside?.id) {
        if (botComputers.beside == null || !desktop) return@LaunchedEffect
        pages?.close()
        profileBot = null
    }
    val features = rememberFeatures(session, routes, botComputers, spaceId = space?.spaceId)
    // The open chat's pinned messages: on a computer their button is in the window's top strip.
    var chatPins by remember { mutableStateOf<PinsStore?>(null) }
    val canReadPages = ServerRoute.READ_PAGE in routes
    val pagePlaces = if (desktop || !wide) pagePlacesOn(routes) else emptySet()
    // A link may have asked for one before the server said that it has none, and a window that changes its width has them elsewhere.
    val pagesWay = remember { PagesWay() }
    // Links are heard by what was here first, so these are read as they are by then.
    val sharedWithMe by rememberUpdatedState(sharedPages())
    val pagesPlaceOf: (Destination) -> Destination = { pagesWay.to(it, store.routes.value, desktop = desktop, wide = wide, sharedWithMe) }
    LaunchedEffect(destination, routes, wide, sharedWithMe) { destination = pagesPlaceOf(destination) }
    // The routine a skill's card asked for, which its bot's profile opens.
    var newRoutine by remember { mutableStateOf<Pair<String, NewRoutine>?>(null) }
    var joining by remember { mutableStateOf<InviteLink?>(null) }
    val trusted = remember(routes) { TrustedLinks(session.appTransport(), routes) }
    // Kept, as everything in the chat is drawn again for new ones.
    val opensAll = account.chat?.openLinks == true
    val links = remember(signedIn, trusted, opensAll, routes) {
        ChatLinks(signedIn.config.baseUrl, trusted, openAll = opensAll, onInvite = { link: InviteLink -> joining = link }.takeIf { ServerRoute.PREVIEW_INVITE in routes })
    }
    // Shows the voice a space has of its own. Set further down, where the settings of a Space are known.
    val showSpaceVoice = remember { arrayOf<(String) -> Unit>({}) }
    val openVoice: ((String?) -> Unit)? = if (ServerRoute.VOICE_SETTINGS in routes) ({ spaceId ->
        scope.launch {
            val ownVoice = spaceId?.takeIf { SpacesApi.OWN_VOICE in store.spaces.ownSettings(it).getOrNull().orEmpty() }
            if (ownVoice != null && ServerRoute.RENAME_SPACE in routes) showSpaceVoice[0](ownVoice) else {
                settingsModel.openPage(SettingsPage.VOICE)
                destination = Destination.SETTINGS
            }
        }
    }) else null
    val selecting = remember { TextSelecting() }
    val askingLinks: @Composable (@Composable () -> Unit) -> Unit = { content ->
        CompositionLocalProvider(LocalChatLinks provides links, LocalOpenVoiceSettings provides openVoice, LocalTextSelecting provides selecting) { LinkPrompt(content) }
    }
    // Set further down, where all it closes is known.
    val meetingOpener = remember { arrayOf({}) }
    val openMeetingFromChat = remember { { meetingOpener[0]() } }
    val openCardPlace: (String, CardPlace) -> Unit = { botId, place ->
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
    }
    val chat: @Composable (ChatRow, Boolean) -> Unit = { row, wide ->
        askingLinks { CompositionLocalProvider(LocalOpenMeeting provides openMeetingFromChat, LocalNeedsYou provides needsYou, LocalDockPlace provides dockPlace) { key(cleared) { OpenChat(
            session, signedIn, row, wide,
            inbox = store,
            unreadElsewhere = unreadElsewhere,
            needsYouElsewhere = needsYouState.needsYouBeside(row, state.list.spaces),
            canReadPages = canReadPages,
            routes = routes, features = features.chat,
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
                    SlashAction.USAGE -> {
                        usage.turnTo(UsagePage.ACTIVITY)
                        destination = Destination.USAGE
                    }
                    else -> {
                        settingsModel.openPage(SettingsPage.GENERAL)
                        destination = Destination.SETTINGS
                    }
                }
            },
            draft = drafts.of(row),
            sideDraft = { drafts.ofSide(row, it) },
            profileOpen = wide && panel != null,
            onSideChat = { if (wide) profileBot = null },
            onAddRoutine = { botId, routine ->
                newRoutine = botId to routine
                profileBot = botId
            },
            onOpenPlace = openCardPlace,
            onBack = { openChat = null },
            onOpenProfile = { panel = if (wide && panel == row.key) null else row.key },
            bots = botsIn(row.spaceId),
            commands = commands,
            jumpRequest = jumpToMessage?.takeIf { it.first == row.key }?.second,
            onJumpHandled = { jumpToMessage = null },
        ) } } }
    }
    val callLanguage by rememberUpdatedState(LocalAppLanguage.current)
    val tellFailure by rememberUpdatedState(failuresAloud())
    val callSpeed = LocalSpeechSpeed.current
    val callNeeds = remember(callSpeed) { CallNeeds(snapshotFlow { callSpeed.value }, { callLanguage.substringBefore('-') }, { tellFailure(it) }) }
    val threads = LocalThreadStores.current
    val keptChats = LocalOfflineStore.current
    SideEffect {
        // A server without calls has no route for them. One that has them can have them off, and says so.
        calls?.offered = account.calls != false
        calls?.home = CallHome(
            wide,
            RunErrorFixes(
                onConnect = {
                    providers.toRoot()
                    settingsModel.openPage(SettingsPage.MODELS)
                    destination = Destination.SETTINGS
                },
                onAddCredit = if (notices.canAddCredit) addCredit else null,
                onResubscribe = if (notices.canManagePlan) openBilling else null,
            ),
            onVoiceSettings = openVoice, onOpenPlace = openCardPlace,
            contacts = { bot -> savedContacts(session.appTransport { bot.spaceId }) },
            needs = callNeeds,
            openChat = { bot ->
                threads.beside(ChatDrafts.storeKey(bot, readOnly = false)) { life ->
                    chatStore(session, signedIn, bot, sideChatId = null, life, drafts.of(bot).files, keptChats, reactions = ServerRoute.REACT in routes)
                }.also { it.start() }
            },
            leaveChat = threads::leaveBeside,
        )
    }
    DisposableEffect(calls, signedIn) { onDispose { calls?.leave() } }
    val meetingPage: @Composable (Boolean) -> Unit = { wide -> recorder?.page?.let { MeetingScreen(recorder, it, wide) } }
    val onArchived: (String) -> Unit = { botId ->
        if (profileBot == botId) profileBot = null
        if (openChat?.kind == ChatRow.Kind.BOT && openChat?.id == botId) openChat = null
        scope.launch { store.refresh() }
        archived.load()
    }
    // The bot that "Delete Writer?" asks about.
    var deleting by remember { mutableStateOf<ChatRow?>(null) }
    // The group that "Delete Penang trip?" asks about.
    var deletingGroup by remember { mutableStateOf<ChatRow?>(null) }
    // What became of a chat that closed by itself.
    var homeNotice by remember { mutableStateOf<StringResource?>(null) }
    // An open group that is gone, here or elsewhere, closes and says why. One the person deletes needs no saying.
    LaunchedEffect(openChat?.key) {
        var group = openChat?.takeIf { it.kind == ChatRow.Kind.GROUP } ?: return@LaunchedEffect
        store.state.collect { now ->
            now.list.row(ChatRow.Kind.GROUP, group.id)?.let { group = it }
            val end = now.list.endOf(group) ?: return@collect
            if (openChat?.key != group.key) return@collect
            openChat = null
            if (deletingGroup?.key != group.key && deleting?.let { it.id in group.memberIds } != true) homeNotice = when (end) {
                GroupEnd.DELETED -> Res.string.group_deleted
                GroupEnd.TOO_FEW_BOTS -> Res.string.group_too_few_bots
            }
        }
    }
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
                    jumpToMessage = row.key to ChatJump(messageId)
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
            readVoices = if (ServerRoute.VOICE_SETTINGS in routes) state.list.botRow(botId)?.let { row -> { VoiceApi(session.appTransport { row.spaceId }).voicesInUse().getOrNull().orEmpty() } } else null,
            sharedSpace = state.list.spaces.firstOrNull { it.spaceId == state.list.botRow(botId)?.spaceId }?.shared != false,
            access = if (ServerRoute.BOT_ACCESS in routes) state.list.botRow(botId)?.let { row -> BotAccessApi(session.appTransport { row.spaceId }) } else null,
            spaceName = state.list.spaces.firstOrNull { it.spaceId == state.list.botRow(botId)?.spaceId }?.title.orEmpty(),
            computer = state.list.botRow(botId)?.takeIf { !wide && botComputers.servedBy(routes) }?.let { row -> { ComputerProfileRow(botComputers, row) } },
            unsaved = drafts.instructions,
            modifier = modifier,
        )
    }
    val panelOf: @Composable (ChatKey, Boolean) -> Unit = { of, wide ->
        when (of.kind) {
            ChatRow.Kind.BOT -> profile(of.id, wide, Modifier)
            ChatRow.Kind.GROUP -> key(of) {
                // The last there was of it, while its settings go away with it.
                val last = remember { arrayOfNulls<ChatRow>(1) }
                (state.list.row(ChatRow.Kind.GROUP, of.id) ?: last[0])?.let { group ->
                    last[0] = group
                    GroupSettingsPane(store, group, state.list.spaces.firstOrNull { it.spaceId == group.spaceId }, routes, wide, onClose = { panel = null }, onDelete = { deletingGroup = group })
                }
            }
        }
    }
    // Each has a question of its own, so that no group is taken for a bot.
    val askToDelete: (ChatRow) -> Unit = { if (it.kind == ChatRow.Kind.GROUP) deletingGroup = it else deleting = it }
    val openNewBot: () -> Unit = { newBot = true }
    var newGroup by remember { mutableStateOf(false) }
    val openNewGroup: (() -> Unit)? = if (ServerRoute.CREATE_GROUP in routes) ({ newGroup = true }) else null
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
        shell.faceOf = { id -> store.state.value.list.botRow(id)?.let { row -> BotFace(id, row.color, row.color?.let { photos?.image(it) }) } }
        onDispose { shell.clear() }
    }
    LaunchedEffect(shell, state.list) { shell.mutableRecentBots.value = recentBots(state.list.spaces.flatMap { space -> space.rows.map { if (it.spaceId == null) it.copy(spaceId = space.spaceId) else it } }, Clock.System.now()) }
    // No bots before the server has said what it takes.
    LaunchedEffect(shell, state.list, openChat, routes) { shell.mutablePointBots.value = if (state.list.spaces.isNotEmpty() && routes.isNotEmpty()) pointBots(state.list, lastChat = preferences.string(LAST_CHAT_KEY)?.substringAfter('/')) else null }
    val thisComputer = LocalBotComputer.current
    val speech = LocalSystemSpeech.current
    val voiceRecorder = LocalVoiceRecorder.current
    val spoken by rememberUpdatedState(LocalAppLanguage.current)
    SideEffect {
        shell.pointVoice = { bot, life ->
            // Asked where the person is, which is not this window.
            val consent = AiConsent()
            state.list.botRow(bot.id)?.let { row ->
                dictationIn(row.spaceId, session, routes, life, voiceRecorder, speech, { spoken }, consent)?.let { dictation -> VoiceTyping(dictation, consent, speech, openVoice?.let { open -> { open(row.spaceId) } }) }
            }
        }
        shell.pointChat = if (ServerRoute.POINT_AND_ASK !in routes) null else { bot ->
            state.list.botRow(bot.id)?.let { row ->
                PointChat.of(drafts.stores, ChatDrafts.storeKey(row), session.consent.questions.map { it.isNotEmpty() }, { thisComputer?.let { PointComputer(it.serverId) } }) { life -> chatStore(session, signedIn, row, sideChatId = null, life, drafts.of(row).files, offline) }
            }
        }
    }
    val files = LocalChatFiles.current
    val logos = LocalAppLogos.current
    val drawings = LocalMessageDrawings.current
    val choices = LocalChatChoices.current
    val host = LocalServerHost.current
    LaunchedEffect(shell, store, photos, files, logos, drawings, choices, host, links) {
        // An invitation in a link is taken in the app's own window, so there it opens in the browser.
        val outside = ChatLinks(links.server, links.trusted, links.openAll)
        shell.aroundMessages = { content ->
            CompositionLocalProvider(
                LocalBotPhotos provides photos, LocalChatFiles provides files, LocalAppLogos provides logos, LocalMessageDrawings provides drawings,
                LocalChatChoices provides choices, LocalServerHost provides host, LocalChatLinks provides outside,
            ) { LinkPrompt(content) }
        }
    }
    SideEffect { shell.busy = openChat?.let { open -> state.list.spaces.any { space -> space.rows.any { it.key == open.key && it.working } } } == true }
    // Chat news becomes a system notification, but for the chat the person is looking at.
    LaunchedEffect(store, notifications) {
        notifications.deliver(store.alerts, isOpen = { destination == Destination.CHATS && recorder?.page == null && openChat?.isOf(it) == true }) { settingsModel.state.value.account.chat?.sounds ?: true }
    }
    // The app icon counts the unread chats of every space. A snoozed chat joins them as it comes back.
    LaunchedEffect(store, notifications) {
        val minutes = flow { while (true) { emit(Unit); delay(1.minutes) } }
        notifications.showUnread(combine(store.state, minutes) { s, _ -> s.list.unread(Clock.System.now()) }) { store.refresh() }
    }
    val searchChats: () -> Unit = {
        destination = Destination.CHATS
        sidebar.setExpanded(true)
        focusSearch++
    }
    // Goes up each time it happens, for what is open further down.
    var uncovered by remember { mutableStateOf(0) }
    // What is asked for from outside the app takes the place of what covers the chats.
    val uncover: () -> Unit = {
        uncovered++
        phoneArtifact = null
        botArtifacts = null
        profileBot = null
        settingsModel.closePage()
        pages?.close()
        botComputers.close()
    }
    val showCommanded: (SearchTarget, ChatRow) -> Unit = { found, row ->
        uncover()
        openFoundRow(found, row)
    }
    // Back to what is recorded: its own chat opens first, in another organization too, and its page over it.
    val openMeeting: () -> Unit = {
        recorder?.meetings?.current?.value?.let { meeting ->
            val of = meeting.state.value.record.chat
            val row = state.list.botRow(of.botId)
            uncover()
            closeArchived()
            destination = Destination.CHATS
            if (row != null) openRow(row)
            val away = of.spaceId?.takeIf { id -> row == null && state.list.spaces.none { it.spaceId == id } }
            if (away == null) recorder.show(meeting)
            else scope.launch {
                if (organizations.has(away)) {
                    recorder.returning = meeting
                    organizations.enter(away, SearchTarget(away, of.botId))
                } else {
                    recorder.show(meeting)
                }
            }
        }
    }
    SideEffect { meetingOpener[0] = openMeeting }
    LaunchedEffect(state.list, state.loaded, openChat?.key, recorder?.returning) {
        val meeting = recorder?.returning ?: return@LaunchedEffect
        val of = meeting.state.value.record.chat
        val open = openChat?.let { it.kind == ChatRow.Kind.BOT && it.id == of.botId } == true
        // A bot that is archived or gone has no chat to open, but its recording still has a page.
        val gone = state.loaded && state.list.spaces.any { it.spaceId == of.spaceId } && state.list.botRow(of.botId) == null
        if (open || gone) recorder.show(meeting)
    }
    ClosesMeetingPage(recorder, openChat?.key, destination, teamChat, needsYouOpen, archivedOpen, pages?.request, botComputers.beside?.id) { page ->
        destination == Destination.CHATS && teamChat == null && !needsYouOpen && archivedOpen == null && pages?.request == null && botComputers.beside == null &&
            openChat.let { it == null || it.kind == ChatRow.Kind.BOT && it.id == page.chat.botId }
    }
    LaunchedEffect(settingsState.openPage, destination) { recorder?.closeInSettings() }
    // A saved page a link named: beside its bot's chat once that is open, or on its own.
    var pageToOpen by remember { mutableStateOf<LinkedPage?>(null) }
    val linkedPage = pageToOpen?.takeIf { it.chat == null || it.chat == openChat?.key }
    LaunchedEffect(openChat?.key, pageToOpen) {
        val linked = linkedPage ?: return@LaunchedEffect
        pages?.open(linked.page, beside = linked.chat)
        // With no chat to stand beside, a computer shows it over the window. A phone always does.
        pages?.fullSize = wide && openChat == null
        if (linked.chat != null || wide) pageToOpen = null
    }
    val pins = if (ServerRoute.SIDEBAR_PINS in routes && canReadPages) viewModel(key = "page-pins") { PagePins({ space -> session.appTransport { space } }, offline) } else null
    val desk = if (canReadPages) viewModel(key = "page-desk") { PageDesk({ space -> session.appTransport { space } }) } else null
    SideEffect {
        pages?.pins = pins
        desk?.routes = routes
        pages?.meet(desk)
    }
    val openPinned: (PinnedPage, String) -> Unit = { page, spaceId ->
        val row = page.groupId?.let { state.list.row(ChatRow.Kind.GROUP, it) } ?: page.botId?.let { state.list.row(ChatRow.Kind.BOT, it) }
        if (row != null) openRow(row) else if (!wide) openChat = null
        pageToOpen = LinkedPage(PageRequest(page.id, page.title, spaceId), row?.key)
    }
    val teamChats = remember(session, artifactsSpace, ServerRoute.TEAM_CHAT_SETTINGS in routes) {
        if (ServerRoute.TEAM_CHAT_SETTINGS in routes) TeamChatsStore(TeamChatsApi(session.appTransport { artifactsSpace })) else null
    }
    val questions = if (ServerRoute.TEAM_CHAT_ASKS in routes) viewModel(key = "team-chat-questions") { TeamChatQuestions({ space -> session.appTransport { space } }, store.routineChanges) } else null
    val waitingCount = needsYouState.count(space?.spaceId) ?: 0
    // Of the shown Space only: "All" has the rows and the dot.
    val needsYouButton: (@Composable () -> Unit)? = if (waitingCount == 0 || allChats && state.list.origins.isNotEmpty()) null else ({
        NeedsYouButton(waitingCount, isOpen = needsYouOpen && wide) {
            recorder?.close()
            closeArchived()
            teamChat = null
            // Pressed again on a computer, it brings back the chat that was open.
            needsYouOpen = !(needsYouOpen && wide)
        }
    })
    val needsYouPane: @Composable () -> Unit = {
        val shown = space?.spaceId
        val rowOf = { card: WaitingCard -> card.groupId?.let { state.list.row(ChatRow.Kind.GROUP, it) } ?: state.list.row(ChatRow.Kind.BOT, card.botId) }
        if (needsYou != null && shown != null) NeedsYouPane(
            needsYou, shown, rowOf,
            onOpen = { card ->
                val row = rowOf(card)
                val teamChatId = card.teamChatId
                if (teamChatId != null) {
                    if (questions != null) {
                        teamChat = questions.waiting.value.firstOrNull { it.chat.id == teamChatId } ?: WaitingTeamChat(TeamChat(teamChatId, card.botId), card.spaceId, 1)
                        if (wide) needsYouOpen = false
                    }
                } else if (row != null) {
                    jumpToMessage = row.key to ChatJump(card.id, toCard = true, card.sideChatId)
                    openRow(row)
                    // On a phone Back leads to this page again.
                    if (!wide) needsYouOpen = true
                }
            },
            onOpenPlace = openCardPlace,
            canWriteRules = ServerRoute.RULE_FROM_CARD in routes,
        )
    }
    val listFeatures = listOfNotNull(questions?.takeIf { desktop }?.let { asked ->
        ListFeature("team-chat-questions") { spaceId ->
            WaitingTeamChatsSection(asked, if (spaceId != null) listOf(spaceId) else spaceIds.filterNotNull(), teamChat) {
                needsYouOpen = false
                teamChat = it
            }
        }
    }) + features.list + listOfNotNull(pins?.let { kept -> ListFeature("pinned-pages") { spaceId -> if (spaceId != null) PinnedPagesSection(kept, spaceId) { openPinned(it, spaceId) } } })
    val linkedPageAlone = !wide && pageToOpen?.chat == null && pageToOpen != null && pages?.request == pageToOpen?.page
    // Set further down, where the settings of the Space are known.
    val openSpaceSettings = remember { arrayOf<(SpaceSettingsPage?) -> Unit>({}) }
    val spaceSettingsPage = remember { arrayOf<() -> SpaceSettingsPage?>({ null }) }
    fun showPlace(place: AppPlace) {
        uncover()
        fun settings(page: SettingsPage) {
            if (page in ServedSettingsPages && page !in settingsModel.state.value.served) settingsModel.closePage() else settingsModel.openPage(page)
            destination = Destination.SETTINGS
        }
        fun spaceSettings(page: SpaceSettingsPage?) {
            openSpaceSettings[0](page)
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
            AppPlace.ARTIFACTS -> destination = Destination.ARTIFACTS
            AppPlace.PAGES -> {
                if (!wide) sharedWithMe?.chosen = false
                destination = pagesPlaceOf(Destination.PAGES)
            }
            AppPlace.SHARED_PAGES -> destination = pagesPlaceOf(Destination.SHARED_PAGES)
            AppPlace.APPS -> destination = Destination.CONNECT
            AppPlace.USAGE -> destination = Destination.USAGE
            AppPlace.SETTINGS -> destination = Destination.SETTINGS
            AppPlace.GENERAL -> settings(SettingsPage.GENERAL)
            AppPlace.LANGUAGE -> {
                settings(SettingsPage.APPEARANCE)
                if (!wide) settingsModel.openGeneral(GeneralPage.LANGUAGE)
            }
            AppPlace.ACCOUNT -> settings(if (wide) SettingsPage.GENERAL else SettingsPage.ACCOUNT)
            AppPlace.MODELS -> settings(SettingsPage.MODELS)
            AppPlace.APPROVALS -> settings(SettingsPage.APPROVALS)
            AppPlace.VAULT -> settings(SettingsPage.VAULT)
            AppPlace.SPACES -> spaceSettings(null)
            AppPlace.MEMORY -> spaceSettings(SpaceSettingsPage.MEMORY)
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
    val here = HomePlace(destination, openChat?.takeIf { destination == Destination.CHATS }?.let { it.kind to it.id }, settingsState.openPage.takeIf { destination == Destination.SETTINGS }, spaceSettingsPage[0]().takeIf { destination == Destination.SPACE_SETTINGS })
    LaunchedEffect(here) { history.show(here) }
    val goBack: (Int) -> Unit = goBack@{ step ->
        if (step < 0 && recorder?.back() == true) return@goBack
        fun row(place: HomePlace) = place.chat?.let { (kind, id) -> store.state.value.list.row(kind, id) }
        history.go(step) { it.chat == null || row(it) != null }?.let { place ->
            if (place.destination == Destination.CHATS) row(place)?.let(openRow) ?: run { openChat = null }
            place.settings?.let(settingsModel::openPage)
            if (place.destination == Destination.SPACE_SETTINGS) openSpaceSettings[0](place.spaceSettings) else destination = place.destination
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
                // From a place without a list to collapse this leads to the chat list, open.
                AppCommand.ToggleSidebar -> if (destination == Destination.CHATS || wide && (destination == Destination.BOARDS || destination in PagePlaces || destination == Destination.SETTINGS || destination == Destination.SPACE_SETTINGS)) {
                    currentToggleSidebar?.invoke()
                } else {
                    destination = Destination.CHATS
                    sidebar.setExpanded(true)
                }
                AppCommand.Settings -> destination = Destination.SETTINGS
                AppCommand.PointAskSettings -> openPointAsk[0]()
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
                    openChat?.let { panel = if (panel == it.key) null else it.key }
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
    // What the open chat's bot asks of this Mac's own apps.
    ComputerAppRequests(session, store, routes, notifications.appActive, openBot = openChat?.takeIf { it.kind == ChatRow.Kind.BOT && destination == Destination.CHATS })
    // The phone's widgets, share sheet, live card and calendar, on an iPhone.
    PhoneSystemLinks(
        session, store, state.list, routes, drafts, notifications.appActive,
        openBot = openChat?.takeIf { it.kind == ChatRow.Kind.BOT && destination == Destination.CHATS },
        onShow = { showCommanded(SearchTarget(it.spaceId.orEmpty(), it.id), it) },
        onElsewhere = { spaceId, botId -> (spaceId != null && organizations.has(spaceId)).also { if (it) organizations.enter(spaceId!!, SearchTarget(spaceId, botId)) } },
    )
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
        if (ServerRoute.POINT_AND_ASK in routes) PointAskOffer(Modifier.padding(horizontal = 9.dp, vertical = Nadi2Spacing.sm))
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
    SideEffect { boards.takesChanges = ServerRoute.MAKE_BOARD in routes }
    // A phone's place in the row at the bottom. The account's sheet and Usage lie over it and leave it as it was. What a
    // chat leads to is a page over that chat, which goes back to it, and the chats stay the place.
    val placeBefore = remember { arrayOf(Destination.CHATS) }
    val overChats = !wide && (open != null || showArchived || needsYouOpen && needsYou != null || panel != null || teamChat != null || recorder?.page != null)
    val place = when {
        wide -> destination
        overChats -> Destination.CHATS
        PhonePlaces.any { it.destination == destination } -> destination.also { placeBefore[0] = it }
        else -> placeBefore[0]
    }
    val shows: (Destination) -> Boolean = { destination == it || place == it }
    // On a phone Boards starts at the boards each time.
    val boardsLeft = !shows(Destination.BOARDS)
    LaunchedEffect(boards, boardsLeft) {
        if (boardsLeft && !wide) {
            boards.making = false
            boards.leave()
        }
    }
    val askAboutBoard: (ChatRow, String) -> Unit = { bot, words ->
        // After what is there already: the person sends it, or says more in it first.
        val draft = drafts.of(bot).text
        draft.setTextAndPlaceCursorAtEnd(if (draft.text.isBlank()) words else "${draft.text.trimEnd()}\n$words")
        openRow(bot)
        profileBot = null
        destination = Destination.CHATS
    }
    val computer = LocalBotComputer.current
    // Also where the server has no Computers page: a bot that reaches this Mac can still ask.
    val deviceSettings = rememberDeviceSettings(session, routes)
    val pointAsk = LocalPointAsk.current
    val pairs = ServerRoute.PAIR_COMPUTER in routes
    val appsServed = ServerRoute.DEVICE_REQUESTS in routes
    val pointAskServed = ServerRoute.POINT_AND_ASK in routes
    val computers = remember(computer, deviceSettings, pairs, appsServed, pointAsk, pointAskServed) {
        if (computer == null && deviceSettings == null) null else ComputersArea(computer, deviceSettings, pairs, appsServed, pointAsk, pointAskServed)
    }
    val desktopSettings = Nadi2Theme.isDesktop
    val spaceSettings = rememberSpaceSettings(
        session, store, preferences, routes,
        onSpaceRemoved = { gone, next ->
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
        spaceModels = spaceModelsIn,
        catalogIn = { botsIn(it).models().getOrNull() },
    )
    // They are of the Space that shows, whichever that is, and only read while they show.
    val settingsOf = space?.spaceId?.takeIf { shows(Destination.SPACE_SETTINGS) }
    DisposableEffect(spaceSettings, settingsOf) {
        settingsOf?.let(spaceSettings::show)
        onDispose { spaceSettings.leave() }
    }
    val settingsAreas = rememberSettingsAreas(
        session, store, preferences, routes, accountModel, computers, features.settings,
        organizations = organizations,
        providers = connect.repository,
        onArtifacts = { destination = Destination.ARTIFACTS },
        open = destination == Destination.SETTINGS,
    )
    LaunchedEffect(settingsAreas) { settingsModel.serve(settingsAreas.keys) }
    SideEffect {
        spaceSettingsPage[0] = { spaceSettings.state.value.page }
        openSpaceSettings[0] = {
            spaceSettings.open(it)
            destination = Destination.SPACE_SETTINGS
        }
        showSpaceVoice[0] = { id ->
            showSpace(id)
            openSpaceSettings[0](SpaceSettingsPage.VOICE)
        }
        openPointAsk[0] = {
            settingsModel.openPage(SettingsPage.COMPUTERS)
            computers?.openPointAsk()
            destination = Destination.SETTINGS
        }
    }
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
    // One way to choose the Space for whatever page is of it. With one Space there is nothing to choose.
    val spaceChoice: (@Composable () -> Unit)? = if (state.list.spaces.size < 2) null else ({
        // "All" is of the chats. Any other page is of one Space, also while "All" is chosen for them.
        val all = state.list.origins.isNotEmpty() && place == Destination.CHATS
        val chosen = space?.spaceId.takeUnless { allChats && all }
        if (wide) HomeSpaceTabs(state.list, chosen, needsYouState, selectSpace, all = all) else HomeSpaceSwitcher(state.list, chosen, needsYouState, selectSpace, all = all)
    })
    val chatSearch = rememberTextFieldState()
    // Only a person with several Spaces reads the name of one.
    CompositionLocalProvider(LocalSpaceName provides space?.title?.takeIf { state.list.spaces.size > 1 }) { BoxWithConstraints(Modifier.fillMaxSize().endsTextSelection(selecting)) {
        val expanded = WindowWidthClass.of(maxWidth) == WindowWidthClass.EXPANDED
        SideEffect { wide = expanded }
        if (expanded) {
            val colors = Nadi2Theme.colors
            val gap = Nadi2Layout.panelGap
            val showChat: (ChatRow) -> Unit = {
                openRow(it)
                destination = Destination.CHATS
            }
            val windowWidth = maxWidth
            val readingArchived = archivedOpen?.takeIf { showArchived && destination == Destination.CHATS }
            val shownChat = (readingArchived?.toChatRow() ?: open)?.key?.takeIf { destination == Destination.CHATS }
            // The chat the page opened beside. Another chat that opens closes the page, and is not taken for its chat until then.
            // A page a link named opens a moment after the one before it closed, and counts from the start.
            val page = linkedPage?.page ?: pages?.request
            val pageChat = remember(page, shownChat == null) { shownChat.takeIf { page != null } }
            val boardChat = shownChat.takeIf { readingArchived == null && panel == null && open?.let(dockPlace::of)?.boardId != null }
            val chatBeside = botComputers.beside?.key ?: pageChat ?: boardChat
            val chatListShown = sidebar.shownBeside(chatBeside, windowWidth, sidebarState.expanded) { listFitsBesideOpenChat(windowWidth, splitWidthsState.widthOf(SplitScreen.BOTS)) }
            // An item linked from another board opens over the same open board.
            val boardItem = boards.openItems.lastOrNull()
            val boardsShown = boardsSidebar.shownBeside(boards.boardId.takeIf { boardItem != null }, windowWidth, boardsSidebarState.expanded || boardsNeedList) {
                listFitsBesideBoardItem(windowWidth, splitWidthsState.widthOf(SplitScreen.BOARDS), splitWidthsState.endWidthOf(SplitScreen.BOARDS))
            }
            val pagesShown by animateFloatAsState(if (pagesSidebarState.expanded) 1f else 0f, tween(Nadi2Motion.PANEL_MS), label = "pages")
            val settingsShown by animateFloatAsState(if (settingsSidebarState.expanded) 1f else 0f, tween(Nadi2Motion.PANEL_MS), label = "settings sections")
            val splitScreen = when (destination) {
                Destination.CHATS -> SplitScreen.BOTS
                Destination.SETTINGS, Destination.SPACE_SETTINGS -> SplitScreen.SETTINGS
                Destination.USAGE -> SplitScreen.USAGE
                Destination.BOARDS -> SplitScreen.BOARDS
                Destination.PAGES, Destination.SHARED_PAGES -> SplitScreen.PAGES
                else -> null
            }
            // In the full window the chat stands beside the computer. It stays the same one here, and all else makes way.
            val besideFull = botComputers.chatShown
            val leftShown = when {
                besideFull -> 0f
                splitScreen == SplitScreen.BOTS -> chatListShown
                splitScreen == SplitScreen.BOARDS -> boardsShown
                splitScreen == SplitScreen.PAGES -> pagesShown
                splitScreen == SplitScreen.SETTINGS -> settingsShown
                else -> 1f
            }
            val leftWidth = splitScreen?.let { splitWidthsState.widthOf(it) } ?: 0.dp
            val rightPaneStart = if (splitScreen == null) 0.dp else splitRightPaneStart(leftWidth, windowWidth, leftShown)
            // The bot's profile or the group's settings join the chat's panel at its right. It keeps drawing the last one while it closes.
            val shownPanel = if (open != null) panel else null
            var lastPanel by remember { mutableStateOf(shownPanel) }
            if (shownPanel != null) lastPanel = shownPanel
            val profileShown by animateFloatAsState(if (shownPanel != null) 1f else 0f, tween(Nadi2Motion.PANEL_MS), label = "bot profile")
            // The same for the open item of a board.
            var lastBoardItem by remember(boards) { mutableStateOf(boardItem) }
            if (boardItem != null) lastBoardItem = boardItem
            val boardItemShown by animateFloatAsState(if (boardItem != null) 1f else 0f, tween(Nadi2Motion.PANEL_MS), label = "board item")
            val toggleProfile: (() -> Unit)? = if (readingArchived != null) null else open?.let { row -> { panel = if (panel == row.key) null else row.key } }
            // An iPad's clock and battery have the row over the strip. On a computer there is none.
            Column(Modifier.fillMaxSize().background(colors.rail).windowInsetsPadding(LocalWindowChrome.current.topInsets())) {
                // What is said of the open chat, and done with it. One Space leaves the strip to it, and otherwise it is a bar on the chat.
                val chatTitle: (@Composable () -> Unit)? = when {
                    destination != Destination.CHATS -> null
                    readingArchived != null -> ({ ChatTitle(readingArchived.toChatRow().header(), 24.dp, null) })
                    teamChat != null -> ({ Text(teamChat!!.chat.title(), Modifier.padding(horizontal = Nadi2Spacing.sm), color = colors.foreground, style = Nadi2Theme.type.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    needsYouOpen && needsYou != null -> ({ NeedsYouTitle(space?.title.orEmpty()) })
                    open != null -> ({ ChatTitle(open.header(), 24.dp, toggleProfile) })
                    chatPaneHeader != null -> ({ ChatTitle(chatPaneHeader, 24.dp, null) })
                    else -> null
                }
                val chatButtons: @Composable RowScope.() -> Unit = {
                    if (destination == Destination.CHATS) Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
                        if (teamChat != null) Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.team_asks_close), { teamChat = null }, tint = colors.mutedForeground, iconSize = 17.dp, square = true)
                        if (open != null) ChatFeatureButtons(features.chat, open)
                        if (open != null) chatPins?.let { PinnedMessagesButton(it) }
                        if (toggleProfile != null) Nadi2IconButton(Nadi2Icons.PanelRight, stringResource(if (open?.kind == ChatRow.Kind.GROUP) Res.string.group_settings else Res.string.chat_bot_profile), toggleProfile, tint = colors.mutedForeground, square = true)
                    }
                }
                // A chat beside its bot's computer in the full window keeps to itself, without the way to another Space.
                val stripTabs = spaceChoice.takeUnless { besideFull }
                WindowStrip(
                    // The chat's name starts over the right pane, and follows the divider as it is dragged.
                    titleStart = RailWidth + rightPaneStart + Nadi2Spacing.md,
                    sidebarOpen = when (destination) {
                        Destination.BOARDS -> boardsSidebarState.expanded
                        Destination.PAGES, Destination.SHARED_PAGES -> pagesSidebarState.expanded
                        Destination.SETTINGS, Destination.SPACE_SETTINGS -> settingsSidebarState.expanded
                        else -> sidebarState.expanded
                    },
                    onToggleSidebar = toggleSidebar,
                    trailing = { if (stripTabs == null) chatButtons() },
                    tabs = when {
                        stripTabs == null -> null
                        destination == Destination.SETTINGS || destination == Destination.SHARED_PAGES -> ({ StripTitle(Nadi2Icons.CircleUser, stringResource(Res.string.settings_your_account)) })
                        // What is found is of every Space, so no tab is true for it.
                        destination == Destination.CHATS && !showArchived && chatSearch.text.isNotBlank() -> ({ StripTitle(Nadi2Icons.Search, stringResource(Res.string.home_all_spaces)) })
                        else -> stripTabs
                    },
                ) { chatTitle?.invoke() }
                // All under the strip ends over the keyboard, and the strip stays.
                Row(Modifier.weight(1f).fillMaxWidth().overKeyboard().padding(end = gap, bottom = gap)) {
                    if (besideFull) Spacer(Modifier.width(gap)) else AppRail(
                        needsYou = anySpaceNeedsYou,
                        hidden = PagePlaces - pagePlaces,
                        selected = destination,
                        account = account,
                        onSelect = {
                            if (it == Destination.SETTINGS && destination != Destination.SETTINGS) settingsModel.openPage(SettingsPage.GENERAL)
                            if (it == Destination.SPACE_SETTINGS && destination != Destination.SPACE_SETTINGS) spaceSettings.open(null)
                            destination = it
                            // Each place with a list brings it back, and never hides it.
                            if (it == Destination.CHATS) sidebar.setExpanded(true)
                            if (it == Destination.BOARDS) boardsSidebar.setExpanded(true)
                            if (it in PagePlaces) pagesSidebar.setExpanded(true)
                            if (it == Destination.SETTINGS || it == Destination.SPACE_SETTINGS) settingsSidebar.setExpanded(true)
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
                            lastPanel?.takeIf { profileShown > 0f && !besideFull }?.let { of ->
                                SplitEnd(
                                    width = splitWidthsState.endWidthOf(SplitScreen.BOTS),
                                    shown = profileShown,
                                    onDrag = { splitWidths.dragEnd(SplitScreen.BOTS, it) },
                                    onDragEnd = { splitWidths.commitEnd(SplitScreen.BOTS) },
                                    onReset = { splitWidths.resetEnd(SplitScreen.BOTS) },
                                ) { panelOf(of, true) }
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
                                        onNewGroup = openNewGroup,
                                        onFromTemplate = openTemplates,
                                        spaceId = space?.spaceId,
                                        onSelectSpace = selectSpace,
                                        search = chatSearch,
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
                                        onDelete = askToDelete,
                                        features = listFeatures,
                                        lead = needsYouButton,
                                        needsYou = needsYouState,
                                        banner = banner,
                                        bottom = firstSteps,
                                    )
                                }
                            },
                            {
                                val listOffline = if (state.offline) ListOffline(state.trying) { scope.launch { store.refresh(userInitiated = true) } } else null
                                // The bar of a call stands on the message box where there is one.
                                val hasBox = recorder?.page == null && (readingArchived != null || open != null && (questions == null || teamChat == null) && (!needsYouOpen || needsYou == null))
                                val chatBar: (@Composable () -> Unit)? = if (stripTabs != null && chatTitle != null) ({ ChatBar(chatButtons, chatTitle) }) else null
                                // An open chat has it over itself alone while a board or a page is beside it.
                                val barInChat = recorder?.page == null && readingArchived == null && open != null
                                Column { if (!barInChat) chatBar?.invoke()
                                CallBarUnder(Modifier.weight(1f).fillMaxWidth(), shown = !hasBox) { room -> Box(room) { CompositionLocalProvider(LocalListOffline provides listOffline) { when {
                                    recorder?.page != null -> meetingPage(true)
                                    readingArchived != null -> askingLinks { CompositionLocalProvider(LocalOpenMeeting provides openMeeting) { OpenChat(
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
                                    ) } }
                                    questions != null && teamChat != null -> TeamChatQuestionsPane(questions, teamChat!!)
                                    needsYouOpen && needsYou != null -> needsYouPane()
                                    open != null -> CompositionLocalProvider(LocalChatBar provides chatBar) { chat(open, true) }
                                    chatPane != null -> chatPane()
                                    else -> ChatPane(
                                        empty = state.empty || !allChats && !state.loading && state.list.spaces.size > 1 && space?.rows.orEmpty().isEmpty(),
                                        offline = state.offline,
                                        nothingLoaded = state.unreachable && state.list.spaces.isEmpty(),
                                        trying = state.trying,
                                        onRetry = { scope.launch { store.refresh(userInitiated = true) } },
                                        onNewBot = openNewBot,
                                        onFromTemplate = openTemplates,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } } } } }
                            },
                        )
                        destination == Destination.PAGES -> pagesPlace(space?.spaceId.takeIf { destination in pagePlaces }).let { place ->
                            split(SplitScreen.PAGES, page, null, { PagesSidebar(place, space?.rows.orEmpty()) }, { CallBarUnder { PagesPane(place, it) } })
                        }
                        destination == Destination.SHARED_PAGES -> sharedPages().let { shared ->
                            split(SplitScreen.PAGES, page, null, { SharedPagesSidebar(shared) }, { CallBarUnder { room -> shared?.let { SharedPagePane(it, room) } } })
                        }
                        destination == Destination.ARTIFACTS -> CallBarUnder(page.panel()) { ArtifactsPage(artifacts, artifactBots, onOpenBot = openBotOfArtifact, modifier = it, canDeleteMany = ServerRoute.REMOVE_ARTIFACTS in routes) }
                        destination == Destination.BOARDS -> split(
                            SplitScreen.BOARDS,
                            page,
                            lastBoardItem?.takeIf { boardItemShown > 0f }?.let { item ->
                                SplitEnd(
                                    width = splitWidthsState.endWidthOf(SplitScreen.BOARDS),
                                    shown = boardItemShown,
                                    onDrag = { splitWidths.dragEnd(SplitScreen.BOARDS, it) },
                                    onDragEnd = { splitWidths.commitEnd(SplitScreen.BOARDS) },
                                    onReset = { splitWidths.resetEnd(SplitScreen.BOARDS) },
                                    label = Res.string.split_resize_item,
                                ) { BoardItemPane(boards, item, artifactBots, account.id) }
                            },
                            { BoardsSidebar(boards) },
                            { CallBarUnder { Box(it) { BoardsPane(boards, artifactBots, askAboutBoard) } } },
                        )
                        destination == Destination.CONNECT -> CompositionLocalProvider(LocalTeamChats provides teamChats) { CallBarUnder(page.panel()) { AppConnectPage(apps, artifactBots.rows, it) } }
                        destination == Destination.USAGE -> split(SplitScreen.USAGE, page, null, { UsageSidebar(usageState, usage::open) }, { CallBarUnder { Box(it) { UsageScreen(usage, usageState) } } })
                        destination == Destination.SPACE_SETTINGS -> split(
                            SplitScreen.SETTINGS,
                            page,
                            null,
                            { space?.let { SpaceSettingsSidebar(spaceSettings, it) } },
                            { CallBarUnder { Box(it) { space?.let { of -> SpaceSettingsPane(spaceSettings, accountModel, of) } } } },
                        )
                        else -> split(
                            SplitScreen.SETTINGS,
                            page,
                            null,
                            {
                                SettingsSectionsSidebar(settingsState.pages, settingsState.shownPage, onSelect = {
                                    recorder?.closeInSettings()
                                    // Models, pressed while one of its pages is open, goes back to its list.
                                    if (it == SettingsPage.MODELS && settingsState.shownPage == it) providers.toRoot()
                                    if (it == SettingsPage.BILLING) billing.back()
                                    // The same for a section with pages of its own.
                                    settingsAreas[it]?.let { area -> if (settingsState.shownPage == it) while (area.back()) Unit }
                                    settingsModel.openPage(it)
                                }, organization = organization.active?.name)
                            },
                            { CallBarUnder { Box(it) { settingsPage() } } },
                        )
                    }
                }
            }
        } else {
            // Each page keeps clear of the status bar and the keyboard by itself, so its background reaches the edges, and has the call's bar at its end.
            fun page(id: Any, content: @Composable () -> Unit) = PhonePage(id) { CallBarUnder(side = 12.dp) { room -> Box(room.safeDrawingPadding()) { content() } } }
            val topAndSides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
            val phoneSearch = remember { PhoneSearch(chatSearch) }
            val appsState by apps.state.collectAsStateWithLifecycle()
            val spaceSettingsState by spaceSettings.state.collectAsStateWithLifecycle()
            val spaceBack: () -> Unit = { if (!spaceSettings.back()) spaceSettings.open(null) }
            if (space != null && shows(Destination.SPACE_SETTINGS) && spaceSettingsState.spaceId == space.spaceId) SpaceSettingsQuestions(spaceSettings, accountModel, space)
            val openUsage = {
                usage.turnTo(UsagePage.ACTIVITY)
                destination = Destination.USAGE
            }
            // Back to the place, or to the chat it was opened from.
            val leave = { destination = place }
            val listedPages = phoneListedPages(inPages = shows(Destination.PAGES), inArtifacts = shows(Destination.ARTIFACTS), space?.spaceId, uncovered)
            val phonePages = buildList {
                add(
                    // The places at its end stay where they are, so the call's bar and the keyboard are the pane's own matter.
                    PhonePage("chats") { Box(Modifier.fillMaxSize().windowInsetsPadding(topAndSides)) {
                        ChatListPane(
                            store,
                            wide = false,
                            onNewBot = openNewBot,
                            onNewGroup = openNewGroup,
                            onFromTemplate = openTemplates,
                            spaceId = space?.spaceId,
                            onSelectSpace = selectSpace,
                            title = if (spaceChoice != null && place == Destination.PAGES && listedPages.shared?.chosen == true) ({ AllSpacesTitle() }) else spaceChoice,
                            search = chatSearch,
                            allChats = allChats,
                            account = account,
                            onOpenSettings = {
                                settingsModel.closePage()
                                billing.back()
                                usage.back()
                                destination = Destination.SETTINGS
                            },
                            limits = usageState.limits,
                            onReadLimits = { usage.readPlanLimits() },
                            onOpenUsage = openUsage,
                            places = {
                                PhonePlacesRow(place, onSelect = {
                                    phoneSearch.close()
                                    if (it == Destination.SPACE_SETTINGS && place != it) spaceSettings.open(null)
                                    destination = it
                                }, places = phonePlacesOn(pagePlaces))
                            },
                            place = when (place) {
                                Destination.ARTIFACTS -> ({ PhoneArtifactsContent(artifacts, artifactBots, fixedBot = false, onOpen = { phoneArtifact = artifacts to it }, search = phoneSearch) })
                                Destination.PAGES -> ({ PhonePagesPlace(listedPages, space?.rows.orEmpty(), phoneSearch) })
                                Destination.BOARDS -> ({ PhoneBoards(boards, artifactBots, onBack = null, onAsk = askAboutBoard, search = phoneSearch) })
                                Destination.CONNECT -> ({ PhoneAppConnectPage(apps, artifactBots.rows, onBack = null, search = phoneSearch) })
                                Destination.SPACE_SETTINGS -> ({ space?.let { of -> PhoneSpaceSettings(spaceSettings, of, onUsage = openUsage, onBack = null) } })
                                else -> null
                            },
                            placeNew = when {
                                place == Destination.BOARDS && boards.takesChanges -> listOf(MenuItem(stringResource(Res.string.boards_new), Nadi2Icons.ClipboardList) { boards.making = true })
                                place == Destination.CONNECT && appsState.takesServers -> addCustomChoices(apps)
                                else -> emptyList()
                            },
                            phoneSearch = phoneSearch,
                            // Found from another place, a chat is still over the chats.
                            onOpenChat = {
                                openRow(it)
                                destination = Destination.CHATS
                            },
                            finder = finder,
                            organization = organization.active?.let { SpaceOrganization(it.id, it.name) },
                            onOpenFound = openFound,
                            onEditProfile = {
                                profileBot = it.id
                                editBot = it.id
                                destination = Destination.CHATS
                            },
                            archivedCount = archivedState.bots.inSpace(space?.spaceId).size,
                            onOpenArchived = openArchived,
                            onArchived = { onArchived(it.id) },
                            onCleared = onCleared,
                            onDelete = askToDelete,
                            features = listFeatures,
                            lead = needsYouButton,
                            needsYou = needsYouState,
                            banner = banner,
                            bottom = firstSteps,
                        )
                    } },
                )
                if (showArchived) add(page("archived") { ArchivedPane(archived, wide = false, onBack = closeArchived, onRestored = onRestored, spaceId = space?.spaceId) })
                if (needsYouOpen && needsYou != null) add(page("needs you") { NeedsYouPage(space?.title.orEmpty(), onBack = { needsYouOpen = false }, needsYouPane) })
                // A chat reaches the end of the screen, behind its message box, and keeps clear of the keyboard by itself.
                if (open != null) add(PhonePage(open.key) { CallBarUnder(shown = calls?.chatCovered == true, side = 12.dp) { room -> Box(room.windowInsetsPadding(topAndSides)) { chat(open, false) } } })
                if (recorder?.page != null) add(page("meeting") { meetingPage(false) })
                if (questions != null) teamChat?.let { asked -> add(page("team chat ${asked.chat.id}") { TeamChatQuestionsPage(questions, asked, onBack = { teamChat = null }) }) }
                panel?.let { of -> add(page("profile ${of.kind} ${of.id}") { panelOf(of, false) }) }
                botComputers.open?.takeUnless { botComputers.full }?.let { bot -> add(page("computer ${bot.id}") { PhoneComputerPage(botComputers, state.list.botRow(bot.id) ?: bot) }) }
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
                if (destination == Destination.ARTIFACTS && place != destination) add(page("artifacts") { PhoneArtifactsPage(artifacts, artifactBots, onBack = leave, onOpen = { phoneArtifact = artifacts to it }) })
                if (destination == Destination.PAGES && place != destination) add(page("pages") { PhonePagesPage(listedPages, space?.rows.orEmpty(), onBack = leave) })
                listedPages.open?.let { add(page(it) { PhoneListedPage(listedPages) }) }
                if (shows(Destination.BOARDS)) phoneBoardsPages(boards, artifactBots, account.id, onBack = leave.takeIf { place != Destination.BOARDS }, onAsk = askAboutBoard).forEach { add(page(it.id, it.content)) }
                if (shows(Destination.SPACE_SETTINGS) && space != null) {
                    if (place != Destination.SPACE_SETTINGS) add(page("space settings") { PhoneSpaceSettings(spaceSettings, space, onUsage = openUsage, onBack = leave) })
                    spaceSettingsState.page?.let { shown -> spaceSettingsPages(spaceSettings, accountModel, space, shown).forEach { add(page(it.id) { PhoneSpaceSettingsPage(it.title, spaceBack, it.content) }) } }
                }
                if (shows(Destination.CONNECT)) {
                    if (place != Destination.CONNECT) add(page("connect") { PhoneAppConnectPage(apps, artifactBots.rows, onBack = leave) })
                    appsCategory?.let { id -> add(page("connect category $id") { PhoneAppCategoryPage(apps, id, onBack = { apps.showCategory(null) }) }) }
                    appsOpen?.let { key -> add(page("connect app $key") { CompositionLocalProvider(LocalTeamChats provides teamChats) { PhoneAppPage(apps, key, artifactBots.rows, onBack = apps::back) } }) }
                }
                if (destination == Destination.USAGE) {
                    add(page("usage") { PhoneSpaceSettingsPage(stringResource(Res.string.rail_usage), leave) { PhoneUsageContent(usage, usageState) } })
                    if (usageState.page == UsagePage.CREDIT) add(page("usage credit") { PhoneSpaceSettingsPage(stringResource(Res.string.usage_credit), { usage.back() }) { CreditContent(usage, usageState) } })
                }
            }
            PhonePages(
                phonePages,
                onBack = {
                    when {
                        phoneArtifact != null -> phoneArtifact = null
                        listedPages.open != null -> listedPages.close()
                        destination == Destination.USAGE -> if (!usage.back()) leave()
                        shows(Destination.CONNECT) && appsOpen != null -> apps.back()
                        shows(Destination.CONNECT) && appsCategory != null -> apps.showCategory(null)
                        shows(Destination.BOARDS) && boards.back() -> Unit
                        shows(Destination.SPACE_SETTINGS) && spaceSettingsState.page != null -> spaceBack()
                        destination != place && destination != Destination.SETTINGS -> leave()
                        linkedPageAlone -> pages?.close()
                        botArtifacts != null -> botArtifacts = null
                        botComputers.open != null -> botComputers.close()
                        panel != null -> panel = null
                        teamChat != null -> teamChat = null
                        recorder?.back() == true -> Unit
                        openChat != null -> openChat = null
                        needsYouOpen -> needsYouOpen = false
                        else -> closeArchived()
                    }
                },
                // A saved page open in the chat goes back to the chat first, and text being selected is let go first.
                // A finger from the edge is the mouse of a computer the person controls.
                swipes = !selecting.on && botComputers.open?.let { botComputers.of(it).state.collectAsState().value.controls } != true && (pages?.request == null || phonePages.last().id != open?.key),
            )
            val settingsModels = SettingsModels(settingsModel, accountModel, providers, spaceModels, billing, usage, showCredit = { usage.open(UsagePage.CREDIT) }, onInvite = invite, areas = settingsAreas, ownModels = ownModels, organizations = organizations, onUsage = openUsage)
            if (destination == Destination.SETTINGS) PhoneSettingsSheet(settingsModels, space?.spaceId, height = maxHeight, onClosed = leave)
            // Before the app is left, the system's back leads to the bots.
            SystemBack(enabled = phonePages.size == 1 && place != Destination.CHATS && destination == place) { destination = Destination.CHATS }
            SystemBack(enabled = phonePages.size == 1 && phoneSearch.isOpen && destination == place, onBack = phoneSearch::close)
        }
        // Over the message box, or a phone's places and the call's bar on them.
        val callRoom = if (expanded || callBar() == null) 0.dp else 66.dp
        ArtifactNotice(homeNotice?.let { stringResource(it) }, onDismiss = { homeNotice = null }, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 88.dp + callRoom))
    } }

    if (shows(Destination.BOARDS)) {
        // Not before the Space is known: the server would answer with those of another one.
        if (artifactsSpace != null) ReadsBoards(boards)
        BoardsDialogs(boards)
    }

    var newQuestion by remember { mutableStateOf<ListQuestion?>(null) }
    if (commandMenu.open) CommandMenu(
        commandMenu, shownBots.toList(),
        menuActions(
            settingsState, settingsModel::setAppearance,
            onNewBot = openNewBot,
            onNewGroup = openNewGroup,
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
            spacePages = space?.let { spaceSettings.pagesOf(it, several = state.list.spaces.size > 1, own = emptySet()) }.orEmpty(),
            onSpaceSettings = { openSpaceSettings[0](it) },
        ),
        goToBot,
    )
    if (shortcutsOpen) ShortcutsDialog(dictates = ServerRoute.TRANSCRIBE in routes || LocalSystemSpeech.current != null, picksModel = settingsState.chat.modelPicker, onDismiss = { shortcutsOpen = false })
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
    deletingGroup?.let { group ->
        DeleteGroupDialog(
            group.name,
            shared = state.list.spaces.firstOrNull { it.spaceId == group.spaceId }?.shared != false,
            delete = { store.removeGroup(group) },
            onDeleted = { deletingGroup = null },
            onDismiss = { deletingGroup = null },
        )
    }
    if (newGroup) space?.let {
        NewGroupFlow(
            store, it,
            onDismiss = { newGroup = false },
            onCreated = { group ->
                newGroup = false
                openRow(group)
                destination = Destination.CHATS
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

/**
 * Tells a store that follows the server when the app goes out of sight and comes back. Back in the
 * app or its window, nobody waits out the pause between two tries.
 */
@Composable
internal fun AppInSight(onLeft: () -> Unit, onReturned: () -> Unit, onReconnect: () -> Unit) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onLeft() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { onReturned() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onReconnect() }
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

/** The bot in [panel], the chat whose profile or settings are open; setting it puts the bot's there, or closes it with null. */
private class PanelOfBot(private val panel: MutableState<ChatKey?>) {
    operator fun getValue(owner: Any?, property: KProperty<*>): String? = panel.value?.takeIf { it.kind == ChatRow.Kind.BOT }?.id

    operator fun setValue(owner: Any?, property: KProperty<*>, bot: String?) {
        panel.value = bot?.let { ChatKey(ChatRow.Kind.BOT, it) }
    }
}

/** How long a tapped notification waits for the list to have its chat. */
private val OPEN_CHAT_WAIT = 20.seconds

/** The preference that remembers the space whose chats show. */
internal const val SPACE_KEY = "spaces.shown"

/** The preference with the bot whose chat was opened last, as `spaceId/botId`; empty when nobody is signed in. For Siri. */
internal const val LAST_CHAT_KEY = "chat.last"

private suspend fun saveChatSwitches(session: SessionManager, change: AccountChat): Boolean {
    val switches = PreferencesUpdateRequest.ChatPreferences(change.modelPicker, change.streamReplies, change.sounds, change.unifiedInbox)
    return session.appApi().preferencesUpdate(PreferencesUpdateRequest(chatPreferences = switches)) is Nadi2Result.Success
}

/**
 * How much of this list shows, from 1 to 0, while something stands beside the chat or the board with the key
 * [open]. Only collapsing and expanding animate; another place applies at once. Whether the list [fits] is asked as
 * something opens there and as the window changes, not while a line is dragged.
 */
@Composable
private fun SidebarViewModel.shownBeside(open: Any?, windowWidth: Dp, expanded: Boolean, fits: () -> Boolean): Float {
    val roomy = remember(open, windowWidth) { fits() }
    LaunchedEffect(open, roomy) { besideChat(open, roomy) }
    val shown by animateFloatAsState(if (expanded) 1f else 0f, tween(Nadi2Motion.PANEL_MS), label = "sidebar")
    return shown
}
