package com.nadi2.client.data.chats

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** How long a chat can be snoozed for: the same four choices as the other Nadi2 apps. */
enum class SnoozePreset {
    ONE_HOUR,
    THREE_HOURS,

    /** Tomorrow at 9:00. */
    TOMORROW,

    /** The next Monday at 9:00; on a Monday, the one after. */
    NEXT_WEEK,
    ;

    /** When a chat snoozed at [now] comes back, by the clock in [zone]. */
    fun wakeTime(now: Instant, zone: TimeZone): Instant {
        val today = now.toLocalDateTime(zone).date
        return when (this) {
            ONE_HOUR -> now + 1.hours
            THREE_HOURS -> now + 3.hours
            TOMORROW -> today.plus(1, DateTimeUnit.DAY).atTime(MORNING).toInstant(zone)
            NEXT_WEEK -> today.plus(8 - today.dayOfWeek.isoDayNumber, DateTimeUnit.DAY).atTime(MORNING).toInstant(zone)
        }
    }

    private companion object {
        val MORNING = LocalTime(9, 0)
    }
}
