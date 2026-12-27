package com.nadi2.client.ui

import com.nadi2.client.ui.artifacts.localeFirstDayOfWeek
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class DateTimeFormatJvmTest {
    private fun mac(vararg settings: Pair<String, String>) = systemDates(settings.toMap()::get)

    private fun written(dates: SystemDates, language: String = "en"): List<String> {
        val format = JavaDateTimeFormat(formatLocaleTag(language, dates.localeTag), dates.hour24)
        val day = LocalDate(2025, 12, 9)
        // Java puts a narrow no-break space before AM and PM.
        return listOf(format.time(LocalTime(16, 5)), format.date(day, withYear = false), format.date(day, withYear = true)).map { it.replace('\u202f', ' ') }
    }

    @Test
    fun anAmericanMac() = assertEquals(listOf("4:05 PM", "Dec 9", "Dec 9, 2025"), written(mac("AppleLocale" to "en_US")))

    @Test
    fun englishInTheMalaysiaRegion() = assertEquals(listOf("4:05 PM", "9 Dec", "9 Dec 2025"), written(mac("AppleLocale" to "en_US@rg=myzzzz")))

    @Test
    fun aBritishMacHasA24HourClock() = assertEquals(listOf("16:05", "9 Dec", "9 Dec 2025"), written(mac("AppleLocale" to "en_GB")))

    @Test
    fun the24HourSwitchWins() {
        assertEquals("16:05", written(mac("AppleLocale" to "en_US", "AppleICUForce24HourTime" to "1")).first())
        assertEquals("4:05 pm", written(mac("AppleLocale" to "en_GB", "AppleICUForce12HourTime" to "1")).first())
        assertEquals("16:05", written(mac("AppleLocale" to "en_US@hours=h23")).first())
    }

    @Test
    fun theWeekStartsAsTheMacsRegionAndSettingsSay() {
        assertEquals(DayOfWeek.SUNDAY, mac("AppleLocale" to "en_US").firstDayOfWeek)
        assertEquals(DayOfWeek.MONDAY, mac("AppleLocale" to "en_US@rg=myzzzz").firstDayOfWeek)
        assertEquals(DayOfWeek.SATURDAY, mac("AppleLocale" to "en_US@rg=myzzzz", "AppleFirstWeekday" to "{\n    gregorian = 7;\n}").firstDayOfWeek)
        withSystemDates("en-US-u-rg-myzzzz") { assertEquals(DayOfWeek.MONDAY, localeFirstDayOfWeek()) }
        withSystemDates("en-US") { assertEquals(DayOfWeek.SUNDAY, localeFirstDayOfWeek()) }
    }

    @Test
    fun theAppInMalay() {
        assertEquals(listOf("4:05 PTG", "9 Dis", "9 Dis 2025"), written(mac("AppleLocale" to "en_US@rg=myzzzz"), language = "ms"))
        assertEquals("16:05", written(mac("AppleLocale" to "en_US@rg=myzzzz", "AppleICUForce24HourTime" to "1"), language = "ms").first())
    }
}
