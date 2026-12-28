package com.nadi2.client.ui.meetings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.meetings.ChatPrivacy
import com.nadi2.client.data.meetings.MeetingChat
import com.nadi2.client.data.meetings.MeetingRecord
import com.nadi2.client.data.meetings.MeetingState
import com.nadi2.client.data.meetings.TranscriptionPause
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.FOLDED_LINES
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_show_less
import com.nadi2.client.ui.resources.chat_show_more
import com.nadi2.client.ui.resources.meeting_bar_ended
import com.nadi2.client.ui.resources.meeting_bar_not_sent
import com.nadi2.client.ui.resources.meeting_bar_open
import com.nadi2.client.ui.resources.meeting_bar_paused
import com.nadi2.client.ui.resources.meeting_bar_recording
import com.nadi2.client.ui.resources.meeting_chat_private
import com.nadi2.client.ui.resources.meeting_chat_shared
import com.nadi2.client.ui.resources.meeting_chat_unknown
import com.nadi2.client.ui.resources.meeting_consent_private
import com.nadi2.client.ui.resources.meeting_consent_shared
import com.nadi2.client.ui.resources.meeting_consent_unknown
import com.nadi2.client.ui.resources.meeting_interrupted
import com.nadi2.client.ui.resources.meeting_paused
import com.nadi2.client.ui.resources.meeting_paused_consent
import com.nadi2.client.ui.resources.meeting_paused_storage
import com.nadi2.client.ui.resources.meeting_paused_unfinished
import com.nadi2.client.ui.resources.meeting_saving
import com.nadi2.client.ui.resources.meeting_send_later
import com.nadi2.client.ui.resources.meeting_sending
import com.nadi2.client.ui.resources.meeting_storage_error
import com.nadi2.client.ui.resources.meeting_when
import com.nadi2.client.ui.resources.read_no_credit
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.userText
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/** `12:04`, or `1:02:04` from an hour on. */
internal fun clockOf(millis: Long): String {
    val seconds = millis / 1000
    fun two(value: Long) = value.toString().padStart(2, '0')
    val hours = seconds / 3600
    return (if (hours > 0) "$hours:" else "") + "${two(seconds / 60 % 60)}:${two(seconds % 60)}"
}

/** The end of [text], from the start of a sentence where one begins within [most] characters, else of a word. */
internal fun lastWords(text: String, most: Int = LIVE_WORDS): String {
    if (text.length <= most) return text
    val end = text.takeLast(most)
    val sentence = SENTENCE_END.find(end)?.range?.last?.plus(1)
    if (sentence != null && sentence < end.length) return end.substring(sentence)
    return end.substringAfter(' ', end)
}

private const val LIVE_WORDS = 220
private val SENTENCE_END = Regex("[.!?。！？]\\s*(?=\\S)")

/** `Dec 27, 9:31 AM`, in the language of the app. */
@Composable
internal fun MeetingRecord.startText(): String {
    val labels = chatTimeLabels()
    return Instant.fromEpochMilliseconds(startedAt).toLocalDateTime(TimeZone.currentSystemDefault()).let { "${labels.date(it.date, withYear = false)}, ${labels.time(it.time)}" }
}

/** What this device has of a recording that ended, or null where nothing is wrong with it. */
@Composable
internal fun MeetingRecord.trouble(millis: Long): String? = when {
    storageFailed -> stringResource(Res.string.meeting_storage_error, clockOf(millis))
    interrupted -> stringResource(Res.string.meeting_interrupted, clockOf(millis))
    else -> null
}

/** What the person has to ask the others for before recording. */
@Composable
internal fun MeetingChat.consentText(): String = when {
    threadId == null || privacy == null -> stringResource(Res.string.meeting_consent_unknown)
    privacy == ChatPrivacy.PRIVATE -> stringResource(Res.string.meeting_consent_private, botName)
    else -> stringResource(Res.string.meeting_consent_shared, botName)
}

@Composable
internal fun TranscriptionPause.text(): String = when (this) {
    TranscriptionPause.NotFinished -> stringResource(Res.string.meeting_paused_unfinished)
    TranscriptionPause.Storage -> stringResource(Res.string.meeting_paused_storage)
    is TranscriptionPause.Refused -> stringResource(Res.string.meeting_paused, error.voiceText())
}

@Composable
private fun Nadi2Error.voiceText(): String = when ((this as? Nadi2Error.Http)?.code) {
    AiConsent.CODE -> stringResource(Res.string.meeting_paused_consent)
    "VOICE_OUT_OF_CREDIT" -> stringResource(Res.string.read_no_credit)
    else -> userText()
}

@Composable
internal fun RedDot(size: Dp) = Box(Modifier.size(size).background(Nadi2Theme.colors.destructiveFill, CircleShape))

/** Which chat the words go to, by its bot. */
@Composable
internal fun GoesTo(chat: MeetingChat, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
    BotAvatar(chat.botColor, chat.botId, 22.dp, logo = chat.botLogo)
    val said = when (chat.privacy) {
        ChatPrivacy.PRIVATE -> Res.string.meeting_chat_private
        ChatPrivacy.SHARED -> Res.string.meeting_chat_shared
        null -> Res.string.meeting_chat_unknown
    }
    Text(stringResource(said, chat.botName), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun MeetingClock(millis: Long, running: Boolean, size: Int) = Text(
    clockOf(millis),
    color = if (running) Nadi2Theme.colors.foreground else Nadi2Theme.colors.faintForeground,
    style = Nadi2Theme.type.largeTitle.copy(fontSize = size.sp, lineHeight = (size * 1.15f).sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum"),
    maxLines = 1,
)

/** How loud it was, the newest at the right, in the bars dictation uses. A place without a level is a dot. */
@Composable
internal fun Waveform(levels: List<Float>, modifier: Modifier = Modifier, height: Dp = 80.dp) = BoxWithConstraints(modifier.fillMaxWidth().height(height).clearAndSetSemantics { }) {
    val colors = Nadi2Theme.colors
    val places = (maxWidth / 6.dp).toInt()
    val shown = levels.takeLast(places)
    Row(Modifier.fillMaxWidth().height(height), Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        for (place in 0 until places) {
            val level = shown.getOrNull(place - (places - shown.size))
            Box(Modifier.width(3.dp).height((height * (level ?: 0f)).coerceAtLeast(3.dp)).background(if (level == null) colors.faintForeground else colors.foreground, CircleShape))
        }
    }
}

/** The transcript on a card of its own; [note] is what still happens to it. A long one folds, so that the buttons under it stay in reach. */
@Composable
internal fun TranscriptCard(text: String, note: String?) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.group)).background(Nadi2Theme.colors.card).padding(Nadi2Spacing.lg),
    verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
) {
    if (text.isNotBlank()) {
        var all by rememberSaveable { mutableStateOf(false) }
        var folds by remember(text) { mutableStateOf(false) }
        SelectionContainer {
            Text(
                text, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body,
                maxLines = if (all) Int.MAX_VALUE else FOLDED_LINES, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!all) folds = it.hasVisualOverflow },
            )
        }
        if (folds || all) Text(
            stringResource(if (all) Res.string.card_show_less else Res.string.chat_show_more),
            Modifier.clip(RoundedCornerShape(Nadi2Radius.mark)).clickable(role = Role.Button) { all = !all }.padding(vertical = Nadi2Spacing.xs),
            color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.SemiBold),
        )
    }
    if (note != null) Text(note, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
}

/** What the recording waits for or what went wrong, with the one thing to do about it. */
@Composable
internal fun MeetingNotice(text: String, action: String?, onAction: () -> Unit, mark: @Composable () -> Unit) {
    val desktop = Nadi2Theme.isDesktop
    val button: @Composable (Modifier) -> Unit = { modifier ->
        if (action != null) Nadi2Button(action, onAction, modifier, variant = ButtonVariant.SECONDARY, pill = !desktop, height = if (desktop) null else 44.dp)
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.group)).background(Nadi2Theme.colors.card).padding(Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = if (desktop) Alignment.CenterVertically else Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.height(19.dp), contentAlignment = Alignment.Center) { mark() }
            Text(text, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
            if (desktop) button(Modifier)
        }
        if (!desktop) button(Modifier.fillMaxWidth())
    }
}

/** `Dec 27, 9:31 AM. 23:47 saved on this device.`, or how a recording that did not end well stands. */
@Composable
internal fun RecordingWhen(state: MeetingState, modifier: Modifier = Modifier) {
    val trouble = state.record.trouble(state.millis)
    Text(
        trouble ?: stringResource(Res.string.meeting_when, state.record.startText(), clockOf(state.millis)), modifier,
        color = if (trouble == null) Nadi2Theme.colors.mutedForeground else Nadi2Theme.colors.warning, style = Nadi2Theme.type.secondary,
    )
}

/**
 * What stands on the message box of every chat while a meeting records, or while its transcript is
 * not in the chat yet and nobody has seen how it ended; null when there is nothing to go back to.
 */
@Composable
internal fun meetingBar(): (@Composable () -> Unit)? {
    val host = LocalMeetings.current ?: return null
    val open = LocalOpenMeeting.current
    val meeting = host.meetings.current.collectAsStateWithLifecycle().value ?: return null
    val state by meeting.state.collectAsStateWithLifecycle()
    if (!state.live && (state.record.sent || state.millis == 0L)) return null
    return { MeetingBar(state, open) }
}

@Composable
private fun MeetingBar(state: MeetingState, onOpen: () -> Unit) {
    val colors = Nadi2Theme.colors
    val title = when {
        state.phase == MeetingState.Phase.SAVING -> stringResource(Res.string.meeting_saving)
        state.live -> stringResource(Res.string.meeting_bar_recording)
        state.sending -> stringResource(Res.string.meeting_sending)
        state.sendWhenDone -> stringResource(Res.string.meeting_send_later)
        state.sendProblem != null -> stringResource(Res.string.meeting_bar_not_sent)
        state.record.interrupted || state.record.storageFailed -> state.record.trouble(state.millis).orEmpty()
        state.pause != null -> stringResource(Res.string.meeting_bar_paused)
        else -> stringResource(Res.string.meeting_bar_ended)
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.card)).background(colors.card).padding(start = 14.dp, end = Nadi2Spacing.sm, top = Nadi2Spacing.sm, bottom = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.live) RedDot(9.dp)
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium), maxLines = 2)
            Text(clockOf(state.millis), color = colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontFeatureSettings = "tnum"), maxLines = 1)
        }
        Nadi2Button(stringResource(Res.string.meeting_bar_open), onOpen, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, pill = true)
    }
}
