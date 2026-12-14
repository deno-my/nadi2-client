@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.intl.Locale
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

private fun browserTime(tag: String, hour: Int, minute: Int): String =
    js("new Intl.DateTimeFormat(tag, { hour: 'numeric', minute: '2-digit', timeZone: 'UTC' }).format(new Date(Date.UTC(2026, 6, 15, hour, minute)))")

private fun browserDate(tag: String, year: Int, month: Int, day: Int, withYear: Boolean): String =
    js("new Intl.DateTimeFormat(tag, { day: 'numeric', month: 'short', year: withYear ? 'numeric' : undefined, timeZone: 'UTC' }).format(new Date(Date.UTC(year, month, day, 12)))")

private data class BrowserDateTimeFormat(val localeTag: String) : DateTimeFormat {
    override fun time(time: LocalTime): String = browserTime(localeTag, time.hour, time.minute)

    override fun date(date: LocalDate, withYear: Boolean): String = browserDate(localeTag, date.year, date.month.ordinal, date.day, withYear)
}

@Composable
internal actual fun rememberDateTimeFormat(language: String): DateTimeFormat =
    remember(language) { BrowserDateTimeFormat(formatLocaleTag(language, Locale.current.toLanguageTag())) }
