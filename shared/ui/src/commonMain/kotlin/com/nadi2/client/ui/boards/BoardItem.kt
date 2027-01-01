package com.nadi2.client.ui.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.said
import com.nadi2.client.data.boards.Board
import com.nadi2.client.data.boards.BoardColumn
import com.nadi2.client.data.boards.BoardItem
import com.nadi2.client.data.boards.BoardItems
import com.nadi2.client.data.boards.BoardsState
import com.nadi2.client.data.boards.ColumnType
import com.nadi2.client.data.boards.ItemChange
import com.nadi2.client.data.boards.ItemLink
import com.nadi2.client.data.boards.choice
import com.nadi2.client.data.boards.matches
import com.nadi2.client.data.boards.text
import com.nadi2.client.ui.PanelTitleTop
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.artifacts.ArtifactBots
import com.nadi2.client.ui.artifacts.parseInstant
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.DialogButtons
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.FocusOnOpen
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SheetHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.searchFillInDialog
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.boards_items_failed
import com.nadi2.client.ui.resources.boards_more
import com.nadi2.client.ui.resources.item_a_bot
import com.nadi2.client.ui.resources.item_add
import com.nadi2.client.ui.resources.item_added_by_on
import com.nadi2.client.ui.resources.item_added_by_today
import com.nadi2.client.ui.resources.item_added_by_you
import com.nadi2.client.ui.resources.item_added_by_you_today
import com.nadi2.client.ui.resources.item_added_on
import com.nadi2.client.ui.resources.item_added_today
import com.nadi2.client.ui.resources.item_close
import com.nadi2.client.ui.resources.item_delete
import com.nadi2.client.ui.resources.item_discard
import com.nadi2.client.ui.resources.item_empty
import com.nadi2.client.ui.resources.item_gone
import com.nadi2.client.ui.resources.item_links
import com.nadi2.client.ui.resources.item_links_done
import com.nadi2.client.ui.resources.item_links_failed
import com.nadi2.client.ui.resources.item_links_none
import com.nadi2.client.ui.resources.item_links_pick
import com.nadi2.client.ui.resources.item_name
import com.nadi2.client.ui.resources.item_new
import com.nadi2.client.ui.resources.item_not_saved_line
import com.nadi2.client.ui.resources.item_not_saved_reason
import com.nadi2.client.ui.resources.item_optional
import com.nadi2.client.ui.resources.item_try_again
import com.nadi2.client.ui.resources.item_untitled
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.stringResource

/** The item open beside its board, in the pane at a computer window's right. */
@Composable
fun BoardItemPane(model: BoardsViewModel, place: ItemPlace, bots: ArtifactBots, personId: String?) {
    val state by model.state.collectAsState()
    val colors = Nadi2Theme.colors
    val words = boardWords()
    val board = state.board(place.boardId)
    val item = state.item(place.boardId, place.itemId)
    val canEdit = board != null && item != null && model.canEdit(item, board, state)
    // Another item starts at its top, with fields of its own.
    key(place) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = Nadi2Spacing.md, top = PanelTitleTop), verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f).offset(y = (-5).dp)) { if (board != null && item != null) ItemName(model, board, item, place, canEdit, words) }
                if (canEdit) ItemMenu(model, place)
                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.item_close), model::closeItem, tint = colors.mutedForeground, iconSize = 17.dp, square = true)
            }
            if (board == null || item == null) {
                Missing(state, place)
                return@Column
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 9.dp)) {
                ItemValues(model, state, board, item, place, words, canEdit) { model.openItem(ItemPlace(it.boardId, it.itemId)) }
            }
            AddedLine(item, bots, personId, words, Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
        }
    }
}

/** What an item has under its name on a computer, and what it is linked with. */
@Composable
private fun ItemValues(model: BoardsViewModel, state: BoardsState, board: Board, item: BoardItem, place: ItemPlace, words: BoardWords, canEdit: Boolean, /** Free at both ends of the line over the links. */ lineInset: Dp = 0.dp, onLink: (ItemLink) -> Unit) {
    val colors = Nadi2Theme.colors
    NotSavedNote(model, state, place, Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp))
    Column(Modifier.padding(horizontal = 20.dp)) {
        for (column in board.columns) if (column != board.nameColumn) key(column.id) { StoredValue(model, state, board, item, place, column, words, canEdit) }
        CalendarDate(board, item, words)
    }
    val links = state.linksOf(item)
    LinksFailed(model, state, item, place)
    if (links.isNullOrEmpty()) return
    HorizontalDivider(Modifier.padding(horizontal = lineInset).padding(top = 10.dp), Nadi2Layout.hairline, colors.paneDivider)
    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Text(stringResource(Res.string.item_links), Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
        LinkedItems(links, state.boards, onLink)
    }
}

/** An item in the panel beside a chat, in the board's place. The panel's bar leads back to the board. */
@Composable
internal fun DockedItem(model: BoardsViewModel, place: ItemPlace, bots: ArtifactBots, personId: String?) {
    val state by model.state.collectAsState()
    val words = boardWords()
    val board = state.board(place.boardId)
    val item = state.item(place.boardId, place.itemId)
    if (board == null || item == null) return Missing(state, place)
    val canEdit = model.canEdit(item, board, state)
    key(place) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = DockedItemWidth + 40.dp).fillMaxWidth().padding(top = 28.dp, bottom = 12.dp)) {
                Box(Modifier.padding(horizontal = 20.dp).padding(bottom = 9.dp)) { ItemName(model, board, item, place, canEdit, words) }
                // Back from a linked item is the one it was opened from.
                ItemValues(model, state, board, item, place, words, canEdit, lineInset = 20.dp) { model.openItem(ItemPlace(it.boardId, it.itemId), over = true) }
                AddedLine(item, bots, personId, words, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            }
        }
    }
}

/** An item's words stay this narrow in a wide panel. */
private val DockedItemWidth = 600.dp

/** What can be done with the item open at [place], where the person may change it. */
@Composable
internal fun ItemMenuFor(model: BoardsViewModel, state: BoardsState, place: ItemPlace) {
    val board = state.board(place.boardId) ?: return
    val item = state.item(place.boardId, place.itemId) ?: return
    if (model.canEdit(item, board, state)) ItemMenu(model, place)
}

/** An item that fills a phone's screen. */
@Composable
internal fun PhoneItemPage(model: BoardsViewModel, place: ItemPlace, bots: ArtifactBots, personId: String?) {
    val state by model.state.collectAsState()
    val colors = Nadi2Theme.colors
    val words = boardWords()
    val board = state.board(place.boardId)
    val item = state.item(place.boardId, place.itemId)
    val canEdit = board != null && item != null && model.canEdit(item, board, state)
    val at = model.openItems.indexOf(place)
    // The item it was opened from, or else the board.
    val from = model.openItems.getOrNull(at - 1)?.let { before -> state.board(before.boardId)?.let { of -> state.item(before.boardId, before.itemId)?.let { words.title(it, of) } } } ?: board?.name
    Column(Modifier.fillMaxSize().background(colors.background)) {
        TopBar(leading = { BackTo(from) { model.back() } }, trailing = { if (canEdit) ItemMenu(model, place) })
        if (board == null || item == null) {
            Missing(state, place)
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Box(Modifier.padding(horizontal = 20.dp).padding(bottom = 14.dp)) { ItemName(model, board, item, place, canEdit, words) }
            NotSavedNote(model, state, place, Modifier.padding(horizontal = Nadi2Spacing.lg).padding(bottom = 12.dp))
            val (long, short) = board.columns.filter { it != board.nameColumn }.partition { it.type == ColumnType.TEXT }
            if (short.isNotEmpty() || item.startsAt != null) Group {
                short.forEachIndexed { index, column ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 50.dp), Nadi2Layout.hairline, colors.border)
                    key(column.id) { StoredValue(model, state, board, item, place, column, words, canEdit) }
                }
                CalendarDate(board, item, words)
            }
            for (column in long) key(column.id) {
                GroupLabel(column.name)
                Group {
                    EditedText(
                        item.text(column.id), column.name, Nadi2Theme.type.body, { model.change(place, model.changeOf(board, item, column, JsonPrimitive(it))); true },
                        Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = 12.dp), stringResource(Res.string.item_empty), long = true, enabled = canEdit,
                    )
                }
            }
            val links = state.linksOf(item)
            LinksFailed(model, state, item, place)
            if (!links.isNullOrEmpty()) {
                GroupLabel(stringResource(Res.string.item_links))
                LinkedItems(links, state.boards) { model.openItem(ItemPlace(it.boardId, it.itemId), over = true) }
            }
            AddedLine(item, bots, personId, words, Modifier.fillMaxWidth().padding(top = 14.dp), Alignment.CenterHorizontally)
        }
    }
}

/** What the item is linked with is not known, and is not said to be nothing. */
@Composable
private fun LinksFailed(model: BoardsViewModel, state: BoardsState, item: BoardItem, place: ItemPlace) {
    if (state.linksOf(item) == null && item.id in state.linksFailed) RetryLine(stringResource(Res.string.item_links_failed)) { model.loadLinks(place) }
}

/** The quiet heading over a phone's card of rows. */
@Composable
internal fun GroupLabel(text: String) =
    Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp).semantics { heading() }, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)

@Composable
private fun Missing(state: BoardsState, place: ItemPlace) {
    val read = state.items[place.boardId]
    if (read?.loaded != true && read?.error == null) Spinner() else Text(stringResource(Res.string.item_gone), Modifier.padding(20.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
}

@Composable
private fun ItemName(model: BoardsViewModel, board: Board, item: BoardItem, place: ItemPlace, canEdit: Boolean, words: BoardWords) {
    val column = board.nameColumn ?: return Text(words.title(item, board), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.title)
    EditedText(
        item.text(column.id), column.name, if (Nadi2Theme.isDesktop) Nadi2Theme.type.title else Nadi2Theme.type.largeTitle,
        { typed -> typed.isNotEmpty().also { if (it) model.change(place, ItemChange(JsonObject(mapOf(column.id to JsonPrimitive(typed))))) } },
        Modifier.fillMaxWidth(), stringResource(Res.string.item_untitled), long = true, enabled = canEdit,
    )
}

/** One value of an item the board has, saved as it is changed. */
@Composable
private fun StoredValue(model: BoardsViewModel, state: BoardsState, board: Board, item: BoardItem, place: ItemPlace, column: BoardColumn, words: BoardWords, canEdit: Boolean) {
    var picking by remember { mutableStateOf(false) }
    val links = state.linksOf(item)
    ItemValue(board, item, column, links, words, canEdit, onValue = { model.change(place, model.changeOf(board, item, column, it)) }, onPickLinks = { picking = true })
    if (picking && links != null) LinkPicker(model, state, column, links.filter { it.outgoing && it.columnId == column.id }, item.id, { picking = false }) { model.change(place, model.linksOf(column, it)) }
}

@Composable
private fun ItemMenu(model: BoardsViewModel, place: ItemPlace) = Box {
    var open by remember { mutableStateOf(false) }
    val desktop = Nadi2Theme.isDesktop
    Nadi2IconButton(Nadi2Icons.Ellipsis, stringResource(Res.string.boards_more), { open = true }, tint = if (desktop) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.foreground, square = desktop)
    Nadi2Dropdown(open, { open = false }) {
        DropdownChoice(stringResource(Res.string.item_delete), Nadi2Icons.Trash2, destructive = true) {
            open = false
            model.question = BoardsQuestion.DeleteItem(place)
        }
    }
}

/** Says that a change could not be saved, with what the server said about it. */
@Composable
private fun NotSavedNote(model: BoardsViewModel, state: BoardsState, place: ItemPlace, modifier: Modifier) {
    val error = state.unsaved(place.itemId)?.error ?: return
    val said = error.said?.takeIf { it.isNotBlank() }
    Column(modifier) {
        BoardNote(if (said == null) stringResource(Res.string.item_not_saved_line) else stringResource(Res.string.item_not_saved_reason, said), warns = true)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Nadi2Button(stringResource(Res.string.item_try_again), { model.retry(place.itemId) }, size = ButtonSize.SMALL, icon = Nadi2Icons.RefreshCw)
            Nadi2Button(stringResource(Res.string.item_discard), { model.discard(place) }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
        }
    }
}

/** Who added the item, and when. */
@Composable
private fun AddedLine(item: BoardItem, bots: ArtifactBots, personId: String?, words: BoardWords, modifier: Modifier, align: Alignment.Horizontal = Alignment.Start) {
    val at = parseInstant(item.createdAt) ?: return
    val date = at.toLocalDateTime(words.zone).date
    val day = words.day(date)
    val today = date == words.today
    val text = when {
        item.createdByBotId != null -> {
            val bot = bots[item.createdByBotId]?.name ?: stringResource(Res.string.item_a_bot)
            if (today) stringResource(Res.string.item_added_by_today, bot) else stringResource(Res.string.item_added_by_on, bot, day)
        }
        personId != null && item.createdByUserId == personId -> if (today) stringResource(Res.string.item_added_by_you_today) else stringResource(Res.string.item_added_by_you, day)
        else -> if (today) stringResource(Res.string.item_added_today) else stringResource(Res.string.item_added_on, day)
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, align)) {
        AddedBy(item, bots, if (Nadi2Theme.isDesktop) 18.dp else 20.dp)
        Text(text, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
    }
}

/** Chooses the items of another board that [column] links to. */
@Composable
private fun LinkPicker(model: BoardsViewModel, state: BoardsState, column: BoardColumn, now: List<ItemLink>, itemId: String?, onDismiss: () -> Unit, onChange: (List<ItemLink>) -> Unit) {
    val target = state.board(column.linkedBoardId)
    val words = boardWords()
    val colors = Nadi2Theme.colors
    val search = rememberTextFieldState()
    val began = remember { now }
    var picked by remember { mutableStateOf(now) }
    LaunchedEffect(column.linkedBoardId) { column.linkedBoardId?.let(model::loadLinkable) }
    val close = {
        onDismiss()
        val (before, after) = began.map { it.itemId }.toSet() to picked.map { it.itemId }.toSet()
        // All of them are saved together, so one that was linked elsewhere meanwhile stays.
        if (after != before) onChange(picked + now.filter { it.itemId !in before && it.itemId !in after })
    }
    Nadi2Dialog(onDismiss) {
        DialogSurface(width = if (Nadi2Theme.isDesktop) 380.dp else null) {
            Text(stringResource(Res.string.item_links_pick, target?.name ?: column.name), Modifier.semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
            // An item the server does not have yet cannot be linked to, and none links to itself.
            val all = target?.let { of -> state.itemsOf(of.id).filter { it.id != itemId && state.unsaved(it.id)?.isNew != true } }.orEmpty()
            val shown = target?.let { of -> all.filter { it.matches(search.text.toString(), of) } }.orEmpty()
            if (all.isEmpty()) {
                val read = target?.let { state.items[it.id] ?: BoardItems() }
                if (read?.loaded == false) {
                    if (read.error == null) Spinner() else RetryLine(stringResource(Res.string.boards_items_failed)) { model.loadLinkable(target.id) }
                } else Text(stringResource(Res.string.item_links_none), Modifier.padding(vertical = 14.dp), color = colors.mutedForeground, style = Nadi2Theme.type.body)
            } else {
                SearchField(search, Modifier.padding(vertical = 10.dp), fill = searchFillInDialog)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                    items(shown, key = { it.id }) { item ->
                        val on = picked.any { it.itemId == item.id }
                        DropdownChoice(words.title(item, target!!), checked = on) {
                            picked = if (on) picked.filterNot { it.itemId == item.id } else picked + ItemLink(column.id, "outgoing", item.id, target.id, target.name, words.title(item, target))
                        }
                    }
                }
            }
            Box(Modifier.padding(top = 14.dp)) { DialogButtons(stringResource(Res.string.item_links_done), close, onDismiss) }
        }
    }
}

/** A new item: its name, then the values that can be given now or later. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewItem(model: BoardsViewModel, board: Board, asked: BoardsQuestion.NewItem, onDismiss: () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val colors = Nadi2Theme.colors
    val fields = remember { OpenFields() }
    val draft = remember { NewItemDraft(model, board, asked) }
    val name = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val ready = name.text.isNotBlank()
    val add = {
        if (name.text.isNotBlank() && fields.commit()) {
            val title = board.nameColumn?.let { ItemChange(JsonObject(mapOf(it.id to JsonPrimitive(name.text.toString().trim())))) } ?: ItemChange()
            model.add(board.id, title.then(draft.change))
            onDismiss()
        }
    }
    val title = stringResource(Res.string.item_new)
    val body: @Composable ColumnScope.() -> Unit = {
        FocusOnOpen(focus)
        val label = board.nameColumn?.name ?: stringResource(Res.string.item_name)
        val shape = RoundedCornerShape(if (desktop) Nadi2Radius.inset else Nadi2Radius.card)
        Text(label, Modifier.padding(start = if (desktop) 0.dp else 4.dp, bottom = 6.dp), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        PlainTextField(
            name, "", if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.body,
            Modifier.fillMaxWidth().clip(shape).background(colors.muted).hairline(colors.link, shape, 1.5.dp).padding(horizontal = if (desktop) 10.dp else 16.dp, vertical = if (desktop) 8.dp else 14.dp).focusRequester(focus),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), inputTransformation = InputTransformation.maxLength(MAX_TITLE), label = label,
            onKeyboardAction = KeyboardActionHandler { add() },
        )
        CompositionLocalProvider(LocalOpenFields provides fields) { OptionalValues(model, board, draft) }
    }
    if (desktop) {
        Nadi2Dialog(onDismiss) {
            DialogSurface(width = 440.dp) {
                Text(title, Modifier.padding(bottom = 12.dp).semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = body)
                Box(Modifier.padding(top = 16.dp)) { DialogButtons(stringResource(Res.string.item_add), add, onDismiss, enabled = ready) }
            }
        }
    } else {
        Nadi2BottomSheet(onDismiss) {
            SheetHeader(title, onDismiss) { Nadi2Button(stringResource(Res.string.item_add), add, Modifier.padding(end = 8.dp), size = ButtonSize.SMALL, pill = true, enabled = ready) }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = Nadi2Spacing.lg).padding(top = 6.dp, bottom = 16.dp), content = body)
        }
    }
}

/** What was given of an item that is not added yet. */
private class NewItemDraft(private val model: BoardsViewModel, val board: Board, asked: BoardsQuestion.NewItem) {
    var change: ItemChange by mutableStateOf(ItemChange())
        private set

    /** The columns whose values show to be changed: the ones that must have one, and those pressed. */
    var open: Set<String> by mutableStateOf(board.columns.filter { it.required == true && it != board.nameColumn }.map { it.id }.toSet())

    val item: BoardItem get() = change.on(BoardItem("draft", board.id))

    init {
        asked.statusId?.let { status -> board.statusColumn?.let { set(it, JsonPrimitive(status)) } }
        asked.day?.let { day -> board.dateColumn?.let { set(it, JsonPrimitive(day.toString())) } }
    }

    fun set(column: BoardColumn, value: JsonElement) {
        change = change.then(model.changeOf(board, item, column, value))
    }

    fun link(column: BoardColumn, items: List<ItemLink>) {
        change = change.then(model.linksOf(column, items))
    }
}

@Composable
private fun OptionalValues(model: BoardsViewModel, board: Board, draft: NewItemDraft) {
    val others = board.columns.filter { it != board.nameColumn && it.type != null }
    if (others.isEmpty()) return
    val desktop = Nadi2Theme.isDesktop
    val state by model.state.collectAsState()
    val words = boardWords()
    val item = draft.item
    val shown = others.filter { it.id in draft.open }
    if (shown.isNotEmpty()) Column(Modifier.padding(top = 10.dp).then(if (desktop) Modifier else Modifier.clip(RoundedCornerShape(Nadi2Radius.group)).background(Nadi2Theme.colors.muted))) {
        for (column in shown) key(column.id) {
            var picking by remember { mutableStateOf(false) }
            val links = item.links.orEmpty()
            ItemValue(board, item, column, links, words, canEdit = true, onValue = { draft.set(column, it) }, onPickLinks = { picking = true })
            if (picking && links != null) LinkPicker(model, state, column, links.filter { it.columnId == column.id }, null, { picking = false }) { draft.link(column, it) }
        }
    }
    val more = others.filter { it.id !in draft.open }
    if (more.isEmpty()) return
    Text(stringResource(Res.string.item_optional), Modifier.padding(start = if (desktop) 0.dp else 4.dp, top = 16.dp, bottom = 8.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(if (desktop) 6.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(if (desktop) 6.dp else 8.dp)) {
        for (column in more) Row(
            Modifier.clip(CircleShape).background(Nadi2Theme.colors.secondary).clickable(role = Role.Button) { draft.open += column.id }.height(if (desktop) 28.dp else 36.dp).padding(horizontal = if (desktop) 10.dp else 13.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // One that has a value already, such as the status of the Kanban column it is added to, says it.
            val value = words.value(item, column)
            val choice = item.choice(column)
            if (choice != null) Dot(tintOf(choice, column, column == board.statusColumn && board.hasStatusLook)) else Nadi2Icon(column.type.icon, if (desktop) 13.dp else 15.dp, Nadi2Theme.colors.mutedForeground)
            Text(value.ifEmpty { column.name }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.controlSmall, maxLines = 1)
        }
    }
}
