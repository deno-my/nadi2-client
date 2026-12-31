package com.nadi2.client.ui.boards

import com.nadi2.client.data.boards.BoardChoice
import com.nadi2.client.data.boards.ColumnType
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.RailTopItems
import com.nadi2.client.ui.icons.Nadi2Icons
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class BoardRulesUiTest {
    @Test
    fun onlyLinksThatAreSafeToOpenAreOpened() {
        assertEquals("https://example.com/a?b=1", linkOf(ColumnType.LINK, " https://example.com/a?b=1 "))
        assertEquals("https://example.com", linkOf(ColumnType.LINK, "example.com"))
        for (other in listOf("javascript:alert(1)", "file:///etc/passwd", "nadi2://chat", "data:text/html,x", "notes", "", "https://a b")) assertNull(linkOf(ColumnType.LINK, other), other)
        assertEquals("mailto:aina@example.com", linkOf(ColumnType.EMAIL, "aina@example.com"))
        assertNull(linkOf(ColumnType.EMAIL, "aina"))
        assertEquals("tel:0120000101", linkOf(ColumnType.PHONE, "012-000 0101"))
        assertNull(linkOf(ColumnType.PHONE, "ask Aina"))
        assertNull(linkOf(ColumnType.TEXT, "https://example.com"))
    }

    @Test
    fun aMonthIsWholeWeeksFromTheDevicesFirstDay() {
        val january = LocalDate(2027, 1, 1)
        val monday = monthWeeks(january, DayOfWeek.MONDAY)
        assertEquals(LocalDate(2026, 12, 28), monday.first().first())
        assertEquals(LocalDate(2027, 1, 31), monday.last().last())
        assertEquals(LocalDate(2026, 12, 27), monthWeeks(january, DayOfWeek.SUNDAY).first().first())
        assertEquals(4, monthWeeks(LocalDate(2027, 2, 1), DayOfWeek.MONDAY).size)
    }

    @Test
    fun aNewDayKeepsTheTimeADateHad() {
        val zone = TimeZone.of("Asia/Kuala_Lumpur")
        val day = LocalDate(2027, 1, 14)
        assertEquals("2027-01-14", dateToSave(day, "", zone))
        assertEquals("2027-01-14", dateToSave(day, "2027-01-12", zone))
        assertEquals("2027-01-14T07:00:00Z", dateToSave(day, "2027-01-12T07:00:00.000Z", zone))
    }

    @Test
    fun aChoiceHasItsOwnColourOrTheOneItsNameTells() {
        assertEquals(Tint.BLUE, tintOf(BoardChoice("a", "A", "blue"), null, isStatus = false))
        assertEquals(Tint.GREEN, tintOf(BoardChoice("done", "Done"), null, isStatus = true))
        assertEquals(Tint.GREY, tintOf(BoardChoice("done", "Done"), null, isStatus = false))
        assertEquals(Tint.GREY, tintOf(null, null, isStatus = true))
    }

    @Test
    fun aBoardWithoutAnIconOfItsOwnHasTheOneOfBoards() {
        assertEquals(Nadi2Icons.ClipboardList, RailTopItems.single { it.destination == Destination.BOARDS }.icon)
        for (unknown in listOf(null, "", "rocket")) assertEquals(Nadi2Icons.ClipboardList, boardIcon(unknown), unknown)
        assertEquals(Nadi2Icons.SquareKanban, boardIcon("square-kanban"))
        assertEquals(Nadi2Icons.Users, boardIcon("users"))
    }
}
