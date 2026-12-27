package com.nadi2.client.ui.artifacts

import com.nadi2.client.ui.lastSystemDates
import kotlinx.datetime.DayOfWeek

internal actual fun localeFirstDayOfWeek(): DayOfWeek = lastSystemDates().firstDayOfWeek
