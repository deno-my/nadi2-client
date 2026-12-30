package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.meetings.ChatPrivacy
import com.nadi2.client.data.meetings.MeetingAudio
import com.nadi2.client.data.meetings.MeetingChat
import com.nadi2.client.data.meetings.MeetingMicrophone
import com.nadi2.client.data.meetings.MeetingServer
import com.nadi2.client.data.meetings.MeetingSound
import com.nadi2.client.data.meetings.Meetings
import com.nadi2.client.data.meetings.MicrophoneEnd
import com.nadi2.client.data.offline.MemoryOfflineDisk
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.meetings.LocalMeetings
import com.nadi2.client.ui.meetings.MeetingCard
import com.nadi2.client.ui.meetings.MeetingDevice
import com.nadi2.client.ui.meetings.MeetingHost
import com.nadi2.client.ui.meetings.MeetingQuestions
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

internal class MeetingShot(val name: String, val malay: Boolean, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

private val SENTENCES = listOf(
    "Okay, the opening is on Saturday the ninth.",
    "For the food we have two quotes, twelve hundred and nine fifty for the same menu. Let's take the second one.",
    "Mei will call them today. Parking is the problem.",
    "The lot behind is closed until the fifteenth, so we need to ask the school if we can use theirs. I can ask them tomorrow morning.",
    "Good. And the leaflets, two hundred copies. Please check the phone number before we print.",
)

private val BEFORE = CardScreen(FakeBots.NADI, "What is on for today?", listOf(said("One thing: the team meets at 9:30 about the shop's opening.")), status = null)

/** An hour's talk is long: enough of it that the chat folds it. */
private val IN_CHAT = CardScreen(
    FakeBots.NADI, (SENTENCES + SENTENCES).joinToString(" "),
    listOf(said("Opening: **Saturday, 9 January**\n\nDecided: the RM 950 food quote\n\nNext steps:\n- Mei calls the caterer today\n- Ask the school about parking\n- Check and print 200 leaflets")),
    status = null,
)

/** How the voice service does in a picture. */
internal enum class Voice { WELL, SLOW, GONE }

/** A recorder with a made-up microphone, which hears a whole meeting at once, and the app's own store and pages. */
internal class ShownRecorder(private val privacy: ChatPrivacy?, private val voice: Voice, private val length: Int, private val cards: Boolean) {
    private val disk = MemoryOfflineDisk { System.currentTimeMillis() }
    private var at = 0L
    private var seconds = 0
    private var ends: MicrophoneEnd? = null
    private var heard = 0
    private var live = false
    private val turn = MicrophoneTurn()

    /** The microphone has given all there is. */
    @Volatile var allHeard = false
        private set

    private val microphone = object : MeetingMicrophone {
        override suspend fun allowed() = true

        override suspend fun listen(stop: Deferred<Unit>, onSound: (MeetingSound) -> Unit): MicrophoneEnd {
            val packet = MeetingAudio.adts(ByteArray(24) { 1 })
            for (i in 0..(seconds * 1_000L / MeetingAudio.PACKET_MILLIS).toInt()) {
                onSound(MeetingSound(packet, 9_000, level(i)))
                // The disk has to keep up.
                if (i % 78 == 77) delay(1)
            }
            allHeard = true
            return ends ?: MicrophoneEnd.STOPPED.also { stop.await() }
        }
    }

    private val server = object : MeetingServer {
        override suspend fun user() = Nadi2Result.Success("me")
        override suspend fun look(chat: MeetingChat) = Nadi2Result.Success(chat.copy(threadId = "thread", privacy = privacy))
        override suspend fun consent(spaceId: String?): Nadi2Error? = null

        override suspend fun transcribe(spaceId: String?, audio: ByteArray): Nadi2Result<String> {
            if (!live) return Nadi2Result.Success("")
            val piece = heard++
            if (piece > 3 && voice == Voice.SLOW) awaitCancellation()
            if (piece > 3 && voice == Voice.GONE) return Nadi2Result.Failure(Nadi2Error.Network(""))
            return Nadi2Result.Success(SENTENCES.getOrElse(piece) { "" })
        }

        override suspend fun send(chat: MeetingChat, transcript: String, nonce: String) = Nadi2Result.Success(Unit)
    }

    private fun meetings() = Meetings(disk, microphone, server, CoroutineScope(SupervisorJob() + Dispatchers.Main), turn = turn, now = { at })

    private fun begins(month: Int, day: Int, hour: Int, minute: Int, lasts: Int) {
        at = LocalDateTime.of(2026, month, day, hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        seconds = lasts
    }

    /** Records what the lists show, one after the other, then waits for the meeting the picture is about. */
    fun fill(session: SessionManager, all: Boolean) {
        val before = older.getOrPut(all) { runBlocking(Dispatchers.Main) { withTimeout(60_000) { record(session, all).saved.first { it?.size == if (all) 5 else 3 } } }; MemoryOfflineDisk { 0 }.also { disk.copyTo(it) } }
        if (disk.list("").isEmpty()) before.copyTo(disk)
        ends = null
        live = true
        allHeard = false
        begins(12, 27, 9, 31, length)
    }

    private suspend fun record(session: SessionManager, all: Boolean): Meetings {
        val meetings = meetings()
        val signedIn = session.state.value as SessionState.SignedIn
        meetings.signedIn(signedIn.config.baseUrl, signedIn.token)
        suspend fun saved(bot: String, name: String, color: String, ended: MicrophoneEnd = MicrophoneEnd.STOPPED) {
            ends = ended
            val chat = meetings.look(MeetingChat(bot, name, color))
            check(meetings.start(chat) == null)
            meetings.current.value!!.state.first { it.record.ended && it.complete }
            turn.user.first { it == null }
            meetings.seen(meetings.current.value!!)
        }
        begins(12, 11, 14, 0, 56 * 60 + 38)
        saved(FakeBots.NADI, "Nadi", NADI)
        if (all) {
            begins(12, 15, 16, 20, 32 * 60 + 9)
            saved(FakeBots.WRITER, "Writer", "#A27952")
        }
        begins(12, 18, 10, 30, 8 * 60 + 26)
        saved(FakeBots.NADI, "Nadi", NADI, MicrophoneEnd.INTERRUPTED)
        begins(12, 22, 15, 5, 41 * 60 + 12)
        saved(FakeBots.NADI, "Nadi", NADI)
        if (all) {
            begins(12, 23, 11, 15, 17 * 60 + 50)
            saved(FakeBots.TRAVEL, "Travel planner", "#A97EFE")
        }
        return meetings
    }

    fun host(session: SessionManager): MeetingHost {
        val card = object : MeetingCard {
            override val allowed = cards
            override fun show(chat: MeetingChat, millis: Long) = Unit
            override fun hide() = Unit
        }
        return MeetingHost(meetings(), session, MeetingDevice(microphone, disk, card = card), CoroutineScope(SupervisorJob() + Dispatchers.Main))
    }

    private companion object {
        const val NADI = "#FF781C"

        /** The recordings from before, made once: from the chat with Nadi alone, or from every chat. */
        val older = mutableMapOf<Boolean, OfflineDisk>()

        fun OfflineDisk.copyTo(other: OfflineDisk, path: String = "") {
            for (entry in list(path)) {
                val at = if (path.isEmpty()) entry.name else "$path/${entry.name}"
                if (entry.folder) copyTo(other, at) else other.write(at, read(at)!!)
            }
        }

        /** Rises and falls as speech does: words, with short pauses between them. */
        fun level(place: Int): Float {
            val word = abs(sin(place * 0.21f + 0.6f)) * abs(sin(place * 0.067f + 1.1f))
            val sound = 0.45f + 0.55f * abs(sin(place * 1.9f) * sin(place * 0.83f + 0.4f))
            return (word * sound).coerceIn(0.03f, 0.9f)
        }
    }
}

/** The in-person meeting recorder on a Mac and an iPhone: every picture dark, the recording in light and the main ones in Malay too. */
internal fun meetingShots(server: FakeNadi2Server, phone: Boolean, dark: Boolean, home: @Composable (HomeStart, Destination, OfflineDisk) -> Unit, shot: (MeetingShot) -> Unit) {
    val device = if (phone) "phone" else "mac"
    var shown: ShownRecorder? = null

    fun picture(
        name: String, thread: CardScreen = BEFORE, light: Boolean = false, malay: Boolean = false, privacy: ChatPrivacy? = if (phone) ChatPrivacy.PRIVATE else ChatPrivacy.SHARED, voice: Voice = Voice.WELL,
        length: Int = 23 * 60 + 47, cards: Boolean = true, all: Boolean = false, destination: Destination = Destination.CHATS, interact: ImageComposeScene.(say: (String, String) -> String) -> Unit,
    ) {
        fun one(ms: Boolean) {
            var made: MeetingHost? = null
            shot(
                MeetingShot(
                    "meeting-$device-$name${if (ms) "-malay" else ""}", ms,
                    setup = {
                        server.thread = thread.json()
                        val session = server.session(signedIn = true)
                        val one = ShownRecorder(privacy, voice, length, cards).also { it.fill(session, all) }
                        shown = one
                        made = runBlocking(Dispatchers.Main) { one.host(session) }
                    },
                    interact = { scene ->
                        scene.settle(millis = 1_500)
                        scene.interact { en, malayWords -> if (ms) malayWords else en }
                        scene.settle(millis = 900)
                    },
                ) {
                    CompositionLocalProvider(LocalMeetings provides made) {
                        home(HomeStart(chatWithBot = FakeBots.NADI.takeIf { destination == Destination.CHATS }), destination, remember { MemoryOfflineDisk { System.currentTimeMillis() } })
                        MeetingQuestions(made!!)
                    }
                },
            )
        }
        if (dark || light) one(ms = false)
        if (dark && malay) one(ms = true)
    }

    fun ImageComposeScene.open(say: (String, String) -> String) {
        press(say("Attach", "Lampirkan"))
        settle(millis = 500)
        press(say("Record in-person meeting", "Rakam mesyuarat bersemuka"))
        settle(millis = 900)
    }

    fun ImageComposeScene.record(say: (String, String) -> String) {
        open(say)
        press(say("Start recording", "Mula merakam"))
        val deadline = System.currentTimeMillis() + 20_000
        while (!shown!!.allHeard) {
            check(System.currentTimeMillis() < deadline) { "the meeting was not recorded in time" }
            settle(millis = 100)
        }
        settle(millis = 900)
    }

    fun ImageComposeScene.save(say: (String, String) -> String) {
        record(say)
        press(say("Stop and save", "Henti dan simpan"))
        settle(millis = 1_500)
    }

    picture("1-open") { press("Attach") }
    picture("2-ready", malay = true) { open(it) }
    picture("2b-ready-privacy-unknown", privacy = null) { open(it) }
    if (phone) picture("2c-ready-live-activities-off", cards = false) { open(it) }
    picture("3-recording", light = true, malay = true) { record(it) }
    picture("3b-other-page", length = 12 * 60 + 4) {
        record(it)
        if (phone) pressNamed("Back") else press("Travel planner")
        settle(millis = 1_500)
    }
    picture("4-finished", malay = true) { save(it) }
    picture("4b-delete-question") {
        save(it)
        press("Delete recording")
    }
    picture(if (phone) "5-sending" else "4c-sending", voice = Voice.SLOW) {
        record(it)
        press("Stop and send")
    }
    picture(if (phone) "6-paused" else "4d-paused", voice = Voice.GONE) { save(it) }
    picture(if (phone) "7-recordings" else "5-recordings", malay = true) {
        save(it)
        press(it("Recordings", "Rakaman"))
    }
    picture("8-in-chat", thread = IN_CHAT) { }
    picture("9-settings", destination = Destination.SETTINGS, all = true, malay = true) {
        if (phone) press(it("General", "Umum"))
        settle(millis = 900)
        reveal(it("Saved on this device", "Disimpan pada peranti ini"))
    }
    picture("9b-settings-list", destination = Destination.SETTINGS, all = true) {
        if (phone) press("General")
        settle(millis = 900)
        reveal("Saved on this device")
        press("Saved on this device")
    }
}
