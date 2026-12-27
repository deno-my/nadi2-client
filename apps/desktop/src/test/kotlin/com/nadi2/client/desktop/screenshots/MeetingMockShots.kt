package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.Features
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.LocalFeatures
import com.nadi2.client.ui.meetings.MEETING_TRANSCRIPT
import com.nadi2.client.ui.meetings.MeetingMacMock
import com.nadi2.client.ui.meetings.MeetingMacPicture
import com.nadi2.client.ui.meetings.MeetingMockFeature
import com.nadi2.client.ui.meetings.MeetingPhoneMock
import com.nadi2.client.ui.meetings.MeetingPhonePicture
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Theme

internal class MeetingMockShot(val name: String, val inChat: Boolean, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

private val BEFORE = CardScreen(FakeBots.NADI, "What is on for today?", listOf(said("One thing: the team meets at 9:30 about the shop's opening.")), status = null)

private val SUMMARY = CardScreen(
    FakeBots.NADI, MEETING_TRANSCRIPT,
    listOf(
        said(
            "Opening: **Saturday, 9 January**\n\nDecided: the RM 950 food quote\n\n" +
                "Next steps:\n- Mei calls the caterer today\n- Ask the school about parking\n- Check and print 200 leaflets",
        ),
    ),
    status = null,
)

/** Mockups of the in-person meeting recorder on a Mac and an iPhone: every picture in dark, the recording in light too. */
internal fun meetingMockShots(server: FakeNadi2Server, phone: Boolean, dark: Boolean, home: @Composable (HomeStart) -> Unit, shot: (MeetingMockShot) -> Unit) {
    val device = if (phone) "phone" else "mac"
    fun chat(name: String, thread: CardScreen, recording: Boolean = false, interact: (ImageComposeScene) -> Unit = {}, over: @Composable () -> Unit = {}) = shot(
        MeetingMockShot("meeting-mock-$device-$name", true, { server.thread = thread.json() }, { it.settle(millis = 1_500); interact(it); it.settle(millis = 600) }) {
            Box {
                CompositionLocalProvider(LocalFeatures provides Features(chat = listOf(MeetingMockFeature(recording)))) { home(HomeStart(chatWithBot = FakeBots.NADI)) }
                over()
            }
        },
    )
    if (phone) {
        fun page(name: String, of: MeetingPhonePicture) = shot(MeetingMockShot("meeting-mock-phone-$name", false, {}, { it.settle(millis = 600) }) { MeetingPhoneMock(of) })
        page("3-recording", MeetingPhonePicture.RECORDING)
        if (!dark) return
        chat("1-open", BEFORE, interact = { it.press("Attach") })
        page("2-ready", MeetingPhonePicture.READY)
        chat("3b-other-page", BEFORE, recording = true)
        page("4-finished", MeetingPhonePicture.FINISHED)
        page("5-sending", MeetingPhonePicture.SENDING)
        page("6-paused", MeetingPhonePicture.PAUSED)
        page("7-recordings", MeetingPhonePicture.RECORDINGS)
        chat("8-in-chat", SUMMARY)
        page("9-settings", MeetingPhonePicture.SETTINGS)
    } else {
        // The page stands where the chat does, inside the app's own window.
        fun page(name: String, of: MeetingMacPicture) = chat(name, BEFORE) {
            Box(Modifier.fillMaxSize().padding(start = 353.dp, top = 44.dp, end = 8.dp, bottom = 8.dp).clip(RoundedCornerShape(topEnd = Nadi2Radius.panel, bottomEnd = Nadi2Radius.panel)).background(Nadi2Theme.colors.background)) { MeetingMacMock(of) }
        }
        page("3-recording", MeetingMacPicture.RECORDING)
        if (!dark) return
        chat("1-open", BEFORE, interact = { it.press("Attach") })
        page("2-ready", MeetingMacPicture.READY)
        page("4-finished", MeetingMacPicture.FINISHED)
        page("5-recordings", MeetingMacPicture.RECORDINGS)
    }
}
