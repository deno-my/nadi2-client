package com.nadi2.client.ui

import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_model
import com.nadi2.client.ui.resources.rail_artifacts
import com.nadi2.client.ui.resources.rail_connect
import com.nadi2.client.ui.resources.rail_usage
import com.nadi2.client.ui.resources.coming_soon_title
import com.nadi2.client.ui.resources.coming_soon_body
import com.nadi2.client.ui.resources.settings_title
import com.nadi2.client.ui.resources.settings_close
import com.nadi2.client.ui.resources.chat_bot_profile
import androidx.compose.animation.core.animateFloatAsState
import com.nadi2.client.ui.resources.home_bots
import com.nadi2.client.ui.resources.home_new_bot
import com.nadi2.client.ui.resources.home_offline_pane
import com.nadi2.client.ui.resources.home_no_chats
import com.nadi2.client.ui.resources.home_no_chats_body
import com.nadi2.client.ui.resources.home_choose_chat
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.tween
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.bots.BotProfile
import com.nadi2.client.data.bots.BotRepository
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.CompositionLocalProvider
import com.nadi2.client.data.bots.ArchivedBot
import com.nadi2.client.ui.photo.BotPhotos
import com.nadi2.client.ui.photo.LocalBotPhotos
import com.nadi2.client.api.downloadFile
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.ImageViewerHost
import com.nadi2.client.ui.files.ImageViewerLayer
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.LocalImageViewerHost
import com.nadi2.client.ui.files.platformFileCacheDisk
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.theme.Nadi2Motion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.core.currentClientKind
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.models.AppApiProviderRepository
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.AttachmentLimits
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.appApiFileUploader
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.components.MenuRow
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch

/**
 * The places of the signed-in home. A phone's menu leads to the chats and Settings; a computer's
 * icon bar leads to every one, and those not built yet show a Coming soon page.
 */
enum class Destination(val title: StringResource) {
    CHATS(Res.string.home_bots),
    ARTIFACTS(Res.string.rail_artifacts),
    USAGE(Res.string.rail_usage),
    CONNECT(Res.string.rail_connect),
    SETTINGS(Res.string.settings_title),
    ;

    /** Not built yet: shows the Coming soon page. */
    val comingSoon: Boolean get() = this == ARTIFACTS || this == USAGE || this == CONNECT

    /** On a computer, has a second sidebar beside the icon bar: the chat list, or the Settings sections. */
    val hasSecondSidebar: Boolean get() = this == CHATS || this == SETTINGS
}

/** Width of the phone's side menu. */
val MenuWidth = 300.dp

/**
 * The signed-in home. On a phone the chat list fills the screen and the side menu (account,
 * bots, new bot, settings) slides in over it. A wide window is grey with rounded panels on it:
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
                ChatFileCache(disk, { id, target, onChunk -> transport.downloadFile(id, target.botId, target.groupId, onChunk = onChunk) }),
            )
        }
    }
    DisposableEffect(chatFiles) {
        onDispose { if (session.state.value !is SessionState.SignedIn) chatFiles?.clear() }
    }
    val viewer = remember(signedIn) { ImageViewerHost() }
    val menus = remember(signedIn) { MenuHost() }
    val connect = remember(signedIn) { ProviderConnect(AppApiProviderRepository(session.appTransport(), currentClientKind().removeSuffix("-native"))) }
    CompositionLocalProvider(
        LocalViewModelStoreOwner provides owner,
        LocalBotPhotos provides photos,
        LocalChatFiles provides chatFiles,
        LocalImageViewerHost provides viewer,
        LocalMenuHost provides menus,
        LocalProviderConnect provides connect,
    ) {
        Box(Modifier.fillMaxSize()) {
            // While the viewer or a menu is open, a screen reader reads only that.
            Box(if (viewer.request != null || menus.request != null) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) {
                HomeContent(session, signedIn, connect, settings, initialDestination, chatPane, chatPaneHeader, preferences, start, notifications, commands)
            }
            ImageViewerLayer(viewer)
            MenuLayer(menus)
        }
    }
}

@Composable
private fun HomeContent(
    session: SessionManager,
    signedIn: SessionState.SignedIn,
    connect: ProviderConnect,
    settings: AppSettingsStore,
    initialDestination: Destination,
    chatPane: (@Composable () -> Unit)?,
    chatPaneHeader: ChatHeader?,
    preferences: LocalPreferences,
    start: HomeStart,
    notifications: AppNotifications,
    commands: AppCommands,
) {
    val scope = rememberCoroutineScope()
    val store = remember(signedIn) {
        ChatListStore({ space -> session.appTransport { space } }, scope, onSessionRefused = { session.onSessionRefused(signedIn.token) })
    }
    DisposableEffect(store) {
        store.start()
        onDispose { store.stop() }
    }
    val settingsModel = viewModel {
        SettingsViewModel(
            settings,
            server = signedIn.config.host,
            loadAccount = {
                (session.appApi().me() as? Nadi2Result.Success)?.value?.let { Account(it.name, it.email, signedIn.config.host) }
            },
            signOut = { session.signOut() },
        )
    }
    val settingsState by settingsModel.state.collectAsStateWithLifecycle()
    val account = settingsState.account
    val providers = viewModel(key = "providers") { ProvidersViewModel(connect.repository) }
    val state by store.state.collectAsStateWithLifecycle()
    val sidebar = viewModel { SidebarViewModel(preferences) }
    val sidebarState by sidebar.state.collectAsStateWithLifecycle()
    val splitWidths = viewModel { SplitWidthsViewModel(preferences) }
    val splitWidthsState by splitWidths.state.collectAsStateWithLifecycle()
    var destination by remember { mutableStateOf(initialDestination) }
    var openChat by remember { mutableStateOf<ChatRow?>(null) }
    // The bots of each space, as a change to a bot names its space.
    val botsIn = remember(signedIn) {
        val spaces = HashMap<String?, BotRepository>();
        { space: String? -> spaces.getOrPut(space) { AppApiBotRepository(session.appTransport { space }) } }
    }
    // How many files a message may carry and how large, as the server says; its defaults until it answers.
    var attachmentLimits by remember(signedIn) { mutableStateOf(AttachmentLimits()) }
    LaunchedEffect(signedIn) {
        (session.appApi().me() as? Nadi2Result.Success)?.value?.let {
            attachmentLimits = AttachmentLimits.of(it.maxUploadSizeBytes, it.maxAttachmentsPerMessage)
        }
    }
    // The bot whose profile is open (the inspector on a computer, a page on a phone), and the New bot form.
    var profileBot by remember { mutableStateOf(start.profileOfBot) }
    // The bot whose profile opens with its edit form, from the chat list's menu.
    var editBot by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(profileBot) { if (profileBot != editBot) editBot = null }
    var newBot by remember { mutableStateOf(start.newBot) }
    // The archived bots: their count ends the chat list, and the list replaces it when open.
    val archived = viewModel(key = "archived") {
        ArchivedBotsViewModel(botsIn, spaces = { store.state.value.list.sections.map { it.spaceId }.ifEmpty { listOf(null) } })
    }
    val spaceIds = state.list.sections.map { it.spaceId }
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
            openChat = it
            reopenAfterRestore = null
            closeArchived()
        }
    }
    // The start chat opens once, as soon as the list has it.
    var startChatPending by remember { mutableStateOf(start.chatWithBot != null) }
    LaunchedEffect(state.list, startChatPending) {
        if (!startChatPending) return@LaunchedEffect
        state.list.botRow(start.chatWithBot ?: return@LaunchedEffect)?.let {
            openChat = it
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
    val open = openChat?.let { o -> state.list.sections.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.key == o.key } } ?: o }
    val openBot: (String) -> Unit = { botId ->
        state.list.sections.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.kind == ChatRow.Kind.BOT && it.id == botId } }?.let { openChat = it }
        destination = Destination.CHATS
    }
    val chat: @Composable (ChatRow, Boolean) -> Unit = { row, wide ->
        OpenChat(
            session, signedIn, row, wide,
            limits = attachmentLimits,
            onBack = { openChat = null },
            onOpenProfile = if (row.kind == ChatRow.Kind.BOT) ({ profileBot = if (wide && profileBot == row.id) null else row.id }) else null,
            bots = botsIn(row.spaceId),
            commands = commands,
        )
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
            onMessage = { bot ->
                openChat = state.list.botRow(bot.id) ?: bot.toChatRow()
                destination = Destination.CHATS
                if (!wide) profileBot = null
            },
            onChanged = { scope.launch { store.refresh() } },
            onArchived = { onArchived(botId) },
            openEdit = editBot == botId,
            onEditOpened = { editBot = null },
            modifier = modifier,
        )
    }
    val openNewBot: () -> Unit = { newBot = true }
    val searchFocus = remember { FocusRequester() }
    var focusSearch by remember { mutableStateOf(0) }
    // Chat news becomes a system notification while the app is in the background.
    LaunchedEffect(store, notifications) { notifications.deliver(store.alerts) }
    LaunchedEffect(commands) {
        commands.commands.collect { command ->
            when (command) {
                AppCommand.NewChat -> openNewBot()
                AppCommand.Search -> {
                    destination = Destination.CHATS
                    if (!sidebarState.expanded) sidebar.toggle()
                    focusSearch++
                }
                // Only the chat list collapses. From any other place this leads to it, open.
                AppCommand.ToggleSidebar -> if (destination == Destination.CHATS) {
                    sidebar.toggle()
                } else {
                    destination = Destination.CHATS
                    sidebar.setExpanded(true)
                }
                AppCommand.Settings -> destination = Destination.SETTINGS
                // The open chat answers these.
                AppCommand.ModelPicker, AppCommand.NextThinking -> Unit
                is AppCommand.OpenChat -> {
                    val row = if (command.groupId != null) {
                        state.list.sections.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.kind == ChatRow.Kind.GROUP && it.id == command.groupId } }
                    } else {
                        state.list.botRow(command.botId)
                    }
                    if (row != null) {
                        openChat = row
                        profileBot = null
                        destination = Destination.CHATS
                    }
                }
            }
        }
    }
    val settingsPage: @Composable () -> Unit = {
        SettingsScreen(settingsModel, providers, onBack = { destination = Destination.CHATS })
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
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (WindowWidthClass.of(maxWidth) == WindowWidthClass.EXPANDED) {
            val colors = Nadi2Theme.colors
            val gap = Nadi2Layout.panelGap
            val showChat: (ChatRow) -> Unit = {
                openChat = it
                destination = Destination.CHATS
            }
            // Only collapsing and expanding the chat list animate; another place applies at once.
            val listShown by animateFloatAsState(if (sidebarState.expanded) 1f else 0f, tween(Nadi2Motion.PANEL_MS), label = "chat list")
            val windowWidth = maxWidth
            val splitScreen = when (destination) {
                Destination.CHATS -> SplitScreen.BOTS
                Destination.SETTINGS -> SplitScreen.SETTINGS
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
                            destination == Destination.CHATS && toggleProfile != null ->
                                Nadi2IconButton(Nadi2Icons.PanelRight, stringResource(Res.string.chat_bot_profile), toggleProfile, tint = colors.mutedForeground, square = true)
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
                                        onOpen = { archivedOpen = it },
                                    )
                                } else {
                                    ChatListPane(
                                        store,
                                        openMenu = {},
                                        wide = true,
                                        onNewBot = openNewBot,
                                        selected = open?.key,
                                        onOpenChat = showChat,
                                        searchFocus = searchFocus,
                                        focusSearch = focusSearch,
                                        archivedCount = archivedState.bots.size,
                                        onOpenArchived = openArchived,
                                        onEditProfile = { row ->
                                            showChat(row)
                                            profileBot = row.id
                                            editBot = row.id
                                        },
                                        onArchived = { onArchived(it.id) },
                                        onDelete = { deleting = it },
                                    )
                                }
                            },
                            {
                                when {
                                    readingArchived != null -> OpenChat(
                                        session, signedIn, readingArchived.toChatRow(), wide = true,
                                        limits = attachmentLimits,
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
                                    )
                                    open != null -> chat(open, true)
                                    chatPane != null -> chatPane()
                                    else -> ChatPane(
                                        empty = state.empty,
                                        offline = state.offline,
                                        onRetry = { scope.launch { store.refresh(userInitiated = true) } },
                                        onNewBot = openNewBot,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            },
                        )
                        destination.comingSoon -> ComingSoonPane(stringResource(destination.title), destination.railIcon, page.panel())
                        else -> split(
                            SplitScreen.SETTINGS,
                            page,
                            null,
                            {
                                SettingsSectionsSidebar(settingsState.pages, settingsState.shownPage, onSelect = {
                                    // Models, pressed while one of its pages is open, goes back to its list.
                                    if (it == SettingsPage.MODELS && settingsState.shownPage == it) providers.toRoot()
                                    settingsModel.openPage(it)
                                })
                            },
                            { settingsPage() },
                        )
                    }
                }
            }
        } else {
            val drawer = rememberDrawerState(DrawerValue.Closed)
            ModalNavigationDrawer(
                drawerState = drawer,
                scrimColor = Nadi2Theme.colors.overlay,
                gesturesEnabled = destination == Destination.CHATS && open == null,
                drawerContent = {
                    PhoneMenu(
                        state.list,
                        account,
                        onOpenBot = {
                            openBot(it)
                            scope.launch { drawer.close() }
                        },
                        onNewBot = {
                            openNewBot()
                            scope.launch { drawer.close() }
                        },
                    ) {
                        // Settings opens on its sections list.
                        if (it == Destination.SETTINGS) settingsModel.closePage()
                        destination = it
                        scope.launch { drawer.close() }
                    }
                },
            ) {
                Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).safeDrawingPadding()) {
                    when (destination) {
                        Destination.CHATS -> if (profileBot != null) {
                            profile(profileBot!!, false, Modifier)
                        } else if (open != null) {
                            chat(open, false)
                        } else if (showArchived) {
                            ArchivedPane(archived, wide = false, onBack = closeArchived, onRestored = onRestored)
                        } else {
                            ChatListPane(
                                store,
                                openMenu = { scope.launch { drawer.open() } },
                                wide = false,
                                onNewBot = openNewBot,
                                onOpenChat = { openChat = it },
                                archivedCount = archivedState.bots.size,
                                onOpenArchived = openArchived,
                                onArchived = { onArchived(it.id) },
                                onDelete = { deleting = it },
                            )
                        }
                        Destination.SETTINGS -> settingsPage()
                        // The phone's menu does not lead to these yet.
                        Destination.ARTIFACTS, Destination.USAGE, Destination.CONNECT -> ComingSoonPane(stringResource(destination.title), destination.railIcon)
                    }
                }
            }
        }
    }

    deleting?.let { row ->
        DeleteBotDialog(
            row.name,
            groupsToo = { botsIn(row.spaceId).removePreview(row.id) },
            delete = { deleteMemories -> store.remove(row, deleteMemories) },
            onDeleted = { groupIds -> onDeleted(row.id, groupIds) },
            onDismiss = { deleting = null },
        )
    }
    if (newBot) {
        NewBotFlow(
            botsIn(null),
            onDismiss = { newBot = false },
            onCreated = { bot ->
                newBot = false
                openChat = bot.toChatRow()
                destination = Destination.CHATS
                scope.launch { store.refresh() }
            },
        )
    }
}

/** One open chat: its store lives while the chat is shown and follows the chat live. */
@Composable
private fun OpenChat(
    session: SessionManager,
    signedIn: SessionState.SignedIn,
    row: ChatRow,
    wide: Boolean,
    limits: AttachmentLimits,
    onBack: () -> Unit,
    onOpenProfile: (() -> Unit)?,
    readOnlyBanner: (@Composable () -> Unit)? = null,
    /** Reads and changes the bot's models; null when the chat is only read. */
    bots: BotRepository? = null,
    commands: AppCommands? = null,
) {
    key(row.key) {
        val scope = rememberCoroutineScope()
        val currentLimits by rememberUpdatedState(limits)
        val store = remember {
            // A read-only chat (an archived one) takes no files.
            val files = if (readOnlyBanner == null) {
                ComposerFiles(row.target, scope, appApiFileUploader(session.appTransport { row.spaceId }), limits = { currentLimits })
            } else {
                null
            }
            ThreadStore(
                session.appApi { row.spaceId }, row.target, scope,
                onSessionRefused = { session.onSessionRefused(signedIn.token) }, files = files, readOnly = readOnlyBanner != null,
            )
        }
        LaunchedEffect(limits) { store.files?.refreshLimits() }
        DisposableEffect(store) {
            store.start()
            onDispose { store.stop() }
        }
        // On a computer the window's top strip shows the chat's name.
        if (bots == null || row.kind != ChatRow.Kind.BOT) {
            ChatScreen(store, row.header(), wide, onBack, onOpenProfile = onOpenProfile, showHeader = !wide, readOnlyBanner = readOnlyBanner)
        } else {
            BotChatScreen(store, row, wide, onBack, onOpenProfile, bots, commands)
        }
    }
}

/** A bot's chat with its model in the message box, and the picker the button or Shift-Command-M opens. */
@Composable
private fun BotChatScreen(
    store: ThreadStore,
    row: ChatRow,
    wide: Boolean,
    onBack: () -> Unit,
    onOpenProfile: (() -> Unit)?,
    bots: BotRepository,
    commands: AppCommands?,
) {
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
    ChatScreen(
        store, row.header(), wide, onBack,
        onOpenProfile = onOpenProfile,
        showHeader = !wide,
        modelButton = { ModelChip(modelsState.modelName ?: stringResource(Res.string.bot_model), onClick = { picking = true }) },
        modelMenu = {
            if (picking) BotModelPicker(models, modelsState, row.name, ModelTarget.Main, onDismiss = { picking = false }, above = true, showShortcuts = true)
        },
        modelNotice = modelsState.notice.takeUnless { picking }?.text(),
    )
}

/** The phone's side menu: the account, the bots, New bot, and Settings at the bottom. */
@Composable
private fun PhoneMenu(list: ChatList, account: Account, onOpenBot: (String) -> Unit, onNewBot: () -> Unit, onSelect: (Destination) -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Row(Modifier.width(MenuWidth).fillMaxHeight().background(colors.dialog)) {
        Column(Modifier.weight(1f).fillMaxHeight().safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = Nadi2Spacing.lg, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
            ) {
                PersonAvatar(account.displayName, 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(account.displayName, color = colors.foreground, style = type.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(account.email ?: account.server, color = colors.mutedForeground, style = type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                stringResource(Res.string.home_bots),
                Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
                color = colors.mutedForeground,
                style = type.secondary.copy(fontWeight = FontWeight.SemiBold),
            )
            LazyColumn(Modifier.weight(1f)) {
                items(list.bots, key = { "bot-${it.id}" }) { bot ->
                    MenuRow(bot.name, onClick = { onOpenBot(bot.id) }) { BotAvatar(bot.color, bot.id, 36.dp) }
                }
                item {
                    MenuRow(stringResource(Res.string.home_new_bot), Modifier.padding(top = Nadi2Spacing.xxs), onClick = onNewBot) { NewBotTile(36.dp) }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 20.dp), thickness = Nadi2Layout.hairline, color = colors.border)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onSelect(Destination.SETTINGS) }
                    .padding(start = 22.dp, end = 22.dp, top = Nadi2Spacing.lg, bottom = Nadi2Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Nadi2Icon(Nadi2Icons.Settings, 22.dp, colors.mutedForeground)
                Text(stringResource(Res.string.settings_title), color = colors.foreground, style = type.body)
            }
        }
        VerticalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
    }
}

/** "New bot": a plus in a dashed circle. */
@Composable
private fun NewBotTile(size: Dp) {
    val colors = Nadi2Theme.colors
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = 1.dp.toPx()
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            drawCircle(colors.input, radius = this.size.minDimension / 2 - stroke / 2, style = Stroke(stroke, pathEffect = dash))
        }
        Nadi2Icon(Nadi2Icons.Plus, 18.dp, colors.foreground)
    }
}

/** The wide layout's chat panel while no chat is open: offline notice, or what to do next. */
@Composable
private fun ChatPane(empty: Boolean, offline: Boolean, onRetry: () -> Unit, onNewBot: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Column(modifier) {
        if (offline) OfflineBanner(stringResource(Res.string.home_offline_pane), onRetry = onRetry)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (empty) {
                EmptyState(
                    stringResource(Res.string.home_no_chats),
                    stringResource(Res.string.home_no_chats_body),
                    actionLabel = stringResource(Res.string.home_new_bot),
                    onAction = onNewBot,
                )
            } else {
                Text(stringResource(Res.string.home_choose_chat), color = colors.faintForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
            }
        }
    }
}

/** A place not built yet: its name as the page's large title, and that it is coming soon. */
@Composable
fun ComingSoonPane(title: String, icon: ImageVector, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Box(modifier.fillMaxSize().background(colors.background)) {
        Text(
            title,
            Modifier.padding(start = Nadi2Spacing.xxl, end = Nadi2Spacing.xxl, top = PanelTitleTop).semantics { heading() },
            color = colors.foreground,
            style = Nadi2Theme.type.title,
        )
        Box(Modifier.align(Alignment.Center)) {
            EmptyState(stringResource(Res.string.coming_soon_title), stringResource(Res.string.coming_soon_body, title), icon = icon)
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
)

/** The list's row for a bot's chat, if the list has it yet. */
private fun ChatList.botRow(botId: String): ChatRow? =
    sections.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.kind == ChatRow.Kind.BOT && it.id == botId } }

/** A chat row for a bot the list may not have yet, such as one just created. */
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
)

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
)
