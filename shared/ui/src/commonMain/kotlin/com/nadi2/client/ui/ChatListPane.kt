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
import com.nadi2.client.ui.resources.home_mark_failed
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
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.OpenSwipe
import com.nadi2.client.ui.components.SwipeRow
import com.nadi2.client.ui.components.opensMenu
import com.nadi2.client.ui.resources.home_chat_actions
import com.nadi2.client.ui.resources.home_snoozed
import com.nadi2.client.ui.resources.home_unsnooze
import com.nadi2.client.ui.resources.list_folded
import com.nadi2.client.ui.resources.list_open
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** One space's heading in the chat list and its chats that are not pinned. */
@Immutable
data class ChatGroup(
    /** The space's id. */
    val key: String,
    val title: String,
    val rows: List<ChatRow>,
)

/**
 * The chat list as it is shown: the pinned chats in one row at the top, then each space's other
 * chats, then the snoozed ones, the first to come back first.
 */
@Immutable
data class ChatListLayout(val pinned: List<ChatRow>, val groups: List<ChatGroup>, val snoozed: List<ChatRow> = emptyList()) {
    val isEmpty: Boolean get() = pinned.isEmpty() && groups.isEmpty() && snoozed.isEmpty()
}

/**
 * Lays the chat list out as the list shows it: every space's pinned chats first, in one row,
 * then each space's other chats under the space's name. Only chats whose name or last message
 * contains [query] are kept, and spaces left with no chats are dropped. Chats still snoozed at
 * [now] are apart from the others, pinned or not.
 */
fun chatListLayout(list: ChatList, query: String = "", now: Instant = Instant.DISTANT_FUTURE): ChatListLayout {
    val needle = query.trim()
    fun matches(row: ChatRow) = needle.isEmpty() || row.name.contains(needle, ignoreCase = true) || row.preview.contains(needle, ignoreCase = true)
    fun listed(row: ChatRow) = !row.isSnoozed(now) && matches(row)
    val pinned = list.sections.flatMap { s -> s.rows.filter { it.pinned && listed(it) } }
    val groups = list.sections
        .map { s -> ChatGroup(s.spaceId, s.title, rows = s.rows.filter { !it.pinned && listed(it) }) }
        .filter { it.rows.isNotEmpty() }
    val snoozed = list.sections.flatMap { s -> s.rows.filter { it.isSnoozed(now) && matches(it) } }.sortedBy { it.snoozedUntil }
    return ChatListLayout(pinned, groups, snoozed)
}

/**
 * Keeps the last [footer] items at the bottom of a list too short to fill its height. A longer
 * list scrolls as usual.
 */
internal class FooterAtBottom(private val footer: Int) : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        var y = 0
        val spare = (totalSize - sizes.sum()).coerceAtLeast(0)
        sizes.forEachIndexed { i, size ->
            if (i == sizes.size - footer) y += spare
            outPositions[i] = y
            y += size
        }
    }

    override fun equals(other: Any?) = other is FooterAtBottom && other.footer == footer

    override fun hashCode() = footer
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
    /** Opens a bot's profile to edit it, from the menu on a computer. */
    onEditProfile: (ChatRow) -> Unit = {},
    /** A bot was archived from the list. */
    onArchived: (ChatRow) -> Unit = {},
    /** Asks whether to delete a bot. */
    onDelete: (ChatRow) -> Unit = {},
) {
    val colors = Nadi2Theme.colors
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val search = rememberTextFieldState()
    val collapsed = remember { mutableStateListOf<String>() }
    // Each minute, for the times shown, and when the next snoozed chat comes back.
    val now by produceState(Clock.System.now(), state.list) {
        while (true) {
            value = Clock.System.now()
            val wake = state.list.sections.flatMap { it.rows }.mapNotNull { it.snoozedUntil }.filter { it > value }.minOrNull()
            delay(minOf(1.minutes, wake?.let { it - value } ?: 1.minutes) + 1.milliseconds)
        }
    }
    val zone = remember { TimeZone.currentSystemDefault() }
    val timeLabels = chatTimeLabels()
    val query = search.text.toString()
    val layout = remember(state.list, query, now) { chatListLayout(state.list, query, now) }
    val offline = state.offline
    val empty = state.empty
    val retry: () -> Unit = { scope.launch { store.refresh(userInitiated = true) } }
    var changeFailed by remember { mutableStateOf(false) }
    // The chat that "Archive Writer?" asks about.
    var archiving by remember { mutableStateOf<ChatRow?>(null) }
    val change: (suspend () -> Nadi2Result<Unit>) -> Unit = { send -> scope.launch { changeFailed = send() is Nadi2Result.Failure } }
    val edit by rememberUpdatedState(onEditProfile)
    val delete by rememberUpdatedState(onDelete)
    val actions = remember(store, wide) {
        ChatActions(
            toggleRead = { row -> change { store.setUnread(row, !row.unread) } },
            togglePinned = { row -> change { store.setPinned(row, !row.pinned) } },
            snooze = { row, until -> change { store.snooze(row, until) } },
            archive = { row -> archiving = row },
            delete = { row -> delete(row) },
            editProfile = if (wide) ({ row -> edit(row) }) else null,
        )
    }
    val labels = chatActionLabels()
    val menus = LocalMenuHost.current
    val openSwipe = remember { OpenSwipe() }
    val listState = rememberLazyListState()
    LaunchedEffect(listState.isScrollInProgress) { if (listState.isScrollInProgress) openSwipe.key = null }
    var snoozedFolded by remember { mutableStateOf(true) }
    // The notice that a change failed goes away by itself.
    LaunchedEffect(changeFailed) {
        if (changeFailed) {
            delay(CHANGE_FAILED_NOTICE_MS)
            changeFailed = false
        }
    }
    val rowItem: @Composable (ChatRow, Boolean, Modifier, Boolean) -> Unit = { row, snoozed, modifier, preview ->
        ChatRowItem(
            name = row.name,
            preview = row.preview,
            time = if (snoozed) {
                row.snoozedUntil?.let { formatWakeTime(it, now, zone, timeLabels) }.orEmpty()
            } else {
                row.updatedAt?.let { formatChatTime(it, now, zone, timeLabels) }.orEmpty()
            },
            unread = row.unread,
            modifier = modifier,
            selected = wide && selected == row.key,
            working = row.working,
            menuOpen = wide && menus.request?.key == row.key,
            hoverAction = if (snoozed) ({ UnsnoozeButton { actions.snooze(row, null) } }) else null,
            onClick = { if (!preview) onOpenChat(row) },
        ) { ChatAvatar(row, Nadi2Theme.dimens.chatAvatar, working = row.working) }
    }
    val openMenuFor: (ChatRow, String, Rect, Offset, Boolean) -> Unit = { row, title, anchor, at, toSnooze ->
        val opened = Clock.System.now()
        val items = chatMenuItems(row, labels, timeLabels, opened, zone, actions)
        openSwipe.key = null
        menus.open(
            MenuRequest(
                title, items, anchor, at,
                preview = { rowItem(row, row.isSnoozed(opened), Modifier, true) },
                openAt = if (toSnooze) items.firstOrNull { it.children.isNotEmpty() } else null,
                key = row.key,
            ),
        )
    }
    // Only bots' chats have the menu; groups keep the swipe that marks them read.
    val menuModifier: @Composable (ChatRow) -> Modifier = { row ->
        if (row.kind == ChatRow.Kind.BOT) {
            val title = stringResource(Res.string.home_chat_actions, row.name)
            Modifier
                .opensMenu(title) { anchor, at -> openMenuFor(row, title, anchor, at, false) }
                .semantics { customActions = accessibilityActions(chatMenuItems(row, labels, timeLabels, Clock.System.now(), zone, actions)) }
        } else {
            Modifier.semantics { customActions = listOf(CustomAccessibilityAction(labels.readChange(row)) { actions.toggleRead(row); true }) }
        }
    }
    val chatRow: @Composable (ChatRow, Boolean) -> Unit = { row, snoozed ->
        if (wide) {
            rowItem(row, snoozed, menuModifier(row), false)
        } else {
            val title = stringResource(Res.string.home_chat_actions, row.name)
            val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
            val trailing = if (row.kind == ChatRow.Kind.BOT) {
                chatSwipes(row, labels, snoozed, actions) {
                    place[0]?.takeIf { it.isAttached }?.boundsInRoot()?.let { openMenuFor(row, title, it, it.center, true) }
                }
            } else {
                emptyList()
            }
            SwipeRow(row.key, openSwipe, readSwipe(row, labels, colors.unread, actions), trailing, Modifier.onGloballyPositioned { place[0] = it }) {
                rowItem(row, snoozed, menuModifier(row), false)
            }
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
        if (changeFailed) OfflineBanner(stringResource(Res.string.home_mark_failed), onRetry = null)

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
        val shelf = layout.snoozed.isNotEmpty()
        // While searching, a snoozed chat that matches shows without unfolding.
        val shelfOpen = shelf && (!snoozedFolded || query.isNotBlank())
        val archivedShown = archivedCount > 0 && query.isBlank()
        val footer = (if (shelf) 1 else 0) + (if (shelfOpen) layout.snoozed.size else 0) + (if (archivedShown) 1 else 0) + 1
        LazyColumn(Modifier.fillMaxSize(), listState, verticalArrangement = if (wide) FooterAtBottom(footer) else Arrangement.Top) {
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
                        itemModifier = menuModifier,
                        menuOpen = if (wide) menus.request?.key as? ChatKey else null,
                    )
                }
            }
            layout.groups.forEach { group ->
                val folded = group.key in collapsed
                item(key = "group-${group.key}", contentType = "header") {
                    SectionHeader(
                        group.title,
                        collapsible = true,
                        folded = folded,
                        onClick = { if (folded) collapsed.remove(group.key) else collapsed.add(group.key) },
                    )
                }
                if (!folded) {
                    items(group.rows, key = { "${group.key}-${it.kind}-${it.id}" }, contentType = { "chat" }) { row -> chatRow(row, false) }
                }
            }
            if (shelf) {
                item(key = "snoozed", contentType = "header") {
                    val said = stringResource(if (shelfOpen) Res.string.list_open else Res.string.list_folded)
                    SectionHeader(
                        stringResource(Res.string.home_snoozed),
                        Modifier.semantics { stateDescription = said },
                        collapsible = true,
                        folded = !shelfOpen,
                        count = layout.snoozed.size,
                        onClick = { snoozedFolded = !snoozedFolded },
                    )
                }
                if (shelfOpen) {
                    items(layout.snoozed, key = { "snoozed-${it.kind}-${it.id}" }, contentType = { "chat" }) { row -> chatRow(row, true) }
                }
            }
            if (archivedShown) {
                item(key = "archived", contentType = "header") { ArchivedRow(archivedCount, onOpenArchived) }
            }
            item { Spacer(Modifier.height(Nadi2Spacing.xl)) }
        }
        }
    }
    archiving?.let { row ->
        ArchiveConfirm(
            row.name,
            onConfirm = {
                archiving = null
                change { store.archive(row).also { if (it is Nadi2Result.Success) onArchived(row) } }
            },
            onDismiss = { archiving = null },
        )
    }
}

/** "Unsnooze" in a snoozed chat's row, while the pointer is over it. */
@Composable
private fun UnsnoozeButton(onClick: () -> Unit) {
    Nadi2Button(stringResource(Res.string.home_unsnooze), onClick, variant = ButtonVariant.OUTLINE, size = ButtonSize.SMALL)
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

/** A chat's avatar: the bot, moving and with the green dot while [working], or the group's members. */
@Composable
fun ChatAvatar(row: ChatRow, size: androidx.compose.ui.unit.Dp, working: Boolean = false) {
    when (row.kind) {
        ChatRow.Kind.BOT -> BotAvatar(row.color, row.id, size, working = working)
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

/** How long the notice that a change to a chat failed stays up. */
private const val CHANGE_FAILED_NOTICE_MS = 4_000L
