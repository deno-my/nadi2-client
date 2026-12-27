package com.nadi2.client.ui.meetings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PaneHeader
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/** The recorder's own pages on a Mac. The menu that opens it is the app's own chat with [MeetingMockFeature]. */
enum class MeetingMacPicture { READY, RECORDING, FINISHED, RECORDINGS }

/** The recorder as a page in the main area, in the place of the chat it goes to. */
@Composable
fun MeetingMacMock(picture: MeetingMacPicture) {
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        val list = picture == MeetingMacPicture.RECORDINGS
        PaneHeader(
            startInset = -Nadi2Spacing.sm,
            actions = { if (!list && picture != MeetingMacPicture.RECORDING) Nadi2Button("Recordings", {}, variant = ButtonVariant.SECONDARY) },
        ) {
            Nadi2IconButton(Nadi2Icons.ChevronLeft, "Back", {}, iconSize = 18.dp, square = true)
            Text(if (list) "Saved on this device" else MEETING_TITLE, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.cardTitle, maxLines = 1)
        }
        when (picture) {
            MeetingMacPicture.READY -> Stage("00:00", running = false, under = {
                Text(CONSENT_SHARED, Modifier.widthIn(max = 400.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body, textAlign = TextAlign.Center)
            }) {
                Nadi2Button("Start recording", {}, icon = Nadi2Icons.Mic, height = 36.dp)
            }
            MeetingMacPicture.RECORDING -> Stage("12:04", running = true, under = {
                Text(LIVE_WORDS, Modifier.widthIn(max = 520.dp), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body.copy(fontSize = Nadi2Theme.type.headline.fontSize, lineHeight = Nadi2Theme.type.title.lineHeight), textAlign = TextAlign.Center)
            }) {
                Nadi2Button("Stop and save", {}, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Square, height = 36.dp)
                Nadi2Button("Stop and send", {}, icon = Nadi2Icons.ArrowUp, height = 36.dp)
            }
            MeetingMacPicture.FINISHED -> Finished()
            MeetingMacPicture.RECORDINGS -> Recordings()
        }
    }
}

@Composable
private fun ColumnScope.Stage(time: String, running: Boolean, under: @Composable () -> Unit, buttons: @Composable () -> Unit) = Column(
    Modifier.weight(1f).fillMaxWidth().padding(horizontal = Nadi2Spacing.xxl), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Spacer(Modifier.height(Nadi2Spacing.xl))
    GoesTo(shared = true)
    Spacer(Modifier.weight(1f))
    Clock(time, running, size = 64)
    Row(Modifier.height(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (running) {
            RedDot(7.dp)
            Text(RECORDING_LINE, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
    }
    Spacer(Modifier.height(Nadi2Spacing.xl))
    Waveform(running, Modifier.widthIn(max = 520.dp), height = 88.dp)
    Spacer(Modifier.height(Nadi2Spacing.xl))
    Box(Modifier.height(120.dp), contentAlignment = Alignment.TopCenter) { under() }
    Spacer(Modifier.weight(1f))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons() }
    Spacer(Modifier.height(Nadi2Spacing.xxl))
}

@Composable
private fun Body(content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().padding(horizontal = Nadi2Spacing.xxl, vertical = Nadi2Spacing.xl), contentAlignment = Alignment.TopCenter) {
    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg), content = content)
}

@Composable
private fun Finished() = Body {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GoesTo(shared = true)
        Spacer(Modifier.weight(1f))
        RecordingWhen()
    }
    TranscriptCard(MEETING_TRANSCRIPT)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Nadi2Button("Send transcript", {}, icon = Nadi2Icons.ArrowUp)
        Nadi2Button("Export audio", {}, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Download)
        Nadi2Button("New recording", {}, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.Mic)
        Spacer(Modifier.weight(1f))
        Nadi2Button("Delete recording", {}, variant = ButtonVariant.GHOST, icon = Nadi2Icons.Trash2, ink = Nadi2Theme.colors.destructive)
    }
}

@Composable
private fun Recordings() = Body {
    val colors = Nadi2Theme.colors
    SettingsSection(null, footer = "Recordings from your chat with Nadi. Meeting recordings in Settings has all of them.") {
        for (one in ChatRecordings) row(one.at, icon = MeetingIcons.AudioLines, iconTint = colors.mutedForeground, subtitle = one.note ?: one.length, trailing = SettingsTrailing.Chevron, onClick = {})
    }
}
