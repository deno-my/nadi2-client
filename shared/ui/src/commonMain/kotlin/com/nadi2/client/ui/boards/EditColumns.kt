package com.nadi2.client.ui.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nadi2.client.data.boards.Board
import com.nadi2.client.data.boards.BoardChoice
import com.nadi2.client.data.boards.BoardColumn
import com.nadi2.client.data.boards.ColumnProblem
import com.nadi2.client.data.boards.ColumnType
import com.nadi2.client.data.boards.ColumnsDraft
import com.nadi2.client.data.boards.ColumnsSaved
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.components.SheetHeader
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.columns_add
import com.nadi2.client.ui.resources.columns_add_choice
import com.nadi2.client.ui.resources.columns_changed
import com.nadi2.client.ui.resources.columns_choice_after
import com.nadi2.client.ui.resources.columns_choice_before
import com.nadi2.client.ui.resources.columns_choice_delete
import com.nadi2.client.ui.resources.columns_choice_menu
import com.nadi2.client.ui.resources.columns_choice_name
import com.nadi2.client.ui.resources.columns_delete
import com.nadi2.client.ui.resources.columns_delete_text
import com.nadi2.client.ui.resources.columns_delete_this
import com.nadi2.client.ui.resources.columns_delete_title
import com.nadi2.client.ui.resources.columns_down
import com.nadi2.client.ui.resources.columns_edit
import com.nadi2.client.ui.resources.columns_failed
import com.nadi2.client.ui.resources.columns_line
import com.nadi2.client.ui.resources.columns_link_to
import com.nadi2.client.ui.resources.columns_load_new
import com.nadi2.client.ui.resources.columns_name
import com.nadi2.client.ui.resources.columns_need_board
import com.nadi2.client.ui.resources.columns_need_choice_name
import com.nadi2.client.ui.resources.columns_need_choices
import com.nadi2.client.ui.resources.columns_need_name
import com.nadi2.client.ui.resources.columns_new
import com.nadi2.client.ui.resources.columns_reorder
import com.nadi2.client.ui.resources.columns_save
import com.nadi2.client.ui.resources.columns_type
import com.nadi2.client.ui.resources.columns_up
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The columns of a board while they are changed: nothing is saved before Save. */
@Stable
private class ColumnsEditing(board: Board) {
    var draft: ColumnsDraft by mutableStateOf(ColumnsDraft.of(board))
    var saving: Boolean by mutableStateOf(false)
    var failed: Boolean by mutableStateOf(false)

    /** Save was pressed with something missing, which shows from then on. */
    var tried: Boolean by mutableStateOf(false)

    /** The board as it is now, where its columns were changed elsewhere meanwhile. */
    var changedTo: Board? by mutableStateOf(null)

    /** The column just added, whose name is typed next. */
    var added: String? by mutableStateOf(null)

    /** The column that is asked about before it goes. */
    var removing: BoardColumn? by mutableStateOf(null)

    /** The column being dragged, how far from its place, and where in the list each stands. */
    var dragged: String? by mutableStateOf(null)
    var pulled: Float by mutableFloatStateOf(0f)
    val tops = HashMap<String, Pair<Float, Int>>()

    fun remove(column: BoardColumn) {
        if (draft.before.any { it.id == column.id }) removing = column else draft = draft.remove(column.id)
    }

    fun step(id: String, by: Int): Boolean {
        val at = draft.columns.indexOfFirst { it.id == id }
        val moved = draft.move(id, at + by)
        return (moved != draft).also { draft = moved }
    }

    /**
     * Swaps the dragged column with its neighbour once its edge is past the middle of that one. Its own height does not count:
     * a column with choices is tall and is held at its top.
     */
    fun settle() {
        val id = dragged ?: return
        val (top, height) = tops[id] ?: return
        val at = draft.columns.indexOfFirst { it.id == id }
        val before = draft.columns.getOrNull(at - 1)
        val after = draft.columns.getOrNull(at + 1)
        val passed = when {
            before != null && tops[before.id]?.let { top + pulled < it.first + it.second / 2f } == true && step(id, -1) -> before
            after != null && tops[after.id]?.let { top + pulled + height > it.first + it.second / 2f } == true && step(id, 1) -> after
            else -> return
        }
        // Both stand elsewhere now; nothing is measured against their old places before they are laid out again.
        tops -= listOf(id, passed.id)
    }

    fun save(model: BoardsViewModel, boardId: String, onDone: () -> Unit) {
        if (saving) return
        tried = true
        if (!draft.ready) return
        saving = true
        failed = false
        model.saveColumns(boardId, draft) { saved ->
            saving = false
            when (saved) {
                ColumnsSaved.Done -> onDone()
                is ColumnsSaved.ChangedElsewhere -> changedTo = saved.board
                is ColumnsSaved.Failed -> failed = true
            }
        }
    }
}

/** Adds, renames, moves and deletes the columns of a board: a dialog on a computer, and a sheet on a phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditColumns(model: BoardsViewModel, board: Board, onDismiss: () -> Unit) {
    val state by model.state.collectAsState()
    var round by remember { mutableStateOf(0) }
    // The board as it was when this opened; what comes from elsewhere is only taken when the person asks.
    var began by remember { mutableStateOf(board) }
    val editing = remember(round) { ColumnsEditing(began) }
    val boards = state.boards
    val colors = Nadi2Theme.colors
    val title = stringResource(Res.string.columns_edit)
    val line = stringResource(Res.string.columns_line, board.name)
    val canSave = editing.draft.changed && !editing.saving && editing.changedTo == null
    val save = { editing.save(model, board.id, onDismiss) }
    val messages = @Composable {
        val problem = if (editing.tried) editing.draft.columns.firstNotNullOfOrNull { editing.draft.problem(it.id) } else null
        val text = when {
            editing.changedTo != null -> stringResource(Res.string.columns_changed)
            editing.failed -> stringResource(Res.string.columns_failed)
            problem != null -> stringResource(problem.text)
            else -> null
        }
        if (text != null) Text(text, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.destructive, style = Nadi2Theme.type.caption)
        editing.changedTo?.let { now ->
            Nadi2Button(stringResource(Res.string.columns_load_new), {
                began = now
                round++
            }, Modifier.padding(top = 8.dp), variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.RefreshCw)
        }
    }
    val add = @Composable {
        Nadi2Button(stringResource(Res.string.columns_add), {
            editing.draft = editing.draft.add("")
            editing.added = editing.draft.columns.last().id
        }, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Plus, enabled = editing.draft.canAdd)
    }
    if (Nadi2Theme.isDesktop) {
        Nadi2Dialog(onDismiss) {
            DialogSurface(width = 560.dp) {
                Text(title, Modifier.semantics { heading() }, color = colors.foreground, style = dialogTitleStyle)
                Text(line, Modifier.padding(top = 2.dp, bottom = 12.dp), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
                key(round) { ColumnRows(editing, boards, Modifier.weight(1f, fill = false)) }
                messages()
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    add()
                    Spacer(Modifier.weight(1f))
                    Nadi2Button(stringResource(Res.string.common_cancel), onDismiss, variant = ButtonVariant.SECONDARY)
                    Nadi2Button(stringResource(Res.string.columns_save), save, enabled = canSave, busy = editing.saving)
                }
            }
        }
    } else {
        Nadi2BottomSheet(onDismiss) {
            SheetHeader(title, onDismiss) { Nadi2Button(stringResource(Res.string.columns_save), save, Modifier.padding(end = 8.dp), size = ButtonSize.SMALL, pill = true, enabled = canSave, busy = editing.saving) }
            Column(Modifier.fillMaxHeight(0.94f).padding(horizontal = Nadi2Spacing.md)) {
                Text(line, Modifier.padding(horizontal = 4.dp).padding(top = 2.dp, bottom = 12.dp), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
                key(round) { ColumnRows(editing, boards, Modifier.weight(1f, fill = false)) }
                messages()
                Box(Modifier.padding(top = 12.dp, bottom = 16.dp)) { add() }
            }
        }
    }
    editing.removing?.let { column ->
        ConfirmDialog(
            stringResource(Res.string.columns_delete_title, column.name), stringResource(Res.string.columns_delete_text), stringResource(Res.string.columns_delete),
            onConfirm = {
                editing.draft = editing.draft.remove(column.id)
                editing.removing = null
            },
            onDismiss = { editing.removing = null }, destructive = true,
        )
    }
}

private val ColumnProblem.text
    get() = when (this) {
        ColumnProblem.NO_NAME -> Res.string.columns_need_name
        ColumnProblem.NO_CHOICES -> Res.string.columns_need_choices
        ColumnProblem.NO_CHOICE_NAME -> Res.string.columns_need_choice_name
        ColumnProblem.NO_LINKED_BOARD -> Res.string.columns_need_board
    }

@Composable
private fun ColumnRows(editing: ColumnsEditing, boards: List<Board>, modifier: Modifier) {
    val scroll = rememberScrollState()
    LaunchedEffect(editing.added) { if (editing.added != null) scroll.animateScrollTo(scroll.maxValue) }
    Column(modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (column in editing.draft.columns) key(column.id) {
            val lifted = editing.dragged == column.id
            Column(
                Modifier.zIndex(if (lifted) 1f else 0f).onGloballyPositioned { editing.tops[column.id] = it.positionInParent().y to it.size.height }
                    .graphicsLayer { translationY = if (lifted) editing.pulled else 0f }
                    .then(if (lifted) Modifier.background(Nadi2Theme.colors.dialog) else Modifier),
            ) {
                ColumnRow(editing, column)
                if (column.type?.hasChoices == true) Choices(editing, column)
                if (column.type == ColumnType.LINKED) LinkedBoard(editing, column, boards)
            }
        }
    }
}

private val GripRoom = 26.dp

@Composable
private fun ColumnRow(editing: ColumnsEditing, column: BoardColumn) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val fixed = editing.draft.isName(column.id)
    val height = if (desktop) 30.dp else 40.dp
    val name = column.name.ifBlank { stringResource(Res.string.columns_new) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(GripRoom).height(height), contentAlignment = Alignment.CenterStart) { if (!fixed) Grip(editing, column, name) }
        ColumnName(editing, column, Modifier.weight(1f).height(height))
        Spacer(Modifier.width(Nadi2Spacing.sm))
        TypeChoice(column, fixed, name, Modifier.width(if (desktop) 158.dp else 132.dp).height(height)) { editing.draft = editing.draft.retype(column.id, it) }
        if (desktop) Spacer(Modifier.width(Nadi2Spacing.sm))
        val size = if (desktop) Nadi2Theme.dimens.iconButton else 40.dp
        // Room beside the name, so the types stand under each other.
        if (fixed) Spacer(Modifier.width(size))
        else Nadi2IconButton(
            Nadi2Icons.Trash2, stringResource(Res.string.columns_delete_this, name), { editing.remove(column) },
            tint = colors.mutedForeground, iconSize = if (desktop) 15.dp else 18.dp, square = desktop, size = size,
        )
    }
}

/** What a column is dragged by. The arrow keys move it too, and screen readers have the moves as actions. */
@Composable
private fun Grip(editing: ColumnsEditing, column: BoardColumn, name: String) {
    val label = stringResource(Res.string.columns_reorder, name)
    val up = stringResource(Res.string.columns_up)
    val down = stringResource(Res.string.columns_down)
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier.size(20.dp, 28.dp).then(if (focused) Modifier.hairline(Nadi2Theme.colors.ring, shape, 1.5.dp) else Modifier).onGloballyPositioned { at[0] = it }
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (it.key) {
                    Key.DirectionUp -> editing.step(column.id, -1)
                    Key.DirectionDown -> editing.step(column.id, 1)
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .focusable()
            .semantics {
                contentDescription = label
                customActions = listOf(CustomAccessibilityAction(up) { editing.step(column.id, -1) }, CustomAccessibilityAction(down) { editing.step(column.id, 1) })
            }
            .pointerInput(column.id) {
                // How far the pointer is from where it took hold, on the list; the row's own place changes under it.
                var start = 0f
                var top = 0f
                var far = 0f
                detectDragGestures(
                    onDragStart = {
                        start = editing.tops[column.id]?.first ?: 0f
                        top = start
                        far = 0f
                        editing.pulled = 0f
                        editing.dragged = column.id
                    },
                    onDragEnd = { editing.dragged = null },
                    onDragCancel = { editing.dragged = null },
                ) { change, by ->
                    change.consume()
                    far += by.y
                    top = editing.tops[column.id]?.first ?: top
                    editing.pulled = start + far - top
                    editing.settle()
                }
            },
        contentAlignment = Alignment.Center,
    ) { Nadi2Icon(Nadi2Icons.Grip, 16.dp, Nadi2Theme.colors.faintForeground) }
}

@Composable
private fun ColumnName(editing: ColumnsEditing, column: BoardColumn, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val field = remember { TextFieldState(column.name) }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val label = stringResource(Res.string.columns_name)
    LaunchedEffect(Unit) { snapshotFlow { field.text.toString() }.collect { editing.draft = editing.draft.rename(column.id, it) } }
    LaunchedEffect(Unit) { if (editing.added == column.id) focus.requestFocus() }
    val wrong = editing.tried && column.name.isBlank()
    val shape = RoundedCornerShape(if (desktop) 6.dp else 10.dp)
    Box(modifier.hairline(if (wrong) colors.destructive else if (focused) colors.ring else colors.input, shape, if (focused || wrong) 1.5.dp else 1.dp).padding(horizontal = if (desktop) 9.dp else 12.dp), contentAlignment = Alignment.CenterStart) {
        PlainTextField(
            field, label, if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.secondary, Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused },
            inputTransformation = InputTransformation.maxLength(ColumnsDraft.MAX_NAME), label = label,
        )
    }
}

/** What a column can hold, with its icon, and a menu of all. */
@Composable
private fun TypeChoice(column: BoardColumn, fixed: Boolean, name: String, modifier: Modifier, onChoose: (ColumnType) -> Unit) {
    val title = stringResource(column.type.title)
    var open by remember { mutableStateOf(false) }
    Box {
        SelectBox(title, "${stringResource(Res.string.columns_type, name)}, $title", modifier, column, chevron = !fixed) { open = true }
        Nadi2Dropdown(open, { open = false }) {
            for (type in ColumnType.entries) DropdownChoice(stringResource(type.title), type.icon, checked = type == column.type, picks = true) {
                open = false
                if (type != column.type) onChoose(type)
            }
        }
    }
}

@Composable
private fun SelectBox(text: String, label: String, modifier: Modifier, column: BoardColumn?, chevron: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(
        modifier.clip(RoundedCornerShape(if (desktop) 6.dp else 10.dp)).background(colors.secondary).clickable(enabled = chevron, role = Role.DropdownList, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label }.padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (column != null) Nadi2Icon(column.type.icon, 14.dp, colors.mutedForeground)
        Line(text, if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.controlSmall, colors.foreground, Modifier.weight(1f))
        if (chevron) Nadi2Icon(Nadi2Icons.ChevronDown, 12.dp, colors.mutedForeground)
    }
}

/** The board whose items a column links to. */
@Composable
private fun LinkedBoard(editing: ColumnsEditing, column: BoardColumn, boards: List<Board>) {
    var open by remember { mutableStateOf(false) }
    val ask = stringResource(Res.string.columns_link_to)
    val name = boards.firstOrNull { it.id == column.linkedBoardId }?.name ?: ask
    Box(Modifier.padding(start = GripRoom, top = 6.dp, bottom = 4.dp)) {
        SelectBox(name, "$ask, $name", Modifier.width(220.dp).height(if (Nadi2Theme.isDesktop) 28.dp else 38.dp), null, chevron = true) { open = true }
        Nadi2Dropdown(open, { open = false }) {
            for (board in boards) DropdownChoice(board.name, board.symbol, checked = board.id == column.linkedBoardId, picks = true) {
                open = false
                editing.draft = editing.draft.linkTo(column.id, board.id)
            }
        }
    }
}

/** The choices of a column, each named where it stands, with a menu to move or remove it. */
@Composable
private fun Choices(editing: ColumnsEditing, column: BoardColumn) {
    var added by remember { mutableStateOf<String?>(null) }
    val isStatus = column.type == ColumnType.CHOICE && editing.draft.columns.firstOrNull { it.type == ColumnType.CHOICE } == column
    FlowRow(
        Modifier.padding(start = GripRoom, top = 6.dp, bottom = 4.dp), itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (choice in column.choices.orEmpty()) key(choice.id) { ChoicePill(editing, column, choice, isStatus, focused = added == choice.id) }
        if (column.choices.orEmpty().size < ColumnsDraft.MAX_CHOICES) Nadi2Button(stringResource(Res.string.columns_add_choice), {
            editing.draft = editing.draft.addChoice(column.id, "")
            added = editing.draft.columns.firstOrNull { it.id == column.id }?.choices?.lastOrNull()?.id
        }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, icon = Nadi2Icons.Plus, ink = Nadi2Theme.colors.mutedForeground)
    }
}

@Composable
private fun ChoicePill(editing: ColumnsEditing, column: BoardColumn, choice: BoardChoice, isStatus: Boolean, focused: Boolean) {
    val desktop = Nadi2Theme.isDesktop
    val tint = tintOf(choice, column, isStatus).color
    val field = remember { TextFieldState(choice.label) }
    val focus = remember { FocusRequester() }
    var open by remember { mutableStateOf(false) }
    val label = stringResource(Res.string.columns_choice_name)
    val name = choice.label.ifBlank { label }
    LaunchedEffect(Unit) { snapshotFlow { field.text.toString() }.collect { editing.draft = editing.draft.renameChoice(column.id, choice.id, it) } }
    LaunchedEffect(Unit) { if (focused) focus.requestFocus() }
    val wrong = editing.tried && choice.label.isBlank()
    Row(
        Modifier.clip(CircleShape).background(tint.copy(alpha = 0.14f)).then(if (wrong) Modifier.hairline(Nadi2Theme.colors.destructive, CircleShape, 1.5.dp) else Modifier).height(if (desktop) 24.dp else 34.dp).padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlainTextField(
            field, label, if (desktop) Nadi2Theme.type.caption else Nadi2Theme.type.secondary, Modifier.width(IntrinsicSize.Min).widthIn(min = 24.dp, max = 180.dp).focusRequester(focus),
            inputTransformation = InputTransformation.maxLength(ColumnsDraft.MAX_NAME), label = label,
        )
        Box {
            val menu = stringResource(Res.string.columns_choice_menu, name)
            Box(
                Modifier.size(if (desktop) 24.dp else 34.dp).clip(CircleShape).clickable(role = Role.DropdownList) { open = true }.semantics { contentDescription = menu },
                contentAlignment = Alignment.Center,
            ) { Nadi2Icon(Nadi2Icons.ChevronDown, 12.dp, tint) }
            Nadi2Dropdown(open, { open = false }) {
                val at = column.choices.orEmpty().indexOfFirst { it.id == choice.id }
                if (at > 0) DropdownChoice(stringResource(Res.string.columns_choice_before)) {
                    open = false
                    editing.draft = editing.draft.moveChoice(column.id, choice.id, at - 1)
                }
                if (at < column.choices.orEmpty().size - 1) DropdownChoice(stringResource(Res.string.columns_choice_after)) {
                    open = false
                    editing.draft = editing.draft.moveChoice(column.id, choice.id, at + 1)
                }
                DropdownChoice(stringResource(Res.string.columns_choice_delete, name), Nadi2Icons.Trash2, destructive = true, startsGroup = column.choices.orEmpty().size > 1) {
                    open = false
                    editing.draft = editing.draft.removeChoice(column.id, choice.id)
                }
            }
        }
    }
}
