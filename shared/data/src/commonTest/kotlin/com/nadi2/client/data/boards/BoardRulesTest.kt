package com.nadi2.client.data.boards

import com.nadi2.client.api.Nadi2Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val KL = TimeZone.of("Asia/Kuala_Lumpur")
private val NEW_YORK = TimeZone.of("America/New_York")

private val STATUS = BoardColumn("status", "Status", ColumnType.CHOICE, choices = listOf(BoardChoice("lead", "Lead"), BoardChoice("won", "Won")))
private val CUSTOMERS = Board("c1", "Customers", columns = listOf(BoardColumn("name", "Name", ColumnType.TEXT, primary = true), STATUS, BoardColumn("next", "Follow-up", ColumnType.DATE), BoardColumn("value", "Value", ColumnType.NUMBER)))

private fun item(id: String, vararg values: Pair<String, String>, startsAt: String? = null, endsAt: String? = null) =
    BoardItem(id, "c1", JsonObject(values.associate { (key, value) -> key to JsonPrimitive(value) }), startsAt, endsAt)

class BoardRulesTest {
    @Test
    fun aBoardIsReadWithColumnsOfKindsTheAppDoesNotKnow() {
        val board = Nadi2Json.decodeFromString(
            Board.serializer(),
            """{"id":"c1","spaceId":"s1","name":"Customers","icon":null,"iconColor":null,"createdByBotId":"b1","createdByUserId":null,"memberUserId":null,"kind":null,
            "fields":[{"id":"name","name":"Name","type":"text","primary":true},{"id":"mood","name":"Mood","type":"rating"},{"id":"status","name":"Status","type":"select","options":[{"id":"lead","label":"Lead","color":"blue"}]}],
            "views":[{"id":"v","name":"Board","type":"board","groupByFieldId":"status"}],"archivedAt":null,"createdAt":"2027-01-01T00:00:00.000Z","updatedAt":"2027-01-01T00:00:00.000Z","recordCount":8,"pinned":true,"later":1}""",
        )
        assertEquals(8, board.count)
        assertEquals("name", board.nameColumn?.id)
        assertEquals("status", board.statusColumn?.id)
        assertNull(board.column("mood")?.type)
        assertEquals("rating", Nadi2Json.decodeFromString(Board.serializer(), Nadi2Json.encodeToString(Board.serializer(), board)).column("mood")?.typeName, "it is sent back as it came")
    }

    @Test
    fun anItemIsNamedByItsFirstColumnThenByAnyText() {
        val board = CUSTOMERS.copy(columns = CUSTOMERS.columns + BoardColumn("notes", "Notes", ColumnType.TEXT))
        assertEquals("Aina", item("1", "name" to " Aina ").title(board))
        assertEquals("From the fair", item("1", "name" to " ", "notes" to "From the fair").title(board))
        assertEquals(null, item("1", "status" to "lead").title(board))
    }

    @Test
    fun aViewShowsOnlyWhereTheBoardCanUseIt() {
        assertEquals(BoardView.entries, CUSTOMERS.viewsFor(emptyList()))
        val plain = Board("c2", "Notes", columns = listOf(BoardColumn("name", "Name", ColumnType.TEXT)))
        assertEquals(listOf(BoardView.TABLE, BoardView.LIST), plain.viewsFor(emptyList()))
        assertEquals(listOf(BoardView.TABLE, BoardView.CALENDAR, BoardView.LIST), plain.viewsFor(listOf(item("1", startsAt = "2027-01-12T01:00:00Z"))), "an item may have a time without a column for it")
        assertTrue(BoardView.CALENDAR in plain.copy(kind = "calendar").viewsFor(emptyList()))
    }

    @Test
    fun aBoardOpensOnItsKanbanOnlyWhenItHasAStatus() {
        assertEquals(BoardView.KANBAN, CUSTOMERS.firstView(phone = true))
        val expenses = CUSTOMERS.copy(columns = listOf(BoardColumn("category", "Category", ColumnType.CHOICE, choices = listOf(BoardChoice("travel", "Travel")))))
        assertEquals(BoardView.TABLE, expenses.firstView(phone = false))
        assertEquals(BoardView.LIST, expenses.firstView(phone = true))
        assertEquals(BoardView.KANBAN, expenses.copy(views = listOf(SavedView("board", type = "board"))).firstView(phone = false))
    }

    @Test
    fun itemsWithNoStatusOrAnOldOneStandLast() {
        val groups = CUSTOMERS.byStatus(listOf(item("1", "status" to "won"), item("2"), item("3", "status" to "Lead"), item("4", "status" to "gone")))
        assertEquals(listOf("Lead" to listOf("3"), "Won" to listOf("1"), null to listOf("2", "4")), groups.map { group -> group.choice?.label to group.items.map { it.id } })
        assertEquals(listOf("lead", "won"), CUSTOMERS.byStatus(emptyList()).map { it.choice?.id }, "no empty column for them")
    }

    @Test
    fun aDayIsReadAsWrittenAndATimeWhereThePersonIs() {
        assertEquals(LocalDate(2027, 1, 12), dayOf("2027-01-12", NEW_YORK))
        assertEquals(LocalDate(2027, 1, 12), dayOf("2027-01-12T23:30:00", NEW_YORK))
        assertEquals(LocalDate(2027, 1, 13), dayOf("2027-01-12T16:00:00.000Z", KL))
        assertEquals(LocalDate(2027, 1, 12), dayOf("2027-01-12T16:00:00.000Z", NEW_YORK))
        assertEquals(LocalTime(0, 0), timeOf("2027-01-12T16:00:00Z", KL))
        assertNull(timeOf("2027-01-12", KL))
        for (bad in listOf(null, "", "soon", "2027-02-30")) assertNull(dayOf(bad, KL), bad)
    }

    @Test
    fun savingADateAlsoPutsTheItemOnTheSpacesCalendar() {
        assertEquals(CalendarDates("2027-01-11T16:00:00Z", null, allDay = true), item("1").calendarDates("2027-01-12", KL))
        assertEquals(CalendarDates("2027-01-12T05:00:00Z", null, allDay = true), null.calendarDates("2027-01-12", NEW_YORK))
        assertEquals(CalendarDates("2027-01-12T01:30:00Z", null, allDay = false), item("1").calendarDates("2027-01-12T09:30:00", KL))
        assertEquals(CalendarDates(null, null, allDay = false), item("1", startsAt = "2027-01-11T16:00:00Z").calendarDates(null, KL))
    }

    @Test
    fun anEndMovesWithTheStartByCalendarDays() {
        // Three whole days in New York, moved over the night the clocks go forward (14 March 2027).
        val trip = item("1", startsAt = "2027-03-01T05:00:00Z", endsAt = "2027-03-04T05:00:00Z")
        assertEquals(CalendarDates("2027-03-13T05:00:00Z", "2027-03-16T04:00:00Z", allDay = true), trip.calendarDates("2027-03-13", NEW_YORK))
    }

    @Test
    fun theCalendarGoesByTheDateColumnAndThenByTheItemsOwnStart() {
        val from = LocalDate(2027, 1, 1)
        val to = LocalDate(2027, 1, 31)
        val both = item("1", "next" to "2027-01-15", startsAt = "2027-01-11T16:00:00Z", endsAt = "2027-01-14T16:00:00Z")
        val own = item("2", startsAt = "2027-01-11T16:00:00Z", endsAt = "2027-01-13T16:00:00Z")
        val none = item("3", "name" to "Someday")
        val days = CUSTOMERS.byDay(listOf(both, own, none), from, to, KL)
        assertEquals(mapOf(12 to listOf("2"), 13 to listOf("2"), 15 to listOf("1")), days.entries.sortedBy { it.key }.associate { it.key.day to it.value.map { i -> i.id } })
        assertEquals(listOf("3"), CUSTOMERS.withoutDate(listOf(both, own, none), KL).map { it.id })
    }

    @Test
    fun typedValuesAreSentAsTheirColumnTakesThem() {
        for ((typed, sent) in listOf("4,800" to "4800", "4.800,50" to "4800.5", "4800,5" to "4800.5", "-12" to "-12", "1 200" to "1200", "0.25" to "0.25")) {
            assertEquals(sent, (valueOf(ColumnType.NUMBER, typed) as JsonPrimitive).content, typed)
        }
        assertNull(valueOf(ColumnType.NUMBER, "about 5"))
        assertNull(valueOf(ColumnType.DATE, "next week"))
        assertEquals(JsonNull, valueOf(ColumnType.TEXT, "  "))
        assertEquals("""["a","b"]""", valueOf(ColumnType.CHOICES, "a, b, a").toString())
    }

    @Test
    fun numbersAreShownWithTheirThousandsParted() {
        fun shown(value: JsonPrimitive) = BoardItem("1", "c1", JsonObject(mapOf("value" to value))).number("value")
        assertEquals("4,800", shown(JsonPrimitive(4800)))
        assertEquals("-1,234,567.5", shown(JsonPrimitive(-1234567.5)))
        assertEquals("12,345,678", shown(JsonPrimitive(12345678.0)))
        assertEquals("900", shown(JsonPrimitive(900)))
        assertEquals("about 5", shown(JsonPrimitive("about 5")))
    }

    @Test
    fun numbersOfAColumnLineUp() {
        val amount = BoardColumn("n", "Amount (RM)", ColumnType.NUMBER)
        fun item(value: Double) = BoardItem("$value", "c1", JsonObject(mapOf("n" to JsonPrimitive(value))))
        val whole = listOf(item(12.0), item(4800.0))
        assertEquals(0, amount.decimals(whole))
        val cents = whole + item(84.2)
        assertEquals(2, amount.decimals(cents))
        assertEquals(listOf("12.00", "4,800.00", "84.20"), cents.map { it.number("n", 2) })
        assertEquals(1, BoardColumn("n", "Hours", ColumnType.NUMBER).decimals(cents))
        assertEquals("RM", amount.unit)
        assertEquals(null, BoardColumn("n", "Hours (a week)", ColumnType.NUMBER).unit)
    }

    @Test
    fun searchLooksAtWhatIsShown() {
        val aina = item("1", "name" to "Aina Rashid", "status" to "won")
        assertTrue(aina.matches("aina", CUSTOMERS))
        assertTrue(aina.matches("Won", CUSTOMERS))
        assertFalse(aina.matches("Farid", CUSTOMERS))
        assertTrue(aina.matches("  ", CUSTOMERS))
    }
}

class ColumnsDraftTest {
    private val draft = ColumnsDraft.of(CUSTOMERS)

    @Test
    fun aRenamedColumnKeepsItsId() {
        val renamed = draft.rename("next", " Call back ")
        assertEquals("Call back", renamed.toSave().first { it.id == "next" }.name)
        assertTrue(renamed.changed)
        assertFalse(draft.changed)
    }

    @Test
    fun theNameColumnStaysFirstAndText() {
        assertEquals(listOf("name", "value", "status", "next"), draft.move("value", 0).columns.map { it.id })
        assertEquals(draft, draft.move("name", 3))
        assertEquals(draft, draft.remove("name"))
        assertEquals(draft, draft.retype("name", ColumnType.DATE))
        val later = ColumnsDraft.of(CUSTOMERS.copy(columns = CUSTOMERS.columns.drop(1) + CUSTOMERS.columns.first()))
        assertEquals("name", later.columns.first().id)
    }

    /** The server keeps what items had in a column that was deleted, and under a choice. The app cannot see it, so no id comes twice. */
    @Test
    fun anAddedColumnOrChoiceNeverTakesAnIdItemsMayHaveValuesUnder() {
        val first = draft.add("", ColumnType.DATE)
        val saved = ColumnsDraft.of(CUSTOMERS.copy(columns = first.remove(first.columns.last().id).toSave()))
        assertNotEquals(first.columns.last().id, saved.add("", ColumnType.TEXT).columns.last().id)
        val choice = draft.addChoice("status", "")
        val gone = choice.columns[1].choices!!.last().id
        val without = ColumnsDraft.of(CUSTOMERS.copy(columns = choice.removeChoice("status", gone).columns))
        assertNotEquals(gone, without.addChoice("status", "").columns[1].choices!!.last().id)
    }

    @Test
    fun anAddedColumnsIdIsReadableAndFits() {
        assertTrue(Regex("next_step_[a-z0-9]{6}").matches(draft.add("Next step!").columns.last().id))
        assertTrue(Regex("column_[a-z0-9]{6}").matches(draft.add("价格").columns.last().id))
        assertTrue(draft.add("a".repeat(80)).columns.last().id.length <= 80)
    }

    @Test
    fun aKindIsKeptWithWhatItNeeds() {
        val choice = draft.retype("value", ColumnType.CHOICE)
        assertEquals(ColumnProblem.NO_CHOICES, choice.problem("value"))
        assertFalse(choice.ready)
        assertTrue(choice.addChoice("value", "Big").ready)
        assertNull(draft.retype("status", ColumnType.TEXT).columns[1].choices)
        assertEquals(ColumnProblem.NO_LINKED_BOARD, draft.retype("value", ColumnType.LINKED).problem("value"))
        assertNull(draft.retype("value", ColumnType.LINKED).linkTo("value", "c9").problem("value"))
        assertEquals(ColumnProblem.NO_NAME, draft.rename("value", "  ").problem("value"))
    }

    @Test
    fun choicesAreMovedAndNamed() {
        val moved = draft.moveChoice("status", "won", 0).renameChoice("status", "won", "Closed")
        assertEquals(listOf("won" to "Closed", "lead" to "Lead"), moved.columns[1].choices!!.map { it.id to it.label })
    }
}
