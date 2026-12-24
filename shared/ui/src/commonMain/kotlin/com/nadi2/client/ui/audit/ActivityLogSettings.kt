package com.nadi2.client.ui.audit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nadi2.client.data.audit.AuditActorType
import com.nadi2.client.data.audit.AuditChoices
import com.nadi2.client.data.audit.AuditEvent
import com.nadi2.client.data.audit.AuditFilter
import com.nadi2.client.data.audit.AuditRange
import com.nadi2.client.ui.LabelledField
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.SelectField
import com.nadi2.client.ui.SelectOption
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Chip
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.files.rememberFileSaver
import com.nadi2.client.ui.formatDay
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.audit_action
import com.nadi2.client.ui.resources.audit_actions
import com.nadi2.client.ui.resources.audit_code
import com.nadi2.client.ui.resources.audit_details
import com.nadi2.client.ui.resources.audit_device
import com.nadi2.client.ui.resources.audit_empty
import com.nadi2.client.ui.resources.audit_event
import com.nadi2.client.ui.resources.audit_export
import com.nadi2.client.ui.resources.audit_export_error
import com.nadi2.client.ui.resources.audit_ip
import com.nadi2.client.ui.resources.audit_load_error
import com.nadi2.client.ui.resources.audit_more
import com.nadi2.client.ui.resources.audit_no_match
import com.nadi2.client.ui.resources.audit_outcome
import com.nadi2.client.ui.resources.audit_people
import com.nadi2.client.ui.resources.audit_person
import com.nadi2.client.ui.resources.audit_range
import com.nadi2.client.ui.resources.audit_space
import com.nadi2.client.ui.resources.audit_target
import com.nadi2.client.ui.resources.audit_type
import com.nadi2.client.ui.resources.audit_when
import com.nadi2.client.ui.resources.audit_who
import com.nadi2.client.ui.resources.settings_activity_log
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/** Settings, Activity log. */
class ActivityLogArea(private val viewModel: ActivityLogViewModel) : SettingsArea {
    override fun open() = viewModel.load()

    override fun leave() = viewModel.leave()

    override fun back(): Boolean = viewModel.back()

    @Composable
    override fun pages(): List<SettingsAreaPage> {
        val state by viewModel.state.collectAsState()
        val event = state.event
        return buildList {
            add(SettingsAreaPage("log", stringResource(Res.string.settings_activity_log)) { LogPage(viewModel, state) })
            if (event != null) add(SettingsAreaPage("event", stringResource(Res.string.audit_event)) { EventPage(event) })
        }
    }
}

@Composable
private fun LogPage(viewModel: ActivityLogViewModel, state: ActivityLogState) {
    if (state.refused) return ErrorLine(stringResource(Res.string.audit_load_error))
    Filters(state.filter, state.choices, viewModel::narrow)
    if (state.exportFailed) ErrorLine(stringResource(Res.string.audit_export_error))
    if (state.failed) RetryLine(stringResource(Res.string.audit_load_error), viewModel::retry)
    val events = state.events
    if (events == null) {
        if (state.loading) Spinner()
        return
    }
    if (events.isEmpty()) EmptyState(stringResource(if (state.filtered) Res.string.audit_no_match else Res.string.audit_empty), "", Modifier.fillMaxWidth(), icon = Nadi2Icons.FileText)
    val zone = TimeZone.currentSystemDefault()
    val labels = chatTimeLabels()
    val byDay = events.groupBy { event -> Instant.parseOrNull(event.createdAt)?.toLocalDateTime(zone)?.date }
    for (day in byDay.values) {
        val rows = day.map { event ->
            val time = Instant.parseOrNull(event.createdAt)?.toLocalDateTime(zone)?.time?.let(labels::time)
            Triple(event, event.sentence(), listOfNotNull(event.who(), time).joinToString(", "))
        }
        SettingsSection(Instant.parseOrNull(day.first().createdAt)?.let { formatDay(it, Clock.System.now(), zone, labels) }) {
            for ((event, sentence, detail) in rows) row(
                sentence, subtitle = detail, onClick = { viewModel.open(event) },
                trailing = if (event.outcome.label == null) SettingsTrailing.Chevron else SettingsTrailing.Custom { Outcome(event) },
            )
        }
    }
    if (state.cursor != null && !state.failed) Row { Nadi2Button(stringResource(Res.string.audit_more), viewModel::more, variant = ButtonVariant.SECONDARY, busy = state.loading) }
    if (events.isNotEmpty()) Export(viewModel, state)
}

/** The person's or bot's name, and which kind it is when it is not a person. */
@Composable
private fun AuditEvent.who(): String {
    val kind = stringResource(actorType.label)
    val name = actor ?: return kind
    return if (actorType == AuditActorType.USER || name.equals(kind, ignoreCase = true)) name else "$name ($kind)"
}

@Composable
private fun Outcome(event: AuditEvent) {
    event.outcome.label?.let { Chip(stringResource(it), color = Nadi2Theme.colors.destructive) }
}

@Composable
private fun Filters(filter: AuditFilter, choices: AuditChoices?, onChange: (AuditFilter) -> Unit) {
    val people = listOf(SelectOption("", stringResource(Res.string.audit_people))) + choices?.actors.orEmpty().map { SelectOption(it.id, it.name) }
    val actions = listOf(SelectOption("", stringResource(Res.string.audit_actions))) +
        choices?.actions.orEmpty().map { SelectOption(it, auditActionLabel(it)) }.sortedBy { it.label.lowercase() }
    val ranges = AuditRange.entries.map { SelectOption(it.name, stringResource(it.label)) }

    @Composable
    fun Choice(label: String, options: List<SelectOption>, value: String, modifier: Modifier, onSelect: (String) -> Unit) =
        LabelledField(label, modifier) { SelectField(label, options, value, onSelect, Modifier.fillMaxWidth()) }

    val person = @Composable { modifier: Modifier -> Choice(stringResource(Res.string.audit_person), people, filter.actorId.orEmpty(), modifier) { onChange(filter.copy(actorId = it.ifEmpty { null })) } }
    val action = @Composable { modifier: Modifier -> Choice(stringResource(Res.string.audit_action), actions, filter.action.orEmpty(), modifier) { onChange(filter.copy(action = it.ifEmpty { null })) } }
    val range = @Composable { modifier: Modifier -> Choice(stringResource(Res.string.audit_range), ranges, filter.range.name, modifier) { onChange(filter.copy(range = AuditRange.valueOf(it))) } }
    if (Nadi2Theme.isDesktop) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        person(Modifier.weight(1f))
        action(Modifier.weight(1f))
        range(Modifier.weight(1f))
    } else Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
            person(Modifier.weight(1f))
            range(Modifier.weight(1f))
        }
        action(Modifier.fillMaxWidth())
    }
}

/** The whole log as a file, whatever is chosen above. */
@Composable
private fun Export(viewModel: ActivityLogViewModel, state: ActivityLogState) {
    var notice by remember { mutableStateOf<String?>(null) }
    val save = rememberFileSaver { notice = it }
    val export = stringResource(Res.string.audit_export)
    SettingsSection(null, footer = notice) {
        row(export, icon = Nadi2Icons.Download, trailing = if (state.exporting) SettingsTrailing.Custom { Spinner() } else null, onClick = {
            notice = null
            viewModel.export { save("activity-log", "nadi-bot-activity-log.jsonl", it) }
        })
    }
}

/** Everything the log holds about one event. */
@Composable
private fun EventPage(event: AuditEvent) {
    val zone = TimeZone.currentSystemDefault()
    val labels = chatTimeLabels()
    val at = Instant.parseOrNull(event.createdAt)?.toLocalDateTime(zone)
    val rows = listOf(
        stringResource(Res.string.audit_action) to event.sentence(),
        stringResource(Res.string.audit_outcome) to event.outcome.label?.let { stringResource(it) },
        stringResource(Res.string.audit_when) to (at?.let { "${labels.date(it.date, withYear = true)}, ${labels.time(it.time)}" } ?: event.createdAt),
        stringResource(Res.string.audit_who) to event.actor,
        stringResource(Res.string.audit_type) to stringResource(event.actorType.label),
        stringResource(Res.string.audit_target) to event.target,
        stringResource(Res.string.audit_space) to event.spaceName,
        stringResource(Res.string.audit_ip) to event.ip,
        stringResource(Res.string.audit_device) to event.userAgent,
        stringResource(Res.string.audit_code) to event.action,
    )
    SettingsSection(null) {
        for ((label, value) in rows) if (!value.isNullOrBlank()) custom { Fact(label, value) }
    }
    val details = event.details
    if (details.isNotEmpty()) SettingsSection(stringResource(Res.string.audit_details)) {
        for ((label, value) in details) custom { Fact(label, value) }
    }
}

@Composable
private fun Fact(label: String, value: String) = Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.sm)) {
    Text(label, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
    Text(value, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
}
