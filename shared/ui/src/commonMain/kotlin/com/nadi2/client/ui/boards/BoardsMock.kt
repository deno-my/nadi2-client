package com.nadi2.client.ui.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.icons.lucide
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme

/*
 * Mockups of Boards, for pictures only: nothing in the app opens these screens, the words are not
 * translated and the items are made up. BoardsMockMac.kt and BoardsMockPhone.kt draw the pages.
 */

/** Lucide icons Boards needs that the app does not have yet. */
internal object BoardIcons {
    val SquareKanban: ImageVector by lazy { lucide("SquareKanban", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z", "M8 7v7", "M12 7v4", "M16 7v9") }
    val Kanban: ImageVector by lazy { lucide("Kanban", "M5 3v14", "M12 3v8", "M19 3v18") }
    val Table: ImageVector by lazy { lucide("Table", "M3 9h18", "M9 3v18", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2Z") }
    val Phone: ImageVector by lazy { lucide("Phone", "M13.832 16.568a1 1 0 0 0 1.213-.303l.355-.465A2 2 0 0 1 17 15h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2A18 18 0 0 1 2 4a2 2 0 0 1 2-2h3a2 2 0 0 1 2 2v3a2 2 0 0 1-.8 1.6l-.468.351a1 1 0 0 0-.292 1.233 14 14 0 0 0 6.392 6.384") }
    val ListChecks: ImageVector by lazy { lucide("ListChecks", "M13 5h8", "M13 12h8", "M13 19h8", "m3 17 2 2 4-4", "m3 7 2 2 4-4") }
    val Receipt: ImageVector by lazy { lucide("Receipt", "M12 17V7", "M16 8h-6a2 2 0 0 0 0 4h4a2 2 0 0 1 0 4H8", "M4 3a1 1 0 0 1 1-1 1.3 1.3 0 0 1 .7.2l.933.6a1.3 1.3 0 0 0 1.4 0l.934-.6a1.3 1.3 0 0 1 1.4 0l.933.6a1.3 1.3 0 0 0 1.4 0l.933-.6a1.3 1.3 0 0 1 1.4 0l.934.6a1.3 1.3 0 0 0 1.4 0l.933-.6A1.3 1.3 0 0 1 19 2a1 1 0 0 1 1 1v18a1 1 0 0 1-1 1 1.3 1.3 0 0 1-.7-.2l-.933-.6a1.3 1.3 0 0 0-1.4 0l-.934.6a1.3 1.3 0 0 1-1.4 0l-.933-.6a1.3 1.3 0 0 0-1.4 0l-.933.6a1.3 1.3 0 0 1-1.4 0l-.934-.6a1.3 1.3 0 0 0-1.4 0l-.933.6a1.3 1.3 0 0 1-.7.2 1 1 0 0 1-1-1z") }
    val Grip: ImageVector by lazy { lucide("Grip", "M8 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0", "M8 5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0", "M8 19a1 1 0 1 0 2 0a1 1 0 1 0 -2 0", "M14 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0", "M14 5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0", "M14 19a1 1 0 1 0 2 0a1 1 0 1 0 -2 0") }
    val Letters: ImageVector by lazy { lucide("Letters", "M12 4v16", "M4 7V5a1 1 0 0 1 1-1h14a1 1 0 0 1 1 1v2", "M9 20h6") }
    val CircleDot: ImageVector by lazy { lucide("CircleDot", "M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0", "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0") }
    val Megaphone: ImageVector by lazy { lucide("Megaphone", "M11 6a13 13 0 0 0 8.4-2.8A1 1 0 0 1 21 4v12a1 1 0 0 1-1.6.8A13 13 0 0 0 11 14H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z", "M6 14a12 12 0 0 0 2.4 7.2 2 2 0 0 0 3.2-2.4A8 8 0 0 1 10 14", "M8 6v8") }
    val Truck: ImageVector by lazy { lucide("Truck", "M14 18V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v11a1 1 0 0 0 1 1h2", "M15 18H9", "M19 18h2a1 1 0 0 0 1-1v-3.65a1 1 0 0 0-.22-.624l-3.48-4.35A1 1 0 0 0 17.52 8H14", "M15 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0", "M5 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0") }
    val Delete: ImageVector by lazy { lucide("Delete", "M10 5a2 2 0 0 0-1.344.519l-6.328 5.74a1 1 0 0 0 0 1.481l6.328 5.741A2 2 0 0 0 10 19h10a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2z", "m12 9 6 6", "m18 9-6 6") }
    val Toggle: ImageVector by lazy { lucide("Toggle", "M12 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0", "M9 5h6a7 7 0 0 1 7 7v0a7 7 0 0 1 -7 7h-6a7 7 0 0 1 -7 -7v0a7 7 0 0 1 7 -7Z") }
}

/** A choice's colour, by what it says. */
internal enum class Tint { GREY, BLUE, AMBER, GREEN }

internal val Tint.color: Color
    @Composable get() = when (this) {
        Tint.GREY -> Nadi2Theme.colors.mutedForeground
        Tint.BLUE -> Nadi2Theme.colors.link
        Tint.AMBER -> Nadi2Theme.colors.warning
        Tint.GREEN -> Nadi2Theme.colors.success
    }

internal class MockChoice(val name: String, val tint: Tint)

internal class MockBot(val id: String, val name: String, val color: String)

internal val Nadi = MockBot("bot-nadi-225", "Nadi", "#FF781C")
internal val Writer = MockBot("bot-writer-13", "Writer", "#A27952")
internal val Travel = MockBot("bot-travel-154", "Travel planner", "#A97EFE")

internal class MockBoard(val name: String, val icon: ImageVector, val count: Int, val pinned: Boolean = false)

internal val Customers = MockBoard("Customers", Nadi2Icons.Users, 8, pinned = true)
internal val Tasks = MockBoard("Tasks", BoardIcons.ListChecks, 10, pinned = true)
internal val ContentPlan = MockBoard("Content plan", BoardIcons.Megaphone, 12)
internal val Expenses = MockBoard("Expenses", BoardIcons.Receipt, 8)
internal val Suppliers = MockBoard("Suppliers", BoardIcons.Truck, 5)
internal val AllBoards = listOf(Customers, Tasks, ContentPlan, Expenses, Suppliers)

internal val Lead = MockChoice("Lead", Tint.BLUE)
internal val Talking = MockChoice("Talking", Tint.AMBER)
internal val Won = MockChoice("Won", Tint.GREEN)
internal val Lost = MockChoice("Lost", Tint.GREY)
internal val CustomerStatuses = listOf(Lead, Talking, Won, Lost)

internal class MockCustomer(val name: String, val phone: String, val status: MockChoice, val next: String?, val value: String, val bot: MockBot? = null, val overdue: Boolean = false)

internal val Aina = MockCustomer("Aina Rashid", "012-000 0101", Talking, "Today", "4,800", Nadi)
internal val Kavitha = MockCustomer("Kavitha Nair", "012-000 0104", Lead, "Wed, 13 Jan", "2,400")
internal val CustomerItems = listOf(
    MockCustomer("Farid Hamzah", "012-000 0102", Lead, "Fri, 15 Jan", "1,200", Nadi),
    Kavitha,
    MockCustomer("Hafiz Osman", "012-000 0105", Lead, "Mon, 18 Jan", "900", Writer),
    Aina,
    MockCustomer("Siti Zulaikha", "012-000 0106", Talking, "Mon, 11 Jan", "3,500", overdue = true),
    MockCustomer("Tan Mei Ling", "012-000 0103", Won, "Thu, 28 Jan", "6,500"),
    MockCustomer("Jason Lim", "012-000 0107", Won, "Tue, 2 Feb", "8,200", Nadi),
    MockCustomer("Priya Raj", "012-000 0108", Lost, null, "1,500"),
)

internal val ToDo = MockChoice("To do", Tint.GREY)
internal val Doing = MockChoice("Doing", Tint.BLUE)
internal val Done = MockChoice("Done", Tint.GREEN)

/** [day] is in January 2027; the pictures are of Tuesday the 12th. */
internal class MockTask(val name: String, val status: MockChoice, val day: Int?, val due: String?, val bot: MockBot? = null)

internal const val TODAY = 12
internal val TaskItems = listOf(
    MockTask("File December receipts", Done, 6, "Wed, 6 Jan", Nadi),
    MockTask("Pay electricity bill", Done, 8, "Fri, 8 Jan"),
    MockTask("Send new quote to Aina", Doing, 12, "Today"),
    MockTask("Post new promo", Doing, 14, "Thu, 14 Jan", Writer),
    MockTask("Call box supplier", ToDo, 14, "Thu, 14 Jan"),
    MockTask("Order name cards", ToDo, 14, "Thu, 14 Jan"),
    MockTask("Renew shop licence", ToDo, 20, "Wed, 20 Jan", Nadi),
    MockTask("Book van for delivery", ToDo, 22, "Fri, 22 Jan"),
    MockTask("Count stock for the new year", ToDo, 26, "Tue, 26 Jan"),
    MockTask("Plan Ramadan opening hours", ToDo, null, null),
)

internal class MockExpense(val name: String, val category: String, val amount: String, val date: String, val by: String, val receipt: Boolean, val bot: MockBot? = null)

internal val ExpenseItems = listOf(
    MockExpense("Parking at the market", "Travel", "12.00", "Tue, 12 Jan", "Daniel", false),
    MockExpense("Printer ink", "Supplies", "135.00", "Mon, 11 Jan", "Farah", true, Nadi),
    MockExpense("Petrol", "Travel", "90.00", "Sat, 9 Jan", "Daniel", true),
    MockExpense("Packing boxes", "Supplies", "210.00", "Fri, 8 Jan", "Farah", true),
    MockExpense("Lunch with supplier", "Meals", "84.20", "Thu, 7 Jan", "Aina", false),
    MockExpense("Web address renewal", "Software", "65.00", "Wed, 6 Jan", "Farah", true, Nadi),
    MockExpense("Shop lights", "Shop", "126.50", "Tue, 5 Jan", "Daniel", true),
    MockExpense("Courier to Penang", "Delivery", "48.00", "Mon, 4 Jan", "Farah", true, Writer),
)

/** A ready-made board of the first visit, and what it comes with. */
internal class ReadyBoard(val name: String, val icon: ImageVector, val has: String, /** The cards under each status in its drawing; none where it has no status and opens on Table. */ val cards: List<Int>)

internal val ReadyBoards = listOf(
    ReadyBoard("Tasks", BoardIcons.ListChecks, "Status, due date, priority", listOf(3, 1, 2)),
    ReadyBoard("Customers", Nadi2Icons.Users, "Status, phone, follow-up, value", listOf(2, 3, 1)),
    ReadyBoard("Expenses", BoardIcons.Receipt, "Category, amount, date, receipt", emptyList()),
    ReadyBoard("Content plan", BoardIcons.Megaphone, "Status, publish date, channel", listOf(1, 2, 3)),
)

internal const val BOARDS_LINE = "Track tasks, customers or anything else with your bots."

internal enum class BoardView(val title: String, val icon: ImageVector) {
    KANBAN("Kanban", BoardIcons.Kanban),
    TABLE("Table", BoardIcons.Table),
    CALENDAR("Calendar", Nadi2Icons.Calendar),
    LIST("List", Nadi2Icons.ListView),
}

/** What a column can hold, in plain words. */
internal enum class ColumnType(val title: String, val icon: ImageVector) {
    TEXT("Text", BoardIcons.Letters),
    NUMBER("Number", Nadi2Icons.Hash),
    CHOICE("Choice", BoardIcons.CircleDot),
    CHOICES("Several choices", BoardIcons.ListChecks),
    YES_NO("Yes or no", BoardIcons.Toggle),
    DATE("Date", Nadi2Icons.Calendar),
    LINK("Link", Nadi2Icons.Link),
    EMAIL("Email", Nadi2Icons.Mail),
    PHONE("Phone", BoardIcons.Phone),
    LINKED("Linked board", BoardIcons.SquareKanban),
}

/** The views of a board as tabs, drawn as the Spaces' tabs are; [end] stands at the end of the row. */
@Composable
internal fun ViewTabs(selected: BoardView, modifier: Modifier = Modifier, end: @Composable RowScope.() -> Unit = {}) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Box(modifier.fillMaxWidth().height(if (desktop) 40.dp else Nadi2Layout.touchTarget)) {
        Row(Modifier.fillMaxWidth().fillMaxHeight().padding(start = if (desktop) 19.dp else 6.dp, end = if (desktop) 28.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
            for (view in BoardView.entries) {
                val on = view == selected
                val ink = if (on) colors.foreground else colors.mutedForeground
                Box(Modifier.fillMaxHeight()) {
                    Row(
                        Modifier.align(Alignment.Center).padding(horizontal = if (desktop) 9.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Nadi2Icon(view.icon, if (desktop) 15.dp else 17.dp, ink)
                        Text(view.title, color = ink, style = (if (desktop) Nadi2Theme.type.control else Nadi2Theme.type.secondary).copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1)
                    }
                    if (on) Spacer(
                        Modifier.matchParentSize().padding(horizontal = if (desktop) 9.dp else 10.dp).wrapContentHeight(Alignment.Bottom)
                            .height(2.dp).clip(RoundedCornerShape(2.dp)).background(colors.foreground),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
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

@Composable
internal fun AddedBy(bot: MockBot?, size: Dp) {
    if (bot != null) BotAvatar(bot.color, bot.id, size)
}

/** A date with its icon: red once it has passed. */
@Composable
internal fun DateLine(date: String, style: TextStyle, icon: Dp, overdue: Boolean = false) {
    val ink = if (overdue) Nadi2Theme.colors.destructive else if (date == "Today") Nadi2Theme.colors.foreground else Nadi2Theme.colors.mutedForeground
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Nadi2Icon(Nadi2Icons.Calendar, icon, ink)
        Line(date, style, ink)
    }
}

/** A customer on the Kanban. */
@Composable
internal fun CustomerCard(item: MockCustomer, modifier: Modifier = Modifier, selected: Boolean = false) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val type = Nadi2Theme.type
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.inset else Nadi2Radius.card)
    Column(
        modifier.fillMaxWidth().clip(shape).background(colors.glassFill)
            .hairline(if (selected) colors.ring else colors.cardOutline, shape, if (selected) 2.dp else 1.dp)
            .padding(if (desktop) 11.dp else 16.dp),
    ) {
        Line(item.name, type.body.copy(fontWeight = FontWeight.Medium), colors.foreground)
        Line("RM ${item.value}", type.secondary, colors.mutedForeground, Modifier.padding(top = 2.dp))
        Row(Modifier.fillMaxWidth().padding(top = if (desktop) 8.dp else 10.dp).height(if (desktop) 18.dp else 22.dp), verticalAlignment = Alignment.CenterVertically) {
            if (item.next != null) DateLine(item.next, if (desktop) type.caption else type.secondary, if (desktop) 12.dp else 15.dp, item.overdue) else Line("No follow-up", if (desktop) type.caption else type.secondary, colors.faintForeground)
            Spacer(Modifier.weight(1f))
            AddedBy(item.bot, if (desktop) 18.dp else 22.dp)
        }
    }
}

/** A quiet round-cornered button of an icon and a word, such as Call. */
@Composable
internal fun SmallAction(label: String, icon: ImageVector) {
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.clip(RoundedCornerShape(if (desktop) 6.dp else 10.dp)).background(Nadi2Theme.colors.secondary).clickable {}
            .height(if (desktop) 24.dp else 34.dp).padding(horizontal = if (desktop) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (desktop) 5.dp else 6.dp),
    ) {
        Nadi2Icon(icon, if (desktop) 12.dp else 15.dp, Nadi2Theme.colors.foreground)
        Text(label, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.controlSmall.copy(fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

/** A small drawing of what a ready-made board opens on: its Kanban, or a table where it has no status. */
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
