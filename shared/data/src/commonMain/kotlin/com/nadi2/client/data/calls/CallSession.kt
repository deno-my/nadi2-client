package com.nadi2.client.data.calls

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.RunFailure
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.isPeerReceipt
import com.nadi2.client.data.thread.speech
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.data.voice.VoiceRecording
import kotlin.concurrent.Volatile
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class CallPhase { CONNECTING, LISTENING, THINKING, SPEAKING, RECONNECTING }

/** A line the call shows, for the screen to word. */
sealed interface CallNote {
    /** The bot waits for a permission, which is given on the screen. The call goes on listening. */
    data object ApproveOnScreen : CallNote

    /** The bot waits for a password or a code, which is entered on the screen. The call does not listen until then. */
    data object EnterCode : CallNote

    data object DidNotCatch : CallNote

    /** The bot can speak, and nothing here can hear. */
    data object CannotHear : CallNote

    /** The voice could do a live call, and this one goes turn by turn. */
    data class TurnByTurn(val why: Why) : CallNote {
        enum class Why {
            /** The person already has as many live calls as the server allows, which is two. */
            TWO_CALLS,

            /** The server gave no line and did not say why, which can also be that limit. */
            NO_LINE,
            TOO_MANY_REQUESTS,

            /** The person's own voice provider has no credit left. */
            OUT_OF_CREDIT,
        }
    }

    data class Problem(val error: Nadi2Error) : CallNote

    /** The bot could not answer. */
    data class NoAnswer(val failure: RunFailure) : CallNote
}

/** Something said in the call. The words of a line that is not [finished] still change. */
data class CallLine(val mine: Boolean, val text: String, val finished: Boolean = true)

sealed interface CallEnd {
    data object HungUp : CallEnd

    /** The bot hung up. */
    data object ByBot : CallEnd

    /** The person said nothing for [minutes] minutes, so that a call nobody thinks of does not keep the microphone open. */
    data class Silence(val minutes: Int) : CallEnd

    /** Something else in the app listens to the microphone. */
    data object MicrophoneTaken : CallEnd

    /** The connection of a live call dropped and did not come back. */
    data object ConnectionLost : CallEnd

    /** The server ended a live call, for a reason the app has words for. */
    data class LineClosed(val why: LineReason) : CallEnd

    /** The microphone and the speaker stopped working, or never did. [why] says what happened to them. */
    data class SoundLost(val why: AudioEnd) : CallEnd

    data class Failed(val error: Nadi2Error) : CallEnd
}

data class CallState(
    val phase: CallPhase = CallPhase.CONNECTING,
    /** The microphone is open right now. */
    val hearing: Boolean = false,
    val muted: Boolean = false,
    val note: CallNote? = null,
    val lines: List<CallLine> = emptyList(),
    /** When the call began, for its clock. Null until the bot can hear the person. */
    val began: ComparableTimeMark? = null,
    /** Set once the call is over. */
    val end: CallEnd? = null,
    /** How long the call was, once it is over. */
    val seconds: Int = 0,
)

/** What a call asks of the server, in the chat and the space it began in. */
interface CallWork {
    /** Sends a new message and answers the reply it started. */
    suspend fun send(text: String): Nadi2Result<String>

    suspend fun answer(runId: String, messageId: String, text: String): Nadi2Result<Unit>

    suspend fun followUp(text: String): Nadi2Result<Unit>

    suspend fun end(seconds: Int): Nadi2Result<Unit>
}

/** Hears the person, one turn at a time. */
interface CallEars {
    /** Records until the person has finished; null when nothing was said. [began] is told when they start to speak. Cancelling it closes the microphone. */
    suspend fun listen(began: () -> Unit): Nadi2Result<VoiceRecording?>

    suspend fun words(recording: VoiceRecording): Nadi2Result<String>
}

/** The microphone and the speaker of a call. They are used together, and only while the call goes on. */
interface CallDevice {
    /** Opens both and keeps them until it is cancelled, or until they do not work. [listener] gets all they hear and tell. It runs once. */
    suspend fun run(listener: AudioListener): AudioEnd

    /** Nothing is heard while the person is [muted]. */
    fun mute(muted: Boolean)

    /** Plays the ringing tone while [on]. */
    fun ring(on: Boolean)
}

/** Plays what comes over the line of a live call. */
interface CallSound {
    fun play(sound: LineEvent.Sound)

    /** Drops what is still to be played. */
    fun flush()
}

/**
 * One call with a bot, from its first moment to its card in the chat.
 *
 * It goes over a live [line] when there is one, where the server does the listening and speaking. Without
 * one, or when it does not open, the call goes turn by turn: hear, send, say the answer. Both keep the
 * same rules: the call has the microphone for itself, never listens while a bot waits for a secret, and
 * leaves the chat to show what cannot be spoken.
 *
 * All that happens is handled in [run], one thing after the other. Run it in a scope of one thread.
 */
class CallSession(
    val callId: String,
    private val chat: StateFlow<ThreadState>,
    private val work: CallWork,
    private val voice: CallVoice,
    /** Null when nothing can turn speech into words. */
    private val ears: CallEars?,
    /** How a reply that failed is told aloud, in the person's language. The server's own text can hold what nobody should hear. */
    private val tell: (RunFailure) -> String,
    private val line: LiveLine? = null,
    private val sound: CallSound? = null,
    /** Null when something else sees to the microphone and the speaker. */
    private val device: CallDevice? = null,
    private val greeting: String = "",
    private val microphone: MicrophoneTurn = MicrophoneTurn.device,
    private val time: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    /** The call ends when the person says nothing for this long. */
    private val longestSilence: Duration = LONGEST_SILENCE,
) {
    private sealed interface Inside {
        class Chat(val state: ThreadState) : Inside

        /** The person speaks in the turn [number]. */
        class Speaks(val number: Int) : Inside

        class Recorded(val number: Int, val result: Nadi2Result<VoiceRecording?>) : Inside

        class Understood(val result: Nadi2Result<String>) : Inside

        /** [runId] is the reply the words started or went to, where it is known. */
        class Sent(val result: Nadi2Result<String?>) : Inside

        class Said(val queue: SpeechQueue, val text: String, val runId: String?, val error: Nadi2Error?) : Inside

        class Quiet(val number: Int) : Inside

        class Line(val event: LineEvent) : Inside

        class LineOver(val end: LineEnd) : Inside

        class Device(val open: Boolean) : Inside

        class DeviceOver(val end: AudioEnd) : Inside

        /** It rang for long enough. */
        data object Rang : Inside

        /** The bot can be heard. */
        data object Sounds : Inside

        /** All that came over the line was heard, or that took too long. */
        data object HeardOut : Inside

        class Hushed(val number: Int) : Inside

        class StillWorking(val number: Int) : Inside

        class Silent(val number: Int) : Inside

        class Mute(val muted: Boolean) : Inside

        data object HangUp : Inside

        data object GoodbyeOver : Inside
    }

    private val mutableState = MutableStateFlow(CallState())
    val state: StateFlow<CallState> = mutableState.asStateFlow()

    private val inbox = Channel<Inside>(Channel.UNLIMITED)

    fun hangUp() {
        inbox.trySend(Inside.HangUp)
    }

    /** The call goes on while the person is [muted]. */
    fun mute(muted: Boolean) {
        inbox.trySend(Inside.Mute(muted))
    }

    /** What the microphone of a live call heard, on any thread. It goes no further while the call does not listen. */
    fun heard(pcm: ByteArray) {
        if (live && mutableState.value.hearing) line?.say(pcm)
    }

    private val ear = object : AudioListener {
        override fun heard(pcm: ByteArray) = this@CallSession.heard(pcm)

        override fun told(news: AudioNews) {
            when (news) {
                AudioNews.Open -> inbox.trySend(Inside.Device(open = true))
                AudioNews.Held -> inbox.trySend(Inside.Device(open = false))
                AudioNews.Finished -> inbox.trySend(Inside.HeardOut)
                is AudioNews.Playing -> if (news.playing) inbox.trySend(Inside.Sounds)
                AudioNews.Unplayable, is AudioNews.Gap -> Unit
            }
        }
    }

    // The microphone.
    private var loaded = false
    private var codeAsked = false
    private var approvalAsked = false
    private var listening: Job? = null
    private var listens = 0
    private var silentTurns = 0

    /** Counts how long the person has said nothing. */
    private var silence: Job? = null
    private var silences = 0

    /** They said nothing for too long, unless what they say right now turns out to be words. */
    private var silentTooLong = false
    private var personSpeaks = false

    /** The microphone and the speaker can be used now. */
    private var deviceOpen = device == null
    private var deviceMuted = false

    /** What the call says first, while it waits for the microphone and the speaker to open. */
    private var opening: String? = null

    // The turn that goes on.
    private var understanding = false

    /** Words, or why there are none, that came while the bot spoke. */
    private var later: Inside.Understood? = null
    private var sending = false
    private val sends = ArrayList<Job>()

    // A bot that works for long can be spoken to meanwhile.
    private var working: Job? = null
    private var workings = 0
    private var worksForLong = false

    /** The replies the call asked for, and those of them that nothing came of yet. */
    private val own = HashSet<String>()
    private val awaited = HashSet<String>()

    /** Those of [awaited] that got an answer, and that the chat still shows as waiting for it. */
    private val answered = HashSet<String>()
    private var followed = false
    private var before = emptySet<String>()

    // The bot's voice.
    private var queue: SpeechQueue? = null
    private var toSay = 0
    private val replies = ReplySpeech()
    private val done = HashSet<String>()
    private val spoken = SpokenMemory(time)
    private var quiet: Job? = null
    private var quiets = 0

    /** Nothing is said or sent until the person unmutes, as they did not allow it. */
    private var refused = false
    private var failures = 0

    // The end.
    private var goodbye: Job? = null
    private var botEnded = false

    // The live line.
    @Volatile
    private var live = line != null
    private var lineJob: Job? = null
    private var ready = false
    private var linePhase = CallPhase.LISTENING
    private var away = false

    /** The ringing tone was heard for long enough. */
    private var rang = device == null

    /** Sound of the line may still be playing. */
    private var unheard = false

    /** How the call ends once the last words of the bot were heard. */
    private var leaving: CallEnd? = null
    private var noises = 0

    /** What the bot said over a line that is gone, and that the chat does not show yet. */
    private val overLine = ArrayList<String>()
    private val beganAt: ComparableTimeMark? get() = mutableState.value.began

    /** Goes through the whole call, once. It ends with [CallState.end], after the server knows that. Cancelling it ends the call without a word to the server. */
    suspend fun run() = coroutineScope {
        if (!microphone.take(MicrophoneUser.CALL)) {
            mutableState.update { it.copy(end = CallEnd.MicrophoneTaken) }
            return@coroutineScope
        }
        val scope = CoroutineScope(coroutineContext + Job(coroutineContext.job))
        var end: CallEnd? = null
        var seconds = 0
        var sounds: Job? = null
        try {
            sounds = device?.let { scope.launch { inbox.send(Inside.DeviceOver(it.run(ear))) } }
            scope.launch { chat.collect { inbox.send(Inside.Chat(it)) } }
            if (live) scope.startLine() else scope.startTurns(greeting)
            while (end == null) {
                end = scope.handle(inbox.receive()) ?: scope.settle()
            }
        } finally {
            seconds = beganAt?.elapsedNow()?.inWholeSeconds?.toInt() ?: 0
            queue?.stop()
            sound?.flush()
            withContext(NonCancellable) {
                listening?.cancelAndJoin()
                sounds?.cancelAndJoin()
            }
            microphone.giveBack(MicrophoneUser.CALL)
            mutableState.update { it.copy(hearing = false, end = end ?: CallEnd.HungUp, seconds = seconds) }
            if (end == null) scope.coroutineContext.job.cancel()
        }
        line?.hangUp()
        withTimeoutOrNull(LAST_WORDS) { lineJob?.join() }
        // The card closes over the last words, so those go first.
        withTimeoutOrNull(LAST_SEND) { sends.joinAll() }
        if (beganAt != null && !botEnded && (end as? CallEnd.Failed)?.error !is Nadi2Error.Unauthorized) work.end(seconds)
        scope.coroutineContext.job.cancelAndJoin()
    }

    private fun CoroutineScope.startLine() {
        val line = checkNotNull(line)
        device?.ring(true)
        lineJob = launch {
            val events = launch { for (event in line.events) inbox.send(Inside.Line(event)) }
            val end = line.run()
            // The last words come before the end.
            events.join()
            inbox.send(Inside.LineOver(end))
        }
    }

    /** The bot picks up, once the line and the sound are both there and it rang for a moment. */
    private fun answerLine() {
        if (!live || !ready || !deviceOpen || !rang || beganAt != null) return
        device?.ring(false)
        line?.playable()
        mutableState.update { it.copy(began = time.markNow()) }
    }

    private fun CoroutineScope.startTurns(first: String) {
        if (!deviceOpen && beganAt == null) {
            // Nobody is told to speak before they can be heard.
            opening = first
            return
        }
        mutableState.update { it.copy(phase = CallPhase.LISTENING, began = it.began ?: time.markNow(), note = if (ears == null) CallNote.CannotHear else it.note) }
        if (first.isNotBlank()) say(first, runId = null)
    }

    private fun CoroutineScope.handle(what: Inside): CallEnd? {
        when (what) {
            is Inside.Chat -> return look(what.state)
            is Inside.Speaks -> if (what.number == listens) personSpeaks = true
            is Inside.Recorded -> if (what.number == listens) {
                listening = null
                personSpeaks = false
                return recorded(what.result)
            }
            is Inside.Understood -> {
                understanding = false
                if (speaking) later = what else return understood(what.result)
            }
            is Inside.Sent -> return sent(what.result)
            is Inside.Said -> if (what.queue === queue) return said(what)
            is Inside.Quiet -> if (what.number == quiets) {
                quiet = null
                later?.let {
                    later = null
                    return understood(it.result)
                }
            }
            is Inside.Device -> {
                deviceOpen = what.open
                if (what.open) opening?.let {
                    opening = null
                    startTurns(it)
                }
                if (what.open && live && !rang) launch {
                    delay(SHORTEST_RING)
                    inbox.send(Inside.Rang)
                }
                answerLine()
            }
            Inside.Rang -> {
                rang = true
                answerLine()
            }
            // After a gap, the end of what came before it can be told late.
            Inside.Sounds -> unheard = live
            Inside.HeardOut -> {
                unheard = false
                return leaving
            }
            is Inside.Hushed -> if (what.number == noises) personSpeaks = false
            is Inside.DeviceOver -> return CallEnd.SoundLost(what.end)
            is Inside.StillWorking -> if (what.number == workings) worksForLong = true
            is Inside.Silent -> if (what.number == silences) silentTooLong = true
            is Inside.Mute -> {
                mutableState.update { it.copy(muted = what.muted) }
                if (!what.muted) {
                    refused = false
                    return look(chat.value)
                }
            }
            is Inside.Line -> if (live) lineSaid(what.event)
            is Inside.LineOver -> if (live) return lineOver(what.end)
            Inside.HangUp, Inside.GoodbyeOver -> return CallEnd.HungUp
        }
        return null
    }

    /** The bot speaks, or did so just now and can still be heard in the room. */
    private val speaking: Boolean get() = toSay > 0 || quiet != null

    /** After each thing that happened: what the call does now, and whether it listens. Answers the end when nobody has spoken for too long. */
    private fun CoroutineScope.settle(): CallEnd? {
        val phase = when {
            live && beganAt == null -> CallPhase.CONNECTING
            live && away -> CallPhase.RECONNECTING
            live -> linePhase
            opening != null -> CallPhase.CONNECTING
            speaking -> CallPhase.SPEAKING
            understanding || sending || awaited.isNotEmpty() -> CallPhase.THINKING
            else -> CallPhase.LISTENING
        }
        val now = mutableState.value
        if (now.muted != deviceMuted) {
            deviceMuted = now.muted
            device?.mute(now.muted)
        }
        val works = !live && phase == CallPhase.THINKING && !understanding && !sending && goodbye == null
        if (works) startWorking() else stopWorking()
        val may = loaded && deviceOpen && !codeAsked && !now.muted && !botEnded && leaving == null
        // A live call also listens while the bot speaks, and while its connection is away: the line keeps what is said.
        val open = may && if (live) beganAt != null else ears != null && (phase == CallPhase.LISTENING || works && worksForLong)
        // What waits on the screen is told for as long as it waits.
        val note = when {
            codeAsked -> CallNote.EnterCode
            approvalAsked -> CallNote.ApproveOnScreen
            else -> now.note.takeIf { it != CallNote.EnterCode && it != CallNote.ApproveOnScreen }
        }
        if (!live) if (open) listen() else closeMicrophone()
        mutableState.update { it.copy(phase = phase, hearing = open, note = note) }
        // While the bot is at work or speaks, nobody waits for a word of the person's. The count starts anew after it.
        val botBusy = if (live) phase == CallPhase.THINKING || phase == CallPhase.SPEAKING else speaking || sending || awaited.isNotEmpty()
        if (botBusy || beganAt == null) stopSilence() else startSilence()
        return if (silentTooLong && !personSpeaks && !understanding && later == null) CallEnd.Silence(longestSilence.inWholeMinutes.toInt()) else null
    }

    private fun CoroutineScope.startSilence() {
        if (silence != null) return
        val number = ++silences
        silence = launch {
            delay(longestSilence)
            inbox.send(Inside.Silent(number))
        }
    }

    private fun stopSilence() {
        silence?.cancel()
        silence = null
        silentTooLong = false
        silences++
    }

    private fun CoroutineScope.listen() {
        val ears = ears ?: return
        if (listening != null) return
        val number = ++listens
        listening = launch { inbox.send(Inside.Recorded(number, ears.listen { inbox.trySend(Inside.Speaks(number)) })) }
    }

    private fun closeMicrophone() {
        listening?.cancel()
        listening = null
        personSpeaks = false
        listens++
    }

    /** After a while the call listens beside the work, so that the person can add something or take it back. */
    private fun CoroutineScope.startWorking() {
        if (working != null) return
        val number = ++workings
        working = launch {
            delay(LONG_WORK)
            inbox.send(Inside.StillWorking(number))
        }
    }

    private fun stopWorking() {
        working?.cancel()
        working = null
        worksForLong = false
        workings++
    }

    private fun note(note: CallNote?) = mutableState.update { it.copy(note = note) }

    private fun CoroutineScope.recorded(result: Nadi2Result<VoiceRecording?>): CallEnd? {
        when (result) {
            is Nadi2Result.Failure -> return failed(result.error)
            is Nadi2Result.Success -> {
                // Nobody has to say anything to a bot at work.
                val recording = result.value ?: return if (mutableState.value.phase == CallPhase.THINKING) null else nothingHeard()
                understanding = true
                launch { inbox.send(Inside.Understood(checkNotNull(ears).words(recording))) }
            }
        }
        return null
    }

    private fun nothingHeard(): CallEnd? {
        if (++silentTurns >= SILENT_TURNS) note(CallNote.DidNotCatch)
        return null
    }

    private fun CoroutineScope.understood(result: Nadi2Result<String>): CallEnd? {
        val text = when (result) {
            is Nadi2Result.Failure -> return failed(result.error)
            is Nadi2Result.Success -> result.value.trim()
        }
        if (codeAsked) return null
        if (text.isEmpty()) return nothingHeard()
        if (spoken.isEcho(text)) return null
        silentTurns = 0
        // They are there, whatever becomes of what they said.
        stopSilence()
        val turn = chat.value.callTurn(own)
        // The call shows what waits on the screen.
        if (turn == CallTurn.ApproveOnScreen || turn == CallTurn.EnterCode) return null
        mutableState.update { it.copy(note = null, lines = it.lines + CallLine(mine = true, text)) }
        sending = true
        when (turn) {
            is CallTurn.Answer -> {
                await(turn.runId)
                answered += turn.runId
            }
            // The words go to a reply at work, or start one of their own that only the chat tells of.
            CallTurn.Addition -> {
                followed = true
                chat.value.runs.filter { !it.waiting }.forEach { await(it.runId) }
            }
            else -> Unit
        }
        sends += launch {
            val sent: Nadi2Result<String?> = when (turn) {
                is CallTurn.Answer -> work.answer(turn.runId, turn.messageId, text).let { if (it is Nadi2Result.Failure) it else Nadi2Result.Success(null) }
                CallTurn.Addition -> work.followUp(text).let { if (it is Nadi2Result.Failure) it else Nadi2Result.Success(null) }
                else -> work.send(text)
            }
            inbox.send(Inside.Sent(sent))
        }
        if (isGoodbye(text)) {
            goodbye?.cancel()
            goodbye = launch {
                delay(GOODBYE_WAIT)
                inbox.send(Inside.GoodbyeOver)
            }
        }
        return null
    }

    private fun await(runId: String) {
        own += runId
        awaited += runId
    }

    private fun CoroutineScope.sent(result: Nadi2Result<String?>): CallEnd? {
        sending = false
        sends.removeAll { it.isCompleted }
        when (result) {
            is Nadi2Result.Failure -> {
                goodbye?.cancel()
                goodbye = null
                awaited.clear()
                return failed(result.error)
            }
            is Nadi2Result.Success -> result.value?.let { await(it) }
        }
        return look(chat.value)
    }

    /** A turn did not work. The call goes on, unless it cannot. */
    private fun failed(error: Nadi2Error): CallEnd? {
        note(CallNote.Problem(error))
        if (error is Nadi2Error.Unauthorized || (error as? Nadi2Error.Http)?.code == CallApi.CHAT_MOVED) return CallEnd.Failed(error)
        if (error.isRefusedSharing) {
            refused = true
            mutableState.update { it.copy(muted = true) }
            return null
        }
        return if (++failures >= MOST_FAILURES) CallEnd.Failed(error) else null
    }

    private fun CoroutineScope.look(state: ThreadState): CallEnd? {
        state.error?.let { error ->
            if (error is Nadi2Error.Unauthorized || error is Nadi2Error.Http && error.status in setOf(403, 404)) return CallEnd.Failed(error)
        }
        if (!loaded) {
            // What the device keeps of the chat can be old, and says nothing of who waits for what now.
            if (state.loading || state.unreachable || state.error != null) return null
            loaded = true
            // What was there before the call is not said in it.
            state.messages.mapTo(done) { it.id }
            state.failures.mapTo(done) { it.runId }
            before = state.runTriggers.keys
        }
        codeAsked = state.asksForCode
        state.messages.filter { it.callId == callId }.mapNotNullTo(own) { it.runId }
        if (followed) state.runTriggers.filterValues { it == FOLLOW_UP }.keys.filterTo(own) { it !in before }
        approvalAsked = state.callTurn(own) == CallTurn.ApproveOnScreen
        if (live) return null
        val end = state.messages.lastOrNull { it.id !in done && it.role == MessageRole.BOT && it.parts.any { part -> part is MessagePart.VoiceCall && part.callId == callId } }
        if (!refused && !botEnded) sayReplies(state)
        if (end != null && !botEnded) {
            botEnded = true
            done += end.id
            goodbye?.cancel()
            end.parts.firstNotNullOf { it as? MessagePart.VoiceCall }.farewell.takeIf { it.isNotBlank() }?.let { say(it, runId = null) }
        }
        val working = state.runs.filter { !it.waiting }.map { it.runId }.toSet()
        val waiting = state.runs.map { it.runId }.toSet() - working
        answered.retainAll(waiting)
        // The send can answer before the chat tells of the reply it started.
        val known = waiting + state.runTriggers.keys + state.messages.filter { it.role == MessageRole.BOT }.mapNotNull { it.runId }
        // Nothing more comes of a reply that ended or that waits for the person.
        if (awaited.removeAll { it in known && it !in working && it !in answered } && toSay == 0) startQuiet()
        return over()
    }

    private fun CoroutineScope.sayReplies(state: ThreadState) {
        for (message in state.messages) {
            if (message.id in done || message.role != MessageRole.BOT || message.isPeerReceipt || message.parts.any { it is MessagePart.VoiceCall }) continue
            if (overLine.remove(message.speech.trim())) {
                done += message.id
                continue
            }
            // Nothing says yet which reply the last words started, so whose this is has to wait.
            if (message.runId !in own && (sending || own.isNotEmpty())) continue
            done += message.id
            val runId = message.runId
            val text = message.speech
            // A card in the middle of a reply leaves its text as it is.
            val goesOn = state.runs.any { it.runId == runId && it.text.isNotBlank() }
            val rest = if (runId == null || goesOn) text else replies.finish(runId, text)
            if (text.isNotBlank()) mutableState.update { it.copy(lines = it.lines + CallLine(mine = false, text)) }
            if (rest.isNotBlank()) say(rest, runId = null)
            if (!goesOn && runId != null && awaited.remove(runId) && rest.isBlank() && toSay == 0) {
                failures = 0
                startQuiet()
            }
        }
        for (failure in state.failures) {
            if (failure.runId !in own || !done.add(failure.runId)) continue
            awaited -= failure.runId
            note(CallNote.NoAnswer(failure))
            say(tell(failure), runId = null)
        }
        // One reply at a time, or their sentences would mix.
        val writing = state.runs.firstOrNull { it.runId in own && !it.waiting && it.text.isNotBlank() } ?: return
        replies.take(writing).takeIf { it.isNotBlank() }?.let { say(it, writing.runId) }
    }

    /** Says [text]. [runId] is set for a part of a reply that is still being written. */
    private fun CoroutineScope.say(text: String, runId: String?) {
        closeMicrophone()
        stopQuiet()
        toSay++
        val queue = queue ?: SpeechQueue(this, voice).also { queue = it }
        val answer = queue.say(text)
        launch { inbox.send(Inside.Said(queue, text, runId, answer.await())) }
    }

    private fun CoroutineScope.said(what: Inside.Said): CallEnd? {
        if (what.error == null) {
            failures = 0
            toSay--
            spoken.remember(what.text)
            if (toSay > 0) return null
        } else {
            // The queue stopped with it, and so all that waited in it.
            queue = null
            toSay = 0
            what.runId?.let(replies::forget)
            if (botEnded) return CallEnd.ByBot
            if (goodbye != null && what.error.isRefusedSharing) return CallEnd.HungUp
            failed(what.error)?.let { return it }
        }
        over()?.let { return it }
        if (awaited.isEmpty()) startQuiet()
        return null
    }

    /** The end once all is said, when the person or the bot said goodbye. */
    private fun over(): CallEnd? = when {
        toSay > 0 -> null
        botEnded -> CallEnd.ByBot
        goodbye != null && !sending && awaited.isEmpty() -> CallEnd.HungUp
        else -> null
    }

    /** The last words still sound in the room, and the microphone would hear them. */
    private fun CoroutineScope.startQuiet() {
        stopQuiet()
        val number = ++quiets
        quiet = launch {
            delay(ECHO_WAIT)
            inbox.send(Inside.Quiet(number))
        }
    }

    private fun stopQuiet() {
        quiet?.cancel()
        quiet = null
        quiets++
    }

    private fun CoroutineScope.lineSaid(event: LineEvent) {
        when (event) {
            LineEvent.Ready -> {
                ready = true
                answerLine()
            }
            is LineEvent.Sound -> playLine(event)
            LineEvent.Interrupted -> {
                sound?.flush()
                unheard = false
                if (linePhase == CallPhase.SPEAKING) linePhase = CallPhase.LISTENING
                // It may be a noise only, so it holds the end of a silent call up for no longer than a sentence takes.
                personSpeaks = true
                val number = ++noises
                launch {
                    delay(LONGEST_WORDLESS)
                    inbox.send(Inside.Hushed(number))
                }
            }
            is LineEvent.Words -> {
                if (event.byPerson && event.text.isNotBlank()) stopSilence()
                if (event.byPerson && event.finished) personSpeaks = false
                mutableState.update { state ->
                    val at = state.lines.indexOfLast { it.mine == event.byPerson && !it.finished }
                    val line = CallLine(event.byPerson, event.text, event.finished)
                    state.copy(lines = if (at < 0) state.lines + line else state.lines.toMutableList().also { it[at] = line })
                }
            }
            is LineEvent.Phase -> linePhase = when (event.phase) {
                LinePhase.LISTENING -> CallPhase.LISTENING
                LinePhase.THINKING -> CallPhase.THINKING
                LinePhase.SPEAKING -> CallPhase.SPEAKING
            }
            LineEvent.Away -> {
                away = true
                playLine(CallTones.away)
            }
            LineEvent.Back -> {
                away = false
                linePhase = CallPhase.LISTENING
                playLine(CallTones.back)
            }
            is LineEvent.Other -> Unit
        }
    }

    private fun playLine(what: LineEvent.Sound) {
        sound?.play(what)
        unheard = device != null
    }

    private fun CoroutineScope.lineOver(end: LineEnd): CallEnd? {
        val error = when (end) {
            LineEnd.HungUp -> return CallEnd.HungUp
            LineEnd.Lost -> return CallEnd.ConnectionLost
            is LineEnd.Refused -> end.error
            is LineEnd.Closed -> {
                if (ready && end.error == null) {
                    botEnded = end.farewell != null
                    return onceHeard(CallEnd.ByBot)
                }
                Nadi2Error.Unexpected(end.error ?: LiveLine.NOT_STARTED)
            }
        }
        val reason = LineReason.of(error.message)
        if (reason == LineReason.OUT_OF_CREDIT) return goOnInTurns(CallNote.TurnByTurn.Why.OUT_OF_CREDIT)
        if (ready && reason == LineReason.NOT_HELD) return CallEnd.ConnectionLost
        if (ready && reason != null) return CallEnd.LineClosed(reason)
        if (ready || error is Nadi2Error.Unauthorized || error.isRefusedSharing || error is Nadi2Error.Http && error.status in setOf(400, 403, 404)) return CallEnd.Failed(error)
        // The voice cannot do a live call now, and a call does not need one.
        return goOnInTurns(
            when {
                error !is Nadi2Error.Http -> null
                error.code == LiveLine.TWO_CALLS -> CallNote.TurnByTurn.Why.TWO_CALLS
                error.code == LiveLine.NO_LINE -> CallNote.TurnByTurn.Why.NO_LINE
                error.status == 429 -> CallNote.TurnByTurn.Why.TOO_MANY_REQUESTS
                else -> null
            },
        )
    }

    /** Ends the call with [end] after what the bot is still saying. */
    private fun CoroutineScope.onceHeard(end: CallEnd): CallEnd? {
        if (!unheard) return end
        leaving = end
        linePhase = CallPhase.SPEAKING
        away = false
        launch {
            delay(LONGEST_LAST_WORDS)
            inbox.send(Inside.HeardOut)
        }
        return null
    }

    /** The same call without its line. Nothing is said again: the server has put the words of the line in the chat, and the person may have spoken already, so there is no greeting. */
    private fun CoroutineScope.goOnInTurns(why: CallNote.TurnByTurn.Why?): CallEnd? {
        live = false
        personSpeaks = false
        device?.ring(false)
        sound?.flush()
        mutableState.value.lines.filter { !it.mine }.mapTo(overLine) { it.text.trim() }
        if (loaded) {
            chat.value.messages.mapTo(done) { it.id }
            chat.value.failures.mapTo(done) { it.runId }
            chat.value.messages.filter { it.callId == callId && it.role == MessageRole.BOT }.forEach { overLine.remove(it.speech.trim()) }
        }
        startTurns(first = "")
        note(if (ears == null) CallNote.CannotHear else why?.let { CallNote.TurnByTurn(it) })
        return look(chat.value)
    }

    companion object {
        /** How long after its last word the bot can still be heard in the room. */
        val ECHO_WAIT = 600.milliseconds

        /** How long the bot has to answer a goodbye. */
        val GOODBYE_WAIT = 20.seconds

        /** How long the bot works before the person can speak to it meanwhile. */
        val LONG_WORK = 10.seconds

        /** A call in which the person says nothing for this long ends, as Live Assist does. The only place with the number. */
        val LONGEST_SILENCE = 10.minutes

        /** A live call rings for at least this long, as one that is picked up at once startles. */
        val SHORTEST_RING = 2.seconds
        private val LONGEST_WORDLESS = 15.seconds
        private val LONGEST_LAST_WORDS = 15.seconds
        private val LAST_SEND = 60.seconds
        private val LAST_WORDS = 3.seconds
        private const val SILENT_TURNS = 2
        private const val MOST_FAILURES = 3
        private const val FOLLOW_UP = "follow_up"

        private val Nadi2Error.isRefusedSharing: Boolean get() = (this as? Nadi2Error.Http)?.code == AiConsent.CODE
    }
}

/** The call of this app. There is one at a time: a new one ends the one before it. */
class Calls(private val scope: CoroutineScope) {
    private val mutableCurrent = MutableStateFlow<CallSession?>(null)

    /** The newest call, and those before it that still tell the server of their end. */
    private val jobs = ArrayList<Job>()

    /** The newest call, also after its end. */
    val current: StateFlow<CallSession?> = mutableCurrent.asStateFlow()

    /** One goes on, or the server is still being told of its end. */
    val busy: Boolean get() = jobs.any { it.isActive }

    fun start(call: CallSession) {
        val before = mutableCurrent.value
        val running = jobs.lastOrNull()
        before?.hangUp()
        mutableCurrent.value = call
        jobs.removeAll { it.isCompleted }
        jobs += scope.launch {
            // It has the microphone until then.
            if (before != null && running?.isActive == true) before.state.first { it.end != null }
            call.run()
        }
    }

    /** Hangs up, and waits a moment for the server to know. For before the person signs out, after which nothing of the call can be sent. */
    suspend fun hangUpFirst() {
        mutableCurrent.value?.hangUp()
        withTimeoutOrNull(SIGN_OUT_WAIT) { jobs.toList().joinAll() }
        drop()
    }

    /** Ends all of it at once, and sends nothing more. For when the person is signed out already. */
    fun drop() {
        jobs.forEach { it.cancel() }
        jobs.clear()
    }

    private companion object {
        val SIGN_OUT_WAIT = 3.seconds
    }
}
