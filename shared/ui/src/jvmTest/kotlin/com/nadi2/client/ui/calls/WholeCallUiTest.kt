package com.nadi2.client.ui.calls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.calls.CallEnd
import com.nadi2.client.data.calls.CallSession
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.speech.microphoneSettings
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A whole call, from its button to its card, through the real screens and all that is behind them. Only the server
 * and the sound are made up. The call's own time is the test's, so ten minutes take no time.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class WholeCallUiTest {
    private val scheduler = TestCoroutineScheduler()
    private val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scheduler))
    private val microphone = MicrophoneTurn.device
    private lateinit var host: CallHost

    /** The sound of each call, the newest last. */
    private val sounds = CopyOnWriteArrayList<MadeUpCallAudio>()
    private val sound get() = sounds.last()
    private var makeSound: () -> MadeUpCallAudio = { MadeUpCallAudio() }

    /** What the next recordings say. */
    private val words = ConcurrentLinkedDeque<String>()

    /** The newest message of the chat. */
    private var seq = 5

    private val home = FakeHome().apply {
        // A person without credit and without a plan: the included voice speaks and hears for them.
        answer("/voice/settings", """{"included":true,"transcribe":true,"provider":null,"voiceId":"","providers":[]}""")
        answers["/voice/prepare"] = { 200 to """{"ready":true,"utterances":["${it.field("text")}"]}""" }
        answers["/voice/speak"] = { 200 to it.field("text") }
        answers["/voice/transcribe"] = { 200 to """{"text":"${words.poll().orEmpty()}"}""" }
        answers["/thread/send"] = { 200 to """{"ok":true,"taskId":"t","runId":"run-${sentTo("/thread/send").size}","seq":${++seq}}""" }
        answer("/calls/end", """{"ok":true}""")
        answer("/auth/sign-out", """{"ok":true}""")
    }

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun closed() {
        scope.cancel()
        scheduler.runCurrent()
        val user = microphone.user.value
        user?.let(microphone::giveBack)
        Dispatchers.resetMain()
        assertNull(user, "the microphone was given back")
        assertTrue(sounds.none { it.isOpen })
    }

    private fun String.field(name: String) = Json.parseToJsonElement(this).jsonObject[name]?.jsonPrimitive?.content.orEmpty()

    private fun make(session: SessionManager) = CallHost(scope, SessionCalls(session, scope, microphone) { makeSound().also { sounds += it } }, microphone).also { host = it }

    /** The chat with Writer in the whole app, as on a Mac. */
    private fun app(test: ComposeUiTest.() -> Unit) = home.openApp(calls = ::make) {
        onAllNodesWithText("Writer").onFirst().performClick()
        waitFor("Here is the plan")
        test()
    }

    /** The same on a phone. */
    private fun phone(test: ComposeUiTest.() -> Unit) {
        val around: @Composable (@Composable () -> Unit) -> Unit = { content ->
            CompositionLocalProvider(LocalCalls provides (if (::host.isInitialized) host else make(home.session)), content = content)
        }
        home.open(Nadi2FormFactor.TOUCH, around = around, test = test)
    }

    /** Lets the calls go on until [test]. */
    private fun ComposeUiTest.until(what: String, test: () -> Boolean) = waitUntil(what, 10_000) {
        scheduler.runCurrent()
        test()
    }

    private fun ComposeUiTest.see(text: String) = until("\"$text\" shows") { shows(text) }

    private fun ComposeUiTest.press(name: String) {
        see(name)
        onAllNodesWithContentDescription(name).onLast().performClick()
        scheduler.runCurrent()
        waitForIdle()
    }

    private fun ComposeUiTest.pass(time: Duration) {
        scheduler.advanceTimeBy(time)
        scheduler.runCurrent()
        waitForIdle()
    }

    private fun bar(says: String, bot: String = "Writer") = "$bot. $says"

    private fun ComposeUiTest.call() {
        press("Call")
        see(bar("Listening"))
    }

    /** The person says [text], and the call has it written down. */
    private fun ComposeUiTest.say(text: String) {
        val before = home.sentTo("/voice/transcribe").size
        words += text
        // The call may only just begin to listen, and what came before that is not heard.
        var tries = 0
        until("\"$text\" is written down") {
            if (tries++ % 20 == 0 && home.sentTo("/voice/transcribe").size == before) sound.hears()
            home.sentTo("/voice/transcribe").size > before
        }
    }

    /** They say [text], and it is in the chat. Answers the run of the bot's answer. */
    private fun ComposeUiTest.ask(text: String): String {
        val before = home.sentTo("/thread/send").size
        say(text)
        until("\"$text\" is sent") { home.sentTo("/thread/send").size > before }
        assertEquals(text, home.sentTo("/thread/send").last().field("text"))
        see(bar("Thinking"))
        home.happens("a", "thread.message.created", seq, null, FakeHome.said("p$seq", seq, "user", """{"kind":"text","text":"$text"}""", callId))
        return "run-${before + 1}"
    }

    private fun ComposeUiTest.answers(run: String, text: String) {
        val at = ++seq
        home.happens("a", "thread.message.created", at, run, FakeHome.said("m$at", at, "bot", """{"kind":"text","text":"$text"}"""))
        until("\"$text\" is said") { sound.played.lastOrNull() == text }
    }

    private fun ComposeUiTest.heardOut() {
        sound.finished()
        until("the bot's words are over") { host.call?.state?.value?.let { !it.hearing } != false }
        pass(CallSession.ECHO_WAIT * 2)
        see(bar("Listening"))
    }

    private val callId: String get() = home.sentTo("/voice/transcribe").last().field("callId")

    /** All of it is over: the microphone is closed, and the server was told once. */
    private fun ComposeUiTest.assertOver(told: Int = 1) {
        until("the server knows") { home.sentTo("/calls/end").size >= told }
        until("the microphone is closed") { sounds.none { it.isOpen } && microphone.user.value == null }
        pass(2.minutes)
        assertEquals(told, home.sentTo("/calls/end").size)
        assertFalse(shows("Hang up"))
    }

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

    private fun askConsent() {
        fun sharing(allowed: Boolean) = """{"scope":"s","version":"v","recipients":[{"key":"v1","name":"Example Voice","use":"voice","allowed":$allowed}]}"""
        val none = """{"scope":"s","version":"v","recipients":[]}"""
        home.answers["/ai-consent"] = { 200 to if ("voice" in it) sharing(false) else none }
        home.answers["/ai-consent/allow"] = {
            home.answers["/ai-consent"] = { body -> 200 to if ("voice" in body) sharing(true) else none }
            200 to sharing(true)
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
        FakeHome(without = setOf(ServerRoute.CALL_BOT)).apply { answer("/voice/settings", """{"included":true,"transcribe":true}""") }.openApp(calls = ::make) {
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
        see("Language")
        see(bar("Listening"))
        val second = ask("And tomorrow?")
        answers(second, "None.")
        press("Hang up")
        assertOver()
        assertTrue(shows("Language"))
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
