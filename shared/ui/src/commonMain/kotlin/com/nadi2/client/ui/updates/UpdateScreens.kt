package com.nadi2.client.ui.updates

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.data.update.AppUpdates
import com.nadi2.client.data.update.UpdatePhase
import com.nadi2.client.data.update.UpdateProblem
import com.nadi2.client.data.update.UpdateState
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.components.BusyIcon
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.HoverLabel
import com.nadi2.client.ui.components.HoverLabelPlace
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.dialogTitleStyle
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.menu_updates_check
import com.nadi2.client.ui.resources.menu_updates_checking
import com.nadi2.client.ui.resources.menu_updates_downloading
import com.nadi2.client.ui.resources.menu_updates_installing
import com.nadi2.client.ui.resources.menu_updates_restart
import com.nadi2.client.ui.resources.updates_app
import com.nadi2.client.ui.resources.updates_ask_current
import com.nadi2.client.ui.resources.updates_ask_downloading
import com.nadi2.client.ui.resources.updates_ask_failed
import com.nadi2.client.ui.resources.updates_ask_install_failed
import com.nadi2.client.ui.resources.updates_ask_ok
import com.nadi2.client.ui.resources.updates_ask_ready
import com.nadi2.client.ui.resources.updates_ask_restart
import com.nadi2.client.ui.resources.updates_auto
import com.nadi2.client.ui.resources.updates_auto_detail
import com.nadi2.client.ui.resources.updates_check
import com.nadi2.client.ui.resources.updates_checking
import com.nadi2.client.ui.resources.updates_current
import com.nadi2.client.ui.resources.updates_downloading
import com.nadi2.client.ui.resources.updates_downloading_percent
import com.nadi2.client.ui.resources.updates_idle
import com.nadi2.client.ui.resources.updates_idle_detail
import com.nadi2.client.ui.resources.updates_later
import com.nadi2.client.ui.resources.updates_percent
import com.nadi2.client.ui.resources.updates_problem_disk
import com.nadi2.client.ui.resources.updates_problem_failed
import com.nadi2.client.ui.resources.updates_problem_move
import com.nadi2.client.ui.resources.updates_problem_none
import com.nadi2.client.ui.resources.updates_problem_not_installed
import com.nadi2.client.ui.resources.updates_problem_off
import com.nadi2.client.ui.resources.updates_problem_offline
import com.nadi2.client.ui.resources.updates_problem_unverified
import com.nadi2.client.ui.resources.updates_restart
import com.nadi2.client.ui.resources.updates_restarting
import com.nadi2.client.ui.resources.updates_title
import com.nadi2.client.ui.resources.updates_version
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The updater of an app that has one of its own; null where a store updates it. */
val LocalAppUpdates = staticCompositionLocalOf<AppUpdates?> { null }

@Composable
internal fun UpdateProblem.text(): String = stringResource(
    when (this) {
        UpdateProblem.TURNED_OFF -> Res.string.updates_problem_off
        UpdateProblem.NOT_INSTALLED -> Res.string.updates_problem_not_installed
        UpdateProblem.NO_RELEASES -> Res.string.updates_problem_none
        UpdateProblem.MOVE_TO_APPLICATIONS -> Res.string.updates_problem_move
        UpdateProblem.DISK_FULL -> Res.string.updates_problem_disk
        UpdateProblem.UNVERIFIED -> Res.string.updates_problem_unverified
        UpdateProblem.FAILED -> Res.string.updates_problem_failed
        UpdateProblem.UNREACHABLE -> Res.string.updates_problem_offline
    },
)

/** The menu's name for what the updater would do now. */
@Composable
fun updateMenuLabel(phase: UpdatePhase): String = stringResource(
    when (phase) {
        UpdatePhase.CHECKING -> Res.string.menu_updates_checking
        UpdatePhase.AVAILABLE, UpdatePhase.DOWNLOADING -> Res.string.menu_updates_downloading
        UpdatePhase.READY -> Res.string.menu_updates_restart
        UpdatePhase.INSTALLING -> Res.string.menu_updates_installing
        else -> Res.string.menu_updates_check
    },
)

/** Settings, Updates: the installed version, a check, and the two choices. */
class UpdatesArea(private val updates: AppUpdates) : SettingsArea {
    override fun open() = Unit

    override fun back() = false

    @Composable
    override fun pages(): List<SettingsAreaPage> = listOf(
        SettingsAreaPage(this, stringResource(Res.string.updates_title)) {
            val state by updates.state.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()
            // What the last check from here said; the state says nothing about a check that was too soon.
            var answer by remember { mutableStateOf<UpdateState?>(null) }
            UpdatesPage(
                state,
                answer,
                onCheck = {
                    answer = null
                    scope.launch { answer = updates.check(asked = true) }
                },
                onRestart = updates::restart,
                onAuto = updates::setAutoUpdate,
                onWhenIdle = updates::setRestartWhenIdle,
            )
        },
    )
}

/** [answer] is what the last check the person asked for here found. */
@Composable
fun UpdatesPage(state: UpdateState, answer: UpdateState?, onCheck: () -> Unit, onRestart: () -> Unit, onAuto: (Boolean) -> Unit, onWhenIdle: (Boolean) -> Unit) {
    val colors = Nadi2Theme.colors
    val restarting = state.phase == UpdatePhase.INSTALLING
    val ready = state.phase == UpdatePhase.READY
    val problem = state.problem ?: answer?.problem?.takeIf { state.phase == UpdatePhase.IDLE }
    val status = when {
        problem != null -> problem.text()
        state.downloading -> stringResource(Res.string.updates_percent, state.percent ?: 0)
        state.phase == UpdatePhase.IDLE && answer?.phase == UpdatePhase.IDLE -> stringResource(Res.string.updates_current)
        else -> null
    }
    val version = stringResource(Res.string.updates_version, state.currentVersion)
    val auto = stringResource(Res.string.updates_auto)
    val autoDetail = stringResource(Res.string.updates_auto_detail)
    val idle = stringResource(Res.string.updates_idle)
    val idleDetail = stringResource(Res.string.updates_idle_detail)
    SettingsSection(stringResource(Res.string.updates_app)) {
        custom {
            Row(
                Modifier.fillMaxWidth().heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(version, color = colors.foreground, style = Nadi2Theme.type.control)
                    if (status != null) Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.mutedForeground, style = Nadi2Theme.type.caption)
                }
                Nadi2Button(
                    stringResource(
                        when {
                            restarting -> Res.string.updates_restarting
                            ready -> Res.string.updates_restart
                            state.downloading -> Res.string.updates_downloading
                            state.phase == UpdatePhase.CHECKING -> Res.string.updates_checking
                            else -> Res.string.updates_check
                        },
                    ),
                    if (ready) onRestart else onCheck,
                    variant = if (ready || restarting) ButtonVariant.PRIMARY else ButtonVariant.SECONDARY,
                    size = ButtonSize.SMALL,
                    busy = restarting,
                    enabled = !state.downloading && state.phase != UpdatePhase.CHECKING && state.problem != UpdateProblem.TURNED_OFF && state.problem != UpdateProblem.NOT_INSTALLED,
                )
            }
        }
        row(auto, subtitle = autoDetail, trailing = SettingsTrailing.Switch(state.autoUpdate, onAuto))
        row(idle, subtitle = idleDetail, trailing = SettingsTrailing.Switch(state.restartWhenIdle, state.autoUpdate, onWhenIdle))
    }
}

/** In the icon bar while a new version is on its way or ready: how far it is, and then the way to install it. */
@Composable
internal fun UpdateRailButton(updates: AppUpdates) {
    val state by updates.state.collectAsStateWithLifecycle()
    UpdateRailButton(state, updates::restart)
}

@Composable
fun UpdateRailButton(state: UpdateState, onInstall: () -> Unit) {
    val installing = state.phase == UpdatePhase.INSTALLING
    val ready = state.phase == UpdatePhase.READY
    if (!state.downloading && !installing && !ready) return
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val label = when {
        state.downloading -> stringResource(Res.string.updates_downloading_percent, state.percent ?: 0)
        installing -> stringResource(Res.string.updates_restarting)
        else -> stringResource(Res.string.updates_restart)
    }
    HoverLabel(label, HoverLabelPlace.END) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(Nadi2Radius.inset))
                .background(if (hovered && ready) colors.accent else Color.Transparent)
                .hoverable(interaction)
                .clickable(interaction, indication = null, enabled = ready, role = Role.Button, onClick = onInstall)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            if (state.downloading) {
                Canvas(Modifier.size(26.dp)) {
                    val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
                    val inset = stroke.width / 2
                    val size = Size(size.width - stroke.width, size.height - stroke.width)
                    drawArc(colors.border, 0f, 360f, useCenter = false, topLeft = Offset(inset, inset), size = size, style = stroke)
                    drawArc(colors.foreground, -90f, 3.6f * (state.percent ?: 0), useCenter = false, topLeft = Offset(inset, inset), size = size, style = stroke)
                }
            }
            if (installing) BusyIcon(18.dp, colors.mutedForeground) else Nadi2Icon(Nadi2Icons.Download, if (state.downloading) 12.dp else 19.dp, if (ready) colors.foreground else colors.mutedForeground)
        }
    }
}

/**
 * The note that a new version is ready, in the window's corner until the person restarts or puts
 * it off. A download that went wrong shows here too.
 */
@Composable
fun UpdateNote(updates: AppUpdates, modifier: Modifier = Modifier) {
    val state by updates.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var putOff by remember { mutableStateOf<String?>(null) }
    // A new problem is told even when the version was put off.
    LaunchedEffect(state.problem) { if (state.problem != null) putOff = null }
    if (state.wantsNote && putOff != state.availableVersion) {
        UpdateNoteCard(
            state,
            onAct = { if (state.phase == UpdatePhase.READY) updates.restart() else scope.launch { updates.check(asked = true) } },
            onLater = { putOff = state.availableVersion },
            modifier = modifier,
        )
    }
}

private val UpdateState.wantsNote: Boolean
    get() = phase == UpdatePhase.READY || phase == UpdatePhase.INSTALLING || problem != null && availableVersion != null

@Composable
fun UpdateNoteCard(state: UpdateState, onAct: () -> Unit, onLater: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    val installing = state.phase == UpdatePhase.INSTALLING
    Column(
        modifier.widthIn(max = 320.dp).clip(shape).background(colors.dialog).hairline(colors.cardOutline, shape).padding(Nadi2Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        Text(
            state.problem?.text() ?: stringResource(Res.string.updates_ask_ready, state.availableVersion.orEmpty()),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = colors.foreground,
            style = Nadi2Theme.type.secondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Nadi2Button(
                stringResource(if (installing) Res.string.updates_restarting else if (state.phase == UpdatePhase.READY) Res.string.updates_restart else Res.string.updates_check),
                onAct,
                busy = installing,
            )
            Nadi2Button(stringResource(Res.string.updates_later), onLater, variant = ButtonVariant.GHOST, enabled = !installing)
        }
    }
}

/** What "Check for Updates…" in the menu found. */
@Composable
fun UpdateDialogs(check: UpdateMenuCheck) {
    val answer by check.answer.collectAsStateWithLifecycle()
    answer?.let { Nadi2Dialog(check::dismiss) { UpdateAnswerContent(it, check::restart, check::dismiss) } }
}

@Composable
fun UpdateAnswerContent(answer: UpdateAnswer, onRestart: () -> Unit, onDismiss: () -> Unit) {
    when (answer) {
        is UpdateAnswer.Downloading -> Told(stringResource(Res.string.updates_ask_downloading, answer.version), null, onDismiss)
        is UpdateAnswer.Ready -> ConfirmContent(
            stringResource(Res.string.updates_ask_ready, answer.version),
            message = null,
            confirmLabel = stringResource(Res.string.updates_ask_restart),
            onConfirm = onRestart,
            onDismiss = onDismiss,
            dismissLabel = stringResource(Res.string.updates_later),
        )
        is UpdateAnswer.Current -> Told(stringResource(Res.string.updates_ask_current), stringResource(Res.string.updates_version, answer.version), onDismiss)
        is UpdateAnswer.Failed -> Told(
            stringResource(if (answer.state.phase == UpdatePhase.READY) Res.string.updates_ask_install_failed else Res.string.updates_ask_failed),
            answer.state.problem?.text(),
            onDismiss,
        )
    }
}

/** Something to know, with one button. */
@Composable
private fun Told(title: String, detail: String?, onDismiss: () -> Unit) = DialogSurface(width = 380.dp) {
    Text(title, color = Nadi2Theme.colors.foreground, style = dialogTitleStyle)
    if (detail != null) Text(detail, Modifier.padding(top = Nadi2Spacing.xs), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
    Nadi2Button(stringResource(Res.string.updates_ask_ok), onDismiss, Modifier.align(Alignment.End).padding(top = Nadi2Spacing.lg))
}
