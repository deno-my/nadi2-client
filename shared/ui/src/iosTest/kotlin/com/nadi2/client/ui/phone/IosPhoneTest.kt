package com.nadi2.client.ui.phone

import com.nadi2.client.data.phone.EventTiming
import com.nadi2.client.ui.BotFace
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUUID

class IosPhoneTest {
    private val penang = TimeZone.of("Asia/Kuala_Lumpur")

    @Test
    fun anAllDayEventEndsTheDayAfterItsLastHoweverIosKeepsIt() {
        val from = Instant.parse("2026-12-28T16:00:00Z")
        // The 29th in Penang, as iOS gives it back, and with its end at midnight.
        assertEquals(LocalDate(2026, 12, 30), dayAfter(from, Instant.parse("2026-12-29T15:59:59Z"), penang))
        assertEquals(LocalDate(2026, 12, 30), dayAfter(from, Instant.parse("2026-12-29T16:00:00Z"), penang))
        assertEquals(LocalDate(2026, 12, 30), dayAfter(from, from, penang))
    }

    @Test
    fun aDateStartsInTheEventsOwnTimeZone() {
        val day = EventTiming(allDay = true, start = "2026-12-29", end = "2026-12-30", timeZone = "Asia/Kuala_Lumpur")
        assertEquals(Instant.parse("2026-12-28T16:00:00Z"), day.at(day.start))
        assertEquals(Instant.parse("2026-12-29T02:00:00Z"), day.copy(allDay = false).at("2026-12-29T02:00:00Z"))
    }

    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun whatTheWidgetsReadStaysOutOfBackupsEachTimeItIsWritten() {
        val file = NSTemporaryDirectory().trimEnd('/') + "/" + NSUUID().UUIDString
        try {
            repeat(2) { time ->
                assertTrue(writeOutOfBackups(byteArrayOf(time.toByte()), file))
                assertEquals<Any?>(true, NSURL.fileURLWithPath(file).resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), null)?.get(NSURLIsExcludedFromBackupKey))
            }
        } finally {
            NSFileManager.defaultManager.removeItemAtPath(file, null)
        }
    }

    @Test
    fun aBotIsDrawnAsAPictureForTheWidgets() {
        val png = BotFace("bot-a", "#2A92FE", logo = false).png(60)!!
        assertContentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47), png.copyOf(4))
        assertTrue(png.size > 200)
    }
}
