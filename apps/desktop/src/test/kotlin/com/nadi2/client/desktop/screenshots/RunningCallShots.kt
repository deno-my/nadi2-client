package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.calls.AudioEnd
import com.nadi2.client.data.calls.AudioListener
import com.nadi2.client.data.calls.AudioNews
import com.nadi2.client.data.calls.CallAudio
import com.nadi2.client.data.calls.CallPhase
import com.nadi2.client.data.calls.LineEvent
import com.nadi2.client.data.calls.LiveLine
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.thread.AudioClip
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.ui.AiConsentQuestion
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.calls.CallHost
import com.nadi2.client.ui.calls.LocalCalls
import com.nadi2.client.ui.calls.callsOf
import com.nadi2.client.ui.theme.LocalReduceMotion
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred

/**
 * Calls as a development build makes them, with all of the app behind them: only the server and the sound are made
 * up. [callShots] has every state there is, from invented calls.
 */
internal fun runningCallShots(phone: Boolean, add: (CallShot) -> Unit) {
    var sound: MadeUpSound? = null
    var host: CallHost? = null

    fun picture(name: String, may: Boolean = true, setup: () -> Unit = {}, interact: ImageComposeScene.() -> Unit) = add(
        CallShot("running-$name", null, { server.live.get() > 0 && server.spacesServed.get() > 0 && server.threadsServed.get() > 0 }, {
            server.withoutGroups()
            setup()
        }, interact) {
            val session = remember { server.session(signedIn = true) }
            val calls = remember { callsOf(session, development = true) { MadeUpSound(may).also { sound = it } }.also { host = it } }
            // The next picture finds the microphone free.
            DisposableEffect(Unit) { onDispose { sound?.close() } }
            CompositionLocalProvider(LocalCalls provides calls, LocalReduceMotion provides true) {
                Box {
                    HomeScreen(session, session.state.value as SessionState.SignedIn, preferences = remember { InMemoryLocalPreferences() }, start = HomeStart(chatWithBot = FakeBots.TRAVEL))
                    AiConsentQuestion(session.consent)
                }
                if (phone && calls?.full == true) Popup(properties = PopupProperties(usePlatformInsets = false)) { PhoneMarks() }
            }
        },
    )

    fun ImageComposeScene.until(what: String, test: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 20_000
        while (!test()) {
            check(System.currentTimeMillis() < deadline) { "$what: ${host?.call?.state?.value}" }
            settle(millis = 50)
        }
        settle(millis = 700)
    }

    fun ImageComposeScene.call() {
        press("Call")
        until("it listens") { host?.call?.state?.value?.hearing == true }
    }

    /** The person asks, and the bot begins to answer. */
    fun ImageComposeScene.ask(until: () -> Boolean) {
        server.voice.heard = "Can we leave the hotel later on Sunday?"
        sound!!.hears()
        until("the bot answers", until)
    }

    picture("1-listening") { call() }
    picture("2-speaking") {
        call()
        ask { sound!!.speaks }
        if (!phone) pressNamed("Travel planner. ")
        settle(millis = 900)
    }
    picture("3-asks-to-share", setup = { server.voice.asks = true }) {
        press("Call")
        settle(millis = 1_500)
    }
    picture("4-not-shared", setup = { server.voice.asks = true }) {
        press("Call")
        settle(millis = 1_500)
        press("Not now")
        settle(millis = 900)
    }
    picture("5-microphone-refused", may = false) {
        press("Call")
        settle(millis = 1_500)
    }
    if (phone) picture("7-over-the-home") {
        call()
        pressNamed("Make call small")
        pressNamed("Back")
        settle(millis = 900)
    }
    picture("6-hung-up") {
        call()
        pressNamed("Hang up")
        until("it is over") { host?.call == null }
    }

    fun live(name: String, setup: () -> Unit = {}, interact: ImageComposeScene.() -> Unit) = picture("live-$name", setup = {
        server.voice.reset()
        server.voice.realtime = true
        setup()
    }, interact = interact)

    fun ImageComposeScene.wideTranscript() {
        if (!phone) pressNamed("Travel planner. ")
        settle(millis = 900)
    }

    live("1-calling") {
        press("Call")
        until("it rings") { host?.call?.state?.value?.phase == CallPhase.CONNECTING && sound?.rings == true }
    }
    live("2-listening") {
        call()
        check(server.voice.line != null)
    }
    live("3-speaking") {
        call()
        server.voice.line!!.run {
            writes("Can we leave the hotel later on Sunday?", byPerson = true)
            say("""{"type":"phase","phase":"speaking"}""")
            writes("Yes. Check out is at noon, so the beach still fits.", byPerson = false)
        }
        until("the bot speaks") { host?.call?.state?.value?.let { it.phase == CallPhase.SPEAKING && it.lines.size == 2 } == true }
        wideTranscript()
    }
    live("4-reconnecting") {
        call()
        server.voice.lineRefusal = 503
        server.voice.line!!.drop()
        until("the line is away") { host?.call?.state?.value?.phase == CallPhase.RECONNECTING }
    }
    live("5-two-live-calls", setup = { server.voice.lineRefusal = 429 }) { call() }
    live("6-own-voice-without-credit", setup = { server.voice.lineEnds = "OpenAI says this account is out of credit." }) {
        call()
        wideTranscript()
    }
    live("7-time-limit") {
        call()
        server.voice.line!!.say("""{"type":"closed","error":"Call duration limit reached."}""")
        until("it is over") { host?.call?.state?.value?.end != null }
    }
}

/** A microphone and a speaker made of numbers. */
private class MadeUpSound(private val may: Boolean) : CallAudio {
    @Volatile
    private var listener: AudioListener? = null
    private val end = CompletableDeferred<AudioEnd>()

    @Volatile
    var speaks = false
        private set

    @Volatile
    var rings = false
        private set

    override suspend fun allowed() = may

    override suspend fun run(listener: AudioListener): AudioEnd {
        this.listener = listener
        listener.told(AudioNews.Open)
        return end.await()
    }

    /** The person speaks for a second and is then silent. */
    fun hears() {
        val rate = LiveLine.SAMPLE_RATE
        val samples = ShortArray((2.4 * rate).toInt()) { i ->
            val syllable = i / (0.2 * rate)
            val at = syllable % 1 / 0.75
            if (syllable >= 5 || at >= 1) return@ShortArray 0
            (1_800 * sin(PI * at).pow(0.5) * (1..20).sumOf { n -> sin(2 * PI * n * 120 * i / rate) / (1 + ((n * 120 - 600) / 300.0).pow(2)) }).toInt().toShort()
        }
        val pcm = ByteArray(samples.size * 2) { (samples[it / 2].toInt() shr (8 * (it % 2))).toByte() }
        for (part in pcm.asList().chunked(1_920)) listener?.heard(part.toByteArray())
    }

    override fun close() {
        end.complete(AudioEnd.CLOSED)
    }

    override fun play(sound: LineEvent.Sound) = Unit

    override fun play(clip: AudioClip) {
        speaks = true
        listener?.told(AudioNews.Playing(true))
    }

    override fun flush() = Unit
    override fun mute(muted: Boolean) = Unit
    override fun speed(speed: Float) = Unit
    override fun ring(on: Boolean) {
        rings = on
    }
}
