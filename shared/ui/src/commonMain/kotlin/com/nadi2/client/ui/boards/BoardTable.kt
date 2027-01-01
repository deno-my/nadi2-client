package com.nadi2.client.ui.boards

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.boards.BoardColumn
import com.nadi2.client.data.boards.BoardItem
import com.nadi2.client.data.boards.ColumnType
import com.nadi2.client.data.boards.choice
import com.nadi2.client.data.boards.choices
import com.nadi2.client.data.boards.days
import com.nadi2.client.data.boards.decimals
import com.nadi2.client.data.boards.yes
import com.nadi2.client.ui.components.Chip
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.board_type_to_add
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The room a column asks for. In a wide window all of them grow by the same share. */
private fun widthOf(column: BoardColumn): Dp = when (column.type) {
    ColumnType.NUMBER, ColumnType.YES_NO -> 110.dp
    ColumnType.CHOICE, ColumnType.DATE -> 140.dp
    ColumnType.PHONE -> 145.dp
    ColumnType.CHOICES, ColumnType.LINK -> 170.dp
    ColumnType.EMAIL -> 190.dp
    else -> 160.dp
}

/** The columns a table shows after the name. What an item is linked with is only told when it is open. */
internal fun ShownBoard.tableColumns(): List<BoardColumn> = board.columns.filter { it != board.nameColumn && it.type != ColumnType.LINKED }

/**
 * A board as a table. The names stay in place, and the columns after them scroll sideways where
 * they do not all fit. On a computer the last row adds an item.
 */
@Composable
internal fun BoardTable(shown: ShownBoard, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxSize()) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val columns = remember(shown.board) { shown.tableColumns() }
    val decimals = remember(shown.board, shown.items) { columns.filter { it.type == ColumnType.NUMBER }.associate { it.id to it.decimals(shown.items) } }
    val side = if (desktop) shown.inset else 0.dp
    val nameWidth = if (!desktop) 158.dp else if (shown.beside == null) 250.dp else 180.dp
    val asked = nameWidth + columns.fold(0.dp) { sum, column -> sum + widthOf(column) }
    val room = maxWidth - side * 2
    val grow = if (asked < room) room / asked else 1f
    val scroll = rememberScrollState()
    val list = rememberLazyListState()
    ShowsChanged(shown.beside) { itemId, still -> shown.items.indexOfFirst { it.id == itemId }.takeIf { it >= 0 }?.let { list.showWhole(it, still) } }
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.card else 0.dp)
    Column(
        Modifier.padding(horizontal = side, vertical = if (desktop) 20.dp else 0.dp).fillMaxWidth()
            .then(if (desktop) Modifier.clip(shape).hairline(colors.cardOutline, shape) else Modifier),
    ) {
        TableRow(scroll, nameWidth * grow, if (desktop) 38.dp else 36.dp, colors.muted, name = { shown.board.nameColumn?.let { Head(it) } }) {
            for (column in columns) Box(Modifier.width(widthOf(column) * grow).padding(horizontal = 8.dp), contentAlignment = if (column.type == ColumnType.NUMBER) Alignment.CenterEnd else Alignment.CenterStart) { Head(column) }
        }
        LazyColumn(Modifier.weight(1f, fill = false), list, contentPadding = PaddingValues(bottom = if (desktop) 0.dp else 12.dp)) {
            items(shown.items, key = { it.id }) { item ->
                HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.cardOutline)
                ItemRow(shown, item, columns, decimals, scroll, nameWidth * grow, grow)
            }
            if (desktop && shown.canEdit) item("add") {
                HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.cardOutline)
                AddRow(shown.onAdd)
            }
        }
    }
}

/** One row: the name, which stays, and the other cells, which every row scrolls together. */
@Composable
private fun TableRow(scroll: ScrollState, nameWidth: Dp, height: Dp, fill: Color, modifier: Modifier = Modifier, name: @Composable () -> Unit, cells: @Composable () -> Unit) =
    Row(modifier.fillMaxWidth().background(fill).height(height), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(nameWidth).fillMaxHeight().padding(start = Nadi2Spacing.lg, end = 8.dp), contentAlignment = Alignment.CenterStart) { name() }
        if (scroll.value > 0) Box(Modifier.width(Nadi2Layout.hairline).fillMaxHeight().background(Nadi2Theme.colors.border))
        Row(Modifier.weight(1f).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) { cells() }
    }

@Composable
private fun Head(column: BoardColumn) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Nadi2Icon(column.type.icon, 13.dp, Nadi2Theme.colors.mutedForeground)
    Line(column.name, Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium), Nadi2Theme.colors.mutedForeground)
}

@Composable
private fun ItemRow(shown: ShownBoard, item: BoardItem, columns: List<BoardColumn>, decimals: Map<String, Int>, scroll: ScrollState, nameWidth: Dp, grow: Float) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val title = shown.words.title(item, shown.board)
    val fill = if (item.id == shown.openItem) colors.sidebarAccent else if (hovered && desktop) colors.sidebarHover else Color.Transparent
    // Told as one: the name, and then each column with what is in it.
    val told = title + columns.mapNotNull { column -> shown.words.value(item, column).takeIf { it.isNotEmpty() }?.let { "${column.name}: $it" } }.joinToString("") { ", $it" }
    TableRow(
        scroll, nameWidth, if (desktop) 46.dp else 50.dp, fill,
        Modifier.hoverable(hover).opensItem(shown, item) { ItemCard(item, shown.board, shown.words, shown.bots) }.semantics(mergeDescendants = true) { contentDescription = told },
        name = {
            Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                if (item.id in shown.notSaved) Nadi2Icon(Nadi2Icons.CircleAlert, 14.dp, colors.destructive)
                Line(title, (if (desktop) type.body else type.secondary).copy(fontWeight = FontWeight.Medium), colors.foreground, Modifier.weight(1f, fill = false))
                AddedBy(item, shown.bots, 18.dp, working = item.id in shown.beside?.adding.orEmpty())
            }
        },
    ) {
        for (column in columns) Box(
            Modifier.width(widthOf(column) * grow).padding(horizontal = 8.dp).clearAndSetSemantics {},
            contentAlignment = if (column.type == ColumnType.NUMBER) Alignment.CenterEnd else Alignment.CenterStart,
        ) { Cell(shown, item, column, decimals[column.id] ?: 0) }
    }
}

@Composable
private fun Cell(shown: ShownBoard, item: BoardItem, column: BoardColumn, decimals: Int) {
    val colors = Nadi2Theme.colors
    val style = if (Nadi2Theme.isDesktop) Nadi2Theme.type.control else Nadi2Theme.type.secondary
    val value = shown.words.value(item, column, decimals)
    if (value.isEmpty()) return
    val isStatus = column == shown.board.statusColumn && shown.board.hasStatusLook
    when (column.type) {
        ColumnType.CHOICE -> Chip(value, color = tintOf(item.choice(column), column, isStatus).color)
        ColumnType.CHOICES -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (choice in item.choices(column).take(3)) Chip(choice.label, color = tintOf(choice, column, false).color) }
        ColumnType.NUMBER -> Line(value, style.copy(fontFeatureSettings = "tnum"), colors.foreground, align = TextAlign.End)
        ColumnType.YES_NO -> Line(value, style, if (item.yes(column.id)) colors.foreground else colors.mutedForeground)
        ColumnType.DATE -> Line(value, style, if (column == shown.board.dateColumn && item.days(shown.board, shown.words.zone) != null && shown.words.isLate(item, shown.board)) colors.destructive else colors.foreground)
        else -> Line(value.replace('\n', ' '), style, colors.foreground)
    }
}

/** The row under the items, where a name and Enter add one. It stays ready for the next. */
@Composable
private fun AddRow(onAdd: (String) -> Unit) {
    val colors = Nadi2Theme.colors
    val name = rememberTextFieldState()
    val words = stringResource(Res.string.board_type_to_add)
    Row(Modifier.fillMaxWidth().height(46.dp).padding(horizontal = Nadi2Spacing.lg), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Nadi2Icon(Nadi2Icons.Plus, 14.dp, colors.mutedForeground)
        PlainTextField(
            name, words, Nadi2Theme.type.control, Modifier.weight(1f), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), placeholderColor = colors.mutedForeground, inputTransformation = InputTransformation.maxLength(MAX_TITLE),
            onKeyboardAction = {
                val typed = name.text.toString().trim()
                if (typed.isNotEmpty()) {
                    onAdd(typed)
                    name.clearText()
                }
            },
        )
    }
}

/** A name longer than this is a note. */
internal const val MAX_TITLE = 500
