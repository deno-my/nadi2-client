package com.nadi2.client.ui.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.boards.Board
import com.nadi2.client.data.boards.BoardView
import com.nadi2.client.data.boards.BoardsApi
import com.nadi2.client.data.boards.BoardsState
import com.nadi2.client.data.boards.ItemChange
import com.nadi2.client.data.boards.ReadyBoard
import com.nadi2.client.data.boards.ReadyWords
import com.nadi2.client.data.boards.blankBoard
import com.nadi2.client.data.boards.matches
import com.nadi2.client.data.boards.newBoard
import com.nadi2.client.data.boards.viewsFor
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.PanelTitleTop
import com.nadi2.client.ui.OffersSearch
import com.nadi2.client.ui.PhoneSearch
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.accessibilityActions
import com.nadi2.client.ui.artifacts.ArtifactBots
import com.nadi2.client.ui.artifacts.ArtifactNotice
import com.nadi2.client.ui.artifacts.KindTile
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.NameDialog
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.opensMenu
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.resources.boards_none_in
import com.nadi2.client.ui.resources.boards_search_space
import com.nadi2.client.ui.spaces.LocalSpaceName
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Reads the boards while the page is on screen, and hears of changes. */
@Composable
fun ReadsBoards(model: BoardsViewModel) = DisposableEffect(model) {
    model.start()
    onDispose { model.stop() }
}

// The ready-made boards

private class ReadyLook(val icon: ImageVector, val name: StringResource, val has: StringResource, val cards: List<Int>)

private val ReadyBoard.look: ReadyLook
    get() = when (this) {
        ReadyBoard.TASKS -> ReadyLook(boardIcon("list-checks"), Res.string.ready_tasks, Res.string.ready_tasks_has, listOf(3, 2, 1))
        ReadyBoard.CUSTOMERS -> ReadyLook(boardIcon("users"), Res.string.ready_customers, Res.string.ready_customers_has, listOf(2, 3, 1))
        ReadyBoard.EXPENSES -> ReadyLook(boardIcon("receipt"), Res.string.ready_expenses, Res.string.ready_expenses_has, emptyList())
        ReadyBoard.CONTENT_PLAN -> ReadyLook(boardIcon("megaphone"), Res.string.ready_content, Res.string.ready_content_has, listOf(3, 1, 2))
    }

private val ReadyColumns = mapOf(
    "name" to Res.string.ready_col_name, "task" to Res.string.ready_col_task, "customer" to Res.string.ready_col_customer, "expense" to Res.string.ready_col_expense, "title" to Res.string.ready_col_title,
    "status" to Res.string.ready_col_status, "due" to Res.string.ready_col_due, "priority" to Res.string.ready_col_priority, "notes" to Res.string.ready_col_notes, "phone" to Res.string.ready_col_phone,
    "email" to Res.string.ready_col_email, "follow_up" to Res.string.ready_col_follow_up, "value" to Res.string.ready_col_value, "category" to Res.string.ready_col_category, "amount" to Res.string.ready_col_amount,
    "date" to Res.string.ready_col_date, "receipt" to Res.string.ready_col_receipt, "publish" to Res.string.ready_col_publish, "channel" to Res.string.ready_col_channel, "link" to Res.string.ready_col_link,
)

private val ReadyChoices = mapOf(
    "to_do" to Res.string.ready_opt_to_do, "doing" to Res.string.ready_opt_doing, "done" to Res.string.ready_opt_done, "low" to Res.string.ready_opt_low, "medium" to Res.string.ready_opt_medium, "high" to Res.string.ready_opt_high,
    "lead" to Res.string.ready_opt_lead, "talking" to Res.string.ready_opt_talking, "won" to Res.string.ready_opt_won, "lost" to Res.string.ready_opt_lost, "travel" to Res.string.ready_opt_travel, "meals" to Res.string.ready_opt_meals,
    "supplies" to Res.string.ready_opt_supplies, "software" to Res.string.ready_opt_software, "other" to Res.string.ready_opt_other, "idea" to Res.string.ready_opt_idea, "writing" to Res.string.ready_opt_writing,
    "scheduled" to Res.string.ready_opt_scheduled, "published" to Res.string.ready_opt_published, "website" to Res.string.ready_opt_website, "email" to Res.string.ready_opt_email, "social" to Res.string.ready_opt_social,
)

/** The words a new board gets, in the app's language. */
@Composable
internal fun readyWords(): ReadyWords {
    val boards = ReadyBoard.entries.associateWith { stringResource(it.look.name) }
    val columns = ReadyColumns.mapValues { stringResource(it.value) }
    val choices = ReadyChoices.mapValues { stringResource(it.value) }
    return object : ReadyWords {
        override fun board(board: ReadyBoard) = boards.getValue(board)
        override fun column(id: String) = columns.getValue(id)
        override fun choice(id: String) = choices.getValue(id)
    }
}

// What both layouts share

/** The menu of a board: from its "...", a right-click or a long press on its row. */
@Composable
internal fun boardMenu(model: BoardsViewModel, state: BoardsState, board: Board): List<MenuItem> {
    val canEdit = model.canEdit(board, state)
    val pinned = board.pinned == true
    return listOfNotNull(
        MenuItem(stringResource(Res.string.boards_rename), Nadi2Icons.Pencil) { model.question = BoardsQuestion.Rename(board.id) }.takeIf { canEdit && state.loaded },
        MenuItem(stringResource(Res.string.columns_edit), Nadi2Icons.Table) { model.question = BoardsQuestion.EditColumns(board.id) }.takeIf { canEdit },
        MenuItem(stringResource(if (pinned) Res.string.boards_unpin else Res.string.boards_pin), if (pinned) Nadi2Icons.PinOff else Nadi2Icons.Pin) { model.setPinned(board.id, !pinned) },
        // The Space's own calendar stays, as on the web.
        MenuItem(stringResource(Res.string.boards_delete), Nadi2Icons.Trash2, startsGroup = true, destructive = true) { model.question = BoardsQuestion.DeleteBoard(board.id) }.takeIf { canEdit && !board.isCalendar },
    )
}

@Composable
internal fun BoardMore(model: BoardsViewModel, state: BoardsState, board: Board) = Box {
    var open by remember { mutableStateOf(false) }
    val desktop = Nadi2Theme.isDesktop
    Nadi2IconButton(Nadi2Icons.Ellipsis, stringResource(Res.string.boards_more), { open = true }, tint = if (desktop) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.foreground, square = desktop)
    Nadi2Dropdown(open, { open = false }) {
        for (item in boardMenu(model, state, board)) DropdownChoice(item.label, item.icon, destructive = item.destructive, startsGroup = item.startsGroup) {
            open = false
            item.onClick()
        }
    }
}

/** Ask a bot, with the card or sheet it opens. Nothing where there is no bot to ask. */
@Composable
internal fun AskButton(board: Board?, bots: ArtifactBots, onAsk: (ChatRow, String) -> Unit, modifier: Modifier = Modifier) {
    if (bots.rows.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Nadi2Button(stringResource(Res.string.boards_ask), { open = true }, if (Nadi2Theme.isDesktop) Modifier else Modifier.fillMaxWidth(), variant = if (Nadi2Theme.isDesktop) ButtonVariant.OUTLINE else ButtonVariant.SECONDARY, icon = Nadi2Icons.Bot)
        AskBot(open, { open = false }, board, bots, onAsk)
    }
}

/** What there is to know about a board before its items, one under the other. */
@Composable
internal fun BoardNotes(model: BoardsViewModel, state: BoardsState, board: Board, modifier: Modifier = Modifier) {
    val failed = state.unsaved.count { it.boardId == board.id && it.error != null }
    val read = state.items[board.id]
    val again = stringResource(Res.string.item_try_again)
    val notes = listOfNotNull<@Composable () -> Unit>(
        if (failed > 0) ({ BoardNote(pluralStringResource(Res.plurals.board_unsaved, failed, failed), warns = true, action = again) { model.retryAll(board.id) } }) else null,
        if (read?.error != null && read.items.isNotEmpty()) ({ BoardNote(stringResource(Res.string.boards_kept_copy), action = again, onAction = model::refresh) }) else null,
        if (state.isCut(board.id)) ({ BoardNote(stringResource(Res.string.boards_only_latest, BoardsApi.MAX_ITEMS)) }) else null,
        if (board.id in state.readOnly) ({ BoardNote(stringResource(Res.string.boards_read_only)) }) else null,
    )
    if (notes.isNotEmpty()) Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) { for (note in notes) note() }
}

/** The view of an open board, or what stands in its place while there is nothing to show in it. */
@Composable
internal fun BoardViewContent(model: BoardsViewModel, state: BoardsState, board: Board, view: BoardView, search: TextFieldState, bots: ArtifactBots, day: LocalDate, onDay: (LocalDate) -> Unit, modifier: Modifier, beside: BesideChat? = null, onStatus: (String?) -> Unit = {}) {
    val desktop = Nadi2Theme.isDesktop
    val read = state.items[board.id]
    val all = remember(state, board.id) { state.itemsOf(board.id) }
    val query = search.text.toString().trim()
    val items = remember(all, query, board) { if (query.isEmpty()) all else all.filter { it.matches(query, board) } }
    val canEdit = model.canEditItems(board, state)
    val open = model.openItems.lastOrNull()?.takeIf { it.boardId == board.id }?.let { state.idOf(it.itemId) }
    val shown = ShownBoard(
        board, items, boardWords(), bots, canEdit,
        notSaved = state.unsaved.filter { it.error != null }.map { it.itemId }.toSet(),
        openItem = open.takeIf { desktop },
        onOpen = { model.openItem(ItemPlace(board.id, it.id)) },
        onMove = { item, status -> model.move(board, item, status) },
        onNew = { status -> model.question = BoardsQuestion.NewItem(board.id, status) },
        onAdd = { name -> board.nameColumn?.let { model.add(board.id, ItemChange(JsonObject(mapOf(it.id to JsonPrimitive(name))))) } },
        onDelete = { model.question = BoardsQuestion.DeleteItem(ItemPlace(board.id, it.id)) },
        onStatus = onStatus,
        beside = beside,
    )
    Box(modifier.fillMaxSize()) {
        when {
            all.isEmpty() && read?.loaded != true && read?.error != null -> RetryLine(stringResource(Res.string.boards_items_failed), model::refresh)
            all.isEmpty() && read?.loaded != true -> Spinner()
            items.isEmpty() && query.isNotEmpty() -> Text(stringResource(Res.string.boards_no_item_match, query), Modifier.padding(horizontal = if (desktop) shown.inset else 20.dp, vertical = 20.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
            // A Kanban and a calendar show their columns and days, and a computer's table the row to add with.
            all.isEmpty() && (view == BoardView.LIST || view == BoardView.TABLE && !(desktop && canEdit)) ->
                EmptyState(stringResource(Res.string.boards_empty), if (canEdit) stringResource(Res.string.boards_empty_line) else "", Modifier.align(Alignment.Center), board.symbol, compact = true)
            view == BoardView.KANBAN -> if (desktop) KanbanBoard(shown) else PhoneKanban(shown)
            view == BoardView.TABLE -> BoardTable(shown)
            view == BoardView.CALENDAR -> if (desktop) MonthBoard(shown) else PhoneMonth(shown, day, onDay)
            else -> BoardList(shown)
        }
    }
}

/** The dialogs and sheets over the boards, in either layout. */
@Composable
fun BoardsDialogs(model: BoardsViewModel) {
    val state by model.state.collectAsState()
    val close = { model.question = null }
    when (val asked = model.question) {
        null -> Unit
        BoardsQuestion.BlankBoard -> {
            val words = readyWords()
            NameDialog(stringResource(Res.string.boards_blank), stringResource(Res.string.boards_blank_name), stringResource(Res.string.boards_create), {
                close()
                model.create(blankBoard(it, words))
            }, close, maxLength = MAX_BOARD_NAME)
        }
        is BoardsQuestion.Rename -> state.board(asked.boardId)?.let { board ->
            var busy by remember { mutableStateOf(false) }
            var failed by remember { mutableStateOf(false) }
            NameDialog(stringResource(Res.string.boards_rename_title), stringResource(Res.string.boards_blank_name), stringResource(Res.string.boards_rename), { name ->
                busy = true
                failed = false
                model.rename(board.id, name) { done ->
                    busy = false
                    if (done) close() else failed = true
                }
            }, close, initial = board.name, busy = busy, error = if (failed) stringResource(Res.string.boards_rename_failed) else null, maxLength = MAX_BOARD_NAME)
        }
        is BoardsQuestion.EditColumns -> {
            // The columns stay to be edited though the board is changed or taken away elsewhere meanwhile.
            val board = remember { state.board(asked.boardId) }
            if (board != null) EditColumns(model, board, close)
        }
        is BoardsQuestion.NewItem -> state.board(asked.boardId)?.let { NewItem(model, it, asked, close) }
        is BoardsQuestion.DeleteBoard -> state.board(asked.boardId)?.let { board ->
            ConfirmDialog(stringResource(Res.string.boards_delete_title, board.name), stringResource(Res.string.boards_delete_text), stringResource(Res.string.boards_delete), {
                close()
                model.removeBoard(board.id)
            }, close, destructive = true)
        }
        is BoardsQuestion.DeleteItem -> {
            val board = state.board(asked.place.boardId)
            val item = state.item(asked.place.boardId, asked.place.itemId)
            if (board != null && item != null) ConfirmDialog(stringResource(Res.string.item_delete_title, boardWords().title(item, board)), stringResource(Res.string.item_delete_text), stringResource(Res.string.item_delete), {
                close()
                model.removeItem(asked.place)
            }, close, destructive = true)
        }
    }
}

/** The longest name the server takes for a board. */
private const val MAX_BOARD_NAME = 120

@Composable
internal fun BoardsNoticeLine(model: BoardsViewModel, modifier: Modifier) = ArtifactNotice(
    when (model.notice) {
        BoardsNotice.PIN -> stringResource(Res.string.boards_pin_failed)
        BoardsNotice.DELETE_BOARD -> stringResource(Res.string.boards_delete_failed)
        BoardsNotice.DELETE_ITEM -> stringResource(Res.string.item_delete_failed)
        BoardsNotice.CREATE -> stringResource(Res.string.boards_create_failed)
        null -> null
    },
    { model.notice = null }, modifier,
)

// A computer

/** Every board, the pinned ones first, beside the open one. */
@Composable
fun BoardsSidebar(model: BoardsViewModel) {
    val state by model.state.collectAsState()
    val colors = Nadi2Theme.colors
    val search = rememberTextFieldState()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.md, top = PanelTitleTop, bottom = Nadi2Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.boards_title), Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.title)
            if (state.loaded && model.takesChanges) Nadi2IconButton(Nadi2Icons.Plus, stringResource(Res.string.boards_new), { model.making = true }, tint = colors.mutedForeground, iconSize = 18.dp, square = true)
        }
        when {
            state.boards.isNotEmpty() -> {
                SearchField(search, Modifier.padding(horizontal = Nadi2Spacing.md), placeholder = spaceWords(Res.string.boards_search, Res.string.boards_search_space), onClear = { search.clearText() })
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                    BoardSections(state, search.text.toString()) { title, boards ->
                        if (title != null) SectionHeader(title)
                        Column(Modifier.padding(horizontal = Nadi2Spacing.sm).padding(top = if (title == null) 10.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xxs)) {
                            for (board in boards) key(board.id) { SidebarBoard(model, state, board) }
                        }
                    }
                }
            }
            state.error != null && !state.unavailable -> RetryLine(stringResource(Res.string.boards_load_failed), model::refresh)
            state.unavailable -> Unit
            state.loaded -> Text(spaceWords(Res.string.boards_none_yet, Res.string.boards_none_in), Modifier.padding(horizontal = Nadi2Spacing.lg), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            else -> Spinner()
        }
    }
}

/** The pinned boards and then the others that match [query], without headings where only one kind is there. */
@Composable
internal fun BoardSections(state: BoardsState, query: String, section: @Composable (String?, List<Board>) -> Unit) {
    val words = query.trim()
    val (pinned, others) = state.boards.filter { it.name.contains(words, ignoreCase = true) }.partition { it.pinned == true }
    if (pinned.isEmpty() && others.isEmpty()) {
        Text(stringResource(Res.string.boards_no_match, words), Modifier.padding(horizontal = if (Nadi2Theme.isDesktop) Nadi2Spacing.lg else 20.dp, vertical = 16.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        return
    }
    if (pinned.isNotEmpty()) section(stringResource(Res.string.boards_pinned), pinned)
    if (others.isNotEmpty()) section(if (pinned.isEmpty()) null else stringResource(Res.string.boards_all), others)
}

/** The board's own menu, from a right-click or a long press on its row. */
@Composable
internal fun Modifier.opensBoardMenu(model: BoardsViewModel, state: BoardsState, board: Board, preview: @Composable () -> Unit): Modifier {
    val menus = LocalMenuHost.current
    val items = boardMenu(model, state, board)
    val title = stringResource(Res.string.board_item_menu, board.name)
    return opensMenu(title) { anchor, at -> menus.open(MenuRequest(title, items, anchor, at, preview, key = board.id)) }.semantics { customActions = accessibilityActions(items) }
}

@Composable
private fun SidebarBoard(model: BoardsViewModel, state: BoardsState, board: Board) {
    val colors = Nadi2Theme.colors
    val on = board.id == model.boardId && !model.making
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val told = board.count?.let { "${board.name}, ${pluralStringResource(Res.plurals.boards_items, it, it)}" } ?: board.name
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.row)).background(if (on) colors.sidebarAccent else if (hovered) colors.sidebarHover else Color.Transparent).hoverable(hover)
            .opensBoardMenu(model, state, board) {}.clickable(role = Role.Button) { model.open(board.id) }
            .semantics(mergeDescendants = true) {
                contentDescription = told
                selected = on
            }.padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KindTile(board.symbol, 28.dp)
        Line(board.name, Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), colors.foreground, Modifier.weight(1f))
        board.count?.let { Text("$it", color = colors.mutedForeground, style = Nadi2Theme.type.caption) }
    }
}

/** The open board, or the ways to begin one. */
@Composable
fun BoardsPane(model: BoardsViewModel, bots: ArtifactBots, onAsk: (ChatRow, String) -> Unit) {
    val state by model.state.collectAsState()
    LaunchedEffect(state.boards.isEmpty(), model.boardId) { model.openAny() }
    val board = state.board(model.boardId)
    Box(Modifier.fillMaxSize()) {
        when {
            state.unavailable -> Unavailable(Modifier.align(Alignment.Center))
            state.boards.isEmpty() && state.loaded || model.making -> FirstVisit(model, bots, onAsk)
            board != null -> key(board.id) { BoardPage(model, state, board, bots, onAsk) }
            state.boards.isEmpty() && state.error != null -> RetryLine(stringResource(Res.string.boards_load_failed), model::refresh)
            state.boards.isEmpty() -> Spinner()
            else -> EmptyState(stringResource(Res.string.boards_title), stringResource(Res.string.boards_pick), Modifier.align(Alignment.Center), Nadi2Icons.ClipboardList)
        }
        BoardsNoticeLine(model, Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp))
    }
}

@Composable
internal fun Unavailable(modifier: Modifier) =
    EmptyState(stringResource(Res.string.boards_unavailable), stringResource(Res.string.boards_unavailable_line), modifier, Nadi2Icons.ClipboardList)

/** An open board: its name and buttons, the views as tabs with the search beside them, and the view. */
@Composable
private fun BoardPage(model: BoardsViewModel, state: BoardsState, board: Board, bots: ArtifactBots, onAsk: (ChatRow, String) -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val search = rememberTextFieldState()
    val items = remember(state, board.id) { state.itemsOf(board.id) }
    val view = model.view(board, items, phone = false)
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = PageInset, end = 20.dp, top = PanelTitleTop, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Line(board.name, type.title, colors.foreground, Modifier.weight(1f, fill = false).semantics { heading() })
                board.count?.let { Text(pluralStringResource(Res.plurals.boards_items, it, it), Modifier.padding(top = 4.dp), color = colors.mutedForeground, style = type.secondary, maxLines = 1) }
            }
            AskButton(board, bots, onAsk)
            if (model.canEdit(board, state)) Nadi2Button(stringResource(Res.string.item_new), { model.question = BoardsQuestion.NewItem(board.id) }, icon = Nadi2Icons.Plus)
            BoardMore(model, state, board)
        }
        ViewTabs(board.viewsFor(items), view, { model.setView(board.id, it) }) {
            SearchField(search, Modifier.width(190.dp), placeholder = stringResource(Res.string.boards_search_in, board.name), onClear = { search.clearText() })
        }
        BoardNotes(model, state, board, Modifier.padding(horizontal = PageInset).padding(top = 14.dp))
        val today = boardWords().today
        BoardViewContent(model, state, board, view, search, bots, today, {}, Modifier.weight(1f))
    }
}

/** What a person sees before there is any board, and the ways to begin another. */
@Composable
private fun FirstVisit(model: BoardsViewModel, bots: ArtifactBots, onAsk: (ChatRow, String) -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val words = readyWords()
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PageInset, vertical = 28.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 720.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(colors.muted), contentAlignment = Alignment.Center) { Nadi2Icon(Nadi2Icons.ClipboardList, 28.dp, colors.mutedForeground) }
            Text(stringResource(if (model.making) Res.string.boards_new else Res.string.boards_line), Modifier.padding(top = 18.dp).semantics { heading() }, color = colors.foreground, style = type.title, textAlign = TextAlign.Center)
            if (model.takesChanges) {
                Text(stringResource(Res.string.boards_line_more), Modifier.padding(top = 6.dp), color = colors.mutedForeground, style = type.body, textAlign = TextAlign.Center)
                Column(Modifier.padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                    for (pair in ReadyBoard.entries.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                        for (ready in pair) ReadyCard(ready, !model.busy, Modifier.weight(1f)) { model.create(newBoard(ready, words)) }
                    }
                }
            }
            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                if (model.takesChanges) Nadi2Button(stringResource(Res.string.boards_blank), { model.question = BoardsQuestion.BlankBoard }, variant = ButtonVariant.OUTLINE, icon = Nadi2Icons.Plus, enabled = !model.busy)
                AskButton(null, bots, onAsk)
            }
        }
    }
}

@Composable
private fun ReadyCard(ready: ReadyBoard, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    val look = ready.look
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        modifier.clip(shape).background(if (hovered) colors.sidebarHover else if (colors.isDark) colors.card else colors.dialog).hairline(colors.cardOutline, shape).hoverable(hover)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Nadi2Icon(look.icon, 20.dp, colors.foreground)
            Text(stringResource(look.name), Modifier.padding(top = 10.dp), color = colors.foreground, style = Nadi2Theme.type.cardTitle.copy(fontWeight = FontWeight.SemiBold))
            Text(stringResource(look.has), Modifier.padding(top = 2.dp), color = colors.mutedForeground, style = Nadi2Theme.type.caption, minLines = 2)
        }
        BoardSketch(look.cards, Modifier.width(130.dp).height(66.dp))
    }
}

// A phone

/** Back, with the name of what it goes to. */
@Composable
internal fun BackTo(name: String?, onBack: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp)
    if (name != null) Line(name, Nadi2Theme.type.body, Nadi2Theme.colors.foreground, Modifier.widthIn(max = 200.dp).clickable(role = Role.Button, onClick = onBack))
}

@Composable
internal fun PageTitle(title: String, detail: String? = null, /** Leads from the name to the other boards. */ onPick: (() -> Unit)? = null) = Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
    if (onPick == null) Line(title, Nadi2Theme.type.largeTitle, Nadi2Theme.colors.foreground, Modifier.weight(1f, fill = false).semantics { heading() })
    else Row(
        Modifier.weight(1f, fill = false).clip(RoundedCornerShape(Nadi2Radius.inset)).clickable(onClickLabel = stringResource(Res.string.dock_pick), role = Role.DropdownList, onClick = onPick).semantics { heading() },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Line(title, Nadi2Theme.type.largeTitle, Nadi2Theme.colors.foreground, Modifier.weight(1f, fill = false))
        Nadi2Icon(Nadi2Icons.ChevronDown, 20.dp, Nadi2Theme.colors.mutedForeground)
    }
    if (detail != null) Text(detail, Modifier.padding(start = Nadi2Spacing.sm, bottom = 4.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1)
}

/** One row of a phone's card: a tile, a name with a line under it, and a chevron. */
@Composable
internal fun TileRow(icon: ImageVector, title: String, line: String?, small: Boolean, first: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, /** For a row that is picked and leads nowhere: whether it is. */ picked: Boolean? = null, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    if (!first) HorizontalDivider(Modifier.padding(start = 68.dp), Nadi2Layout.hairline, colors.border)
    Row(
        modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 62.dp).padding(horizontal = Nadi2Spacing.lg, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(colors.secondary), contentAlignment = Alignment.Center) { Nadi2Icon(icon, 20.dp, colors.foreground) }
        Column(Modifier.weight(1f)) {
            Line(title, Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), colors.foreground)
            if (line != null) Line(line, if (small) Nadi2Theme.type.caption else Nadi2Theme.type.secondary, colors.mutedForeground)
        }
        when (picked) {
            null -> Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
            true -> Nadi2Icon(Nadi2Icons.Check, 18.dp, colors.link)
            false -> Unit
        }
    }
}

/** The pages of Boards on a phone, the top one last. Each has an id of its own for the stack. */
class BoardsPhonePage(val id: String, val content: @Composable () -> Unit)

/** With [onBack] the boards are a page over the chat that led to them; without it they are a place of the home, and only what opens over them is here. */
fun phoneBoardsPages(model: BoardsViewModel, bots: ArtifactBots, personId: String?, onBack: (() -> Unit)?, onAsk: (ChatRow, String) -> Unit): List<BoardsPhonePage> = buildList {
    if (onBack != null) add(BoardsPhonePage("boards") { PhoneBoards(model, bots, onBack, onAsk) })
    if (model.making) add(BoardsPhonePage("new board") { PhoneNewBoard(model, bots, onAsk) })
    model.boardId?.let { id -> add(BoardsPhonePage("board $id") { PhoneBoard(model, id, bots, onAsk) }) }
    for (place in model.openItems) add(BoardsPhonePage("item ${place.boardId} ${place.itemId}") { PhoneItemPage(model, place, bots, personId) })
}

/** Every board of the shown Space on a phone: a page with a way [onBack], or without one a place, whose [search] is in the top bar of the home. */
@Composable
internal fun PhoneBoards(model: BoardsViewModel, bots: ArtifactBots, onBack: (() -> Unit)?, onAsk: (ChatRow, String) -> Unit, search: PhoneSearch? = null) {
    val state by model.state.collectAsState()
    val typed = rememberTextFieldState()
    // What is found scrolls by itself, so the boards are where they were once the search ends.
    val list = rememberScrollState()
    val found = rememberScrollState()
    val words = spaceWords(Res.string.boards_search, Res.string.boards_search_space)
    if (search != null && state.boards.isNotEmpty() && !state.unavailable) OffersSearch(search, typed, words)
    Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        Column(Modifier.fillMaxSize()) {
            if (onBack != null) TopBar(leading = { BackTo(null, onBack) }, trailing = {
                if (state.boards.isNotEmpty() && model.takesChanges) Nadi2IconButton(Nadi2Icons.Plus, stringResource(Res.string.boards_new), { model.making = true }, iconSize = 24.dp)
            })
            if (onBack != null) PageTitle(stringResource(Res.string.boards_title))
            when {
                state.unavailable -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Unavailable(Modifier) }
                state.boards.isNotEmpty() -> {
                    if (onBack != null) SearchField(typed, Modifier.padding(horizontal = Nadi2Spacing.lg).padding(top = 4.dp), placeholder = words, onClear = { typed.clearText() })
                    Column(Modifier.weight(1f).verticalScroll(if (typed.text.isEmpty()) list else found).padding(bottom = 20.dp)) {
                        BoardSections(state, typed.text.toString()) { title, boards ->
                            if (title != null) GroupLabel(title)
                            Group(if (title == null) Modifier.padding(top = 16.dp) else Modifier) {
                                boards.forEachIndexed { at, board ->
                                    key(board.id) {
                                        val items = board.count?.let { pluralStringResource(Res.plurals.boards_items, it, it) }
                                        TileRow(board.symbol, board.name, items, small = false, first = at == 0, Modifier.opensBoardMenu(model, state, board) { Group { TileRow(board.symbol, board.name, items, small = false, first = true) {} } }) { model.open(board.id) }
                                    }
                                }
                            }
                        }
                    }
                }
                state.loaded -> WaysToBegin(model, bots, onAsk, Modifier.weight(1f).padding(top = if (onBack == null) Nadi2Spacing.lg else 0.dp))
                state.error != null -> RetryLine(stringResource(Res.string.boards_load_failed), model::refresh)
                else -> Spinner()
            }
        }
        BoardsNoticeLine(model, Modifier.align(Alignment.BottomCenter).padding(bottom = if (onBack == null) 16.dp else 40.dp))
    }
}

@Composable
private fun PhoneNewBoard(model: BoardsViewModel, bots: ArtifactBots, onAsk: (ChatRow, String) -> Unit) = Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
    Column(Modifier.fillMaxSize()) {
        TopBar(leading = { BackTo(stringResource(Res.string.boards_title)) { model.back() } })
        PageTitle(stringResource(Res.string.boards_new))
        WaysToBegin(model, bots, onAsk, Modifier.weight(1f))
    }
    BoardsNoticeLine(model, Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp))
}

@Composable
private fun WaysToBegin(model: BoardsViewModel, bots: ArtifactBots, onAsk: (ChatRow, String) -> Unit, modifier: Modifier) {
    val words = readyWords()
    var asking by remember { mutableStateOf(false) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        if (!model.making) LocalSpaceName.current?.let {
            Text(stringResource(Res.string.boards_none_in, it), Modifier.padding(horizontal = 20.dp).padding(bottom = 4.dp), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.cardTitle)
        }
        Text(stringResource(Res.string.boards_line), Modifier.padding(horizontal = 20.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
        if (model.takesChanges) {
            GroupLabel(stringResource(Res.string.boards_ready))
            Group {
                for (ready in ReadyBoard.entries) TileRow(ready.look.icon, stringResource(ready.look.name), stringResource(ready.look.has), small = true, first = ready.ordinal == 0, enabled = !model.busy) { model.create(newBoard(ready, words)) }
            }
        }
        if (!model.takesChanges && bots.rows.isEmpty()) return@Column
        GroupLabel(stringResource(Res.string.boards_own))
        Group {
            if (model.takesChanges) TileRow(Nadi2Icons.Plus, stringResource(Res.string.boards_blank), stringResource(Res.string.boards_blank_line), small = true, first = true, enabled = !model.busy) { model.question = BoardsQuestion.BlankBoard }
            if (bots.rows.isNotEmpty()) TileRow(Nadi2Icons.Bot, stringResource(Res.string.boards_ask), stringResource(Res.string.boards_ask_line), small = true, first = !model.takesChanges) { asking = true }
        }
        AskBot(asking, { asking = false }, null, bots, onAsk)
    }
}

/** A board over its chat on a phone: the chat's name, the way back to it, and the way to the other boards. */
internal class OverChat(val from: String, val onBack: () -> Unit, val onPick: () -> Unit, val beside: BesideChat, val search: TextFieldState)

/** An open board on a phone, with what can always be done on it in reach of the thumb. [over] a chat its bot is a step back, and not asked from here. */
@Composable
internal fun PhoneBoard(model: BoardsViewModel, boardId: String, bots: ArtifactBots, onAsk: ((ChatRow, String) -> Unit)?, over: OverChat? = null) {
    val state by model.state.collectAsState()
    // It is drawn once more as it slides away after it was deleted.
    var last by remember { mutableStateOf(state.board(boardId)) }
    val board = (state.board(boardId) ?: last ?: return).also { last = it }
    val items = remember(state, boardId) { state.itemsOf(boardId) }
    val view = model.view(board, items, phone = true)
    val search = over?.search ?: rememberTextFieldState()
    var searching by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val today = boardWords().today
    var day by remember { mutableStateOf(today) }
    var status by remember { mutableStateOf<String?>(null) }
    val searchIn = stringResource(Res.string.boards_search_in, board.name)
    LaunchedEffect(searching) { if (searching) focus.requestFocus() }
    Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(leading = { if (over != null) BackTo(over.from, over.onBack) else BackTo(stringResource(Res.string.boards_title)) { model.back() } }, trailing = {
                Nadi2IconButton(if (searching) Nadi2Icons.X else Nadi2Icons.Search, if (searching) stringResource(Res.string.boards_search_close) else searchIn, {
                    searching = !searching
                    if (!searching) search.clearText()
                })
                BoardMore(model, state, board)
            })
            PageTitle(board.name, board.count?.let { pluralStringResource(Res.plurals.boards_items, it, it) }, over?.onPick)
            if (searching) SearchField(search, Modifier.padding(horizontal = Nadi2Spacing.lg, vertical = 4.dp).focusRequester(focus), placeholder = searchIn, onClear = { search.clearText() })
            ViewTabs(board.viewsFor(items), view, { model.setView(board.id, it) })
            BoardNotes(model, state, board, Modifier.padding(horizontal = Nadi2Spacing.lg).padding(top = 10.dp))
            BoardViewContent(model, state, board, view, search, bots, day, { day = it }, Modifier.weight(1f), over?.beside) { status = it }
            val canEdit = model.canEdit(board, state)
            val asks = onAsk != null && bots.rows.isNotEmpty()
            if (canEdit || asks) Row(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (asks) AskButton(board, bots, onAsk, Modifier.weight(1f))
                if (canEdit) Nadi2Button(stringResource(Res.string.item_new), { model.question = BoardsQuestion.NewItem(board.id, status.takeIf { view == BoardView.KANBAN }, day.takeIf { view == BoardView.CALENDAR }) }, Modifier.weight(1f), icon = Nadi2Icons.Plus)
            }
        }
        BoardsNoticeLine(model, Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp))
    }
}
