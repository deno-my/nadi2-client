package com.nadi2.client.ui.meetings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.SheetGap
import com.nadi2.client.ui.SheetPage
import com.nadi2.client.ui.components.BusyIcon
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.GlassButton
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.SheetHandle
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.TopBarTitle
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/** The recorder's own pages on an iPhone. The chat's pictures are the app's own chat with [MeetingMockFeature]. */
enum class MeetingPhonePicture { READY, RECORDING, FINISHED, SENDING, PAUSED, RECORDINGS, SETTINGS }

/** An iPhone's status bar, in points, over a page that fills the screen. */
private val StatusBar = 47.dp

/** An iPhone's screen of the recorder, with a made-up meeting. It fills the screen and keeps clear of the bars by itself. */
@Composable
fun MeetingPhoneMock(picture: MeetingPhonePicture) {
    if (picture == MeetingPhonePicture.SETTINGS) return SettingsPicture()
    Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            when (picture) {
                MeetingPhonePicture.READY -> Ready()
                MeetingPhonePicture.RECORDING -> Recording()
                MeetingPhonePicture.RECORDINGS -> Recordings()
                else -> Stopped(picture)
            }
        }
    }
}

@Composable
private fun Bar(title: String = MEETING_TITLE, recordings: Boolean = true) = TopBar(
    leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, "Back", {}, iconSize = 26.dp) },
    trailing = { if (recordings) Nadi2Button("Recordings", {}, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL, plain = true, ink = Nadi2Theme.colors.mutedForeground) },
    center = { TopBarTitle(title) },
)

/** Clock and waveform, at the same height before and while it records. */
@Composable
private fun ColumnScope.Stage(time: String, running: Boolean, under: @Composable () -> Unit) {
    Spacer(Modifier.height(Nadi2Spacing.lg))
    GoesTo(shared = false, Modifier.align(Alignment.CenterHorizontally))
    Spacer(Modifier.weight(0.8f))
    Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        Clock(time, running)
        Row(Modifier.height(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (running) {
                RedDot(8.dp)
                Text(RECORDING_LINE, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
            }
        }
        Spacer(Modifier.height(Nadi2Spacing.xl))
        Waveform(running)
        Spacer(Modifier.height(Nadi2Spacing.xl))
        Box(Modifier.height(150.dp), contentAlignment = Alignment.TopCenter) { under() }
    }
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.Ready() {
    val colors = Nadi2Theme.colors
    Bar()
    Stage("00:00", running = false) {
        Text(CONSENT_PRIVATE, Modifier.widthIn(max = 320.dp), color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
    }
    Column(Modifier.fillMaxWidth().padding(bottom = Nadi2Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(76.dp).border(3.dp, colors.foreground, CircleShape), contentAlignment = Alignment.Center) { RedDot(60.dp) }
        Text("Start recording", color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun ColumnScope.Recording() {
    Bar(recordings = false)
    Stage("12:04", running = true) {
        Text(LIVE_WORDS, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body, textAlign = TextAlign.Center)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg).padding(bottom = Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Nadi2Button("Stop and send", {}, Modifier.fillMaxWidth(), icon = Nadi2Icons.ArrowUp, pill = true, height = 50.dp)
        Nadi2Button("Stop and save", {}, Modifier.fillMaxWidth(), variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Square, pill = true, height = 50.dp)
    }
}

/** After Stop: with all its words, on its way to the chat, or waiting for a connection. */
@Composable
private fun Stopped(picture: MeetingPhonePicture) {
    val colors = Nadi2Theme.colors
    val part = MEETING_TRANSCRIPT.substringBefore(" Parking")
    Bar()
    Column(Modifier.fillMaxSize().padding(horizontal = Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) {
        Column(Modifier.padding(start = Nadi2Spacing.xs, top = Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            GoesTo(shared = false)
            RecordingWhen()
        }
        when (picture) {
            MeetingPhonePicture.SENDING -> {
                TranscriptCard(part) { Transcribing() }
                Notice({ BusyIcon(18.dp, colors.mutedForeground) }, "Sending when transcription finishes…", "Cancel send")
            }
            MeetingPhonePicture.PAUSED -> {
                TranscriptCard(part)
                Notice({ Nadi2Icon(Nadi2Icons.TriangleAlert, 18.dp, colors.warning) }, "Transcription paused. Could not reach the server. Check your connection.", "Retry transcription")
            }
            else -> {
                TranscriptCard(MEETING_TRANSCRIPT)
                Nadi2Button("Send transcript", {}, Modifier.fillMaxWidth(), icon = Nadi2Icons.ArrowUp, pill = true, height = 50.dp)
            }
        }
        SettingsSection(null) {
            row("Export audio", icon = Nadi2Icons.Share, onClick = {})
            if (picture == MeetingPhonePicture.FINISHED) row("New recording", icon = Nadi2Icons.Mic, onClick = {})
            row("Delete recording", icon = Nadi2Icons.Trash2, titleColor = colors.destructive, iconTint = colors.destructive, onClick = {})
        }
    }
}

@Composable
private fun Transcribing() = Text("Transcribing…", color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)

/** What the recording waits for, with the one thing to do about it. */
@Composable
private fun Notice(mark: @Composable () -> Unit, text: String, action: String) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(Nadi2Radius.group)).background(Nadi2Theme.colors.card).padding(Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(14.dp),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.height(19.dp), contentAlignment = Alignment.Center) { mark() }
        Text(text, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary)
    }
    Nadi2Button(action, {}, Modifier.fillMaxWidth(), variant = ButtonVariant.SECONDARY, pill = true, height = 44.dp)
}

@Composable
private fun Recordings() {
    val colors = Nadi2Theme.colors
    Bar("Saved on this device", recordings = false)
    Column(Modifier.padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.md)) {
        SettingsSection(null, footer = "Recordings from your chat with Nadi. Meeting recordings in Settings has all of them.") {
            for (one in ChatRecordings) row(
                one.at, subtitle = one.note ?: one.length, onClick = {}, trailing = SettingsTrailing.Chevron,
                leading = { Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(colors.secondary), contentAlignment = Alignment.Center) { Nadi2Icon(MeetingIcons.AudioLines, 20.dp, colors.foreground) } },
            )
        }
    }
}

/** Settings, General, where the app already lists what it keeps on this device. */
@Composable
private fun SettingsPicture() {
    val colors = Nadi2Theme.colors
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Row(Modifier.fillMaxWidth().padding(top = StatusBar + Nadi2Spacing.xs, start = Nadi2Spacing.lg, end = Nadi2Spacing.lg)) {
            GlassButton({}) { PersonAvatar("Aina Rahman", 34.dp) }
            Spacer(Modifier.weight(1f))
            GlassButton(Nadi2Icons.Plus, "New", {}, iconSize = 24.dp)
        }
        Box(Modifier.fillMaxSize().background(colors.overlay))
        Column(Modifier.fillMaxSize().padding(top = StatusBar + SheetGap).clip(RoundedCornerShape(topStart = Nadi2Radius.sheet, topEnd = Nadi2Radius.sheet)).background(colors.background)) {
            SheetHandle()
            SheetPage("General", onBack = {}, onClose = {}) {
                SettingsSection("Chat") {
                    row("Stream replies", trailing = SettingsTrailing.Switch(true) {})
                    row("Show tool activity and thinking", trailing = SettingsTrailing.Switch(true) {})
                }
                SettingsSection("Offline cache", footer = "Keeps the last 30 days of your chats and the files you open, up to 500 MB. Passwords and keys that Nadi Bot recognises are left out. Turning this off deletes what is kept here.") {
                    row("Keep chats on this device", trailing = SettingsTrailing.Switch(true) {})
                    row("Clear kept chats and files", subtitle = "12.4 MB on this device", titleColor = colors.destructive, onClick = {})
                }
                SettingsSection("Meeting recordings", footer = "Audio stays on this device until you delete it. Clearing the offline cache does not touch it.") {
                    row("Saved on this device", trailing = SettingsTrailing.ValueChevron("${AllRecordings.size}"), onClick = {})
                }
                SettingsSection("Notifications") { row("Sound for important alerts", trailing = SettingsTrailing.Switch(true) {}) }
            }
        }
    }
}
