package com.nadi2.client.ui.meetings

import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.ui.ChatFeature
import com.nadi2.client.ui.ChatPlace
import com.nadi2.client.ui.PlaceAction
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.icons.lucide
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.abs
import kotlin.math.sin

/*
 * Mockups of the in-person meeting recorder, for pictures only: nothing in the app opens these
 * screens, nothing is recorded, the words are not translated and the meeting is made up.
 * MeetingMockPhone.kt and MeetingMockMac.kt draw the pages.
 */

/** Lucide icons the recorder needs that the app does not have yet. */
internal object MeetingIcons {
    val AudioLines: ImageVector by lazy { lucide("AudioLines", "M2 10v3", "M6 6v11", "M10 3v18", "M14 8v7", "M18 5v13", "M22 10v3") }
}

internal const val RECORD_MEETING = "Record in-person meeting"
internal const val MEETING_TITLE = "In-person meeting"
internal const val RECORDING_LINE = "Recording, saved on this device"
internal const val RECORDED = "23:47"
internal const val RECORDED_ON = "Dec 27, 9:31 AM"

/** The consent text in full, for a private and for a shared chat. */
internal const val CONSENT_PRIVATE = "Get permission to record, transcribe and send to your private chat with Nadi. A copy of the audio is saved on this device."
internal const val CONSENT_SHARED = "Get permission to record, transcribe and send to the shared chat with Nadi. A copy of the audio is saved on this device."

/** What the made-up meeting said, as one transcript: who speaks is not told apart. */
const val MEETING_TRANSCRIPT =
    "Okay, the opening is on Saturday the ninth. " +
        "For the food we have two quotes, twelve hundred and nine fifty for the same menu. Let's take the second one. " +
        "Mei will call them today. Parking is the problem. The lot behind is closed until the fifteenth, so we need to ask the school if we can use theirs. " +
        "I can ask them tomorrow morning. Good. And the leaflets, two hundred copies. Please check the phone number before we print."

/** The words so far while it records: the end of what was heard. */
internal const val LIVE_WORDS =
    "Mei will call them today. Parking is the problem. The lot behind is closed until the fifteenth, so we need to ask the school if we can use theirs. I can ask them tomorrow morning."

internal class MockRecording(val at: String, val length: String, val bot: MockMeetingBot, val note: String? = null)

internal class MockMeetingBot(val id: String, val name: String, val color: String)

internal val Nadi = MockMeetingBot("bot-nadi-225", "Nadi", "#FF781C")
private val Writer = MockMeetingBot("bot-writer-13", "Writer", "#A27952")
private val Travel = MockMeetingBot("bot-travel-154", "Travel planner", "#A97EFE")

/** What is saved from one chat. */
internal val ChatRecordings = listOf(
    MockRecording(RECORDED_ON, RECORDED, Nadi),
    MockRecording("Dec 22, 3:05 PM", "41:12", Nadi),
    MockRecording("Dec 18, 10:30 AM", "08:26", Nadi, "Recording interrupted. 08:26 saved."),
    MockRecording("Dec 11, 2:00 PM", "56:38", Nadi),
)

/** What is saved from every chat. */
internal val AllRecordings = listOf(
    ChatRecordings[0],
    MockRecording("Dec 23, 11:15 AM", "17:50", Travel),
    ChatRecordings[1],
    ChatRecordings[2],
    MockRecording("Dec 15, 4:20 PM", "32:09", Writer),
    ChatRecordings[3],
)

/** Puts the recorder where the app lets a feature add to an open chat, so the pictures show the app's own chat around it. */
class MeetingMockFeature(private val recording: Boolean = false) : ChatFeature {
    @Composable
    override fun composerActions(chat: ChatPlace) = listOf(PlaceAction(RECORD_MEETING, MeetingIcons.AudioLines) {})

    @Composable
    override fun onComposer(chat: ChatPlace): (@Composable () -> Unit)? = if (recording) ({ RecordingBar() }) else null
}

/** On the message box while a meeting records and another page is open. */
@Composable
private fun RecordingBar() {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.card)).background(colors.card).padding(start = 14.dp, end = Nadi2Spacing.sm, top = Nadi2Spacing.sm, bottom = Nadi2Spacing.sm),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RedDot(9.dp)
        Column(Modifier.weight(1f)) {
            Text("Recording meeting", color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium), maxLines = 1)
            Text("12:04", color = colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontFeatureSettings = "tnum"), maxLines = 1)
        }
        Nadi2Button("Open", {}, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, pill = true)
    }
}

@Composable
internal fun RedDot(size: Dp) = Box(Modifier.size(size).background(Nadi2Theme.colors.destructiveFill, CircleShape))

/** Which chat the words go to, by its bot. */
@Composable
internal fun GoesTo(shared: Boolean, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
    BotAvatar(Nadi.color, Nadi.id, 22.dp)
    Text(if (shared) "Shared chat with Nadi" else "Private chat with Nadi", color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
}

@Composable
internal fun Clock(time: String, running: Boolean, size: Int = 60) = Text(
    time,
    color = if (running) Nadi2Theme.colors.foreground else Nadi2Theme.colors.faintForeground,
    style = Nadi2Theme.type.largeTitle.copy(fontSize = size.sp, lineHeight = (size * 1.15f).sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum"),
)

/** The microphone's level, newest at the right, in the bars dictation uses; dots before there is any. */
@Composable
internal fun Waveform(moving: Boolean, modifier: Modifier = Modifier, height: Dp = 80.dp) = BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
    val colors = Nadi2Theme.colors
    val places = (maxWidth / 6.dp).toInt()
    Row(Modifier.fillMaxWidth().height(height), Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        for (place in 0 until places) {
            Box(Modifier.width(3.dp).height(if (moving) (height * level(place)).coerceAtLeast(3.dp) else 3.dp).background(if (moving) colors.foreground else colors.faintForeground, CircleShape))
        }
    }
}

/** A made-up level that rises and falls as speech does: words, with short pauses between them. */
private fun level(place: Int): Float {
    val word = abs(sin(place * 0.21f + 0.6f)) * abs(sin(place * 0.067f + 1.1f))
    val sound = 0.45f + 0.55f * abs(sin(place * 1.9f) * sin(place * 0.83f + 0.4f))
    return (word * sound).coerceIn(0.03f, 0.9f)
}

/** The transcript on a card of its own; [note] is what still happens under it. */
@Composable
internal fun TranscriptCard(text: String, modifier: Modifier = Modifier, note: (@Composable () -> Unit)? = null) = Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.group)).background(Nadi2Theme.colors.card).padding(Nadi2Spacing.lg),
    verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
) {
    Text(text, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
    note?.invoke()
}

@Composable
internal fun RecordingWhen(modifier: Modifier = Modifier) =
    Text("$RECORDED_ON. $RECORDED saved on this device.", modifier, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
