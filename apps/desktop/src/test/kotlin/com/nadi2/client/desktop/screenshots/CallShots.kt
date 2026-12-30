package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.data.calls.CallEnd
import com.nadi2.client.data.calls.CallLine
import com.nadi2.client.data.calls.CallNote
import com.nadi2.client.data.calls.CallPhase
import com.nadi2.client.data.calls.CallState
import com.nadi2.client.data.calls.LineReason
import com.nadi2.client.data.meetings.ChatPrivacy
import com.nadi2.client.data.thread.RunFailure
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.desktop.fake.FakeAccount
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeCredit
import com.nadi2.client.desktop.fake.FakeRecorder
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.calls.CallHost
import com.nadi2.client.ui.calls.CallStart
import com.nadi2.client.ui.calls.LocalCalls
import com.nadi2.client.ui.meetings.LocalMeetings
import com.nadi2.client.ui.meetings.MeetingHost
import com.nadi2.client.ui.speech.LocalVoiceRecorder
import com.nadi2.client.ui.theme.LocalReduceMotion
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive

/** A picture of the app during a call. [window] is an iPad's size in place of an iPhone's. */
internal class CallShot(val name: String, val window: Pair<Int, Int>?, val ready: () -> Boolean, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

private val IPAD = 1194 to 834
private val CHAT = HomeStart(chatWithBot = FakeBots.TRAVEL)

/** What the pictures press, in the picture's language. */
private class Names(ms: Boolean) {
    val call = if (ms) "Panggil" else "Call"
    val small = if (ms) "Kecilkan panggilan" else "Make call small"
}

/**
 * Every state of a call with a bot, in the app's own screens. The calls are invented: each is only a
 * [CallState]. All are in light, and those with [everyLook] also in dark and in Malay.
 */
internal fun callShots(phone: Boolean, dark: Boolean, add: (CallShot) -> Unit) {
    fun picture(
        name: String, state: (ms: Boolean) -> CallState? = { null }, everyLook: Boolean = false, pad: Boolean = false, thread: (ms: Boolean) -> String = ::talk,
        microphone: MicrophoneTurn = MicrophoneTurn(), commands: AppCommands = AppCommands(), start: HomeStart = CHAT, setup: () -> Unit = {},
        around: @Composable (@Composable () -> Unit) -> Unit = { it() }, interact: ImageComposeScene.(Names) -> Unit = {},
    ) {
        if (dark && !everyLook) return
        fun one(ms: Boolean) = add(
            CallShot(
                "call-$name" + if (ms) "-malay" else "", IPAD.takeIf { pad }, { server.live.get() > 0 && server.spacesServed.get() > 0 && server.threadsServed.get() > 0 },
                {
                    server.withoutGroups()
                    server.thread = thread(ms)
                    setup()
                },
                { it.interact(Names(ms)) },
            ) {
                val content = @Composable { WithCalls(state(ms), microphone, marks = phone && !pad) { around { Home(start, commands) } } }
                if (ms) InMalay(content) else content()
            },
        )
        one(ms = false)
        if (everyLook && !dark) one(ms = true)
    }

    /** Calls, and shows the call [large] or as the bar, whichever of the two it opened as. */
    fun ImageComposeScene.call(names: Names, large: Boolean, wide: Boolean = !phone) {
        press(names.call)
        if (large && wide) pressNamed("Travel planner. ") else if (!large && !wide) press(names.small)
        settle(millis = 900)
    }

    fun bar(name: String, everyLook: Boolean = false, thread: (Boolean) -> String = ::talk, setup: () -> Unit = {}, state: (Boolean) -> CallState) =
        picture("$name-bar", state, everyLook, thread = thread, setup = setup) { call(it, large = false) }

    fun full(name: String, everyLook: Boolean = false, thread: (Boolean) -> String = ::talk, setup: () -> Unit = {}, state: (Boolean) -> CallState) =
        picture("$name-full", state, everyLook, thread = thread, setup = setup) { call(it, large = true) }

    fun both(name: String, thread: (Boolean) -> String = ::talk, setup: () -> Unit = {}, state: (Boolean) -> CallState) {
        bar(name, thread = thread, setup = setup, state = state)
        full(name, thread = thread, setup = setup, state = state)
    }

    picture("01-call-button")
    both("02-calling") { CallState() }
    for ((name, phase) in listOf("03a-listening" to CallPhase.LISTENING, "03b-thinking" to CallPhase.THINKING, "03c-speaking" to CallPhase.SPEAKING)) {
        val state = { ms: Boolean -> going(ms, lines = if (phase == CallPhase.THINKING) 1 else 2).copy(phase = phase) }
        bar(name, everyLook = true, state = state)
        full(name, everyLook = phase == CallPhase.SPEAKING, state = state)
    }
    both("04-muted") { going(it).copy(muted = true) }
    both("05-reconnecting") { going(it).copy(phase = CallPhase.RECONNECTING) }
    both("06-ended", { callThread(it).replace("\"durationSeconds\":252", "\"durationSeconds\":42") }) { going(it).copy(end = CallEnd.ConnectionLost, seconds = 42) }
    for (large in listOf(false, true)) picture("17-silence-" + if (large) "full" else "bar", { going(it).copy(end = CallEnd.Silence(10), seconds = 642) }, everyLook = true) { call(it, large) }
    for (why in CallNote.TurnByTurn.Why.entries) bar("18-turn-by-turn-" + why.name.lowercase().replace('_', '-'), everyLook = true) { going(it, lines = 1).copy(note = CallNote.TurnByTurn(why)) }
    full("18-turn-by-turn", everyLook = true) { going(it, lines = 1).copy(note = CallNote.TurnByTurn(CallNote.TurnByTurn.Why.OUT_OF_CREDIT)) }
    for (why in listOf(LineReason.TIME_LIMIT, LineReason.VOICE_CHANGED, LineReason.SERVER_RESTARTS, LineReason.VOICE_ENDED)) {
        bar("19-ended-" + why.name.lowercase().replace('_', '-'), everyLook = true) { going(it).copy(end = CallEnd.LineClosed(why), seconds = 42) }
    }
    full("19-ended", everyLook = true) { going(it).copy(end = CallEnd.LineClosed(LineReason.VOICE_CHANGED), seconds = 42) }
    // An invented call without a state is one whose microphone was refused.
    picture("07-microphone-refused") { press(it.call) }
    val unanswered = { _: Boolean -> CardScreen(FakeBots.TRAVEL, "Can we leave the hotel later on Sunday?", emptyList(), status = "failed", error = NO_CREDIT).json() }
    both("08-no-model-credit", unanswered, { server.account = FakeAccount(planWithCredit = FakeCredit.plan()) }) { going(it, lines = 1).copy(note = CallNote.NoAnswer(RunFailure("r", FakeBots.TRAVEL, NO_CREDIT))) }
    usedByMeeting(phone) { one, turn, around, setup, interact ->
        picture(one, thread = { talk(it).replace(FakeBots.TRAVEL, FakeBots.NADI) }, microphone = turn, start = HomeStart(chatWithBot = FakeBots.NADI), setup = setup, around = around) { names ->
            interact()
            press(names.call)
        }
    }
    picture("09b-used-by-dictation", setup = { server.voice.transcribes = true }, around = { CompositionLocalProvider(LocalVoiceRecorder provides FakeRecorder(true), content = it) }) {
        pressNamed("Dictate")
        settle(millis = 900)
    }
    both("10-not-caught") { going(it, lines = 1).copy(note = CallNote.DidNotCatch) }
    both("11-approval", { asking(EMAIL, "I will tell Aina about the new time.") }) { going(it).copy(note = CallNote.ApproveOnScreen) }
    both("12-code", { asking(CODE, "The hotel sent you a code.") }) { going(it).copy(note = CallNote.EnterCode, hearing = false) }

    val speaking = { ms: Boolean -> going(ms).copy(phase = CallPhase.SPEAKING) }
    picture("13a-in-another-chat", speaking) {
        call(it, large = false)
        server.thread = OTHER_CHAT
        if (phone) pressNamed("Back")
        press("Writer")
        settle(millis = 1_200)
    }
    val commands = AppCommands()
    picture("13b-in-settings", speaking, commands = commands) {
        call(it, large = false)
        commands.send(AppCommand.Settings)
        settle(millis = 1_500)
    }
    picture("14-speed-menu", speaking) {
        call(it, large = true)
        press("Playback speed: 1x")
    }
    picture("15a-card-closed", everyLook = true, thread = { callThread(it) })
    picture("15b-card-open", everyLook = true, thread = { callThread(it, before = 1) }) { press(if (it.call == "Call") "Phone call" else "Panggilan telefon") }
    if (phone) {
        picture("16a-ipad-full", speaking, pad = true) { call(it, large = true, wide = true) }
        picture("16b-ipad-bar", { going(it) }, pad = true) { call(it, large = false, wide = true) }
    }
}

/** The app with calls, each of which stays in [state]. Without a state the microphone is refused. */
@Composable
private fun WithCalls(state: CallState?, microphone: MicrophoneTurn, marks: Boolean, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val host = remember { CallHost(scope, { _, _, _ -> if (state == null) CallStart.NoMicrophone else CallStart.Began(MutableStateFlow(state), hangUp = {}, mute = {}) }, microphone) }
    // The bars of a sound stand still, so that the pictures are the same each time.
    CompositionLocalProvider(LocalCalls provides host, LocalReduceMotion provides true) {
        content()
        // The full call of a phone lies over the frame, whose clock and home bar a phone draws over all.
        if (marks && host.full) Popup(properties = PopupProperties(usePlatformInsets = false)) { PhoneMarks() }
    }
}

/** A call that has gone on for 42 seconds. */
private fun going(ms: Boolean, lines: Int = 2): CallState {
    val clock = TestTimeSource()
    val began = clock.markNow()
    clock += 42.seconds
    val said = listOf(
        CallLine(mine = true, if (ms) "Boleh kita keluar dari hotel lewat sikit hari Ahad?" else "Can we leave the hotel later on Sunday?"),
        CallLine(mine = false, if (ms) "Boleh. Daftar keluar pukul 12, jadi pantai masih sempat. Saya alihkan bas ke 9:30." else "Yes. Check out is at noon, so the beach still fits. I will move the bus to 9:30."),
    )
    return CallState(phase = CallPhase.LISTENING, hearing = true, lines = said.take(lines), began = began)
}

/** A meeting that is recorded, for the picture [add] makes of a call that cannot start beside it. */
private fun usedByMeeting(phone: Boolean, add: (name: String, MicrophoneTurn, around: @Composable (@Composable () -> Unit) -> Unit, setup: () -> Unit, interact: ImageComposeScene.() -> Unit) -> Unit) {
    var meeting: MeetingHost? = null
    var recorder: ShownRecorder? = null
    add("09a-used-by-meeting", MicrophoneTurn().also { it.take(MicrophoneUser.MEETING) }, { CompositionLocalProvider(LocalMeetings provides meeting, content = it) }, {
        val session = server.session(signedIn = true)
        val made = ShownRecorder(if (phone) ChatPrivacy.PRIVATE else ChatPrivacy.SHARED, Voice.WELL, 12 * 60 + 4, cards = true).also { it.fill(session, all = false) }
        recorder = made
        meeting = runBlocking(Dispatchers.Main) { made.host(session) }
    }) {
        settle(millis = 1_500)
        press("Attach")
        settle(millis = 500)
        press("Record in-person meeting")
        settle(millis = 900)
        press("Start recording")
        val deadline = System.currentTimeMillis() + 20_000
        while (!recorder!!.allHeard) {
            check(System.currentTimeMillis() < deadline) { "the meeting was not recorded in time" }
            settle(millis = 100)
        }
        settle(millis = 900)
        if (phone) pressNamed("Back") else press("Travel planner")
        settle(millis = 1_500)
    }
}

private fun talk(ms: Boolean) = thread(
    "user" to if (ms) "Letakkan rancangan itu pada satu halaman." else "Put the plan on a page.",
    "bot" to if (ms) "Halaman sudah siap. Saya boleh ubah masanya jika anda mahu." else "The page is ready. I can change the times if you like.",
    "user" to if (ms) "Saya telefon sekejap untuk bincang hari Ahad." else "I will call you to talk about Sunday.",
)

private val OTHER_CHAT = thread("user" to "Write a short thank you note for the team.", "bot" to "Here is a short thank you note for the team. Shall I make it warmer?").replace(FakeBots.TRAVEL, FakeBots.WRITER)

/** A bot's chat: who says what, oldest first. */
private fun thread(vararg said: Pair<String, String>): String {
    val now = Clock.System.now()
    val messages = said.mapIndexed { i, (role, text) ->
        """{"id":"r$i","threadId":"t","seq":${i + 1},"role":"$role","blocks":[{"kind":"text","text":${JsonPrimitive(text)}}],""" +
            (if (role == "bot") "\"botId\":\"${FakeBots.TRAVEL}\"," else "") + """"createdAt":"${now - (said.size - i).minutes}"}"""
    }
    return """{"threadId":"t","botId":"${FakeBots.TRAVEL}","cursor":${messages.size},"olderCursor":null,"messages":[${messages.joinToString(",")}]}"""
}

private const val NO_CREDIT = "Not enough model credits. Add credits in Billing or connect your own API key."
private const val EMAIL = """{"kind":"ask","approvalEffectId":"e","text":"Allow Gmail send email → aina@example.com?","actions":[{"id":"allow","label":"Allow once"},{"id":"always","label":"Always allow this tool"},{"id":"deny","label":"Deny"}],""" +
    """"detail":"To: aina@example.com\nSubject: Sunday's bus\nBody: Hi Aina, the bus is now at 9:30."}"""
private const val CODE = """{"kind":"ask","text":"Code for penanghotels.example","input":"secret","purpose":"otp","detail":"Sent by text to your phone.","oneTimeCode":{"origin":"https://penanghotels.example"}}"""

private fun asking(card: String, first: String) = CardScreen(FakeBots.TRAVEL, "I will call you to talk about Sunday.", listOf("""{"kind":"text","text":${JsonPrimitive(first)}}""", card)).json()
