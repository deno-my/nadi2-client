package com.nadi2.client.ui.meetings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.meeting_on_device
import com.nadi2.client.ui.resources.meeting_settings
import com.nadi2.client.ui.resources.meeting_settings_footer
import com.nadi2.client.ui.theme.Nadi2Spacing
import org.jetbrains.compose.resources.stringResource

/** Settings, General: how many meetings this device keeps, and the way to them. */
@Composable
internal fun MeetingSettings() {
    val host = LocalMeetings.current ?: return
    val saved by host.meetings.saved.collectAsStateWithLifecycle()
    LaunchedEffect(host) { host.meetings.refresh() }
    val label = stringResource(Res.string.meeting_on_device)
    SettingsSection(stringResource(Res.string.meeting_settings), footer = stringResource(Res.string.meeting_settings_footer)) {
        row(label, trailing = SettingsTrailing.ValueChevron("${saved?.size ?: 0}"), onClick = { host.listInSettings = true })
    }
}

/** Every recording on this device of who is signed in, from any chat. */
@Composable
internal fun AllMeetings(host: MeetingHost) {
    val saved by host.meetings.saved.collectAsStateWithLifecycle()
    MeetingList(saved, stringResource(Res.string.meeting_settings_footer), host::openInSettings, named = true)
}

/** One of them, over the list. */
@Composable
internal fun MeetingInSettings(host: MeetingHost) {
    val meeting = host.meetingInSettings ?: return
    Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg)) { EndedMeeting(host, meeting, onNew = null) }
}
