package com.nadi2.client.ui.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.boards.Board
import com.nadi2.client.data.boards.BoardChoice
import com.nadi2.client.data.boards.BoardColumn
import com.nadi2.client.data.boards.BoardItem
import com.nadi2.client.data.boards.BoardView
import com.nadi2.client.data.boards.ColumnType
import com.nadi2.client.data.boards.choice
import com.nadi2.client.data.boards.choices
import com.nadi2.client.data.boards.dayOf
import com.nadi2.client.data.boards.days
import com.nadi2.client.data.boards.decimals
import com.nadi2.client.data.boards.hasStatus
import com.nadi2.client.data.boards.number
import com.nadi2.client.data.boards.text
import com.nadi2.client.data.boards.timeOf
import com.nadi2.client.data.boards.title
import com.nadi2.client.data.boards.unit
import com.nadi2.client.data.boards.yes
import com.nadi2.client.ui.ChatTimeLabels
import com.nadi2.client.ui.artifacts.ArtifactBots
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.board_day
import com.nadi2.client.ui.resources.board_day_time
import com.nadi2.client.ui.resources.board_month
import com.nadi2.client.ui.resources.board_today
import com.nadi2.client.ui.resources.board_without
import com.nadi2.client.ui.resources.boards_months
import com.nadi2.client.ui.resources.boards_view_calendar
import com.nadi2.client.ui.resources.boards_view_kanban
import com.nadi2.client.ui.resources.boards_view_list
import com.nadi2.client.ui.resources.boards_view_table
import com.nadi2.client.ui.resources.boards_views
import com.nadi2.client.ui.resources.column_choice
import com.nadi2.client.ui.resources.column_choices
import com.nadi2.client.ui.resources.column_date
import com.nadi2.client.ui.resources.column_email
import com.nadi2.client.ui.resources.column_link
import com.nadi2.client.ui.resources.column_linked
import com.nadi2.client.ui.resources.column_number
import com.nadi2.client.ui.resources.column_other
import com.nadi2.client.ui.resources.column_phone
import com.nadi2.client.ui.resources.column_text
import com.nadi2.client.ui.resources.column_yes_no
import com.nadi2.client.ui.resources.item_no
import com.nadi2.client.ui.resources.item_not_saved
import com.nadi2.client.ui.resources.item_untitled
import com.nadi2.client.ui.resources.item_yes
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** What tells the time on Boards; a test or a picture sets its own day. */
val LocalBoardsClock = staticCompositionLocalOf<() -> Instant> { { Clock.System.now() } }

/** A choice's colour. */
internal enum class Tint { GREY, BLUE, AMBER, GREEN, RED }

internal val Tint.color: Color
    @Composable get() = when (this) {
        Tint.GREY -> Nadi2Theme.colors.mutedForeground
        Tint.BLUE -> Nadi2Theme.colors.link
        Tint.AMBER -> Nadi2Theme.colors.warning
        Tint.GREEN -> Nadi2Theme.colors.success
        Tint.RED -> Nadi2Theme.colors.destructive
    }

private val FINISHED = setOf("done", "completed", "complete", "finished", "won", "lost", "closed", "paid", "published", "cancelled", "canceled", "selesai", "siap", "berjaya", "gagal", "ditutup", "dibayar", "diterbitkan", "dibatalkan")

/** Nothing more is to be done about an item with this status, so its date does not matter any more. */
internal val BoardChoice.finished: Boolean get() = id.lowercase() in FINISHED || label.trim().lowercase() in FINISHED

/** The colour [choice] was given, or else one by what it says and where it stands. Only a status is told by colour alone. */
internal fun tintOf(choice: BoardChoice?, column: BoardColumn?, isStatus: Boolean): Tint = when (choice?.color?.lowercase()) {
    "blue", "indigo", "teal", "purple" -> Tint.BLUE
    "orange", "yellow" -> Tint.AMBER
    "green" -> Tint.GREEN
    "red", "pink" -> Tint.RED
    "gray", "grey" -> Tint.GREY
    else -> when {
        choice == null || !isStatus -> Tint.GREY
        choice.finished -> Tint.GREEN
        else -> when (column?.choices.orEmpty().indexOfFirst { it.id == choice.id }) {
            0 -> Tint.GREY
            1 -> Tint.BLUE
            else -> Tint.AMBER
        }
    }
}

internal fun Board.tintOf(choice: BoardChoice?): Tint = tintOf(choice, statusColumn, isStatus = true)

/** The words that a board's values are shown with, on this day where the person is. */
@Immutable
internal class BoardWords(
    val labels: ChatTimeLabels,
    val zone: TimeZone,
    val today: LocalDate,
    private val yes: String,
    private val no: String,
    private val untitled: String,
    private val todayWord: String,
    private val dayPattern: String,
    private val timePattern: String,
    private val monthPattern: String,
    private val months: List<String>,
) {
    fun title(item: BoardItem, board: Board): String = item.title(board) ?: untitled

    /** `Today`, `Fri, 15 Jan`, and with the year when it is another. */
    fun day(date: LocalDate, long: Boolean = false): String =
        if (date == today && !long) todayWord else dayPattern.fill(if (long) labels.weekday(date.dayOfWeek) else labels.weekdayShort(date.dayOfWeek), labels.date(date, withYear = date.year != today.year))

    /** A written date, with its time when it has one; as it is when it is no date. */
    fun date(written: String): String {
        val day = dayOf(written, zone) ?: return written
        return timeOf(written, zone)?.let { timePattern.fill(day(day), labels.time(it)) } ?: day(day)
    }

    /** `January 2027`. */
    fun month(date: LocalDate): String = monthPattern.fill(months.getOrNull(date.month.ordinal) ?: labels.month(date.month), "${date.year}")

    /** What [item] has in [column]; empty when it has nothing there. */
    fun value(item: BoardItem, column: BoardColumn, decimals: Int = 0): String = when (column.type) {
        ColumnType.CHOICE -> item.choice(column)?.label ?: item.text(column.id)
        ColumnType.CHOICES -> item.choices(column).joinToString(", ") { it.label }
        ColumnType.YES_NO -> if (item.values[column.id] == null) "" else if (item.yes(column.id)) yes else no
        ColumnType.DATE -> item.text(column.id).let { if (it.isBlank()) "" else date(it) }
        ColumnType.NUMBER -> item.number(column.id, decimals)
        ColumnType.LINKED -> item.links.orEmpty().filter { it.outgoing && it.columnId == column.id }.joinToString(", ") { it.title }
        else -> item.text(column.id)
    }

    /** The item was due before today and is not finished. A board without a status does not say what is late. */
    fun isLate(item: BoardItem, board: Board): Boolean {
        val status = board.statusColumn?.takeIf { board.hasStatusWords } ?: return false
        if (item.choice(status)?.finished == true) return false
        return (item.days(board, zone)?.endInclusive ?: return false) < today
    }

    private fun String.fill(first: String, second: String) = replace("%1\$s", first).replace("%2\$s", second)
}

private val Board.hasStatusWords: Boolean get() = statusColumn?.choices.orEmpty().any { it.finished }

@Composable
internal fun boardWords(): BoardWords {
    val labels = chatTimeLabels()
    val yes = stringResource(Res.string.item_yes)
    val no = stringResource(Res.string.item_no)
    val untitled = stringResource(Res.string.item_untitled)
    val todayWord = stringResource(Res.string.board_today)
    // Read with the gaps left in place, as the words are put together outside composition.
    val day = stringResource(Res.string.board_day, "%1\$s", "%2\$s")
    val time = stringResource(Res.string.board_day_time, "%1\$s", "%2\$s")
    val month = stringResource(Res.string.board_month, "%1\$s", "%2\$s")
    val months = stringArrayResource(Res.array.boards_months)
    val zone = TimeZone.currentSystemDefault()
    val today = LocalBoardsClock.current().toLocalDateTime(zone).date
    return remember(labels, yes, no, untitled, todayWord, day, time, month, months, zone, today) { BoardWords(labels, zone, today, yes, no, untitled, todayWord, day, time, month, months) }
}

/** `No follow-up`, for a column the item has nothing in. */
@Composable
internal fun without(column: BoardColumn): String = stringResource(Res.string.board_without, column.name.replaceFirstChar { if (column.name.drop(1).any(Char::isUpperCase)) it.toString() else it.lowercase() })

internal val BoardView.title: StringResource
    get() = when (this) {
        BoardView.KANBAN -> Res.string.boards_view_kanban
        BoardView.TABLE -> Res.string.boards_view_table
        BoardView.CALENDAR -> Res.string.boards_view_calendar
        BoardView.LIST -> Res.string.boards_view_list
    }

internal val BoardView.icon: ImageVector
    get() = when (this) {
        BoardView.KANBAN -> Nadi2Icons.Kanban
        BoardView.TABLE -> Nadi2Icons.Table
        BoardView.CALENDAR -> Nadi2Icons.Calendar
        BoardView.LIST -> Nadi2Icons.ListView
    }

internal val ColumnType?.title: StringResource
    get() = when (this) {
        ColumnType.TEXT -> Res.string.column_text
        ColumnType.NUMBER -> Res.string.column_number
        ColumnType.CHOICE -> Res.string.column_choice
        ColumnType.CHOICES -> Res.string.column_choices
        ColumnType.YES_NO -> Res.string.column_yes_no
        ColumnType.DATE -> Res.string.column_date
        ColumnType.LINK -> Res.string.column_link
        ColumnType.EMAIL -> Res.string.column_email
        ColumnType.PHONE -> Res.string.column_phone
        ColumnType.LINKED -> Res.string.column_linked
        null -> Res.string.column_other
    }

internal val ColumnType?.icon: ImageVector
    get() = when (this) {
        ColumnType.TEXT, null -> Nadi2Icons.TypeLetters
        ColumnType.NUMBER -> Nadi2Icons.Hash
        ColumnType.CHOICE -> Nadi2Icons.CircleDot
        ColumnType.CHOICES -> Nadi2Icons.ListChecks
        ColumnType.YES_NO -> Nadi2Icons.ToggleRight
        ColumnType.DATE -> Nadi2Icons.Calendar
        ColumnType.LINK -> Nadi2Icons.Link
        ColumnType.EMAIL -> Nadi2Icons.Mail
        ColumnType.PHONE -> Nadi2Icons.Phone
        ColumnType.LINKED -> Nadi2Icons.ClipboardList
    }

/**
 * The icon a board was made with. A blank board is stored as "square-kanban", which has the icon of
 * Boards, as has a name from elsewhere that the app does not know.
 */
internal fun boardIcon(name: String?): ImageVector = when (name) {
    "list-checks" -> Nadi2Icons.ListChecks
    "users" -> Nadi2Icons.Users
    "receipt" -> Nadi2Icons.Receipt
    "megaphone" -> Nadi2Icons.Megaphone
    "truck" -> Nadi2Icons.Truck
    "calendar" -> Nadi2Icons.Calendar
    else -> Nadi2Icons.ClipboardList
}

internal val Board.symbol: ImageVector get() = if (isCalendar) Nadi2Icons.Calendar else boardIcon(icon)

/** Where a value leads when pressed: only the web, mail and the phone. Null for one that leads nowhere. */
internal fun linkOf(type: ColumnType?, value: String): String? {
    val text = value.trim()
    return when (type) {
        ColumnType.LINK -> when {
            text.isEmpty() || text.any { it.isWhitespace() } -> null
            text.startsWith("https://", ignoreCase = true) || text.startsWith("http://", ignoreCase = true) -> text
            // An address without its beginning, such as example.com or example.com:8080, but no other scheme.
            Regex("""[^:/?#]+\.[^:/?#]+(:\d+)?([/?#].*)?""").matches(text) -> "https://$text"
            else -> null
        }
        ColumnType.EMAIL -> text.takeIf { Regex("""[^\s@?&%:/]+@[^\s@?&%:/]+\.[^\s@?&%:/]+""").matches(it) }?.let { "mailto:$it" }
        ColumnType.PHONE -> text.filter { it.isDigit() || it == '+' }.takeIf { tel -> tel.count(Char::isDigit) >= 3 && text.none(Char::isLetter) }?.let { "tel:$it" }
        else -> null
    }
}

/** The views of a board as tabs, drawn as the Spaces' tabs are; [end] stands at the end of the row. */
@Composable
internal fun ViewTabs(views: List<BoardView>, selected: BoardView, onSelect: (BoardView) -> Unit, modifier: Modifier = Modifier, /** The space at the sides on a computer. */ inset: Dp = PageInset, end: @Composable RowScope.() -> Unit = {}) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val label = stringResource(Res.string.boards_views)
    Box(modifier.fillMaxWidth().height(if (desktop) 40.dp else Nadi2Layout.touchTarget)) {
        Row(Modifier.fillMaxWidth().fillMaxHeight().padding(start = if (desktop) inset - 9.dp else 6.dp, end = if (!desktop) 6.dp else if (inset < PageInset) 12.dp else 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup().semantics { contentDescription = label }) {
                for (view in views) {
                    val on = view == selected
                    val ink = if (on) colors.foreground else colors.mutedForeground
                    Box(Modifier.fillMaxHeight().selectable(on, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(view) }) {
                        Row(
                            Modifier.align(Alignment.Center).padding(horizontal = if (desktop) 9.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Nadi2Icon(view.icon, if (desktop) 15.dp else 17.dp, ink)
                            Text(stringResource(view.title), color = ink, style = (if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.secondary).copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1)
                        }
                        if (on) Spacer(
                            Modifier.matchParentSize().padding(horizontal = if (desktop) 9.dp else 10.dp).wrapContentHeight(Alignment.Bottom)
                                .height(2.dp).clip(RoundedCornerShape(2.dp)).background(colors.foreground),
                        )
                    }
                }
            }
            end()
        }
        HorizontalDivider(Modifier.align(Alignment.BottomCenter), Nadi2Layout.hairline, if (desktop) colors.paneDivider else colors.border)
    }
}

@Composable
internal fun Dot(tint: Tint, size: Dp = 8.dp) = Box(Modifier.size(size).clip(CircleShape).background(tint.color))

/** One line that is cut where it does not fit. */
@Composable
internal fun Line(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, align: TextAlign? = null) =
    Text(text, modifier, color = color, style = style, textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** The bot that added an item; nothing for a person or a bot that is not in this Space. */
@Composable
internal fun AddedBy(item: BoardItem, bots: ArtifactBots, size: Dp, working: Boolean = false) {
    bots[item.createdByBotId]?.let { BotAvatar(it.color, it.id, size, working = working) }
}

/** The date of an item with its icon: red once it has passed. */
@Composable
internal fun DateLine(item: BoardItem, board: Board, words: BoardWords, style: TextStyle, icon: Dp) {
    val column = board.dateColumn
    val written = column?.let { item.text(it.id) }?.takeIf { it.isNotBlank() } ?: item.startsAt?.let { if (item.allDay) dayOf(it, words.zone)?.toString() else it }
    if (written == null) {
        if (column != null) Line(without(column), style, Nadi2Theme.colors.faintForeground)
        return
    }
    val ink = if (words.isLate(item, board)) Nadi2Theme.colors.destructive else if (dayOf(written, words.zone) == words.today) Nadi2Theme.colors.foreground else Nadi2Theme.colors.mutedForeground
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Nadi2Icon(Nadi2Icons.Calendar, icon, ink)
        Line(words.date(written), style, ink)
    }
}

/** One more thing to tell a card by: its first number, with the unit its column names, or else its first other choice. */
internal fun BoardWords.fact(item: BoardItem, board: Board): String? {
    val number = board.columns.firstOrNull { it.type == ColumnType.NUMBER && item.text(it.id).isNotBlank() }
    if (number != null) {
        return listOfNotNull(number.unit, item.number(number.id, number.decimals(listOf(item)))).joinToString(" ")
    }
    return board.columns.firstOrNull { it.type == ColumnType.CHOICE && it != board.statusColumn }?.let { item.choice(it)?.label }
}

/** An item on the Kanban. */
@Composable
internal fun ItemCard(item: BoardItem, board: Board, words: BoardWords, bots: ArtifactBots, modifier: Modifier = Modifier, selected: Boolean = false, notSaved: Boolean = false, /** The bot that added it is still at work. */ working: Boolean = false) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val type = Nadi2Theme.type
    val small = if (desktop) type.caption else type.secondary
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.inset else Nadi2Radius.card)
    Column(
        modifier.fillMaxWidth().clip(shape).background(colors.boardCard)
            .hairline(if (notSaved) colors.destructive else if (selected) colors.ring else colors.cardOutline, shape, if (selected) 2.dp else 1.dp)
            .padding(if (desktop) 11.dp else 16.dp),
    ) {
        Text(words.title(item, board), color = colors.foreground, style = type.body.copy(fontWeight = FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis)
        words.fact(item, board)?.let { Line(it, type.secondary, colors.mutedForeground, Modifier.padding(top = 2.dp)) }
        val dated = board.dateColumn != null || item.startsAt != null
        if (dated || bots[item.createdByBotId] != null || notSaved) Row(
            Modifier.fillMaxWidth().padding(top = if (desktop) 8.dp else 10.dp).height(if (desktop) 18.dp else 22.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.weight(1f)) { if (notSaved) NotSaved(small) else DateLine(item, board, words, small, if (desktop) 12.dp else 15.dp) }
            AddedBy(item, bots, if (desktop) 18.dp else 22.dp, working)
        }
    }
}

/** Marks an item whose change the server does not have. */
@Composable
internal fun NotSaved(style: TextStyle) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    Nadi2Icon(Nadi2Icons.CircleAlert, 13.dp, Nadi2Theme.colors.destructive)
    Line(stringResource(Res.string.item_not_saved), style, Nadi2Theme.colors.destructive)
}

/** A quiet round-cornered button of an icon and a word, such as Call. [label] says what it does to whom. */
@Composable
internal fun SmallAction(text: String, label: String, icon: ImageVector, onClick: () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.clip(RoundedCornerShape(if (desktop) 6.dp else 10.dp)).background(Nadi2Theme.colors.secondary).clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .height(if (desktop) 24.dp else 34.dp).padding(horizontal = if (desktop) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (desktop) 5.dp else 6.dp),
    ) {
        Nadi2Icon(icon, if (desktop) 12.dp else 15.dp, Nadi2Theme.colors.foreground)
        Text(text, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.controlSmall.copy(fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

/** A line over a board that says something about it, with what can be done. */
@Composable
internal fun BoardNote(text: String, modifier: Modifier = Modifier, warns: Boolean = false, action: String? = null, onAction: () -> Unit = {}) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.inset)).background(if (warns) colors.destructive.copy(alpha = 0.1f) else colors.muted)
            .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Nadi2Icon(if (warns) Nadi2Icons.CircleAlert else Nadi2Icons.Info, 14.dp, if (warns) colors.destructive else colors.mutedForeground)
        Text(text, Modifier.weight(1f).padding(vertical = 4.dp), color = if (warns) colors.foreground else colors.mutedForeground, style = if (desktop) Nadi2Theme.type.caption else Nadi2Theme.type.secondary)
        if (action != null) Nadi2Button(action, onAction, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
    }
}

/** A small drawing of what a ready-made board opens on: the [cards] under each status, or a table where it has none. */
@Composable
internal fun BoardSketch(cards: List<Int>, modifier: Modifier = Modifier) {
    val line = Nadi2Theme.colors.input
    val head = Nadi2Theme.colors.faintForeground.copy(alpha = 0.6f)
    @Composable
    fun Block(modifier: Modifier, color: Color = line) = Box(modifier.clip(RoundedCornerShape(3.dp)).background(color))
    if (cards.isEmpty()) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(4) { row ->
                Row(Modifier.fillMaxWidth().height(11.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Block(Modifier.weight(2.2f).fillMaxHeight(), if (row == 0) head else line)
                    repeat(2) { Block(Modifier.weight(1f).fillMaxHeight(), if (row == 0) head else line) }
                }
            }
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Tint.GREY, Tint.BLUE, Tint.GREEN).forEachIndexed { at, tint ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Block(Modifier.width(18.dp).height(4.dp), tint.color)
                    repeat(cards[at]) { Block(Modifier.fillMaxWidth().height(14.dp)) }
                }
            }
        }
    }
}

/** The choices of this board's Kanban say how far along an item is, so their colours mean something. */
internal val Board.hasStatusLook: Boolean get() = hasStatus || statusColumn?.choices.orEmpty().any { it.color != null }
