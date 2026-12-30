package com.nadi2.client.ui.calls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.calls.CallSession
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.FakeVoices
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The real screens and all that is behind them, for whole calls. Only the server and the sound are made up. The call's own time is the test's. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
internal abstract class WholeCallTesting {
    protected val scheduler = TestCoroutineScheduler()
    protected val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scheduler))
    protected val microphone = MicrophoneTurn.device
    protected lateinit var host: CallHost

    /** The sound of each call, the newest last. */
    protected val sounds = CopyOnWriteArrayList<MadeUpCallAudio>()
    protected val sound get() = sounds.last()
    protected var makeSound: () -> MadeUpCallAudio = { MadeUpCallAudio() }

    /** What the next recordings say. */
    protected val words = ConcurrentLinkedDeque<String>()

    /** The newest message of the chat. */
    protected var seq = 5

    protected val home = FakeHome().apply {
        // A person without credit and without a plan: the included voice speaks and hears for them.
        voices.account = FakeVoices.INCLUDED
        answers["/voice/prepare"] = { 200 to if (voices.speaks("home")) """{"ready":true,"utterances":["${it.field("text")}"]}""" else """{"ready":false,"utterances":[]}""" }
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

    protected fun String.field(name: String) = Json.parseToJsonElement(this).jsonObject[name]?.jsonPrimitive?.content.orEmpty()

    protected fun make(session: SessionManager) = CallHost(scope, SessionCalls(session, scope, microphone, time = scheduler.timeSource) { makeSound().also { sounds += it } }, microphone).also { host = it }

    /** The chat with Writer in the whole app, as on a Mac. */
    protected fun app(test: ComposeUiTest.() -> Unit) = home.openApp(calls = ::make) {
        onAllNodesWithText("Writer").onFirst().performClick()
        waitFor("Here is the plan")
        test()
    }

    /** The same on a phone. */
    protected fun phone(test: ComposeUiTest.() -> Unit) {
        val around: @Composable (@Composable () -> Unit) -> Unit = { content ->
            CompositionLocalProvider(LocalCalls provides (if (::host.isInitialized) host else make(home.session)), content = content)
        }
        home.open(Nadi2FormFactor.TOUCH, around = around, test = test)
    }

    /** Lets the calls go on until [test]. */
    protected fun ComposeUiTest.until(what: String, test: () -> Boolean) = waitUntil(what, 10_000) {
        scheduler.runCurrent()
        test()
    }

    protected fun ComposeUiTest.see(text: String) = until("\"$text\" shows") { shows(text) }

    protected fun ComposeUiTest.press(name: String) {
        see(name)
        onAllNodesWithContentDescription(name).onLast().performClick()
        scheduler.runCurrent()
        waitForIdle()
    }

    protected fun ComposeUiTest.pass(time: Duration) {
        scheduler.advanceTimeBy(time)
        scheduler.runCurrent()
        waitForIdle()
    }

    protected fun bar(says: String, bot: String = "Writer") = "$bot. $says"

    protected fun ComposeUiTest.call() {
        press("Call")
        see(bar("Listening"))
    }

    /** The person says [text], and the call has it written down. */
    protected fun ComposeUiTest.say(text: String) {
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
    protected fun ComposeUiTest.ask(text: String): String {
        val before = home.sentTo("/thread/send").size
        say(text)
        until("\"$text\" is sent") { home.sentTo("/thread/send").size > before }
        assertEquals(text, home.sentTo("/thread/send").last().field("text"))
        see(bar("Thinking"))
        home.happens("a", "thread.message.created", seq, null, FakeHome.said("p$seq", seq, "user", """{"kind":"text","text":"$text"}""", callId))
        return "run-${before + 1}"
    }

    protected fun ComposeUiTest.answers(run: String, text: String) {
        val at = ++seq
        home.happens("a", "thread.message.created", at, run, FakeHome.said("m$at", at, "bot", """{"kind":"text","text":"$text"}"""))
        until("\"$text\" is said") { sound.played.lastOrNull() == text }
    }

    protected fun ComposeUiTest.heardOut() {
        sound.finished()
        until("the bot's words are over") { host.call?.state?.value?.let { !it.hearing } != false }
        pass(CallSession.ECHO_WAIT * 2)
        see(bar("Listening"))
    }

    protected val callId: String get() = home.sentTo("/voice/transcribe").last().field("callId")

    /** All of it is over: the microphone is closed, and the server was told once. */
    protected fun ComposeUiTest.assertOver(told: Int = 1) {
        until("the server knows") { home.sentTo("/calls/end").size >= told }
        until("the microphone is closed") { sounds.none { it.isOpen } && microphone.user.value == null }
        pass(2.minutes)
        assertEquals(told, home.sentTo("/calls/end").size)
        assertFalse(shows("Hang up"))
    }

    protected fun askConsent() {
        fun sharing(allowed: Boolean) = """{"scope":"s","version":"v","recipients":[{"key":"v1","name":"Example Voice","use":"voice","allowed":$allowed}]}"""
        val none = """{"scope":"s","version":"v","recipients":[]}"""
        home.answers["/ai-consent"] = { 200 to if ("voice" in it) sharing(false) else none }
        home.answers["/ai-consent/allow"] = {
            home.answers["/ai-consent"] = { body -> 200 to if ("voice" in body) sharing(true) else none }
            200 to sharing(true)
        }
    }
}
