package com.nadi2.client.data.routines

import kotlin.test.Test
import kotlin.test.assertEquals

/** The cases of the web's `schedule.test.ts`, so a schedule reads the same in each app. */
class ScheduleTest {
    @Test
    fun presetsBecomeCronLines() {
        assertEquals("0 9 * * *", cronFromPreset(CronPreset(CronFreq.EVERY_DAY, time = "9:00 AM")))
        assertEquals("0 8 * * 1-5", cronFromPreset(CronPreset(CronFreq.WEEKDAYS, time = "8:00 AM")))
        assertEquals("0 9 * * 1", cronFromPreset(CronPreset(CronFreq.EVERY_WEEK, time = "9:00 AM")))
        assertEquals("0 12 1 * *", cronFromPreset(CronPreset(CronFreq.EVERY_MONTH, time = "12:00 PM")))
        assertEquals("0 * * * *", cronFromPreset(CronPreset(CronFreq.EVERY_HOUR)))
        assertEquals("0 0 * * *", cronFromPreset(CronPreset(CronFreq.EVERY_DAY, time = "12:00 AM")))
        assertEquals("0 15 * * *", cronFromPreset(CronPreset(CronFreq.EVERY_DAY, time = "3:00 PM")))
        assertEquals("*/15 * * * *", cronFromPreset(CronPreset(CronFreq.INTERVAL, n = 15, unit = CronUnit.MINUTES)))
        assertEquals("0 */2 * * *", cronFromPreset(CronPreset(CronFreq.INTERVAL, n = 2, unit = CronUnit.HOURS)))
        assertEquals("0 0 */3 * *", cronFromPreset(CronPreset(CronFreq.INTERVAL, n = 3, unit = CronUnit.DAYS)))
        assertEquals("0 10 15 * *", cronFromPreset(CronPreset(CronFreq.ADVANCED, cron = "0 10 15 * *")))
        assertEquals("*/3 * * * *", cronFromPreset(CronPreset(CronFreq.ADVANCED, cron = "")))
        assertEquals(ONCE_CRON, cronFromPreset(CronPreset(CronFreq.ADVANCED, cron = ONCE_CRON)))
    }

    @Test
    fun namedPresetsComeBackFromTheirLines() {
        val cases = listOf(
            CronPreset(CronFreq.EVERY_HOUR),
            CronPreset(CronFreq.EVERY_DAY, time = "6:00 PM"),
            CronPreset(CronFreq.WEEKDAYS, time = "7:00 AM"),
            CronPreset(CronFreq.EVERY_WEEK, time = "9:00 AM"),
            CronPreset(CronFreq.EVERY_MONTH, time = "12:00 PM"),
            CronPreset(CronFreq.INTERVAL, n = 10, unit = CronUnit.MINUTES),
            CronPreset(CronFreq.INTERVAL, n = 5, unit = CronUnit.HOURS),
            CronPreset(CronFreq.INTERVAL, n = 2, unit = CronUnit.DAYS),
            CronPreset(CronFreq.ADVANCED, cron = "0 10 15 * *"),
        )
        for (input in cases) {
            val parsed = presetFromCron(cronFromPreset(input))
            assertEquals(input.freq, parsed.freq, input.toString())
            if (input.freq == CronFreq.INTERVAL) assertEquals(input.n to input.unit, parsed.n to parsed.unit)
            if (scheduleUsesTime(input.freq)) assertEquals(input.time, parsed.time)
            if (input.freq == CronFreq.ADVANCED) assertEquals(input.cron, parsed.cron)
        }
    }

    @Test
    fun linesThePickerCannotHoldAreCustom() {
        for (cron in listOf("0 9 * * 0", "0 9 * 3 *", "0 * * * 1", "*/5 * * * 1", "0 9 * *", "30 14 15 * *", ONCE_CRON)) {
            assertEquals(CronPreset(CronFreq.ADVANCED, cron = cron), presetFromCron(cron), cron)
        }
    }

    @Test
    fun linesReadAsSentences() {
        val cases = mapOf(
            "0 9 * * 1" to "Every Monday at 9:00 AM",
            "0 8 * * 1-5" to "Weekdays at 8:00 AM",
            "*/15 * * * *" to "Every 15 minutes",
            ONCE_CRON to "One-time",
            "0 6 * * 0" to "Every Sunday at 6:00 AM",
            "0 6 * * 7" to "Every Sunday at 6:00 AM",
            "30 18 * * 2" to "Every Tuesday at 6:30 PM",
            " 0 0 * * 6 " to "Every Saturday at 12:00 AM",
            "0 6 * * *" to "Every day at 6:00 AM",
            "0 * * * *" to "Every hour",
            "0 9 1 * *" to "Monthly on the 1st at 9:00 AM",
            "0 6 1 * 0" to "Cron 0 6 1 * 0",
            "0 6 * * 6,0" to "Weekends at 6:00 AM",
            "0 9 * * 6,7" to "Weekends at 9:00 AM",
            "0 9 * * 1,3,5" to "Every Monday, Wednesday and Friday at 9:00 AM",
            "0 9 * * 0,3" to "Every Wednesday and Sunday at 9:00 AM",
            "0 9 * * 2-4" to "Tuesday to Thursday at 9:00 AM",
            "0 9 * * 5-7" to "Friday to Sunday at 9:00 AM",
            "0 9 * * 1-3,5" to "Every Monday, Tuesday, Wednesday and Friday at 9:00 AM",
            "0 8 * * 1,2,3,4,5" to "Weekdays at 8:00 AM",
            "0 8 * * 0-6" to "Every day at 8:00 AM",
            "0 11,17,23 * * *" to "Every day at 11:00 AM, 5:00 PM and 11:00 PM",
            "30 21,9,21 * * *" to "Every day at 9:30 AM and 9:30 PM",
            "0 9,17 * * 1-5" to "Weekdays at 9:00 AM and 5:00 PM",
            "*/1 * * * *" to "Every 1 minute",
            "0 */1 * * *" to "Every 1 hour",
            "0 0 */1 * *" to "Every 1 day",
            "0 9 15 * *" to "Monthly on the 15th at 9:00 AM",
            "0 9 2 * *" to "Monthly on the 2nd at 9:00 AM",
            "0 9 11 * *" to "Monthly on the 11th at 9:00 AM",
            "30 18 31 * *" to "Monthly on the 31st at 6:30 PM",
            "15 * * * *" to "Every hour at :15",
            "43 */2 * * *" to "Every 2 hours at :43",
            "0 */2 * * *" to "Every 2 hours",
            "30 */12 * * *" to "Every 12 hours at :30",
        )
        for ((cron, words) in cases) assertEquals(words, formatCron(cron), cron)
    }

    @Test
    fun malayReadsTheSameShapes() {
        assertEquals("Setiap hari pada 7:00 AM", formatCron("0 7 * * *", MalayCronLabels))
        assertEquals("Hari bekerja pada 8:00 AM", formatCron("0 8 * * 1-5", MalayCronLabels))
        assertEquals("Setiap 15 minit", formatCron("*/15 * * * *", MalayCronLabels))
    }

    @Test
    fun intervalStepsFitTheirField() {
        assertEquals(listOf(1, 2, 3, 5, 10, 15), cronIntervalAmounts(CronUnit.HOURS))
        assertEquals(listOf(1, 2, 3, 5, 7, 10, 15), cronIntervalAmounts(CronUnit.HOURS, current = 7))
        assertEquals(listOf(1, 2, 3, 5, 10, 15, 30, 45), cronIntervalAmounts(CronUnit.MINUTES, current = 90))
    }
}
