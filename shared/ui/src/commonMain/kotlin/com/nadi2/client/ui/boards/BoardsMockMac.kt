package com.nadi2.client.ui.boards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.PanelTitleTop
import com.nadi2.client.ui.RailWidth
import com.nadi2.client.ui.SplitEnd
import com.nadi2.client.ui.SplitPanel
import com.nadi2.client.ui.WindowStrip
import com.nadi2.client.ui.artifacts.KindTile
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Chip
import com.nadi2.client.ui.components.DialogScrim
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.MenuChoice
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.menuSurface
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.menuShadow

/** The pictures of Boards on a Mac. */
enum class BoardsMacPicture { FIRST_VISIT, KANBAN, TABLE, CALENDAR, ITEM_OPEN, EDIT_COLUMNS, ASK_A_BOT }

/** The width of the pictures' window. */
const val BOARDS_MAC_WIDTH: Int = 1360

private val PageInset = 28.dp

/** A Mac's window on Boards, with sample items. */
@Composable
fun BoardsMacMock(picture: BoardsMacPicture) {
    val colors = Nadi2Theme.colors
    val first = picture == BoardsMacPicture.FIRST_VISIT
    val open = when (picture) {
        BoardsMacPicture.FIRST_VISIT -> null
        BoardsMacPicture.TABLE -> Expenses
        BoardsMacPicture.CALENDAR -> Tasks
        else -> Customers
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(colors.rail)) {
            WindowStrip(titleStart = 0.dp)
            Row(Modifier.weight(1f).fillMaxWidth().padding(end = Nadi2Layout.panelGap, bottom = Nadi2Layout.panelGap)) {
                MockRail()
                SplitPanel(
                    leftWidth = 264.dp, windowWidth = BOARDS_MAC_WIDTH.dp, onDrag = {}, onDragEnd = {}, onReset = {},
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    end = if (picture == BoardsMacPicture.ITEM_OPEN) SplitEnd(360.dp, 1f, {}, {}, {}) { ItemPane() } else null,
                    left = { BoardsSidebar(if (first) emptyList() else AllBoards, open) },
                    right = {
                        when (picture) {
                            BoardsMacPicture.FIRST_VISIT -> FirstVisit()
                            BoardsMacPicture.TABLE -> BoardPage(Expenses, BoardView.TABLE) { ExpenseTable() }
                            BoardsMacPicture.CALENDAR -> BoardPage(Tasks, BoardView.CALENDAR) { TaskMonth() }
                            BoardsMacPicture.ITEM_OPEN -> BoardPage(Customers, BoardView.KANBAN) { CustomerKanban(dragging = false, selected = Aina) }
                            else -> BoardPage(Customers, BoardView.KANBAN) { CustomerKanban(dragging = picture == BoardsMacPicture.KANBAN) }
                        }
                        if (picture == BoardsMacPicture.ASK_A_BOT) Box(Modifier.fillMaxSize()) { AskBotCard(Modifier.align(Alignment.TopEnd).padding(top = 54.dp, end = 124.dp)) }
                    },
                )
            }
        }
        if (picture == BoardsMacPicture.EDIT_COLUMNS) DialogScrim({}) { EditColumns() }
    }
}

/** The icon bar with Boards in it, under Artifacts. */
@Composable
private fun MockRail() {
    val colors = Nadi2Theme.colors
    @Composable
    fun Place(icon: ImageVector, on: Boolean = false) = Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(Nadi2Radius.inset)).background(if (on) colors.railAccent else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) { Nadi2Icon(icon, 20.dp, if (on) colors.foreground else colors.mutedForeground) }
    Column(Modifier.width(RailWidth).fillMaxHeight().padding(vertical = Nadi2Spacing.xs), Arrangement.spacedBy(Nadi2Spacing.xs), Alignment.CenterHorizontally) {
        Place(Nadi2Icons.Bot)
        Place(Nadi2Icons.Layers)
        Place(BoardIcons.SquareKanban, on = true)
        Place(Nadi2Icons.ChartColumn)
        Spacer(Modifier.weight(1f))
        Place(Nadi2Icons.Plug)
        Place(Nadi2Icons.Settings)
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { PersonAvatar("Aina", 26.dp) }
    }
}

/** Every board, the pinned ones first. */
@Composable
private fun BoardsSidebar(boards: List<MockBoard>, open: MockBoard?) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.md, top = PanelTitleTop, bottom = Nadi2Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            Text("Boards", Modifier.weight(1f), color = colors.foreground, style = type.title)
            Nadi2IconButton(Nadi2Icons.Plus, "New board", {}, tint = colors.mutedForeground, iconSize = 18.dp, square = true)
        }
        if (boards.isEmpty()) {
            Text("Your boards will be listed here.", Modifier.padding(horizontal = Nadi2Spacing.lg), color = colors.mutedForeground, style = type.secondary)
            return@Column
        }
        SearchField(rememberTextFieldState(), Modifier.padding(horizontal = Nadi2Spacing.md), placeholder = "Search boards")
        for ((title, shown) in listOf("Pinned" to boards.filter { it.pinned }, "All boards" to boards.filter { !it.pinned })) {
            SectionHeader(title)
            Column(Modifier.padding(horizontal = Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xxs)) {
                for (board in shown) Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.row)).background(if (board === open) colors.sidebarAccent else Color.Transparent)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KindTile(board.icon, 28.dp)
                    Line(board.name, type.body.copy(fontWeight = FontWeight.Medium), colors.foreground, Modifier.weight(1f))
                    Text("${board.count}", color = colors.mutedForeground, style = type.caption)
                }
            }
        }
    }
}

/** What a person sees before there is any board. */
@Composable
private fun FirstVisit() {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.width(720.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(colors.muted), contentAlignment = Alignment.Center) { Nadi2Icon(BoardIcons.SquareKanban, 28.dp, colors.mutedForeground) }
            Text(BOARDS_LINE, Modifier.padding(top = 18.dp), color = colors.foreground, style = type.title, textAlign = TextAlign.Center)
            Text("Pick one to start. Its columns are ready, and you can change them later.", Modifier.padding(top = 6.dp), color = colors.mutedForeground, style = type.body, textAlign = TextAlign.Center)
            Column(Modifier.padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                ReadyBoards.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) { pair.forEach { ReadyCard(it, Modifier.weight(1f)) } }
                }
            }
            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Nadi2Button("Blank board", {}, variant = ButtonVariant.OUTLINE, icon = Nadi2Icons.Plus)
                Nadi2Button("Ask a bot", {}, variant = ButtonVariant.OUTLINE, icon = Nadi2Icons.Bot)
            }
        }
    }
}

@Composable
private fun ReadyCard(ready: ReadyBoard, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Row(
        modifier.clip(shape).background(if (colors.isDark) colors.card else colors.dialog).hairline(colors.cardOutline, shape).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Nadi2Icon(ready.icon, 20.dp, colors.foreground)
            Text(ready.name, Modifier.padding(top = 10.dp), color = colors.foreground, style = Nadi2Theme.type.cardTitle.copy(fontWeight = FontWeight.SemiBold))
            Text(ready.has, Modifier.padding(top = 2.dp), color = colors.mutedForeground, style = Nadi2Theme.type.caption, minLines = 2)
        }
        BoardSketch(ready.cards, Modifier.width(130.dp).height(66.dp))
    }
}

/** An open board: its name and buttons, the views as tabs with the search beside them, and the view. */
@Composable
private fun BoardPage(board: MockBoard, view: BoardView, content: @Composable ColumnScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = PageInset, end = 20.dp, top = PanelTitleTop, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            Text(board.name, color = colors.foreground, style = type.title, maxLines = 1)
            Text("${board.count} items", Modifier.padding(top = 4.dp), color = colors.mutedForeground, style = type.secondary, maxLines = 1)
            Spacer(Modifier.weight(1f))
            Nadi2Button("Ask a bot", {}, variant = ButtonVariant.OUTLINE, icon = Nadi2Icons.Bot)
            Nadi2Button("New item", {}, icon = Nadi2Icons.Plus)
            Nadi2IconButton(Nadi2Icons.Ellipsis, "More", {}, tint = colors.mutedForeground, square = true)
        }
        ViewTabs(view) { SearchField(rememberTextFieldState(), Modifier.width(190.dp), placeholder = "Search ${board.name.lowercase()}") }
        content()
    }
}

// Kanban

private val ColumnGap = 8.dp

@Composable
private fun ColumnScope.CustomerKanban(dragging: Boolean, selected: MockCustomer? = null) = BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = PageInset, vertical = 20.dp)) {
    val width = (maxWidth - ColumnGap * 3) / 4
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(ColumnGap)) {
        for (status in CustomerStatuses) KanbanColumn(status, CustomerItems.filter { it.status === status }, dragging, selected, Modifier.width(width))
    }
    if (dragging) {
        Box(Modifier.offset(x = width * 0.93f, y = 302.dp).width(width - 20.dp).rotate(3f).menuShadow(RoundedCornerShape(Nadi2Radius.inset))) { CustomerCard(Kavitha) }
        Pointer(Modifier.offset(x = width * 1.5f, y = 340.dp))
    }
}

@Composable
private fun KanbanColumn(status: MockChoice, items: List<MockCustomer>, dragging: Boolean, selected: MockCustomer?, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val target = dragging && status === Talking
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Column(
        modifier.fillMaxHeight().clip(shape).background(colors.muted)
            .then(if (target) Modifier.background(colors.link.copy(alpha = if (colors.isDark) 0.04f else 0.08f)).hairline(colors.link, shape, 1.5.dp) else Modifier)
            .padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(28.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Dot(status.tint)
            Text(status.name, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
            Text("${items.size}", color = colors.mutedForeground, style = Nadi2Theme.type.control)
            Spacer(Modifier.weight(1f))
            Nadi2IconButton(Nadi2Icons.Plus, "New item in ${status.name}", {}, tint = colors.mutedForeground, square = true)
        }
        if (target) Box(Modifier.fillMaxWidth().height(44.dp).dashed(colors.link), contentAlignment = Alignment.Center) {
            Text("Move to Talking", color = colors.link, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium))
        }
        for (item in items) {
            if (dragging && item === Kavitha) Box(Modifier.dashed(colors.input)) { CustomerCard(item, Modifier.alpha(0.3f)) } else CustomerCard(item, selected = item === selected)
        }
    }
}

private fun Modifier.dashed(color: Color): Modifier = drawBehind {
    drawRoundRect(color, cornerRadius = CornerRadius(Nadi2Radius.inset.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
}

/** The mouse pointer, which a picture has none of. */
@Composable
private fun Pointer(modifier: Modifier) = Canvas(modifier.size(16.dp, 24.dp)) {
    val s = size.width / 12f
    val arrow = Path().apply {
        listOf(0f to 0f, 0f to 16.5f, 3.9f to 12.9f, 6.4f to 18.6f, 9f to 17.5f, 6.5f to 11.9f, 11.6f to 11.6f).forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * s, y * s) else lineTo(x * s, y * s) }
        close()
    }
    drawPath(arrow, Color.White, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
    drawPath(arrow, Color.Black)
}

// Table

@Composable
private fun ColumnScope.ExpenseTable() {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val shape = RoundedCornerShape(Nadi2Radius.card)
    @Composable
    fun Cells(height: Dp, fill: Color = Color.Transparent, cells: @Composable RowScope.() -> Unit) = Row(
        Modifier.fillMaxWidth().background(fill).height(height).padding(horizontal = Nadi2Spacing.lg),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg), content = cells,
    )
    Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = PageInset, vertical = 20.dp)) {
        Column(Modifier.fillMaxWidth().clip(shape).hairline(colors.cardOutline, shape)) {
            @Composable
            fun RowScope.Head(name: String, of: ColumnType, weight: Float, atEnd: Boolean = false) = Row(
                Modifier.weight(weight), horizontalArrangement = Arrangement.spacedBy(6.dp, if (atEnd) Alignment.End else Alignment.Start), verticalAlignment = Alignment.CenterVertically,
            ) {
                Nadi2Icon(of.icon, 13.dp, colors.mutedForeground)
                Line(name, type.caption.copy(fontWeight = FontWeight.Medium), colors.mutedForeground)
            }
            Cells(38.dp, colors.muted) {
                Head("Expense", ColumnType.TEXT, 2.4f)
                Head("Category", ColumnType.CHOICE, 1.2f)
                Head("Amount (RM)", ColumnType.NUMBER, 1.1f, atEnd = true)
                Spacer(Modifier.width(8.dp))
                Head("Date", ColumnType.DATE, 1.2f)
                Head("Paid by", ColumnType.TEXT, 1f)
                Head("Receipt", ColumnType.YES_NO, 0.8f)
            }
            ExpenseItems.forEachIndexed { at, item ->
                HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.cardOutline)
                Cells(46.dp, if (at == 2) colors.sidebarHover else Color.Transparent) {
                    Row(Modifier.weight(2.4f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                        Line(item.name, type.body.copy(fontWeight = FontWeight.Medium), colors.foreground, Modifier.weight(1f, fill = false))
                        AddedBy(item.bot, 18.dp)
                    }
                    Box(Modifier.weight(1.2f)) { Chip(item.category) }
                    Line(item.amount, type.control.copy(fontFeatureSettings = "tnum"), colors.foreground, Modifier.weight(1.1f), TextAlign.End)
                    Spacer(Modifier.width(8.dp))
                    Line(item.date, type.control, colors.foreground, Modifier.weight(1.2f))
                    Line(item.by, type.control, colors.foreground, Modifier.weight(1f))
                    Line(if (item.receipt) "Yes" else "No", type.control, if (item.receipt) colors.foreground else colors.mutedForeground, Modifier.weight(0.8f))
                }
            }
            HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.cardOutline)
            Cells(46.dp) {
                Nadi2Icon(Nadi2Icons.Plus, 14.dp, colors.mutedForeground)
                Line("Type a name and press Enter to add an item", type.control, colors.mutedForeground)
            }
        }
    }
}

// Calendar

/** The days of the shown weeks: January 2027 starts on a Friday. */
internal val MonthDays: List<Pair<Int, Boolean>> = (28..31).map { it to false } + (1..31).map { it to true }

@Composable
private fun ColumnScope.TaskMonth() {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Row(Modifier.fillMaxWidth().padding(start = PageInset, end = PageInset, top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        Text("January 2027", color = colors.foreground, style = type.headline)
        Spacer(Modifier.width(Nadi2Spacing.sm))
        Nadi2IconButton(Nadi2Icons.ChevronLeft, "Month before", {}, tint = colors.mutedForeground, square = true)
        Nadi2IconButton(Nadi2Icons.ChevronRight, "Next month", {}, tint = colors.mutedForeground, square = true)
        Nadi2Button("Today", {}, variant = ButtonVariant.SECONDARY)
        Spacer(Modifier.weight(1f))
        Nadi2Button("1 without a date", {}, variant = ButtonVariant.GHOST, ink = colors.mutedForeground, plain = true)
    }
    Column(Modifier.weight(1f).fillMaxWidth().padding(start = PageInset, end = PageInset, bottom = 20.dp).clip(shape).hairline(colors.cardOutline, shape)) {
        Row(Modifier.fillMaxWidth().background(colors.muted).height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            for (day in listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")) Text(day, Modifier.weight(1f).padding(horizontal = 10.dp), color = colors.mutedForeground, style = type.caption.copy(fontWeight = FontWeight.Medium))
        }
        MonthDays.chunked(7).forEach { week ->
            HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.cardOutline)
            Row(Modifier.weight(1f).fillMaxWidth()) {
                week.forEachIndexed { at, (day, inMonth) ->
                    if (at > 0) Box(Modifier.width(Nadi2Layout.hairline).fillMaxHeight().background(colors.cardOutline))
                    Column(Modifier.weight(1f).fillMaxHeight().padding(4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        val today = inMonth && day == TODAY
                        Box(Modifier.size(22.dp).clip(CircleShape).background(if (today) colors.primary else Color.Transparent), contentAlignment = Alignment.Center) {
                            Text("$day", color = if (today) colors.primaryForeground else if (inMonth) colors.foreground else colors.faintForeground, style = type.caption.copy(fontWeight = if (today) FontWeight.SemiBold else FontWeight.Normal))
                        }
                        val tasks = if (inMonth) TaskItems.filter { it.day == day } else emptyList()
                        for (task in tasks) Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(colors.secondary).padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Dot(task.status.tint, 6.dp)
                            // A name alone on its day may take two lines.
                            Text(task.name, color = if (task.status === Done) colors.mutedForeground else colors.foreground, style = type.caption, maxLines = if (tasks.size == 1) 2 else 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

// An item

/** An open item at the window's right. Each value is changed where it stands. */
@Composable
private fun ItemPane() {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    @Composable
    fun Value(of: ColumnType, name: String, content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
        Nadi2Icon(of.icon, 14.dp, colors.mutedForeground)
        Line(name, type.control, colors.mutedForeground, Modifier.padding(start = 8.dp).width(102.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), content = content)
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = Nadi2Spacing.md, top = PanelTitleTop), verticalAlignment = Alignment.CenterVertically) {
            Line("Aina Rashid", type.title, colors.foreground, Modifier.weight(1f))
            Nadi2IconButton(Nadi2Icons.Ellipsis, "More", {}, tint = colors.mutedForeground, square = true)
            Nadi2IconButton(Nadi2Icons.X, "Close", {}, tint = colors.mutedForeground, iconSize = 17.dp, square = true)
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 14.dp)) {
            Value(ColumnType.CHOICE, "Status") {
                Chip("Talking", color = Tint.AMBER.color)
                Nadi2Icon(Nadi2Icons.ChevronDown, 12.dp, colors.mutedForeground)
            }
            Value(ColumnType.PHONE, "Phone") {
                Line(Aina.phone, type.control, colors.foreground, Modifier.weight(1f))
                SmallAction("Call", BoardIcons.Phone)
            }
            Value(ColumnType.EMAIL, "Email") {
                Line("aina@example.com", type.control, colors.foreground, Modifier.weight(1f))
                SmallAction("Email", Nadi2Icons.Mail)
            }
            Value(ColumnType.LINK, "Website") {
                Line("example.com", type.control, colors.foreground, Modifier.weight(1f))
                SmallAction("Open", Nadi2Icons.ArrowUpRight)
            }
            Value(ColumnType.DATE, "Next follow-up") { Line("Today", type.control, colors.foreground) }
            Value(ColumnType.NUMBER, "Value (RM)") {
                // The value being changed.
                Row(Modifier.weight(1f).height(28.dp).hairline(colors.ring, RoundedCornerShape(6.dp), 1.5.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("4,800", color = colors.foreground, style = type.control)
                    Caret(15.dp)
                }
            }
            Value(ColumnType.TEXT, "Notes") {}
            Text("Wants 200 gift boxes before the school holidays. Prefers a call after 3 pm.", Modifier.padding(start = 22.dp, bottom = 8.dp), color = colors.foreground, style = type.control)
        }
        HorizontalDivider(Modifier.padding(top = 10.dp), Nadi2Layout.hairline, colors.paneDivider)
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Text("Linked items", color = colors.foreground, style = type.control.copy(fontWeight = FontWeight.SemiBold))
            for (name in listOf("Send new quote to Aina", "Call box supplier")) LinkedItem(name)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            BotAvatar(Nadi.color, Nadi.id, 18.dp)
            Text("Added by Nadi on Fri, 8 Jan", color = colors.mutedForeground, style = type.caption)
        }
    }
}

@Composable
internal fun Caret(height: Dp) = Box(Modifier.padding(start = 1.dp).size(1.5.dp, height).background(Nadi2Theme.colors.link))

@Composable
private fun LinkedItem(name: String) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.inset)
    Row(
        Modifier.fillMaxWidth().clip(shape).hairline(colors.cardOutline, shape).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Nadi2Icon(Tasks.icon, 16.dp, colors.mutedForeground)
        Column(Modifier.weight(1f)) {
            Line(name, Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium), colors.foreground)
            Line(Tasks.name, Nadi2Theme.type.caption, colors.mutedForeground)
        }
        Nadi2Icon(Nadi2Icons.ChevronRight, 14.dp, colors.faintForeground)
    }
}

// Columns

/** The columns of a board, with the menu of what a new one can hold. */
@Composable
private fun EditColumns() {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val columns = listOf(
        "Name" to ColumnType.TEXT, "Status" to ColumnType.CHOICE, "Phone" to ColumnType.PHONE, "Email" to ColumnType.EMAIL, "Website" to ColumnType.LINK,
        "Next follow-up" to ColumnType.DATE, "Value (RM)" to ColumnType.NUMBER, "Notes" to ColumnType.TEXT,
    )
    Box {
        DialogSurface(width = 560.dp) {
            Text("Edit columns", color = colors.foreground, style = dialogTitleStyle)
            Text("Drag to change the order. Customers always starts with the name.", Modifier.padding(top = 2.dp, bottom = 12.dp), color = colors.mutedForeground, style = type.caption)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                columns.forEachIndexed { at, (name, of) ->
                    ColumnRow(name, of, fixed = at == 0)
                    if (of == ColumnType.CHOICE) Row(Modifier.padding(start = 26.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CustomerStatuses.forEach { Chip(it.name, color = it.tint.color) }
                        Nadi2Button("Add choice", {}, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, icon = Nadi2Icons.Plus, ink = colors.mutedForeground)
                    }
                }
                ColumnRow("Birthday", ColumnType.DATE, typing = true)
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Nadi2Button("Add column", {}, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Plus)
                Spacer(Modifier.weight(1f))
                Nadi2Button("Cancel", {}, variant = ButtonVariant.SECONDARY)
                Nadi2Button("Save", {})
            }
        }
        // Beside the new column's type.
        Column(Modifier.align(Alignment.BottomEnd).offset(x = 178.dp, y = (-52).dp).width(188.dp).menuSurface()) {
            for (of in ColumnType.entries) MenuChoice(of.icon, of.title, highlighted = of == ColumnType.DATE, checked = of == ColumnType.DATE) {}
        }
    }
}

@Composable
private fun ColumnRow(name: String, of: ColumnType, fixed: Boolean = false, typing: Boolean = false) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val shape = RoundedCornerShape(6.dp)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Nadi2Icon(BoardIcons.Grip, 16.dp, colors.faintForeground, Modifier.alpha(if (fixed) 0f else 1f))
        Row(Modifier.weight(1f).height(30.dp).hairline(if (typing) colors.ring else colors.input, shape, if (typing) 1.5.dp else 1.dp).padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, color = colors.foreground, style = type.control)
            if (typing) Caret(15.dp)
        }
        Row(
            Modifier.width(158.dp).height(30.dp).clip(shape).background(colors.secondary).padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Nadi2Icon(of.icon, 14.dp, colors.mutedForeground)
            Line(of.title, type.control, colors.foreground, Modifier.weight(1f))
            if (!fixed) Nadi2Icon(Nadi2Icons.ChevronDown, 12.dp, colors.mutedForeground)
        }
        Nadi2IconButton(Nadi2Icons.Trash2, "Delete column", {}, Modifier.alpha(if (fixed) 0f else 1f), tint = colors.mutedForeground, iconSize = 15.dp, square = true)
    }
}

// Asking a bot

@Composable
private fun AskBotCard(modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Column(modifier.width(330.dp).menuSurface().padding(11.dp)) {
        Text("Ask a bot about Customers", color = colors.foreground, style = type.control.copy(fontWeight = FontWeight.SemiBold))
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (bot in listOf(Nadi, Writer, Travel)) Row(
                Modifier.clip(CircleShape).background(if (bot === Nadi) colors.accent else Color.Transparent).hairline(if (bot === Nadi) Color.Transparent else colors.border, CircleShape)
                    .height(28.dp).padding(start = 5.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                BotAvatar(bot.color, bot.id, 18.dp)
                Text(bot.name, color = colors.foreground, style = type.caption.copy(fontWeight = FontWeight.Medium), maxLines = 1)
            }
        }
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (example in listOf("Who should I follow up with this week?", "Which customers are worth the most?", "Add a customer called Rahim")) Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.secondary).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(example, Modifier.weight(1f), color = colors.foreground, style = type.control)
                Nadi2Icon(Nadi2Icons.ArrowUpRight, 13.dp, colors.mutedForeground)
            }
        }
        Text("Opens the chat with the question filled in.", Modifier.padding(top = 10.dp).widthIn(max = 300.dp), color = colors.mutedForeground, style = type.caption)
    }
}
