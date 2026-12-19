package com.nadi2.client.ui.artifacts

import kotlinx.datetime.DayOfWeek
import platform.Foundation.NSCalendar

// Apple counts the days from Sunday, 1, to Saturday, 7.
internal actual fun localeFirstDayOfWeek(): DayOfWeek = DayOfWeek(((NSCalendar.autoupdatingCurrentCalendar.firstWeekday.toInt() + 5) % 7) + 1)
