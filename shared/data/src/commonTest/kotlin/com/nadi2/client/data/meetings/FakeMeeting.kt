package com.nadi2.client.data.meetings

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.offline.MemoryOfflineDisk
import com.nadi2.client.data.voice.MicrophoneTurn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent

/** A microphone that hears what a test tells it to. */
class FakeMicrophone(var allowed: Boolean = true, var opens: Boolean = true) : MeetingMicrophone {
    var listening = false
    var asked = 0
    private var hear: (MeetingSound) -> Unit = {}
    private var taken = CompletableDeferred<Unit>()
    private var number = 0

    override suspend fun allowed() = allowed.also { asked++ }

    override suspend fun listen(stop: Deferred<Unit>, onSound: (MeetingSound) -> Unit): MicrophoneEnd {
        if (!opens) return MicrophoneEnd.FAILED
        taken = CompletableDeferred()
        hear = onSound
        listening = true
        try {
            return select {
                stop.onAwait { MicrophoneEnd.STOPPED }
                taken.onAwait { MicrophoneEnd.INTERRUPTED }
            }
        } finally {
            listening = false
            hear = {}
        }
    }

    /** Somebody speaks for [packets] packets. Each is another one, so that sounds can be told apart. */
    fun speak(packets: Int = Meeting.PIECE_PACKETS, peak: Int = 9_000) = repeat(packets) {
        val n = number++
        hear(MeetingSound(MeetingAudio.adts(byteArrayOf((n shr 8).toByte(), n.toByte(), 1, 2)), peak, if (peak == 0) 0f else 0.5f))
    }

    /** A phone call comes in. */
    fun takeAway() {
        taken.complete(Unit)
    }
}

/** A server that hears `w0`, `w1` and so on, by the first packet of what it gets. */
class FakeMeetingServer : MeetingServer {
    var user: Nadi2Result<String> = Nadi2Result.Success("me")
    var now: Nadi2Result<MeetingChat>? = null
    var consent: Nadi2Error? = null
    var failure: Nadi2Error? = null
    var words: (Int) -> String = { "w$it" }

    /** The first packet of every sound it was sent. */
    val heard = mutableListOf<Int>()
    val sent = mutableListOf<Triple<MeetingChat, String, String>>()

    /** What sending the next parts answers; success once it is empty. */
    val sendAnswers = ArrayDeque<Nadi2Error?>()

    /** Holds every answer about speech until completed. */
    var hold: CompletableDeferred<Unit>? = null

    /** Holds the answer about who reads the chat until completed. */
    var holdLook: CompletableDeferred<Unit>? = null

    override suspend fun user() = user
    override suspend fun look(chat: MeetingChat): Nadi2Result<MeetingChat> {
        holdLook?.await()
        return now ?: Nadi2Result.Success(chat)
    }
    override suspend fun consent(spaceId: String?) = consent

    override suspend fun transcribe(spaceId: String?, audio: ByteArray): Nadi2Result<String> {
        hold?.await()
        failure?.let { return Nadi2Result.Failure(it) }
        val body = audio.decodeToString(throwOnInvalidSequence = false).let { audio.size - audio.bodySize() }
        val first = (audio[body].toInt() and 0xFF shl 8) or (audio[body + 1].toInt() and 0xFF)
        heard += first
        return Nadi2Result.Success(words(first / Meeting.PIECE_PACKETS))
    }

    private fun ByteArray.bodySize(): Int {
        val at = (0..size - 4).last { this[it] == 'm'.code.toByte() && this[it + 1] == 'd'.code.toByte() && this[it + 2] == 'a'.code.toByte() && this[it + 3] == 't'.code.toByte() }
        return size - at - 4
    }

    override suspend fun send(chat: MeetingChat, transcript: String, nonce: String): Nadi2Result<Unit> {
        sent += Triple(chat, transcript, nonce)
        return sendAnswers.removeFirstOrNull()?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(Unit)
    }
}

val NADI = MeetingChat("nadi", "Nadi", "#FF6A3D", spaceId = "home", threadId = "thread-nadi", privacy = ChatPrivacy.PRIVATE)

/** The whole recorder on a device in memory. */
class MeetingBench(val test: TestScope, val disk: MemoryOfflineDisk = MemoryOfflineDisk(), val server: FakeMeetingServer = FakeMeetingServer(), val microphone: FakeMicrophone = FakeMicrophone()) {
    val turn = MicrophoneTurn()
    var awake = 0
    var time = 1_000L
    val meetings = Meetings(disk, microphone, server, CoroutineScope(test.backgroundScope.coroutineContext), { awake++; { awake-- } }, turn, { time++ }, StandardTestDispatcher(test.testScheduler))

    fun signIn(token: String = "t1", at: String = "https://one.test") {
        meetings.signedIn(at, token)
        test.runCurrent()
    }

    /** [says] pieces are heard one after the other. */
    fun speak(says: Int = 1, peak: Int = 9_000) = repeat(says) {
        microphone.speak(peak = peak)
        test.runCurrent()
    }
}
