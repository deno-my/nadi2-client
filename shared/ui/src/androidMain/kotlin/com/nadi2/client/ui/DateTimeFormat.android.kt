package com.nadi2.client.ui

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime

private data class AndroidDateTimeFormat(val localeTag: String, val hour24: Boolean) : DateTimeFormat {
    private val locale = Locale.forLanguageTag(localeTag)
    private val clock = pattern(if (hour24) "Hm" else "hm")
    private val day = pattern("MMMd")
    private val dayAndYear = pattern("yMMMd")

    private fun pattern(skeleton: String): DateTimeFormatter = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

    override fun time(time: LocalTime): String = clock.format(time.toJavaLocalTime())

    override fun date(date: LocalDate, withYear: Boolean): String = (if (withYear) dayAndYear else day).format(date.toJavaLocalDate())
}

@Composable
internal actual fun rememberDateTimeFormat(language: String): DateTimeFormat {
    val context = LocalContext.current
    // The phone's own locale and its 24-hour switch, looked up again when the app comes back.
    val focused = LocalWindowInfo.current.isWindowFocused
    val system = remember(focused) { Resources.getSystem().configuration.locales[0].toLanguageTag() }
    val hour24 = remember(focused) { DateFormat.is24HourFormat(context) }
    return remember(language, system, hour24) { AndroidDateTimeFormat(formatLocaleTag(language, system), hour24) }
}
