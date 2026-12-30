package com.nadi2.client.ui.calls

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.calls.CallSession
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.FakeVoices
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.waitFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking

/** Whole live calls, over the app's own line to a made-up server. */
@OptIn(ExperimentalTestApi::class)
internal class WholeLiveCallUiTest : WholeCallTesting() {
    init {
        home.voices.account = FakeVoices.own("openai")
        home.answers["/calls/ticket"] = { 200 to """{"ticket":"ticket-${home.sentTo("/calls/ticket").size}"}""" }
    }

    private val lines get() = home.lines
    private val line get() = lines.opened.last()

    private fun ComposeUiTest.live() {
        press("Call")
        until("it rings") { sounds.lastOrNull()?.done?.contains("ring true") == true }
        until("the line is open") { lines.opened.isNotEmpty() }
        pass(CallSession.SHORTEST_RING)
        see(bar("Listening"))
    }

    private fun rings() = sound.done.filter { it.startsWith("ring") }

    /** The person speaks, and all of it reaches the server. */
    private fun ComposeUiTest.speaks() {
        val before = lines.sound.size
        sound.hears()
        until("the server hears it") { lines.sound.size == before + SPOKEN }
    }

    private fun ComposeUiTest.assertOverLive(told: Int = 1) {
        assertOver(told)
        assertEquals(emptyList(), home.sentTo("/thread/send"), "the server saved the words itself")
        assertEquals(emptyList(), home.sentTo("/voice/transcribe"))
        assertEquals(emptyList(), home.sentTo("/voice/speak"))
    }

    @Test
    fun fromTheButtonToTheCard() = app {
        press("Call")
        until("the line is open") { lines.opened.isNotEmpty() }
        assertTrue(shows(bar("Calling…")))
        assertEquals(listOf("ring true"), rings())
        pass(CallSession.SHORTEST_RING)
        see(bar("Listening"))
        assertEquals(listOf("ring true", "ring false"), rings())
        assertEquals(MicrophoneUser.CALL, microphone.user.value)
        val ticket = home.sentTo("/calls/ticket").single()
        val id = ticket.field("callId")
        assertEquals(listOf("a", "home"), listOf(ticket.field("botId"), ticket.field("spaceId")))
        assertEquals("Bearer ticket-1", line.signIn)
        assertEquals(mapOf("botId" to "a", "spaceId" to "home", "callId" to id, "resume" to "offer", "language" to "en"), line.query)

        speaks()
        line.writes("What is on today?", byPerson = true)
        line.phase("thinking")
        see(bar("Thinking"))
        line.phase("speaking")
        line.speak("Two meetings.")
        line.writes("Two meetings.", byPerson = false)
        see(bar("Speaking"))
        until("it is heard") { sound.played.toList() == listOf("Two meetings.") }
        // The server puts both in the chat, as the call goes on.
        home.happens("a", "thread.message.created", ++seq, null, FakeHome.said("u", seq, "user", """{"kind":"text","text":"What is on today?"}""", id))
        home.happens("a", "thread.message.created", ++seq, "live", FakeHome.said("b", seq, "bot", """{"kind":"text","text":"Two meetings."}""", id))
        // The person can speak into it.
        speaks()
        line.phase("listening")
        see(bar("Listening"))
        press("Hang up")
        until("the bar is gone") { !shows("Hang up") }
        assertOverLive()
        assertEquals("end", line.got.last { it != "alive" })
        assertEquals(1, lines.opened.size)
        assertEquals(id, home.sentTo("/calls/end").single().field("callId"))
        home.happens("a", "thread.message.created", ++seq, null, FakeHome.said("end", seq, "bot", """{"kind":"voice_call","callId":"$id","title":"","durationSeconds":42}"""))
        waitFor("Phone call")
        // The card has the words, once.
        onAllNodesWithText("Phone call").onLast().performClick()
        waitFor("Two meetings.")
        for (text in listOf("What is on today?", "Two meetings.")) assertEquals(1, onAllNodesWithText(text).fetchSemanticsNodes().size, text)
    }

    @Test
    fun onAPhoneItIsLargeAndShowsTheWords() = phone {
        press("Call")
        until("the line is open") { lines.opened.isNotEmpty() }
        pass(CallSession.SHORTEST_RING)
        see("Listening")
        line.say("""{"type":"caption","speaker":"user","text":"Good"}""")
        see("Good")
        line.writes("Good morning", byPerson = true)
        line.writes("Good morning to you.", byPerson = false)
        see("Good morning to you.")
        assertTrue(shows("Good morning"))
        assertFalse(shows("Good"))
        press("Hang up")
        until("the large call is gone") { !shows("Hang up") }
        assertOverLive()
    }

    @Test
    fun thePersonInterrupts() = app {
        live()
        line.phase("speaking")
        line.speak("First, ")
        line.speak("second, ")
        until("the bot speaks") { sound.played.size == 2 }
        sound.done.clear()
        line.say("""{"type":"speech_started"}""")
        until("its sound stops") { sound.done.toList() == listOf("flush") }
        assertTrue(shows(bar("Listening")))
        line.speak("Yes?")
        until("what it says next is heard") { sound.played.last() == "Yes?" }
        assertEquals(1, sound.done.size)
        press("Hang up")
        assertOverLive()
    }

    /** The call goes on turn by turn, to its end. */
    private fun ComposeUiTest.goesOnInTurns(sent: Int = 1) {
        assertTrue(sound.isOpen)
        val heard = lines.sound.size
        answers(ask("What is on today?"), "Two meetings.")
        see(bar("Speaking"))
        heardOut()
        assertEquals(sent, home.sentTo("/thread/send").size)
        assertEquals(1, home.sentTo("/voice/transcribe").map { it.field("callId") }.distinct().size)
        assertEquals(heard, lines.sound.size)
        assertEquals(1, sounds.size)
        press("Hang up")
        assertOver()
        assertEquals(callId, home.sentTo("/calls/end").single().field("callId"))
    }

    @Test
    fun aLineThatIsNotReachedGoesOnTurnByTurn() {
        lines.reachable = false
        app {
            call()
            assertEquals("ring false", rings().last())
            goesOnInTurns()
        }
    }

    @Test
    fun aLineThatClosesAtOnceGoesOnTurnByTurn() {
        lines.greeting = """{"type":"closed","error":"Could not start live voice."}"""
        app {
            call()
            goesOnInTurns()
        }
    }

    @Test
    fun withTwoLiveCallsAlreadyItGoesOnTurnByTurnAndSaysSo() {
        lines.refusal = 429
        app {
            press("Call")
            see(bar("Listening. Turn by turn: you already have two live calls"))
            goesOnInTurns()
        }
    }

    @Test
    fun withTooManyRequestsItGoesOnTurnByTurnAndSaysSo() {
        home.answer("/calls/ticket", """{"code":"RATE_LIMITED","status":429,"message":"Slow down"}""", 429)
        app {
            press("Call")
            see(bar("Listening. Turn by turn: too many requests right now"))
            goesOnInTurns()
        }
    }

    @Test
    fun anOwnVoiceWithoutCreditGoesOnTurnByTurn() {
        lines.greeting = """{"type":"closed","error":"OpenAI says this account is out of credit."}"""
        app {
            press("Call")
            see(bar("Listening. Turn by turn: your voice provider is out of credit"))
            // The server speaks and hears with the included voice then.
            goesOnInTurns()
        }
    }

    @Test
    fun anOwnVoiceThatRunsOutOfCreditInTheCallGoesOnTurnByTurn() = app {
        live()
        speaks()
        line.writes("Hello", byPerson = true)
        line.writes("Good morning.", byPerson = false)
        val id = home.sentTo("/calls/ticket").single().field("callId")
        line.closes("OpenAI says this account is out of credit.")
        see(bar("Listening. Turn by turn: your voice provider is out of credit"))
        // The last words of the line come to the chat only now.
        home.happens("a", "thread.message.created", ++seq, "live", FakeHome.said("b", seq, "bot", """{"kind":"text","text":"Good morning."}""", id))
        waitFor("Good morning.")
        assertEquals(0, home.sentTo("/thread/send").size)
        goesOnInTurns()
        assertEquals(id, callId)
        assertEquals(listOf("What is on today?"), home.sentTo("/thread/send").map { it.field("text") })
        assertEquals(listOf("Two meetings."), home.sentTo("/voice/speak").map { it.field("text") })
    }

    @Test
    fun aServerWhoseOwnVoicesHaveNoOtherToFallBackOnSaysWhyAndEnds() {
        lines.greeting = """{"type":"closed","error":"OpenAI says this account is out of credit."}"""
        home.answer("/voice/transcribe", """{"code":"VOICE_OUT_OF_CREDIT","status":402,"message":"OpenAI says this account is out of credit."}""", 402)
        app {
            press("Call")
            see(bar("Listening. Turn by turn: your voice provider is out of credit"))
            say("Hello")
            see(bar("Your voice provider is out of credit"))
            say("Hello?")
            say("Anybody?")
            see(bar("Call ended. Your voice provider is out of credit"))
            assertOver()
        }
    }

    @Test
    fun aLineThatDropsAndComesBackLosesNoWord() = app {
        live()
        speaks()
        lines.reachable = false
        line.drop()
        see(bar("Reconnecting…"))
        until("the tone") { sound.played.count { it == "tone" } == 1 }
        // Said while it is away.
        repeat(5) { sound.hears() }
        pass(20.seconds)
        assertTrue(shows(bar("Reconnecting…")))
        assertTrue(sound.isOpen)
        lines.reachable = true
        until("it is back") {
            scheduler.advanceTimeBy(100)
            lines.opened.size == 2
        }
        see(bar("Listening"))
        until("the other tone") { sound.played.count { it == "tone" } == 2 }
        assertEquals(6 * SPOKEN, lines.sound.size)
        assertEquals((1L..lines.numbers.size).toList(), lines.numbers.toList())
        // All of it before it says that this was all.
        assertEquals(listOf("return") + List(line.got.indexOf("alive") - 1) { "audio" } + "alive", line.got.take(line.got.indexOf("alive") + 1))
        assertEquals("return", line.query["resume"])
        assertEquals(lines.opened.first().query["callId"], line.query["callId"])
        assertTrue(line.signIn != lines.opened.first().signIn, "a ticket opens one connection")
        assertEquals(4_000, lines.opened.first().code?.toInt() ?: 4_000)
        speaks()
        press("Hang up")
        assertOverLive()
    }

    @Test
    fun aLineThatStaysAwayEndsTheCall() = app {
        live()
        lines.reachable = false
        line.drop()
        see(bar("Reconnecting…"))
        pass(29.seconds)
        assertTrue(shows(bar("Reconnecting…")))
        pass(2.seconds)
        see(bar("Call ended. The connection was lost"))
        assertOverLive()
    }

    private fun ends(sentence: String, says: String) = app {
        live()
        line.closes(sentence)
        see(bar("Call ended. ${says.trimEnd('.')}"))
        assertOverLive()
    }

    @Test
    fun theTimeLimitSaysSo() = ends("Call duration limit reached.", "The call reached its time limit.")

    @Test
    fun aServerThatRestartsSaysSo() = ends("Server is restarting.", "The server is restarting. Call again in a moment.")

    @Test
    fun aVoiceThatHangsUpSaysSo() = ends("The voice service ended the call.", "Your voice provider ended the call.")

    @Test
    fun whileMutedNothingIsSent() = app {
        live()
        speaks()
        val before = lines.sound.size
        press("Mute")
        see(bar("Muted"))
        assertEquals("mute true", sound.done.last())
        sound.hears()
        pass(5.seconds)
        assertEquals(before, lines.sound.size)
        // The bot is still heard.
        line.speak("Take your time.")
        until("it is heard") { sound.played.lastOrNull() == "Take your time." }
        press("Unmute")
        see(bar("Listening"))
        speaks()
        assertEquals(before + SPOKEN, lines.sound.size)
        press("Hang up")
        assertOverLive()
    }

    @Test
    fun mutedWhileTheLineIsAwayNothingIsKeptForLater() = app {
        live()
        speaks()
        lines.reachable = false
        line.drop()
        see(bar("Reconnecting…"))
        press("Mute")
        until("it is muted") { sound.done.last() == "mute true" }
        sound.hears()
        pass(1.seconds)
        lines.reachable = true
        until("it is back") {
            scheduler.advanceTimeBy(100)
            lines.opened.size == 2
        }
        see(bar("Muted"))
        assertEquals(SPOKEN, lines.sound.size)
        press("Hang up")
        assertOverLive()
    }

    @Test
    fun whileACodeIsAskedForNothingIsSent() = app {
        live()
        speaks()
        home.happens("a", "thread.message.created", ++seq, "work", FakeHome.said("code", seq, "bot", CODE))
        home.happens("a", "run.waiting_input", ++seq, "work", "{}")
        until("it does not listen") { host.call?.state?.value?.hearing == false }
        see(bar("Not listening. Enter the code on screen. The call listens again after that"))
        sound.hears()
        pass(5.seconds)
        assertEquals(SPOKEN, lines.sound.size)
        press("Hang up")
        assertOverLive()
    }

    @Test
    fun aPermissionIsGivenOnTheScreenOnly() = app {
        live()
        val id = home.sentTo("/calls/ticket").single().field("callId")
        home.happens("a", "thread.message.created", ++seq, "work", FakeHome.said("ask", seq, "bot", """{"kind":"ask","approvalEffectId":"e","text":"Send the email?","actions":[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}]}""", id))
        home.happens("a", "run.waiting_input", ++seq, "work", "{}")
        see(bar("Needs you. Approve or deny it on screen"))
        speaks()
        line.writes("Yes, allow it", byPerson = true)
        pass(5.seconds)
        assertTrue(shows(bar("Needs you. Approve or deny it on screen")))
        assertEquals(emptyList(), home.posted.map { it.first }.filter { "answer" in it || "approv" in it })
        press("Hang up")
        assertOverLive()
    }

    @Test
    fun aVoiceChangedDuringACallIsTheNextCalls() = app {
        live()
        home.voices.account = FakeVoices.INCLUDED
        speaks()
        line.writes("Still you?", byPerson = true)
        pass(1.minutes)
        assertTrue(shows(bar("Listening")))
        assertEquals(1, lines.opened.size)
        line.closes("Your voice settings changed during the call. Start a new call to use them.")
        see(bar("Call ended. Your voice settings changed. Call again to use them"))
        press("Close")
        until("the bar is gone") { host.call == null }
        assertOverLive()
        call()
        ask("Hello")
        assertEquals(1, lines.opened.size)
        press("Hang up")
        assertOver(told = 2)
    }

    private fun turnByTurnFromTheStart() = app {
        call()
        ask("Hello")
        press("Hang up")
        assertOver()
        assertEquals(0, lines.opened.size)
        assertEquals(emptyList(), home.sentTo("/calls/ticket"))
        assertFalse("ring true" in sound.done)
    }

    @Test
    fun aServerThatSaysNothingOfLiveCallsHasTurnByTurnOnes() {
        home.voices.account = """{"included":false,"transcribe":true,"provider":"openai","voiceId":"","providers":[]}"""
        turnByTurnFromTheStart()
    }

    @Test
    fun nadiBotCreditIsAlwaysTurnByTurn() {
        // Also when the server says that its own voice could be live.
        home.voices.account = FakeVoices.INCLUDED.replace(""""realtime":false""", """"realtime":true""")
        turnByTurnFromTheStart()
    }

    @Test
    fun withoutAYesToSharingNoTicketIsAskedFor() {
        askConsent()
        app {
            press("Call")
            see("Not now")
            onAllNodesWithText("Not now").onLast().performClick()
            see("Review AI data sharing in Account settings before continuing.")
            assertFalse(sounds.any { it.asked })
            assertEquals(emptyList(), home.sentTo("/calls/ticket"))
            press("Call")
            see("Allow")
            onAllNodesWithText("Allow").onLast().performClick()
            until("the line is open") { lines.opened.isNotEmpty() }
            pass(CallSession.SHORTEST_RING)
            see(bar("Listening"))
            press("Hang up")
            assertOverLive()
        }
    }

    @Test
    fun aSecondCallEndsTheFirst() = app {
        live()
        val first = sound
        val writer = host.call!!.bot
        runOnIdle { host.start(writer.copy(id = "b", name = "Researcher"), full = false) }
        until("the second line is open") { lines.opened.size == 2 }
        pass(CallSession.SHORTEST_RING)
        see(bar("Listening", "Researcher"))
        assertFalse(first.isOpen)
        assertEquals("end", lines.opened.first().got.last { it != "alive" })
        press("Hang up")
        assertOverLive(told = 2)
    }

    @Test
    fun signingOutEndsTheCallWhileTheServerStillKnowsThem() = app {
        live()
        press("Settings")
        see("Sign out")
        onAllNodesWithText("Sign out").onLast().performScrollTo().performClick()
        until("it is asked") { shows("Sign out?") }
        onAllNodesWithText("Sign out").onLast().performClick()
        until("they are signed out") { home.session.state.value is SessionState.SignedOut }
        assertFalse(sound.isOpen)
        assertNull(host.call)
        assertEquals("end", line.got.last { it != "alive" })
        val asked = home.askedAs.toList()
        assertTrue(asked.indexOfFirst { it == "/calls/end" to "t" } in 0..<asked.indexOfFirst { it.first == "/auth/sign-out" }, "$asked")
        assertOverLive()
        assertEquals(1, lines.opened.size)
    }

    @Test
    fun whoIsSignedOutByTheServerLeavesNoLine() = app {
        live()
        home.answer("/me", """{"code":"UNAUTHORIZED","status":401,"message":"Sign in"}""", status = 401)
        runBlocking { home.session.onSessionRefused("t") }
        until("they are signed out") { home.session.state.value is SessionState.SignedOut }
        waitForIdle()
        until("the microphone is closed") { !sound.isOpen }
        until("the line is closed") { line.code != null }
        pass(1.minutes)
        assertNull(host.call)
        assertEquals(1, lines.opened.size)
    }

    @Test
    fun quittingEndsTheCallFirst() = app {
        live()
        var quits = 0
        assertTrue(host.endsBefore { quits++ })
        until("it quits") { quits == 1 }
        assertFalse(sound.isOpen)
        assertEquals("end", line.got.last { it != "alive" })
        assertEquals(1, home.sentTo("/calls/end").size)
    }

    @Test
    fun tenMinutesOfSilenceEndTheCallAndItSaysWhy() = app {
        live()
        pass(9.minutes)
        line.writes("Are you there?", byPerson = true)
        line.phase("speaking")
        see(bar("Speaking"))
        // It is not cut off while the bot speaks.
        pass(11.minutes)
        line.phase("listening")
        see(bar("Listening"))
        pass(CallSession.LONGEST_SILENCE - 5.seconds)
        assertTrue(shows(bar("Listening")))
        pass(6.seconds)
        see(bar("Call ended. You said nothing for 10 minutes"))
        assertOverLive()
        assertEquals("end", line.got.last { it != "alive" })
        assertEquals(1, lines.opened.size)
    }

    private companion object {
        /** The bytes of what [MadeUpCallAudio.hears] gives. */
        const val SPOKEN = 115_200
        const val CODE = """{"kind":"ask","text":"Password for the hotel","input":"secret","purpose":"password","status":"pending"}"""
    }
}
