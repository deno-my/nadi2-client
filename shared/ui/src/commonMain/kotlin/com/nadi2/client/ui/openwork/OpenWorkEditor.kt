package com.nadi2.client.ui.openwork

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.openwork.ItemStatus
import com.nadi2.client.data.openwork.OpenWorkApi
import com.nadi2.client.data.openwork.OpenWorkItem
import com.nadi2.client.data.openwork.OpenWorkResult
import com.nadi2.client.ui.ChatTimeLabels
import com.nadi2.client.ui.ProfilePage
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.resources.openwork_add
import com.nadi2.client.ui.resources.openwork_add_title
import com.nadi2.client.ui.resources.openwork_added
import com.nadi2.client.ui.resources.openwork_added_changed
import com.nadi2.client.ui.resources.openwork_counter
import com.nadi2.client.ui.resources.openwork_day_at
import com.nadi2.client.ui.resources.openwork_notes
import com.nadi2.client.ui.resources.openwork_notes_optional
import com.nadi2.client.ui.resources.openwork_on_date
import com.nadi2.client.ui.resources.openwork_remove
import com.nadi2.client.ui.resources.openwork_save
import com.nadi2.client.ui.resources.openwork_status
import com.nadi2.client.ui.resources.openwork_status_done
import com.nadi2.client.ui.resources.openwork_status_open
import com.nadi2.client.ui.resources.openwork_status_parked
import com.nadi2.client.ui.resources.openwork_title
import com.nadi2.client.ui.resources.openwork_today
import com.nadi2.client.ui.resources.openwork_what
import com.nadi2.client.ui.resources.openwork_yesterday
import com.nadi2.client.ui.routines.FieldLabel
import com.nadi2.client.ui.routines.parseInstant
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource

/** The open work pages in the profile's place: the full list, and an item opened on a computer. */
@Composable
fun OpenWorkPages(viewModel: OpenWorkViewModel, nav: OpenWorkNav, botName: String, wide: Boolean, onClose: () -> Unit) {
    when (val page = nav.pages.lastOrNull()) {
        OpenWorkStep.All -> ProfilePage(
            stringResource(Res.string.openwork_title), wide, onClose, onBack = nav::back,
            actions = { AddButton(nav::add, inBar = true) },
        ) {
            OpenWorkListContent(viewModel, nav, botName)
        }
        is OpenWorkStep.Edit -> OpenWorkEditorPage(viewModel, page.itemId, botName, wide, onClose, nav::back)
        else -> Unit
    }
}

/** The phone's sheets: Add, or an item opened from a row. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenWorkSheets(viewModel: OpenWorkViewModel, nav: OpenWorkNav, botName: String) {
    when (val sheet = nav.sheet) {
        OpenWorkStep.Add -> Nadi2BottomSheet({ nav.sheet = null }) { OpenWorkAddForm(viewModel) { nav.sheet = null } }
        is OpenWorkStep.Edit -> Nadi2BottomSheet({ nav.sheet = null }) { OpenWorkEditForm(viewModel, sheet.itemId, botName) { nav.sheet = null } }
        else -> Unit
    }
}

/** An item opened on a computer, in the inspector: its fields, Status, when it was added, and Remove, Cancel and Save. */
@Composable
fun OpenWorkEditorPage(viewModel: OpenWorkViewModel, itemId: String, botName: String, wide: Boolean, onClose: () -> Unit, onBack: () -> Unit) {
    ProfilePage(stringResource(Res.string.openwork_title), wide, onClose, onBack = onBack) {
        OpenWorkEditForm(viewModel, itemId, botName, onBack)
    }
}

/**
 * The editor's body. On a phone it is a sheet with Save at the top; on a computer the buttons sit
 * under the fields. Someone who cannot edit the bot sees the item without Status, Save or Remove.
 */
@Composable
fun OpenWorkEditForm(viewModel: OpenWorkViewModel, itemId: String, botName: String, onDone: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val desktop = Nadi2Theme.isDesktop
    val original = remember(itemId) { viewModel.store.item(itemId) }
    if (original == null) {
        // Gone meanwhile: ticked or removed elsewhere, or by the bot.
        LaunchedEffect(itemId) { onDone() }
        return
    }
    val title = rememberTextFieldState(original.title)
    val notes = rememberTextFieldState(original.notes)
    var status by remember(itemId) { mutableStateOf(original.status) }
    var message by remember(itemId) { mutableStateOf<String?>(null) }
    var saving by remember(itemId) { mutableStateOf(false) }
    val canEdit = state.canEdit
    val save: () -> Unit = save@{
        if (saving || title.text.isBlank()) return@save
        saving = true
        message = null
        viewModel.save(original, title.text.toString(), notes.text.toString(), status) { result ->
            saving = false
            when (result) {
                is OpenWorkResult.Saved -> onDone()
                is OpenWorkResult.Refused -> message = result.message
            }
        }
    }
    val remove: () -> Unit = {
        viewModel.remove(original.id)
        onDone()
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = if (desktop) 0.dp else Nadi2Spacing.lg).padding(bottom = Nadi2Spacing.xl)) {
        if (!desktop) {
            SheetBar(stringResource(Res.string.openwork_title)) {
                if (canEdit) Nadi2Button(stringResource(Res.string.openwork_save), save, variant = ButtonVariant.GHOST, enabled = title.text.isNotBlank() && !saving, busy = saving)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(if (desktop) 12.dp else 16.dp)) {
            Fields(title, notes, counter = false, enabled = canEdit)
            if (canEdit) {
                Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    FieldLabel(stringResource(Res.string.openwork_status))
                    SegmentedControl(
                        listOf(
                            Segment(ItemStatus.OPEN, stringResource(Res.string.openwork_status_open)),
                            Segment(ItemStatus.PARKED, stringResource(Res.string.openwork_status_parked)),
                            Segment(ItemStatus.DONE, stringResource(Res.string.openwork_status_done)),
                        ),
                        status,
                        { status = it },
                        Modifier.fillMaxWidth(),
                    )
                }
            }
            Text(metaText(original), color = Nadi2Theme.colors.mutedForeground, style = if (desktop) Nadi2Theme.type.caption else Nadi2Theme.type.secondary)
            message?.let { MessageLine(it) }
            if (!canEdit) {
                ReadOnlyLine(botName)
            } else if (desktop) {
                Row(Modifier.fillMaxWidth().padding(top = Nadi2Spacing.xs), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    Nadi2Button(stringResource(Res.string.openwork_remove), remove, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.Trash2)
                    Spacer(Modifier.weight(1f))
                    Nadi2Button(stringResource(Res.string.common_cancel), onDone, variant = ButtonVariant.OUTLINE, size = ButtonSize.SMALL)
                    Nadi2Button(stringResource(Res.string.openwork_save), save, size = ButtonSize.SMALL, enabled = title.text.isNotBlank() && !saving, busy = saving)
                }
            } else {
                Nadi2Button(
                    stringResource(Res.string.openwork_remove), remove, Modifier.fillMaxWidth().padding(top = Nadi2Spacing.sm),
                    variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Trash2, ink = Nadi2Theme.colors.destructive, height = 50.dp, plain = true,
                )
            }
        }
    }
}

/** The phone's Add sheet: what needs doing, with a counter, and optional notes. */
@Composable
fun OpenWorkAddForm(viewModel: OpenWorkViewModel, onDone: () -> Unit) {
    val title = rememberTextFieldState()
    val notes = rememberTextFieldState()
    var message by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val add: () -> Unit = add@{
        if (saving || title.text.isBlank()) return@add
        saving = true
        message = null
        viewModel.add(title.text.toString(), notes.text.toString()) { result ->
            saving = false
            when (result) {
                is OpenWorkResult.Saved -> onDone()
                is OpenWorkResult.Refused -> message = result.message
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg).padding(bottom = Nadi2Spacing.xl)) {
        SheetBar(stringResource(Res.string.openwork_add_title)) {
            Nadi2Button(stringResource(Res.string.openwork_add), add, pill = true, enabled = title.text.isNotBlank() && !saving, busy = saving)
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Fields(title, notes, counter = true, enabled = true, focusFirst = true)
            message?.let { MessageLine(it) }
        }
    }
}

/** The title centred over a phone sheet, with its action at the end. */
@Composable
private fun SheetBar(title: String, action: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().height(52.dp).padding(bottom = Nadi2Spacing.xs)) {
        Text(
            title,
            Modifier.align(Alignment.Center).semantics { heading() },
            color = Nadi2Theme.colors.foreground,
            style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold),
        )
        Box(Modifier.align(Alignment.CenterEnd)) { action() }
    }
}

@Composable
private fun Fields(title: TextFieldState, notes: TextFieldState, counter: Boolean, enabled: Boolean, focusFirst: Boolean = false) {
    val desktop = Nadi2Theme.isDesktop
    val focus = remember { FocusRequester() }
    if (focusFirst) LaunchedEffect(Unit) { focus.requestFocus() }
    val what = stringResource(Res.string.openwork_what)
    val notesLabel = stringResource(Res.string.openwork_notes)
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        FieldLabel(what)
        Nadi2TextField(
            title, "", Modifier.focusRequester(focus), enabled = enabled, label = what,
            inputTransformation = InputTransformation.maxLength(OpenWorkApi.TITLE_MAX),
        )
        if (counter) {
            Text(
                stringResource(Res.string.openwork_counter, title.text.length, OpenWorkApi.TITLE_MAX),
                Modifier.fillMaxWidth(),
                color = Nadi2Theme.colors.mutedForeground,
                style = Nadi2Theme.type.caption,
                textAlign = TextAlign.End,
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        FieldLabel(notesLabel)
        Nadi2TextField(
            notes, stringResource(Res.string.openwork_notes_optional), enabled = enabled, singleLine = false,
            minHeight = if (desktop) 66.dp else 80.dp, label = notesLabel,
            inputTransformation = InputTransformation.maxLength(OpenWorkApi.NOTES_MAX),
        )
    }
}

@Composable
private fun MessageLine(text: String) {
    Text(text, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.secondary)
}

/** "Added Tuesday, changed today at 9:12 AM", or "Added today at 9:12 AM" when it has not changed. */
@Composable
internal fun metaText(item: OpenWorkItem, now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val words = DayWords(
        today = stringResource(Res.string.openwork_today),
        yesterday = stringResource(Res.string.openwork_yesterday),
        onDate = stringResource(Res.string.openwork_on_date, "%1\$s"),
        dayAt = stringResource(Res.string.openwork_day_at, "%1\$s", "%2\$s"),
        labels = chatTimeLabels(),
    )
    val added = parseInstant(item.createdAt) ?: return ""
    val changed = parseInstant(item.updatedAt)
    return if (changed == null || (changed - added).inWholeSeconds < 60) {
        stringResource(Res.string.openwork_added, words.dayAt(added, now, zone))
    } else {
        stringResource(Res.string.openwork_added_changed, words.day(added, now, zone), words.dayAt(changed, now, zone))
    }
}

/** The day words of [metaText]: today, yesterday, a weekday within the week, or the date. */
internal class DayWords(val today: String, val yesterday: String, val onDate: String, val dayAt: String, val labels: ChatTimeLabels) {
    fun day(at: Instant, now: Instant, zone: TimeZone): String {
        val date = at.toLocalDateTime(zone).date
        val today = now.toLocalDateTime(zone).date
        return when (date.daysUntil(today)) {
            0 -> this.today
            1 -> yesterday
            in 2..6 -> labels.weekday(date.dayOfWeek)
            else -> onDate.replace("%1\$s", labels.date(date, withYear = date.year != today.year))
        }
    }

    fun dayAt(at: Instant, now: Instant, zone: TimeZone): String =
        dayAt.replace("%1\$s", day(at, now, zone)).replace("%2\$s", labels.time(at.toLocalDateTime(zone).time))
}
