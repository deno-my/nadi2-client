package com.nadi2.client.ui.meetings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.meetings.MeetingMicrophone
import com.nadi2.client.data.meetings.MeetingSound
import com.nadi2.client.data.meetings.Meetings
import com.nadi2.client.data.meetings.MicrophoneEnd
import com.nadi2.client.data.meetings.SessionMeetingServer
import com.nadi2.client.data.offline.MemoryOfflineDisk
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.computers.BotComputerTest
import com.nadi2.client.ui.computers.BotComputers
import com.nadi2.client.ui.pages.LocalPageWeb
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** The recorder's page takes the place of a chat with something beside it: that closes, and the chat list comes back. */
@OptIn(ExperimentalTestApi::class)
internal class MeetingRoomUiTest : BotComputerTest() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val preferences = InMemoryLocalPreferences()

    private val microphone = object : MeetingMicrophone {
        override suspend fun allowed() = true
        override suspend fun listen(stop: Deferred<Unit>, onSound: (MeetingSound) -> Unit): MicrophoneEnd {
            stop.await()
            return MicrophoneEnd.STOPPED
        }
    }

    @AfterTest
    fun stop() = scope.cancel()

    private fun home() = server().apply {
        answer("/thread/head", """{"threadId":"thread-of-a","seq":5}""")
        answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"},{"kind":"page","pageId":"p1","title":"Penang weekend"}"""))
        answer("/pages/p1", """{"id":"p1","title":"Penang weekend","html":"<p>Hello</p>","updatedAt":"2026-12-24T01:00:00.000Z"}""")
    }

    @Composable
    private fun WithRecorder(home: FakeHome, content: @Composable () -> Unit) {
        val recorder = remember {
            val disk = MemoryOfflineDisk()
            MeetingHost(Meetings(disk, microphone, SessionMeetingServer(home.session), scope, turn = MicrophoneTurn(), now = { 1_798_335_060_000 }), home.session, MeetingDevice(microphone, disk), scope)
        }
        CompositionLocalProvider(LocalMeetings provides recorder, LocalPageWeb provides { _, modifier, _, _ -> Text("the page", modifier) }, content = content)
    }

    private fun open(test: ComposeUiTest.() -> Unit) {
        val home = home()
        home.openHome(Nadi2FormFactor.DESKTOP, size = DpSize(1470.dp, 923.dp), preferences = preferences, around = { WithRecorder(home, it) }, test = test)
    }

    private fun ComposeUiTest.press(name: String) = onAllNodes((hasText(name) or hasContentDescription(name)) and hasClickAction()).onLast().performClick()

    private fun ComposeUiTest.waitForList(shown: Boolean) = waitUntil(conditionDescription = "the list ${if (shown) "shows" else "is hidden"}", timeoutMillis = 10_000) { shows(LIST) == shown }

    private fun ComposeUiTest.openRecorder() {
        onAllNodesWithContentDescription("Attach").onLast().performClick()
        waitFor("Record in-person meeting")
        onNodeWithText("Record in-person meeting").performClick()
        waitFor("In-person meeting")
    }

    @Test
    fun overAChatWithAPageBesideIt() = open {
        waitForList(true)
        press("Penang weekend")
        waitFor("the page")
        waitForList(false)
        openRecorder()
        waitGone("the page")
        waitForList(true)
        assertTrue(shows("In-person meeting"), "the recorder stays open")
    }

    @Test
    fun fromTheChatBesideAComputerInTheFullWindow() {
        preferences.setBoolean(BotComputers.KEY_CHAT, true)
        open {
            openPanel()
            waitFor("screen to see")
            press("Full window")
            waitFor("Hide chat")
            openRecorder()
            waitGone("Writer’s computer")
            waitForList(true)
            assertFalse(shows("Hide chat"), "the full window is closed")
            assertTrue(shows("In-person meeting"), "the recorder stays open")
        }
    }

    private companion object {
        /** Only there beside a list that shows. */
        const val LIST = "Resize the sidebar. Double-click to reset its width."
    }
}
