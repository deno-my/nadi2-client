package com.nadi2.client.ui.routines

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.viewModelScope
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.said
import com.nadi2.client.data.routines.Routine
import com.nadi2.client.data.routines.RoutineContext
import com.nadi2.client.data.routines.RoutineDraft
import com.nadi2.client.data.routines.RoutinesApi
import com.nadi2.client.data.routines.RoutinesStore
import com.nadi2.client.data.routines.SaveResult
import com.nadi2.client.ui.said
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2Switch
import com.nadi2.client.ui.components.OpenSwipe
import com.nadi2.client.ui.components.SwipeAction
import com.nadi2.client.ui.components.SwipeRow
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.components.workingShimmer
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.routine_delete_short
import com.nadi2.client.ui.resources.routine_delete_text
import com.nadi2.client.ui.resources.routine_delete_title
import com.nadi2.client.ui.resources.routine_open_chat
import com.nadi2.client.ui.resources.routine_started
import com.nadi2.client.ui.resources.routines_add
import com.nadi2.client.ui.resources.routines_empty_text
import com.nadi2.client.ui.resources.routines_empty_title
import com.nadi2.client.ui.resources.routines_hint
import com.nadi2.client.ui.resources.routines_hint_desktop
import com.nadi2.client.ui.resources.routines_load_failed
import com.nadi2.client.ui.resources.routines_new
import com.nadi2.client.ui.resources.routines_pause
import com.nadi2.client.ui.resources.routines_resume
import com.nadi2.client.ui.resources.routines_running
import com.nadi2.client.ui.resources.routines_show_all
import com.nadi2.client.ui.resources.routines_stop
import com.nadi2.client.ui.resources.routines_title
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** A run just started from the app, for the "Routine started" toast. */
data class StartedToast(val routineId: String, val groupId: String?, val serial: Long)

/**
 * One bot's routines for the profile, its list page, the editor and the run history. Work outlives
 * the page that asked for it, so a switch pressed just before going back still saves.
 */
class RoutinesViewModel(
    val api: RoutinesApi,
    val botId: String,
    /** Where the work runs; the view model's own scope unless a test gives one. */
    scope: CoroutineScope? = null,
) : ViewModel() {
    private val work: CoroutineScope = scope ?: viewModelScope
    val store = RoutinesStore(api, botId)
    val state = store.state

    private val mutableContext = MutableStateFlow<RoutineContext?>(null)

    /** Who may add which triggers, the bot's address and chat apps; read when the editor first opens. */
    val context: StateFlow<RoutineContext?> = mutableContext.asStateFlow()

    private val mutableToast = MutableStateFlow<StartedToast?>(null)
    val toast: StateFlow<StartedToast?> = mutableToast.asStateFlow()

    /** Routines with a Run now on its way, whose button waits for the answer. */
    private val mutableStarting = MutableStateFlow<Set<String>>(emptySet())
    val starting: StateFlow<Set<String>> = mutableStarting.asStateFlow()

    private var serial = 0L

    fun refresh() {
        work.launch { store.refresh() }
    }

    fun loadContext() {
        if (mutableContext.value != null) return
        work.launch { mutableContext.value = api.context(botId) }
    }

    fun setActive(id: String, on: Boolean) {
        work.launch { store.setActive(id, on) }
    }

    fun stop(id: String) {
        work.launch { store.stop(id) }
    }

    fun remove(id: String, onRemoved: () -> Unit = {}) {
        work.launch { if (store.remove(id)) onRemoved() }
    }

    fun runNow(id: String) {
        if (id in mutableStarting.value) return
        mutableStarting.value += id
        work.launch {
            when (val result = store.runNow(id)) {
                is Nadi2Result.Success -> mutableToast.value = StartedToast(id, result.value.groupId, ++serial)
                is Nadi2Result.Failure -> store.showNotice(result.error.said)
            }
            mutableStarting.value -= id
        }
    }

    fun save(original: Routine?, draft: RoutineDraft, onResult: (SaveResult) -> Unit) {
        work.launch { onResult(store.save(original, draft)) }
    }

    /** Makes sure the bot has a webhook key; [onNewKey] gets it when this made it, to show once. */
    fun ensureWebhook(onNewKey: (String) -> Unit) {
        work.launch {
            when (val result = api.ensureWebhook(botId)) {
                is Nadi2Result.Success -> result.value.secret?.let(onNewKey)
                is Nadi2Result.Failure -> store.showNotice(result.error.said)
            }
        }
    }

    /** Replaces the bot's webhook key; [onNewKey] gets the new one, to show once. */
    fun rotateWebhook(onNewKey: (String) -> Unit, onFailed: (String) -> Unit) {
        work.launch {
            when (val result = api.rotateWebhook(botId)) {
                is Nadi2Result.Success -> result.value.secret?.let(onNewKey)
                is Nadi2Result.Failure -> onFailed(result.error.said)
            }
        }
    }

    fun dismissToast() {
        mutableToast.value = null
    }

    fun dismissNotice() = store.dismissNotice()
}

/** How many routines the profile shows before "Show all". */
const val PROFILE_ROUTINES = 3

/**
 * The profile's Routines: a + to make one, the three that run soonest, and "Show all (N)" when
 * there are more. Nothing shows until the server has answered, so an old server shows no section.
 */
@Composable
fun RoutinesSection(
    viewModel: RoutinesViewModel,
    onNew: () -> Unit,
    onOpen: (Routine) -> Unit,
    onShowAll: () -> Unit,
    label: @Composable (String, @Composable () -> Unit) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    if (!state.loaded) return
    val desktop = Nadi2Theme.isDesktop
    label(stringResource(Res.string.routines_title)) {
        Nadi2IconButton(
            Nadi2Icons.Plus, stringResource(Res.string.routines_new), onNew,
            tint = if (desktop) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.foreground,
            iconSize = if (desktop) 16.dp else 22.dp, square = desktop,
        )
    }
    RoutineCard {
        if (state.routines.isEmpty()) {
            AddRoutineRow(onNew)
        } else {
            state.routines.take(PROFILE_ROUTINES).forEachIndexed { index, routine ->
                if (index > 0) RowDivider()
                RoutineRow(routine, onOpen = { onOpen(routine) }, onActive = { viewModel.setActive(routine.id, it) }, onStop = { viewModel.stop(routine.id) })
            }
            if (state.routines.size > PROFILE_ROUTINES) {
                RowDivider(inset = false)
                ShowAllRow(state.routines.size, onShowAll)
            }
        }
    }
    RoutineNotice(state.notice, viewModel::dismissNotice)
}

/**
 * Every routine of the bot, soonest next run first, and a line on how to make more. On a phone a
 * row swipes right to pause or resume and left to delete, which asks first.
 */
@Composable
fun RoutineListContent(
    viewModel: RoutinesViewModel,
    botName: String,
    onNew: () -> Unit,
    onOpen: (Routine) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    var deleting by remember { mutableStateOf<Routine?>(null) }
    when {
        !state.loaded && state.error != null -> Text(stringResource(Res.string.routines_load_failed), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        !state.loaded -> Unit
        state.routines.isEmpty() -> EmptyState(
            title = stringResource(Res.string.routines_empty_title),
            message = stringResource(Res.string.routines_empty_text, botName),
            modifier = Modifier.padding(top = if (desktop) 48.dp else 120.dp),
            icon = Nadi2Icons.Repeat,
            actionLabel = stringResource(Res.string.routines_new),
            onAction = onNew,
            compact = desktop,
        )
        else -> {
            val openSwipe = remember { OpenSwipe() }
            val pause = stringResource(Res.string.routines_pause)
            val resume = stringResource(Res.string.routines_resume)
            val delete = stringResource(Res.string.routine_delete_short)
            RoutineCard {
                state.routines.forEachIndexed { index, routine ->
                    if (index > 0) RowDivider()
                    val leading = SwipeAction(
                        if (routine.active) pause else resume,
                        if (routine.active) Nadi2Icons.Pause else Nadi2Icons.Play,
                        colors.mutedForeground,
                    ) { viewModel.setActive(routine.id, !routine.active) }
                    val trailing = listOf(SwipeAction(delete, Nadi2Icons.Trash2, colors.destructive) { deleting = routine })
                    val row = @Composable {
                        RoutineRow(
                            routine,
                            onOpen = { onOpen(routine) },
                            onActive = { viewModel.setActive(routine.id, it) },
                            onStop = { viewModel.stop(routine.id) },
                            // VoiceOver and TalkBack offer the swipe actions on the row they focus.
                            modifier = if (desktop) {
                                Modifier
                            } else {
                                Modifier.background(colors.card).semantics {
                                    customActions = (listOf(leading) + trailing).map { action -> CustomAccessibilityAction(action.label) { action.onClick(); true } }
                                }
                            },
                        )
                    }
                    if (desktop) row() else SwipeRow(key = routine.id, openSwipe = openSwipe, leading = leading, trailing = trailing) { row() }
                }
            }
            Text(
                stringResource(if (desktop) Res.string.routines_hint_desktop else Res.string.routines_hint, botName),
                Modifier.padding(start = if (desktop) 0.dp else Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = if (desktop) Nadi2Spacing.md else Nadi2Spacing.sm),
                color = colors.mutedForeground,
                style = Nadi2Theme.type.caption,
            )
        }
    }
    RoutineNotice(state.notice, viewModel::dismissNotice)
    deleting?.let { routine ->
        DeleteRoutineDialog(routine.name, onConfirm = {
            deleting = null
            viewModel.remove(routine.id)
        }, onDismiss = { deleting = null })
    }
}

/** "Delete Morning briefing?": the routine and its runs go, for good. */
@Composable
fun DeleteRoutineDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(Res.string.routine_delete_title, name),
        message = stringResource(Res.string.routine_delete_text),
        confirmLabel = stringResource(Res.string.routine_delete_short),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
    )
}

/** The card the routine rows sit in: filled on a phone, outlined on a computer. */
@Composable
internal fun RoutineCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.card else Nadi2Radius.group)
    Column(
        modifier.fillMaxWidth().clip(shape).then(if (desktop) Modifier.hairline(colors.cardOutline, shape) else Modifier.background(colors.card)),
        content = content,
    )
}

@Composable
internal fun RowDivider(inset: Boolean = true) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    HorizontalDivider(
        Modifier.padding(start = if (desktop || !inset) 0.dp else 52.dp),
        thickness = Nadi2Layout.hairline,
        color = if (desktop) colors.cardOutline else colors.border,
    )
}

/**
 * One routine: what starts it, its name, and when it runs next or why it is off. A run going now
 * reads "Running" as a chat at work does, with a green dot on the icon and Stop in place of the switch.
 */
@Composable
fun RoutineRow(routine: Routine, onOpen: () -> Unit, onActive: (Boolean) -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = if (desktop) 50.dp else 64.dp)
            .padding(horizontal = Nadi2Spacing.lg, vertical = if (desktop) Nadi2Spacing.sm else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Box(Modifier.padding(end = if (desktop) 0.dp else Nadi2Spacing.xxs)) {
            Nadi2Icon(routine.icon(), if (desktop) 18.dp else 22.dp, colors.mutedForeground)
            if (routine.running) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 3.dp, y = 2.dp)
                        .size(if (desktop) 8.dp else 9.dp)
                        .border(1.5.dp, if (desktop) colors.background else colors.card, CircleShape)
                        .clip(CircleShape)
                        .background(colors.workingDot),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(routine.name, color = colors.foreground, style = type.control, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (routine.running) {
                RunningWord()
            } else {
                Text(
                    summaryText(routine),
                    color = if (!routine.active && routine.failurePaused) colors.warning else colors.mutedForeground,
                    style = type.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (routine.running) {
            Nadi2Button(stringResource(Res.string.routines_stop), onStop, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.Square)
        } else {
            Nadi2Switch(routine.active, onActive)
        }
    }
}

/** "Running", with the shimmer of a chat at work. */
@Composable
private fun RunningWord() {
    val colors = Nadi2Theme.colors
    Text(
        stringResource(Res.string.routines_running),
        if (LocalReduceMotion.current) Modifier else Modifier.workingShimmer(),
        color = colors.mutedForeground,
        style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium),
        maxLines = 1,
    )
}

@Composable
private fun AddRoutineRow(onNew: () -> Unit) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onNew).heightIn(min = Nadi2Theme.dimens.settingsRowHeight).padding(horizontal = Nadi2Spacing.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Nadi2Icon(Nadi2Icons.Repeat, if (Nadi2Theme.isDesktop) 18.dp else 22.dp, colors.mutedForeground)
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.routines_add), color = colors.link, style = Nadi2Theme.type.control)
        }
    }
}

@Composable
private fun ShowAllRow(count: Int, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = if (Nadi2Theme.isDesktop) 40.dp else 50.dp).padding(horizontal = Nadi2Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(Res.string.routines_show_all, count), Modifier.weight(1f), color = colors.link, style = Nadi2Theme.type.control)
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
}

/** Why the last change did not work, under the list, for a few seconds. */
@Composable
internal fun RoutineNotice(notice: String?, onDismiss: () -> Unit) {
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(5_000)
            onDismiss()
        }
    }
    val fade = if (LocalReduceMotion.current) 0 else 1
    AnimatedVisibility(notice != null, enter = fadeIn(tween(160 * fade)), exit = fadeOut(tween(220 * fade))) {
        Text(
            said(notice.orEmpty()),
            Modifier.fillMaxWidth().padding(top = Nadi2Spacing.sm, start = if (Nadi2Theme.isDesktop) 0.dp else Nadi2Spacing.lg).semantics { liveRegion = LiveRegionMode.Polite },
            color = Nadi2Theme.colors.destructive,
            style = Nadi2Theme.type.caption,
        )
    }
}

/** "Routine started", with Open chat when the run went to a group, near the bottom for a few seconds. */
@Composable
fun RoutineStartedToast(toast: StartedToast?, onOpenChat: ((String) -> Unit)?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    var shown by remember { mutableStateOf(toast) }
    if (toast != null) shown = toast
    LaunchedEffect(toast?.serial) {
        if (toast != null) {
            delay(4_000)
            onDismiss()
        }
    }
    val fade = if (LocalReduceMotion.current) 0 else 1
    AnimatedVisibility(toast != null, modifier, enter = fadeIn(tween(160 * fade)), exit = fadeOut(tween(220 * fade))) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(colors.primary)
                .padding(start = 16.dp, end = if (shown?.groupId != null && onOpenChat != null) 6.dp else 16.dp, top = 6.dp, bottom = 6.dp)
                .heightIn(min = 30.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            Nadi2Icon(Nadi2Icons.Check, 16.dp, colors.primaryForeground)
            Text(stringResource(Res.string.routine_started), color = colors.primaryForeground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
            val group = shown?.groupId
            if (group != null && onOpenChat != null) {
                Text(
                    stringResource(Res.string.routine_open_chat),
                    Modifier.clip(CircleShape).clickable(role = Role.Button) { onOpenChat(group); onDismiss() }.padding(horizontal = 10.dp, vertical = 4.dp),
                    color = colors.primaryForeground,
                    style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}
