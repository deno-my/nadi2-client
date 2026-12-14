package com.nadi2.client.ui

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class DateTimeFormatIosTest {
    private fun written(tag: String, hour24: Boolean): List<String> {
        val format = AppleDateTimeFormat(tag, hour24)
        val day = LocalDate(2025, 12, 9)
        return listOf(format.time(LocalTime(16, 5)), format.date(day, withYear = false), format.date(day, withYear = true)).map { it.replace(' ', ' ') }
    }

    @Test
    fun theClockAndTheOrderOfTheDateFollowTheRegionAndTheSwitch() {
        assertEquals(listOf("4:05 PM", "Dec 9", "Dec 9, 2025"), written("en-US", hour24 = false))
        assertEquals(listOf("16:05", "9 Dec", "9 Dec 2025"), written("en-GB", hour24 = true))
        assertEquals("16:05", written("en-US", hour24 = true).first())
        assertEquals(listOf("16:05", "9 Dis", "9 Dis 2025"), written("ms-MY", hour24 = true))
        assertEquals("9 Dec", written("en-US-u-rg-myzzzz", hour24 = false)[1])
    }
}
