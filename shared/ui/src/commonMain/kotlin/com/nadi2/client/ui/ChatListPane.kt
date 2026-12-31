package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.billing.PlanLimits
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSearch
import com.nadi2.client.data.chats.ChatSection
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.chats.SearchState
import com.nadi2.client.data.chats.SearchTarget
import com.nadi2.client.data.chats.SpaceOrganization
import com.nadi2.client.data.chats.foundIn
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.needsyou.NeedsYouState
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.ui.components.AvatarMember
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.GlassButton
import com.nadi2.client.ui.components.GroupAvatar
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.OpenSwipe
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.components.ServerUnreachable
import com.nadi2.client.ui.components.SwipeRow
import com.nadi2.client.ui.components.cannotReach
import com.nadi2.client.ui.components.glass
import com.nadi2.client.ui.components.opensMenu
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.files.safeFileName
import com.nadi2.client.ui.files.saveNotice
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.group_new
import com.nadi2.client.ui.resources.home_chat_actions
import com.nadi2.client.ui.resources.home_collapse_sidebar
import com.nadi2.client.ui.resources.home_expand_sidebar
import com.nadi2.client.ui.resources.home_export_failed
import com.nadi2.client.ui.resources.home_mark_failed
import com.nadi2.client.ui.resources.home_new
import com.nadi2.client.ui.resources.home_new_bot
import com.nadi2.client.ui.resources.home_new_space
import com.nadi2.client.ui.resources.home_no_bots_body
import com.nadi2.client.ui.resources.home_no_bots_in
import com.nadi2.client.ui.resources.home_offline
import com.nadi2.client.ui.resources.home_search_all
import com.nadi2.client.ui.resources.models_search_clear
import com.nadi2.client.ui.resources.templates_add_from
import com.nadi2.client.ui.resources.templates_from
import com.nadi2.client.ui.resources.home_no_chats
import com.nadi2.client.ui.resources.home_no_chats_body
import com.nadi2.client.ui.resources.home_search
import com.nadi2.client.ui.resources.home_settings_of
import com.nadi2.client.ui.resources.home_snoozed
import com.nadi2.client.ui.resources.home_try_again
import com.nadi2.client.ui.resources.home_unassigned
import com.nadi2.client.ui.resources.home_unsnooze
import com.nadi2.client.ui.resources.list_folded
import com.nadi2.client.ui.resources.list_open
import com.nadi2.client.ui.resources.rail_connect
import com.nadi2.client.ui.spaces.LocalSpaceName
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.inBrowser
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource

/** Some of a space's chats under a heading; with no [title], the chats of a space that has no sections. */
@Immutable
data class ChatGroup(
    /** The section's id, or [UNASSIGNED]. */
    val key: String,
    val title: String?,
    val rows: List<ChatRow>,
    /** The section this is; null for the chats in none. */
    val section: ChatSection? = null,
) {
    companion object {
        const val UNASSIGNED: String = "unassigned"
    }
}

/**
 * One space's chats as the list shows them: the pinned ones in one row at the top, then each
 * section's, then those in no section, then the snoozed ones, the first to come back first.
 */
@Immutable
data class ChatListLayout(val pinned: List<ChatRow>, val groups: List<ChatGroup>, val snoozed: List<ChatRow> = emptyList()) {
    val isEmpty: Boolean get() = pinned.isEmpty() && groups.all { it.rows.isEmpty() } && snoozed.isEmpty()
}

/**
 * Lays out the chats of [space]. A section stays without chats, so a new one can be seen. Chats
 * still snoozed at [now] are apart from the others, pinned or not.
 */
fun chatListLayout(space: ChatSpace?, unassigned: String, now: Instant = Instant.DISTANT_FUTURE): ChatListLayout {
    if (space == null) return ChatListLayout(emptyList(), emptyList())
    val (snoozed, listed) = space.rows.partition { it.isSnoozed(now) }
    val (pinned, others) = listed.partition { it.pinned }
    val known = space.sections.mapTo(HashSet()) { it.id }
    val groups = space.sections.map { section -> ChatGroup(section.id, section.name, others.filter { it.sectionId == section.id }, section) }
    val loose = others.filter { it.sectionId !in known }
    val rest = if (loose.isEmpty()) emptyList() else listOf(ChatGroup(ChatGroup.UNASSIGNED, unassigned.takeIf { known.isNotEmpty() }, loose))
    return ChatListLayout(pinned, groups + rest, snoozed.sortedBy { it.snoozedUntil })
}

/**
 * Lays out the chats of all [spaces] together, as the unified inbox shows them: the pinned ones,
 * then the others from the newest. A space with guests keeps a heading of its own, so nobody
 * takes it for a private one.
 */
internal fun unifiedChatLayout(spaces: List<ChatSpace>, origins: Map<String, String>, now: Instant = Instant.DISTANT_FUTURE): ChatListLayout {
    val (guests, own) = spaces.partition { it.hasGuests }
    val together = chatListLayout(own.firstOrNull()?.copy(rows = own.flatMap { it.rows }, sections = emptyList()), "", now)
    val apart = guests.map { it to chatListLayout(it.copy(sections = emptyList()), "", now) }
    fun newest(rows: List<ChatRow>) = rows.sortedByDescending { it.updatedAt ?: Instant.DISTANT_PAST }
    return ChatListLayout(
        newest(together.pinned),
        together.groups.map { it.copy(rows = newest(it.rows)) } +
            apart.map { (space, layout) -> ChatGroup(space.spaceId, origins[space.spaceId] ?: space.title, layout.pinned + layout.groups.flatMap { it.rows }) }.filter { it.rows.isNotEmpty() },
        (together.snoozed + apart.flatMap { it.second.snoozed }).sortedBy { it.snoozedUntil },
    )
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

/** The time now, each minute, for the times shown, and when the next snoozed chat of [list] comes back. */
@Composable
internal fun rememberNow(list: ChatList): State<Instant> = produceState(Clock.System.now(), list) {
    while (true) {
        value = Clock.System.now()
        val wake = list.spaces.flatMap { it.rows }.mapNotNull { it.snoozedUntil }.filter { it > value }.minOrNull()
        delay(minOf(1.minutes, wake?.let { it - value } ?: 1.minutes) + 1.milliseconds)
    }
}

/**
 * The chats of one space ([spaceId], or the one the session opened): the pinned ones side by side,
 * then the others by section. Spaces never mix here; with more than one, the [tabs] choose.
 *
 * On a computer ([wide]) this is the panel beside the open chat, with search and the plus button
 * on top and the tabs under them. On a phone it fills the screen: the menu and plus buttons on
 * top, the tabs under them, and at the bottom App Connect and search over the end of the list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListPane(
    store: ChatListStore,
    wide: Boolean,
    onNewBot: () -> Unit = {},
    /** Opens New group chat; null where the server cannot make one. */
    onNewGroup: (() -> Unit)? = null,
    /** Opens the bot templates; null where there are none to offer. */
    onFromTemplate: (() -> Unit)? = null,
    spaceId: String? = null,
    /** Shows a space that was made here. */
    onSelectSpace: (String?) -> Unit = {},
    /** The tabs of the spaces, over the list while nothing is searched; null with one space. */
    tabs: (@Composable () -> Unit)? = null,
    /** What is typed in the search field. */
    search: TextFieldState = rememberTextFieldState(),
    /** "All" is chosen, where the account has it. */
    allChats: Boolean = false,
    /** Whose picture the phone's Settings button shows, and what it opens. */
    account: Account? = null,
    onOpenSettings: () -> Unit = {},
    /** The linked AI subscriptions, whose rings are beside the phone's plus button; a press on them reads the numbers again. */
    limits: List<PlanLimits> = emptyList(),
    onReadLimits: () -> Unit = {},
    onOpenUsage: () -> Unit = {},
    /** The phone's App Connect button. */
    onAppConnect: () -> Unit = {},
    /** The open chat, highlighted in the wide layout. */
    selected: ChatKey? = null,
    onOpenChat: (ChatRow) -> Unit = {},
    /** Puts the cursor in the search field (the Find shortcut) each time [focusSearch] goes up. */
    searchFocus: FocusRequester = remember { FocusRequester() },
    focusSearch: Int = 0,
    /** Opens the plus button's menu (the New shortcut) each time it goes up. */
    openNew: Int = 0,
    /** Finds more than the names of chats, in every space; null in previews. */
    finder: ChatSearch? = null,
    /** The organization the listed spaces are of, to tell them from those of others in a search. */
    organization: SpaceOrganization? = null,
    /** Opens something the search found. */
    onOpenFound: (SearchTarget) -> Unit = {},
    /** How many bots are archived; the list ends with an Archived row that opens them when above zero. */
    archivedCount: Int = 0,
    onOpenArchived: () -> Unit = {},
    /** Opens a bot's profile to edit it, from the menu. */
    onEditProfile: (ChatRow) -> Unit = {},
    /** A bot was archived or deleted from the list. */
    onArchived: (ChatRow) -> Unit = {},
    /** A chat's messages were deleted from the list. */
    onCleared: (ChatRow) -> Unit = {},
    /** Asks whether to delete a bot or a group. */
    onDelete: (ChatRow) -> Unit = {},
    /** A computer's rows are one line high. */
    compact: Boolean = false,
    /** What the account has to be told: on top of the column on a computer, under the top row on a phone, and over the Spaces' tabs on both. */
    banner: @Composable () -> Unit = {},
    /** At the end of the pane, over a phone's bottom bar. It goes while searching. */
    bottom: @Composable () -> Unit = {},
    /** Under the pinned chats. */
    features: List<ListFeature> = emptyList(),
    /** Over the list, under the tabs, where it stays while the list scrolls; null while there is nothing. */
    lead: (@Composable () -> Unit)? = null,
    /** Which chats have a card that waits for the person. */
    needsYou: NeedsYouState = NeedsYouState(),
) {
    val colors = Nadi2Theme.colors
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val collapsed = remember { mutableStateListOf<String>() }
    val now by rememberNow(state.list)
    val zone = remember { TimeZone.currentSystemDefault() }
    val timeLabels = chatTimeLabels()
    val query = search.text.toString()
    val searching = query.isNotBlank()
    val searched = finder?.state?.collectAsState()?.value ?: SearchState()
    var filter by remember(searching) { mutableStateOf(SearchFilter.ALL) }
    val spaces = state.list.spaces
    val space = spaces.firstOrNull { it.spaceId == spaceId } ?: spaces.firstOrNull { it.isCurrent } ?: spaces.firstOrNull()
    LaunchedEffect(finder, query) { finder?.search(query, spaces) }
    val unassigned = stringResource(Res.string.home_unassigned)
    val origins = state.list.origins
    val all = allChats && origins.isNotEmpty()
    val layout = remember(spaces, all, space, now, unassigned) {
        if (all) unifiedChatLayout(spaces, origins, now) else chatListLayout(space, unassigned, now)
    }
    val sectionsOf: (ChatRow) -> List<ChatSection> = { row -> (if (all) spaces.firstOrNull { it.spaceId == row.spaceId } else space)?.sections.orEmpty() }
    val routes by store.routes.collectAsState()
    val offline = state.offline
    // The whole screen says so then: this one on a phone, the pane beside the list on a computer.
    val nothingLoaded = state.unreachable && spaces.isEmpty()
    val empty = !state.loading && state.error == null && !state.unreachable && if (all) state.list.isEmpty else space?.rows.orEmpty().isEmpty() && space?.sections.orEmpty().isEmpty()
    val retry: () -> Unit = { scope.launch { store.refresh(userInitiated = true) } }
    var changeFailed by remember { mutableStateOf(false) }
    // The question or the form over the list.
    var asking by remember { mutableStateOf<ListQuestion?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val exportFailed = stringResource(Res.string.home_export_failed)
    val files = LocalChatFiles.current
    val fileActions = rememberFileActions()
    val export: (ChatRow) -> Unit = { row ->
        scope.launch {
            when (val chat = store.export(row)) {
                is Nadi2Result.Success -> {
                    val name = safeFileName(chat.value.fileName, "chat.md")
                    val path = files?.cache?.store("export-chat", chat.value.markdown.encodeToByteArray())
                    if (path == null) notice = exportFailed else fileActions.save(path, name, picture = false) { result -> scope.launch { notice = saveNotice(result, name) } }
                }
                is Nadi2Result.Failure -> notice = (chat.error as? Nadi2Error.Http)?.takeIf { it.status == 422 }?.message ?: exportFailed
            }
        }
    }
    val change: (suspend () -> Nadi2Result<Unit>) -> Unit = { send -> scope.launch { changeFailed = send() is Nadi2Result.Failure } }
    val edit by rememberUpdatedState(onEditProfile)
    val openChat by rememberUpdatedState(onOpenChat)
    val delete by rememberUpdatedState(onDelete)
    val canExport = files != null
    val actions = remember(store, wide, routes, canExport) {
        fun <T> on(route: ServerRoute, action: (T) -> Unit): ((T) -> Unit)? = action.takeIf { route in routes }
        ChatActions(
            toggleRead = { row -> change { store.setUnread(row, !row.unread) } },
            togglePinned = { row -> change { store.setPinned(row, !row.pinned) } },
            snooze = { row, until -> change { store.snooze(row, until) } },
            archive = { row -> asking = ListQuestion.Archive(row) },
            editProfile = { row -> edit(row) },
            moveTo = { row, section -> change { store.moveTo(row, section) } },
            newSection = on(ServerRoute.CREATE_SECTION) { row -> asking = ListQuestion.NewSection(row) },
            renameSection = on(ServerRoute.RENAME_SECTION) { section -> asking = ListQuestion.RenameSection(section) },
            deleteSection = on(ServerRoute.REMOVE_SECTION) { section -> asking = ListQuestion.DeleteSection(section) },
            duplicate = on(ServerRoute.DUPLICATE_BOT) { row ->
                change {
                    store.duplicate(row).map { id -> store.state.value.list.row(ChatRow.Kind.BOT, id)?.let { openChat(it) }; Unit }
                }
            },
            export = if (canExport) on(ServerRoute.EXPORT_CHAT, export) else null,
            clear = on(ServerRoute.CLEAR_CHAT) { row -> asking = ListQuestion.Clear(row) },
            delete = on(ServerRoute.REMOVE_BOT) { row -> delete(row) },
        )
    }
    // A group has routes of its own, and no profile, archive or copy.
    val groupActions = remember(actions, routes) {
        ChatActions(
            toggleRead = actions.toggleRead,
            snooze = actions.snooze,
            togglePinned = actions.togglePinned.takeIf { ServerRoute.CHANGE_GROUP in routes },
            moveTo = actions.moveTo,
            newSection = actions.newSection,
            renameSection = actions.renameSection,
            deleteSection = actions.deleteSection,
            export = actions.export,
            clear = actions.clear,
            delete = if (ServerRoute.REMOVE_GROUP in routes) ({ row -> delete(row) }) else null,
        )
    }
    val actionsFor: (ChatRow) -> ChatActions = { if (it.kind == ChatRow.Kind.GROUP) groupActions else actions }
    val labels = chatActionLabels()
    val menus = LocalMenuHost.current
    val openSwipe = remember { OpenSwipe() }
    val listState = rememberLazyListState()
    LaunchedEffect(listState.isScrollInProgress) { if (listState.isScrollInProgress) openSwipe.key = null }
    var snoozedFolded by remember { mutableStateOf(true) }
    // The notice that a change failed goes away by itself.
    LaunchedEffect(changeFailed, notice) {
        if (changeFailed || notice != null) {
            delay(CHANGE_FAILED_NOTICE_MS)
            changeFailed = false
            notice = null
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
            // In a search the row shows what was found.
            needsYou = !searching && needsYou.needsYou(row),
            menuOpen = wide && menus.request?.key == row.key,
            compact = compact,
            origin = if (all && !searching) origins[row.spaceId] else null,
            hoverAction = if (snoozed) ({ UnsnoozeButton { actions.snooze(row, null) } }) else null,
            highlight = query.trim(),
            onClick = {
                if (!preview) {
                    search.clearText()
                    onOpenChat(row)
                }
            },
        ) { ChatAvatar(row, if (compact) 26.dp else Nadi2Theme.dimens.chatAvatar, working = row.working) }
    }
    val openMenuFor: (ChatRow, String, Rect, Offset, Boolean) -> Unit = { row, title, anchor, at, toSnooze ->
        val opened = Clock.System.now()
        val items = chatMenuItems(row, sectionsOf(row), labels, timeLabels, opened, zone, actionsFor(row))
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
    val sectionMenu: @Composable (ChatSection) -> Modifier = { section ->
        val items = sectionMenuItems(section, labels, actions)
        if (items.isEmpty()) Modifier else {
            val title = stringResource(Res.string.home_chat_actions, section.name)
            Modifier
                .opensMenu(title) { anchor, at -> menus.open(MenuRequest(title, items, anchor, at, preview = { SectionHeader(section.name) }, key = section.id)) }
                .semantics { customActions = accessibilityActions(items) }
        }
    }
    val menuModifier: @Composable (ChatRow) -> Modifier = { row ->
        val title = stringResource(Res.string.home_chat_actions, row.name)
        Modifier
            .opensMenu(title) { anchor, at -> openMenuFor(row, title, anchor, at, false) }
            .semantics { customActions = accessibilityActions(chatMenuItems(row, sectionsOf(row), labels, timeLabels, Clock.System.now(), zone, actionsFor(row))) }
    }
    val chatRow: @Composable (ChatRow, Boolean) -> Unit = { row, snoozed ->
        if (wide) {
            rowItem(row, snoozed, menuModifier(row), false)
        } else {
            val title = stringResource(Res.string.home_chat_actions, row.name)
            val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
            val trailing = chatSwipes(row, labels, snoozed, actionsFor(row)) {
                place[0]?.takeIf { it.isAttached }?.boundsInRoot()?.let { openMenuFor(row, title, it, it.center, true) }
            }
            SwipeRow(row.key, openSwipe, readSwipe(row, labels, colors.unread, actions), trailing, Modifier.onGloballyPositioned { place[0] = it }) {
                rowItem(row, snoozed, menuModifier(row), false)
            }
        }
    }
    LaunchedEffect(focusSearch) {
        if (focusSearch > 0) runCatching { searchFocus.requestFocus() }
    }

    val newSpace: (() -> Unit)? = if (ServerRoute.CREATE_SPACE in routes) ({ asking = ListQuestion.NewSpace }) else null
    val underTop: @Composable () -> Unit = {
        if (searching) {
            if (!wide) SearchFilters(filter) { filter = it }
        } else tabs?.invoke()
    }
    // On a phone App Connect and search float over the end of the list.
    var bottomHeight by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().background(colors.background)) {
    Box(Modifier.weight(1f)) {
    Column(Modifier.fillMaxSize()) {
        if (wide) {
            banner()
            Row(
                Modifier.fillMaxWidth().padding(start = Nadi2Spacing.md, end = Nadi2Spacing.sm, top = Nadi2Spacing.md, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SearchField(search, Modifier.weight(1f).focusRequester(searchFocus), placeholder = spaceWords(Res.string.home_search, Res.string.home_search_all), onClear = search::clearText)
                NewMenu(onNewBot, onNewGroup, onFromTemplate, newSpace, openNew) { label, open ->
                    Nadi2IconButton(Nadi2Icons.Plus, label, open, tint = colors.mutedForeground, iconSize = 18.dp, square = true)
                }
            }
            // The chat's side says when the server is out of reach.
            underTop()
        } else {
            LocalWindowChrome.current.let { chrome ->
                chrome.dragArea(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg + chrome.titleBarInset, end = Nadi2Spacing.lg, top = Nadi2Spacing.xs, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        AccountButton(account, onOpenSettings)
                        Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                            PhoneLimitRings(limits, onReadLimits, onOpenUsage)
                            NewMenu(onNewBot, onNewGroup, onFromTemplate, newSpace) { label, open -> GlassButton(Nadi2Icons.Plus, label, open, iconSize = 24.dp) }
                        }
                    }
                }
            }
            banner()
            underTop()
            if (offline && !nothingLoaded) OfflineBanner(stringResource(Res.string.home_offline, cannotReach()), trying = state.trying, onRetry = retry)
        }
        if (changeFailed) OfflineBanner(stringResource(Res.string.home_mark_failed), offline = false)
        notice?.let { OfflineBanner(it, offline = false) }

        if (searching) {
            val listed = remember(spaces) { spaces.flatMap { it.rows }.mapTo(HashSet()) { it.key } }
            // What was typed last may not have reached the search yet.
            val latest = if (finder == null || searched.query == query.trim()) searched else searched.copy(loading = true, error = null)
            val found = remember(spaces, searched, query, organization) { foundIn(spaces, searched, query, organization) }
            SearchResults(
                filter.narrow(found), latest, query.trim(),
                onRetry = { finder?.retry(spaces) },
                onOpen = {
                    search.clearText()
                    onOpenFound(it)
                },
                isListed = { it.key in listed },
                chatRow = { row -> chatRow(row, row.isSnoozed(now)) },
                end = if (wide) Nadi2Spacing.xl else PhoneBarHeight + Nadi2Spacing.xl,
            )
            return@Column
        }
        if (empty) {
            if (wide) {
                // With several Spaces the chat's side names the one that is empty.
                if (LocalSpaceName.current == null) Text(stringResource(Res.string.home_no_chats), Modifier.padding(horizontal = 20.dp, vertical = Nadi2Spacing.xl), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            } else {
                // Above the empty state: that fills the screen, so a row after it would be off screen.
                if (archivedCount > 0) ArchivedRow(archivedCount, onOpenArchived)
                Box(Modifier.fillMaxSize().padding(top = 150.dp), contentAlignment = Alignment.TopCenter) {
                    EmptyState(
                        spaceWords(Res.string.home_no_chats, Res.string.home_no_bots_in),
                        stringResource(if (LocalSpaceName.current == null) Res.string.home_no_chats_body else Res.string.home_no_bots_body),
                        actionLabel = stringResource(Res.string.home_new_bot),
                        onAction = onNewBot,
                        linkLabel = onFromTemplate?.let { stringResource(Res.string.templates_add_from) },
                        onLink = { onFromTemplate?.invoke() },
                    )
                }
            }
            if (wide && archivedCount > 0) ArchivedRow(archivedCount, onOpenArchived)
            return@Column
        }

        UnderLead(lead, listState) {
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = retry,
            modifier = Modifier.fillMaxSize(),
            // A wheel or trackpad pulls the circle out and never lets go of it, so it would stay there.
            enabled = !Nadi2Theme.isDesktop || inBrowser,
        ) {
        val shelf = layout.snoozed.isNotEmpty()
        val shelfOpen = shelf && !snoozedFolded
        val archivedShown = archivedCount > 0
        val footer = (if (shelf) 1 else 0) + (if (shelfOpen) layout.snoozed.size else 0) + (if (archivedShown) 1 else 0) + 1
        val spinning = state.loading && !state.opening && spaces.isEmpty()
        // The mouse moves a chat into another section. A phone has "Move to" in the menu, which the long press opens.
        val drag = remember { SectionDrag() }
        val moveTo = actions.moveTo
        val sectioned = Nadi2Theme.isDesktop && moveTo != null && layout.groups.any { it.section != null }
        val dragItems = remember(layout, sectioned) {
            if (!sectioned) return@remember DragItems(emptyMap(), emptyMap())
            fun key(group: ChatGroup, row: ChatRow) = "${group.key}-${row.kind}-${row.id}"
            DragItems(
                (layout.groups.flatMap { group -> group.rows.map { key(group, it) to group.key } + ("group-${group.key}" to group.key) } + ("group-${ChatGroup.UNASSIGNED}" to ChatGroup.UNASSIGNED)).toMap(),
                layout.groups.flatMap { group -> group.rows.map { key(group, it) to it } }.toMap(),
            )
        }
        val dragging = if (!sectioned) Modifier else Modifier.dragsIntoSections(drag, listState, dragItems) { row, group -> moveTo?.invoke(row, group.takeIf { it != ChatGroup.UNASSIGNED }) }
        LazyColumn(Modifier.fillMaxSize().then(dragging), listState, verticalArrangement = if (wide) FooterAtBottom(footer) else Arrangement.Top) {
            state.error?.let { error ->
                item { RetryLine(error.userText(), retry) }
            }
            if (spinning) item { Spinner() }
            if (nothingLoaded && !wide) item { ServerUnreachable(state.trying, retry, Modifier.fillParentMaxSize()) }
            if (layout.pinned.isNotEmpty()) {
                item(key = "pinned", contentType = "pinned") {
                    PinnedChats(
                        layout.pinned,
                        selected = if (wide) selected else null,
                        onOpenChat = onOpenChat,
                        modifier = Modifier.padding(top = if (wide || lead != null) Nadi2Spacing.xs else Nadi2Spacing.md, bottom = Nadi2Spacing.xs),
                        itemModifier = menuModifier,
                        menuOpen = if (wide) menus.request?.key as? ChatKey else null,
                        needsYou = needsYou::needsYou,
                    )
                }
            }
            for (feature in features) item(key = "feature-${feature.key}", contentType = "feature") { feature.content(space?.spaceId.takeUnless { all }) }
            layout.groups.forEach { group ->
                val folded = group.title != null && group.key in collapsed
                if (group.title != null) item(key = "group-${group.key}", contentType = "header") {
                    SectionHeader(
                        group.title,
                        (group.section?.let { sectionMenu(it) } ?: Modifier).droppedOn(drag.target == group.key),
                        collapsible = true,
                        folded = folded,
                        count = group.rows.size.takeIf { folded },
                        onClick = { if (folded) collapsed.remove(group.key) else collapsed.add(group.key) },
                    )
                }
                if (group.title == null) item(contentType = "space") { Spacer(Modifier.height(Nadi2Spacing.sm)) }
                if (!folded) {
                    items(group.rows, key = { "${group.key}-${it.kind}-${it.id}" }, contentType = { "chat" }) { row -> chatRow(row, false) }
                }
            }
            // Out of every section, while a chat is dragged and nothing is there yet.
            if (sectioned && drag.row != null && layout.groups.none { it.key == ChatGroup.UNASSIGNED }) {
                item(key = "group-${ChatGroup.UNASSIGNED}", contentType = "header") { SectionHeader(unassigned, Modifier.droppedOn(drag.target == ChatGroup.UNASSIGNED)) }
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
            item { Spacer(Modifier.height(if (wide) Nadi2Spacing.xl else PhoneBarHeight + Nadi2Spacing.xl + with(LocalDensity.current) { bottomHeight.toDp() })) }
        }
        DraggedRow(drag) { key -> if (key == ChatGroup.UNASSIGNED) unassigned else layout.groups.firstOrNull { it.key == key }?.title }
        if (!wide) {
            // The unread chats scrolled out of view above and below, each pill taking you to the nearest.
            val before = listOf(state.error != null, spinning, nothingLoaded && !wide).count { it }
            val unreadItems = remember(before, layout, collapsed.toSet(), features.size) {
                unreadListItems(before, layout.pinned, layout.groups.map { ListGroupSpan(it.rows, it.title != null && it.key in collapsed) }, features.size)
            }
            val cover = with(LocalDensity.current) { PhoneBarHeight.roundToPx() }
            val offscreen by remember(listState, unreadItems, cover) { derivedStateOf { offscreenUnreads(unreadItems, listState.layoutInfo, cover) } }
            if (offscreen.aboveCount > 0) {
                UnreadJumpPill(
                    offscreen.aboveCount, above = true,
                    onClick = { scope.launch { listState.animateScrollToItem(offscreen.above.first()) } },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = Nadi2Spacing.sm),
                )
            }
            if (offscreen.belowCount > 0) {
                UnreadJumpPill(
                    offscreen.belowCount, above = false,
                    onClick = { scope.launch { listState.animateScrollToItem(offscreen.below.first()) } },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = PhoneBarHeight + Nadi2Spacing.md),
                )
            }
        }
        }
        }
    }
        if (!wide) {
            if (!searching) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = PhoneBarHeight).onSizeChanged { bottomHeight = it.height }) { bottom() }
            PhoneBar(search, searchFocus, onAppConnect, Modifier.align(Alignment.BottomCenter))
        }
    }
        if (wide && !searching) bottom()
    }
    asking?.let { question ->
        ListQuestionDialog(question, store, space?.spaceId, change, onDone = { asking = null }, onArchived, onCleared, onSpaceMade = onSelectSpace)
    }
}

/**
 * [lead] with the list of [state] under it. The rows on screen stay where they are when [lead]
 * comes, goes or changes its height; only a list at its top makes room for it.
 */
@Composable
private fun UnderLead(lead: (@Composable () -> Unit)?, state: LazyListState, list: @Composable () -> Unit) {
    val before = remember { intArrayOf(-1) }
    Layout({
        Box { lead?.invoke() }
        Box { list() }
    }) { (top, rest), limits ->
        val over = top.measure(limits.copy(minHeight = 0))
        val grown = over.height - before[0]
        // Before the list is measured, so that no frame shows it moved.
        if (before[0] >= 0 && grown != 0) Snapshot.withoutReadObservation {
            val index = state.firstVisibleItemIndex
            val offset = state.firstVisibleItemScrollOffset
            if (index > 0 || offset > 0) state.requestScrollToItem(index, offset + grown)
        }
        before[0] = over.height
        val under = rest.measure(limits.copy(minHeight = 0, maxHeight = (limits.maxHeight - over.height).coerceAtLeast(0)))
        layout(limits.maxWidth, limits.maxHeight) {
            over.place(0, 0)
            under.place(0, over.height)
        }
    }
}

/** The heading of the section a dragged chat would go to. */
@Composable
private fun Modifier.droppedOn(on: Boolean): Modifier {
    if (!on) return this
    val fill = Nadi2Theme.colors.sidebarAccent
    // Drawn under the words, which stay where they are.
    return drawBehind {
        val inset = 8.dp.toPx()
        val top = 6.dp.toPx()
        drawRoundRect(fill, Offset(inset, top), Size(size.width - inset * 2, size.height - top), CornerRadius(Nadi2Radius.row.toPx()))
    }
}

/** The plus button, and its menu where there is more to make than a bot. [button] gets its name and what it does. */
@Composable
private fun NewMenu(onNewBot: () -> Unit, onNewGroup: (() -> Unit)?, onFromTemplate: (() -> Unit)?, onNewSpace: (() -> Unit)?, asked: Int = 0, button: @Composable (String, () -> Unit) -> Unit) {
    if (onNewGroup == null && onFromTemplate == null && onNewSpace == null) {
        button(stringResource(Res.string.home_new_bot), onNewBot)
        return
    }
    var open by remember { mutableStateOf(false) }
    val before = remember { asked }
    LaunchedEffect(asked) { if (asked != before) open = true }
    Box {
        button(stringResource(Res.string.home_new)) { open = true }
        Nadi2Dropdown(open, { open = false }, minWidth = if (Nadi2Theme.isDesktop) 172.dp else 224.dp) {
            DropdownChoice(stringResource(Res.string.home_new_bot), Nadi2Icons.UserRoundPlus) {
                open = false
                onNewBot()
            }
            if (onNewGroup != null) {
                DropdownChoice(stringResource(Res.string.group_new), Nadi2Icons.Users) {
                    open = false
                    onNewGroup()
                }
            }
            if (onFromTemplate != null) {
                DropdownChoice(stringResource(Res.string.templates_from), Nadi2Icons.LayoutTemplate) {
                    open = false
                    onFromTemplate()
                }
            }
            if (onNewSpace != null) {
                DropdownChoice(stringResource(Res.string.home_new_space), Nadi2Icons.LayoutGrid) {
                    open = false
                    onNewSpace()
                }
            }
        }
    }
}

/** How much of the phone's list its bottom bar covers. */
private val PhoneBarHeight = 64.dp

/** App Connect and search, at the bottom of the phone's list. */
@Composable
private fun PhoneBar(search: TextFieldState, focus: FocusRequester, onAppConnect: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val page = colors.background
    Row(
        modifier
            .fillMaxWidth()
            // Rows fade out under the bar.
            .background(Brush.verticalGradient(0f to page.copy(alpha = 0f), 0.45f to page))
            .padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = Nadi2Spacing.lg, bottom = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlassButton(Nadi2Icons.Blocks, stringResource(Res.string.rail_connect), onAppConnect, size = 48.dp)
        Row(
            Modifier.weight(1f).height(48.dp).glass(CircleShape).padding(horizontal = Nadi2Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            Nadi2Icon(Nadi2Icons.Search, 17.dp, colors.mutedForeground)
            PlainTextField(search, spaceWords(Res.string.home_search, Res.string.home_search_all), Nadi2Theme.type.control, Modifier.weight(1f).focusRequester(focus), placeholderColor = colors.mutedForeground)
            if (search.text.isNotEmpty()) Nadi2IconButton(Nadi2Icons.CircleX, stringResource(Res.string.models_search_clear), search::clearText, tint = colors.faintForeground, iconSize = 17.dp, size = 32.dp)
        }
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
    get() = if (kind == ChatRow.Kind.BOT) ChatTarget(botId = id, spaceId = spaceId) else ChatTarget(groupId = id, spaceId = spaceId)

/** The open chat's header, drawn as the row draws it. */
fun ChatRow.header(): ChatHeader = ChatHeader(
    title = name,
    botColor = color,
    group = kind == ChatRow.Kind.GROUP,
    members = memberIds.mapIndexed { i, id -> ChatMember(id, memberNames.getOrNull(i).orEmpty(), memberColors.getOrNull(i).orEmpty()) },
    avatar = { size -> ChatAvatar(this, size, working) },
)

/** A chat's avatar: the bot or the group's members, moving and with the green dot while [working]. */
@Composable
fun ChatAvatar(row: ChatRow, size: androidx.compose.ui.unit.Dp, working: Boolean = false) {
    when (row.kind) {
        ChatRow.Kind.BOT -> BotAvatar(row.color, row.id, size, working = working)
        ChatRow.Kind.GROUP -> GroupAvatar(
            row.memberColors.mapIndexed { i, c -> AvatarMember(row.memberIds.getOrNull(i) ?: "${row.id}-$i", c) },
            size,
            working = working,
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

/** The phone's Settings button: the person's picture, or the first letter of their name on the glass. */
@Composable
private fun AccountButton(account: Account?, onClick: () -> Unit) {
    val name = account?.displayName.orEmpty()
    val label = stringResource(Res.string.home_settings_of, name)
    GlassButton(onClick, Modifier.semantics { contentDescription = label }) { PersonAvatar(name, 38.dp, fill = Color.Transparent, picture = account?.pictureUrl) }
}
