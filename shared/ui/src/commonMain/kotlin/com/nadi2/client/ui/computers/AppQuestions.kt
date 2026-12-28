package com.nadi2.client.ui.computers

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.computer.AccountPlace
import com.nadi2.client.data.computer.AppQuestion
import com.nadi2.client.data.computer.EventDraft
import com.nadi2.client.data.computer.EventTiming
import com.nadi2.client.data.computer.MessagesChat
import com.nadi2.client.ui.ChatTimeLabels
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.mac_apps_add
import com.nadi2.client.ui.resources.mac_apps_add_event
import com.nadi2.client.ui.resources.mac_apps_add_note
import com.nadi2.client.ui.resources.mac_apps_add_reminder
import com.nadi2.client.ui.resources.mac_apps_all_chats
import com.nadi2.client.ui.resources.mac_apps_all_day
import com.nadi2.client.ui.resources.mac_apps_allow
import com.nadi2.client.ui.resources.mac_apps_asks
import com.nadi2.client.ui.resources.mac_apps_cc
import com.nadi2.client.ui.resources.mac_apps_complete
import com.nadi2.client.ui.resources.mac_apps_complete_reminder
import com.nadi2.client.ui.resources.mac_apps_continue
import com.nadi2.client.ui.resources.mac_apps_create
import com.nadi2.client.ui.resources.mac_apps_draft_mail
import com.nadi2.client.ui.resources.mac_apps_draft_opens
import com.nadi2.client.ui.resources.mac_apps_every_days
import com.nadi2.client.ui.resources.mac_apps_every_weeks
import com.nadi2.client.ui.resources.mac_apps_from
import com.nadi2.client.ui.resources.mac_apps_from_to
import com.nadi2.client.ui.resources.mac_apps_inbox
import com.nadi2.client.ui.resources.mac_apps_newest
import com.nadi2.client.ui.resources.mac_apps_read_events
import com.nadi2.client.ui.resources.mac_apps_read_mail
import com.nadi2.client.ui.resources.mac_apps_read_messages
import com.nadi2.client.ui.resources.mac_apps_read_note
import com.nadi2.client.ui.resources.mac_apps_read_reminders
import com.nadi2.client.ui.resources.mac_apps_search_contacts
import com.nadi2.client.ui.resources.mac_apps_search_for
import com.nadi2.client.ui.resources.mac_apps_search_mail
import com.nadi2.client.ui.resources.mac_apps_search_notes
import com.nadi2.client.ui.resources.mac_apps_send
import com.nadi2.client.ui.resources.mac_apps_send_message
import com.nadi2.client.ui.resources.mac_apps_sent
import com.nadi2.client.ui.resources.mac_apps_share
import com.nadi2.client.ui.resources.mac_apps_share_calendars
import com.nadi2.client.ui.resources.mac_apps_share_lists
import com.nadi2.client.ui.resources.mac_apps_share_location
import com.nadi2.client.ui.resources.mac_apps_times
import com.nadi2.client.ui.resources.mac_apps_to
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.offsetAt
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Asks the person what a bot wants of one of the computer's apps, and shows all of what it would add or send.
 * It opens while they may be typing, so for a moment it takes no keys and cannot be allowed. What is too long
 * for one view has to be gone through first: the button leads on, and allows only at the end.
 */
@Composable
internal fun AppQuestionDialog(question: AppQuestion, asker: ComputerAsker, onAnswer: (Boolean) -> Unit) {
    var settled by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(scroll) {
        // Until it is measured there is no end to have reached.
        snapshotFlow { scroll.maxValue != Int.MAX_VALUE && scroll.value >= scroll.maxValue }.first { it }
        seen = true
    }
    // Until it is measured the button cannot be pressed, and says what most questions end with.
    val leadsOn = !seen && scroll.maxValue != 0 && scroll.maxValue != Int.MAX_VALUE
    val scope = rememberCoroutineScope()
    val (title, action) = question.names()
    Nadi2Dialog({ onAnswer(false) }) {
        // The dialog's own, as the window behind has another.
        val focus = LocalFocusManager.current
        LaunchedEffect(Unit) {
            delay(SETTLE_MILLIS)
            // Where a Tab typed meanwhile moved to does not stay ready for the next key.
            focus.clearFocus()
            settled = true
        }
        Box(Modifier.onPreviewKeyEvent { !settled }) {
            ConfirmContent(
                stringResource(title), message = null, stringResource(if (leadsOn) Res.string.mac_apps_continue else action),
                onConfirm = { if (seen) onAnswer(true) else scope.launch { scroll.animateScrollBy(scroll.viewportSize * PAGE) } },
                onDismiss = { onAnswer(false) }, confirmEnabled = settled,
            ) {
                asker.name?.let { Asker(asker, stringResource(Res.string.mac_apps_asks, it)) }
                Column(Modifier.padding(top = Nadi2Spacing.md).heightIn(max = MOST_HEIGHT).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
                    question.Said()
                }
            }
        }
    }
}

/** A little of what was read stays in view. */
private const val PAGE = 0.85f
private val MOST_HEIGHT = 280.dp

private fun AppQuestion.names(): Pair<StringResource, StringResource> = when (this) {
    is AppQuestion.ShareCalendars -> Res.string.mac_apps_share_calendars to Res.string.mac_apps_allow
    is AppQuestion.ReadEvents -> Res.string.mac_apps_read_events to Res.string.mac_apps_allow
    is AppQuestion.AddEvent -> Res.string.mac_apps_add_event to Res.string.mac_apps_add
    is AppQuestion.ShareReminderLists -> Res.string.mac_apps_share_lists to Res.string.mac_apps_allow
    is AppQuestion.ReadReminders -> Res.string.mac_apps_read_reminders to Res.string.mac_apps_allow
    is AppQuestion.AddReminder -> Res.string.mac_apps_add_reminder to Res.string.mac_apps_add
    is AppQuestion.CompleteReminder -> Res.string.mac_apps_complete_reminder to Res.string.mac_apps_complete
    is AppQuestion.SearchNotes -> Res.string.mac_apps_search_notes to Res.string.mac_apps_allow
    is AppQuestion.ReadNote -> Res.string.mac_apps_read_note to Res.string.mac_apps_allow
    is AppQuestion.AddNote -> Res.string.mac_apps_add_note to Res.string.mac_apps_add
    is AppQuestion.SearchContacts -> Res.string.mac_apps_search_contacts to Res.string.mac_apps_allow
    is AppQuestion.SearchMail -> Res.string.mac_apps_search_mail to Res.string.mac_apps_allow
    is AppQuestion.ReadMail -> Res.string.mac_apps_read_mail to Res.string.mac_apps_allow
    is AppQuestion.DraftMail -> Res.string.mac_apps_draft_mail to Res.string.mac_apps_create
    is AppQuestion.ShareLocation -> Res.string.mac_apps_share_location to Res.string.mac_apps_share
    is AppQuestion.ReadMessages -> Res.string.mac_apps_read_messages to Res.string.mac_apps_allow
    is AppQuestion.SendMessage -> Res.string.mac_apps_send_message to Res.string.mac_apps_send
}

@Composable
private fun AppQuestion.Said() {
    val times = chatTimeLabels()
    when (this) {
        AppQuestion.ShareCalendars, AppQuestion.ShareReminderLists, AppQuestion.ShareLocation -> Unit
        is AppQuestion.ReadEvents -> {
            Place(calendar)
            val zone = TimeZone.currentSystemDefault()
            Line(stringResource(Res.string.mac_apps_from_to, from.said(zone, times), to.said(zone, times)))
            Line(zone.id)
        }
        is AppQuestion.AddEvent -> {
            Name(event.title)
            Place(calendar)
            Event(event, times)
        }
        is AppQuestion.ReadReminders -> Place(list)
        is AppQuestion.AddReminder -> {
            Name(title)
            Place(list)
            due?.let {
                Line(moment(it.at, it.timeZone, times))
                Line(it.timeZone)
            }
            Words(notes)
        }
        is AppQuestion.CompleteReminder -> {
            Name(title)
            Place(list)
        }
        is AppQuestion.SearchNotes -> Query(query)
        is AppQuestion.ReadNote -> {
            Name(title)
            Place(folder)
        }
        is AppQuestion.AddNote -> {
            Name(title)
            Place(folder)
            Words(text)
        }
        is AppQuestion.SearchContacts -> Query(query)
        is AppQuestion.SearchMail -> {
            Query(query)
            Mailbox(sent)
        }
        is AppQuestion.ReadMail -> {
            Name(subject)
            if (from.isNotBlank()) Line(stringResource(Res.string.mac_apps_from, from.inOneLine()))
            Mailbox(sent)
            Line(account)
        }
        is AppQuestion.DraftMail -> {
            Name(subject)
            Line(stringResource(Res.string.mac_apps_to, to.joinToString(", ")))
            if (cc.isNotEmpty()) Line(stringResource(Res.string.mac_apps_cc, cc.joinToString(", ")))
            Words(text)
            Line(stringResource(Res.string.mac_apps_draft_opens))
        }
        is AppQuestion.ReadMessages -> {
            val of = chat
            if (of == null) Name(stringResource(Res.string.mac_apps_all_chats)) else Chat(of)
            Line(pluralStringResource(Res.plurals.mac_apps_newest, atMost, atMost))
        }
        is AppQuestion.SendMessage -> {
            Chat(chat)
            Words(text)
        }
    }
}

/** What it is about, before the rest. */
@Composable
private fun Name(text: String) {
    if (text.isNotBlank()) Text(text.inOneLine(), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
}

@Composable
private fun Line(text: String) {
    if (text.isNotBlank()) Text(text.inOneLine(), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
}

/** A text with its own lines, apart from the rest so that it cannot pass for more of the question. */
@Composable
private fun Words(text: String?) {
    if (text.isNullOrBlank()) return
    val shape = RoundedCornerShape(8.dp)
    Text(
        text.inItsLines(), Modifier.padding(vertical = Nadi2Spacing.xs).fillMaxWidth().background(Nadi2Theme.colors.muted, shape).padding(horizontal = 10.dp, vertical = Nadi2Spacing.sm),
        color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary,
    )
}

@Composable
private fun Query(query: String) = Name(stringResource(Res.string.mac_apps_search_for, query.inOneLine()))

@Composable
private fun Mailbox(sent: Boolean) = Line(stringResource(if (sent) Res.string.mac_apps_sent else Res.string.mac_apps_inbox))

@Composable
private fun Place(place: AccountPlace) {
    Line(place.name)
    Line(place.accountName)
}

@Composable
private fun Chat(chat: MessagesChat) {
    val people = chat.people.joinToString(", ")
    Name(chat.name.ifBlank { people })
    if (people != chat.name && chat.name.isNotBlank()) Line(people)
}

@Composable
private fun Event(event: EventDraft, times: ChatTimeLabels) {
    val (from, to) = event.timing.said(times)
    Line(if (from == to) from else stringResource(Res.string.mac_apps_from_to, from, to))
    Line(if (event.timing.allDay) stringResource(Res.string.mac_apps_all_day) else event.timing.timeZone)
    event.recurrence?.let {
        val every = pluralStringResource(if (it.frequency == "daily") Res.plurals.mac_apps_every_days else Res.plurals.mac_apps_every_weeks, it.interval, it.interval)
        Line(it.count?.let { count -> "$every, ${stringResource(Res.string.mac_apps_times, count)}" } ?: every)
    }
    event.location?.let { Line(it) }
    Words(event.notes)
}

/** An all-day event is said to end on its last day, not on the day after as the server has it. */
internal fun EventTiming.said(times: ChatTimeLabels): Pair<String, String> {
    if (!allDay) return moment(start, timeZone, times) to moment(end, timeZone, times)
    fun day(text: String, back: Int) = runCatching { LocalDate.parse(text).minus(back, DateTimeUnit.DAY) }.getOrNull()?.let { times.date(it, withYear = true) } ?: text
    return day(start, 0) to day(end, 1)
}

private fun moment(iso: String, timeZone: String, times: ChatTimeLabels): String {
    val zone = runCatching { TimeZone.of(timeZone) }.getOrNull() ?: return iso
    return Instant.parseOrNull(iso)?.said(zone, times) ?: iso
}

/** With the offset, as the same hour comes twice on the night the clocks go back. */
private fun Instant.said(zone: TimeZone, times: ChatTimeLabels): String {
    val local = toLocalDateTime(zone)
    return "${times.date(local.date, withYear = true)} ${times.time(local.time)} (UTC${zone.offsetAt(this).toString().let { if (it == "Z") "" else it }})"
}

private val LINE_ENDS = setOf('\n', '\r', '\u2028', '\u2029')

/** Joins the parts of an emoji, or changes the shape of a letter. */
private val JOINERS = setOf('\u200c', '\u200d')

/** In one line, with its line ends shown as signs, so that a title cannot look like more of the question. */
internal fun String.inOneLine(): String = replace("\r\n", "\n").shown { if (it in LINE_ENDS) " ↵ " else null }

/** As it is, with what cannot be seen, or turns words around, written out. */
internal fun String.inItsLines(): String = replace("\r\n", "\n").shown { if (it in LINE_ENDS) "\n" else if (it == '\t') "\t" else null }

private fun String.shown(instead: (Char) -> String?): String = buildString {
    val text = this@shown
    var i = 0
    while (i < text.length) {
        val char = text[i++]
        val other = instead(char)
        when {
            other != null -> append(other)
            char in JOINERS -> append(char)
            // The unseen letters U+E0000 to U+E007F, each written with two characters.
            char == '\udb40' && i < text.length && text[i] in '\udc00'..'\udc7f' -> append(code(0xE0000 + (text[i++] - '\udc00')))
            char.category in HIDDEN || char in LINE_ENDS -> append(code(char.code))
            else -> append(char)
        }
    }
}

private val HIDDEN = setOf(CharCategory.CONTROL, CharCategory.FORMAT)

private fun code(point: Int) = "\\u{${point.toString(16)}}"
