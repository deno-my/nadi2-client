package com.nadi2.client.ui.artifacts

import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.datetime.DayOfWeek

internal actual fun localeFirstDayOfWeek(): DayOfWeek = DayOfWeek(WeekFields.of(Locale.getDefault()).firstDayOfWeek.value)
