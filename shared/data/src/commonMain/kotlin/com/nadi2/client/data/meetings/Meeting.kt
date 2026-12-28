package com.nadi2.client.data.meetings

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Why transcription waits. The recording itself never does. */
sealed interface TranscriptionPause {
    /** It was not finished when the app closed, and goes on when asked to. */
    data object NotFinished : TranscriptionPause

    /** The saved sound could not be read, or the words not saved. */
    data object Storage : TranscriptionPause

    data class Refused(val error: Nadi2Error) : TranscriptionPause
}

/** Why the transcript is not in the chat. */
sealed interface SendProblem {
    /**
     * The bot's chat, or who can read it, is not what it was. With [maybeSent] the chat from then may
     * have some or all of it: the server says no more than that the chat moved, also of what it took before.
     */
    data class ChatMoved(val maybeSent: Boolean) : SendProblem

    data class Refused(val error: Nadi2Error) : SendProblem
}

/** Where a recording stands. */
data class MeetingState(
    val record: MeetingRecord,
    val phase: Phase,
    /** How long it is. After it ended this is what the device has. */
    val millis: Long = 0,
    /** The words so far. */
    val text: String = "",
    val transcribing: Boolean = false,
    val pause: TranscriptionPause? = null,
    /** There are words for all of it. */
    val complete: Boolean = false,
    /** Nothing was heard for a while: the microphone may be covered or off. */
    val quiet: Boolean = false,
    /** Send it as soon as [complete]. */
    val sendWhenDone: Boolean = false,
    val sending: Boolean = false,
    val sendProblem: SendProblem? = null,
) {
    enum class Phase { STARTING, RECORDING, SAVING, ENDED }

    val live: Boolean get() = phase != Phase.ENDED

    /** It can still go to its chat, as far as the device knows. */
    val sendable: Boolean get() = record.chat.threadId != null && record.chat.privacy != null

    val canSend: Boolean get() = !live && complete && sendable && text.isNotBlank() && !sending && !record.sent
}

/**
 * One recording: its sound on the disk, the words as the server hears them, and sending them to the
 * chat it was recorded for. It belongs to no screen. Everything here runs in [scope], which is
 * confined to one thread; the disk is used in [work].
 */
class Meeting internal constructor(
    record: MeetingRecord,
    phase: MeetingState.Phase,
    private val folder: MeetingFolder,
    private val server: MeetingServer,
    private val scope: CoroutineScope,
    private val work: CoroutineDispatcher,
    /** The list of recordings is no longer right. */
    private val changed: () -> Unit,
) {
    val id: String = record.id

    private val mutableState = MutableStateFlow(MeetingState(record, phase))
    val state: StateFlow<MeetingState> = mutableState.asStateFlow()

    private val mutableLevels = MutableStateFlow(emptyList<Float>())

    /** How loud it was, 0 to 1, the newest last. */
    val levels: StateFlow<List<Float>> = mutableLevels.asStateFlow()

    private val stop = CompletableDeferred<Unit>()

    /** Completes when it no longer listens and the device has all it could take. */
    private val saved = CompletableDeferred<Unit>()

    private val pieces = mutableListOf<MeetingPiece>()

    /** The first piece without words. */
    private var next = 0

    /** Words that came but could not be saved, so that a retry need not ask again. */
    private var unsaved: MeetingWords? = null
    private var transcription: Job? = null
    private var sendingJob: Job? = null
    private var closed = false

    /** Listens until the person or the system ends it. [onSound] hears that the microphone works. */
    internal suspend fun record(microphone: MeetingMicrophone, onSound: () -> Unit): MicrophoneEnd {
        val sounds = Channel<MeetingSound>(Channel.UNLIMITED)
        val writes = Channel<Pair<MeetingPiece, ByteArray>>(Channel.UNLIMITED)
        var heard = 0
        var waiting = 0
        var lost = false
        var quietSince = 0
        var storageFailed = false
        val end = coroutineScope {
            val writer = launch {
                for ((piece, bytes) in writes) {
                    // What comes after a hole could not be played or read in order.
                    if (!storageFailed && withContext(NonCancellable + work) { folder.save(piece, bytes) || folder.save(piece, bytes) }) added(piece) else storageFailed = true
                    waiting--
                    if (storageFailed) stop.complete(Unit)
                }
            }
            val reader = launch {
                val held = mutableListOf<MeetingSound>()
                var at = 0
                fun cut() {
                    if (held.isEmpty()) return
                    val bytes = ByteArray(held.sumOf { it.bytes.size })
                    var start = 0
                    for (sound in held) {
                        sound.bytes.copyInto(bytes, start)
                        start += sound.bytes.size
                    }
                    waiting++
                    writes.trySend(MeetingPiece(at++, held.size, silent = held.all { it.peak == 0 }) to bytes)
                    held.clear()
                    // The device takes them slower than they come.
                    if (waiting > MAX_WAITING) {
                        storageFailed = true
                        stop.complete(Unit)
                    }
                }
                for (sound in sounds) {
                    if (heard++ == 0) {
                        mutableState.update { if (it.phase == MeetingState.Phase.STARTING) it.copy(phase = MeetingState.Phase.RECORDING) else it }
                        onSound()
                    }
                    if (sound.peak > QUIET) quietSince = heard
                    held += sound
                    mutableLevels.update { (it + sound.level).takeLast(LEVELS) }
                    mutableState.update { it.copy(millis = heard * MeetingAudio.PACKET_MILLIS, quiet = heard - quietSince >= PIECE_PACKETS) }
                    if (held.size == PIECE_PACKETS) cut()
                }
                cut()
            }
            val watch = launch {
                var seen = 0
                var idle = 0
                // Counted in turns rather than by the clock, which goes on while a computer sleeps.
                while (idle < LOST_SECONDS) {
                    delay(1.seconds)
                    idle = if (heard == seen) idle + 1 else 0
                    seen = heard
                }
                lost = true
                stop.complete(Unit)
            }
            val ended = microphone.listen(stop) { sounds.trySend(it) }
            watch.cancel()
            mutableState.update { it.copy(phase = MeetingState.Phase.SAVING) }
            sounds.close()
            reader.join()
            writes.close()
            writer.join()
            if (lost && ended == MicrophoneEnd.STOPPED) MicrophoneEnd.INTERRUPTED else ended
        }
        if (pieces.isNotEmpty()) {
            keep { it.copy(ended = true, interrupted = end != MicrophoneEnd.STOPPED && !storageFailed, storageFailed = storageFailed) }
        }
        mutableState.update { it.copy(phase = MeetingState.Phase.ENDED, millis = pieces.sumOf(MeetingPiece::millis), quiet = false) }
        saved.complete(Unit)
        transcribe()
        return if (pieces.isEmpty() && end == MicrophoneEnd.STOPPED && lost) MicrophoneEnd.FAILED else end
    }

    private fun added(piece: MeetingPiece) {
        pieces += piece
        transcribe()
    }

    internal val isEmpty: Boolean get() = pieces.isEmpty()

    /** Reads what the device has of an earlier recording. Nothing is asked of the server. */
    internal suspend fun load() {
        val (all, words) = withContext(work) { folder.pieces() to folder.words() }
        pieces += all
        words?.forEach { next = it.at + it.count }
        val complete = words != null && next >= pieces.size
        mutableState.update {
            it.copy(
                millis = pieces.sumOf(MeetingPiece::millis), text = joined(words.orEmpty().map(MeetingWords::text)), complete = complete,
                pause = if (complete) null else if (words == null) TranscriptionPause.Storage else TranscriptionPause.NotFinished,
            )
        }
    }

    /** Ends the recording and waits until the device has it. With [send] the transcript goes to the chat once it is whole. */
    suspend fun stop(send: Boolean = false) {
        if (send) mutableState.update { it.copy(sendWhenDone = it.sendable) }
        stop.complete(Unit)
        if (state.value.live) saved.await()
        settle()
    }

    /** The transcript stays here, and is sent only when asked again. */
    fun cancelSend() = mutableState.update { it.copy(sendWhenDone = false) }

    /** Goes on with the words where they stopped. */
    fun retry() {
        mutableState.update { it.copy(pause = null) }
        transcribe()
    }

    private fun transcribe() {
        if (closed || transcription?.isActive == true || state.value.pause != null) return
        transcription = scope.launch {
            while (true) {
                val count = ready()
                if (count == 0) break
                mutableState.update { it.copy(transcribing = true) }
                val pause = hear(next, count)
                if (pause != null) {
                    // What waited for the words is not sent later by itself.
                    mutableState.update { it.copy(transcribing = false, pause = pause, sendWhenDone = false) }
                    return@launch
                }
            }
            mutableState.update { it.copy(transcribing = false, complete = !it.live && next >= pieces.size) }
            settle()
        }
    }

    /** How many pieces to hear next: the first words come soon, the later ones with more around them. Zero to wait for more. */
    private fun ready(): Int {
        val left = pieces.size - next
        return when {
            state.value.live && left < (if (next == 0) 1 else 2) -> 0
            left <= 2 -> left
            else -> minOf(left, CATCH_UP_PIECES)
        }
    }

    private suspend fun hear(at: Int, count: Int): TranscriptionPause? {
        val words = unsaved?.takeIf { it.at == at } ?: run {
            val part = pieces.subList(at, at + count).toList()
            // Nobody spoke, or it is too short for a word.
            if (part.all { it.silent } || part.sumOf { it.packets } < SHORTEST_PACKETS) return@run MeetingWords(at, count, "")
            val sound = withContext(work) { part.map { folder.read(it) ?: return@withContext null }.reduce { all, one -> all + one } } ?: return TranscriptionPause.Storage
            when (val heard = server.transcribe(state.value.record.chat.spaceId, MeetingAudio.m4a(sound))) {
                is Nadi2Result.Failure -> return TranscriptionPause.Refused(heard.error)
                is Nadi2Result.Success -> MeetingWords(at, count, heard.value.trim())
            }
        }
        if (!withContext(work) { folder.save(words) }) {
            unsaved = words
            return TranscriptionPause.Storage
        }
        unsaved = null
        next = at + words.count
        mutableState.update { it.copy(text = joined(listOf(it.text, words.text))) }
        return null
    }

    private fun settle() {
        // Words that wait to be asked for may come much later, when nobody expects a message.
        if (!state.value.live && state.value.pause != null) cancelSend()
        if (state.value.sendWhenDone && state.value.canSend) send()
        else if (state.value.sendWhenDone && state.value.complete) cancelSend()
    }

    /** Sends the transcript to the chat it was recorded for. What the server has of it already is not sent again. */
    fun send() {
        if (closed || !state.value.canSend) return
        mutableState.update { it.copy(sending = true, sendWhenDone = false, sendProblem = null) }
        sendingJob = scope.launch {
            val problem = deliver()
            mutableState.update { it.copy(sending = false, sendProblem = problem) }
        }
    }

    private suspend fun deliver(): SendProblem? {
        val chat = state.value.record.chat
        // People agreed to that chat and to who reads it.
        when (val now = server.look(chat)) {
            is Nadi2Result.Failure -> return SendProblem.Refused(now.error)
            is Nadi2Result.Success -> if (now.value.threadId != chat.threadId || now.value.privacy != chat.privacy) return SendProblem.ChatMoved(state.value.record.tried)
        }
        val triedBefore = state.value.record.tried
        keep { it.copy(tried = true) }
        for (part in MeetingTranscript.parts(state.value.text)) {
            if (part.start < state.value.record.sentUpTo) continue
            when (val sent = server.send(chat, part.text, part.nonce(id))) {
                is Nadi2Result.Failure -> return if ((sent.error as? Nadi2Error.Http)?.code == CHAT_MOVED) SendProblem.ChatMoved(triedBefore || part.start > 0) else SendProblem.Refused(sent.error)
                is Nadi2Result.Success -> keep { it.copy(sentUpTo = part.start + part.text.length) }
            }
        }
        keep { it.copy(sent = true) }
        return null
    }

    private suspend fun keep(change: (MeetingRecord) -> MeetingRecord) {
        mutableState.update { it.copy(record = change(it.record)) }
        val record = state.value.record
        withContext(NonCancellable + work) { folder.save(record) }
        changed()
    }

    /** One sound file of it called [name], by its whole path; null when the device cannot make it. */
    suspend fun export(name: String): String? = withContext(work) { folder.export(name) }

    /** Nothing more is asked of the server, as when the person signed out. */
    internal fun close() {
        closed = true
        transcription?.cancel()
        sendingJob?.cancel()
        mutableState.update { it.copy(transcribing = false, sending = false, sendWhenDone = false) }
    }

    private fun joined(words: List<String>) = words.filter { it.isNotBlank() }.joinToString(" ")

    companion object {
        /** The packets in one piece: five seconds, which is the most a crash can take. */
        const val PIECE_PACKETS = 78
        private const val CATCH_UP_PIECES = 6
        private const val SHORTEST_PACKETS = 4
        private const val LOST_SECONDS = 5
        private const val MAX_WAITING = 5

        /** Samples no louder than this are the noise of the microphone itself. */
        private const val QUIET = 64
        private const val LEVELS = 160
        private const val CHAT_MOVED = "CHAT_MOVED"
    }
}
