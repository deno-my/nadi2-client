package com.nadi2.client.ui.routines

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.nadi2.client.data.routines.CronLabels
import com.nadi2.client.data.routines.EnglishCronLabels
import com.nadi2.client.data.routines.MalayCronLabels
import com.nadi2.client.data.routines.Routine
import com.nadi2.client.data.routines.RoutineRun
import com.nadi2.client.data.routines.RoutineSummary
import com.nadi2.client.data.routines.RunOutcome
import com.nadi2.client.data.routines.TriggerIcon
import com.nadi2.client.data.routines.at
import com.nadi2.client.data.routines.formatCron
import com.nadi2.client.data.routines.isOneShot
import com.nadi2.client.data.routines.summary
import com.nadi2.client.data.routines.triggerIcon
import com.nadi2.client.ui.ChatTimeLabels
import com.nadi2.client.ui.LocalAppLanguage
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.routines_event_with
import com.nadi2.client.ui.resources.routines_next
import com.nadi2.client.ui.resources.routines_no_trigger
import com.nadi2.client.ui.resources.routines_paused
import com.nadi2.client.ui.resources.routines_paused_failures
import com.nadi2.client.ui.resources.routines_today
import com.nadi2.client.ui.resources.routines_tomorrow
import com.nadi2.client.ui.resources.routines_trigger_chat
import com.nadi2.client.ui.resources.routines_trigger_email
import com.nadi2.client.ui.resources.routines_trigger_git
import com.nadi2.client.ui.resources.routines_trigger_watch
import com.nadi2.client.ui.resources.routines_trigger_webhook
import com.nadi2.client.ui.resources.routines_until
import com.nadi2.client.ui.resources.run_at
import com.nadi2.client.ui.resources.run_failed
import com.nadi2.client.ui.resources.run_no_reply
import com.nadi2.client.ui.resources.run_queued
import com.nadi2.client.ui.resources.run_replied
import com.nadi2.client.ui.resources.run_running
import com.nadi2.client.ui.resources.run_stopped
import com.nadi2.client.ui.resources.run_waiting
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/** The schedule words in the app's language. */
@Composable
fun cronLabels(): CronLabels = if (LocalAppLanguage.current.startsWith("ms")) MalayCronLabels else EnglishCronLabels

/** The chat app a provider id names, as people know it. */
fun chatAppName(provider: String): String {
    Regex("^telegram-(.+)$").matchEntire(provider)?.let { return "Telegram (${it.groupValues[1]})" }
    Regex("^photon-(.+)$").matchEntire(provider)?.let { return "iMessage (${it.groupValues[1]})" }
    return when (provider) {
        "sendblue", "linq" -> "iMessage"
        "linq-whatsapp", "whatsapp" -> "WhatsApp"
        "slack" -> "Slack"
        "telegram" -> "Telegram"
        "lark" -> "Feishu"
        "photon" -> "iMessage (Photon)"
        "teams" -> "Microsoft Teams"
        else -> provider.replaceFirstChar(Char::uppercaseChar)
    }
}

fun TriggerIcon.vector(): ImageVector = when (this) {
    TriggerIcon.CLOCK -> Nadi2Icons.Clock
    TriggerIcon.EYE -> Nadi2Icons.Eye
    TriggerIcon.CHAT -> Nadi2Icons.MessageSquare
    TriggerIcon.MAIL -> Nadi2Icons.Mail
    TriggerIcon.GLOBE -> Nadi2Icons.Globe
    TriggerIcon.GIT -> Nadi2Icons.GitBranch
}

fun Routine.icon(): ImageVector = triggerIcon().vector()

internal fun parseInstant(iso: String?): Instant? = iso?.let { runCatching { Instant.parse(it) }.getOrNull() }

/** The line under a routine's name: what starts it and when it runs next, or why it is off. */
@Composable
fun summaryText(routine: Routine, now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val labels = cronLabels()
    val time = chatTimeLabels()
    val with = stringResource(Res.string.routines_event_with, "%1\$s", "%2\$s")
    val names = mapOf(
        RoutineSummary.Event.Kind.WATCH to stringResource(Res.string.routines_trigger_watch),
        RoutineSummary.Event.Kind.EMAIL to stringResource(Res.string.routines_trigger_email),
        RoutineSummary.Event.Kind.WEBHOOK to stringResource(Res.string.routines_trigger_webhook),
        RoutineSummary.Event.Kind.GIT to stringResource(Res.string.routines_trigger_git),
    )
    val chat = stringResource(Res.string.routines_trigger_chat, "%1\$s")
    val until = stringResource(Res.string.routines_until, "%1\$s")
    val next = stringResource(Res.string.routines_next, "%1\$s", "%2\$s")
    val today = stringResource(Res.string.routines_today)
    val tomorrow = stringResource(Res.string.routines_tomorrow)
    return when (val summary = routine.summary()) {
        RoutineSummary.Paused -> stringResource(Res.string.routines_paused)
        RoutineSummary.PausedAfterFailures -> stringResource(Res.string.routines_paused_failures)
        RoutineSummary.NoTrigger -> stringResource(Res.string.routines_no_trigger)
        is RoutineSummary.Triggers -> {
            val parts = summary.crons.map { formatCron(it, labels) }.toMutableList()
            for (event in summary.events) {
                val name = if (event.kind == RoutineSummary.Event.Kind.CHAT) chat.replace("%1\$s", chatAppName(event.provider.orEmpty())) else names.getValue(event.kind)
                parts += if (event.words.isEmpty()) name else with.replace("%1\$s", name).replace("%2\$s", event.words.joinToString(", "))
            }
            parseInstant(summary.endsAt)?.let { parts += until.replace("%1\$s", dayText(it, now, zone, time, today, tomorrow)) }
            val line = parts.joinToString(", ")
            val nextAt = parseInstant(summary.nextRunAt)?.takeIf { routine.crons.isNotEmpty() && !isOneShot(routine.crons) }
            if (nextAt == null) line else next.replace("%1\$s", line).replace("%2\$s", nextRunText(routine, nextAt, now, zone, time, today, tomorrow))
        }
    }
}

/** When it runs next: the day alone when the schedule already says the time, else day and time. */
private fun nextRunText(routine: Routine, next: Instant, now: Instant, zone: TimeZone, labels: ChatTimeLabels, today: String, tomorrow: String): String {
    val local = next.toLocalDateTime(zone)
    val cron = routine.crons.singleOrNull()?.trim()?.split(Regex("\\s+"))
    val showsTime = routine.timezone == zone.id && cron != null && cron.size == 5 &&
        cron[0].toIntOrNull() == local.minute && cron[1].toIntOrNull() == local.hour
    val day = dayText(next, now, zone, labels, today, tomorrow)
    return if (showsTime) day else "$day ${labels.time(local.time)}"
}

private fun dayText(at: Instant, now: Instant, zone: TimeZone, labels: ChatTimeLabels, today: String, tomorrow: String): String {
    val date = at.toLocalDateTime(zone).date
    return when (val days = now.toLocalDateTime(zone).date.daysUntil(date)) {
        0 -> today
        1 -> tomorrow
        in 2..6 -> labels.weekday(date.dayOfWeek)
        else -> labels.date(date, withYear = days > 300)
    }
}

/** "Today, 7:00 AM", "Yesterday, 7:02 AM" or "16 Dec, 7:00 AM": when a run started. */
@Composable
fun runTimeText(run: RoutineRun, now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val labels = chatTimeLabels()
    val pattern = stringResource(Res.string.run_at, "%1\$s", "%2\$s")
    val at = parseInstant(run.at) ?: return run.at
    val local = at.toLocalDateTime(zone)
    val today = now.toLocalDateTime(zone).date
    val day = when (local.date.daysUntil(today)) {
        0 -> labels.today
        1 -> labels.yesterday
        else -> labels.date(local.date, withYear = local.date.year != today.year)
    }
    return pattern.replace("%1\$s", day).replace("%2\$s", labels.time(local.time))
}

/** How many minutes after its time a late run started; null when on time. */
fun lateMinutes(run: RoutineRun): Int? {
    val due = parseInstant(run.lateSince) ?: return null
    val started = parseInstant(run.startedAt) ?: return null
    return (started - due).inWholeMinutes.toInt().takeIf { it > 0 }
}

@Composable
fun outcomeText(outcome: RunOutcome): String = stringResource(
    when (outcome) {
        RunOutcome.REPLIED -> Res.string.run_replied
        RunOutcome.NO_REPLY -> Res.string.run_no_reply
        RunOutcome.FAILED -> Res.string.run_failed
        RunOutcome.STOPPED -> Res.string.run_stopped
        RunOutcome.RUNNING -> Res.string.run_running
        RunOutcome.WAITING -> Res.string.run_waiting
        RunOutcome.QUEUED -> Res.string.run_queued
    },
)
