package com.nadi2.client.ui.openwork

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nadi2.client.data.openwork.ItemStatus
import com.nadi2.client.data.openwork.OpenWorkApi
import com.nadi2.client.data.openwork.OpenWorkItem
import com.nadi2.client.data.openwork.OpenWorkResult
import com.nadi2.client.data.openwork.OpenWorkStore
import com.nadi2.client.data.openwork.UndoOffer
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.OpenSwipe
import com.nadi2.client.ui.components.SwipeAction
import com.nadi2.client.ui.components.SwipeRow
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.openwork_add
import com.nadi2.client.ui.resources.openwork_edit
import com.nadi2.client.ui.resources.openwork_empty
import com.nadi2.client.ui.resources.openwork_hint
import com.nadi2.client.ui.resources.openwork_hint_desktop
import com.nadi2.client.ui.resources.openwork_load_failed
import com.nadi2.client.ui.resources.openwork_mark_done
import com.nadi2.client.ui.resources.openwork_marked_done
import com.nadi2.client.ui.resources.openwork_new
import com.nadi2.client.ui.resources.openwork_read_only
import com.nadi2.client.ui.resources.openwork_remove
import com.nadi2.client.ui.resources.openwork_removed
import com.nadi2.client.ui.resources.openwork_reopen
import com.nadi2.client.ui.resources.openwork_show_more
import com.nadi2.client.ui.resources.openwork_status_parked
import com.nadi2.client.ui.resources.openwork_title
import com.nadi2.client.ui.resources.openwork_undo
import com.nadi2.client.ui.routines.RoutineCard
import com.nadi2.client.ui.routines.RoutineNotice
import com.nadi2.client.ui.routines.RowDivider
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * One bot's open work for the profile, its full list and the editor. Work outlives the page that
 * asked for it, so a tick pressed just before going back still saves.
 */
class OpenWorkViewModel(
    val api: OpenWorkApi,
    val botId: String,
    /** Where the work runs; the view model's own scope unless a test gives one. */
    scope: CoroutineScope? = null,
) : ViewModel() {
    private val work: CoroutineScope = scope ?: viewModelScope
    val store = OpenWorkStore(api, botId)
    val state = store.state

    fun refresh() {
        work.launch { store.refresh() }
    }

    fun setStatus(id: String, status: ItemStatus) {
        work.launch { store.setStatus(id, status) }
    }

    fun remove(id: String) {
        work.launch { store.remove(id) }
    }

    fun undo(offer: UndoOffer) {
        work.launch { store.undo(offer) }
    }

    fun add(title: String, notes: String, onResult: (OpenWorkResult) -> Unit) {
        work.launch { onResult(store.add(title, notes)) }
    }

    fun save(original: OpenWorkItem, title: String, notes: String, status: ItemStatus, onResult: (OpenWorkResult) -> Unit) {
        work.launch { onResult(store.save(original, title, notes, status)) }
    }

    fun dismissUndo(serial: Long) = store.dismissUndo(serial)

    fun dismissNotice() = store.dismissNotice()
}

/** A page of open work in the profile's place: the full list, or an item opened on a computer. */
sealed interface OpenWorkStep {
    data object All : OpenWorkStep

    data class Edit(val itemId: String) : OpenWorkStep

    /** The Add sheet on a phone. */
    data object Add : OpenWorkStep
}

/**
 * Where open work is in the profile: its pages, the sheet open on a phone, and whether the inline
 * Add row shows on a computer. Wide layouts open items as pages and add inline; phones use sheets.
 */
@Stable
class OpenWorkNav {
    var wide by mutableStateOf(false)
    var pages by mutableStateOf(listOf<OpenWorkStep>())
    var sheet by mutableStateOf<OpenWorkStep?>(null)
    var adding by mutableStateOf(false)

    fun showAll() {
        pages = pages + OpenWorkStep.All
    }

    fun open(item: OpenWorkItem) {
        if (wide) pages = pages + OpenWorkStep.Edit(item.id) else sheet = OpenWorkStep.Edit(item.id)
    }

    fun add() {
        if (wide) adding = !adding else sheet = OpenWorkStep.Add
    }

    fun back() {
        pages = pages.dropLast(1)
    }
}

@Composable
fun rememberOpenWorkNav(key: Any, wide: Boolean): OpenWorkNav = remember(key) { OpenWorkNav() }.also { it.wide = wide }

/**
 * The profile's Open work: its count and a +, the first three items and "Show more (N)" when there
 * are more. An empty list keeps the section with a line saying what shows here. Nothing shows until
 * the server has answered, so an old server shows no section.
 */
@Composable
fun OpenWorkSection(viewModel: OpenWorkViewModel, nav: OpenWorkNav, botName: String) {
    val state by viewModel.state.collectAsState()
    if (!state.loaded) return
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        OpenWorkLabel(state.items.size, nav::add)
        RoutineCard {
            if (nav.wide && nav.adding) AddInlineRow(viewModel, onDone = { nav.adding = false })
            val shown = OpenWorkStore.preview(state.items)
            if (state.items.isEmpty()) {
                if (nav.wide && nav.adding) RowDivider(inset = false)
                EmptyLine(botName)
            }
            shown.forEachIndexed { index, item ->
                if (index > 0 || (nav.wide && nav.adding)) RowDivider()
                OpenWorkRow(item, state.canEdit, viewModel, onOpen = { nav.open(item) })
            }
            if (state.items.size > shown.size) {
                RowDivider(inset = false)
                ShowMoreRow(state.items.size, nav::showAll)
            }
        }
        if (!state.canEdit && state.items.isNotEmpty()) ReadOnlyLine(botName)
        RoutineNotice(state.notice, viewModel::dismissNotice)
    }
}

/** "Open work 4", with + at its end. */
@Composable
private fun OpenWorkLabel(count: Int, onAdd: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.fillMaxWidth().padding(start = if (desktop) 0.dp else Nadi2Spacing.lg).heightIn(min = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        Text(stringResource(Res.string.openwork_title), Modifier.semantics { heading() }, color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        if (count > 0) Text(count.toString(), Modifier.weight(1f), color = colors.faintForeground, style = Nadi2Theme.type.caption) else Box(Modifier.weight(1f))
        Box(Modifier.height(20.dp).wrapContentHeight(unbounded = true), contentAlignment = Alignment.Center) { AddButton(onAdd) }
    }
}

/** The + that adds an item. */
@Composable
fun AddButton(onAdd: () -> Unit, inBar: Boolean = false) {
    val desktop = Nadi2Theme.isDesktop
    Nadi2IconButton(
        Nadi2Icons.Plus, stringResource(Res.string.openwork_new), onAdd,
        tint = if (desktop) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.foreground,
        iconSize = if (desktop) 16.dp else if (inBar) 24.dp else 22.dp, square = desktop,
    )
}

/**
 * Every item: open ones newest first, then the parked ones with Reopen, and a line on what the list
 * is. On a phone a row swipes right to tick it and left to remove it.
 */
@Composable
fun OpenWorkListContent(viewModel: OpenWorkViewModel, nav: OpenWorkNav, botName: String) {
    val state by viewModel.state.collectAsState()
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    when {
        !state.loaded && state.error != null -> Text(stringResource(Res.string.openwork_load_failed), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        !state.loaded -> Unit
        else -> {
            val openSwipe = remember { OpenSwipe() }
            val done = stringResource(Res.string.openwork_mark_done)
            val reopen = stringResource(Res.string.openwork_reopen)
            val remove = stringResource(Res.string.openwork_remove)
            RoutineCard {
                if (nav.wide && nav.adding) AddInlineRow(viewModel, onDone = { nav.adding = false })
                if (state.items.isEmpty()) {
                    if (nav.wide && nav.adding) RowDivider(inset = false)
                    EmptyLine(botName)
                }
                state.items.forEachIndexed { index, item ->
                    if (index > 0 || (nav.wide && nav.adding)) RowDivider()
                    if (desktop || !state.canEdit) {
                        OpenWorkRow(item, state.canEdit, viewModel, onOpen = { nav.open(item) })
                    } else {
                        val leading = if (item.status == ItemStatus.PARKED) {
                            SwipeAction(reopen, Nadi2Icons.Undo2, colors.mutedForeground) { viewModel.setStatus(item.id, ItemStatus.OPEN) }
                        } else {
                            SwipeAction(done, Nadi2Icons.Check, colors.successFill) { viewModel.setStatus(item.id, ItemStatus.DONE) }
                        }
                        val trailing = listOf(SwipeAction(remove, Nadi2Icons.Trash2, colors.destructive) { viewModel.remove(item.id) })
                        SwipeRow(key = item.id, openSwipe = openSwipe, leading = leading, trailing = trailing) {
                            OpenWorkRow(
                                item, state.canEdit, viewModel, onOpen = { nav.open(item) },
                                // VoiceOver and TalkBack offer the swipe actions on the row they focus.
                                modifier = Modifier.background(colors.card).semantics {
                                    customActions = (listOf(leading) + trailing).map { action -> CustomAccessibilityAction(action.label) { action.onClick(); true } }
                                },
                            )
                        }
                    }
                }
            }
            if (!state.canEdit && state.items.isNotEmpty()) ReadOnlyLine(botName)
            Text(
                stringResource(if (desktop) Res.string.openwork_hint_desktop else Res.string.openwork_hint, botName),
                Modifier.padding(start = if (desktop) 0.dp else Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = if (desktop) Nadi2Spacing.md else Nadi2Spacing.sm),
                color = colors.mutedForeground,
                style = Nadi2Theme.type.caption,
            )
        }
    }
    RoutineNotice(state.notice, viewModel::dismissNotice)
}

/**
 * One item: a round checkbox (or the parked mark), its title, and its notes or "Parked" under it.
 * Ticking fills the box and fades the row before it leaves. A parked item has Reopen; on a computer
 * the pointer shows Edit and Remove. Someone who cannot edit the bot sees the boxes dimmed.
 */
@Composable
fun OpenWorkRow(item: OpenWorkItem, canEdit: Boolean, viewModel: OpenWorkViewModel, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val still = LocalReduceMotion.current
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    var ticked by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(ticked) {
        if (ticked) {
            if (!still) delay(TICK_FADE_MS.toLong())
            viewModel.setStatus(item.id, ItemStatus.DONE)
        }
    }
    val fade by animateFloatAsState(if (ticked) 0.55f else 1f, tween(if (still) 0 else TICK_FADE_MS))
    val parked = item.status == ItemStatus.PARKED
    Row(
        modifier
            .fillMaxWidth()
            .hoverable(hover)
            .background(if (desktop && hovered) colors.accent else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = if (desktop) 44.dp else 56.dp)
            .padding(start = Nadi2Spacing.lg, end = if (desktop) Nadi2Spacing.md else Nadi2Spacing.lg, top = if (desktop) 6.dp else 10.dp, bottom = if (desktop) 6.dp else 10.dp)
            .alpha(fade),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Box(Modifier.width(if (desktop) 18.dp else 24.dp).padding(end = if (desktop) 0.dp else Nadi2Spacing.xxs), contentAlignment = Alignment.Center) {
            if (parked) {
                Nadi2Icon(Nadi2Icons.CirclePause, if (desktop) 17.dp else 22.dp, colors.mutedForeground)
            } else {
                TickBox(ticked, enabled = canEdit && !ticked, onTick = { ticked = true })
            }
        }
        Column(Modifier.weight(1f)) {
            Text(item.title, color = colors.foreground, style = type.control, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val under = if (parked) stringResource(Res.string.openwork_status_parked) else item.notes.lineSequence().firstOrNull { it.isNotBlank() }
            if (under != null) Text(under, color = colors.mutedForeground, style = type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when {
            parked && canEdit -> Nadi2Button(
                stringResource(Res.string.openwork_reopen), { viewModel.setStatus(item.id, ItemStatus.OPEN) },
                variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.Undo2, pill = !desktop,
            )
            desktop && hovered && canEdit -> Row(verticalAlignment = Alignment.CenterVertically) {
                Nadi2IconButton(Nadi2Icons.Pencil, stringResource(Res.string.openwork_edit), onOpen, tint = colors.mutedForeground, iconSize = 13.dp, size = 24.dp, square = true)
                Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.openwork_remove), { viewModel.remove(item.id) }, tint = colors.mutedForeground, iconSize = 14.dp, size = 24.dp, square = true)
            }
        }
    }
}

/** The round checkbox: an outline, or the success green with a check once ticked; dimmed when it cannot be ticked. */
@Composable
private fun TickBox(ticked: Boolean, enabled: Boolean, onTick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val size = if (desktop) 16.dp else 20.dp
    val label = stringResource(Res.string.openwork_mark_done)
    Box(
        Modifier
            .size(if (desktop) 24.dp else 32.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Checkbox, onClick = onTick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .alpha(if (enabled || ticked) 1f else 0.35f)
                .clip(CircleShape)
                .then(
                    if (ticked) {
                        Modifier.background(colors.success)
                    } else {
                        Modifier.background(colors.faintForeground, CircleShape).padding(if (desktop) 1.4.dp else 1.6.dp).clip(CircleShape).background(if (desktop) colors.background else colors.card)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) { if (ticked) Nadi2Icon(Nadi2Icons.Check, if (desktop) 11.dp else 13.dp, androidx.compose.ui.graphics.Color.White) }
    }
}

/** The inline Add row of a computer: a field, "Add item", and Add. Return adds; Escape closes it. */
@Composable
private fun AddInlineRow(viewModel: OpenWorkViewModel, onDone: () -> Unit) {
    val colors = Nadi2Theme.colors
    val field = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    var sending by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val submit: () -> Unit = submit@{
        val title = field.text.toString().trim()
        if (title.isEmpty() || sending) return@submit
        sending = true
        viewModel.add(title, "") { result ->
            sending = false
            if (result is OpenWorkResult.Saved) {
                field.clearText()
                onDone()
            } else if (result is OpenWorkResult.Refused) {
                viewModel.store.showNotice(result.message)
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = Nadi2Spacing.lg, end = Nadi2Spacing.md, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
    ) {
        Box(Modifier.width(18.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(colors.faintForeground).padding(1.4.dp).clip(CircleShape).background(colors.background))
        }
        Nadi2TextField(
            field,
            stringResource(Res.string.openwork_new),
            Modifier.weight(1f).focusRequester(focus).onPreviewKeyEvent { event ->
                when {
                    event.type != KeyEventType.KeyDown -> false
                    event.key == Key.Escape -> {
                        onDone()
                        true
                    }
                    event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                        submit()
                        true
                    }
                    else -> false
                }
            },
            inputTransformation = InputTransformation.maxLength(OpenWorkApi.TITLE_MAX),
        )
        Nadi2Button(stringResource(Res.string.openwork_add), submit, size = ButtonSize.SMALL, enabled = field.text.isNotBlank() && !sending, busy = sending)
    }
}

@Composable
private fun EmptyLine(botName: String) {
    Text(
        stringResource(Res.string.openwork_empty, botName),
        Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = if (Nadi2Theme.isDesktop) 10.dp else 14.dp),
        color = Nadi2Theme.colors.mutedForeground,
        style = Nadi2Theme.type.secondary,
    )
}

/** "Only people who can edit Nadi can tick or remove items.", with a lock. */
@Composable
internal fun ReadOnlyLine(botName: String) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.fillMaxWidth().padding(start = if (desktop) 2.dp else Nadi2Spacing.lg, end = Nadi2Spacing.lg, top = Nadi2Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Nadi2Icon(Nadi2Icons.Lock, if (desktop) 12.dp else 15.dp, colors.mutedForeground)
        Text(stringResource(Res.string.openwork_read_only, botName), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
    }
}

@Composable
private fun ShowMoreRow(count: Int, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = if (Nadi2Theme.isDesktop) 40.dp else 50.dp).padding(horizontal = Nadi2Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(Res.string.openwork_show_more, count), Modifier.weight(1f), color = colors.link, style = Nadi2Theme.type.control)
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.faintForeground)
    }
}

/** "Marked done" or "Removed", with Undo, near the bottom for a few seconds. */
@Composable
fun OpenWorkUndoToast(viewModel: OpenWorkViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsState()
    val colors = Nadi2Theme.colors
    val offer = state.undo
    var shown by remember { mutableStateOf(offer) }
    if (offer != null) shown = offer
    LaunchedEffect(offer?.serial) {
        if (offer != null) {
            delay(UNDO_MS)
            viewModel.dismissUndo(offer.serial)
        }
    }
    val fade = if (LocalReduceMotion.current) 0 else 1
    AnimatedVisibility(offer != null, modifier, enter = fadeIn(tween(160 * fade)), exit = fadeOut(tween(220 * fade))) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(colors.primary)
                .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                .heightIn(min = 30.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            val done = shown?.kind == UndoOffer.Kind.DONE
            Nadi2Icon(if (done) Nadi2Icons.Check else Nadi2Icons.Trash2, 16.dp, colors.primaryForeground)
            Text(
                stringResource(if (done) Res.string.openwork_marked_done else Res.string.openwork_removed),
                color = colors.primaryForeground,
                style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium),
            )
            Text(
                stringResource(Res.string.openwork_undo),
                Modifier.clip(CircleShape).clickable(role = Role.Button) { shown?.let(viewModel::undo) }.padding(horizontal = 10.dp, vertical = 4.dp),
                // The toast takes the other theme's colours, so its link does too.
                color = if (colors.isDark) LightColors.link else DarkColors.link,
                style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

/** How long ticking shows the filled box before the row leaves. */
private const val TICK_FADE_MS = 350

/** How long Undo is offered. */
private const val UNDO_MS = 5_000L
