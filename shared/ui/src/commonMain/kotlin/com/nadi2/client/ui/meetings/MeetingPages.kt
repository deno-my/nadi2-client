package com.nadi2.client.ui.meetings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.meetings.Meeting
import com.nadi2.client.data.meetings.MeetingState
import com.nadi2.client.data.meetings.MeetingTranscript
import com.nadi2.client.data.meetings.SavedMeeting
import com.nadi2.client.data.meetings.SendProblem
import com.nadi2.client.data.meetings.StartProblem
import com.nadi2.client.ui.components.BusyIcon
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PaneHeader
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.files.SaveOutcome
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_copied
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.meeting_cancel_send
import com.nadi2.client.ui.resources.meeting_bot_gone
import com.nadi2.client.ui.resources.meeting_chat_changed
import com.nadi2.client.ui.resources.meeting_chat_unchecked
import com.nadi2.client.ui.resources.meeting_copy
import com.nadi2.client.ui.resources.meeting_delete
import com.nadi2.client.ui.resources.meeting_export
import com.nadi2.client.ui.resources.meeting_export_failed
import com.nadi2.client.ui.resources.meeting_in_use
import com.nadi2.client.ui.resources.meeting_list_footer
import com.nadi2.client.ui.resources.meeting_live_card_off
import com.nadi2.client.ui.resources.meeting_many_messages
import com.nadi2.client.ui.resources.meeting_moved
import com.nadi2.client.ui.resources.meeting_moved_maybe
import com.nadi2.client.ui.resources.meeting_new
import com.nadi2.client.ui.resources.meeting_no_microphone
import com.nadi2.client.ui.resources.meeting_no_speech
import com.nadi2.client.ui.resources.meeting_no_storage
import com.nadi2.client.ui.resources.meeting_none
import com.nadi2.client.ui.resources.meeting_not_allowed
import com.nadi2.client.ui.resources.meeting_not_sent
import com.nadi2.client.ui.resources.meeting_not_verified
import com.nadi2.client.ui.resources.meeting_nothing
import com.nadi2.client.ui.resources.meeting_on_device
import com.nadi2.client.ui.resources.meeting_open_settings
import com.nadi2.client.ui.resources.meeting_quiet
import com.nadi2.client.ui.resources.meeting_recording_line
import com.nadi2.client.ui.resources.meeting_recordings
import com.nadi2.client.ui.resources.meeting_retry
import com.nadi2.client.ui.resources.meeting_saving
import com.nadi2.client.ui.resources.meeting_send
import com.nadi2.client.ui.resources.meeting_send_later
import com.nadi2.client.ui.resources.meeting_sending
import com.nadi2.client.ui.resources.meeting_sent
import com.nadi2.client.ui.resources.meeting_start
import com.nadi2.client.ui.resources.meeting_start_refused
import com.nadi2.client.ui.resources.meeting_stop_save
import com.nadi2.client.ui.resources.meeting_stop_send
import com.nadi2.client.ui.resources.meeting_title
import com.nadi2.client.ui.resources.meeting_transcribing
import com.nadi2.client.ui.resources.meeting_waiting
import com.nadi2.client.ui.speech.microphoneSettings
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.userText
import kotlin.time.Instant
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** The recorder's open page: in the place of the chat on a computer, over it on a phone. */
@Composable
internal fun MeetingScreen(host: MeetingHost, page: MeetingPage, wide: Boolean) = key(page) {
    val live = (page as? MeetingPage.Of)?.meeting?.state?.collectAsStateWithLifecycle()?.value?.live == true
    val list = page is MeetingPage.Recordings
    val title = stringResource(if (list) Res.string.meeting_on_device else Res.string.meeting_title)
    val back: () -> Unit = { host.back() }
    val recordings: (() -> Unit)? = if (list || live) null else ({ host.openRecordings(page.chat) })
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        if (wide) PaneHeader(
            startInset = -Nadi2Spacing.sm,
            actions = { if (recordings != null) Nadi2Button(stringResource(Res.string.meeting_recordings), recordings, variant = ButtonVariant.SECONDARY) },
        ) {
            Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), back, iconSize = 18.dp, square = true)
            Text(title, Modifier.semantics { heading() }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.cardTitle, maxLines = 1)
        } else TopBar(
            leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), back, iconSize = 26.dp) },
            trailing = { if (recordings != null) Nadi2Button(stringResource(Res.string.meeting_recordings), recordings, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, plain = true, ink = Nadi2Theme.colors.mutedForeground) },
            center = { TopBarTitle(title) },
        )
        when (page) {
            is MeetingPage.New -> NewMeeting(host, page, wide)
            is MeetingPage.Of -> if (live) LiveMeeting(host, page.meeting, wide) else Scrolls(wide) {
                EndedMeeting(host, page.meeting, onNew = { host.openNew(page.chat) })
            }
            is MeetingPage.Recordings -> Scrolls(wide) {
                val saved by host.meetings.saved.collectAsStateWithLifecycle()
                MeetingList(saved?.filter { it.record.chat.botId == page.chat.botId }, stringResource(Res.string.meeting_list_footer, page.chat.botName), host::openSaved)
            }
        }
    }
}

@Composable
private fun Scrolls(wide: Boolean, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
    Column(
        if (wide) Modifier.padding(horizontal = Nadi2Spacing.xxl, vertical = Nadi2Spacing.xl).widthIn(max = 640.dp).fillMaxWidth() else Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg), content = content,
    )
}

/** Clock and waveform, at the same height before and while it records. */
@Composable
private fun ColumnScope.Stage(page: MeetingPage, millis: Long, levels: List<Float>, running: Boolean, wide: Boolean, line: @Composable () -> Unit, under: @Composable () -> Unit, buttons: @Composable () -> Unit) {
    Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(if (wide) Nadi2Spacing.xl else Nadi2Spacing.lg))
        GoesTo(page.chat, Modifier.padding(horizontal = Nadi2Spacing.xl))
        Spacer(Modifier.weight(if (wide) 1f else 0.8f))
        Column(Modifier.fillMaxWidth().padding(horizontal = if (wide) Nadi2Spacing.xxl else Nadi2Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
            MeetingClock(millis, running, if (wide) 64 else 60)
            Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { line() }
            Spacer(Modifier.height(Nadi2Spacing.xl))
            Waveform(levels, if (wide) Modifier.widthIn(max = 520.dp) else Modifier, height = if (wide) 88.dp else 80.dp)
            Spacer(Modifier.height(Nadi2Spacing.xl))
            Box(Modifier.heightIn(min = if (wide) 120.dp else 150.dp), contentAlignment = Alignment.TopCenter) { under() }
        }
        Spacer(Modifier.weight(1f))
        buttons()
        Spacer(Modifier.height(if (wide) Nadi2Spacing.xxl else Nadi2Spacing.lg))
    }
}

@Composable
private fun ColumnScope.NewMeeting(host: MeetingHost, page: MeetingPage.New, wide: Boolean) {
    val colors = Nadi2Theme.colors
    LaunchedEffect(page) { host.look(page) }
    val start = { host.start(page) }
    val ready = page.looked && !page.starting
    val textStyle = (if (wide) Nadi2Theme.type.body else Nadi2Theme.type.secondary)
    Stage(
        page, 0, emptyList(), running = false, wide,
        line = { if (page.starting) Text(stringResource(Res.string.meeting_waiting), color = colors.mutedForeground, style = Nadi2Theme.type.secondary) },
        under = {
            Column(Modifier.widthIn(max = if (wide) 400.dp else 320.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                page.problem?.let { StartTrouble(it) }
                if (page.looked) Text(page.chat.consentText(), color = colors.mutedForeground, style = textStyle, textAlign = TextAlign.Center)
                if (page.looked && host.cardIsOff) Text(stringResource(Res.string.meeting_live_card_off), color = colors.warning, style = Nadi2Theme.type.caption, textAlign = TextAlign.Center)
            }
        },
    ) {
        if (wide) Nadi2Button(stringResource(Res.string.meeting_start), start, icon = Nadi2Icons.Mic, height = 36.dp, enabled = page.looked, busy = page.starting)
        else Column(
            Modifier.clip(RoundedCornerShape(24.dp)).clickable(enabled = ready, role = Role.Button, onClick = start).padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(76.dp).border(3.dp, if (ready) colors.foreground else colors.faintForeground, CircleShape), contentAlignment = Alignment.Center) {
                if (page.starting) BusyIcon(28.dp, colors.mutedForeground) else RedDot(60.dp)
            }
            Text(stringResource(Res.string.meeting_start), color = if (ready) colors.foreground else colors.faintForeground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
        }
    }
}

@Composable
private fun StartTrouble(problem: StartProblem) {
    val browser = LocalUriHandler.current
    val settings = microphoneSettings
    val text = when (problem) {
        StartProblem.MicrophoneInUse -> stringResource(Res.string.meeting_in_use)
        StartProblem.NotAllowed -> stringResource(Res.string.meeting_not_allowed)
        StartProblem.NoMicrophone -> stringResource(Res.string.meeting_no_microphone)
        StartProblem.Storage -> stringResource(Res.string.meeting_no_storage)
        StartProblem.NoConsent -> return
        is StartProblem.ChatChanged -> stringResource(if (problem.now.threadId == null || problem.now.privacy == null) Res.string.meeting_chat_unchecked else Res.string.meeting_chat_changed)
        is StartProblem.Refused -> stringResource(Res.string.meeting_start_refused, problem.error.userText())
    }
    Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
    if (problem == StartProblem.NotAllowed && settings != null) Nadi2Button(stringResource(Res.string.meeting_open_settings), { runCatching { browser.openUri(settings) }; Unit }, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, pill = !Nadi2Theme.isDesktop)
}

@Composable
private fun ColumnScope.LiveMeeting(host: MeetingHost, meeting: Meeting, wide: Boolean) {
    val colors = Nadi2Theme.colors
    val state by meeting.state.collectAsStateWithLifecycle()
    val levels by meeting.levels.collectAsStateWithLifecycle()
    val records = state.phase == MeetingState.Phase.RECORDING
    Stage(
        MeetingPage.Of(meeting), state.millis, levels, running = true, wide,
        line = {
            if (records && !state.quiet) RedDot(if (wide) 7.dp else 8.dp)
            Text(
                when {
                    state.phase == MeetingState.Phase.STARTING -> stringResource(Res.string.meeting_waiting)
                    state.phase == MeetingState.Phase.SAVING -> stringResource(Res.string.meeting_saving)
                    state.quiet -> stringResource(Res.string.meeting_quiet, clockOf(state.millis))
                    else -> stringResource(Res.string.meeting_recording_line)
                },
                color = if (state.quiet) colors.warning else colors.mutedForeground, style = if (wide) Nadi2Theme.type.secondary else Nadi2Theme.type.caption, textAlign = TextAlign.Center,
            )
        },
        under = {
            val pause = state.pause
            val words = lastWords(state.text)
            Column(Modifier.widthIn(max = 520.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (words.isNotBlank()) Text(
                    words, color = if (wide) colors.foreground else colors.mutedForeground, textAlign = TextAlign.Center, maxLines = if (pause == null) 7 else 3,
                    style = if (wide) Nadi2Theme.type.body.copy(fontSize = Nadi2Theme.type.headline.fontSize, lineHeight = Nadi2Theme.type.title.lineHeight) else Nadi2Theme.type.body,
                )
                if (pause != null) {
                    Text(pause.text(), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.warning, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
                    Nadi2Button(stringResource(Res.string.meeting_retry), meeting::retry, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, pill = !wide)
                }
            }
        },
    ) {
        val save = { host.stop(meeting, send = false) }
        val send = { host.stop(meeting, send = true) }
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Nadi2Button(stringResource(Res.string.meeting_stop_save), save, variant = if (state.sendable) ButtonVariant.SECONDARY else ButtonVariant.PRIMARY, icon = Nadi2Icons.Square, height = 36.dp, enabled = records)
            if (state.sendable) Nadi2Button(stringResource(Res.string.meeting_stop_send), send, icon = Nadi2Icons.ArrowUp, height = 36.dp, enabled = records)
        } else Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.sendable) Nadi2Button(stringResource(Res.string.meeting_stop_send), send, Modifier.fillMaxWidth(), icon = Nadi2Icons.ArrowUp, pill = true, height = 50.dp, enabled = records)
            Nadi2Button(stringResource(Res.string.meeting_stop_save), save, Modifier.fillMaxWidth(), variant = if (state.sendable) ButtonVariant.SECONDARY else ButtonVariant.PRIMARY, icon = Nadi2Icons.Square, pill = true, height = 50.dp, enabled = records)
        }
    }
}

/** A recording that ended: its words, where they stand, and what to do with it. [onNew] starts another one for its chat. */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
internal fun EndedMeeting(host: MeetingHost, meeting: Meeting, onNew: (() -> Unit)?) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val state by meeting.state.collectAsStateWithLifecycle()
    LaunchedEffect(meeting, state.live, state.sending, state.sendWhenDone) { host.meetings.seen(meeting) }
    if (state.millis == 0L) {
        Text(stringResource(Res.string.meeting_nothing), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        if (onNew != null) Nadi2Button(stringResource(Res.string.meeting_new), onNew, if (desktop) Modifier else Modifier.fillMaxWidth(), icon = Nadi2Icons.Mic, pill = !desktop, height = if (desktop) null else 50.dp)
        return
    }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val files = rememberFileActions()
    var copied by remember { mutableStateOf(false) }
    var exportFailed by remember { mutableStateOf(false) }
    val export: () -> Unit = {
        exportFailed = false
        scope.launch {
            val name = exportName(state.record.startedAt)
            val path = meeting.export(name)
            when {
                path == null -> exportFailed = true
                !desktop && files.canShare -> files.share(path, name, null)
                else -> files.save(path, name, picture = false) { exportFailed = it.outcome == SaveOutcome.FAILED }
            }
        }
    }
    val copy: () -> Unit = {
        clipboard.setText(AnnotatedString(state.text))
        copied = true
    }
    val delete: () -> Unit = { host.question = MeetingQuestion.Delete(meeting) }
    val problem = state.sendProblem
    // Where it can no longer go to its chat, the words can still be taken along.
    val copies = state.text.isNotBlank() && (problem != null || !state.sendable)
    if (desktop) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
        GoesTo(state.record.chat)
        Spacer(Modifier.weight(1f))
        RecordingWhen(state)
    } else Column(Modifier.padding(start = Nadi2Spacing.xs), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        GoesTo(state.record.chat)
        RecordingWhen(state)
    }
    val note = when {
        state.transcribing -> stringResource(Res.string.meeting_transcribing)
        state.complete && state.text.isBlank() -> stringResource(Res.string.meeting_no_speech)
        else -> null
    }
    if (state.text.isNotBlank() || note != null) TranscriptCard(state.text, note)
    val busy: @Composable () -> Unit = { BusyIcon(18.dp, colors.mutedForeground) }
    val warning: @Composable () -> Unit = { Nadi2Icon(Nadi2Icons.TriangleAlert, 18.dp, colors.warning) }
    val pause = state.pause
    when {
        state.sending -> MeetingNotice(stringResource(Res.string.meeting_sending), null, {}, busy)
        state.sendWhenDone -> MeetingNotice(stringResource(Res.string.meeting_send_later), stringResource(Res.string.meeting_cancel_send), meeting::cancelSend, busy)
        pause != null -> MeetingNotice(pause.text(), stringResource(Res.string.meeting_retry), meeting::retry, warning)
        problem is SendProblem.ChatMoved -> MeetingNotice(stringResource(if (problem.maybeSent) Res.string.meeting_moved_maybe else Res.string.meeting_moved), null, {}, warning)
        problem is SendProblem.Refused -> MeetingNotice(stringResource(Res.string.meeting_not_sent, if ((problem.error as? Nadi2Error.Http)?.status == 404) stringResource(Res.string.meeting_bot_gone) else problem.error.userText()), null, {}, warning)
        !state.sendable -> MeetingNotice(stringResource(Res.string.meeting_not_verified), null, {}, warning)
        state.record.sent -> MeetingNotice(stringResource(Res.string.meeting_sent), null, {}) { Nadi2Icon(Nadi2Icons.Check, 18.dp, colors.mutedForeground) }
    }
    val canSend = state.canSend && problem !is SendProblem.ChatMoved
    val sendLabel = stringResource(Res.string.meeting_send)
    val copyLabel = stringResource(if (copied) Res.string.chat_copied else Res.string.meeting_copy)
    val exportLabel = stringResource(Res.string.meeting_export)
    val newLabel = stringResource(Res.string.meeting_new)
    val deleteLabel = stringResource(Res.string.meeting_delete)
    val parts = remember(state.text, canSend) { if (canSend) MeetingTranscript.parts(state.text).size else 0 }
    val many = if (parts > 1) stringResource(Res.string.meeting_many_messages) else null
    if (desktop) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            if (canSend) Nadi2Button(sendLabel, meeting::send, icon = Nadi2Icons.ArrowUp)
            if (copies) Nadi2Button(copyLabel, copy, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Copy)
            Nadi2Button(exportLabel, export, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Download)
            if (onNew != null) Nadi2Button(newLabel, onNew, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Mic)
            Spacer(Modifier.weight(1f))
            Nadi2Button(deleteLabel, delete, variant = ButtonVariant.GHOST, icon = Nadi2Icons.Trash2, ink = colors.destructive)
        }
        if (many != null) Text(many, color = colors.mutedForeground, style = Nadi2Theme.type.caption)
    } else {
        if (canSend) Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Nadi2Button(sendLabel, meeting::send, Modifier.fillMaxWidth(), icon = Nadi2Icons.ArrowUp, pill = true, height = 50.dp)
            if (many != null) Text(many, Modifier.padding(horizontal = Nadi2Spacing.lg), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
        }
        SettingsSection(null) {
            if (copies) row(copyLabel, icon = Nadi2Icons.Copy, onClick = copy)
            row(exportLabel, icon = Nadi2Icons.Share, onClick = export)
            if (onNew != null && !state.transcribing && pause == null) row(newLabel, icon = Nadi2Icons.Mic, onClick = onNew)
            row(deleteLabel, icon = Nadi2Icons.Trash2, titleColor = colors.destructive, iconTint = colors.destructive, onClick = delete)
        }
    }
    if (exportFailed) Text(stringResource(Res.string.meeting_export_failed), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.destructive, style = Nadi2Theme.type.secondary)
}

/** `Meeting 2026-12-27 09.31.m4a`: it sorts by time, and every system takes it as a file name. */
internal fun exportName(startedAt: Long, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val at = Instant.fromEpochMilliseconds(startedAt).toLocalDateTime(zone)
    fun two(value: Int) = value.toString().padStart(2, '0')
    return "Meeting ${at.date} ${two(at.hour)}.${two(at.minute)}.m4a"
}

/** Recordings this device has, the newest first; [saved] is null while they are not known. [named] says which chat each is from. */
@Composable
internal fun MeetingList(saved: List<SavedMeeting>?, footer: String, onOpen: (String) -> Unit, named: Boolean = false) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    if (saved == null) return
    if (saved.isEmpty()) return Text(stringResource(Res.string.meeting_none), Modifier.padding(horizontal = if (desktop) 0.dp else Nadi2Spacing.lg), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
    val rows = saved.map { one ->
        val trouble = one.record.trouble(one.millis)
        val about = trouble ?: clockOf(one.millis)
        Triple(one.record.id, one.record.startText(), if (named) "${one.record.chat.botName}${if (trouble == null) ", " else ". "}$about" else about)
    }
    SettingsSection(null, footer = footer) {
        for ((id, at, about) in rows) {
            if (desktop) row(at, icon = Nadi2Icons.AudioLines, iconTint = colors.mutedForeground, subtitle = about, trailing = SettingsTrailing.Chevron, onClick = { onOpen(id) })
            else row(
                at, subtitle = about, onClick = { onOpen(id) }, trailing = SettingsTrailing.Chevron,
                leading = { Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(colors.secondary), contentAlignment = Alignment.Center) { Nadi2Icon(Nadi2Icons.AudioLines, 20.dp, colors.foreground) } },
            )
        }
    }
}
