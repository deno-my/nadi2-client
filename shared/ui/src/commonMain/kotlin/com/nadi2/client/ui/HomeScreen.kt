package com.nadi2.client.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.theme.Nadi2Motion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.api.app.MeResponse
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.MenuRow
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.PaneHeader
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Appearance
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch

/** The places the menu leads to in this first version. */
enum class Destination(val title: String) {
    CHATS("Chats"),
    SETTINGS("Settings"),
}

/** Width of the rail of bots at the far left of the wide layout. */
val RailWidth = 68.dp

/** Width of the chat list sidebar in the wide layout. */
val SidebarWidth = 300.dp

/** Width of the phone's side menu. */
val MenuWidth = 300.dp

/**
 * The signed-in home. On a phone the chat list fills the screen and the side menu (account,
 * bots, new bot, settings) slides in over it. On a wide window a rail of bots sits at the far
 * left, the chat list beside it, and the chat pane fills the rest; the pane stays empty until
 * chats open in a later version.
 */
@Composable
fun HomeScreen(
    session: SessionManager,
    signedIn: SessionState.SignedIn,
    appearance: Appearance = Appearance.SYSTEM,
    onAppearanceChange: (Appearance) -> Unit = {},
    initialDestination: Destination = Destination.CHATS,
    /** What the wide layout shows beside the chat list; the empty pane when null. The chat screen plugs in here. */
    chatPane: (@Composable () -> Unit)? = null,
    /** Where the wide layout's open or collapsed chat list is remembered between launches. */
    preferences: LocalPreferences = remember { InMemoryLocalPreferences() },
) {
    val scope = rememberCoroutineScope()
    val store = remember(signedIn) {
        ChatListStore(session.appApi(), scope, onSessionRefused = { session.onSessionRefused(signedIn.token) })
    }
    DisposableEffect(store) {
        store.start()
        onDispose { store.stop() }
    }
    val me by produceState<MeResponse?>(null, signedIn) {
        value = (session.appApi().me() as? Nadi2Result.Success)?.value
    }
    val state by store.state.collectAsStateWithLifecycle()
    val sidebar = viewModel { SidebarViewModel(preferences) }
    val sidebarState by sidebar.state.collectAsStateWithLifecycle()
    var destination by remember { mutableStateOf(initialDestination) }
    var openChat by remember { mutableStateOf<ChatRow?>(null) }
    // The open chat as the list now has it, so a rename or new colour shows at once.
    val open = openChat?.let { o -> state.list.sections.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.key == o.key } } ?: o }
    val openBot: (String) -> Unit = { botId ->
        state.list.sections.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.kind == ChatRow.Kind.BOT && it.id == botId } }?.let { openChat = it }
        destination = Destination.CHATS
    }
    val chat: @Composable (ChatRow, Boolean) -> Unit = { row, wide ->
        OpenChat(
            session, signedIn, row, wide,
            onBack = { openChat = null },
            onShowList = if (wide && !sidebarState.listOpen) sidebar::toggleList else null,
        )
    }
    var confirmSignOut by remember { mutableStateOf(false) }
    val account = Account(me?.name, me?.email, signedIn.config.host)
    val settings: @Composable () -> Unit = {
        SettingsPane(account, appearance, onAppearanceChange, onSignOut = { confirmSignOut = true }, onBack = { destination = Destination.CHATS })
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (WindowWidthClass.of(maxWidth) == WindowWidthClass.EXPANDED) {
            Row(Modifier.fillMaxSize()) {
                Rail(
                    state.list,
                    destination,
                    account,
                    showBots = sidebarState.railShowsBots,
                    selectedBot = open?.takeIf { it.kind == ChatRow.Kind.BOT }?.id,
                    onOpenBot = openBot,
                    onNewBot = {},
                ) { destination = it }
                VerticalDivider(thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
                if (destination == Destination.CHATS) {
                    AnimatedVisibility(
                        visible = sidebarState.listOpen,
                        enter = expandHorizontally(tween(Nadi2Motion.PANEL_MS), expandFrom = Alignment.Start) + fadeIn(tween(Nadi2Motion.PANEL_MS)),
                        exit = shrinkHorizontally(tween(Nadi2Motion.PANEL_MS), shrinkTowards = Alignment.Start) + fadeOut(tween(Nadi2Motion.PANEL_MS)),
                    ) {
                        Row(Modifier.fillMaxHeight()) {
                            Box(Modifier.width(SidebarWidth).fillMaxHeight()) {
                                ChatListPane(store, openMenu = {}, wide = true, selected = open?.key, onOpenChat = { openChat = it }, onHideList = sidebar::toggleList)
                            }
                            VerticalDivider(thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
                        }
                    }
                    if (open != null) {
                        Box(Modifier.weight(1f).fillMaxHeight()) { chat(open, true) }
                    } else if (chatPane != null) {
                        Box(Modifier.weight(1f).fillMaxHeight()) { chatPane() }
                    } else {
                        ChatPane(
                            empty = state.empty,
                            offline = state.offline,
                            onRetry = { scope.launch { store.refresh(userInitiated = true) } },
                            onShowList = if (sidebarState.listOpen) null else sidebar::toggleList,
                        )
                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxHeight()) { settings() }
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
                    ) {
                        destination = it
                        scope.launch { drawer.close() }
                    }
                },
            ) {
                Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).safeDrawingPadding()) {
                    when (destination) {
                        Destination.CHATS -> if (open != null) {
                            chat(open, false)
                        } else {
                            ChatListPane(store, openMenu = { scope.launch { drawer.open() } }, wide = false, onOpenChat = { openChat = it })
                        }
                        Destination.SETTINGS -> settings()
                    }
                }
            }
        }
    }

    if (confirmSignOut) {
        val desktop = Nadi2Theme.isDesktop
        ConfirmDialog(
            title = "Sign out?",
            message = "You will need to sign in again to see your chats on this ${if (desktop) "computer" else "device"}.",
            confirmLabel = "Sign out",
            destructive = true,
            onConfirm = {
                confirmSignOut = false
                scope.launch { session.signOut() }
            },
            onDismiss = { confirmSignOut = false },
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
    onBack: () -> Unit,
    onShowList: (() -> Unit)?,
) {
    key(row.key) {
        val scope = rememberCoroutineScope()
        val store = remember {
            ThreadStore(session.appApi(), row.target, scope, onSessionRefused = { session.onSessionRefused(signedIn.token) })
        }
        DisposableEffect(store) {
            store.start()
            onDispose { store.stop() }
        }
        ChatScreen(store, row.header(), wide, onBack, onShowList = onShowList)
    }
}

/** Who is signed in, as far as the app knows yet. */
data class Account(val name: String?, val email: String?, val server: String) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: email ?: server
}

/** The phone's side menu: the account, the bots, New bot, and Settings at the bottom. */
@Composable
private fun PhoneMenu(list: ChatList, account: Account, onOpenBot: (String) -> Unit, onSelect: (Destination) -> Unit) {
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
                "Bots",
                Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
                color = colors.mutedForeground,
                style = type.secondary.copy(fontWeight = FontWeight.SemiBold),
            )
            LazyColumn(Modifier.weight(1f)) {
                items(list.bots, key = { "bot-${it.id}" }) { bot ->
                    MenuRow(bot.name, onClick = { onOpenBot(bot.id) }) { BotAvatar(bot.color, bot.id, 36.dp) }
                }
                item {
                    MenuRow("New bot", Modifier.padding(top = Nadi2Spacing.xxs), onClick = { /* New bot comes with its own step. */ }) { NewBotTile(36.dp) }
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
                Text("Settings", color = colors.foreground, style = type.body)
            }
        }
        VerticalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
    }
}

/** "New bot": a plus in a dashed circle (touch) or dashed rounded square (the rail). */
@Composable
private fun NewBotTile(size: Dp, square: Boolean = false) {
    val colors = Nadi2Theme.colors
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = 1.dp.toPx()
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            if (square) {
                drawRoundRect(
                    colors.input,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(this.size.width - stroke, this.size.height - stroke),
                    cornerRadius = CornerRadius(Nadi2Radius.row.toPx()),
                    style = Stroke(stroke, pathEffect = dash),
                )
            } else {
                drawCircle(colors.input, radius = this.size.minDimension / 2 - stroke / 2, style = Stroke(stroke, pathEffect = dash))
            }
        }
        Nadi2Icon(Nadi2Icons.Plus, 18.dp, colors.foreground)
    }
}

/**
 * The wide layout's rail: Chats, then (only while the chat list is collapsed, since the list
 * already shows them) each bot and New bot, and at the bottom Settings and the account. The top
 * keeps clear of the window's traffic lights.
 */
@Composable
private fun Rail(
    list: ChatList,
    destination: Destination,
    account: Account,
    showBots: Boolean,
    selectedBot: String?,
    onOpenBot: (String) -> Unit,
    onNewBot: () -> Unit,
    onSelect: (Destination) -> Unit,
) {
    val colors = Nadi2Theme.colors
    Column(
        Modifier.width(RailWidth).fillMaxHeight().background(colors.sidebar),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LocalWindowChrome.current.dragArea(Modifier.fillMaxWidth().height(Nadi2Layout.topBarHeight)) {}
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RailButton("Chats", selected = destination == Destination.CHATS, onClick = { onSelect(Destination.CHATS) }) {
                Nadi2Icon(Nadi2Icons.MessageSquare, 20.dp, colors.foreground)
            }
            HorizontalDivider(Modifier.width(28.dp).padding(vertical = 6.dp), thickness = Nadi2Layout.hairline, color = colors.border)
            AnimatedVisibility(
                visible = showBots,
                enter = expandVertically(tween(Nadi2Motion.PANEL_MS), expandFrom = Alignment.Top) + fadeIn(tween(Nadi2Motion.PANEL_MS)),
                exit = shrinkVertically(tween(Nadi2Motion.PANEL_MS), shrinkTowards = Alignment.Top) + fadeOut(tween(Nadi2Motion.PANEL_MS)),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.bots.forEach { bot ->
                        key(bot.id) {
                            RailButton(bot.name, selected = destination == Destination.CHATS && bot.id == selectedBot, onClick = { onOpenBot(bot.id) }) {
                                BotAvatar(bot.color, bot.id, 32.dp)
                            }
                        }
                    }
                    RailButton("New bot", selected = false, onClick = onNewBot) { NewBotTile(44.dp, square = true) }
                }
            }
        }
        RailButton("Settings", selected = destination == Destination.SETTINGS, onClick = { onSelect(Destination.SETTINGS) }) {
            Nadi2Icon(Nadi2Icons.Settings, 20.dp, if (destination == Destination.SETTINGS) colors.foreground else colors.mutedForeground)
        }
        Spacer(Modifier.height(6.dp))
        RailButton(account.displayName, selected = false, onClick = { onSelect(Destination.SETTINGS) }) { PersonAvatar(account.displayName, 30.dp) }
        Spacer(Modifier.height(Nadi2Spacing.md))
    }
}

@Composable
private fun RailButton(label: String, selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(Modifier.width(RailWidth).height(44.dp)) {
        if (selected) {
            Box(Modifier.offset(y = 12.dp).size(3.dp, 20.dp).clip(RoundedCornerShape(2.dp)).background(colors.foreground))
        }
        Box(
            Modifier
                .align(Alignment.Center)
                .size(44.dp)
                .clip(RoundedCornerShape(Nadi2Radius.row))
                .background(if (selected) colors.sidebarAccent else if (hovered) colors.accent else Color.Transparent)
                .hoverable(interaction)
                .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/** The wide layout's chat pane while no chat is open: offline notice, or what to do next. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.ChatPane(empty: Boolean, offline: Boolean, onRetry: () -> Unit, onShowList: (() -> Unit)?) {
    val colors = Nadi2Theme.colors
    Column(Modifier.weight(1f).fillMaxHeight().background(colors.background)) {
        if (onShowList != null) {
            PaneHeader(hairline = false, startInset = -Nadi2Spacing.sm) { SidebarToggleButton(listOpen = false, onClick = onShowList) }
        } else {
            LocalWindowChrome.current.dragArea(Modifier.fillMaxWidth().height(Nadi2Layout.topBarHeight)) {}
        }
        if (offline) OfflineBanner("You are offline. Messages you send will go out when you are back online.", onRetry = onRetry)
        Box(Modifier.fillMaxSize().padding(bottom = Nadi2Layout.topBarHeight), contentAlignment = Alignment.Center) {
            if (empty) {
                EmptyState("No chats yet", "Start a chat with a bot and it will show up here.", actionLabel = "New bot")
            } else {
                Text("Choose a chat", color = colors.faintForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
            }
        }
    }
}

/**
 * Settings, style A: one list of sections (Account, Appearance, Sign out, version). A pushed page
 * with a large title on a phone; on a computer a centred column under a pane header.
 */
@Composable
private fun SettingsPane(
    account: Account,
    appearance: Appearance,
    onAppearanceChange: (Appearance) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val content: @Composable () -> Unit = {
        SettingsSection("Account") {
            row(
                title = account.displayName,
                subtitle = account.email,
                leading = { PersonAvatar(account.displayName, if (desktop) 40.dp else 44.dp) },
            )
            row(title = "Server", trailing = SettingsTrailing.Value(account.server))
        }
        SettingsSection("Appearance") {
            custom { AppearanceRow(appearance, onAppearanceChange) }
        }
        Nadi2Button(
            "Sign out", onSignOut,
            if (desktop) Modifier else Modifier.fillMaxWidth(),
            variant = ButtonVariant.SECONDARY,
            icon = Nadi2Icons.LogOut,
        )
        Text(
            "${AppInfo.NAME} ${AppInfo.VERSION}",
            Modifier.fillMaxWidth(),
            color = colors.faintForeground,
            style = Nadi2Theme.type.footnote,
            textAlign = if (desktop) TextAlign.Start else TextAlign.Center,
        )
    }
    if (desktop) {
        Column(Modifier.fillMaxSize().background(colors.background)) {
            PaneHeader { Text("Settings", color = colors.foreground, style = Nadi2Theme.type.cardTitle) }
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Nadi2Spacing.xxl, vertical = 28.dp), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = Nadi2Layout.settingsMaxWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(28.dp)) { content() }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().background(colors.background)) {
            TopBar(leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, "Back", onBack, iconSize = 26.dp) })
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Text("Settings", Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, bottom = Nadi2Spacing.sm), color = colors.foreground, style = Nadi2Theme.type.largeTitle)
                Column(Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = 6.dp, bottom = Nadi2Spacing.xl), verticalArrangement = Arrangement.spacedBy(22.dp)) { content() }
            }
        }
    }
}

@Composable
private fun AppearanceRow(appearance: Appearance, onChange: (Appearance) -> Unit) {
    val segments = listOf(
        Segment(Appearance.SYSTEM, "System", Nadi2Icons.Monitor),
        Segment(Appearance.LIGHT, "Light", Nadi2Icons.Sun),
        Segment(Appearance.DARK, "Dark", Nadi2Icons.Moon),
    )
    val label: @Composable () -> Unit = { Text("Theme", color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body) }
    if (Nadi2Theme.isDesktop) {
        Row(
            Modifier.fillMaxWidth().height(Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) { label() }
            SegmentedControl(segments, appearance, onChange, Modifier.width(300.dp))
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp)) {
            label()
            Spacer(Modifier.height(Nadi2Spacing.sm))
            SegmentedControl(segments, appearance, onChange, Modifier.fillMaxWidth())
        }
    }
}
