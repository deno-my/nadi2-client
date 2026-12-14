package com.nadi2.client.ui

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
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
        assertEquals("Monday", at("2026-12-07T04:00:00Z"))
        assertEquals("Thursday", at("2026-12-03T04:00:00Z"))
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

    @Test
    fun weekdaysCoverTheLastSixDaysOnly() {
        // Six days before Wednesday the 9th is Thursday the 3rd; the 2nd is seven days back.
        assertEquals("Thursday", at("2026-12-02T16:00:00Z")) // 00:00 on the 3rd in Kuala Lumpur
        assertEquals("2 Dec", at("2026-12-02T15:59:00Z")) // 23:59 on the 2nd
        assertEquals("Friday", at("2026-12-04T04:00:00Z"))
        assertEquals("Saturday", at("2026-12-05T04:00:00Z"))
        assertEquals("Sunday", at("2026-12-06T04:00:00Z"))
    }

    @Test
    fun midnightSplitsTodayFromYesterday() {
        assertEquals("00:00", at("2026-12-08T16:00:00Z"))
        assertEquals("Yesterday", at("2026-12-07T16:00:00Z")) // 00:00 on the 8th
        assertEquals("Monday", at("2026-12-07T15:59:00Z")) // 23:59 on the 7th
    }

    @Test
    fun theYearIsAddedOnlyForEarlierYears() {
        assertEquals("1 Jan", at("2026-01-01T04:00:00Z"))
        assertEquals("31 Dec 2025", at("2025-12-31T04:00:00Z"))
    }

    @Test
    fun weekdaysAndYesterdayCrossTheNewYear() {
        // Saturday 2 January 2027, 12:00 in Kuala Lumpur.
        val newYear = Instant.parse("2027-01-02T04:00:00Z")
        assertEquals("Yesterday", formatChatTime(Instant.parse("2027-01-01T04:00:00Z"), newYear, zone))
        assertEquals("Thursday", formatChatTime(Instant.parse("2026-12-31T04:00:00Z"), newYear, zone))
        assertEquals("Sunday", formatChatTime(Instant.parse("2026-12-27T04:00:00Z"), newYear, zone))
        assertEquals("26 Dec 2026", formatChatTime(Instant.parse("2026-12-26T04:00:00Z"), newYear, zone))
    }

    @Test
    fun theSameMomentFollowsTheTimeZone() {
        val newYork = TimeZone.of("America/New_York")
        // 03:00 UTC on the 9th is 11:00 on the 9th in Kuala Lumpur but 22:00 on the 8th in New York,
        // where "now" (05:00 on the 9th) makes it yesterday.
        val time = Instant.parse("2026-12-09T03:00:00Z")
        assertEquals("11:00", formatChatTime(time, now, zone))
        assertEquals("Yesterday", formatChatTime(time, now, newYork))
    }

    @Test
    fun takesTheLanguagesWords() {
        val malay = ChatTimeLabels(
            today = "Hari ini",
            yesterday = "Semalam",
            weekdays = listOf("Isnin", "Selasa", "Rabu", "Khamis", "Jumaat", "Sabtu", "Ahad"),
            months = listOf("Jan", "Feb", "Mac", "Apr", "Mei", "Jun", "Jul", "Ogo", "Sep", "Okt", "Nov", "Dis"),
        )
        fun ms(iso: String) = formatChatTime(Instant.parse(iso), now, zone, malay)
        assertEquals("16:40", ms("2026-12-09T08:40:00Z"))
        assertEquals("Semalam", ms("2026-12-08T15:59:00Z"))
        assertEquals("Isnin", ms("2026-12-07T04:00:00Z"))
        assertEquals("Ahad", ms("2026-12-06T04:00:00Z"))
        assertEquals("2 Dis", ms("2026-12-02T04:00:00Z"))
        assertEquals("30 Ogo 2025", ms("2025-08-30T04:00:00Z"))
    }

    @Test
    fun shortLabelListsFallBackToEnglish() {
        // On the web the string arrays load after the first frame and start empty.
        val loading = ChatTimeLabels(today = "", yesterday = "", weekdays = emptyList(), months = emptyList())
        assertEquals("Monday", formatChatTime(Instant.parse("2026-12-07T04:00:00Z"), now, zone, loading))
        assertEquals("2 Dec", formatChatTime(Instant.parse("2026-12-02T04:00:00Z"), now, zone, loading))
    }

    @Test
    fun aTimeAheadOfTheClockDoesNotBecomeAWeekday() {
        assertEquals("19:30", at("2026-12-09T11:30:00Z"))
        assertEquals("10 Dec", at("2026-12-10T04:00:00Z"))
    }

    @Test
    fun wakeTimesSayTheDayOnlyWhenItIsNotToday() {
        val now = Instant.parse("2026-12-11T01:41:00Z")
        val kl = TimeZone.of("UTC+8")
        fun wake(at: String) = formatWakeTime(Instant.parse(at), now, kl)
        assertEquals("10:41", wake("2026-12-11T02:41:00Z"))
        assertEquals("Sat 09:00", wake("2026-12-12T01:00:00Z"))
        assertEquals("Thu 09:05", wake("2026-12-17T01:05:00Z"))
        assertEquals("18 Dec 09:00", wake("2026-12-18T01:00:00Z"))
    }

    /** A device set to a 12-hour clock and dates with the month first. */
    private val american = ChatTimeLabels(
        format = object : DateTimeFormat {
            override fun time(time: LocalTime) = "${(time.hour + 11) % 12 + 1}:${time.minute.toString().padStart(2, '0')} ${if (time.hour < 12) "AM" else "PM"}"
            override fun date(date: LocalDate, withYear: Boolean) = "${date.month.name.take(3)} ${date.day}" + if (withYear) ", ${date.year}" else ""
        },
    )

    @Test
    fun everyTimeFollowsTheDevicesFormat() {
        fun list(iso: String) = formatChatTime(Instant.parse(iso), now, zone, american)
        assertEquals("4:40 PM", list("2026-12-09T08:40:00Z"))
        assertEquals("DEC 2", list("2026-12-02T04:00:00Z"))
        assertEquals("DEC 30, 2025", list("2025-12-30T04:00:00Z"))
        fun header(iso: String) = formatDateSeparator(Instant.parse(iso), now, zone, american)
        assertEquals("Today 4:40 PM", header("2026-12-09T08:40:00Z"))
        assertEquals("Yesterday 11:59 PM", header("2026-12-08T15:59:00Z"))
        assertEquals("DEC 30, 2025 12:00 PM", header("2025-12-30T04:00:00Z"))
        fun wake(iso: String) = formatWakeTime(Instant.parse(iso), now, zone, american)
        assertEquals("Thu 9:00 AM", wake("2026-12-10T01:00:00Z"))
        assertEquals("DEC 18 9:00 AM", wake("2026-12-18T01:00:00Z"))
    }

    /** As on an iPhone or Mac: the app's language with the device's region and its own settings. */
    @Test
    fun theFormatsLocaleIsTheAppsLanguageInTheDevicesRegion() {
        assertEquals("en-US-u-rg-myzzzz", formatLocaleTag("en", "en-US-u-rg-myzzzz"))
        assertEquals("ms-MY", formatLocaleTag("ms", "en-US-u-rg-myzzzz"))
        assertEquals("ms-US", formatLocaleTag("ms", "en-US"))
        assertEquals("en-FR", formatLocaleTag("en", "fr-FR"))
        assertEquals("en-CN", formatLocaleTag("en", "zh-Hans-CN"))
        assertEquals("en", formatLocaleTag("en", "fr"))
        assertEquals("ms", formatLocaleTag("ms", null))
    }
}
