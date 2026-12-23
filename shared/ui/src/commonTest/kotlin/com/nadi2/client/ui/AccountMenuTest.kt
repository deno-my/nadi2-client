package com.nadi2.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class AccountMenuTest {
    @Test
    fun aResetIsATimeTodayADayThisWeekAndADateLater() {
        // A Wednesday.
        val now = Instant.parse("2026-12-23T10:00:00Z")
        fun text(at: String) = resetText(Instant.parse(at), now, ChatTimeLabels(), TimeZone.UTC)
        assertEquals("14:00", text("2026-12-23T14:00:00Z"))
        assertEquals("Thu", text("2026-12-24T03:00:00Z"))
        assertEquals("12 Jan", text("2027-01-12T00:00:00Z"))
    }
}
