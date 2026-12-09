package com.nadi2.client.ui

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class ChatTimeTest {
    private val zone = TimeZone.of("Asia/Kuala_Lumpur")

    // Wednesday 9 December 2026, 18:00 in Kuala Lumpur.
    private val now = Instant.parse("2026-12-09T10:00:00Z")

    private fun at(iso: String) = formatChatTime(Instant.parse(iso), now, zone)

    @Test
    fun todayShowsTheTime() {
        assertEquals("16:40", at("2026-12-09T08:40:00Z"))
        assertEquals("00:05", at("2026-12-08T16:05:00Z"))
    }

    @Test
    fun yesterdayIsNamed() {
        assertEquals("Yesterday", at("2026-12-08T15:59:00Z"))
    }

    @Test
    fun thisWeekShowsTheWeekday() {
        assertEquals("Mon", at("2026-12-07T04:00:00Z"))
        assertEquals("Thu", at("2026-12-03T04:00:00Z"))
    }

    @Test
    fun olderShowsTheDate() {
        assertEquals("2 Dec", at("2026-12-02T04:00:00Z"))
        assertEquals("30 Dec 2025", at("2025-12-30T04:00:00Z"))
    }

    @Test
    fun usesTheLocalDayNotUtc() {
        // 23:30 UTC on the 8th is already the 9th in Kuala Lumpur.
        assertEquals("07:30", at("2026-12-08T23:30:00Z"))
    }
}
