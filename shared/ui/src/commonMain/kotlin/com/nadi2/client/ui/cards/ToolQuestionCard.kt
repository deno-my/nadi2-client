package com.nadi2.client.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.FieldDraft
import com.nadi2.client.data.thread.FieldProblem
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.ToolField
import com.nadi2.client.data.thread.ToolQuestionStatus
import com.nadi2.client.data.thread.initialDraft
import com.nadi2.client.data.thread.toolFormValues
import com.nadi2.client.ui.ChatTimeLabels
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonObject
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/** What a person has filled in on one tool form, and what they have to put right. */
class ToolFormState(val fields: List<ToolField>, val zone: TimeZone) {
    class Field(start: FieldDraft) {
        val text = TextFieldState(start.text)
        val time = TextFieldState(start.time)

        /** A chosen date (as `2026-12-13`) or option, which are not typed. */
        var choice by mutableStateOf(start.text)
        var on by mutableStateOf(start.on)
    }

    private val states = fields.associate { it.name to Field(it.initialDraft(zone)) }
    private var problems by mutableStateOf<Map<String, FieldProblem>>(emptyMap())
    private var checked = emptyMap<String, FieldDraft>()

    fun field(name: String): Field = states.getValue(name)

    /** What is wrong with [field], until it is changed. */
    fun problem(field: ToolField): FieldProblem? = problems[field.name]?.takeIf { draft(field) == checked[field.name] }

    /** The values to send, or null when something has to be put right first. */
    fun submit(): JsonObject? {
        val drafts = fields.associate { it.name to draft(it) }
        val result = toolFormValues(fields, drafts, zone)
        checked = drafts
        problems = result.problems
        return result.values.takeIf { result.problems.isEmpty() }
    }

    private fun draft(field: ToolField): FieldDraft {
        val state = field(field.name)
        return FieldDraft(if (field.isChosen) state.choice else state.text.text.toString(), state.time.text.toString(), state.on)
    }

    private val ToolField.isChosen: Boolean
        get() = this is ToolField.Choice || (this is ToolField.Text && (format == "date" || format == "date-time"))
}

/**
 * A form a connected tool asks to have filled in, as in mockup 04. Every word in it is the tool
 * server's, so it is drawn as plain text, never as markdown or links.
 */
@Composable
fun ToolQuestionCard(
    card: MessagePart.ToolQuestion,
    access: CardAccess,
    sent: CardSend?,
    formOf: (TimeZone) -> ToolFormState,
    onAnswer: (JsonObject?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pending = card.status == ToolQuestionStatus.PENDING
    val expiresAt = card.expiresAt
    var now by remember { mutableStateOf(Clock.System.now()) }
    if (pending && expiresAt != null) {
        LaunchedEffect(expiresAt) {
            while (now < expiresAt) {
                delay(5_000)
                now = Clock.System.now()
            }
        }
    }
    val expired = pending && expiresAt != null && now >= expiresAt
    val open = pending && !expired && access == CardAccess.OPEN
    CardShell(
        icon = if ("calendar" in card.source.lowercase()) Nadi2Icons.CalendarDays else Nadi2Icons.Plug,
        title = stringResource(Res.string.card_tool_title, card.source),
        sub = if (open && expiresAt != null) expiresText(expiresAt, now) else "",
        modifier = modifier,
    ) {
        when {
            open -> {
                val form = remember(card.fields) { formOf(TimeZone.currentSystemDefault()) }
                val busy = sent?.busy == true
                if (card.message.isNotBlank()) CardText(card.message)
                if (form.fields.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (field in form.fields) ToolFormField(field, form.field(field.name), form.problem(field), enabled = !busy)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    CardButton(stringResource(Res.string.card_accept), ButtonVariant.PRIMARY, enabled = !busy) { form.submit()?.let(onAnswer) }
                    CardButton(stringResource(Res.string.card_decline), ButtonVariant.GHOST, enabled = !busy) { onAnswer(null) }
                }
                CardSendLine(sent)
            }
            card.status == ToolQuestionStatus.ACCEPTED -> CardStatus(stringResource(Res.string.card_done_sent))
            card.status == ToolQuestionStatus.DECLINED -> CardStatus(stringResource(Res.string.card_done_declined), good = false)
            expired || card.status == ToolQuestionStatus.EXPIRED -> CardStatus(stringResource(Res.string.card_done_expired), good = false)
            else -> CardWaiting(access)
        }
    }
}

@Composable
private fun expiresText(at: Instant, now: Instant): String {
    val minutes = minutesLeft(at, now)
    return if (minutes == 1) stringResource(Res.string.card_tool_expires_one) else stringResource(Res.string.card_tool_expires, minutes)
}

/** Whole minutes until [at], counted up, so the last one still reads "1 minute". */
internal fun minutesLeft(at: Instant, now: Instant): Int = ((at - now).inWholeSeconds + 59).div(60).coerceAtLeast(1).toInt()

@Composable
private fun ToolFormField(field: ToolField, state: ToolFormState.Field, problem: FieldProblem?, enabled: Boolean) {
    val colors = Nadi2Theme.colors
    if (field is ToolField.YesNo) {
        Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
            CheckRow(field, state, enabled)
            ProblemLine(problem)
        }
        return
    }
    val label = if (field.required) field.label else stringResource(Res.string.card_field_optional, field.label)
    Column(verticalArrangement = Arrangement.spacedBy(if (Nadi2Theme.isDesktop) 6.dp else 8.dp)) {
        when (field) {
            is ToolField.Choice -> {
                FieldLabel(label)
                ChoiceField(field, label, state, enabled)
            }
            is ToolField.Text -> if (field.format == "date-time") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FieldLabel(label)
                        DateField(label, field.required, state, enabled)
                    }
                    Column(Modifier.width(if (Nadi2Theme.isDesktop) 130.dp else 110.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val time = stringResource(Res.string.card_field_time)
                        FieldLabel(time)
                        Nadi2TextField(
                            state.time, "19:30", enabled = enabled,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            label = "$label, $time",
                        )
                    }
                }
            } else {
                FieldLabel(label)
                if (field.format == "date") {
                    DateField(label, field.required, state, enabled)
                } else {
                    TypedField(
                        label, state.text, enabled, field.maxLength,
                        when (field.format) {
                            "email" -> KeyboardType.Email
                            "uri" -> KeyboardType.Uri
                            else -> KeyboardType.Text
                        },
                    )
                }
            }
            is ToolField.Number -> {
                FieldLabel(label)
                // The phone's number pad has no minus key.
                TypedField(label, state.text, enabled, 40, KeyboardType.Ascii)
            }
            is ToolField.YesNo -> Unit
        }
        field.description?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption) }
        ProblemLine(problem)
    }
}

@Composable
internal fun FieldLabel(text: String) {
    val type = Nadi2Theme.type
    Text(
        text,
        color = Nadi2Theme.colors.mutedForeground,
        style = (if (Nadi2Theme.isDesktop) type.caption else type.secondary).copy(fontWeight = FontWeight.Medium),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ProblemLine(problem: FieldProblem?) {
    val text = when (problem) {
        null -> return
        FieldProblem.REQUIRED -> stringResource(Res.string.card_field_required)
        FieldProblem.NOT_A_NUMBER -> stringResource(Res.string.card_field_number)
        FieldProblem.NOT_A_TIME -> stringResource(Res.string.card_field_bad_time)
    }
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption)
}

@Composable
private fun TypedField(label: String, state: TextFieldState, enabled: Boolean, maxLength: Int, keyboard: KeyboardType) {
    Nadi2TextField(
        state, "", enabled = enabled, label = label,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        inputTransformation = InputTransformation.maxLength(maxLength),
    )
}

/** A field that opens a list or a calendar instead of taking typed text. */
@Composable
private fun PickField(label: String, text: String, placeholder: Boolean, enabled: Boolean, chevron: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.control else Nadi2Radius.card)
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.6f)
            .clip(shape)
            .then(if (desktop) Modifier.hairline(colors.input, shape) else Modifier.background(colors.muted))
            .clickable(enabled = enabled, role = Role.DropdownList, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .padding(Nadi2Theme.dimens.fieldPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, Modifier.weight(1f),
            color = if (placeholder) colors.faintForeground else colors.foreground,
            style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (chevron) Nadi2Icon(Nadi2Icons.ChevronsUpDown, 15.dp, colors.faintForeground)
    }
}

@Composable
private fun ChoiceField(field: ToolField.Choice, label: String, state: ToolFormState.Field, enabled: Boolean) {
    val colors = Nadi2Theme.colors
    var open by remember { mutableStateOf(false) }
    val none = stringResource(Res.string.card_field_none)
    val chosen = field.options.firstOrNull { it.first == state.choice }
    Box {
        PickField(
            label,
            chosen?.second ?: if (field.required) stringResource(Res.string.card_field_choose) else none,
            placeholder = chosen == null, enabled = enabled, chevron = true,
        ) { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = colors.dialog) {
            // An optional choice can go back to no answer.
            for ((value, text) in (if (field.required) emptyList() else listOf("" to none)) + field.options) {
                val on = value == state.choice
                DropdownMenuItem(
                    text = { Text(text, color = colors.foreground, style = Nadi2Theme.type.body) },
                    onClick = {
                        open = false
                        state.choice = value
                    },
                    modifier = Modifier.semantics { selected = on },
                    trailingIcon = if (on) ({ Nadi2Icon(Nadi2Icons.Check, 16.dp, colors.link) }) else null,
                )
            }
        }
    }
}

@Composable
private fun CheckRow(field: ToolField.YesNo, state: ToolFormState.Field, enabled: Boolean) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val on = state.on == true
    val shape = RoundedCornerShape(if (desktop) 4.dp else 6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.6f)
            .toggleable(on, enabled = enabled, role = Role.Checkbox) { state.on = it },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(if (desktop) 16.dp else 22.dp)
                .clip(shape)
                .then(if (on) Modifier.background(colors.primary) else Modifier.hairline(colors.input, shape)),
            contentAlignment = Alignment.Center,
        ) { if (on) Nadi2Icon(Nadi2Icons.Check, if (desktop) 11.dp else 15.dp, colors.primaryForeground) }
        Column(Modifier.weight(1f)) {
            Text(field.label, color = colors.foreground, style = Nadi2Theme.type.body)
            field.description?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption) }
        }
    }
}

/** `Sat 13 Dec 2026`, in the app's language and the device's order. */
internal fun formatDay(date: LocalDate, labels: ChatTimeLabels): String =
    "${labels.weekday(date.dayOfWeek).take(3)} ${labels.date(date, withYear = true)}"

@Composable
private fun DateField(label: String, required: Boolean, state: ToolFormState.Field, enabled: Boolean) {
    val labels = chatTimeLabels()
    var open by remember { mutableStateOf(false) }
    val date = runCatching { LocalDate.parse(state.choice) }.getOrNull()
    Box {
        PickField(label, date?.let { formatDay(it, labels) } ?: stringResource(Res.string.card_field_choose_date), placeholder = date == null, enabled = enabled, chevron = false) { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = Nadi2Theme.colors.dialog) {
            MonthGrid(date, labels) {
                state.choice = it.toString()
                open = false
            }
            if (!required && date != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.card_clear_date), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body) },
                    onClick = {
                        state.choice = ""
                        open = false
                    },
                )
            }
        }
    }
}

/** One month at a time, Monday first, with the chosen day filled. */
@Composable
private fun MonthGrid(chosen: LocalDate?, labels: ChatTimeLabels, onPick: (LocalDate) -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val cell = if (Nadi2Theme.isDesktop) 32.dp else 40.dp
    val today = remember { Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date }
    var month by remember { mutableStateOf((chosen ?: today).let { LocalDate(it.year, it.month, 1) }) }
    val blanks = month.dayOfWeek.isoDayNumber - 1
    val days = month.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1)).day
    Column(Modifier.padding(horizontal = Nadi2Spacing.md, vertical = Nadi2Spacing.xs).widthIn(max = cell * 7)) {
        Row(Modifier.width(cell * 7), verticalAlignment = Alignment.CenterVertically) {
            Text("${labels.month(month.month)} ${month.year}", Modifier.weight(1f).padding(start = Nadi2Spacing.sm), color = colors.foreground, style = type.body.copy(fontWeight = FontWeight.SemiBold))
            Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.card_previous_month), { month = month.minus(DatePeriod(months = 1)) }, size = cell, iconSize = 16.dp)
            Nadi2IconButton(Nadi2Icons.ChevronRight, stringResource(Res.string.card_next_month), { month = month.plus(DatePeriod(months = 1)) }, size = cell, iconSize = 16.dp)
        }
        Row {
            for (weekday in labels.weekdays) {
                Text(weekday.take(2), Modifier.width(cell).padding(vertical = Nadi2Spacing.xs), color = colors.faintForeground, style = type.footnote, textAlign = TextAlign.Center)
            }
        }
        for (week in (0 until blanks + days).chunked(7)) {
            Row {
                for (slot in week) {
                    if (slot < blanks) {
                        Box(Modifier.size(cell))
                        continue
                    }
                    val date = LocalDate(month.year, month.month, slot - blanks + 1)
                    val on = date == chosen
                    Box(
                        Modifier
                            .size(cell)
                            .clip(CircleShape)
                            .background(if (on) colors.primary else colors.dialog)
                            .then(if (date == today && !on) Modifier.hairline(colors.input, CircleShape) else Modifier)
                            .clickable(role = Role.Button) { onPick(date) }
                            .semantics(mergeDescendants = true) {
                                contentDescription = formatDay(date, labels)
                                selected = on
                            },
                        contentAlignment = Alignment.Center,
                    ) { Text(date.day.toString(), color = if (on) colors.primaryForeground else colors.foreground, style = type.secondary) }
                }
            }
        }
    }
}
