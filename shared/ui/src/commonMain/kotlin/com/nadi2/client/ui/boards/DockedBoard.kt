package com.nadi2.client.ui.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.data.boards.Board
import com.nadi2.client.data.boards.BoardsState
import com.nadi2.client.data.boards.viewsFor
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.ui.ChatRowItem
import com.nadi2.client.ui.RetryLine

import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.artifacts.KindTile
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.FocusOnOpen
import com.nadi2.client.ui.components.MenuPosition
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PageIcon
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.components.SheetHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.menuSurface
import com.nadi2.client.ui.components.overKeyboard
import com.nadi2.client.ui.components.searchFillInDialog
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.keyboardOutline
import com.nadi2.client.ui.pages.PageHost
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.boards_items
import com.nadi2.client.ui.resources.boards_load_failed
import com.nadi2.client.ui.resources.boards_search
import com.nadi2.client.ui.resources.boards_search_close
import com.nadi2.client.ui.resources.boards_search_in
import com.nadi2.client.ui.resources.boards_search_space
import com.nadi2.client.ui.resources.boards_title
import com.nadi2.client.ui.resources.dock_back
import com.nadi2.client.ui.resources.dock_changed
import com.nadi2.client.ui.resources.dock_close
import com.nadi2.client.ui.resources.dock_gone
import com.nadi2.client.ui.resources.dock_gone_line
import com.nadi2.client.ui.resources.dock_gone_line_phone
import com.nadi2.client.ui.resources.dock_open
import com.nadi2.client.ui.resources.dock_open_named
import com.nadi2.client.ui.resources.dock_pick
import com.nadi2.client.ui.resources.dock_tabs
import com.nadi2.client.ui.resources.item_new
import com.nadi2.client.ui.resources.page_close
import com.nadi2.client.ui.resources.page_full_size
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

internal const val DOCKED_BOARD_TAG = "docked-board"
internal const val DOCK_PICKER_TAG = "dock-picker"
internal const val BOARD_ROW_TAG = "board-row"

/** The height of the bar of a board or a page beside a chat: with the line under it the same as the chat's. */
internal val PanelBarHeight = Nadi2Layout.windowStripHeight - Nadi2Layout.hairline

/**
 * A chat's board beside it on a computer: a bar with its name, which leads to the other boards, its views, and the
 * view. An open item takes the place of the board and leads back to it. [page] is open beside the chat as well, and
 * the two are then tabs in the bar.
 */
@Composable
internal fun DockedBoard(dock: ChatDock, place: DockPlace, thread: ThreadState, page: PageHost?, modifier: Modifier = Modifier) {
    val model = dock.model
    val state by model.state.collectAsState()
    val boardId = dock.boardId ?: return
    val board = state.board(boardId)
    val item = model.openItems.lastOrNull()
    val colors = Nadi2Theme.colors
    val name = board?.name ?: stringResource(Res.string.boards_title)
    ReadsBoards(model)
    BoardsDialogs(model)
    Box(modifier.fillMaxSize().background(colors.background).testTag(DOCKED_BOARD_TAG).semantics { paneTitle = name }) {
        Column(Modifier.fillMaxSize()) {
            DockBar(Modifier.padding(start = if (item != null || page != null) 8.dp else 9.dp)) {
                if (item != null) Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.dock_back), model::closeItem, iconSize = 18.dp, square = true)
                if (page != null) DockTabs(dock, page, Modifier.weight(1f))
                else Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    if (item == null) BoardName(dock, state)
                    else {
                        // An item linked from another board says which one it is of.
                        val of = state.board(item.boardId)
                        Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Nadi2Icon(of?.symbol ?: Nadi2Icons.ClipboardList, 16.dp, colors.foreground)
                            Line(of?.name ?: name, Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium), colors.foreground, Modifier.semantics { heading() })
                        }
                    }
                }
                if (item != null) ItemMenuFor(model, state, item)
                if (board != null) PanelButton(Nadi2Icons.Maximize, stringResource(Res.string.page_full_size)) { place.onFullSize(boardId, item) }
                if (page == null) PanelButton(Nadi2Icons.X, stringResource(Res.string.dock_close), dock::close)
            }
            HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.paneDivider)
            when {
                item != null -> DockedItem(model, item, place.bots, place.personId)
                board != null -> key(boardId) { DockedViews(dock, place, state, board, thread) }
                else -> NoBoard(model, state, Modifier.weight(1f))
            }
        }
        BoardsNoticeLine(model, Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp))
    }
}

/** The bar over what is open beside a chat. */
@Composable
internal fun DockBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().height(PanelBarHeight).padding(end = Nadi2Spacing.sm),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs), content = content,
)

@Composable
private fun PanelButton(icon: ImageVector, label: String, onClick: () -> Unit) =
    Nadi2IconButton(icon, label, onClick, tint = Nadi2Theme.colors.mutedForeground, iconSize = 16.dp, size = 28.dp, square = true)

/** Why there is no board to see where one was open: it is being read, could not be, or is gone. */
@Composable
private fun NoBoard(model: BoardsViewModel, state: BoardsState, modifier: Modifier) = Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    when {
        state.unavailable -> Unavailable(Modifier)
        state.loaded -> EmptyState(stringResource(Res.string.dock_gone), stringResource(if (Nadi2Theme.isDesktop) Res.string.dock_gone_line else Res.string.dock_gone_line_phone), Modifier, Nadi2Icons.ClipboardList, compact = true)
        state.error != null -> RetryLine(stringResource(Res.string.boards_load_failed), model::refresh)
        else -> Spinner()
    }
}

/** The views, the search and the way to add an item under the bar, and then the board itself. */
@Composable
private fun DockedViews(dock: ChatDock, place: DockPlace, state: BoardsState, board: Board, thread: ThreadState) {
    val model = dock.model
    val colors = Nadi2Theme.colors
    val search = rememberTextFieldState()
    var searching by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val beside = rememberBesideChat(dock, state, thread, search, busy = searching)
    val items = remember(state, board.id) { state.itemsOf(board.id) }
    val view = model.view(board, items, phone = false)
    val searchIn = stringResource(Res.string.boards_search_in, board.name)
    val endSearch = {
        searching = false
        search.clearText()
    }
    Column(Modifier.fillMaxSize().notesUse(beside)) {
        ViewTabs(board.viewsFor(items), view, { model.setView(board.id, it) }, inset = PanelInset) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PanelButton(if (searching) Nadi2Icons.X else Nadi2Icons.Search, if (searching) stringResource(Res.string.boards_search_close) else searchIn) { if (searching) endSearch() else searching = true }
                if (model.canEdit(board, state)) Nadi2Button(stringResource(Res.string.item_new), { model.question = BoardsQuestion.NewItem(board.id) }, icon = Nadi2Icons.Plus)
            }
        }
        if (searching) {
            SearchField(
                search,
                Modifier.padding(horizontal = PanelInset).padding(top = 10.dp).focusRequester(focus).onPreviewKeyEvent {
                    (it.type == KeyEventType.KeyDown && it.key == Key.Escape).also { closes -> if (closes) endSearch() }
                },
                placeholder = searchIn, onClear = { search.clearText() }, fill = colors.accent,
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
        BoardNotes(model, state, board, Modifier.padding(horizontal = PanelInset).padding(top = 10.dp))
        BoardViewContent(model, state, board, view, search, place.bots, boardWords().today, {}, Modifier.weight(1f), beside)
    }
}

/** The open board's name in the bar, which leads to the others. */
@Composable
private fun BoardName(dock: ChatDock, state: BoardsState) = Box {
    var open by remember { mutableStateOf(false) }
    val colors = Nadi2Theme.colors
    val board = state.board(dock.boardId)
    val name = board?.name ?: stringResource(Res.string.boards_title)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val shape = RoundedCornerShape(Nadi2Theme.dimens.controlRadius)
    val picks = stringResource(Res.string.dock_pick)
    Row(
        Modifier.clip(shape).background(if (open || hovered) colors.accent else Color.Transparent).keyboardOutline(hover, shape)
            .clickable(hover, indication = null, onClickLabel = picks, role = Role.DropdownList) { open = true }
            .semantics { heading() }.height(28.dp).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Nadi2Icon(board?.symbol ?: Nadi2Icons.ClipboardList, 16.dp, colors.foreground)
        Line(name, Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium), colors.foreground, Modifier.weight(1f, fill = false))
        Nadi2Icon(Nadi2Icons.ChevronDown, 12.dp, colors.mutedForeground)
    }
    if (open) BoardPicker(dock, state) { open = false }
}

/** The board and the page that are open beside one chat. Each has its own way to close; the board's leads to the others too. */
@Composable
internal fun DockTabs(dock: ChatDock, page: PageHost, modifier: Modifier = Modifier) {
    val state by dock.model.state.collectAsState()
    val board = state.board(dock.boardId)
    val label = stringResource(Res.string.dock_tabs)
    var open by remember { mutableStateOf(false) }
    Row(modifier.selectableGroup().semantics { contentDescription = label }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        val onBoard = dock.tab == DockTab.BOARD
        val name = board?.name ?: stringResource(Res.string.boards_title)
        Box(Modifier.weight(1f, fill = false)) {
            DockTabButton(onBoard, name, if (onBoard) stringResource(Res.string.dock_pick) else null, stringResource(Res.string.dock_close), onClose = dock::close, onClick = {
                if (onBoard) open = true else dock.tab = DockTab.BOARD
            }, icon = { Nadi2Icon(board?.symbol ?: Nadi2Icons.ClipboardList, 15.dp, it) }, arrow = true)
            if (open) BoardPicker(dock, state) { open = false }
        }
        DockTabButton(!onBoard, page.shownTitle, null, stringResource(Res.string.page_close), onClose = page::close, onClick = { dock.tab = DockTab.PAGE }, icon = { PageIcon(12.dp) }, arrow = false, Modifier.weight(1f, fill = false))
    }
}

@Composable
private fun DockTabButton(on: Boolean, name: String, does: String?, closeLabel: String, onClose: () -> Unit, onClick: () -> Unit, icon: @Composable (Color) -> Unit, arrow: Boolean, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val shape = RoundedCornerShape(8.dp)
    val ink = if (on) colors.foreground else colors.mutedForeground
    Row(
        modifier.clip(shape).background(if (on) colors.sidebarAccent else if (hovered) colors.sidebarHover else Color.Transparent).height(30.dp).padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            Modifier.weight(1f, fill = false).keyboardOutline(hover, shape).clickable(hover, indication = null, onClickLabel = does, role = Role.Tab, onClick = onClick)
                .semantics(mergeDescendants = true) { selected = on }.height(30.dp).padding(start = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            icon(ink)
            Line(name, Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium), ink, Modifier.weight(1f, fill = false))
            if (arrow) Nadi2Icon(Nadi2Icons.ChevronDown, 12.dp, colors.mutedForeground)
        }
        Nadi2IconButton(Nadi2Icons.X, closeLabel, onClose, tint = colors.mutedForeground, iconSize = 13.dp, size = 20.dp, square = true)
    }
}

/** Every board of the chat's Space under the open one's name. One that is picked takes its place. */
@Composable
private fun BoardPicker(dock: ChatDock, state: BoardsState, onDismiss: () -> Unit) {
    val search = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val position = with(LocalDensity.current) { MenuPosition(IntOffset(0, 4.dp.roundToPx()), margin = 8.dp.roundToPx()) }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val keys = LocalFocusManager.current
        Column(
            Modifier.width(PickerWidth).heightIn(max = 480.dp).menuSurface().padding(3.dp).testTag(DOCK_PICKER_TAG).onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> onDismiss()
                    Key.DirectionDown -> keys.moveFocus(FocusDirection.Next)
                    Key.DirectionUp -> keys.moveFocus(FocusDirection.Previous)
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
        ) {
            SearchField(search, Modifier.focusRequester(focus), placeholder = spaceWords(Res.string.boards_search, Res.string.boards_search_space), onClear = { search.clearText() }, fill = searchFillInDialog)
            FocusOnOpen(focus)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                BoardSections(state, search.text.toString()) { title, boards ->
                    if (title != null) SectionHeader(title)
                    Column(Modifier.padding(top = if (title == null) 8.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xxs)) {
                        for (board in boards) key(board.id) {
                            PickedBoard(board, board.id == dock.boardId) {
                                onDismiss()
                                dock.open(board.id)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val PickerWidth = 312.dp

@Composable
private fun PickedBoard(board: Board, on: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val shape = RoundedCornerShape(Nadi2Radius.row)
    val told = board.count?.let { "${board.name}, ${pluralStringResource(Res.plurals.boards_items, it, it)}" } ?: board.name
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (on) colors.sidebarAccent else if (hovered) colors.accent else Color.Transparent).keyboardOutline(hover, shape)
            .selectable(on, hover, indication = null, role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = told }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KindTile(board.symbol, 28.dp)
        Line(board.name, Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), colors.foreground, Modifier.weight(1f))
        board.count?.let { Line("$it", Nadi2Theme.type.caption, colors.mutedForeground) }
        if (on) Nadi2Icon(Nadi2Icons.Check, 13.dp, colors.foreground) else Spacer(Modifier.width(13.dp))
    }
}

// In the chat

/** Says in the chat that its bot changed a board, and opens it. */
@Composable
internal fun BoardRow(board: Board, count: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(Nadi2Radius.card)
    val opens = stringResource(Res.string.dock_open_named, board.name)
    Row(
        modifier.widthIn(max = if (desktop) 520.dp else Dp.Unspecified).fillMaxWidth().testTag(BOARD_ROW_TAG).clip(shape).background(colors.dialog).hairline(colors.cardOutline, shape)
            .height(if (desktop) 44.dp else 52.dp).padding(start = Nadi2Spacing.md, end = if (desktop) 10.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KindTile(board.symbol, if (desktop) 24.dp else 28.dp)
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Line(board.name, type.secondary.copy(fontWeight = FontWeight.SemiBold), colors.foreground, Modifier.weight(1f, fill = false))
            // A phone has no room for it.
            if (desktop && count > 0) Line(pluralStringResource(Res.plurals.dock_changed, count, count), type.secondary, colors.mutedForeground)
        }
        Nadi2Button(stringResource(Res.string.dock_open), onOpen, Modifier.semantics { contentDescription = opens }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
    }
}

// A phone

/** A chat's board over it on a phone, with the way back to the chat, which has the name [from]. */
@Composable
internal fun PhoneDockedBoard(dock: ChatDock, place: DockPlace, thread: ThreadState, from: String) {
    val model = dock.model
    val state by model.state.collectAsState()
    // It is drawn once more as it slides away after it was closed.
    var last by remember { mutableStateOf(dock.boardId) }
    val boardId = (dock.boardId ?: last ?: return).also { last = it }
    val board = state.board(boardId)
    var picking by remember { mutableStateOf(false) }
    val search = rememberTextFieldState()
    val beside = rememberBesideChat(dock, state, thread, search, busy = picking)
    Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).overKeyboard().navigationBarsPadding().testTag(DOCKED_BOARD_TAG).notesUse(beside)) {
        if (board != null) key(boardId) { PhoneBoard(model, boardId, place.bots, onAsk = null, OverChat(from, dock::close, { picking = true }, beside, search)) }
        else Column(Modifier.fillMaxSize()) {
            TopBar(leading = { BackTo(from, dock::close) })
            PageTitle(stringResource(Res.string.boards_title), onPick = { picking = true })
            NoBoard(model, state, Modifier.weight(1f))
        }
    }
    if (picking) BoardsSheet(dock, state) { picking = false }
}

/** Every board of the chat's Space, as a sheet over the open one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BoardsSheet(dock: ChatDock, state: BoardsState, onDismiss: () -> Unit) = Nadi2BottomSheet(onDismiss) {
    val search = rememberTextFieldState()
    SheetHeader(stringResource(Res.string.boards_title), onDismiss)
    SearchField(search, Modifier.padding(horizontal = Nadi2Spacing.lg).padding(top = 4.dp), placeholder = spaceWords(Res.string.boards_search, Res.string.boards_search_space), onClear = { search.clearText() })
    Column(Modifier.weight(1f, fill = false).testTag(DOCK_PICKER_TAG).verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
        BoardSections(state, search.text.toString()) { title, boards ->
            if (title != null) GroupLabel(title)
            Group(if (title == null) Modifier.padding(top = 16.dp) else Modifier) {
                boards.forEachIndexed { at, board ->
                    val on = board.id == dock.boardId
                    key(board.id) {
                        TileRow(board.symbol, board.name, board.count?.let { pluralStringResource(Res.plurals.boards_items, it, it) }, small = false, first = at == 0, Modifier.semantics { selected = on }, picked = on) {
                            onDismiss()
                            dock.open(board.id)
                        }
                    }
                }
            }
        }
    }
}

/** What a chat shows of the boards its bots changed. */
class ChatBoards internal constructor(private val dock: ChatDock, /** The open board shows beside the chat, and needs no line in it. */ private val shownBeside: Boolean, private val onOpen: (String) -> Unit) {
    /** The lines there are to show: of boards that can still be opened. */
    @Composable
    internal fun rows(): List<ChatRowItem.Changed> {
        val changed = dock.changed.filterNot { shownBeside && it.boardId == dock.boardId }
        LaunchedEffect(dock, changed.isEmpty()) { if (changed.isNotEmpty()) dock.model.know() }
        val state by dock.model.state.collectAsState()
        val there = remember(state.boards) { state.boards.map { it.id }.toSet() }
        return changed.filter { it.boardId in there }.map { ChatRowItem.Changed(it.runId, it.boardId, it.count) }
    }

    @Composable
    internal fun Row(row: ChatRowItem.Changed) {
        val state by dock.model.state.collectAsState()
        state.board(row.boardId)?.let { BoardRow(it, row.count, onOpen = { onOpen(row.boardId) }) }
    }
}
