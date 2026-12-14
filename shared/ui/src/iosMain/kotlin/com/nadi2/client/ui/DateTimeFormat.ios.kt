package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.autoupdatingCurrentLocale
import platform.Foundation.localeIdentifier

internal data class AppleDateTimeFormat(val localeTag: String, val hour24: Boolean) : DateTimeFormat {
    private val calendar = NSCalendar(NSCalendarIdentifierGregorian)
    private val clock = formatter(if (hour24) "Hmm" else "hmma")
    private val day = formatter("MMMd")
    private val dayAndYear = formatter("yMMMd")

    private fun formatter(template: String) = NSDateFormatter().apply {
        locale = NSLocale(localeIdentifier = localeTag)
        calendar = this@AppleDateTimeFormat.calendar
        setLocalizedDateFormatFromTemplate(template)
    }

    private fun moment(fill: NSDateComponents.() -> Unit): NSDate = calendar.dateFromComponents(NSDateComponents().apply(fill)) ?: NSDate()

    // A fixed summer noon day, so no clock change hides the hour.
    override fun time(time: LocalTime): String =
        clock.stringFromDate(moment { year = 2026; month = 7; day = 15; hour = time.hour.toLong(); minute = time.minute.toLong() })

    override fun date(date: LocalDate, withYear: Boolean): String =
        (if (withYear) dayAndYear else day).stringFromDate(moment { year = date.year.toLong(); month = date.month.ordinal + 1L; day = date.day.toLong(); hour = 12 })
}

/** True when the phone shows the time on a 24-hour clock: its hour template then has no AM or PM. */
private fun phoneUses24Hours(locale: NSLocale): Boolean =
    'a' !in NSDateFormatter.dateFormatFromTemplate("j", 0u, locale).orEmpty()

@Composable
internal actual fun rememberDateTimeFormat(language: String): DateTimeFormat {
    val focused = LocalWindowInfo.current.isWindowFocused
    return remember(language, focused) {
        val phone = NSLocale.autoupdatingCurrentLocale
        val tag = phone.localeIdentifier.substringBefore('@').replace('_', '-')
        val region = Regex("rg=([A-Za-z]{2})").find(phone.localeIdentifier)?.groupValues?.get(1)
        AppleDateTimeFormat(formatLocaleTag(language, if (region == null) tag else "$tag-u-rg-${region.lowercase()}zzzz"), phoneUses24Hours(phone))
    }
}
