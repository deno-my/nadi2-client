package com.nadi2.client.data.calls

import com.nadi2.client.api.LiveSocket
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import kotlin.concurrent.Volatile
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Opens a connection for a [LiveLine], [returning] to a call that goes on or for a new one. Asked again for every try. */
fun interface LineDoor {
    suspend fun open(returning: Boolean): Nadi2Result<LiveSocket>
}

enum class LinePhase { LISTENING, THINKING, SPEAKING }

/** What comes over a [LiveLine]. */
sealed interface LineEvent {
    /** The other side hears and speaks from now on. */
    data object Ready : LineEvent

    /** Speech to play: PCM16, little-endian, one channel at [LiveLine.SAMPLE_RATE]. [pause] is silence of the speaker's own before it. */
    class Sound(val pcm: ByteArray, val pause: Duration) : LineEvent

    /** The person began to speak: what is still to be played goes. */
    data object Interrupted : LineEvent

    /** Words as they are said. The next ones of the same speaker replace them, until they are [finished]. */
    class Words(val byPerson: Boolean, val text: String, val finished: Boolean) : LineEvent {
        override fun toString() = "Words"
    }

    data class Phase(val phase: LinePhase) : LineEvent

    /** The connection dropped, and the line tries to take the call back. */
    data object Away : LineEvent

    data object Back : LineEvent

    /** A message only some lines have, such as those about a screen. */
    class Other(val type: String, val message: JsonObject) : LineEvent {
        override fun toString() = "Other($type)"
    }
}

/** How a [LiveLine] ended. */
sealed interface LineEnd {
    data object HungUp : LineEnd

    /** The other side ended it: with [error] for a problem, or with the bot's [farewell]. */
    data class Closed(val error: String?, val farewell: String?) : LineEnd

    /** It never came to be ready, or may not come back. */
    data class Refused(val error: Nadi2Error) : LineEnd

    /** The connection dropped and did not come back in time. */
    data object Lost : LineEnd
}

/**
 * A spoken conversation over one live connection. When the connection drops, the line opens another and
 * goes on where it was: both sides number what they send, and send again what the other did not get.
 * It knows nothing of who is spoken with, so whatever speaks with the server this way can use it.
 *
 * Everything that happens to it goes through [inbox] and is handled in [run] alone, one after the
 * other, so its functions can be called from any thread. The code that takes a call back is in memory
 * only, and in no text this class makes.
 */
class LiveLine(private val door: LineDoor, private val time: TimeSource.WithComparableMarks = TimeSource.Monotonic) {
    private sealed interface Inside {
        class Opened(val number: Int, val answer: Nadi2Result<LiveSocket>) : Inside

        /** [text] is null when the connection is gone. */
        class Heard(val number: Int, val text: String?) : Inside

        class Say(val pcm: ByteArray) : Inside

        class Tell(val message: JsonObject) : Inside

        data object Playable : Inside

        data object HangUp : Inside

        data object Beat : Inside
    }

    /** One connection, and what waits to be sent over it. */
    private inner class Connection(val number: Int, private val socket: LiveSocket, scope: CoroutineScope) {
        private val waiting = Channel<String>(Channel.UNLIMITED)
        private var queued = 0L

        /** Written by [writer] alone. */
        @Volatile
        private var handed = 0L

        /** How many characters the network did not take yet. */
        val backlog: Long get() = queued - handed

        private val reader = scope.launch {
            do {
                val text = socket.receive()
                inbox.trySend(Inside.Heard(number, text))
            } while (text != null)
        }

        private val writer = scope.launch {
            for (text in waiting) {
                if (!socket.send(text)) break
                handed += text.length
            }
        }

        fun send(message: JsonObject) {
            val text = message.toString()
            queued += text.length
            waiting.trySend(text)
        }

        /** Closes it with [code], once what waits is sent or that takes too long. */
        suspend fun close(code: Int) = withContext(NonCancellable) {
            waiting.close()
            withTimeoutOrNull(LAST_WORDS) { writer.join() }
            writer.cancelAndJoin()
            socket.close(code)
            reader.cancelAndJoin()
        }
    }

    private class Kept(val number: Long, val message: JsonObject, val bytes: Int)

    /** Something the person said that was not sent yet. [away] is set for what was said while the connection was. */
    private class Unsent(val pcm: ByteArray, val away: Boolean)

    private val inbox = Channel<Inside>(Channel.UNLIMITED)
    private val told = Channel<LineEvent>(Channel.UNLIMITED)

    /** What happens on the line, in order. It ends with the line. */
    val events: ReceiveChannel<LineEvent> get() = told

    /**
     * Sends what the microphone heard: PCM16, little-endian, one channel at [SAMPLE_RATE]. Kept while the
     * connection is away. Behind a network that is too slow for speech the oldest is left out, so that the
     * bot never hears the person more than some seconds late.
     */
    fun say(pcm: ByteArray) {
        inbox.trySend(Inside.Say(pcm))
    }

    /** Sound can be played from now on, also when the person's microphone is off. */
    fun playable() {
        inbox.trySend(Inside.Playable)
    }

    /** The person heard nothing for [silence] in the middle of speech; for [late] of it there was nothing to play. */
    fun gap(silence: Duration, late: Duration) =
        tell(message("gap", "ms" to JsonPrimitive(silence.inWholeMilliseconds), "lateMs" to JsonPrimitive(late.inWholeMilliseconds)))

    /** Sends [message]. It is left out while the connection is away. */
    fun tell(message: JsonObject) {
        inbox.trySend(Inside.Tell(message))
    }

    fun hangUp() {
        inbox.trySend(Inside.HangUp)
    }

    // The tries to connect. Only the newest one, [tries], counts.
    private var tries = 0
    private var dialing: Job? = null
    private var connection: Connection? = null
    private var tryStarted = time.markNow()
    private var tryAgainAt: ComparableTimeMark? = null
    private var pause = FIRST_PAUSE

    // The call itself.
    private var ready = false
    private var canPlay = false
    private var awaySince: ComparableTimeMark? = null

    /** The code that takes the call back; null when the other side cannot hold it. */
    private var returnCode: String? = null
    private var hold = Duration.ZERO

    // What went over it.
    private var received = 0L
    private var lastSaid = 0L
    private val unconfirmed = ArrayDeque<Kept>()
    private val unsent = ArrayDeque<Unsent>()
    private var heardAt = time.markNow()
    private var aliveAt = time.markNow()
    private var beatAt = time.markNow()

    /** Opens the line and keeps it until it ends. Cancelling this hangs up. It runs once. */
    suspend fun run(): LineEnd = coroutineScope {
        val work = CoroutineScope(coroutineContext + Job(coroutineContext.job))
        try {
            work.launch {
                while (true) {
                    delay(BEAT)
                    inbox.trySend(Inside.Beat)
                }
            }
            beatAt = time.markNow()
            work.dial()
            var end: LineEnd? = null
            while (end == null) end = work.handle(inbox.receive())
            end
        } finally {
            told.close()
            withContext(NonCancellable) {
                connection?.close(CALL_OVER)
                work.coroutineContext.job.cancelAndJoin()
                while (true) ((inbox.tryReceive().getOrNull() ?: break) as? Inside.Opened)?.let { it.answer.getOrNull()?.close(CALL_OVER) }
            }
        }
    }

    /** Null while the line goes on. */
    private fun CoroutineScope.handle(what: Inside): LineEnd? {
        when (what) {
            is Inside.Opened -> return opened(what)
            is Inside.Heard -> if (what.number == connection?.number) return if (what.text == null) dropped() else heard(what.text)
            is Inside.Say -> sayNow(what.pcm)
            is Inside.Tell -> if (ready && awaySince == null) connection?.send(what.message)
            Inside.Playable -> {
                canPlay = true
                if (ready && awaySince == null) connection?.send(message("playback_ready"))
            }
            Inside.HangUp -> {
                connection?.send(message("end"))
                return LineEnd.HungUp
            }
            Inside.Beat -> return beat()
        }
        return null
    }

    private fun CoroutineScope.dial() {
        val mine = ++tries
        val returning = ready
        tryStarted = time.markNow()
        tryAgainAt = null
        dialing = launch { inbox.trySend(Inside.Opened(mine, door.open(returning))) }
    }

    private fun CoroutineScope.opened(what: Inside.Opened): LineEnd? {
        val socket = when (val answer = what.answer) {
            is Nadi2Result.Failure -> {
                if (what.number != tries) return null
                if (!ready || answer.error.isFinal) return LineEnd.Refused(answer.error)
                tryLater()
                return null
            }
            is Nadi2Result.Success -> answer.value
        }
        if (what.number != tries) {
            launch { socket.close(CONNECTION_LOST) }
            return null
        }
        val new = Connection(what.number, socket, this)
        connection = new
        val code = returnCode ?: return null
        new.send(message("return", "token" to JsonPrimitive(code), "received" to JsonPrimitive(received)))
        unconfirmed.forEach { new.send(it.message) }
        // All of it, however much: the server takes any amount up to this `alive`, and after it leaves out what comes much faster than speech.
        sendUnsent(most = Int.MAX_VALUE)
        new.sendAlive()
        return null
    }

    private fun CoroutineScope.dropped(): LineEnd? {
        if (!ready) return LineEnd.Refused(Nadi2Error.Network(NOT_STARTED))
        if (returnCode == null) return LineEnd.Lost
        if (awaySince == null) {
            goAway()
        } else {
            leaveConnection()
            tryLater()
        }
        return null
    }

    private fun CoroutineScope.goAway() {
        awaySince = time.markNow()
        pause = FIRST_PAUSE
        told.trySend(LineEvent.Away)
        leaveConnection()
        dial()
    }

    /** The call goes on over another connection, so this one must not end it. */
    private fun CoroutineScope.leaveConnection() {
        dialing?.cancel()
        connection?.let { launch { it.close(CONNECTION_LOST) } }
        connection = null
    }

    private fun tryLater() {
        tryAgainAt = time.markNow() + pause
        pause = minOf(pause * 2, LONGEST_PAUSE)
    }

    private fun CoroutineScope.beat(): LineEnd? {
        // Nothing ran for a while, so nothing could be heard either: the device slept or was busy.
        if (beatAt.elapsedNow() > STOOD_STILL) heardAt = time.markNow()
        beatAt = time.markNow()
        if (!ready) return if (tryStarted.elapsedNow() >= START_WAIT) LineEnd.Refused(Nadi2Error.Network(NOT_STARTED)) else null
        if (returnCode == null) return null
        val away = awaySince
        if (away == null) {
            if (heardAt.elapsedNow() >= SILENT) goAway()
        } else {
            if (away.elapsedNow() >= hold) return LineEnd.Lost
            val next = tryAgainAt
            if (next?.hasPassedNow() == true) {
                dial()
            } else if (next == null && tryStarted.elapsedNow() >= TRY_WAIT) {
                leaveConnection()
                dial()
            }
        }
        if (aliveAt.elapsedNow() >= ALIVE_EVERY) connection?.sendAlive()
        return null
    }

    private fun Connection.sendAlive() {
        aliveAt = time.markNow()
        send(message("alive", "received" to JsonPrimitive(received)))
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun sayNow(pcm: ByteArray) {
        if (!ready) return
        if (returnCode == null) {
            // Nothing says what arrived. Behind a slow network, new words are better than old ones.
            connection?.takeIf { it.backlog < MOST_WAITING }?.send(message("audio", "payload" to JsonPrimitive(Base64.encode(pcm))))
            return
        }
        unsent += Unsent(pcm, away = awaySince != null)
        sendUnsent()
        leaveOutOldest()
    }

    /**
     * The network library takes any amount and does not say what is still with it. So no more goes to it
     * than the server can confirm soon, and the rest waits here, where the oldest can still be left out.
     * A number is given only to what is sent, so the server sees no hole.
     */
    @OptIn(ExperimentalEncodingApi::class)
    private fun sendUnsent(most: Int = MOST_UNCONFIRMED) {
        val to = connection ?: return
        var under = unconfirmed.sumOf { it.bytes }
        while (under < most) {
            val next = unsent.removeFirstOrNull() ?: return
            val kept = Kept(++lastSaid, message("audio", "payload" to JsonPrimitive(Base64.encode(next.pcm)), "seq" to JsonPrimitive(lastSaid)), next.pcm.size)
            unconfirmed += kept
            under += kept.bytes
            to.send(kept.message)
        }
    }

    /** What was said while the connection was away is still due once it is back, however long that takes to send. */
    private fun leaveOutOldest() {
        while (unsent.sumOf { if (it.away) 0 else it.pcm.size } > MOST_LATE) unsent.removeAt(unsent.indexOfFirst { !it.away })
        while (unsent.sumOf { it.pcm.size } > MOST_UNSENT) unsent.removeFirst()
    }

    private fun confirmed(message: JsonObject) {
        val last = message.number("received") ?: return
        while (unconfirmed.firstOrNull()?.let { it.number <= last } == true) unconfirmed.removeFirst()
        sendUnsent()
    }

    private fun heard(text: String): LineEnd? {
        heardAt = time.markNow()
        val message = runCatching { Nadi2Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
        when (val type = message.text("type") ?: return null) {
            "ready" -> {
                if (ready) return null
                ready = true
                (message["resume"] as? JsonObject)?.let { resume ->
                    returnCode = resume.text("token")
                    hold = (resume.number("holdMs") ?: 0).milliseconds
                }
                told.trySend(LineEvent.Ready)
                if (canPlay) connection?.send(message("playback_ready"))
            }
            "alive" -> confirmed(message)
            "returned" -> {
                confirmed(message)
                if (awaySince == null) return null
                awaySince = null
                told.trySend(LineEvent.Back)
                if (canPlay) connection?.send(message("playback_ready"))
            }
            "closed" -> return LineEnd.Closed(message.text("error"), message.text("farewell"))
            else -> {
                val number = message.number("seq")
                if (number != null) {
                    // Sent again after a return, and it had arrived.
                    if (number <= received) return null
                    received = number
                }
                eventOf(type, message)?.let { told.trySend(it) }
            }
        }
        return null
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun eventOf(type: String, message: JsonObject): LineEvent? = when (type) {
        "audio" -> message.text("payload")?.let { runCatching { Base64.decode(it) }.getOrNull() }
            ?.let { LineEvent.Sound(it, (message.number("pauseMs") ?: 0).coerceIn(0, LONGEST_SPEAKER_PAUSE).milliseconds) }
        "speech_started" -> LineEvent.Interrupted
        "caption", "transcript" -> message.text("text")?.let { LineEvent.Words(message.text("speaker") == "user", it, finished = type == "transcript") }
        "phase" -> LinePhase.entries.firstOrNull { it.name.lowercase() == message.text("phase") }?.let { LineEvent.Phase(it) }
        else -> LineEvent.Other(type, message)
    }

    companion object {
        /** Samples a second, both ways. */
        const val SAMPLE_RATE = 24_000

        /** The error code of a ticket that the line did not take. */
        const val TICKET_REFUSED = "LINE_TICKET_REFUSED"

        /** The error code when the person already has as many live calls as the server allows, which is two. */
        const val TWO_CALLS = "LINE_TWO_CALLS"

        /** The error code when the server opened no line and nothing says why. */
        const val NO_LINE = "LINE_NOT_GIVEN"
        internal const val NOT_STARTED = "The call could not be started."

        /** Closes a connection of a call that goes on over another one. The usual codes end the call. */
        internal const val CONNECTION_LOST = 4_000
        internal const val CALL_OVER = 1_000

        private val BEAT = 250.milliseconds
        private val ALIVE_EVERY = 500.milliseconds
        private val SILENT = 2.seconds
        private val STOOD_STILL = 1.seconds
        private val START_WAIT = 20.seconds
        private val TRY_WAIT = 4.seconds
        private val FIRST_PAUSE = 250.milliseconds
        private val LONGEST_PAUSE = 2.seconds
        private val LAST_WORDS = 1.seconds
        private const val LONGEST_SPEAKER_PAUSE = 1_000L
        private const val MOST_WAITING = 1_000_000L

        // In bytes, two for each sample.
        private const val SECOND = SAMPLE_RATE * 2
        private const val MOST_UNCONFIRMED = 5 * SECOND
        private const val MOST_LATE = 10 * SECOND

        /** Longer than a server holds a call, for a connection that drops again before all was sent. */
        private const val MOST_UNSENT = 60 * SECOND

        /** Another try would get the same answer: the person signed out, may not call, or has to allow it first. */
        private val Nadi2Error.isFinal: Boolean
            get() = when (this) {
                is Nadi2Error.Network -> false
                is Nadi2Error.Unauthorized -> true
                is Nadi2Error.Http -> code != TICKET_REFUSED && status in 400..499 && status !in PASSING
                is Nadi2Error.Unexpected -> false
            }

        /** Too slow, too early and too often. */
        private val PASSING = setOf(408, 425, 429)

        private fun message(type: String, vararg fields: Pair<String, JsonPrimitive>) = JsonObject(mapOf("type" to JsonPrimitive(type)) + fields)

        private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

        private fun JsonObject.number(name: String): Long? = (this[name] as? JsonPrimitive)?.longOrNull
    }
}
