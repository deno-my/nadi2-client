package com.nadi2.client.data.meetings

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.secureRandomBytes
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Why no recording started. */
sealed interface StartProblem {
    /** A meeting is being recorded already, or something else listens. */
    data object MicrophoneInUse : StartProblem

    data object NotAllowed : StartProblem

    data object NoMicrophone : StartProblem

    /** The device takes nothing more. */
    data object Storage : StartProblem

    /** The person did not allow the voice service. */
    data object NoConsent : StartProblem

    /** The chat is not as the person saw it when they agreed. This is how it is [now]. */
    data class ChatChanged(val now: MeetingChat) : StartProblem

    data class Refused(val error: Nadi2Error) : StartProblem
}

/**
 * The app's meeting recorder. It lives as long as the app and belongs to no chat and no page, so a
 * meeting goes on while the person looks at anything else. One is recorded at a time. Used from the
 * one thread of [scope].
 */
class Meetings(
    private val disk: OfflineDisk,
    private val microphone: MeetingMicrophone,
    private val server: MeetingServer,
    private val scope: CoroutineScope,
    /** Keeps the device awake until what it answers is called. */
    private val stayAwake: () -> (() -> Unit) = { {} },
    private val turn: MicrophoneTurn = MicrophoneTurn.device,
    private val now: () -> Long,
    private val work: CoroutineDispatcher = MeetingWork,
) {
    private val mutableCurrent = MutableStateFlow<Meeting?>(null)

    /** The recording that goes on, or the last one until its page was seen after it ended. */
    val current: StateFlow<Meeting?> = mutableCurrent.asStateFlow()

    private val mutableSaved = MutableStateFlow<List<SavedMeeting>?>(null)

    /** This account's recordings, the newest first; null while they are not known. */
    val saved: StateFlow<List<SavedMeeting>?> = mutableSaved.asStateFlow()

    private class Account(val server: String, val token: String)

    private val account = MutableStateFlow<Account?>(null)
    private val store = MutableStateFlow<MeetingStore?>(null)
    private val opened = mutableMapOf<String, Meeting>()
    private val finding = Mutex()
    private var listing: Job? = null

    val recording: Boolean get() = current.value?.state?.value?.live == true

    /** Someone is signed in to [server] with [token], which may be a new one for the same person. */
    fun signedIn(server: String, token: String) {
        val was = account.value
        if (was?.server == server && was.token == token) return
        account.value = Account(server, token)
        scope.launch { find() }
    }

    /** What is recorded is saved, and all of it hidden until the same person is back. */
    suspend fun signedOut() {
        account.value = null
        val live = current.value
        if (recording) live?.stop()
        opened.values.forEach(Meeting::close)
        opened.clear()
        store.value = null
        mutableCurrent.value = null
        mutableSaved.value = null
    }

    /** This account's own folder. The device knows it from the last time, and the server says it the first time. */
    private suspend fun find(): Nadi2Result<MeetingStore> = finding.withLock {
        val at = account.value ?: return Nadi2Result.Failure(Nadi2Error.Unauthorized())
        store.value?.takeIf { folderOf === at }?.let { return Nadi2Result.Success(it) }
        val known = withContext(work) { MeetingStore.known(disk, at.server, at.token) } ?: run {
            val user = when (val asked = server.user()) {
                is Nadi2Result.Failure -> return asked
                is Nadi2Result.Success -> asked.value
            }
            withContext(work) { MeetingStore.of(disk, at.server, at.token, user) } ?: return Nadi2Result.Failure(Nadi2Error.Unexpected(""))
        }
        if (account.value !== at) return Nadi2Result.Failure(Nadi2Error.Unauthorized())
        // A new token of the same person changes nothing for what is recorded or open.
        if (store.value?.user != known.user) {
            store.value = known
            withContext(work) { known.dropExports() }
        }
        folderOf = at
        refresh()
        Nadi2Result.Success(store.value ?: known)
    }

    private var folderOf: Account? = null

    /** A recording whose folder is made but empty, which is no leftover. */
    private var starting: String? = null

    /** Reads the list again, and tries to find the account's folder when that failed before. */
    fun refresh() {
        listing?.cancel()
        listing = scope.launch {
            val at = store.value ?: return@launch find().let { }
            val live = setOfNotNull(current.value?.id, starting)
            val all = withContext(work) { at.list(live) }
            if (store.value === at) mutableSaved.value = all.filter { it.millis > 0 && (it.record.id !in live || !recording) }
        }
    }

    /** Which chat [chat] is now and who can read it, or as it was given when the server does not say. */
    suspend fun look(chat: MeetingChat): MeetingChat = (server.look(chat) as? Nadi2Result.Success)?.value ?: chat.copy(threadId = null, privacy = null)

    /**
     * Records for [chat], which is as the person saw it, until it is stopped. Answers once the
     * microphone is heard, or why it is not. Cancelled before that, nothing is recorded.
     */
    suspend fun start(chat: MeetingChat): StartProblem? {
        if (recording || !turn.take(MicrophoneUser.MEETING)) return StartProblem.MicrophoneInUse
        var begun = false
        var made: MeetingFolder? = null
        try {
            val at = when (val found = find()) {
                is Nadi2Result.Failure -> return if ((found.error as? Nadi2Error.Unexpected)?.message == "") StartProblem.Storage else StartProblem.Refused(found.error)
                is Nadi2Result.Success -> found.value
            }
            val refused = server.consent(chat.spaceId)
            if ((refused as? Nadi2Error.Http)?.code == AiConsent.CODE) return StartProblem.NoConsent
            // Without a connection the meeting is still recorded, and each request asks again.
            if (refused != null && refused !is Nadi2Error.Network) return StartProblem.Refused(refused)
            if (!microphone.allowed()) return StartProblem.NotAllowed
            // The chat it will go to, as it is when the recording starts.
            val nowChat = look(chat)
            if (nowChat.threadId != chat.threadId || nowChat.privacy != chat.privacy) return StartProblem.ChatChanged(nowChat)
            val record = MeetingRecord(newId(), nowChat, now())
            val folder = at.folder(record.id)
            starting = record.id
            made = folder
            if (!withContext(work) { folder.save(record) }) return StartProblem.Storage
            // The person signed out meanwhile, and somebody else may be signed in.
            if (store.value !== at) return StartProblem.Refused(Nadi2Error.Unauthorized())
            val meeting = Meeting(record, MeetingState.Phase.STARTING, folder, server, scope, work, ::refresh)
            val heard = CompletableDeferred<Boolean>()
            begun = true
            mutableCurrent.value = meeting
            opened[meeting.id] = meeting
            scope.launch {
                val sleep = stayAwake()
                try {
                    meeting.record(microphone) { heard.complete(true) }
                } finally {
                    sleep()
                    turn.giveBack(MicrophoneUser.MEETING)
                }
                if (meeting.isEmpty) {
                    drop(meeting)
                    withContext(work) { folder.delete() }
                }
                heard.complete(false)
                refresh()
            }
            return try {
                if (heard.await()) null else StartProblem.NoMicrophone
            } catch (e: CancellationException) {
                scope.launch { delete(meeting) }
                throw e
            }
        } finally {
            if (!begun) {
                turn.giveBack(MicrophoneUser.MEETING)
                made?.let { withContext(NonCancellable + work) { it.delete() } }
            }
            starting = null
        }
    }

    /** The recording [id], as it goes on or as it was saved. */
    suspend fun open(id: String): Meeting? {
        opened[id]?.let { return it }
        val at = store.value ?: return null
        val folder = at.folder(id)
        val record = withContext(work) { folder.record() } ?: return null
        val meeting = Meeting(record, MeetingState.Phase.ENDED, folder, server, scope, work, ::refresh)
        meeting.load()
        if (store.value !== at) return null
        return opened.getOrPut(id) { meeting }
    }

    /** The page of [meeting] is on screen, so nothing else needs to point to it once it ended. */
    fun seen(meeting: Meeting) {
        val state = meeting.state.value
        if (!state.live && !state.sending && !state.sendWhenDone) mutableCurrent.compareAndSet(meeting, null)
    }

    /** Ends what is recorded and waits until the device has it. */
    suspend fun stop() {
        if (recording) current.value?.stop()
    }

    /** Deletes the sound and the words of [meeting] from the device. */
    suspend fun delete(meeting: Meeting) {
        if (meeting.state.value.live) meeting.stop()
        meeting.close()
        drop(meeting)
        mutableSaved.update { all -> all?.filter { it.record.id != meeting.id } }
        store.value?.folder(meeting.id)?.let { withContext(work) { it.delete() } }
        refresh()
    }

    /** The account is deleted, and its recordings with it. */
    suspend fun deleteAll() {
        val at = (find() as? Nadi2Result.Success)?.value ?: store.value
        signedOut()
        if (at != null) withContext(work) { at.deleteAll() }
    }

    private fun drop(meeting: Meeting) {
        opened -= meeting.id
        mutableCurrent.compareAndSet(meeting, null)
    }

    private fun newId() = secureRandomBytes(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}

/** The disk is used by one at a time, so pieces are saved in order. */
private val MeetingWork: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)
