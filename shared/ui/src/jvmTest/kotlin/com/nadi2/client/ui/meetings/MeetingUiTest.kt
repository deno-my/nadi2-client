package com.nadi2.client.ui.meetings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.meetings.MeetingAudio
import com.nadi2.client.data.meetings.MeetingChat
import com.nadi2.client.data.meetings.MeetingMicrophone
import com.nadi2.client.data.meetings.MeetingSound
import com.nadi2.client.data.meetings.Meetings
import com.nadi2.client.data.meetings.MicrophoneEnd
import com.nadi2.client.data.meetings.SessionMeetingServer
import com.nadi2.client.data.offline.MemoryOfflineDisk
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The recorder in the app's own screens, on a server that is asked over HTTP. Only the microphone is made up. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class MeetingUiTest {
    private val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + thread)
    private val turn = MicrophoneTurn()
    private val call = CompletableDeferred<Unit>()
    private val card = object : MeetingCard {
        override var allowed = true
        val shown = mutableListOf<String>()
        override fun show(chat: MeetingChat, millis: Long) = shown.add(chat.botName).let { }
        override fun hide() = shown.add("hidden").let { }
    }
    private lateinit var host: MeetingHost

    /** Somebody speaks all the time, ten times as fast as in life. */
    private val microphone = object : MeetingMicrophone {
        override suspend fun allowed() = true
        override suspend fun listen(stop: Deferred<Unit>, onSound: (MeetingSound) -> Unit): MicrophoneEnd {
            while (true) {
                repeat(2) { onSound(MeetingSound(MeetingAudio.adts(ByteArray(40) { 7 }), 9_000, 0.5f)) }
                if (stop.isCompleted) return MicrophoneEnd.STOPPED
                if (call.isCompleted) return MicrophoneEnd.INTERRUPTED
                delay(10)
            }
        }
    }

    private val home = FakeHome().apply { serve("private") }

    private fun FakeHome.serve(mode: String) {
        answer("/thread/head", """{"threadId":"thread-of-a","seq":5}""")
        answer("/bots/a", """{"id":"a","name":"Writer","conversationMode":"$mode"}""")
        answer("/voice/transcribe", """{"text":"Parking is the problem."}""")
        answer("/thread/send", """{"seq":6}""")
        answer("/me", """{"ticketBoardEnabled":false,"userId":"u","email":"aina@example.com","name":"Aina Rahman","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"","avatarStyle":"robot","billingEnabled":false}""")
    }

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun stop() {
        scope.cancel()
        thread.close()
        Dispatchers.resetMain()
    }

    private fun open(home: FakeHome = this.home, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, test: ComposeUiTest.() -> Unit) = home.open(form, around = { content -> WithRecorder(home, content) }, test = test)

    @Composable
    private fun WithRecorder(home: FakeHome, content: @Composable () -> Unit) {
        val recorder = remember {
            val disk = MemoryOfflineDisk()
            val meetings = Meetings(disk, microphone, SessionMeetingServer(home.session), scope, turn = turn, now = { 1_798_335_060_000 })
            MeetingHost(meetings, home.session, MeetingDevice(microphone, disk, card = card), scope).also { host = it }
        }
        CompositionLocalProvider(LocalMeetings provides recorder) {
            content()
            MeetingQuestions(recorder)
        }
    }

    private fun ComposeUiTest.openMenu() {
        waitFor(PLUS)
        onAllNodesWithContentDescription(PLUS).onFirst().performClick()
    }

    private fun ComposeUiTest.openRecorder() {
        openMenu()
        waitFor("Record in-person meeting")
        onNodeWithText("Record in-person meeting").performClick()
        waitFor("In-person meeting")
    }

    private fun ComposeUiTest.record() {
        openRecorder()
        waitFor(PRIVATE)
        onNodeWithText("Start recording").performClick()
        waitFor("Recording, saved on this device")
    }

    private fun ComposeUiTest.waitForWords() = waitUntil("words are there", 10_000) { onAllNodesWithText("Parking is the problem.", substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.waitForSending() = waitUntil("the transcript is sent", 10_000) { home.sentTo("/thread/send").isNotEmpty() }

    @Test
    fun theRecordingGoesOnInAnotherChatAndInSettingsAndItsBarLeadsBackToItsOwnChat() = open {
        record()
        waitForWords()
        // Another chat opens in the page's place, and says that a meeting records.
        onAllNodesWithText("Researcher").onFirst().performClick()
        waitGone("In-person meeting")
        waitFor("Recording meeting")
        assertTrue(host.meetings.recording)
        val before = host.meetings.current.value!!.state.value.millis
        onNodeWithContentDescription("Settings").performClick()
        waitFor("General")
        waitUntil("it records on", 10_000) { host.meetings.current.value!!.state.value.millis > before }
        onAllNodesWithContentDescription("Chats").onFirst().performClick()
        waitFor("Recording meeting")
        onNodeWithText("Open").performClick()
        waitFor("Recording, saved on this device")
        waitFor("Private chat with Writer")
        assertTrue(host.meetings.recording)
        onNodeWithText("Stop and send").performClick()
        waitForSending()
        val sent = home.sentTo("/thread/send").single()
        assertTrue("\"botId\":\"a\"" in sent && "\"expectedThreadId\":\"thread-of-a\"" in sent && "\"meetingTranscript\":\"Parking is the problem." in sent, sent)
    }

    @Test
    fun stoppedAndSentWhileAnotherChatIsOpenItStillGoesToItsOwnChat() = open {
        // The words come only once the other chat is open.
        val hold = CountDownLatch(1)
        home.answers["/voice/transcribe"] = {
            hold.await()
            200 to """{"text":"Parking is the problem."}"""
        }
        record()
        onNodeWithText("Stop and send").performClick()
        waitFor("Sending when transcription finishes…")
        onAllNodesWithText("Researcher").onFirst().performClick()
        waitGone("In-person meeting")
        waitFor("Sending when transcription finishes…")
        hold.countDown()
        waitForSending()
        assertTrue("\"botId\":\"a\"" in home.sentTo("/thread/send").single())
        waitGone("Sending when transcription finishes…")
        waitGone("Sending transcript…")
    }

    @Test
    fun onAPhoneTheBarStandsInEveryChatToo() = open(form = Nadi2FormFactor.TOUCH) {
        record()
        assertEquals(listOf("Writer"), card.shown)
        onAllNodesWithContentDescription("Back").onLast().performClick()
        waitFor("Recording meeting")
        onAllNodesWithContentDescription("Back").onLast().performClick()
        waitFor("Researcher")
        onAllNodesWithText("Researcher").onFirst().performClick()
        waitFor("Recording meeting")
        onNodeWithText("Open").performClick()
        waitFor("Recording, saved on this device")
        waitFor("Private chat with Writer")
        onNodeWithText("Stop and save").performClick()
        waitFor("Send transcript")
        waitUntil("the card is gone", 10_000) { card.shown.lastOrNull() == "hidden" }
        assertEquals(emptyList(), home.sentTo("/thread/send"), "saved is not sent")
    }

    @Test
    fun whileOneMeetingRecordsTheMenuLeadsBackToIt() = open {
        record()
        onAllNodesWithText("Researcher").onFirst().performClick()
        waitFor("Recording meeting")
        openMenu()
        waitFor("Record in-person meeting")
        onNodeWithText("Record in-person meeting").performClick()
        waitFor("Recording, saved on this device")
        waitFor("Private chat with Writer")
    }

    @Test
    fun aSharedChatSaysSoBeforeRecording() {
        home.serve("shared")
        open {
            openRecorder()
            waitFor("Get permission to record, transcribe and send to the shared chat with Writer. A copy of the audio is saved on this device.")
        }
    }

    @Test
    fun aChatNobodyCanVerifyIsRecordedButNeverSent() {
        home.answer("/bots/a", """{"code":"INTERNAL_SERVER_ERROR","status":500,"message":"no"}""", 500)
        open {
            openRecorder()
            waitFor("Chat privacy could not be verified. Get permission to record and transcribe. A copy of the audio is saved on this device. Sending to chat is disabled.")
            onNodeWithText("Start recording").performClick()
            waitFor("Recording, saved on this device")
            assertFalse(shows("Stop and send"))
            onNodeWithText("Stop and save").performClick()
            waitFor("The original chat could not be verified. Your recording is saved here and cannot be sent.")
            waitFor("Copy transcript")
            assertFalse(shows("Send transcript"))
        }
    }

    @Test
    fun aConnectionLostJustBeforeTheStartStillRecordsAndSaysThatItCannotBeSent() = open {
        openRecorder()
        waitFor(PRIVATE)
        home.answer("/thread/head", """{"code":"BAD_GATEWAY","status":502,"message":"no"}""", 502)
        onNodeWithText("Start recording").performClick()
        waitFor("This chat could not be checked, so this recording cannot be sent. Read this again before you start.")
        assertFalse(shows("This chat has changed. Read this again before you start."), "nobody knows that it did")
        waitFor("Chat privacy could not be verified. Get permission to record and transcribe. A copy of the audio is saved on this device. Sending to chat is disabled.")
        onNodeWithText("Start recording").performClick()
        waitFor("Recording, saved on this device")
        assertFalse(shows("Stop and send"))
    }

    @Test
    fun whenTheBotIsGoneItSaysSoAndKeepsTheRecording() = open {
        record()
        waitForWords()
        home.answer("/thread/head", """{"code":"NOT_FOUND","status":404,"message":"Resource not found"}""", 404)
        onNodeWithText("Stop and send").performClick()
        waitFor("Could not send the transcript. This bot was deleted, or you can no longer use it. The recording is saved here.")
        waitFor("Export audio")
        assertEquals(emptyList(), home.sentTo("/thread/send"))
    }

    @Test
    fun aPhoneCallEndsItAndTheAudioStays() = open {
        record()
        waitForWords()
        call.complete(Unit)
        waitUntil("it says so", 10_000) { onAllNodes(hasText("Recording interrupted.", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        waitFor("Export audio")
        waitFor("Send transcript")
    }

    @Test
    fun aLongTranscriptFoldsSoThatSendingStaysInReach() {
        val long = (1..400).joinToString(" ") { "Point $it was about the parking behind the office." }
        home.answer("/voice/transcribe", """{"text":"$long"}""")
        open {
            record()
            waitUntil("words are there", 10_000) { onAllNodesWithText("Point 400 ", substring = true).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Stop and save").performClick()
            waitFor("Send transcript")
            waitFor("Show more")
            onNodeWithText("Send transcript").assertIsDisplayed()
            onNodeWithText("Show more").performClick()
            waitFor("Show less")
            onNodeWithText("Send transcript").assertIsNotDisplayed()
        }
    }

    @Test
    fun deletingAsksFirst() = open {
        record()
        onNodeWithText("Stop and save").performClick()
        waitFor("Delete recording")
        onNodeWithText("Delete recording").performClick()
        waitFor("Delete this recording and transcript from this device?")
        onNodeWithText("Cancel").performClick()
        waitGone("Delete this recording and transcript from this device?")
        onNodeWithText("Delete recording").performClick()
        waitFor("Delete this recording and transcript from this device?")
        onNodeWithText("Delete").performClick()
        waitFor("Here is the plan")
        waitUntil("it is gone", 10_000) { host.meetings.saved.value?.isEmpty() == true }
    }

    @Test
    fun backWhileItStartsRecordsNothing() = open {
        openRecorder()
        waitFor(PRIVATE)
        val hold = CountDownLatch(1)
        home.answers["/thread/head"] = {
            hold.await()
            200 to """{"threadId":"thread-of-a","seq":5}"""
        }
        val looked = home.asked.count { it == "/thread/head" }
        onNodeWithText("Start recording").performClick()
        waitUntil("it starts", 10_000) { home.asked.count { it == "/thread/head" } > looked }
        onAllNodesWithContentDescription("Back").onLast().performClick()
        waitGone("In-person meeting")
        hold.countDown()
        Thread.sleep(500)
        waitForIdle()
        assertEquals(null, host.meetings.current.value)
        assertEquals(null, turn.user.value)
    }

    @Test
    fun quittingWaitsForThePerson() = open {
        record()
        var quit = 0
        assertTrue(host.asksBefore { quit++ })
        waitFor("Stop recording?")
        onNodeWithText("Keep recording").performClick()
        waitGone("Stop recording?")
        assertTrue(host.meetings.recording)
        host.asksBefore { quit++ }
        waitFor("Stop and quit")
        onNodeWithText("Stop and quit").performClick()
        waitUntil("it quits", 10_000) { quit == 1 }
        assertFalse(host.meetings.recording)
        assertFalse(host.asksBefore { quit++ }, "nothing to ask when nothing records")
    }

    @Test
    fun signingOutSaysWhatHappensToRecordings() = open {
        record()
        onNodeWithContentDescription("Settings").performClick()
        waitFor("Sign out")
        onAllNodesWithText("Sign out").onLast().performScrollTo().performClick()
        waitUntil("it says so", 10_000) { onAllNodes(hasText("A meeting is being recorded. Signing out stops it.", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(onAllNodes(hasText("Your meeting recordings stay on this device, hidden until you sign in again.", substring = true)).fetchSemanticsNodes().isNotEmpty())
        assertTrue(host.meetings.recording, "asking stops nothing")
    }

    @Test
    fun settingsListsWhatThisDeviceHasFromEveryChat() = open {
        record()
        waitForWords()
        onNodeWithText("Stop and save").performClick()
        waitFor("Send transcript")
        onNodeWithContentDescription("Settings").performClick()
        waitFor("Saved on this device")
        waitFor("Audio stays on this device until you delete it. Clearing the offline cache does not touch it.")
        onNodeWithText("Saved on this device").performScrollTo().performClick()
        waitUntil("the list shows", 10_000) { onAllNodes(hasText("Writer, ", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        onNode(hasText("Writer, ", substring = true)).performClick()
        waitFor("Export audio")
        assertFalse(shows("New recording"))
        onAllNodesWithContentDescription("Back").onLast().performClick()
        waitGone("Export audio")
    }

    @Test
    fun aComputersSettingsNameMeetingRecordingsOnce() {
        val home = withAccountData()
        home.openSettings(Nadi2FormFactor.DESKTOP, shown = "Sign out") {
            waitFor("Saved on this device")
            waitFor("Delete account")
            waitFor("Agent from another app")
            assertEquals(1, entries())
        }
    }

    @Test
    fun aPhonesSettingsNameMeetingRecordingsOnce() {
        val home = withAccountData()
        home.openSettings(Nadi2FormFactor.TOUCH, shown = "General") {
            onNodeWithText("General").performClick()
            waitFor("Saved on this device")
            val inGeneral = entries()
            onAllNodesWithContentDescription("Back").onLast().performClick()
            waitGone("Saved on this device")
            // A phone keeps Data with the account.
            onAllNodesWithText("Aina Rahman").onFirst().performClick()
            waitFor("Import an agent from another app")
            assertEquals(1, inGeneral + entries())
        }
    }

    /** A server with the account's data, so that Settings has all of its Data rows. */
    private fun withAccountData() = home.apply {
        answer("/api-keys", "[]")
        answer("/account/security", """{"hasPassword":true,"passwordChangeEnabled":true,"linkedProviderIds":["credential"],"emailDeletion":true}""")
    }

    private fun FakeHome.openSettings(form: Nadi2FormFactor, shown: String, test: ComposeUiTest.() -> Unit) =
        open(form, chat = null, shown = shown, destination = Destination.SETTINGS, around = { content -> WithRecorder(this, content) }, test = test)

    private fun ComposeUiTest.entries() = onAllNodesWithText("Meeting recordings").fetchSemanticsNodes().size

    @Test
    fun withLiveActivitiesOffThePersonIsToldBeforeStarting() {
        card.allowed = false
        open(form = Nadi2FormFactor.TOUCH) {
            openRecorder()
            waitUntil("it says so", 10_000) { onAllNodes(hasText("Live Activities are off", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test
    fun whileSomethingElseListensNoMeetingStarts() = open {
        turn.take(MicrophoneUser.DICTATION)
        openRecorder()
        waitFor(PRIVATE)
        onNodeWithText("Start recording").performClick()
        waitFor("The microphone is in use. Finish that first.")
        assertNull(host.meetings.current.value)
    }

    @Test
    fun aServerThatCannotTakeATranscriptHasNoRecorder() {
        val older = FakeHome(without = setOf(ServerRoute.SEND_TRANSCRIPT)).apply { serve("private") }
        open(older) {
            openMenu()
            waitForIdle()
            assertFalse(shows("Record in-person meeting"))
        }
    }

    @Test
    fun aDeviceThatCannotRecordHasNoRecorder() = home.open(Nadi2FormFactor.DESKTOP) {
        openMenu()
        waitForIdle()
        assertFalse(shows("Record in-person meeting"))
    }

    private companion object {
        const val PLUS = "Attach"
        const val PRIVATE = "Get permission to record, transcribe and send to your private chat with Writer. A copy of the audio is saved on this device."
    }
}
