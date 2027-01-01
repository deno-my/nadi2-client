package com.nadi2.client.ui.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.boards.BoardItem
import com.nadi2.client.data.boards.byDay
import com.nadi2.client.data.boards.choice
import com.nadi2.client.data.boards.withoutDate
import com.nadi2.client.ui.artifacts.localeFirstDayOfWeek
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Chip
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.board_card_place
import com.nadi2.client.ui.resources.board_day_empty
import com.nadi2.client.ui.resources.board_month_before
import com.nadi2.client.ui.resources.board_month_next
import com.nadi2.client.ui.resources.board_more_that_day
import com.nadi2.client.ui.resources.board_today
import com.nadi2.client.ui.resources.board_undated
import com.nadi2.client.ui.resources.board_undated_count
import com.nadi2.client.ui.resources.board_undated_items
import com.nadi2.client.ui.resources.boards_items
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

internal val LocalDate.firstOfMonth: LocalDate get() = LocalDate(year, month, 1)

/** The whole weeks that show the month [first] begins, from [weekStart]. */
internal fun monthWeeks(first: LocalDate, weekStart: DayOfWeek): List<List<LocalDate>> {
    val start = first.minus((first.dayOfWeek.isoDayNumber - weekStart.isoDayNumber).mod(7), DateTimeUnit.DAY)
    val next = first.plus(1, DateTimeUnit.MONTH)
    return generateSequence(start) { it.plus(7, DateTimeUnit.DAY) }.takeWhile { it < next }.map { week -> List(7) { week.plus(it, DateTimeUnit.DAY) } }.toList()
}

/** The name of the shown month with what leads to another. */
@Composable
internal fun MonthBar(month: LocalDate, words: BoardWords, onMonth: (LocalDate) -> Unit, modifier: Modifier = Modifier, narrow: Boolean = false, end: @Composable RowScope.() -> Unit = {}) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val before = stringResource(Res.string.board_month_before)
    val next = stringResource(Res.string.board_month_next)
    val today = stringResource(Res.string.board_today)
    val back = { onMonth(month.minus(1, DateTimeUnit.MONTH)) }
    val on = { onMonth(month.plus(1, DateTimeUnit.MONTH)) }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (desktop) Nadi2Spacing.xs else 0.dp)) {
        Text(words.month(month), (if (desktop && !narrow) Modifier else Modifier.weight(1f)).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline, maxLines = 1)
        if (narrow) {
            Nadi2IconButton(Nadi2Icons.ChevronLeft, before, back, tint = colors.mutedForeground, square = desktop)
            Nadi2IconButton(Nadi2Icons.ChevronRight, next, on, tint = colors.mutedForeground, square = desktop)
        } else if (desktop) {
            Spacer(Modifier.width(Nadi2Spacing.sm))
            Nadi2IconButton(Nadi2Icons.ChevronLeft, before, back, tint = colors.mutedForeground, square = true)
            Nadi2IconButton(Nadi2Icons.ChevronRight, next, on, tint = colors.mutedForeground, square = true)
            Nadi2Button(today, { onMonth(words.today) }, variant = ButtonVariant.SECONDARY)
            Spacer(Modifier.weight(1f))
        } else {
            Nadi2Button(today, { onMonth(words.today) }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
            Nadi2IconButton(Nadi2Icons.ChevronLeft, before, back, tint = colors.mutedForeground)
            Nadi2IconButton(Nadi2Icons.ChevronRight, next, on, tint = colors.mutedForeground)
        }
        end()
    }
}

/** A board as a computer's month. */
@Composable
internal fun MonthBoard(shown: ShownBoard, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val words = shown.words
    var month by remember(shown.board.id) { mutableStateOf(words.today.firstOfMonth) }
    val weekStart = remember { localeFirstDayOfWeek() }
    val weeks = remember(month, weekStart) { monthWeeks(month, weekStart) }
    val days = remember(shown.board, shown.items, weeks, words) { shown.board.byDay(shown.items, weeks.first().first(), weeks.last().last(), words.zone) }
    val undated = remember(shown.board, shown.items, words) { shown.board.withoutDate(shown.items, words.zone) }
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Column(modifier.fillMaxSize()) {
        MonthBar(month, words, { month = it.firstOfMonth }, Modifier.padding(start = shown.inset, end = shown.inset, top = 16.dp, bottom = 12.dp)) {
            if (undated.isNotEmpty()) Box {
                var open by remember { mutableStateOf(false) }
                Nadi2Button(pluralStringResource(Res.plurals.board_undated_count, undated.size, undated.size), { open = true }, variant = ButtonVariant.GHOST, ink = colors.mutedForeground, plain = true)
                Nadi2Dropdown(open, { open = false }, minWidth = 220.dp) {
                    for (item in undated) DropdownChoice(words.title(item, shown.board)) {
                        open = false
                        shown.onOpen(item)
                    }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(start = shown.inset, end = shown.inset, bottom = if (shown.beside == null) 20.dp else 16.dp).clip(shape).hairline(colors.cardOutline, shape)) {
            Row(Modifier.fillMaxWidth().background(colors.muted).height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                for (day in weeks.first()) Line(words.labels.weekdayShort(day.dayOfWeek), Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium), colors.mutedForeground, Modifier.weight(1f).padding(horizontal = 10.dp))
            }
            for (week in weeks) {
                HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.cardOutline)
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    week.forEachIndexed { at, day ->
                        if (at > 0) Box(Modifier.width(Nadi2Layout.hairline).fillMaxHeight().background(colors.cardOutline))
                        DayCell(shown, day, day.month == month.month, days[day].orEmpty(), Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

private val EntryHeight = 22.dp
private val EntryGap = 3.dp

@Composable
private fun DayCell(shown: ShownBoard, day: LocalDate, inMonth: Boolean, items: List<BoardItem>, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val today = day == shown.words.today
    val told = shown.words.day(day, long = true)
    Column(modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(EntryGap)) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(if (today) colors.primary else Color.Transparent).clearAndSetSemantics { contentDescription = told }, contentAlignment = Alignment.Center) {
            Text("${day.day}", color = if (today) colors.primaryForeground else if (inMonth) colors.foreground else colors.faintForeground, style = type.caption.copy(fontWeight = if (today) FontWeight.SemiBold else FontWeight.Normal))
        }
        if (items.isNotEmpty()) BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val fits = ((maxHeight + EntryGap) / (EntryHeight + EntryGap)).toInt().coerceAtLeast(1)
            val first = if (items.size <= fits) items else items.take((fits - 1).coerceAtLeast(0))
            Column(verticalArrangement = Arrangement.spacedBy(EntryGap)) {
                // A name alone on its day may take two lines where there is room.
                for (item in first) Entry(shown, item, lines = if (items.size == 1 && fits > 1) 2 else 1)
                if (first.size < items.size) Box {
                    var open by remember { mutableStateOf(false) }
                    Line(
                        stringResource(Res.string.board_more_that_day, items.size - first.size), type.caption.copy(fontWeight = FontWeight.Medium), colors.mutedForeground,
                        Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { open = true }.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                    Nadi2Dropdown(open, { open = false }, minWidth = 200.dp) {
                        for (item in items) DropdownChoice(shown.words.title(item, shown.board)) {
                            open = false
                            shown.onOpen(item)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Entry(shown: ShownBoard, item: BoardItem, lines: Int) {
    val colors = Nadi2Theme.colors
    val status = shown.board.statusColumn?.let { item.choice(it) }
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (hovered || item.id == shown.openItem) colors.accent else colors.secondary).hoverable(hover)
            .opensItem(shown, item) { ItemCard(item, shown.board, shown.words, shown.bots) }.padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (item.id in shown.notSaved) Nadi2Icon(Nadi2Icons.CircleAlert, 10.dp, colors.destructive) else if (status != null) Dot(shown.board.tintOf(status), 6.dp)
        Text(shown.words.title(item, shown.board), color = if (status?.finished == true) colors.mutedForeground else colors.foreground, style = Nadi2Theme.type.caption, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
}

/** A board as a phone's month: dots on the days that have items, and the chosen day's items under it. */
@Composable
internal fun PhoneMonth(shown: ShownBoard, chosen: LocalDate, onChoose: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val words = shown.words
    var month by remember(shown.board.id) { mutableStateOf(chosen.firstOfMonth) }
    val weekStart = remember { localeFirstDayOfWeek() }
    val weeks = remember(month, weekStart) { monthWeeks(month, weekStart) }
    val days = remember(shown.board, shown.items, weeks, words) { shown.board.byDay(shown.items, minOf(weeks.first().first(), chosen), maxOf(weeks.last().last(), chosen), words.zone) }
    val undated = remember(shown.board, shown.items, words) { shown.board.withoutDate(shown.items, words.zone) }
    var showUndated by remember { mutableStateOf(false) }
    val ofDay = days[chosen].orEmpty()
    Column(modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
            item("month") {
                Column {
                    MonthBar(month, words, { day ->
                        month = day.firstOfMonth
                        if (day == words.today) onChoose(day)
                    }, Modifier.padding(start = 20.dp, end = Nadi2Spacing.sm, top = 6.dp))
                    MonthDays(weeks, month, chosen, words, Modifier.padding(horizontal = Nadi2Spacing.md), under = { day ->
                        Row(Modifier.padding(top = 3.dp).height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            for (item in days[day].orEmpty().take(3)) Dot(shown.board.tintOf(shown.board.statusColumn?.let { item.choice(it) }), 6.dp)
                        }
                    }, told = { day ->
                        val count = days[day].orEmpty().size
                        if (count == 0) words.day(day, long = true) else pluralStringResource(Res.plurals.board_card_place, count, words.day(day, long = true), count)
                    }) { day ->
                        onChoose(day)
                        month = day.firstOfMonth
                    }
                    HorizontalDivider(Modifier.padding(top = 6.dp), Nadi2Layout.hairline, colors.border)
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Line(words.day(chosen, long = true), type.body.copy(fontWeight = FontWeight.SemiBold), colors.foreground, Modifier.weight(1f).semantics { heading() })
                        if (ofDay.isNotEmpty()) Text(pluralStringResource(Res.plurals.boards_items, ofDay.size, ofDay.size), color = colors.mutedForeground, style = type.secondary)
                    }
                }
            }
            if (ofDay.isEmpty()) item("none") { Text(stringResource(Res.string.board_day_empty), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = colors.mutedForeground, style = type.secondary) }
            itemsIndexed(ofDay, key = { _, item -> item.id }) { at, item -> ListRow(shown, item, first = at == 0, dated = false) }
        }
        if (undated.isNotEmpty()) Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { showUndated = true }.height(Nadi2Layout.touchTarget).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(pluralStringResource(Res.plurals.board_undated_items, undated.size, undated.size), Modifier.weight(1f), color = colors.mutedForeground, style = type.secondary)
            Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
        }
    }
    if (showUndated && undated.isNotEmpty()) UndatedSheet(shown, undated) { showUndated = false }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun UndatedSheet(shown: ShownBoard, items: List<BoardItem>, onDismiss: () -> Unit) = Nadi2BottomSheet(onDismiss) {
    Text(
        stringResource(Res.string.board_undated), Modifier.padding(horizontal = 20.dp, vertical = 12.dp).semantics { heading() },
        color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold),
    )
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 12.dp)) {
        itemsIndexed(items, key = { _, item -> item.id }) { at, item ->
            Column {
                if (at > 0) HorizontalDivider(Modifier.padding(start = 20.dp), Nadi2Layout.hairline, Nadi2Theme.colors.border)
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        onDismiss()
                        shown.onOpen(item)
                    }.padding(horizontal = 20.dp, vertical = 12.dp),
                ) { RowContent(shown, item, dated = false) }
            }
        }
    }
}

/** The days of a month to choose from. [under] is drawn under each number, and [told] names the day for screen readers. */
@Composable
internal fun MonthDays(
    weeks: List<List<LocalDate>>,
    month: LocalDate,
    chosen: LocalDate?,
    words: BoardWords,
    modifier: Modifier = Modifier,
    under: (@Composable (LocalDate) -> Unit)? = null,
    told: @Composable (LocalDate) -> String = { words.day(it, long = true) },
    onChoose: (LocalDate) -> Unit,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val size = if (desktop) 28.dp else 34.dp
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(24.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
            for (day in weeks.first()) Line(words.labels.weekdayShort(day.dayOfWeek), Nadi2Theme.type.footnote.copy(fontWeight = FontWeight.Medium), colors.mutedForeground, Modifier.weight(1f), TextAlign.Center)
        }
        for (week in weeks) Row(Modifier.fillMaxWidth()) {
            for (day in week) {
                val on = day == chosen
                val today = day == words.today
                val name = told(day)
                Column(
                    Modifier.weight(1f).height(if (under != null) 48.dp else size + 4.dp).selectable(on, remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onChoose(day) }
                        .clearAndSetSemantics {
                            contentDescription = name
                        }.padding(top = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(size).clip(CircleShape).background(if (on) colors.primary else Color.Transparent).then(if (today) Modifier.hairline(colors.foreground, CircleShape, 1.5.dp) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${day.day}", color = if (on) colors.primaryForeground else if (day.month == month.month) colors.foreground else colors.faintForeground,
                            style = (if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.body).copy(fontWeight = if (on || today) FontWeight.SemiBold else FontWeight.Normal),
                        )
                    }
                    under?.invoke(day)
                }
            }
        }
    }
}

/** A board as a list. */
@Composable
internal fun BoardList(shown: ShownBoard, modifier: Modifier = Modifier) {
    val side = if (Nadi2Theme.isDesktop) (shown.inset - 20.dp).coerceAtLeast(0.dp) else 0.dp
    val list = rememberLazyListState()
    ShowsChanged(shown.beside) { itemId, still -> shown.items.indexOfFirst { it.id == itemId }.takeIf { it >= 0 }?.let { list.showWhole(it, still) } }
    LazyColumn(modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = side, end = side, top = if (Nadi2Theme.isDesktop) 12.dp else 4.dp, bottom = 12.dp)) {
        itemsIndexed(shown.items, key = { _, item -> item.id }) { at, item -> ListRow(shown, item, first = at == 0, dated = true) }
    }
}

@Composable
private fun ListRow(shown: ShownBoard, item: BoardItem, first: Boolean, dated: Boolean) {
    val colors = Nadi2Theme.colors
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Column {
        if (!first) HorizontalDivider(Modifier.padding(start = 20.dp, end = if (Nadi2Theme.isDesktop) 20.dp else 0.dp), Nadi2Layout.hairline, colors.border)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(if (Nadi2Theme.isDesktop) Nadi2Radius.row else 0.dp))
                .background(if (item.id == shown.openItem) colors.sidebarAccent else if (hovered && Nadi2Theme.isDesktop) colors.sidebarHover else Color.Transparent).hoverable(hover)
                .opensItem(shown, item) { ItemCard(item, shown.board, shown.words, shown.bots) }.padding(horizontal = 20.dp, vertical = 10.dp),
        ) { RowContent(shown, item, dated) }
    }
}

@Composable
private fun RowContent(shown: ShownBoard, item: BoardItem, dated: Boolean) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val board = shown.board
    val lead = board.statusColumn?.let { column -> item.choice(column)?.let { column to it } }
    val under = dated && (board.dateColumn != null || item.startsAt != null || shown.words.fact(item, board) != null)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Line(shown.words.title(item, board), type.body, colors.foreground, Modifier.weight(1f, fill = false))
                if (!under) AddedBy(item, shown.bots, 20.dp)
            }
            if (item.id in shown.notSaved) NotSaved(type.secondary) else if (under) Row(Modifier.padding(top = 2.dp).height(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                if (board.dateColumn != null || item.startsAt != null) DateLine(item, board, shown.words, type.secondary, 14.dp)
                if (board.dateColumn == null || !board.hasStatusLook) shown.words.fact(item, board)?.let { Line(it, type.secondary, colors.mutedForeground) }
                AddedBy(item, shown.bots, 18.dp)
            }
        }
        lead?.let { (column, choice) -> Chip(choice.label, color = tintOf(choice, column, board.hasStatusLook).color) }
    }
}
