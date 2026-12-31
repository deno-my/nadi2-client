package com.nadi2.client.ui.calls

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.calls.CallEnd
import com.nadi2.client.data.calls.CallSession
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.FakeVoices
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.speech.microphoneSettings
import com.nadi2.client.ui.waitFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking

/**
 * A whole call, from its button to its card, through the real screens and all that is behind them. Only the server
 * and the sound are made up. The call's own time is the test's, so ten minutes take no time.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
internal class WholeCallUiTest : WholeCallTesting() {
    @Test
    fun fromTheButtonToTheCardWithoutCreditOrAPlan() = app {
        call()
        assertTrue(sound.isOpen)
        assertEquals(MicrophoneUser.CALL, microphone.user.value)
        val run = ask("What is on today?")
        assertEquals("en", home.sentTo("/voice/transcribe").last().field("language"))
        assertTrue(home.sentTo("/thread/send").last().field("clientNonce").startsWith("call:$callId:"))
        answers(run, "Two meetings.")
        see(bar("Speaking"))
        assertEquals(callId, home.sentTo("/voice/speak").last().field("callId"))
        heardOut()
        press("Hang up")
        until("the bar is gone") { !shows("Hang up") }
        assertOver()
        val end = home.sentTo("/calls/end").single()
        assertEquals(listOf("a", callId), listOf(end.field("botId"), end.field("callId")))
        home.happens("a", "thread.message.created", ++seq, null, FakeHome.said("end", seq, "bot", """{"kind":"voice_call","callId":"$callId","title":"","durationSeconds":42}"""))
        waitFor("Phone call")
        assertTrue(shows("Call"))
    }

    @Test
    fun onAPhoneTheSameCallIsLarge() = phone {
        press("Call")
        see("Listening")
        words += "Hello"
        var tries = 0
        until("it is sent") {
            if (tries++ % 20 == 0 && words.isNotEmpty()) sound.hears()
            home.sentTo("/thread/send").isNotEmpty()
        }
        see("Thinking")
        answers("run-1", "Good morning.")
        see("Speaking")
        assertTrue(shows("Hello") && shows("Good morning."))
        press("Hang up")
        until("the large call is gone") { !shows("Hang up") }
        assertOver()
        assertTrue(shows("Call"))
    }

    @Test
    fun anAnswerRefusedForLackOfCreditIsSaidAndTheCallStaysOn() {
        home.answer("/billing/status", """{"balanceUsd":0,"access":false,"canManage":true,"creditPurchasesEnabled":true}""")
        app {
            call()
            val run = ask("Write a report")
            home.happens("a", "run.failed", ++seq, run, """{"error":"Not enough model credits. Add credits in Billing or connect your own API key.","retryable":true}""")
            until("it is said") { sound.played.isNotEmpty() }
            assertEquals("I can't answer now. There is not enough model credit.", sound.played.last())
            assertTrue(sound.isOpen)
            sound.finished()
            pass(CallSession.ECHO_WAIT * 2)
            press("Transcript")
            see("Add credit")
            see("Listening")
            press("Make call small")
            // They have added some, and ask again.
            val again = ask("And now?")
            answers(again, "Here it is.")
            heardOut()
            press("Hang up")
            assertOver()
        }
    }

    @Test
    fun withoutAYesToSharingTheMicrophoneIsNotEvenAskedFor() {
        askConsent()
        app {
            press("Call")
            see("Not now")
            assertTrue(shows(bar("Calling…")))
            onAllNodesWithText("Not now").onLast().performClick()
            see("Review AI data sharing in Account settings before continuing.")
            assertNull(host.call)
            assertFalse(sounds.any { it.asked })
            assertNull(microphone.user.value)
            // Asked again, they say yes, and the call begins.
            press("Call")
            see("Allow")
            onAllNodesWithText("Allow").onLast().performClick()
            see(bar("Listening"))
            press("Hang up")
            assertOver()
        }
    }

    @Test
    fun hangingUpWhileTheQuestionIsOpenTakesItAway() {
        askConsent()
        app {
            press("Call")
            see("Not now")
            runOnIdle { host.call!!.hangUp() }
            until("the question is gone") { !shows("Not now") }
            pass(1.minutes)
            assertNull(host.call)
            assertEquals(0, sounds.size)
            assertEquals(0, home.sentTo("/calls/end").size)
        }
    }

    @Test
    fun aRefusedMicrophoneStartsNoCall() {
        makeSound = { MadeUpCallAudio(may = false) }
        app {
            press("Call")
            see("Allow microphone access to call a bot.")
            if (microphoneSettings != null) assertTrue(shows("Could not start the call"))
            assertTrue(sound.asked)
            assertFalse(sound.isOpen)
            assertNull(host.call)
            assertEquals(0, home.sentTo("/calls/end").size)
        }
    }

    @Test
    fun aBotWithoutAVoiceLeadsToVoiceSettings() {
        home.answer("/voice/prepare", """{"ready":false,"utterances":[]}""")
        app {
            press("Call")
            until("the call is off") { host.call == null }
            see("Voice")
            assertEquals(0, sounds.size)
        }
    }

    @Test
    fun aServerThatRefusesSaysWhy() {
        home.answer("/voice/prepare", """{"code":"SUBSCRIPTION_REQUIRED","status":402,"message":"Choose a plan first."}""", 402)
        app {
            press("Call")
            see("Choose a plan first.")
            assertNull(host.call)
            assertEquals(0, sounds.size)
        }
    }

    @Test
    fun aServerWithoutCallsHasNoButton() {
        FakeHome(without = setOf(ServerRoute.CALL_BOT)).apply { voices.account = FakeVoices.INCLUDED }.openApp(calls = ::make) {
            onAllNodesWithText("Writer").onFirst().performClick()
            waitFor("Send")
            assertFalse(shows("Call"))
        }
    }

    @Test
    fun oneThatHasThemOffHasNoButtonEither() {
        home.answer("/me", """{"ticketBoardEnabled":false,"userId":"me","email":"me@example.com","name":"me","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"x","avatarStyle":"organic","billingEnabled":false,"phoneCallsEnabled":false}""")
        app {
            waitFor("Send")
            until("the button is gone") { !shows("Call") }
        }
    }

    private fun hangsUp(told: Int = 1, before: ComposeUiTest.() -> Unit) = app {
        before()
        press("Hang up")
        until("the call is off the screen") { host.call == null }
        assertOver(told)
        // The chat writes again as if nothing had been.
        assertTrue(shows("Call"))
    }

    @Test
    fun hangingUpWhileItIsCalling() {
        makeSound = { MadeUpCallAudio(opens = false) }
        // It never began, so there is nothing to tell.
        hangsUp(told = 0) {
            press("Call")
            until("the sound opens") { sounds.lastOrNull()?.isOpen == true }
            assertTrue(shows(bar("Calling…")))
        }
    }

    @Test
    fun hangingUpWhileItListens() = hangsUp { call() }

    @Test
    fun hangingUpWhileItIsMuted() = hangsUp {
        call()
        press("Mute")
        see(bar("Muted"))
        assertEquals("mute true", sound.done.last())
    }

    @Test
    fun hangingUpWhileTheBotThinks() = hangsUp {
        call()
        ask("Hello")
    }

    @Test
    fun hangingUpWhileTheBotSpeaks() = hangsUp {
        call()
        answers(ask("Hello"), "Good morning.")
        see(bar("Speaking"))
    }

    @Test
    fun hangingUpWhileAPermissionWaits() = hangsUp {
        call()
        val run = ask("Send it")
        home.happens("a", "thread.message.created", ++seq, run, FakeHome.said("ask", seq, "bot", """{"kind":"ask","approvalEffectId":"e","text":"Send the email?","actions":[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}]}"""))
        home.happens("a", "run.waiting_input", ++seq, run, "{}")
        see(bar("Needs you. Approve or deny it on screen"))
    }

    @Test
    fun aSecondCallEndsTheFirst() = app {
        call()
        val first = sound
        onAllNodesWithText("Researcher").onLast().performClick()
        waitFor("Message Researcher")
        // The other chat offers no call while one goes on, so the host is asked as anything else would.
        assertFalse(shows("Call"))
        val writer = host.call!!.bot
        runOnIdle { host.start(writer.copy(id = "b", name = "Researcher"), full = false) }
        see(bar("Listening", "Researcher"))
        assertFalse(first.isOpen)
        assertTrue(sound !== first && sound.isOpen)
        assertEquals(MicrophoneUser.CALL, microphone.user.value)
        until("the server knows of the first") { home.sentTo("/calls/end").size == 1 }
        assertEquals("a", home.sentTo("/calls/end").single().field("botId"))
        press("Hang up")
        assertOver(told = 2)
        assertEquals("b", home.sentTo("/calls/end").last().field("botId"))
    }

    @Test
    fun theCallGoesOnInAnotherChatAndInSettings() = app {
        call()
        val run = ask("What is on today?")
        onAllNodesWithText("Researcher").onLast().performClick()
        waitFor("Message Researcher")
        see(bar("Thinking"))
        answers(run, "Two meetings.")
        heardOut()
        press("Settings")
        see("Send with Enter")
        see(bar("Listening"))
        val second = ask("And tomorrow?")
        answers(second, "None.")
        press("Hang up")
        assertOver()
        assertTrue(shows("Send with Enter"))
    }

    @Test
    fun signingOutEndsTheCallWhileTheServerStillKnowsThem() = app {
        call()
        press("Settings")
        see("Sign out")
        onAllNodesWithText("Sign out").onLast().performScrollTo().performClick()
        until("it is asked") { shows("Sign out?") }
        onAllNodesWithText("Sign out").onLast().performClick()
        until("they are signed out") { home.session.state.value is SessionState.SignedOut }
        assertFalse(sound.isOpen)
        assertNull(host.call)
        val asked = home.askedAs.toList()
        val end = asked.indexOfFirst { it.first == "/calls/end" }
        assertEquals("t", asked[end].second)
        assertTrue(end < asked.indexOfFirst { it.first == "/auth/sign-out" }, "$asked")
        assertOver()
    }

    @Test
    fun nothingOfACallIsSentAsSomebodyElse() = app {
        call()
        ask("Hello")
        home.answer("/me", """{"code":"UNAUTHORIZED","status":401,"message":"Sign in"}""", status = 401)
        runBlocking { home.session.onSessionRefused("t") }
        until("they are signed out") { home.session.state.value is SessionState.SignedOut }
        waitForIdle()
        until("the microphone is closed") { !sound.isOpen }
        home.answers.remove("/me")
        home.answer("/auth/sign-in/email", """{"token":"t2","expiresAt":"2027-01-01T00:00:00.000Z"}""")
        runBlocking { home.session.signIn("other@example.com", "secret") }
        waitForIdle()
        pass(2.minutes)
        assertNull(host.call)
        assertEquals(emptyList(), home.askedAs.filter { it.second != "t" && (it.first.startsWith("/calls") || it.first.startsWith("/voice") || it.first == "/thread/send") })
    }

    @Test
    fun quittingEndsTheCallFirst() = app {
        var quits = 0
        assertFalse(host.endsBefore { quits++ })
        call()
        assertTrue(host.endsBefore { quits++ })
        assertEquals(0, quits)
        until("it quits") { quits == 1 }
        assertFalse(sound.isOpen)
        assertEquals(1, home.sentTo("/calls/end").size)
    }

    @Test
    fun tenMinutesOfSilenceEndTheCallAndItSaysWhy() = app {
        call()
        pass(9.minutes)
        val run = ask("Are you there?")
        answers(run, "Yes.")
        // It is not cut off while it speaks, and the time counts from its last word on.
        pass(20.minutes)
        see(bar("Speaking"))
        heardOut()
        pass(CallSession.LONGEST_SILENCE - 5.seconds)
        assertTrue(shows(bar("Listening")))
        pass(5.seconds)
        see(bar("Call ended. You said nothing for 10 minutes"))
        assertEquals(CallEnd.Silence(10), host.call?.state?.value?.end)
        assertOver()
        press("Close")
        until("the bar is gone") { host.call == null }
    }

    private fun keeps(user: MicrophoneUser, says: String) = app {
        assertTrue(microphone.take(user))
        press("Call")
        see(says)
        assertNull(host.call)
        assertEquals(0, sounds.size)
        assertEquals(user, microphone.user.value)
        microphone.giveBack(user)
        until("the sentence is gone") { !shows(says) }
        call()
        assertFalse(microphone.take(user), "the call has it")
        press("Hang up")
        assertOver()
    }

    @Test
    fun aMeetingKeepsTheMicrophone() = keeps(MicrophoneUser.MEETING, "A meeting is being recorded. Stop it to call.")

    @Test
    fun dictationKeepsTheMicrophone() = keeps(MicrophoneUser.DICTATION, "The microphone is in use. Finish that first.")

    @Test
    fun theBoxWritesDuringACall() = app {
        call()
        onNode(hasSetTextAction() and hasContentDescription("Message Writer")).performTextInput("A note")
        press("Send")
        until("it is sent") { home.sentTo("/thread/send").isNotEmpty() }
        assertNotEquals("call", home.sentTo("/thread/send").single().field("clientNonce").substringBefore(':'))
        press("Hang up")
        assertOver()
    }
}
