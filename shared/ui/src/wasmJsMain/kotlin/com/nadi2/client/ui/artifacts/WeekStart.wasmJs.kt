package com.nadi2.client.ui.artifacts

import kotlinx.datetime.DayOfWeek

// The browser does not say on every engine, so the week starts on Monday, the ISO first day.
internal actual fun localeFirstDayOfWeek(): DayOfWeek = DayOfWeek.MONDAY
