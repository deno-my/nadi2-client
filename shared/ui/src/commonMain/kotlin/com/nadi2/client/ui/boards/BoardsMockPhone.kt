package com.nadi2.client.ui.boards

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.ui.PhoneSettingsGroups
import com.nadi2.client.ui.PhoneSettingsRow
import com.nadi2.client.ui.SheetGap
import com.nadi2.client.ui.SheetPage
import com.nadi2.client.ui.artifacts.KindTile
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Chip
import com.nadi2.client.ui.components.GlassButton
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.SheetHandle
import com.nadi2.client.ui.components.SheetSurface
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The pictures of Boards on an iPhone. */
enum class BoardsPhonePicture { MENU, MENU_HIGHER, BOARDS, FIRST_VISIT, KANBAN, MOVE_TO, LIST, ITEM, NEW_ITEM, CALENDAR }

/** An iPhone's status bar, in points, over a page that fills the screen. */
private val StatusBar = 47.dp

/** An iPhone's screen of Boards, with sample items. It fills the screen and keeps clear of the bars by itself. */
@Composable
fun BoardsPhoneMock(picture: BoardsPhonePicture) {
    when (picture) {
        BoardsPhonePicture.MENU -> MenuPage(PhoneSettingsGroups, scrolled = true)
        // The same menu with the group of the person's own things first.
        BoardsPhonePicture.MENU_HIGHER -> MenuPage(PhoneSettingsGroups.sortedByDescending { PhoneSettingsRow.ARTIFACTS in it }, scrolled = false)
        BoardsPhonePicture.BOARDS -> Page { AllBoardsPage() }
        BoardsPhonePicture.FIRST_VISIT -> Page { FirstVisit() }
        BoardsPhonePicture.KANBAN -> Page { KanbanPage() }
        BoardsPhonePicture.MOVE_TO -> MoveTo()
        BoardsPhonePicture.LIST -> Page { ListPage() }
        BoardsPhonePicture.ITEM -> Page { ItemPage() }
        BoardsPhonePicture.NEW_ITEM -> {
            Page { KanbanPage() }
            NewItem()
        }
        BoardsPhonePicture.CALENDAR -> Page { CalendarPage() }
    }
}

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) =
    Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) { Column(Modifier.fillMaxSize().safeDrawingPadding(), content = content) }

// The menu

/** The app's menu, a sheet over the chat list, with Boards under Artifacts. */
@Composable
private fun MenuPage(groups: List<List<PhoneSettingsRow>>, scrolled: Boolean) {
    val colors = Nadi2Theme.colors
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Row(Modifier.fillMaxWidth().padding(top = StatusBar + Nadi2Spacing.xs, start = Nadi2Spacing.lg, end = Nadi2Spacing.lg)) {
            GlassButton({}) { PersonAvatar("Aina Rahman", 34.dp) }
            Spacer(Modifier.weight(1f))
            GlassButton(Nadi2Icons.Plus, "New", {}, iconSize = 24.dp)
        }
        Box(Modifier.fillMaxSize().background(colors.overlay))
        Column(Modifier.fillMaxSize().padding(top = StatusBar + SheetGap).clip(RoundedCornerShape(topStart = Nadi2Radius.sheet, topEnd = Nadi2Radius.sheet)).background(colors.background)) {
            SheetHandle()
            SheetPage("Settings", onBack = null, onClose = {}, scroll = remember { ScrollState(if (scrolled) 10_000 else 0) }) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.group)).background(colors.card).heightIn(min = 76.dp).padding(horizontal = Nadi2Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    PersonAvatar("Aina Rahman", 52.dp)
                    Column(Modifier.weight(1f)) {
                        Line("Aina Rahman", Nadi2Theme.type.body.copy(fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold), colors.foreground)
                        Line("aina@example.com", Nadi2Theme.type.secondary, colors.mutedForeground)
                    }
                    Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
                }
                for (group in groups) {
                    val titles = group.map { stringResource(it.title) }
                    SettingsSection(null) {
                        group.forEachIndexed { at, entry ->
                            row(titles[at], icon = entry.icon, trailing = SettingsTrailing.Chevron, onClick = {})
                            if (entry == PhoneSettingsRow.ARTIFACTS) row("Boards", icon = BoardIcons.SquareKanban, trailing = SettingsTrailing.Chevron, onClick = {})
                        }
                    }
                }
                Nadi2Button("Sign out", {}, Modifier.fillMaxWidth(), variant = ButtonVariant.SECONDARY, height = 50.dp)
            }
        }
    }
}

// All boards

@Composable
private fun PageTitle(title: String, detail: String? = null) = Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
    Text(title, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.largeTitle)
    if (detail != null) Text(detail, Modifier.padding(start = Nadi2Spacing.sm, bottom = 4.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
}

@Composable
private fun Back(to: String? = null) = Row(verticalAlignment = Alignment.CenterVertically) {
    Nadi2IconButton(Nadi2Icons.ChevronLeft, "Back", {}, iconSize = 26.dp)
    if (to != null) Text(to, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
}

/** Rows on one filled card, parted by lines that start at [inset]. */
@Composable
private fun <T> Group(items: List<T>, inset: Int, row: @Composable RowScope.(T) -> Unit) = Column(
    Modifier.padding(horizontal = Nadi2Spacing.lg).fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.group)).background(Nadi2Theme.colors.card),
) {
    items.forEachIndexed { at, item ->
        if (at > 0) HorizontalDivider(Modifier.padding(start = inset.dp), Nadi2Layout.hairline, Nadi2Theme.colors.border)
        Row(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) { row(item) }
    }
}

@Composable
private fun Label(text: String) = Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)

/** A board's icon on a tile that shows on a filled card. */
@Composable
private fun Tile(icon: ImageVector) = Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Nadi2Theme.colors.secondary), contentAlignment = Alignment.Center) {
    Nadi2Icon(icon, 20.dp, Nadi2Theme.colors.foreground)
}

@Composable
private fun AllBoardsPage() {
    val colors = Nadi2Theme.colors
    TopBar(leading = { Back() }, trailing = { Nadi2IconButton(Nadi2Icons.Plus, "New board", {}, iconSize = 24.dp) })
    PageTitle("Boards")
    SearchField(rememberTextFieldState(), Modifier.padding(horizontal = Nadi2Spacing.lg).padding(top = 4.dp), placeholder = "Search boards")
    for ((title, boards) in listOf("Pinned" to AllBoards.filter { it.pinned }, "All boards" to AllBoards.filter { !it.pinned })) {
        Label(title)
        Group(boards, inset = 68) { board ->
            Tile(board.icon)
            Column(Modifier.weight(1f)) {
                Line(board.name, Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), colors.foreground)
                Line("${board.count} items", Nadi2Theme.type.secondary, colors.mutedForeground)
            }
            Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
        }
    }
}

@Composable
private fun ColumnScope.FirstVisit() {
    val colors = Nadi2Theme.colors
    TopBar(leading = { Back() })
    PageTitle("Boards")
    Text(BOARDS_LINE, Modifier.padding(horizontal = 20.dp), color = colors.mutedForeground, style = Nadi2Theme.type.body)
    Label("Ready to use")
    Group(ReadyBoards, inset = 68) { ready ->
        Tile(ready.icon)
        Column(Modifier.weight(1f)) {
            Line(ready.name, Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), colors.foreground)
            Line(ready.has, Nadi2Theme.type.caption, colors.mutedForeground)
        }
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
    Label("Or make your own")
    Group(listOf(Triple("Blank board", "Start with a name and a status", Nadi2Icons.Plus), Triple("Ask a bot", "Say what you want to keep track of", Nadi2Icons.Bot)), inset = 68) { (name, line, icon) ->
        Tile(icon)
        Column(Modifier.weight(1f)) {
            Line(name, Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium), colors.foreground)
            Line(line, Nadi2Theme.type.caption, colors.mutedForeground)
        }
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
}

// An open board

@Composable
private fun BoardTop(board: MockBoard, view: BoardView) {
    TopBar(leading = { Back("Boards") }, trailing = {
        Nadi2IconButton(Nadi2Icons.Search, "Search ${board.name.lowercase()}", {})
        Nadi2IconButton(Nadi2Icons.Ellipsis, "More", {})
    })
    PageTitle(board.name, "${board.count} items")
    ViewTabs(view)
}

/** What can always be done on a board, in reach of the thumb. */
@Composable
private fun BoardBottom() = Row(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Nadi2Button("Ask a bot", {}, Modifier.weight(1f), variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Bot)
    Nadi2Button("New item", {}, Modifier.weight(1f), icon = Nadi2Icons.Plus)
}

@Composable
private fun ColumnScope.KanbanPage() {
    val colors = Nadi2Theme.colors
    BoardTop(Customers, BoardView.KANBAN)
    Row(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (status in CustomerStatuses) {
            val on = status === Lead
            Row(
                Modifier.clip(CircleShape).background(if (on) colors.primary else colors.secondary).height(36.dp).padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (!on) Dot(status.tint)
                Text(status.name, color = if (on) colors.primaryForeground else colors.foreground, style = Nadi2Theme.type.controlSmall.copy(fontWeight = FontWeight.Medium), maxLines = 1)
                Text("${CustomerItems.count { it.status === status }}", color = if (on) colors.primaryForeground.copy(alpha = 0.7f) else colors.mutedForeground, style = Nadi2Theme.type.controlSmall, maxLines = 1)
            }
        }
    }
    // The next status looks in at the edge, to say that a swipe leads there.
    Row(Modifier.weight(1f).wrapContentWidth(Alignment.Start, unbounded = true).padding(start = Nadi2Spacing.lg), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (status in listOf(Lead, Talking)) Column(Modifier.width(350.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (item in CustomerItems.filter { it.status === status }) CustomerCard(item)
            Row(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(Nadi2Radius.card)).hairline(colors.border, RoundedCornerShape(Nadi2Radius.card)),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                Nadi2Icon(Nadi2Icons.Plus, 16.dp, colors.mutedForeground)
                Text("Add to ${status.name}", color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            }
        }
    }
    BoardBottom()
}

/** The menu of a card pressed for long, at its Move to. */
@Composable
private fun MoveTo() {
    val density = LocalDensity.current
    val host = remember { MenuHost() }
    remember {
        val move = MenuItem("Move to", children = CustomerStatuses.map { MenuItem(it.name, checked = it === Lead) })
        val card = with(density) { Rect(16.dp.toPx(), 366.dp.toPx(), 366.dp.toPx(), 473.dp.toPx()) }
        host.open(MenuRequest("Kavitha Nair", listOf(move), card, preview = { CustomerCard(Kavitha) }, openAt = move))
    }
    CompositionLocalProvider(LocalMenuHost provides host) {
        Page { KanbanPage() }
        MenuLayer(host)
    }
}

@Composable
private fun TaskRow(task: MockTask, dated: Boolean) {
    val colors = Nadi2Theme.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Line(task.name, Nadi2Theme.type.body, colors.foreground, Modifier.weight(1f, fill = false))
                if (!dated) AddedBy(task.bot, 20.dp)
            }
            if (dated) Row(Modifier.padding(top = 2.dp).height(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                if (task.due != null) DateLine(task.due, Nadi2Theme.type.secondary, 14.dp) else Line("No due date", Nadi2Theme.type.secondary, colors.mutedForeground)
                AddedBy(task.bot, 18.dp)
            }
        }
        Chip(task.status.name, color = task.status.tint.color)
    }
}

@Composable
private fun TaskRows(tasks: List<MockTask>, modifier: Modifier = Modifier, dated: Boolean = true) = Column(modifier) {
    tasks.forEachIndexed { at, task ->
        if (at > 0) HorizontalDivider(Modifier.padding(start = 20.dp), Nadi2Layout.hairline, Nadi2Theme.colors.border)
        TaskRow(task, dated)
    }
}

@Composable
private fun ColumnScope.ListPage() {
    BoardTop(Tasks, BoardView.LIST)
    Box(Modifier.weight(1f).padding(top = 4.dp).clipToBounds()) { TaskRows(TaskItems.sortedBy { it.status === Done }, Modifier.wrapContentHeight(Alignment.Top, unbounded = true)) }
    BoardBottom()
}

@Composable
private fun ColumnScope.CalendarPage() {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val chosen = 14
    BoardTop(Tasks, BoardView.CALENDAR)
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = Nadi2Spacing.sm, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("January 2027", Modifier.weight(1f), color = colors.foreground, style = type.headline)
        Nadi2Button("Today", {}, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        Nadi2IconButton(Nadi2Icons.ChevronLeft, "Month before", {}, tint = colors.mutedForeground)
        Nadi2IconButton(Nadi2Icons.ChevronRight, "Next month", {}, tint = colors.mutedForeground)
    }
    Column(Modifier.padding(horizontal = Nadi2Spacing.md)) {
        Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
            for (day in listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")) Text(day, Modifier.weight(1f), color = colors.mutedForeground, style = type.footnote.copy(fontWeight = FontWeight.Medium), textAlign = TextAlign.Center)
        }
        for (week in MonthDays.chunked(7)) Row(Modifier.fillMaxWidth()) {
            for ((day, inMonth) in week) Column(Modifier.weight(1f).height(48.dp).padding(top = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val on = inMonth && day == chosen
                val today = inMonth && day == TODAY
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(if (on) colors.primary else Color.Transparent)
                        .then(if (today) Modifier.hairline(colors.foreground, CircleShape, 1.5.dp) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("$day", color = if (on) colors.primaryForeground else if (inMonth) colors.foreground else colors.faintForeground, style = type.body.copy(fontWeight = if (on || today) FontWeight.SemiBold else FontWeight.Normal))
                }
                Row(Modifier.padding(top = 3.dp).height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (inMonth) for (task in TaskItems.filter { it.day == day }) Dot(task.status.tint, 6.dp)
                }
            }
        }
    }
    HorizontalDivider(Modifier.padding(top = 6.dp), Nadi2Layout.hairline, colors.border)
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Thursday, 14 January", Modifier.weight(1f), color = colors.foreground, style = type.body.copy(fontWeight = FontWeight.SemiBold))
        Text("3 items", color = colors.mutedForeground, style = type.secondary)
    }
    TaskRows(TaskItems.filter { it.day == chosen }, Modifier.weight(1f).padding(top = 4.dp), dated = false)
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("1 item without a date", Modifier.weight(1f), color = colors.mutedForeground, style = type.secondary)
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
    BoardBottom()
}

// An item

@Composable
private fun ItemPage() {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    TopBar(leading = { Back("Customers") }, trailing = { Nadi2IconButton(Nadi2Icons.Ellipsis, "More", {}) })
    PageTitle("Aina Rashid")
    Spacer(Modifier.height(8.dp))
    val details = listOf(ColumnType.CHOICE to "Status", ColumnType.PHONE to "Phone", ColumnType.EMAIL to "Email", ColumnType.LINK to "Website", ColumnType.DATE to "Next follow-up", ColumnType.NUMBER to "Value (RM)")
    Group(details, inset = 50) { (of, name) ->
        Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
            Nadi2Icon(of.icon, 20.dp, colors.mutedForeground)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                val value = when (of) {
                    ColumnType.PHONE -> Aina.phone
                    ColumnType.EMAIL -> "aina@example.com"
                    ColumnType.LINK -> "example.com"
                    else -> null
                }
                if (value == null) Line(name, type.body, colors.foreground) else {
                    Line(name, type.caption, colors.mutedForeground)
                    Line(value, type.body, colors.foreground)
                }
            }
            when (of) {
                ColumnType.CHOICE -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("Talking", color = Tint.AMBER.color)
                    Nadi2Icon(Nadi2Icons.ChevronDown, 14.dp, colors.faintForeground)
                }
                ColumnType.PHONE -> SmallAction("Call", BoardIcons.Phone)
                ColumnType.EMAIL -> SmallAction("Email", Nadi2Icons.Mail)
                ColumnType.LINK -> SmallAction("Open", Nadi2Icons.ArrowUpRight)
                ColumnType.DATE -> Text("Today", color = colors.foreground, style = type.body)
                else -> Text("4,800", color = colors.foreground, style = type.body)
            }
        }
    }
    Label("Notes")
    Group(listOf("Wants 200 gift boxes before the school holidays. Prefers a call after 3 pm."), inset = 0) { Text(it, color = colors.foreground, style = type.secondary.copy(lineHeight = 20.sp)) }
    Label("Linked items")
    Group(listOf("Send new quote to Aina", "Call box supplier"), inset = 48) { name ->
        Nadi2Icon(Tasks.icon, 20.dp, colors.mutedForeground)
        Line(name, type.body, colors.foreground, Modifier.weight(1f))
        Text("Tasks", color = colors.mutedForeground, style = type.secondary)
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        BotAvatar(Nadi.color, Nadi.id, 20.dp)
        Text("Added by Nadi on Fri, 8 Jan", color = colors.mutedForeground, style = type.caption)
    }
}

/** A new item: its name, then the details that can be given now or later. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewItem() {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Column(Modifier.fillMaxSize().background(colors.overlay), verticalArrangement = Arrangement.Bottom) {
        SheetSurface {
            Box(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = Nadi2Spacing.sm)) {
                Nadi2Button("Cancel", {}, Modifier.align(Alignment.CenterStart), variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
                Text("New item", Modifier.align(Alignment.Center), color = colors.foreground, style = type.body.copy(fontWeight = FontWeight.SemiBold))
                Nadi2Button("Add", {}, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp), size = ButtonSize.SMALL, pill = true)
            }
            Column(Modifier.padding(horizontal = Nadi2Spacing.lg).padding(top = 6.dp, bottom = 16.dp)) {
                Text("Name", Modifier.padding(start = 4.dp, bottom = 6.dp), color = colors.mutedForeground, style = type.caption)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.card)).background(colors.muted).hairline(colors.link, RoundedCornerShape(Nadi2Radius.card), 1.5.dp).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Rahim Yusof", color = colors.foreground, style = type.body)
                    Caret(21.dp)
                }
                Text("Optional", Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp), color = colors.mutedForeground, style = type.caption)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    @Composable
                    fun Option(label: String, content: @Composable () -> Unit) = Row(
                        Modifier.clip(CircleShape).background(colors.secondary).height(36.dp).padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        content()
                        Text(label, color = colors.foreground, style = type.controlSmall, maxLines = 1)
                    }
                    Option("Lead") { Dot(Tint.BLUE) }
                    for (of in listOf("Phone" to ColumnType.PHONE, "Email" to ColumnType.EMAIL, "Next follow-up" to ColumnType.DATE, "Value (RM)" to ColumnType.NUMBER, "Notes" to ColumnType.TEXT)) {
                        Option(of.first) { Nadi2Icon(of.second.icon, 15.dp, colors.mutedForeground) }
                    }
                }
            }
        }
        Keyboard()
    }
}

/** An iPhone's keyboard, which a picture has none of. */
@Composable
private fun Keyboard() {
    val dark = Nadi2Theme.colors.isDark
    val key = if (dark) Color(0xFF6B6B6D) else Color.White
    val other = if (dark) Color(0xFF47474A) else Color(0xFFABB0BA)
    val ink = if (dark) Color.White else Color.Black
    @Composable
    fun RowScope.Key(label: String, weight: Float = 1f, fill: Color = key, icon: ImageVector? = null) = Box(Modifier.weight(weight).height(42.dp).clip(RoundedCornerShape(5.dp)).background(fill), contentAlignment = Alignment.Center) {
        if (icon != null) Nadi2Icon(icon, 20.dp, ink) else Text(label, color = ink, fontSize = if (label.length > 1) 16.sp else 22.sp, maxLines = 1)
    }
    Column(Modifier.fillMaxWidth().background(if (dark) Color(0xFF2B2B2D) else Color(0xFFD1D4DB)).padding(start = 3.dp, end = 3.dp, top = 8.dp, bottom = 58.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { "qwertyuiop".forEach { Key("$it") } }
        Row(Modifier.padding(horizontal = 19.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { "asdfghjkl".forEach { Key("$it") } }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Key("", 1.4f, other, Nadi2Icons.ArrowUp)
            "zxcvbnm".forEach { Key("$it") }
            Key("", 1.4f, other, BoardIcons.Delete)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Key("123", 2.5f, other)
            Key("space", 5.2f)
            Key("add", 2.5f, other)
        }
    }
}
