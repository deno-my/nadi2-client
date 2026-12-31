package com.nadi2.client.ui.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.nadi2.client.data.boards.Board
import com.nadi2.client.data.boards.BoardColumn
import com.nadi2.client.data.boards.BoardItem
import com.nadi2.client.data.boards.ColumnType
import com.nadi2.client.data.boards.ItemLink
import com.nadi2.client.data.boards.choice
import com.nadi2.client.data.boards.choices
import com.nadi2.client.data.boards.dayOf
import com.nadi2.client.data.boards.number
import com.nadi2.client.data.boards.text
import com.nadi2.client.data.boards.timeOf
import com.nadi2.client.data.boards.valueOf
import com.nadi2.client.data.boards.yes
import com.nadi2.client.ui.artifacts.localeFirstDayOfWeek
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Chip
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2Switch
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.board_today
import com.nadi2.client.ui.resources.item_call
import com.nadi2.client.ui.resources.item_call_this
import com.nadi2.client.ui.resources.item_clear_date
import com.nadi2.client.ui.resources.item_date
import com.nadi2.client.ui.resources.item_email
import com.nadi2.client.ui.resources.item_email_this
import com.nadi2.client.ui.resources.item_empty
import com.nadi2.client.ui.resources.item_none
import com.nadi2.client.ui.resources.item_not_number
import com.nadi2.client.ui.resources.item_open
import com.nadi2.client.ui.resources.item_open_this
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.stringResource

/** The fields that are open to type in, so that what adds or saves takes in what they hold first. */
@Stable
internal class OpenFields {
    private val fields = LinkedHashSet<() -> Boolean>()

    fun add(commit: () -> Boolean) = fields.add(commit)

    fun remove(commit: () -> Boolean) = fields.remove(commit)

    /** Takes in all of them; false when one holds what does not fit. */
    fun commit(): Boolean = fields.toList().map { it() }.all { it }
}

internal val LocalOpenFields = staticCompositionLocalOf<OpenFields?> { null }

/**
 * Words that are changed where they stand. They are given to [onSave] when the field is left, on
 * Enter, or when it goes from the screen, and only when the person changed them; false keeps them in
 * the field as not fitting. Until then the field follows [value]. Escape puts back what was there.
 */
@Composable
internal fun EditedText(
    value: String,
    label: String,
    style: TextStyle,
    onSave: (String) -> Boolean,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    type: ColumnType? = ColumnType.TEXT,
    long: Boolean = false,
    enabled: Boolean = true,
    framed: Boolean = true,
    /** Said under the field when the words do not fit. */
    wrong: String? = null,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val field = remember { TextFieldState(value) }
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(value)
    // What the field had before the person changed it: the value, or what was saved of theirs last.
    var began by remember { mutableStateOf(value) }
    // Theirs was saved, and the value does not say so yet.
    var saved by remember { mutableStateOf(false) }
    val save by rememberUpdatedState(onSave)
    fun changed() = field.text.toString().trim() != began.trim()
    fun follow() {
        refused = false
        began = latest
        if (field.text.toString() != latest) field.setTextAndPlaceCursorAtEnd(latest)
    }
    fun commit(): Boolean {
        val typed = field.text.toString().trim()
        if (changed()) {
            refused = !save(typed)
            if (!refused) {
                began = typed
                saved = true
            }
        } else if (!saved) {
            follow()
        }
        return !refused
    }
    val open = LocalOpenFields.current
    if (open != null && enabled) DisposableEffect(open) {
        val taken = { commit() }
        open.add(taken)
        onDispose { open.remove(taken) }
    }
    // What a bot or another device writes shows, but never under the person's own typing.
    LaunchedEffect(value) {
        saved = false
        if (!changed()) follow()
    }
    DisposableEffect(Unit) { onDispose { if (focused) commit() } }
    if (!enabled) {
        Text(value.ifEmpty { placeholder }, modifier, color = if (value.isEmpty()) colors.faintForeground else colors.foreground, style = style)
        return
    }
    val shape = RoundedCornerShape(6.dp)
    val frame = if (!framed) Modifier else if (refused) Modifier.hairline(colors.destructive, shape, 1.5.dp) else if (focused && desktop) Modifier.hairline(colors.ring, shape, 1.5.dp) else Modifier
    Column(if (framed && desktop) modifier.outset(FrameInset) else modifier) {
        PlainTextField(
            field, placeholder, style,
            Modifier.fillMaxWidth().then(frame).then(if (framed && desktop) Modifier.heightIn(min = 28.dp).padding(start = FrameInset, end = 4.dp, top = 5.dp, bottom = 5.dp) else Modifier)
                .onFocusChanged {
                    if (focused && !it.hasFocus) commit()
                    focused = it.hasFocus
                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when {
                        event.key == Key.Escape && focused -> {
                            follow()
                            focus.clearFocus()
                            true
                        }
                        (event.key == Key.Enter || event.key == Key.NumPadEnter) && desktop && !event.isShiftPressed -> {
                            commit()
                            if (!refused) focus.clearFocus()
                            true
                        }
                        else -> false
                    }
                },
            singleLine = !long,
            keyboardOptions = KeyboardOptions(
                keyboardType = when (type) {
                    ColumnType.NUMBER -> KeyboardType.Decimal
                    ColumnType.PHONE -> KeyboardType.Phone
                    ColumnType.EMAIL -> KeyboardType.Email
                    ColumnType.LINK -> KeyboardType.Uri
                    else -> KeyboardType.Text
                },
                imeAction = if (long) ImeAction.Default else ImeAction.Done,
            ),
            inputTransformation = InputTransformation.maxLength(MAX_TEXT),
            label = label,
            onKeyboardAction = if (long) null else KeyboardActionHandler {
                commit()
                if (!refused) focus.clearFocus()
            },
        )
        if (refused && wrong != null) Text(wrong, Modifier.padding(top = 2.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.destructive, style = Nadi2Theme.type.caption)
    }
}

/** The room between a computer's frame around a field and its words. */
private val FrameInset = 8.dp

/** Lets the frame of a field stand out by [by] at its start, so that its words line up with what has none. */
private fun Modifier.outset(by: Dp) = layout { measurable, constraints ->
    val more = by.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = more))
    layout(placeable.width - more, placeable.height) { placeable.placeRelative(-more, 0) }
}

/** The most the server keeps in one column of an item. */
private const val MAX_TEXT = 20_000

/** The columns of an item apart from its name, in their order: each with its value, changed where it stands. */
@Composable
internal fun ItemValue(
    board: Board,
    item: BoardItem,
    column: BoardColumn,
    /** Null while it is not known what the item is linked with, so nothing can be picked. */
    links: List<ItemLink>?,
    words: BoardWords,
    canEdit: Boolean,
    onValue: (JsonElement) -> Unit,
    onPickLinks: () -> Unit,
) {
    val desktop = Nadi2Theme.isDesktop
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val style = if (desktop) type.control else type.body
    val empty = stringResource(Res.string.item_empty)
    val written = if (column.type == ColumnType.NUMBER) item.number(column.id) else item.text(column.id)
    val save = { typed: String ->
        val value = valueOf(column.type, typed)
        if (value != null) onValue(value)
        value != null
    }
    val wrong = if (column.type == ColumnType.NUMBER) stringResource(Res.string.item_not_number) else null

    when (column.type) {
        ColumnType.TEXT -> ValueRow(column, under = remember { written.length > 26 || '\n' in written }) { EditedText(written, column.name, style, save, Modifier.weight(1f), empty, long = true, enabled = canEdit) }
        ColumnType.NUMBER -> ValueRow(column, spread = true) {
            // At the end of a phone's row; on a computer it has the room of the others.
            val room = if (desktop) Modifier.weight(1f) else Modifier.width(150.dp)
            EditedText(written, column.name, if (desktop) style else style.copy(textAlign = TextAlign.End), save, room, empty, column.type, enabled = canEdit, wrong = wrong)
        }
        ColumnType.PHONE, ColumnType.EMAIL, ColumnType.LINK -> ValueRow(column, end = { LinkButton(column.type, written) }) {
            EditedText(written, column.name, style, save, Modifier.weight(1f), empty, column.type, enabled = canEdit)
        }
        ColumnType.YES_NO -> ValueRow(column, spread = true) {
            Nadi2Switch(item.yes(column.id), { onValue(JsonPrimitive(it)) }, Modifier.semantics { contentDescription = column.name }, enabled = canEdit)
        }
        ColumnType.CHOICE -> ValueRow(column, spread = true) { ChoiceValue(board, item, column, canEdit, empty, onValue) }
        ColumnType.CHOICES -> ValueRow(column) {
            if (column.choices.isNullOrEmpty()) EditedText(written, column.name, style, save, Modifier.weight(1f), empty, enabled = canEdit) else ChoicesValue(item, column, canEdit, empty, onValue)
        }
        ColumnType.DATE -> ValueRow(column, spread = true) { DateValue(item.text(column.id), column, words, canEdit, empty, onValue) }
        ColumnType.LINKED -> ValueRow(column) {
            val names = links.orEmpty().filter { it.outgoing && it.columnId == column.id }.joinToString(", ") { it.title }
            val picks = canEdit && links != null && column.linkedBoardId != null
            val open = if (picks) Modifier.clickable(onClickLabel = column.name, role = Role.Button, onClick = onPickLinks) else Modifier
            Row(open.weight(1f).heightIn(min = if (desktop) 28.dp else 34.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(names.ifEmpty { if (links == null) "…" else empty }, Modifier.weight(1f), color = if (names.isEmpty()) colors.faintForeground else colors.foreground, style = style, maxLines = 3)
                if (picks) Nadi2Icon(Nadi2Icons.ChevronDown, 12.dp, colors.mutedForeground)
            }
        }
        // A kind this app does not know is only read.
        null -> ValueRow(column) { Text(written.ifEmpty { empty }, color = if (written.isEmpty()) colors.faintForeground else colors.foreground, style = style) }
    }
}

/** The day the item has on the Space's calendar, where no column of the board tells it. */
@Composable
internal fun CalendarDate(board: Board, item: BoardItem, words: BoardWords) {
    val start = item.startsAt ?: return
    if (board.dateColumn?.let { item.text(it.id).isNotBlank() } == true) return
    val day = if (item.allDay) dayOf(start, words.zone)?.toString() ?: start else start
    ValueRow(BoardColumn("startsAt", stringResource(Res.string.item_date), ColumnType.DATE), spread = true) {
        Line(words.date(day), if (Nadi2Theme.isDesktop) Nadi2Theme.type.control else Nadi2Theme.type.body, Nadi2Theme.colors.foreground)
    }
}

/**
 * A column's name with what is in it: beside each other on a computer, or with [under] over each
 * other, and on a phone over each other, or with [spread] at both ends. [end] is a button after it.
 */
@Composable
private fun ValueRow(column: BoardColumn, spread: Boolean = false, under: Boolean = false, end: @Composable () -> Unit = {}, content: @Composable RowScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    if (Nadi2Theme.isDesktop) {
        val name = @Composable { modifier: Modifier ->
            Row(modifier.height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                Nadi2Icon(column.type.icon, 14.dp, colors.mutedForeground)
                Line(column.name, type.control, colors.mutedForeground, Modifier.padding(start = 8.dp, end = 4.dp))
            }
        }
        if (under) {
            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                name(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().padding(start = 22.dp), content = content)
            }
        } else {
            Row(Modifier.fillMaxWidth().heightIn(min = 38.dp).padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                name(Modifier.width(124.dp))
                Row(Modifier.weight(1f).heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    content()
                    end()
                }
            }
        }
    } else {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Nadi2Spacing.lg, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Nadi2Icon(column.type.icon, 20.dp, colors.mutedForeground)
            if (spread) {
                Line(column.name, type.body, colors.foreground, Modifier.padding(start = 14.dp).weight(1f))
                Row(content = content)
            } else {
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Line(column.name, type.caption, colors.mutedForeground)
                    Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), content = content)
                }
                end()
            }
        }
    }
}

/** Call, Email or Open, for a value that leads somewhere. */
@Composable
private fun LinkButton(type: ColumnType?, value: String) {
    val link = linkOf(type, value) ?: return
    val browser = LocalUriHandler.current
    val open = { runCatching { browser.openUri(link) }; Unit }
    when (type) {
        ColumnType.PHONE -> SmallAction(stringResource(Res.string.item_call), stringResource(Res.string.item_call_this, value), Nadi2Icons.Phone, open)
        ColumnType.EMAIL -> SmallAction(stringResource(Res.string.item_email), stringResource(Res.string.item_email_this, value), Nadi2Icons.Mail, open)
        else -> SmallAction(stringResource(Res.string.item_open), stringResource(Res.string.item_open_this, value), Nadi2Icons.ArrowUpRight, open)
    }
}

/** A value that is picked from a menu under it. */
@Composable
private fun Picked(label: String, value: String, canEdit: Boolean, menu: @Composable (open: Boolean, close: () -> Unit) -> Unit, shown: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            (if (canEdit) Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClickLabel = label, role = Role.DropdownList) { open = true } else Modifier)
                .semantics(mergeDescendants = true) { contentDescription = "$label, $value" }
                .heightIn(min = if (Nadi2Theme.isDesktop) 28.dp else 30.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            shown()
            if (canEdit) Nadi2Icon(Nadi2Icons.ChevronDown, 12.dp, Nadi2Theme.colors.mutedForeground)
        }
        menu(open) { open = false }
    }
}

@Composable
private fun ChoiceValue(board: Board, item: BoardItem, column: BoardColumn, canEdit: Boolean, empty: String, onValue: (JsonElement) -> Unit) {
    val now = item.choice(column)
    val written = item.text(column.id)
    val none = stringResource(Res.string.item_none)
    val isStatus = column == board.statusColumn && board.hasStatusLook
    Picked(column.name, now?.label ?: written.ifEmpty { empty }, canEdit, menu = { open, close ->
        Nadi2Dropdown(open, close, minWidth = 170.dp) {
            for (choice in column.choices.orEmpty()) DropdownChoice(choice.label, checked = choice.id == now?.id, picks = true) {
                close()
                if (choice.id != now?.id) onValue(JsonPrimitive(choice.id))
            }
            if (column.required != true) DropdownChoice(none, checked = written.isEmpty(), startsGroup = true, picks = true) {
                close()
                if (written.isNotEmpty()) onValue(JsonNull)
            }
        }
    }) { if (now == null && written.isEmpty()) Empty(empty) else Chip(now?.label ?: written, color = tintOf(now, column, isStatus).color) }
}

@Composable
private fun Empty(word: String) = Text(word, color = Nadi2Theme.colors.faintForeground, style = if (Nadi2Theme.isDesktop) Nadi2Theme.type.control else Nadi2Theme.type.body)

@Composable
private fun ChoicesValue(item: BoardItem, column: BoardColumn, canEdit: Boolean, empty: String, onValue: (JsonElement) -> Unit) {
    val now = item.choices(column)
    Picked(column.name, now.joinToString(", ") { it.label }.ifEmpty { empty }, canEdit, menu = { open, close ->
        // It stays open, as several are picked.
        Nadi2Dropdown(open, close, minWidth = 170.dp) {
            for (choice in column.choices.orEmpty()) {
                val on = now.any { it.id == choice.id }
                DropdownChoice(choice.label, checked = on) { onValue(JsonArray((if (on) now.filterNot { it.id == choice.id } else now + choice).map { JsonPrimitive(it.id) })) }
            }
        }
    }) {
        if (now.isEmpty()) Empty(empty) else FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { for (choice in now) Chip(choice.label, color = tintOf(choice, column, false).color) }
    }
}

/** [day] at the time [written] had, or alone when it had none. */
internal fun dateToSave(day: LocalDate, written: String, zone: TimeZone): String = timeOf(written, zone)?.let { LocalDateTime(day, it).toInstant(zone).toString() } ?: day.toString()

@Composable
private fun DateValue(written: String, column: BoardColumn, words: BoardWords, canEdit: Boolean, empty: String, onValue: (JsonElement) -> Unit) {
    val shown = if (written.isBlank()) empty else words.date(written)
    val desktop = Nadi2Theme.isDesktop
    Picked(column.name, shown, canEdit, menu = { open, close ->
        val pick = { value: JsonElement ->
            close()
            onValue(value)
        }
        val clear: (() -> Unit)? = if (written.isNotBlank() && column.required != true) ({ pick(JsonNull) }) else null
        if (open && desktop) {
            Nadi2Dropdown(true, close) { DayPicker(dayOf(written, words.zone), words, clear, Modifier.width(252.dp).padding(6.dp)) { pick(JsonPrimitive(dateToSave(it, written, words.zone))) } }
        } else if (open) {
            Nadi2Dialog(close) { DialogSurface { DayPicker(dayOf(written, words.zone), words, clear, Modifier.fillMaxWidth()) { pick(JsonPrimitive(dateToSave(it, written, words.zone))) } } }
        }
    }) { if (written.isBlank()) Empty(empty) else Line(shown, if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.body, Nadi2Theme.colors.foreground) }
}

/** A month to pick a day from. [onClear] takes the date away. */
@Composable
internal fun DayPicker(chosen: LocalDate?, words: BoardWords, onClear: (() -> Unit)?, modifier: Modifier = Modifier, onPick: (LocalDate) -> Unit) {
    var month by remember { mutableStateOf((chosen ?: words.today).firstOfMonth) }
    val weekStart = remember { localeFirstDayOfWeek() }
    Column(modifier) {
        MonthBar(month, words, { month = it.firstOfMonth }, Modifier.padding(start = 6.dp, bottom = 4.dp), narrow = true)
        MonthDays(remember(month, weekStart) { monthWeeks(month, weekStart) }, month, chosen, words, onChoose = onPick)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Nadi2Button(stringResource(Res.string.board_today), { month = words.today.firstOfMonth }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, enabled = month != words.today.firstOfMonth)
            if (onClear != null) Nadi2Button(stringResource(Res.string.item_clear_date), onClear, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        }
    }
}

/** What the item is linked with, both ways. Pressing one opens it. */
@Composable
internal fun LinkedItems(links: List<ItemLink>, boards: List<Board>, onOpen: (ItemLink) -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val shown = links.distinctBy { it.itemId }
    if (Nadi2Theme.isDesktop) {
        val shape = RoundedCornerShape(Nadi2Radius.inset)
        Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            for (link in shown) Row(
                Modifier.fillMaxWidth().clip(shape).hairline(colors.cardOutline, shape).clickable(role = Role.Button) { onOpen(link) }.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Nadi2Icon(boards.firstOrNull { it.id == link.boardId }?.symbol ?: Nadi2Icons.ClipboardList, 16.dp, colors.mutedForeground)
                Column(Modifier.weight(1f)) {
                    Line(link.title, type.control.copy(fontWeight = FontWeight.Medium), colors.foreground)
                    Line(link.boardName, type.caption, colors.mutedForeground)
                }
                Nadi2Icon(Nadi2Icons.ChevronRight, 14.dp, colors.faintForeground)
            }
        }
    } else {
        Group {
            shown.forEachIndexed { at, link ->
                if (at > 0) HorizontalDivider(Modifier.padding(start = 48.dp), Nadi2Layout.hairline, colors.border)
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(link) }.heightIn(min = 48.dp).padding(horizontal = Nadi2Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
                ) {
                    Nadi2Icon(boards.firstOrNull { it.id == link.boardId }?.symbol ?: Nadi2Icons.ClipboardList, 20.dp, colors.mutedForeground)
                    Line(link.title, type.body, colors.foreground, Modifier.weight(1f))
                    Line(link.boardName, type.secondary, colors.mutedForeground)
                    Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
                }
            }
        }
    }
}

/** A phone's filled card that rows stand on. */
@Composable
internal fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Column(modifier.padding(horizontal = Nadi2Spacing.lg).fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.group)).background(Nadi2Theme.colors.card)) { content() }
