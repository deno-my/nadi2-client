package com.nadi2.client.ui.phone

import com.nadi2.client.ui.ChatTimeLabels
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/** The days "Read calendar events?" names are the days that are read. */
class CalendarPeriodTest {
    private fun days(from: String, to: String, zone: String = "UTC") =
        period(Instant.parse(from), Instant.parse(to), TimeZone.of(zone), ChatTimeLabels())

    @Test
    fun aMonthThatEndsAtMidnightEndsOnItsLastDay() {
        assertEquals("1 Dec 2026" to "31 Dec 2026", days("2026-12-01T00:00:00Z", "2027-01-01T00:00:00Z"))
    }

    @Test
    fun oneDayIsNamedOnce() {
        assertEquals("29 Dec 2026" to "29 Dec 2026", days("2026-12-29T00:00:00Z", "2026-12-30T00:00:00Z"))
        assertEquals("29 Dec 2026" to "29 Dec 2026", days("2026-12-29T09:00:00Z", "2026-12-29T17:00:00Z"))
    }

    @Test
    fun aDayReadInPartIsNamed() {
        assertEquals("1 Dec 2026" to "3 Dec 2026", days("2026-12-01T18:00:00Z", "2026-12-03T00:00:01Z"))
        assertEquals("1 Dec 2026" to "3 Dec 2026", days("2026-12-01T23:59:59Z", "2026-12-03T12:00:00Z"))
    }

    @Test
    fun eachEndHasItsYear() {
        assertEquals("28 Dec 2026" to "3 Jan 2027", days("2026-12-28T00:00:00Z", "2027-01-04T00:00:00Z"))
    }

    @Test
    fun theDaysAreThoseOfThePhone() {
        val from = "2026-11-30T16:00:00Z"
        val to = "2026-12-31T16:00:00Z"
        assertEquals("1 Dec 2026" to "31 Dec 2026", days(from, to, "Asia/Kuala_Lumpur"))
        assertEquals("30 Nov 2026" to "31 Dec 2026", days(from, to, "America/New_York"))
        // Midnight in UTC is eight in the morning in Kuala Lumpur, so the last day is read in part.
        assertEquals("1 Dec 2026" to "1 Jan 2027", days("2026-12-01T00:00:00Z", "2027-01-01T00:00:00Z", "Asia/Kuala_Lumpur"))
    }

    @Test
    fun aDayWhenTheClocksChangeIsOneDay() {
        // London has 23 hours on 29 March 2026 and 25 on 25 October.
        assertEquals("29 Mar 2026" to "29 Mar 2026", days("2026-03-29T00:00:00Z", "2026-03-29T23:00:00Z", "Europe/London"))
        assertEquals("25 Oct 2026" to "25 Oct 2026", days("2026-10-24T23:00:00Z", "2026-10-26T00:00:00Z", "Europe/London"))
        // In Santiago 6 September 2026 starts at one, as the clocks go forward at midnight.
        assertEquals("5 Sep 2026" to "5 Sep 2026", days("2026-09-05T04:00:00Z", "2026-09-06T04:00:00Z", "America/Santiago"))
        assertEquals("6 Sep 2026" to "6 Sep 2026", days("2026-09-06T04:00:00Z", "2026-09-07T03:00:00Z", "America/Santiago"))
    }
}
