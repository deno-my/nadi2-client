package com.nadi2.client.ui.calls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.calls.CallEnd
import com.nadi2.client.data.calls.CallNote
import com.nadi2.client.data.calls.CallPhase
import com.nadi2.client.data.calls.CallState
import com.nadi2.client.data.thread.RunFailure
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.speech.LocalSpeechSpeed
import com.nadi2.client.ui.speech.SpeechSpeed
import com.nadi2.client.ui.speech.microphoneSettings
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A call from its button to its end, in the whole home, with invented calls. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class CallScreensUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val home = FakeHome()
    private val calls = FakeCalls()

    private fun open(form: Nadi2FormFactor, destination: Destination = Destination.CHATS, shown: String = "Here is the plan", size: DpSize = DpSize(1000.dp, 700.dp), test: ComposeUiTest.() -> Unit) =
        home.open(form, destination = destination, shown = shown, size = size, around = { content: @Composable () -> Unit -> CompositionLocalProvider(LocalCalls provides calls.host, content = content) }, test = test)

    private fun ComposeUiTest.press(name: String) {
        waitFor(name)
        onAllNodesWithContentDescription(name).onLast().performClick()
        waitForIdle()
    }

    /** The bar as a screen reader has it. */
    private fun bar(says: String, bot: String = "Writer") = "$bot. $says"

    @Test
    fun withoutCallsTheAppHasNoCallButton() = home.open(Nadi2FormFactor.DESKTOP) {
        assertFalse(shows("Call"))
        assertTrue(shows("Send"))
    }

    @Test
    fun anEmptyBoxCallsAndOneWithWordsSends() = open(Nadi2FormFactor.DESKTOP) {
        assertTrue(shows("Call"))
        assertFalse(shows("Send"))
        onNode(hasSetTextAction() and hasText("Message Writer")).performTextInput("Hi")
        waitFor("Send")
        assertFalse(shows("Call"))
    }

    @Test
    fun onAComputerACallOpensAsTheBar() = open(Nadi2FormFactor.DESKTOP, size = DpSize(1280.dp, 800.dp)) {
        press("Call")
        waitFor(bar("Listening"))
        assertEquals(listOf("call a"), calls.done)
        // The large call has the transcript, and the box writes on.
        assertFalse(shows("It is done."))
        assertFalse(shows("Call"))
        assertTrue(shows("Send"))
        press("Transcript")
        waitFor("It is done.")
        assertFalse(shows(bar("Listening")))
        press("Make call small")
        waitFor(bar("Listening"))
    }

    @Test
    fun onAPhoneACallOpensLarge() = open(Nadi2FormFactor.TOUCH) {
        press("Call")
        waitFor("It is done.")
        assertTrue(shows("0:42"))
        press("Make call small")
        waitFor(bar("Listening"))
        press(bar("Listening"))
        waitFor("It is done.")
        press("Hang up")
        waitGone("It is done.")
        waitFor("Call")
        assertEquals("hang up", calls.done.last())
        assertEquals(null, calls.host.call)
    }

    @Test
    fun escapeMakesTheCallSmallAndDoesNotHangUp() = open(Nadi2FormFactor.DESKTOP) {
        press("Call")
        press(bar("Listening"))
        waitFor("It is done.")
        onNodeWithContentDescription("Hang up").performKeyInput { pressKey(Key.Escape) }
        waitFor(bar("Listening"))
        assertFalse("hang up" in calls.done)
    }

    @Test
    fun theBarSaysWhatTheCallDoes() = open(Nadi2FormFactor.DESKTOP) {
        press("Call")
        fun saysAfter(says: String, change: CallState.() -> CallState) {
            calls.show(change)
            waitFor(bar(says))
        }
        saysAfter("Calling…") { copy(phase = CallPhase.CONNECTING, began = null) }
        saysAfter("Thinking") { FakeCalls.LISTENING.copy(phase = CallPhase.THINKING) }
        saysAfter("Speaking") { copy(phase = CallPhase.SPEAKING) }
        saysAfter("Reconnecting…") { copy(phase = CallPhase.RECONNECTING) }
        saysAfter("Didn't catch that") { copy(phase = CallPhase.LISTENING, note = CallNote.DidNotCatch) }
        saysAfter("Needs you. Approve or deny it on screen") { copy(note = CallNote.ApproveOnScreen) }
        saysAfter("Not listening. Enter the code on screen. The call listens again after that") { copy(note = CallNote.EnterCode) }
        onNodeWithContentDescription("Mute").assertIsNotEnabled()
        saysAfter("Not listening. Connect a voice provider that transcribes in Voice settings") { copy(note = CallNote.CannotHear) }
        saysAfter("It broke") { copy(note = CallNote.Problem(Nadi2Error.Unexpected("It broke."))) }
        saysAfter("Listening") { copy(note = null) }
        onNodeWithContentDescription("Mute").assertIsEnabled()
    }

    @Test
    fun theBotShowsWhatItDoesInTheCall() = open(Nadi2FormFactor.DESKTOP, size = DpSize(1280.dp, 800.dp)) {
        press("Call")
        /** The bot at the start of the bar, once the bar [says] this. */
        fun botAfter(says: String, change: CallState.() -> CallState): List<Int> {
            calls.show(change)
            waitFor(bar(says))
            waitForIdle()
            val bar = onNodeWithContentDescription(bar(says)).captureToImage().toPixelMap()
            return (0 until bar.height).flatMap { y -> (0 until 28).map { x -> bar[x, y].hashCode() } }
        }
        val rests = botAfter("Calling…") { copy(phase = CallPhase.CONNECTING, began = null) }
        val states = listOf(
            rests,
            botAfter("Listening") { FakeCalls.LISTENING },
            botAfter("Thinking") { copy(phase = CallPhase.THINKING) },
            botAfter("Speaking") { copy(phase = CallPhase.SPEAKING) },
            botAfter("Needs you. Approve or deny it on screen") { copy(phase = CallPhase.LISTENING, note = CallNote.ApproveOnScreen) },
        )
        assertEquals(states.size, states.toSet().size, "each state has a look of its own")
        assertTrue(rests == botAfter("Muted") { copy(note = null, muted = true) }, "it rests while it cannot hear")
        assertTrue(rests == botAfter("Reconnecting…") { copy(phase = CallPhase.RECONNECTING, muted = false) }, "it rests without a connection")
        assertTrue(rests == botAfter("Call ended. The connection was lost") { copy(end = CallEnd.ConnectionLost, seconds = 42) }, "it rests after the call")
    }

    @Test
    fun mutingShowsOnTheBarAndTheBotIsStillHeard() = open(Nadi2FormFactor.DESKTOP) {
        press("Call")
        press("Mute")
        waitFor(bar("Muted"))
        // What the bot does comes first; the button says the rest.
        calls.show { copy(phase = CallPhase.SPEAKING) }
        waitFor(bar("Speaking"))
        press("Unmute")
        assertEquals(listOf("call a", "mute true", "mute false"), calls.done)
    }

    @Test
    fun aLostCallSaysWhyAndCanBeMadeAgain() = open(Nadi2FormFactor.DESKTOP) {
        press("Call")
        calls.show { copy(end = CallEnd.ConnectionLost, seconds = 42) }
        waitFor(bar("Call ended. The connection was lost"))
        assertFalse(shows("Hang up"))
        // Another call can be made from the box as well.
        assertTrue(shows("Call"))
        onNodeWithText("Call again").performClick()
        waitFor(bar("Listening"))
        assertEquals(listOf("call a", "call a"), calls.done)
        calls.show { copy(end = CallEnd.Failed(Nadi2Error.Unexpected("No line."))) }
        waitFor(bar("Call ended. No line"))
        press("Close")
        waitGone(bar("Call ended. No line"))
    }

    @Test
    fun aCallThatEndedLargeIsMadeAgainLarge() = open(Nadi2FormFactor.TOUCH) {
        press("Call")
        calls.show { copy(end = CallEnd.ConnectionLost, seconds = 42) }
        waitFor("The connection was lost.")
        press("Call again")
        waitFor("Listening")
        waitFor("It is done.")
    }

    @Test
    fun whenTheBotHangsUpNothingIsLeft() = open(Nadi2FormFactor.DESKTOP) {
        press("Call")
        calls.show { copy(end = CallEnd.ByBot) }
        waitGone(bar("Listening"))
        waitUntil { calls.host.call == null }
        assertFalse(shows("Call again"))
    }

    @Test
    fun theBarFollowsIntoAnotherChatAndSettings() = open(Nadi2FormFactor.DESKTOP) {
        press("Call")
        onNodeWithText("Researcher").performClick()
        waitFor("Message Researcher")
        waitFor(bar("Listening"))
        assertEquals(1, onAllNodesWithContentDescription(bar("Listening")).fetchSemanticsNodes().size)
        press("Settings")
        waitFor("Send with Enter")
        waitFor(bar("Listening"))
        assertEquals(1, onAllNodesWithContentDescription(bar("Listening")).fetchSemanticsNodes().size)
        press("Hang up")
        waitGone(bar("Listening"))
        assertTrue(shows("Send with Enter"))
    }

    @Test
    fun onAPhoneTheBarIsOnTheChatListToo() = open(Nadi2FormFactor.TOUCH) {
        press("Call")
        press("Make call small")
        press("Back")
        waitGone("Message Writer")
        waitFor(bar("Listening"))
        press(bar("Listening"))
        waitFor("It is done.")
    }

    @Test
    fun aMeetingKeepsTheMicrophoneAndTheChatSaysSo() = open(Nadi2FormFactor.DESKTOP) {
        calls.microphone.take(MicrophoneUser.MEETING)
        press("Call")
        waitFor("A meeting is being recorded. Stop it to call.")
        assertEquals(emptyList(), calls.done)
        calls.microphone.giveBack(MicrophoneUser.MEETING)
        waitGone("A meeting is being recorded. Stop it to call.")
        press("Call")
        waitFor(bar("Listening"))
    }

    @Test
    fun aRefusedMicrophoneIsAskedFor() = open(Nadi2FormFactor.DESKTOP) {
        calls.allowed = false
        press("Call")
        waitFor("Allow microphone access to call a bot.")
        // A system without a page for it only gets the sentence.
        if (microphoneSettings != null) {
            assertTrue(shows("Could not start the call"))
            onNodeWithText("Not now").performClick()
            waitGone("Could not start the call")
        }
        assertEquals(null, calls.host.call)
        assertTrue(shows("Call"))
    }

    @Test
    fun aPermissionIsGivenInTheLargeCall() {
        home.answer("/thread", ASKING)
        home.answer("/thread/answer", "{}")
        calls.next = FakeCalls.LISTENING.copy(note = CallNote.ApproveOnScreen)
        open(Nadi2FormFactor.TOUCH, shown = "Send the email?") {
            press("Call")
            waitFor("Needs you")
            waitFor("Allow once")
            // The card has the place of what was said, until that is asked for.
            assertFalse(shows("It is done."))
            press("Show transcript")
            waitFor("It is done.")
            press("Hide transcript")
            waitFor("Allow once")
            onAllNodes(hasText("Allow once")).onLast().performClick()
            waitUntil(timeoutMillis = 10_000) { home.posted.any { "allow" in it.second } }
        }
    }

    @Test
    fun aBotWithoutCreditSaysSoAndTheCallGoesOn() {
        calls.next = FakeCalls.LISTENING.copy(note = CallNote.NoAnswer(RunFailure("r", "a", "Not enough model credits. Add credits in Billing or connect your own API key.", retryable = true)))
        open(Nadi2FormFactor.TOUCH) {
            press("Call")
            waitFor("I can't answer now. There is not enough model credit.")
            assertTrue(shows("Listening"))
            onNodeWithText("Connect AI").performClick()
            // It leads there, and the call goes with the person.
            waitFor(bar("Listening"))
            assertFalse("hang up" in calls.done)
        }
    }

    @Test
    fun theSpeedIsTheOneTheAppKeeps() {
        val speed = SpeechSpeed()
        home.open(Nadi2FormFactor.TOUCH, around = { content -> CompositionLocalProvider(LocalCalls provides calls.host, LocalSpeechSpeed provides speed, content = content) }) {
            press("Call")
            press("Playback speed: 1x")
            onNodeWithText("1.5x").performClick()
            waitFor("Playback speed: 1.5x")
        }
    }

    @Test
    fun theWordIsReadWhenItChangesAndTheClockIsNot() = open(Nadi2FormFactor.TOUCH) {
        press("Call")
        waitFor("0:42")
        val live = onAllNodes(hasText("Listening")).fetchSemanticsNodes().mapNotNull { node -> generateSequence(node) { it.parent }.firstOrNull { SemanticsProperties.LiveRegion in it.config } }
        assertEquals(1, live.size)
        val clock = onNodeWithText("0:42").fetchSemanticsNode()
        assertTrue(generateSequence(clock) { it.parent }.none { SemanticsProperties.LiveRegion in it.config })
        assertTrue(onAllNodes(hasContentDescription("Hang up")).fetchSemanticsNodes().isNotEmpty())
    }

    private companion object {
        val ASKING = """{"threadId":"t","botId":"a","userId":"me","cursor":5,"olderCursor":null,"messages":[${FakeHome.message(
            "m1", 1, "bot",
            """{"kind":"ask","approvalEffectId":"e","text":"Send the email?","actions":[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}]}""",
        )}],"activeRuns":[{"id":"r","userId":"me","botId":"a","threadId":"t","taskId":"k","status":"waiting_input","trigger":"user","routineId":null,"createdAt":"2026-12-24T01:10:00.000Z"}]}"""
    }
}
