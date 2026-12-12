package com.nadi2.client.ui

import org.jetbrains.compose.resources.stringResource
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_menu
import com.nadi2.client.ui.resources.home_chats
import com.nadi2.client.ui.resources.home_bots
import com.nadi2.client.ui.resources.home_offline_list
import com.nadi2.client.ui.resources.home_no_chats
import com.nadi2.client.ui.resources.home_no_chats_body
import com.nadi2.client.ui.resources.home_new_bot
import com.nadi2.client.ui.resources.home_unreachable
import com.nadi2.client.ui.resources.home_no_match
import com.nadi2.client.ui.resources.home_collapse_sidebar
import com.nadi2.client.ui.resources.home_expand_sidebar
import com.nadi2.client.ui.resources.home_try_again
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.resources.home_mark_failed
import com.nadi2.client.ui.resources.home_mark_read
import com.nadi2.client.ui.resources.home_mark_unread
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.ui.components.AvatarMember
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.GroupAvatar
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlin.time.Clock

/** One space's heading in the chat list and its chats that are not pinned. */
@Immutable
data class ChatGroup(
    /** The space's id. */
    val key: String,
    val title: String,
    val rows: List<ChatRow>,
)

/** The chat list as it is shown: the pinned chats in one row at the top, then each space's other chats. */
@Immutable
data class ChatListLayout(val pinned: List<ChatRow>, val groups: List<ChatGroup>) {
    val isEmpty: Boolean get() = pinned.isEmpty() && groups.isEmpty()
}

/**
 * Lays the chat list out as the list shows it: every space's pinned chats first, in one row,
 * then each space's other chats under the space's name. Only chats whose name or last message
 * contains [query] are kept, and spaces left with no chats are dropped.
 */
fun chatListLayout(list: ChatList, query: String = ""): ChatListLayout {
    val needle = query.trim()
    fun matches(row: ChatRow) = needle.isEmpty() || row.name.contains(needle, ignoreCase = true) || row.preview.contains(needle, ignoreCase = true)
    val pinned = list.sections.flatMap { s -> s.rows.filter { it.pinned && matches(it) } }
    val groups = list.sections
        .map { s -> ChatGroup(s.spaceId, s.title, rows = s.rows.filter { !it.pinned && matches(it) }) }
        .filter { it.rows.isNotEmpty() }
    return ChatListLayout(pinned, groups)
}

/**
 * The chats: search, then the pinned chats side by side and each space's other chats under its name. On a phone it
 * fills the screen under a top bar with the menu button and "Chats"; on a computer ([wide]) it is
 * the panel beside the open chat, titled "Bots" with the new-chat button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListPane(
    store: ChatListStore,
    openMenu: () -> Unit,
    wide: Boolean,
    onNewBot: () -> Unit = {},
    /** The open chat, highlighted in the wide layout. */
    selected: ChatKey? = null,
    onOpenChat: (ChatRow) -> Unit = {},
    /** Puts the cursor in the search field (the Find shortcut) each time [focusSearch] goes up. */
    searchFocus: FocusRequester = remember { FocusRequester() },
    focusSearch: Int = 0,
    /** How many bots are archived; the list ends with an Archived row that opens them when above zero. */
    archivedCount: Int = 0,
    onOpenArchived: () -> Unit = {},
) {
    val colors = Nadi2Theme.colors
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val search = rememberTextFieldState()
    val collapsed = remember { mutableStateListOf<String>() }
    val now by produceState(Clock.System.now()) {
        while (true) {
            delay(60_000)
            value = Clock.System.now()
        }
    }
    val zone = remember { TimeZone.currentSystemDefault() }
    val timeLabels = chatTimeLabels()
    val query = search.text.toString()
    val layout = remember(state.list, query) { chatListLayout(state.list, query) }
    val offline = state.offline
    val empty = state.empty
    val retry: () -> Unit = { scope.launch { store.refresh(userInitiated = true) } }
    var markFailed by remember { mutableStateOf(false) }
    val toggleRead: (ChatRow) -> Unit = { row ->
        scope.launch { markFailed = store.setUnread(row, !row.unread) is Nadi2Result.Failure }
    }
    // The notice that a read or unread change failed goes away by itself.
    LaunchedEffect(markFailed) {
        if (markFailed) {
            delay(MARK_FAILED_NOTICE_MS)
            markFailed = false
        }
    }
    LaunchedEffect(focusSearch) {
        if (focusSearch > 0) runCatching { searchFocus.requestFocus() }
    }

    Column(Modifier.fillMaxSize().background(colors.background)) {
        if (wide) {
            Row(
                Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.md, top = PanelTitleTop, bottom = Nadi2Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(Res.string.home_bots),
                    Modifier.weight(1f).semantics { heading() },
                    color = colors.foreground,
                    style = Nadi2Theme.type.title,
                    maxLines = 1,
                )
                // A new chat starts with a new bot in this version.
                Nadi2IconButton(Nadi2Icons.Plus, stringResource(Res.string.home_new_bot), onNewBot, tint = colors.mutedForeground, square = true)
            }
            SearchField(search, Modifier.padding(start = Nadi2Spacing.md, end = Nadi2Spacing.md, bottom = 6.dp).focusRequester(searchFocus))
            if (offline) OfflineBanner(stringResource(Res.string.home_offline_list), Modifier.padding(bottom = Nadi2Spacing.xs), onRetry = retry)
        } else {
            TopBar(
                leading = { Nadi2IconButton(Nadi2Icons.Menu, stringResource(Res.string.home_menu), openMenu) },
                trailing = { Nadi2IconButton(Nadi2Icons.Plus, stringResource(Res.string.home_new_bot), onNewBot, iconSize = 21.dp) },
                center = { TopBarTitle(stringResource(Res.string.home_chats)) },
            )
            SearchField(search, Modifier.padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = Nadi2Spacing.xs, bottom = Nadi2Spacing.sm))
            if (offline) OfflineBanner(stringResource(Res.string.home_offline_list), onRetry = retry)
        }
        if (markFailed) OfflineBanner(stringResource(Res.string.home_mark_failed), onRetry = null)

        if (empty && query.isBlank()) {
            if (wide) {
                Text(stringResource(Res.string.home_no_chats), Modifier.padding(horizontal = 20.dp, vertical = Nadi2Spacing.xl), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            } else {
                // Above the empty state: that fills the screen, so a row after it would be off screen.
                if (archivedCount > 0) ArchivedRow(archivedCount, onOpenArchived)
                Box(Modifier.fillMaxSize().padding(top = 150.dp), contentAlignment = Alignment.TopCenter) {
                    EmptyState(
                        stringResource(Res.string.home_no_chats),
                        stringResource(Res.string.home_no_chats_body),
                        actionLabel = stringResource(Res.string.home_new_bot),
                        onAction = onNewBot,
                    )
                }
            }
            if (wide && archivedCount > 0) ArchivedRow(archivedCount, onOpenArchived)
            return@Column
        }

        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = retry,
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(Modifier.fillMaxSize()) {
            state.error?.let { error ->
                item { RetryLine(error.userText(), retry) }
            }
            if (state.loading && state.list.sections.isEmpty()) item { Spinner() }
            if (state.unreachable && state.list.sections.isEmpty()) {
                item { RetryLine(stringResource(Res.string.home_unreachable), retry) }
            }
            if (state.loaded && state.error == null && !state.unreachable && layout.isEmpty) {
                item {
                    Text(
                        stringResource(Res.string.home_no_match, query.trim()),
                        Modifier.fillMaxWidth().padding(Nadi2Spacing.xl),
                        color = colors.mutedForeground,
                        style = Nadi2Theme.type.secondary,
                    )
                }
            }
            if (layout.pinned.isNotEmpty()) {
                item(key = "pinned", contentType = "pinned") {
                    PinnedChats(
                        layout.pinned,
                        selected = if (wide) selected else null,
                        onOpenChat = onOpenChat,
                        modifier = Modifier.padding(top = if (wide) Nadi2Spacing.xs else Nadi2Spacing.md, bottom = Nadi2Spacing.xs),
                    )
                }
            }
            layout.groups.forEach { group ->
                val folded = group.key in collapsed
                item(key = "group-${group.key}", contentType = "header") {
                    SectionHeader(
                        group.title,
                        collapsible = true,
                        onClick = { if (folded) collapsed.remove(group.key) else collapsed.add(group.key) },
                    )
                }
                if (!folded) {
                    items(group.rows, key = { "${group.key}-${it.kind}-${it.id}" }, contentType = { "chat" }) { row ->
                        val item: @Composable () -> Unit = {
                            ChatRowItem(
                                name = row.name,
                                preview = row.preview,
                                time = row.updatedAt?.let { formatChatTime(it, now, zone, timeLabels) }.orEmpty(),
                                unread = row.unread,
                                selected = wide && selected == row.key,
                                working = row.working,
                                onClick = { onOpenChat(row) },
                            ) { ChatAvatar(row, Nadi2Theme.dimens.chatAvatar, working = row.working, workingDot = row.working) }
                        }
                        if (wide) item() else SwipeToMarkRead(row.unread, onToggle = { toggleRead(row) }, content = item)
                    }
                }
            }
            if (archivedCount > 0 && query.isBlank()) {
                item(key = "archived", contentType = "archived") { ArchivedRow(archivedCount, onOpenArchived) }
            }
            item { Spacer(Modifier.height(Nadi2Spacing.xl)) }
        }
        }
    }
}

/**
 * The sidebar button of the computer's top strip: it collapses the chat list beside the icon
 * bar, or shows it again.
 */
@Composable
fun SidebarToggleButton(listOpen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Nadi2IconButton(
        Nadi2Icons.PanelLeft,
        stringResource(if (listOpen) Res.string.home_collapse_sidebar else Res.string.home_expand_sidebar),
        onClick,
        modifier,
        tint = Nadi2Theme.colors.mutedForeground,
        square = true,
    )
}

/** Names one chat: a bot's (by bot id) or a group's (by group id). */
data class ChatKey(val kind: ChatRow.Kind, val id: String)

val ChatRow.key: ChatKey get() = ChatKey(kind, id)

/** The chat a row opens. */
val ChatRow.target: ChatTarget
    get() = if (kind == ChatRow.Kind.BOT) ChatTarget(botId = id) else ChatTarget(groupId = id)

/** The open chat's header, drawn as the row draws it. */
fun ChatRow.header(): ChatHeader = ChatHeader(
    title = name,
    botColor = color,
    group = kind == ChatRow.Kind.GROUP,
    members = memberIds.mapIndexed { i, id -> ChatMember(id, memberNames.getOrNull(i).orEmpty(), memberColors.getOrNull(i).orEmpty()) },
    avatar = { size -> ChatAvatar(this, size) },
)

/** A chat's avatar: the bot, with its ring and dot while [working] and [workingDot], or the group's members. */
@Composable
fun ChatAvatar(row: ChatRow, size: androidx.compose.ui.unit.Dp, working: Boolean = false, workingDot: Boolean = false) {
    when (row.kind) {
        ChatRow.Kind.BOT -> BotAvatar(row.color, row.id, size, working = working, workingDot = workingDot)
        ChatRow.Kind.GROUP -> GroupAvatar(
            row.memberColors.mapIndexed { i, c -> AvatarMember(row.memberIds.getOrNull(i) ?: "${row.id}-$i", c) },
            size,
        )
    }
}

/** Retry line shown when the list could not load. */
@Composable
internal fun RetryLine(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(Nadi2Spacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption)
        Spacer(Modifier.height(Nadi2Spacing.sm))
        Nadi2Button(stringResource(Res.string.home_try_again), onRetry, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.RefreshCw)
    }
}

@Composable
internal fun Spinner() {
    Box(Modifier.fillMaxWidth().padding(Nadi2Spacing.xl), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.padding(2.dp), color = Nadi2Theme.colors.mutedForeground, strokeWidth = 2.dp)
    }
}

/**
 * A phone's chat row that a swipe from the leading edge marks read, or unread, as Mail does. The
 * row springs back; the same action is offered to screen readers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeToMarkRead(unread: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val label = stringResource(if (unread) Res.string.home_mark_read else Res.string.home_mark_unread)
    val toggle by rememberUpdatedState(onToggle)
    val state = rememberSwipeToDismissBoxState()
    LaunchedEffect(state.currentValue) {
        if (state.currentValue == SwipeToDismissBoxValue.StartToEnd) {
            toggle()
            state.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }
    SwipeToDismissBox(
        state,
        modifier = modifier.semantics { customActions = listOf(CustomAccessibilityAction(label) { toggle(); true }) },
        enableDismissFromEndToStart = false,
        backgroundContent = {
            Row(
                Modifier.fillMaxSize().background(colors.unread).padding(horizontal = Nadi2Spacing.xl),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
            ) {
                Nadi2Icon(if (unread) Nadi2Icons.Check else Nadi2Icons.Mail, 20.dp, colors.background)
                Text(label, color = colors.background, style = Nadi2Theme.type.secondary)
            }
        },
    ) {
        Box(Modifier.background(colors.background)) { content() }
    }
}

/** How long the notice that marking a chat read or unread failed stays up. */
private const val MARK_FAILED_NOTICE_MS = 4_000L
