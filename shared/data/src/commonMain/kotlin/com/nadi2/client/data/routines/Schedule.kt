package com.nadi2.client.data.routines

/*
 * A routine's schedule: the editor's presets and the words a cron line reads as. A port of the
 * web's `packages/core/src/routines/schedule.ts`, so a schedule reads the same in every app.
 */

/** The schedule of a routine made in the chat to run once. */
const val ONCE_CRON = "@once"

fun isOneShot(cron: String): Boolean = cron.trim() == ONCE_CRON

fun isOneShot(crons: List<String>): Boolean = crons.size == 1 && isOneShot(crons[0])

/** How often a schedule runs, as the editor's "How often" menu offers it. */
enum class CronFreq { EVERY_HOUR, EVERY_DAY, WEEKDAYS, EVERY_WEEK, EVERY_MONTH, INTERVAL, ADVANCED }

enum class CronUnit { MINUTES, HOURS, DAYS }

/** A schedule as the editor holds it. [time] is "9:00 AM", the form the presets keep. */
data class CronPreset(
    val freq: CronFreq = CronFreq.EVERY_DAY,
    val n: Int = 3,
    val unit: CronUnit = CronUnit.MINUTES,
    val time: String = "9:00 AM",
    val cron: String = "",
)

/** The times of day the editor offers. */
val SCHEDULE_TIMES = listOf("6:00 AM", "7:00 AM", "8:00 AM", "9:00 AM", "12:00 PM", "3:00 PM", "6:00 PM", "9:00 PM")

fun scheduleUsesTime(freq: CronFreq): Boolean = freq != CronFreq.EVERY_HOUR && freq != CronFreq.INTERVAL && freq != CronFreq.ADVANCED

private val INTERVAL_AMOUNTS = listOf(1, 2, 3, 5, 10, 15, 30, 45)
val CRON_INTERVAL_MAX = mapOf(CronUnit.MINUTES to 59, CronUnit.HOURS to 23, CronUnit.DAYS to 31)

/** Steps that fit the unit's field, with [current] kept when it fits too. */
fun cronIntervalAmounts(unit: CronUnit, current: Int? = null): List<Int> {
    val max = CRON_INTERVAL_MAX.getValue(unit)
    val amounts = INTERVAL_AMOUNTS.filter { it <= max }
    if (current == null || current > max || current in amounts) return amounts
    return (amounts + current).sorted()
}

fun cronFromPreset(preset: CronPreset): String {
    val advanced = preset.cron.trim()
    return when (preset.freq) {
        CronFreq.ADVANCED -> if (isOneShot(advanced)) ONCE_CRON else advanced.ifEmpty { "*/3 * * * *" }
        CronFreq.EVERY_HOUR -> "0 * * * *"
        CronFreq.INTERVAL -> {
            val n = if (preset.n > 0) preset.n else 5
            when (preset.unit) {
                CronUnit.DAYS -> "0 0 */$n * *"
                CronUnit.HOURS -> "0 */$n * * *"
                CronUnit.MINUTES -> "*/$n * * * *"
            }
        }
        else -> {
            val (hour, minute) = parseClock(preset.time)
            when (preset.freq) {
                CronFreq.WEEKDAYS -> "$minute $hour * * 1-5"
                CronFreq.EVERY_WEEK -> "$minute $hour * * 1"
                CronFreq.EVERY_MONTH -> "$minute $hour 1 * *"
                else -> "$minute $hour * * *"
            }
        }
    }
}

fun presetFromCron(cron: String): CronPreset {
    val base = CronPreset()
    val trimmed = cron.trim()
    if (isOneShot(trimmed)) return base.copy(freq = CronFreq.ADVANCED, cron = ONCE_CRON)
    val parts = trimmed.split(Regex("\\s+"))
    val advanced = base.copy(freq = CronFreq.ADVANCED, cron = trimmed)
    if (parts.size < 5) return advanced
    val (minute, hour, day, month, dow) = parts
    if (month != "*") return advanced
    val minuteStep = stepValue(minute)
    val hourStep = stepValue(hour)
    val dayStep = stepValue(day)
    return when {
        minute == "0" && hour == "*" && day == "*" && dow == "*" -> base.copy(freq = CronFreq.EVERY_HOUR)
        minuteStep != null && hour == "*" && day == "*" && dow == "*" -> base.copy(freq = CronFreq.INTERVAL, n = minuteStep, unit = CronUnit.MINUTES)
        minute == "0" && hourStep != null && day == "*" && dow == "*" -> base.copy(freq = CronFreq.INTERVAL, n = hourStep, unit = CronUnit.HOURS)
        minute == "0" && hour == "0" && dayStep != null && dow == "*" -> base.copy(freq = CronFreq.INTERVAL, n = dayStep, unit = CronUnit.DAYS)
        !isCronClock(minute, hour) -> advanced
        else -> {
            val time = formatClock(hour.toInt(), minute.toInt())
            when {
                day == "*" && dow == "1-5" -> base.copy(freq = CronFreq.WEEKDAYS, time = time)
                day == "*" && dow == "1" -> base.copy(freq = CronFreq.EVERY_WEEK, time = time)
                day == "1" && dow == "*" -> base.copy(freq = CronFreq.EVERY_MONTH, time = time)
                day == "*" && dow == "*" -> base.copy(freq = CronFreq.EVERY_DAY, time = time)
                else -> advanced
            }
        }
    }
}

/**
 * The words a schedule reads as, in one language. The functions hold the grammar (plurals,
 * ordinals, word order); the parsing stays in [formatCron].
 */
interface CronLabels {
    val oneTime: String
    val everyHour: String
    val cron: String
    val everyDay: String
    val weekdays: String
    val weekends: String
    val everyMonday: String
    val monthly: String

    /** Seven names, Sunday first. */
    val weekdayNames: List<String>
    fun interval(n: Int, unit: CronUnit): String
    fun atTime(time: String): String
    fun atTimes(times: List<String>): String
    fun onThe1stAt(time: String): String
    fun onDayAt(day: Int, time: String): String
    fun hourAtMinute(minute: Int): String
    fun hoursAtMinute(hours: Int, minute: Int): String
    fun daySpan(from: String, to: String): String
    fun everyDays(names: List<String>): String

    /** How the "How often" menu names each choice. */
    fun freq(freq: CronFreq): String
}

object EnglishCronLabels : CronLabels {
    override val oneTime = "One-time"
    override val everyHour = "Every hour"
    override val cron = "Cron"
    override val everyDay = "Every day"
    override val weekdays = "Weekdays"
    override val weekends = "Weekends"
    override val everyMonday = "Every Monday"
    override val monthly = "Monthly"
    override val weekdayNames = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
    override fun interval(n: Int, unit: CronUnit): String {
        val word = when (unit) {
            CronUnit.MINUTES -> if (n == 1) "minute" else "minutes"
            CronUnit.HOURS -> if (n == 1) "hour" else "hours"
            CronUnit.DAYS -> if (n == 1) "day" else "days"
        }
        return "Every $n $word"
    }
    override fun atTime(time: String) = "at $time"
    override fun atTimes(times: List<String>) = "at ${times.dropLast(1).joinToString(", ")} and ${times.last()}"
    override fun onThe1stAt(time: String) = "on the 1st at $time"
    override fun onDayAt(day: Int, time: String) = "on the ${ordinal(day)} at $time"
    override fun hourAtMinute(minute: Int) = "Every hour at :${minute.toString().padStart(2, '0')}"
    override fun hoursAtMinute(hours: Int, minute: Int) = "Every $hours hours at :${minute.toString().padStart(2, '0')}"
    override fun daySpan(from: String, to: String) = "$from to $to"
    override fun everyDays(names: List<String>) =
        if (names.size == 1) "Every ${names[0]}" else "Every ${names.dropLast(1).joinToString(", ")} and ${names.last()}"
    override fun freq(freq: CronFreq) = when (freq) {
        CronFreq.EVERY_HOUR -> "Every hour"
        CronFreq.EVERY_DAY -> "Every day"
        CronFreq.WEEKDAYS -> "Weekdays"
        CronFreq.EVERY_WEEK -> "Every Monday"
        CronFreq.EVERY_MONTH -> "Monthly on the 1st"
        CronFreq.INTERVAL -> "Every few minutes or hours"
        CronFreq.ADVANCED -> "Custom (cron)"
    }

    private fun ordinal(n: Int): String = when {
        n in 11..13 -> "${n}th"
        n % 10 == 1 -> "${n}st"
        n % 10 == 2 -> "${n}nd"
        n % 10 == 3 -> "${n}rd"
        else -> "${n}th"
    }
}

object MalayCronLabels : CronLabels {
    override val oneTime = "Sekali sahaja"
    override val everyHour = "Setiap jam"
    override val cron = "Cron"
    override val everyDay = "Setiap hari"
    override val weekdays = "Hari bekerja"
    override val weekends = "Hujung minggu"
    override val everyMonday = "Setiap Isnin"
    override val monthly = "Bulanan"
    override val weekdayNames = listOf("Ahad", "Isnin", "Selasa", "Rabu", "Khamis", "Jumaat", "Sabtu")
    override fun interval(n: Int, unit: CronUnit): String {
        val word = when (unit) {
            CronUnit.MINUTES -> "minit"
            CronUnit.HOURS -> "jam"
            CronUnit.DAYS -> "hari"
        }
        return "Setiap $n $word"
    }
    override fun atTime(time: String) = "pada $time"
    override fun atTimes(times: List<String>) = "pada ${times.dropLast(1).joinToString(", ")} dan ${times.last()}"
    override fun onThe1stAt(time: String) = "pada 1hb, $time"
    override fun onDayAt(day: Int, time: String) = "pada ${day}hb, $time"
    override fun hourAtMinute(minute: Int) = "Setiap jam pada minit ke-${minute.toString().padStart(2, '0')}"
    override fun hoursAtMinute(hours: Int, minute: Int) = "Setiap $hours jam pada minit ke-${minute.toString().padStart(2, '0')}"
    override fun daySpan(from: String, to: String) = "$from hingga $to"
    override fun everyDays(names: List<String>) =
        if (names.size == 1) "Setiap ${names[0]}" else "Setiap ${names.dropLast(1).joinToString(", ")} dan ${names.last()}"
    override fun freq(freq: CronFreq) = when (freq) {
        CronFreq.EVERY_HOUR -> "Setiap jam"
        CronFreq.EVERY_DAY -> "Setiap hari"
        CronFreq.WEEKDAYS -> "Hari bekerja"
        CronFreq.EVERY_WEEK -> "Setiap Isnin"
        CronFreq.EVERY_MONTH -> "Bulanan pada 1hb"
        CronFreq.INTERVAL -> "Setiap beberapa minit atau jam"
        CronFreq.ADVANCED -> "Tersuai (cron)"
    }
}

/** The lead and detail of a preset, such as "Every day" and "at 7:00 AM". */
fun describePreset(preset: CronPreset, labels: CronLabels = EnglishCronLabels): Pair<String, String> = when (preset.freq) {
    CronFreq.INTERVAL -> labels.interval(preset.n, preset.unit) to ""
    CronFreq.EVERY_HOUR -> labels.everyHour to ""
    CronFreq.ADVANCED -> labels.cron to preset.cron.ifEmpty { "*/3 * * * *" }
    CronFreq.WEEKDAYS -> labels.weekdays to labels.atTime(preset.time)
    CronFreq.EVERY_WEEK -> labels.everyMonday to labels.atTime(preset.time)
    CronFreq.EVERY_MONTH -> labels.monthly to labels.onThe1stAt(preset.time)
    CronFreq.EVERY_DAY -> labels.everyDay to labels.atTime(preset.time)
}

/** A cron line as a sentence, such as "Every day at 7:00 AM", or "Cron …" when it reads as none. */
fun formatCron(cron: String, labels: CronLabels = EnglishCronLabels): String {
    if (isOneShot(cron)) return labels.oneTime
    describeCronFields(cron, labels)?.let { return it }
    val (lead, detail) = describePreset(presetFromCron(cron), labels)
    return listOf(lead, detail).filter { it.isNotEmpty() }.joinToString(" ")
}

/** Shapes the presets cannot hold, read as a sentence; null keeps the "Cron …" fallback. */
private fun describeCronFields(cron: String, labels: CronLabels): String? {
    val parts = cron.trim().split(Regex("\\s+"))
    if (parts.size != 5) return null
    val (minute, hour, day, month, dow) = parts
    if (month != "*" || !isInt(minute) || minute.toInt() > 59) return null
    val m = minute.toInt()
    if (hour == "*" && day == "*" && dow == "*") return if (m >= 1) labels.hourAtMinute(m) else null
    // Only steps that divide the day repeat evenly.
    val step = stepValue(hour)
    if (step != null && day == "*" && dow == "*") {
        return if (step in 2..23 && 24 % step == 0 && m >= 1) labels.hoursAtMinute(step, m) else null
    }
    if (day == "*") {
        val hours = cronHours(hour) ?: return null
        if (hours.isEmpty()) return null
        val days = if (dow == "*") null else (cronWeekdays(dow) ?: return null)
        val lead = days?.let { describeWeekdays(it, labels) } ?: labels.everyDay
        val detail = if (hours.size == 1) labels.atTime(formatClock(hours[0], m)) else labels.atTimes(hours.map { formatClock(it, m) })
        return "$lead $detail"
    }
    if (dow == "*" && isInt(day) && day.toInt() in 1..31 && isCronClock(minute, hour)) {
        return "${labels.monthly} ${labels.onDayAt(day.toInt(), formatClock(hour.toInt(), m))}"
    }
    return null
}

private fun cronHours(field: String): List<Int>? {
    val hours = mutableSetOf<Int>()
    for (part in field.split(",")) {
        if (!isInt(part) || part.toInt() > 23) return null
        hours += part.toInt()
    }
    return hours.sorted()
}

/** The day-of-week field as days (0 is Sunday, as is 7) from days, lists and ranges; null for steps or names. */
private fun cronWeekdays(field: String): Set<Int>? {
    val days = mutableSetOf<Int>()
    for (part in field.split(",")) {
        val match = Regex("^(\\d+)(?:-(\\d+))?$").matchEntire(part) ?: return null
        val from = match.groupValues[1].toInt()
        val to = match.groupValues[2].ifEmpty { match.groupValues[1] }.toInt()
        if (from > to || to > 7) return null
        for (d in from..to) days += d % 7
    }
    return days
}

// Monday first, so Friday to Sunday reads as one run.
private val WEEK_ORDER = listOf(1, 2, 3, 4, 5, 6, 0)

private fun describeWeekdays(days: Set<Int>, labels: CronLabels): String {
    if (days.size == 7) return labels.everyDay
    if (days.size == 5 && 0 !in days && 6 !in days) return labels.weekdays
    if (days.size == 2 && 0 in days && 6 in days) return labels.weekends
    val ordered = WEEK_ORDER.filter { it in days }
    val names = ordered.map { labels.weekdayNames[it] }
    val span = WEEK_ORDER.indexOf(ordered.last()) - WEEK_ORDER.indexOf(ordered.first())
    if (names.size >= 3 && span == names.size - 1) return labels.daySpan(names.first(), names.last())
    return labels.everyDays(names)
}

/** "9:00 PM" as hour and minute on a 24-hour clock. */
fun parseClock(time: String): Pair<Int, Int> {
    val raw = time.substringBefore(":").trim().toIntOrNull() ?: 9
    val minute = time.substringAfter(":", "00").take(2).toIntOrNull() ?: 0
    var hour = raw
    if (time.contains("pm", ignoreCase = true) && hour < 12) hour += 12
    if (time.contains("am", ignoreCase = true) && hour == 12) hour = 0
    return hour to minute
}

fun formatClock(hour: Int, minute: Int): String {
    val period = if (hour >= 12) "PM" else "AM"
    val h12 = if (hour % 12 == 0) 12 else hour % 12
    return "$h12:${minute.toString().padStart(2, '0')} $period"
}

/** Whether a cron line has the five fields a recurring schedule needs. */
fun isRecurringCron(cron: String): Boolean = cron.trim().split(Regex("\\s+")).size == 5

private fun stepValue(expr: String): Int? = Regex("^\\*/(\\d+)$").matchEntire(expr)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }

private fun isInt(expr: String): Boolean = expr.isNotEmpty() && expr.all(Char::isDigit)

private fun isCronClock(minute: String, hour: String): Boolean = isInt(minute) && minute.toInt() <= 59 && isInt(hour) && hour.toInt() <= 23
