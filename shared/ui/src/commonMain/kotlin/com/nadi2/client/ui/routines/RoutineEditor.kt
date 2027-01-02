@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nadi2.client.ui.routines

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.readableModelName
import com.nadi2.client.data.bots.thinkingOptions
import com.nadi2.client.data.routines.CronFreq
import com.nadi2.client.data.routines.CronUnit
import com.nadi2.client.data.routines.DraftProblem
import com.nadi2.client.data.routines.ONCE_CRON
import com.nadi2.client.data.routines.Routine
import com.nadi2.client.data.routines.RoutineDraft
import com.nadi2.client.data.routines.SCHEDULE_TIMES
import com.nadi2.client.data.routines.SaveResult
import com.nadi2.client.data.routines.cronFromPreset
import com.nadi2.client.data.routines.cronIntervalAmounts
import com.nadi2.client.data.routines.formatCron
import com.nadi2.client.data.routines.isOneShot
import com.nadi2.client.data.routines.presetFromCron
import com.nadi2.client.data.routines.scheduleUsesTime
import com.nadi2.client.ui.ProfilePage
import com.nadi2.client.ui.apps.LARGE_ROW_TEXT
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2Switch
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.thinkingName
import kotlinx.coroutines.flow.drop
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * A routine to change, or a new one: on a phone Save is in the bar and Ends, Advanced and the run
 * history open from rows; on a computer Ends sits in the page, Advanced opens under the sliders,
 * and the latest runs are at the bottom.
 */
@Composable
fun RoutineEditorPage(
    viewModel: RoutinesViewModel,
    step: ProfileStep.Editor,
    botName: String,
    wide: Boolean,
    catalog: ModelCatalog,
    onClose: () -> Unit,
    onBack: () -> Unit,
    open: (ProfileStep) -> Unit,
    /** The latest runs, at the bottom of the page on a computer. */
    history: @Composable (Routine) -> Unit,
    /** The time of the latest run, beside Run history on a phone. */
    lastRun: @Composable (Routine) -> String?,
) {
    val state by viewModel.state.collectAsState()
    val context by viewModel.context.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadContext() }
    val opened = remember(step, state.loaded) { step.routineId?.let { viewModel.store.routine(it) } }
    if (step.routineId != null && opened == null) {
        // Opened before the list arrived, or deleted meanwhile.
        LaunchedEffect(state.loaded, state.routines) {
            if (state.loaded && viewModel.store.routine(step.routineId) == null) onBack()
        }
        ProfilePage(stringResource(Res.string.routine_title), wide, onClose, onBack) { Spinner() }
        return
    }
    val copyName = stringResource(Res.string.routine_copy_name, "%1\$s")
    val zone = remember { TimeZone.currentSystemDefault().id }
    val start = remember(step) {
        when {
            opened != null -> RoutineDraft.from(opened)
            step.copyOf != null -> viewModel.store.routine(step.copyOf)?.let { RoutineDraft.copyOf(it) { name -> copyName.replace("%1\$s", name) } } ?: RoutineDraft.new(zone)
            else -> RoutineDraft.new(zone)
        }
    }
    // Words it was started with are not saved yet, so leaving asks about them.
    val filled = remember(step) { step.start?.let { start.copy(name = it.name, prompt = it.prompt) } ?: start }
    var original by remember(step) { mutableStateOf(opened) }
    var baseline by remember(step) { mutableStateOf(start) }
    var draft by remember(step) { mutableStateOf(filled) }
    var message by remember(step) { mutableStateOf<String?>(null) }
    var saving by remember(step) { mutableStateOf(false) }
    var discarding by remember(step) { mutableStateOf(false) }
    var deleting by remember(step) { mutableStateOf(false) }
    val live = original?.let { o -> state.routines.firstOrNull { it.id == o.id } } ?: original
    val editable = original?.editable ?: true
    val canAddInbound = original?.canUseInboundTriggers ?: (context?.canAddInbound ?: false)
    val desktop = Nadi2Theme.isDesktop
    val problemText = problemTexts()
    val changedText = stringResource(Res.string.routine_changed)

    val save: () -> Unit = save@{
        if (saving) return@save
        val problems = draft.problems()
        if (problems.isNotEmpty()) {
            message = problemText.getValue(problems.first())
            return@save
        }
        message = null
        saving = true
        viewModel.save(original, draft) { result ->
            saving = false
            when (result) {
                is SaveResult.Saved -> onBack()
                is SaveResult.Refused -> message = result.message
                is SaveResult.Changed -> {
                    // The edits stay; the next save sends what differs from the routine as it is now.
                    result.latest?.let {
                        original = it
                        baseline = RoutineDraft.from(it)
                    }
                    message = changedText
                }
            }
        }
    }
    val dirty = draft != baseline
    val leave: () -> Unit = { if (dirty && editable) discarding = true else onBack() }

    ProfilePage(
        stringResource(Res.string.routine_title), wide, onClose, onBack = leave,
        actions = {
            if (!wide && editable) {
                Nadi2Button(stringResource(Res.string.routine_save), save, variant = ButtonVariant.GHOST, enabled = !saving, busy = saving)
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(if (desktop) 14.dp else 18.dp)) {
            TopActions(
                live = live,
                draft = draft,
                editable = editable,
                starting = live?.id?.let { it in viewModel.starting.collectAsState().value } ?: false,
                onActive = { on ->
                    draft = draft.copy(active = on)
                    original?.let {
                        // A saved routine switches at once, as in the list.
                        baseline = baseline.copy(active = on)
                        viewModel.setActive(it.id, on)
                    }
                },
                onRunNow = { live?.let { viewModel.runNow(it.id) } },
                onCopy = { live?.let { open(ProfileStep.Editor(null, copyOf = it.id)) } },
                onDelete = { deleting = true },
            )
            if (!editable) NotYoursLine(live?.runsAs?.name)
            if (!desktop) message?.let { MessageLine(it) }
            NameAndInstruction(draft, editable) { draft = it(draft) }
            WhenToRun(
                draft = draft,
                editable = editable,
                canAddInbound = canAddInbound,
                context = context,
                botName = botName,
                viewModel = viewModel,
                onDraft = { draft = it(draft) },
                advanced = { AdvancedContent(draft, catalog, editable) { draft = it(draft) } },
            )
            if (desktop) {
                EndsInline(draft, editable) { draft = draft.copy(endsAt = it) }
                if (editable) {
                    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                        Nadi2Button(stringResource(Res.string.routine_save), save, size = ButtonSize.SMALL, enabled = !saving, busy = saving)
                        message?.let { MessageLine(it) }
                    }
                }
                live?.let { history(it) }
            } else {
                PhoneRows(
                    draft = draft,
                    catalog = catalog,
                    editable = editable,
                    lastRun = live?.let { lastRun(it) },
                    hasHistory = live != null,
                    onEnds = { draft = draft.copy(endsAt = it) },
                    onDraft = { draft = it(draft) },
                    onHistory = { live?.let { open(ProfileStep.History(it.id)) } },
                )
            }
            if (!editable && live != null) {
                Nadi2Button(
                    stringResource(Res.string.routine_make_copy),
                    { open(ProfileStep.Editor(null, copyOf = live.id)) },
                    Modifier.fillMaxWidth(),
                    icon = Nadi2Icons.Copy,
                    pill = !desktop,
                    height = if (desktop) null else 48.dp,
                )
            }
        }
    }
    if (discarding) {
        ConfirmDialog(
            title = stringResource(Res.string.routine_discard_title),
            message = stringResource(Res.string.routine_discard_text),
            confirmLabel = stringResource(Res.string.routine_discard),
            onConfirm = {
                discarding = false
                onBack()
            },
            onDismiss = { discarding = false },
            destructive = true,
        )
    }
    if (deleting && live != null) {
        DeleteRoutineDialog(live.name, onConfirm = {
            deleting = false
            viewModel.remove(live.id, onRemoved = onBack)
        }, onDismiss = { deleting = false })
    }
}

@Composable
private fun problemTexts(): Map<DraftProblem, String> = mapOf(
    DraftProblem.NAME_MISSING to stringResource(Res.string.routine_problem_name),
    DraftProblem.PROMPT_MISSING to stringResource(Res.string.routine_problem_prompt),
    DraftProblem.TRIGGER_MISSING to stringResource(Res.string.routine_problem_trigger),
    DraftProblem.PHRASES to stringResource(Res.string.routine_problem_phrases),
    DraftProblem.CRON_INVALID to stringResource(Res.string.routine_problem_cron),
)

@Composable
private fun MessageLine(text: String) {
    Text(text, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.secondary)
}

/** Active, then Run now and the "..." menu on a phone, or Delete and Run now on a computer. */
@Composable
private fun TopActions(
    live: Routine?,
    draft: RoutineDraft,
    editable: Boolean,
    starting: Boolean,
    onActive: (Boolean) -> Unit,
    onRunNow: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    // Large words leave no room beside the label, so the button goes under it.
    val stacked = !desktop && LocalDensity.current.fontScale > LARGE_ROW_TEXT
    val runNow: @Composable (Modifier) -> Unit = { modifier ->
        Nadi2Button(
            stringResource(Res.string.routine_run_now), onRunNow, modifier,
            variant = ButtonVariant.SECONDARY, size = if (desktop) ButtonSize.SMALL else ButtonSize.DEFAULT, icon = Nadi2Icons.Play,
            enabled = !starting, busy = starting, pill = !desktop, wrap = !desktop,
        )
    }
    Column(Modifier.fillMaxWidth().padding(top = if (desktop) 0.dp else Nadi2Spacing.xs), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Nadi2Switch(live?.active ?: draft.active, onActive)
            // The label takes the room it needs first, and the buttons share what is left.
            Text(stringResource(Res.string.routine_active), Modifier.padding(start = Nadi2Spacing.xs), color = colors.foreground, style = Nadi2Theme.type.control, maxLines = 1)
            if (live == null) return@Row
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End)) {
                if (desktop && editable) Nadi2Button(stringResource(Res.string.routine_delete_short), onDelete, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
                if (!stacked) runNow(Modifier)
            }
            if (!desktop && editable) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    Nadi2IconButton(Nadi2Icons.Ellipsis, stringResource(Res.string.routine_more), { menu = true }, Modifier.clip(RoundedCornerShape(50)).background(colors.secondary))
                    Nadi2Dropdown(menu, { menu = false }) {
                        DropdownChoice(stringResource(Res.string.routine_make_copy), icon = Nadi2Icons.Copy) {
                            menu = false
                            onCopy()
                        }
                        DropdownChoice(stringResource(Res.string.routine_delete), icon = Nadi2Icons.Trash2, destructive = true) {
                            menu = false
                            onDelete()
                        }
                    }
                }
            }
        }
        if (stacked && live != null) runNow(Modifier.fillMaxWidth())
    }
}

@Composable
private fun NotYoursLine(owner: String?) {
    val colors = Nadi2Theme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Nadi2Icon(Nadi2Icons.Lock, 16.dp, colors.mutedForeground)
        Text(
            if (owner != null) stringResource(Res.string.routine_not_yours, owner) else stringResource(Res.string.routine_not_yours_unknown),
            color = colors.mutedForeground,
            style = Nadi2Theme.type.secondary,
        )
    }
}

/** A small muted label over a field. */
@Composable
internal fun FieldLabel(text: String, modifier: Modifier = Modifier, note: String? = null, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Text(text, Modifier.semantics { heading() }, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
            if (note != null) Text(note, color = Nadi2Theme.colors.faintForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** A text field whose text goes to [onText] as it is typed. */
@Composable
internal fun rememberSyncedField(initial: String, onText: (String) -> Unit): TextFieldState {
    val field = rememberTextFieldState(initial)
    val latest by rememberUpdatedState(onText)
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.drop(1).collect { latest(it) } }
    return field
}

@Composable
private fun NameAndInstruction(draft: RoutineDraft, editable: Boolean, onDraft: ((RoutineDraft) -> RoutineDraft) -> Unit) {
    val name = rememberSyncedField(draft.name) { text -> onDraft { it.copy(name = text.take(com.nadi2.client.data.routines.ROUTINE_NAME_MAX)) } }
    val prompt = rememberSyncedField(draft.prompt) { text -> onDraft { it.copy(prompt = text) } }
    val nameLabel = stringResource(Res.string.routine_name)
    val promptLabel = stringResource(Res.string.routine_instruction)
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        FieldLabel(nameLabel)
        Nadi2TextField(name, stringResource(Res.string.routine_name_placeholder), enabled = editable, label = nameLabel)
    }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        FieldLabel(promptLabel)
        Nadi2TextField(prompt, stringResource(Res.string.routine_instruction_placeholder), enabled = editable, singleLine = false, minHeight = if (Nadi2Theme.isDesktop) 64.dp else 96.dp, label = promptLabel)
    }
}

/** The card a trigger sits in: filled on a phone, outlined on a computer. */
@Composable
internal fun TriggerCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    onRemove: (() -> Unit)?,
    extra: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.card else Nadi2Radius.group)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (desktop) Modifier.hairline(colors.cardOutline, shape) else Modifier.background(colors.card))
            .padding(horizontal = Nadi2Spacing.md, vertical = Nadi2Spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
            Nadi2Icon(icon, if (desktop) 16.dp else 20.dp, colors.mutedForeground)
            Text(title, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.control, maxLines = 2, overflow = TextOverflow.Ellipsis)
            extra()
            if (onRemove != null) {
                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.routine_remove_trigger), onRemove, tint = colors.mutedForeground, iconSize = 16.dp, square = desktop)
            }
        }
        Column(Modifier.padding(start = if (desktop) 28.dp else 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

/** A button that opens a menu of [choices], such as "Every day" in a schedule. */
@Composable
internal fun <T> ChoiceButton(label: String, choices: List<Pair<String, T>>, selected: T, enabled: Boolean, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Nadi2Theme.dimens.controlRadius)
    Box(modifier) {
        Row(
            Modifier
                .clip(shape)
                .then(if (desktop) Modifier.hairline(colors.input, shape) else Modifier.background(colors.background))
                .clickable(enabled = enabled, role = Role.DropdownList) { expanded = true }
                .heightIn(min = if (desktop) 30.dp else 40.dp)
                .padding(horizontal = Nadi2Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            Text(label, color = if (enabled) colors.foreground else colors.mutedForeground, style = Nadi2Theme.type.control, maxLines = 1)
            Nadi2Icon(Nadi2Icons.ChevronDown, 14.dp, colors.mutedForeground)
        }
        Nadi2Dropdown(expanded, { expanded = false }) {
            choices.forEach { (text, value) ->
                DropdownChoice(text, checked = value == selected, picks = true) {
                    expanded = false
                    onPick(value)
                }
            }
        }
    }
}

/** "When to run" with the zone, a card for each trigger, and Add trigger. */
@Composable
private fun WhenToRun(
    draft: RoutineDraft,
    editable: Boolean,
    canAddInbound: Boolean,
    context: com.nadi2.client.data.routines.RoutineContext?,
    botName: String,
    viewModel: RoutinesViewModel,
    onDraft: ((RoutineDraft) -> RoutineDraft) -> Unit,
    advanced: @Composable () -> Unit,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    var showAdvanced by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FieldLabel(stringResource(Res.string.routine_when), note = draft.timezone, trailing = {
            if (desktop) {
                Nadi2IconButton(Nadi2Icons.SlidersHorizontal, stringResource(Res.string.routine_advanced), { showAdvanced = !showAdvanced }, tint = colors.mutedForeground, iconSize = 16.dp, square = true)
            }
        })
        draft.crons.forEachIndexed { index, cron ->
            ScheduleCard(
                cron = cron,
                editable = editable,
                onChange = { next -> onDraft { d -> d.copy(crons = d.crons.toMutableList().also { it[index] = next }) } },
                onRemove = { onDraft { d -> d.copy(crons = d.crons.filterIndexed { i, _ -> i != index }) } },
            )
        }
        EventTriggerCards(draft, editable, canAddInbound, context, botName, viewModel, onDraft)
        if (editable) AddTrigger(draft, canAddInbound, context, botName, viewModel, onDraft)
        if (desktop && showAdvanced) advanced()
    }
}

/** One schedule: what it says, then How often, and the time or the cron line. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleCard(cron: String, editable: Boolean, onChange: (String) -> Unit, onRemove: () -> Unit) {
    val labels = cronLabels()
    val colors = Nadi2Theme.colors
    val preset = presetFromCron(cron)
    TriggerCard(Nadi2Icons.Clock, formatCron(cron, labels), if (editable) onRemove else null) {
        if (isOneShot(cron)) {
            Text(stringResource(Res.string.routine_one_time), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            return@TriggerCard
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), itemVerticalAlignment = Alignment.CenterVertically) {
            ChoiceButton(
                labels.freq(preset.freq),
                CronFreq.entries.map { labels.freq(it) to it },
                preset.freq,
                editable,
                onPick = { freq -> onChange(cronFromPreset(preset.copy(freq = freq, cron = if (freq == CronFreq.ADVANCED) cron else preset.cron))) },
            )
            if (preset.freq == CronFreq.INTERVAL) {
                ChoiceButton(preset.n.toString(), cronIntervalAmounts(preset.unit, preset.n).map { it.toString() to it }, preset.n, editable, onPick = { onChange(cronFromPreset(preset.copy(n = it))) })
                val units = listOf(
                    stringResource(Res.string.routine_unit_minutes) to CronUnit.MINUTES,
                    stringResource(Res.string.routine_unit_hours) to CronUnit.HOURS,
                    stringResource(Res.string.routine_unit_days) to CronUnit.DAYS,
                )
                ChoiceButton(units.first { it.second == preset.unit }.first, units, preset.unit, editable, onPick = { unit ->
                    val n = cronIntervalAmounts(unit, preset.n).let { if (preset.n in it) preset.n else it.first() }
                    onChange(cronFromPreset(preset.copy(unit = unit, n = n)))
                })
            }
            if (scheduleUsesTime(preset.freq)) {
                Text(stringResource(Res.string.routine_at), color = colors.mutedForeground, style = Nadi2Theme.type.control)
                val times = (SCHEDULE_TIMES + preset.time).distinct()
                ChoiceButton(preset.time, times.map { it to it }, preset.time, editable, onPick = { onChange(cronFromPreset(preset.copy(time = it))) })
            }
        }
        if (preset.freq == CronFreq.ADVANCED && cron != ONCE_CRON) {
            val field = rememberSyncedField(cron) { onChange(it) }
            Nadi2TextField(field, stringResource(Res.string.routine_cron_placeholder), enabled = editable, textStyle = Nadi2Theme.type.mono, label = stringResource(Res.string.routine_how_often))
        }
    }
}

/** When it stops running: a menu in the page on a computer. */
@Composable
private fun EndsInline(draft: RoutineDraft, editable: Boolean, onEnds: (String?) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Text(stringResource(Res.string.routine_ends), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.control)
        val choices = endChoices(draft.endsAt)
        ChoiceButton(choices.firstOrNull { it.second == draft.endsAt }?.first ?: endsText(draft.endsAt), choices, draft.endsAt, editable, onPick = onEnds, modifier = Modifier.width(IntrinsicWidth))
    }
}

private val IntrinsicWidth = 160.dp

/** Never, a week, a month, three months, and the saved date when there is one. */
@Composable
private fun endChoices(current: String?): List<Pair<String, String?>> {
    val now = remember { Clock.System.now() }
    val list = mutableListOf<Pair<String, String?>>(
        stringResource(Res.string.routine_ends_never) to null,
        stringResource(Res.string.routine_ends_week) to (now + 7.days).toString(),
        stringResource(Res.string.routine_ends_month) to (now + 30.days).toString(),
        stringResource(Res.string.routine_ends_3months) to (now + 91.days).toString(),
    )
    if (current != null && list.none { it.second == current }) list.add(1, endsText(current) to current)
    return list
}

@Composable
internal fun endsText(endsAt: String?): String {
    val at = parseInstant(endsAt) ?: return stringResource(Res.string.routine_ends_never)
    val labels = chatTimeLabels()
    val local = at.toLocalDateTime(TimeZone.currentSystemDefault())
    return labels.date(local.date, withYear = true)
}

/** Ends, Advanced and Run history, each opening its own choice, on a phone. */
@Composable
private fun PhoneRows(
    draft: RoutineDraft,
    catalog: ModelCatalog,
    editable: Boolean,
    lastRun: String?,
    hasHistory: Boolean,
    onEnds: (String?) -> Unit,
    onDraft: ((RoutineDraft) -> RoutineDraft) -> Unit,
    onHistory: () -> Unit,
) {
    var sheet by remember { mutableStateOf<String?>(null) }
    val endChoices = endChoices(draft.endsAt)
    RoutineCard {
        ValueRow(Nadi2Icons.CalendarDays, stringResource(Res.string.routine_ends), endsText(draft.endsAt), enabled = editable) { sheet = "ends" }
        RowDivider()
        ValueRow(Nadi2Icons.SlidersHorizontal, stringResource(Res.string.routine_advanced), modelText(draft, catalog)) { sheet = "advanced" }
        if (hasHistory) {
            RowDivider()
            ValueRow(Nadi2Icons.Repeat, stringResource(Res.string.routine_history), lastRun.orEmpty(), onClick = onHistory)
        }
    }
    when (sheet) {
        "ends" -> Nadi2BottomSheet({ sheet = null }) {
            SheetTitle(stringResource(Res.string.routine_ends)) { sheet = null }
            endChoices.forEach { (label, value) ->
                SheetChoice(label, checked = value == draft.endsAt) {
                    onEnds(value)
                    sheet = null
                }
            }
            Spacer(Modifier.height(Nadi2Spacing.lg))
        }
        "advanced" -> Nadi2BottomSheet({ sheet = null }) {
            SheetTitle(stringResource(Res.string.routine_advanced)) { sheet = null }
            Column(Modifier.padding(horizontal = Nadi2Spacing.lg).padding(bottom = Nadi2Spacing.xl)) {
                AdvancedContent(draft, catalog, editable, onDraft)
            }
        }
    }
}

@Composable
private fun ValueRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, value: String, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = Nadi2Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Nadi2Icon(icon, 22.dp, colors.mutedForeground, Modifier.padding(end = Nadi2Spacing.xxs))
        Text(title, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.control, maxLines = 1)
        // Measured before the weighted title, so the value and chevron sit at the right edge.
        Text(value, color = colors.mutedForeground, style = Nadi2Theme.type.control, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
}

/** A sheet's title with a round close button, as in the Add trigger mockup. */
@Composable
internal fun SheetTitle(title: String, onClose: () -> Unit) {
    val colors = Nadi2Theme.colors
    Row(Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg + Nadi2Spacing.xs, end = Nadi2Spacing.lg, top = Nadi2Spacing.sm, bottom = Nadi2Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
        Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.common_close), onClose, Modifier.clip(RoundedCornerShape(50)).background(colors.secondary), iconSize = 18.dp)
    }
}

@Composable
internal fun SheetChoice(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, checked: Boolean = false, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 50.dp).padding(horizontal = Nadi2Spacing.lg + Nadi2Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg),
    ) {
        if (icon != null) Nadi2Icon(icon, 22.dp, colors.mutedForeground)
        Text(label, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.control)
        if (checked) Nadi2Icon(Nadi2Icons.Check, 18.dp, colors.link)
    }
}

@Composable
private fun modelText(draft: RoutineDraft, catalog: ModelCatalog): String =
    catalog.find(draft.modelProvider, draft.modelId)?.label ?: draft.modelId?.let { readableModelName(draft.modelProvider, it) } ?: stringResource(Res.string.routine_bots_model)

/** The model and thinking level a routine runs with, whether it runs in the chat, and its memory of items. */
@Composable
private fun AdvancedContent(draft: RoutineDraft, catalog: ModelCatalog, editable: Boolean, onDraft: ((RoutineDraft) -> RoutineDraft) -> Unit) {
    val colors = Nadi2Theme.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            FieldLabel(stringResource(Res.string.routine_model))
            val bots = stringResource(Res.string.routine_bots_model)
            val models = listOf<Pair<String, Pair<String, String>?>>(bots to null) + catalog.models.map { it.label to (it.provider to it.id) }
            val current = if (draft.modelProvider != null && draft.modelId != null) draft.modelProvider to draft.modelId else null
            ChoiceButton(modelText(draft, catalog), models, current, editable, onPick = { pick ->
                onDraft { it.copy(modelProvider = pick?.first, modelId = pick?.second, thinkingLevel = null) }
            })
        }
        val choice = catalog.find(draft.modelProvider, draft.modelId)
        val levels = choice?.thinkingOptions(draft.thinkingLevel).orEmpty()
        if (levels.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                FieldLabel(stringResource(Res.string.routine_thinking))
                val options = listOf<Pair<String, String?>>(stringResource(Res.string.routine_thinking_default) to null) + levels.map { thinkingName(it) to it }
                ChoiceButton(options.firstOrNull { it.second == draft.thinkingLevel }?.first ?: options.first().first, options, draft.thinkingLevel, editable, onPick = { level ->
                    onDraft { it.copy(thinkingLevel = level) }
                })
            }
        }
        SwitchLine(stringResource(Res.string.routine_in_chat), stringResource(Res.string.routine_in_chat_detail), draft.inChat, editable) { on -> onDraft { it.copy(inChat = on) } }
        SwitchLine(stringResource(Res.string.routine_remember), stringResource(Res.string.routine_remember_detail), draft.rememberItems, editable) { on -> onDraft { it.copy(rememberItems = on) } }
    }
}

@Composable
private fun SwitchLine(title: String, detail: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val colors = Nadi2Theme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.foreground, style = Nadi2Theme.type.control)
            Text(detail, color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        }
        Nadi2Switch(checked, onChange, enabled = enabled)
    }
}

/** "+ Add trigger" in a dashed outline. */
@Composable
internal fun DashedButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val radius = if (desktop) Nadi2Radius.card else Nadi2Radius.group
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(radius))
            .drawBehind {
                drawRoundRect(
                    colors.border,
                    cornerRadius = CornerRadius(radius.toPx()),
                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                )
            }
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = if (desktop) 36.dp else 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Nadi2Icon(Nadi2Icons.Plus, if (desktop) 14.dp else 18.dp, colors.foreground)
        Spacer(Modifier.width(Nadi2Spacing.sm))
        Text(label, color = colors.foreground, style = Nadi2Theme.type.control)
    }
}
