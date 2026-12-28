package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime

/** The computer's settings for dates: its locale, and the clock and the week's first day when they are set apart from it. */
internal data class SystemDates(val localeTag: String, val hour24: Boolean?, val weekStart: DayOfWeek? = null) {
    val firstDayOfWeek: DayOfWeek get() = weekStart ?: DayOfWeek(WeekFields.of(Locale.forLanguageTag(localeTag)).firstDayOfWeek.value)
}

/** Java knows a Mac's locale but not its 24-hour switch or a region that differs from the language's, so a Mac is asked. */
internal fun systemDates(setting: (String) -> String? = ::macSetting, variable: (String) -> String? = ::linuxVariable): SystemDates {
    val (tag, hours) = appleLocale(setting("AppleLocale"))
    val hour24 = when {
        setting("AppleICUForce24HourTime") == "1" -> true
        setting("AppleICUForce12HourTime") == "1" -> false
        else -> hours
    }
    return SystemDates(tag ?: linuxDatesLocale(variable) ?: systemFormatLocale.toLanguageTag(), hour24, setting("AppleFirstWeekday")?.let(::appleWeekStart))
}

private fun linuxVariable(name: String): String? = if (System.getProperty("os.name").orEmpty().startsWith("Linux")) System.getenv(name) else null

/**
 * The locale a Linux computer writes dates in, `en_MY.UTF-8` as `en-MY`. The formats chosen in its settings are in
 * `LC_TIME`, but Java takes them from `LC_CTYPE`, which stays with the language. Null for one without a region, as `C`.
 */
private fun linuxDatesLocale(variable: (String) -> String?): String? {
    val value = listOf("LC_ALL", "LC_TIME", "LANG").firstNotNullOfOrNull { name -> variable(name)?.takeIf { it.isNotBlank() } } ?: return null
    val (language, region) = Regex("([A-Za-z]{2,3})_([A-Za-z]{2}|\\d{3})(?:[.@].*)?").matchEntire(value)?.destructured ?: return null
    return "${language.lowercase()}-${region.uppercase()}"
}

/** `{ gregorian = 2; }` as Monday: Apple counts the days from Sunday, 1, to Saturday, 7. */
private fun appleWeekStart(value: String): DayOfWeek? =
    Regex("gregorian\\s*=\\s*\"?([1-7])").find(value)?.let { DayOfWeek((it.groupValues[1].toInt() + 5) % 7 + 1) }

/** `en_US@rg=myzzzz` as `en-US-u-rg-myzzzz`, with the clock when the value names one (`hours=h23`). */
private fun appleLocale(value: String?): Pair<String?, Boolean?> {
    if (value.isNullOrBlank()) return null to null
    val keywords = value.substringAfter('@', "").split(';').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
    val tag = value.substringBefore('@').replace('_', '-') + keywords["rg"]?.let { "-u-rg-${it.lowercase()}" }.orEmpty()
    return tag to keywords["hours"]?.let { it == "h23" || it == "h24" }
}

internal data class JavaDateTimeFormat(val localeTag: String, val hour24: Boolean?) : DateTimeFormat {
    private val locale = Locale.forLanguageTag(localeTag)
    private val clock = pattern(when (hour24) { null -> "jm"; true -> "Hm"; false -> "hm" })
    private val day = pattern("MMMd")
    private val dayAndYear = pattern("yMMMd")

    private fun pattern(skeleton: String): DateTimeFormatter = DateTimeFormatter.ofLocalizedPattern(skeleton).localizedBy(locale)

    override fun time(time: LocalTime): String = clock.format(time.toJavaLocalTime())

    override fun date(date: LocalDate, withYear: Boolean): String = (if (withYear) dayAndYear else day).format(date.toJavaLocalDate())
}

private var lastRead: SystemDates? = null

/** The settings as last read, or read now. */
internal fun lastSystemDates(): SystemDates = lastRead ?: systemDates().also { lastRead = it }

@Composable
internal actual fun rememberDateTimeFormat(language: String): DateTimeFormat {
    var dates by remember { mutableStateOf(lastSystemDates()) }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) {
        if (focused) dates = withContext(Dispatchers.IO) { systemDates() }.also { lastRead = it }
    }
    return remember(dates, language) { JavaDateTimeFormat(formatLocaleTag(language, dates.localeTag), dates.hour24) }
}
