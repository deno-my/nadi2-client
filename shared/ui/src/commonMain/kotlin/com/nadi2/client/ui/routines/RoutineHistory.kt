@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nadi2.client.ui.routines

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.routines.Routine
import com.nadi2.client.data.routines.RoutineRun
import com.nadi2.client.data.routines.RoutinesApi
import com.nadi2.client.data.routines.RunHistoryStore
import com.nadi2.client.data.routines.RunOutcome
import com.nadi2.client.data.routines.outcome
import com.nadi2.client.ui.ProfilePage
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.needsyou.NeedsYouWords
import com.nadi2.client.ui.resources.*
import com.nadi2.client.ui.said
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/** A routine's runs, read again when a run starts or ends. */
@Composable
private fun rememberHistory(viewModel: RoutinesViewModel, routine: Routine, firstPage: Int): RunHistoryStore {
    val history = remember(routine.id) { RunHistoryStore(viewModel.api, routine.id, firstPage) }
    LaunchedEffect(history, routine.activeRunId, routine.lastRunAt) { history.load() }
    return history
}

/** "Today, 7:00 AM": when the routine last ran, beside Run history on a phone. */
@Composable
fun lastRunText(routine: Routine): String? {
    val at = parseInstant(routine.lastRunAt) ?: return null
    val labels = chatTimeLabels()
    val zone = TimeZone.currentSystemDefault()
    val local = at.toLocalDateTime(zone)
    val today = Clock.System.now().toLocalDateTime(zone).date
    val day = when (local.date.daysUntil(today)) {
        0 -> labels.today
        1 -> labels.yesterday
        else -> labels.date(local.date, withYear = local.date.year != today.year)
    }
    return stringResource(Res.string.run_at, day, labels.time(local.time))
}

/** The words under a run: how it ended, that it started late, or why it failed. */
@Composable
private fun runDetail(run: RoutineRun): String {
    val outcome = run.outcome()
    if (outcome == RunOutcome.FAILED) {
        val error = run.error?.lineSequence()?.firstOrNull { it.isNotBlank() }
        return if (error != null) stringResource(Res.string.run_failed_with, error) else stringResource(Res.string.run_failed)
    }
    lateMinutes(run)?.let { return stringResource(Res.string.run_late, it) }
    return outcomeText(outcome)
}

/**
 * The latest runs at the bottom of the editor on a computer: the time, a note on the right, and for a
 * failed run its error with Details. A run with a reply opens the chat at it.
 */
@Composable
fun RunHistoryInline(viewModel: RoutinesViewModel, routine: Routine, onOpenRun: (String?, String) -> Unit) {
    val history = rememberHistory(viewModel, routine, RoutinesApi.HISTORY_FIRST_PAGE)
    val state by history.state.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = Nadi2Theme.colors
    Column(Modifier.padding(top = Nadi2Spacing.sm)) {
        Text(stringResource(Res.string.routine_history), Modifier.semantics { heading() }.padding(bottom = Nadi2Spacing.sm), color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
        if (state.loaded && state.runs.isEmpty()) {
            Text(stringResource(Res.string.routine_history_empty), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
        state.runs.forEachIndexed { index, run ->
            if (index > 0) HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.cardOutline)
            InlineRun(run, onOpen = { run.messageId?.let { onOpenRun(run.groupId, it) } })
        }
        state.error?.let { Text(said(it), color = colors.destructive, style = Nadi2Theme.type.caption) }
        if (state.nextCursor != null) {
            Spacer(Modifier.height(Nadi2Spacing.sm))
            Nadi2Button(stringResource(Res.string.routine_load_older), { scope.launch { history.loadOlder() } }, variant = ButtonVariant.OUTLINE, size = ButtonSize.SMALL, busy = state.loading)
        }
    }
}

@Composable
private fun InlineRun(run: RoutineRun, onOpen: () -> Unit) {
    val colors = Nadi2Theme.colors
    val outcome = run.outcome()
    var details by remember(run.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable(enabled = run.messageId != null, role = Role.Button, onClick = onOpen).padding(vertical = Nadi2Spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Text(runTimeText(run), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.control)
            val note = when {
                outcome == RunOutcome.FAILED -> stringResource(Res.string.run_failed)
                lateMinutes(run) != null -> stringResource(Res.string.run_late, lateMinutes(run)!!)
                outcome == RunOutcome.REPLIED -> null
                else -> outcomeText(outcome)
            }
            if (outcome == RunOutcome.WAITING && lateMinutes(run) == null) NeedsYouWords(Nadi2Theme.type.secondary, if (Nadi2Theme.isDesktop) 13.dp else 15.dp)
            else if (note != null) Text(note, color = if (outcome == RunOutcome.FAILED) colors.destructive else colors.mutedForeground, style = Nadi2Theme.type.secondary)
            if (run.messageId != null) Nadi2Icon(Nadi2Icons.ChevronRight, 14.dp, colors.faintForeground)
        }
        val error = run.error
        if (outcome == RunOutcome.FAILED && error != null) {
            Text(error.lineSequence().first { it.isNotBlank() }, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            Row(
                Modifier.clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button) { details = !details }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
            ) {
                Nadi2Icon(if (details) Nadi2Icons.ChevronDown else Nadi2Icons.ChevronRight, 12.dp, colors.mutedForeground)
                Text(stringResource(Res.string.run_details), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            }
            if (details) ErrorBox(error)
        }
    }
}

@Composable
private fun ErrorBox(error: String) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Nadi2Theme.colors.muted).padding(Nadi2Spacing.md)) {
        Text(error, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.mono)
    }
}

/**
 * A routine's runs on their own page on a phone, newest first. A run opens the chat at its reply;
 * a failed one opens a sheet with what went wrong, Copy and Run now.
 */
@Composable
fun RunHistoryPage(
    viewModel: RoutinesViewModel,
    routineId: String,
    wide: Boolean,
    onClose: () -> Unit,
    onBack: () -> Unit,
    onOpenRun: (String?, String) -> Unit,
) {
    val routines by viewModel.state.collectAsState()
    val routine = routines.routines.firstOrNull { it.id == routineId } ?: viewModel.store.routine(routineId)
    val colors = Nadi2Theme.colors
    ProfilePage(stringResource(Res.string.routine_history), wide, onClose, onBack) {
        if (routine == null) return@ProfilePage
        val history = rememberHistory(viewModel, routine, RoutinesApi.HISTORY_PAGE)
        val state by history.state.collectAsState()
        val scope = rememberCoroutineScope()
        var failed by remember { mutableStateOf<RoutineRun?>(null) }
        Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
            Text(routine.name, Modifier.padding(horizontal = Nadi2Spacing.lg), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            if (state.loaded && state.runs.isEmpty()) {
                Text(stringResource(Res.string.routine_history_empty), Modifier.padding(horizontal = Nadi2Spacing.lg), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            }
            if (state.runs.isNotEmpty()) RoutineCard {
                state.runs.forEachIndexed { index, run ->
                    if (index > 0) RowDivider(inset = false)
                    val outcome = run.outcome()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) {
                                when {
                                    outcome == RunOutcome.FAILED -> failed = run
                                    run.messageId != null -> onOpenRun(run.groupId, run.messageId!!)
                                }
                            }
                            .heightIn(min = 60.dp)
                            .padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(runTimeText(run), color = colors.foreground, style = Nadi2Theme.type.control)
                            if (outcome == RunOutcome.WAITING && lateMinutes(run) == null) NeedsYouWords(Nadi2Theme.type.secondary, if (Nadi2Theme.isDesktop) 13.dp else 15.dp)
                            else Text(runDetail(run), color = if (outcome == RunOutcome.FAILED) colors.destructive else colors.mutedForeground, style = Nadi2Theme.type.secondary)
                        }
                        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
                    }
                }
            }
            state.error?.let { Text(said(it), Modifier.padding(horizontal = Nadi2Spacing.lg), color = colors.destructive, style = Nadi2Theme.type.caption) }
            if (state.nextCursor != null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Nadi2Button(stringResource(Res.string.routine_load_older), { scope.launch { history.loadOlder() } }, variant = ButtonVariant.SECONDARY, pill = true, busy = state.loading)
                }
            }
            if (state.runs.isNotEmpty()) {
                Text(stringResource(Res.string.routine_history_hint), Modifier.padding(horizontal = Nadi2Spacing.lg), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            }
        }
        failed?.let { run ->
            FailedRunSheet(run, onRunNow = {
                failed = null
                viewModel.runNow(routine.id)
            }, onDismiss = { failed = null })
        }
    }
}

/** "Run failed": when, what went wrong, the error in full, Copy and Run now. */
@Composable
@Suppress("DEPRECATION")
private fun FailedRunSheet(run: RoutineRun, onRunNow: () -> Unit, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    val clipboard = LocalClipboardManager.current
    val error = run.error.orEmpty()
    Nadi2BottomSheet(onDismiss) {
        SheetTitle(stringResource(Res.string.run_failed_title), onDismiss)
        Column(Modifier.padding(horizontal = Nadi2Spacing.lg + Nadi2Spacing.xs).padding(bottom = Nadi2Spacing.xl), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
            Text(runTimeText(run), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            if (error.isNotBlank()) {
                Text(error.lineSequence().first { it.isNotBlank() }, color = colors.foreground, style = Nadi2Theme.type.body)
                Text(stringResource(Res.string.run_details), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                ErrorBox(error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                Nadi2Button(stringResource(Res.string.routine_copy), { clipboard.setText(AnnotatedString(error)) }, Modifier.weight(1f), variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Copy, pill = true, height = 48.dp)
                Nadi2Button(stringResource(Res.string.routine_run_now), onRunNow, Modifier.weight(1f), icon = Nadi2Icons.Play, pill = true, height = 48.dp)
            }
        }
    }
}
