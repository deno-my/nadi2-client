package com.nadi2.client.data.thread

import com.nadi2.client.api.Backoff
import com.nadi2.client.api.LiveUpdate
import com.nadi2.client.api.SseItem
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.ThreadsAnswerRequest
import com.nadi2.client.api.app.ThreadsAnswerToolQuestionRequest
import com.nadi2.client.api.app.ThreadsGetResponse
import com.nadi2.client.api.app.ThreadsMarkReadRequest
import com.nadi2.client.api.app.ThreadsMessagesResponse
import com.nadi2.client.api.app.ThreadsReactRequest
import com.nadi2.client.api.app.ThreadsStopHelperRequest
import com.nadi2.client.api.app.ThreadsRetryRequest
import com.nadi2.client.api.app.ThreadsSendRequest
import com.nadi2.client.api.app.ThreadsStopRequest
import com.nadi2.client.api.app.ThreadsSubscribeEvent
import com.nadi2.client.api.threadUpdates
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.OfflineNotice
import com.nadi2.client.data.answered
import com.nadi2.client.data.artifacts.ArtifactsApi
import com.nadi2.client.data.bots.isLogoAvatarSet
import com.nadi2.client.data.offline.KeptChat
import com.nadi2.client.data.offline.KeptLook
import com.nadi2.client.data.onboarding.OnboardingApi
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.meetings.MeetingTranscript
import com.nadi2.client.core.map
import com.nadi2.client.core.secureRandomBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.time.Clock

/** Where a file is read from: its chat ([ChatTarget]), or the Space whose Artifacts list it ([SpaceFiles]). */
sealed interface FileSource

/**
 * The files [api] lists. They name no chat, so each is read through the same [api] as its list:
 * in another Space the server does not find them.
 */
data class SpaceFiles(val api: ArtifactsApi) : FileSource

/** Which chat: a bot's (by [botId]) or a group's (by [groupId]), never both. */
data class ChatTarget(val botId: String? = null, val groupId: String? = null) : FileSource {
    init {
        require((botId == null) != (groupId == null)) { "A chat is a bot's or a group's." }
    }

    val isGroup: Boolean get() = groupId != null
}

/** A bot in a group chat, for its messages' name and avatar. */
data class ChatMember(val botId: String, val name: String, val color: String, val logoAvatar: Boolean = false)

/**
 * A bot at work on a reply. [text] is the reply so far as it streams in; [activity] is what the
 * bot is doing while there is no text yet, such as "Searching the web".
 */
data class LiveRun(
    val runId: String,
    val botId: String? = null,
    val text: String = "",
    val activity: String? = null,
    /** The tool calls so far. */
    val calls: LiveCalls = LiveCalls(),
    /** The newest event [calls] has counted, so a replayed one is not counted twice. */
    val stepsSeq: Long = -1,
    /** It stopped at a question and goes on once that is answered. */
    val waiting: Boolean = false,
    /** Whose request it works on, when the server says. Only they can answer its cards. */
    val userId: String? = null,
    /** Set while its model request waits, with [activity]. */
    val wait: ModelWait? = null,
    /** The routine it runs, when a routine started it. */
    val routineName: String? = null,
    /** The server has not started it yet. */
    val queued: Boolean = false,
    /** The newest event that told what it is doing; -1 before the first and once that is saved as a message. */
    val heardSeq: Long = -1,
    /** How much of [text] it had written when it last went on to a tool. */
    val textAtStep: Int = 0,
    /** It called a tool in the middle of a sentence, and is still finishing that sentence. */
    val stepWaits: Boolean = false,
    /** The text it was writing was just saved as a message. It ends next, or goes on to a step. */
    val justSaved: Boolean = false,
) {
    /** The tools it used so far, in order, with how each call ended as soon as the server says. */
    val steps: List<ToolStep> get() = calls.steps

    /** It is writing its reply right now: text is the newest thing from it, with no activity and no tool after it. */
    val composing: Boolean get() = activity == null && !stepWaits && text.drop(textAtStep).isNotBlank()

    /** With the reply so far as [text], which ends any activity. */
    internal fun wrote(text: String): LiveRun {
        val next = copy(text = text, activity = null, wait = null, textAtStep = minOf(textAtStep, text.length))
        return if (stepWaits && endsSentence(text.drop(next.textAtStep))) next.copy(textAtStep = text.length, stepWaits = false) else next
    }

    /** Gone on to a tool. In the middle of a sentence the tool comes after the rest of it. */
    internal fun wentOnToStep(): LiveRun {
        val whole = endsSentence(text.drop(textAtStep))
        return copy(textAtStep = if (whole) text.length else textAtStep, stepWaits = !whole, justSaved = false)
    }
}

private val SENTENCE_END = Regex("""[.!?]["'”’)\]]*\s*$""")

private fun endsSentence(text: String): Boolean = text.isBlank() || SENTENCE_END.containsMatchIn(text)

/** A reply that failed, shown as an error card; [retryable] (as the server marked it) offers Try again. */
data class RunFailure(val runId: String, val botId: String?, val message: String, val retryable: Boolean = false)

/** What a chat screen shows. */
data class ThreadState(
    /** Oldest first. */
    val messages: List<ChatMessage> = emptyList(),
    /** True until the first load answers. */
    val loading: Boolean = true,
    /** The device is looking for the messages it keeps, which takes a moment not worth a word. */
    val opening: Boolean = false,
    val loadingOlder: Boolean = false,
    /** Older messages did not load for lack of a network. They are asked for again by themselves once the server is reached. */
    val olderWaits: Boolean = false,
    /** More messages exist before the first one shown. */
    val hasOlder: Boolean = false,
    /** The last load failed for a reason other than the connection. */
    val error: Nadi2Error? = null,
    /** The server could not be reached on the last load. */
    val unreachable: Boolean = false,
    /** The chat's live connection is open. */
    val live: Boolean = false,
    /** The live connection dropped and has stayed down for a few seconds (not merely not open yet). */
    val dropped: Boolean = false,
    /** Offline, and a try to reach the server is under way. */
    val trying: Boolean = false,
    /** Group members, empty for a bot's chat. */
    val members: List<ChatMember> = emptyList(),
    /** Replies being written, oldest first. */
    val runs: List<LiveRun> = emptyList(),
    /** Replies that failed since the last message. */
    val failures: List<RunFailure> = emptyList(),
    /** Stop was pressed and the server has not ended the replies yet. */
    val stopping: Boolean = false,
    /** A short line about an action that did not work (stop, try again), until the next action. */
    val notice: FailedAction? = null,
    /** Answers sent from cards, by message id. */
    val answers: Map<String, CardSend> = emptyMap(),
    /** The signed-in person, once a card needed to know. */
    val userId: String? = null,
    /**
     * What started each run the chat has told of (`user`, `routine`, `bot_message`, `tickets` and
     * so on), by run id: from the last load's runs and from `run.started`. The transcript's rules
     * read it to tell another bot's runs and background runs from the person's own.
     */
    val runTriggers: Map<String, String> = emptyMap(),
    /** The person's reactions sent and not yet back from the server: true added, false taken back. */
    val pendingReactions: Map<ReactionKey, Boolean> = emptyMap(),
    /** The seq the person had read up to when they opened the chat, until they write in it; null when nothing was unread. */
    val readUpTo: Long? = null,
    /** Helpers at work whose card is not saved yet, in the order they began. */
    val helpers: List<LiveHelper> = emptyList(),
) {
    /** What the chat shows: [messages], and the cards of [helpers] between them. */
    val shown: List<ChatMessage> by lazy { withLiveHelpers(messages, helpers) }

    /** The helper [agentId] of the message [messageId], also once the saved card has taken the live one's place. */
    fun helper(messageId: String, agentId: String): MessagePart.Helper? =
        (shown.firstOrNull { it.id == messageId } ?: messages.lastOrNull { it.runId != null && LiveHelper.idOf(it.runId, agentId) == messageId && it.helper(agentId) != null })?.helper(agentId)

    /** Whether the person has [emoji] on [messageId], counting what is being sent. */
    fun hasReacted(messageId: String, emoji: String): Boolean {
        pendingReactions[ReactionKey(messageId, emoji)]?.let { return it }
        return userId != null && messages.any { it.replyToMessageId == messageId && it.authorId == userId && messageReaction(it) == emoji }
    }

    /** Offline, by the rule in [OfflineNotice], the same as the chat list's. */
    val offline: Boolean get() = unreachable || dropped

    /** The server does not have a message of yours: it is being sent, or was not sent. */
    val unsent: Boolean get() = messages.any { it.beingSent || it.delivery == Delivery.FAILED }

    /** A bot is working on a reply, so the composer offers Stop. One waiting for an answer is not. */
    val working: Boolean get() = runs.any { !it.waiting }

    /** The replies to show as being written: not those that stand still until a card is answered. */
    val writing: List<LiveRun>
        get() = runs.filter { run -> !run.waiting && (run.text.isNotEmpty() || messages.none { m -> m.runId == run.runId && waitsOnForm(m) }) }

    private fun waitsOnForm(message: ChatMessage): Boolean =
        answers[message.id]?.busy != true && message.parts.any { it is MessagePart.ToolQuestion && it.status == ToolQuestionStatus.PENDING }

    /** A request for permission, or for a login, key or code, waits for this person. */
    val waitingForApproval: Boolean
        get() = messages.any { m -> m.parts.any { ((it is MessagePart.Ask && it.approval && !it.answered) || (it is MessagePart.Secret && !it.answered) || (it is MessagePart.Computer && it.request == ComputerRequest.WAITING)) && cardAccess(m, it) == CardAccess.OPEN } }

    /**
     * Whether [card], a part of [message] without an answer yet, can take one. A question waits
     * with its reply stopped; a tool's form is answered while the reply is going on.
     */
    fun cardAccess(message: ChatMessage, card: MessagePart): CardAccess {
        // No reply waits on it, so it can be answered at any time.
        if (card is MessagePart.Choice) return CardAccess.OPEN
        val run = runs.firstOrNull { it.runId == message.runId } ?: return CardAccess.CLOSED
        return when {
            run.userId != null && userId != null && run.userId != userId -> CardAccess.SOMEONE_ELSE
            run.waiting == (card !is MessagePart.ToolQuestion) -> CardAccess.OPEN
            else -> CardAccess.BUSY
        }
    }
}

/**
 * One open chat: loads its newest messages with `GET /thread`, pages back with
 * `GET /thread/messages?before=`, follows `GET /thread/events` from the loaded cursor, and marks
 * the chat read. After a reconnect it loads again to catch up, as the App API docs advise.
 *
 * @param onSessionRefused Called when the server refuses the session, so the app can sign out.
 * @param readOnly An archived chat: it is loaded, but not followed or marked read, which the server refuses.
 * @param files The composer's files, sent with the next message; null where attaching is off.
 * @param onboarding Answers the first bot's question; null where no card takes an answer.
 * @param kept What the device keeps of the chat: it shows first, until the server answers.
 */
class ThreadStore(
    private val api: Nadi2AppApi,
    val target: ChatTarget,
    private val scope: CoroutineScope,
    private val onSessionRefused: suspend () -> Unit = {},
    private val retryMillis: Long = 3_000,
    val files: ComposerFiles? = null,
    private val readOnly: Boolean = false,
    private val onboarding: OnboardingApi? = null,
    /** The server takes reactions (`POST /thread/react`), so the chat learns who is signed in to mark their own. */
    private val reactions: Boolean = false,
    /** Takes the answers to a helper at work; without it they go to the bot. */
    private val chat: ChatApi? = null,
    private val kept: KeptChat? = null,
) {
    private val mutableState = MutableStateFlow(ThreadState(opening = kept != null))
    private val loadLock = Mutex()
    private var olderCursor: Long? = null

    /** The server's id of this chat, known once it has loaded. */
    var threadId: String? = null
        private set
    private var cursor: Long? = null
    private var job: Job? = null
    private var readJob: Job? = null
    private var settling: Job? = null
    /** The first answer of this visit says where the unread messages start; later ones do not. */
    private var readBoundaryKnown = false
    /** Runs the stream has seen end, so a late send or retry answer does not bring them back. */
    private val endedRuns = HashSet<String>()
    /** The first message each run got from here and its place, by run id, as the send answers told. */
    private val runStarters = HashMap<String, Pair<String, Long>>()
    private val runsHeard = RunsHeard()
    /** The newest event the loads so far have counted in. How a message of before it fared, the load says. */
    private var loadedUpTo = -1L
    /** Up to which place in the chat each run has taken the messages sent to it, by run id. */
    private val takenBefore = HashMap<String, Long>()
    /** The files of messages being sent, by message id, until the server has the message. */
    private val outgoingFiles = HashMap<String, List<OutgoingFile>>()
    /** The connections messages being sent name, by message id, until the server has the message. */
    private val outgoingConnections = HashMap<String, List<String>>()
    /** The messages being sent that are for a helper at work, by id. They never go to the bot instead. */
    private val toHelpers = HashSet<String>()
    /** The messages to send again, by id, in the order they were written. One goes out after the other. */
    private val line = ArrayDeque<String>()
    private var lineJob: Job? = null
    /** Sends in a row that did not reach the server, for the pause before the next. */
    private var missed = 0
    private var sendAgain: Job? = null
    /** Ends the live connection's wait between tries. */
    private val wake = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val notice = OfflineNotice(scope) { failed, dropped ->
        mutableState.update { it.copy(unreachable = failed, dropped = dropped, loading = it.loading && !failed) }
    }
    private var again: Job? = null

    /** The ids of the messages shown from the device, until the server has given them again. Secrets are missing from these. */
    private val unconfirmed = HashSet<String>()
    private var confirming: Job? = null

    /** What the device was last told of the chat's looks. */
    private var keptLook: KeptLook? = null

    val state: StateFlow<ThreadState> = mutableState.asStateFlow()

    private val mutableDone = MutableSharedFlow<Unit>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Tells each time the server took a message or an answer from here, or a reply finished while the chat was followed. */
    val done: SharedFlow<Unit> = mutableDone.asSharedFlow()

    /** Replies that finished up to here may have done so while the connection was down; [Long.MAX_VALUE] until known. */
    private var missedUpTo = Long.MAX_VALUE

    /** The last places of replies that finished before [missedUpTo] was known. */
    private val finishedMeanwhile = ArrayList<Long>()

    /** Loads the chat and follows it until [stop]. Calling it again does nothing while it runs. */
    fun start() {
        if (job?.isActive == true) return
        if (reactions && state.value.userId == null) {
            scope.launch { api.me().getOrNull()?.userId?.let { me -> mutableState.update { it.copy(userId = me) } } }
        }
        job = scope.launch {
            if (state.value.opening) showKept()
            // Opened again: what came while it was away, and where that starts.
            if (cursor != null) {
                readBoundaryKnown = false
                load()
            }
            // Until the first load works (offline at open), try again every few seconds.
            while (cursor == null) {
                load()
                if (cursor == null) {
                    if (state.value.error is Nadi2Error.Unauthorized) return@launch
                    delay(retryMillis)
                }
            }
            if (!readOnly) follow(cursor!!)
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        again?.cancel()
        confirming?.cancel()
        // What was not made sure of is asked for again when the chat is next opened.
        if (unconfirmed.isEmpty()) cursor?.let { kept?.left(it) }
        mutableState.update { it.copy(live = false, trying = false) }
    }

    /** The app went to the background, where the system closes its connections. */
    fun left() = notice.left()

    /** The app is in sight again. */
    fun returned() = notice.returned()

    /** Tries the server again at once when it is not reached, as when the person comes back to the app. */
    fun reconnect() {
        if (notice.down) wake.tryEmit(Unit)
    }

    /** The server was reached from elsewhere in the app. */
    fun online() {
        reconnect()
        sendUnsent()
    }

    /** Shows what the device keeps, before the server is asked. */
    private suspend fun showKept() {
        val page = kept?.open()
        if (page == null || cursor != null) return mutableState.update { it.copy(opening = false) }
        page.messages.mapTo(unconfirmed) { it.id }
        olderCursor = page.messages.first().seq.takeIf { page.older }
        val look = page.look
        mutableState.update { s ->
            s.copy(
                messages = sortForShow(page.messages + s.messages),
                opening = false,
                hasOlder = page.older,
                members = look.members.map { ChatMember(it.botId, it.name, it.color, it.logo) },
                runs = look.waiting.map { LiveRun(it.runId, it.botId, waiting = true, userId = it.userId, routineName = it.routineName) },
                failures = look.failures.map { RunFailure(it.runId, it.botId, it.message, it.retryable) },
                runTriggers = look.triggers,
                userId = s.userId ?: page.userId?.ifEmpty { null },
            )
        }
    }

    /**
     * Reads the pages before [from], until every message shown from the device was given by the
     * server again and the device has what it keeps ([wanted]).
     */
    private fun confirm(from: Long?, wanted: Deferred<Boolean?>?) {
        val kept = kept ?: return
        confirming?.cancel()
        confirming = scope.launch {
            var before = from
            var wants = wanted?.await() == true
            while (wants || unconfirmed.isNotEmpty()) {
                val at = before ?: return@launch
                val page = api.threadsMessages(botId = target.botId, groupId = target.groupId, before = at).getOrNull() ?: return@launch
                confirmed(at, page)
                if (wants) wants = kept.loadedOlder(at, page).await() == true
                before = page.olderCursor
                if (unconfirmed.isEmpty()) delay(CONFIRM_PAUSE_MILLIS)
            }
        }
    }

    /** The server's [page] of the messages before [before] takes the place of what the device had of them. */
    private fun confirmed(before: Long, page: ThreadsMessagesResponse) {
        val shown = state.value.messages
        val loaded = page.messages.map { it.toChatMessage() }
        // Further back than its first message when the server left out some it does not show.
        val from = minOf(loaded.firstOrNull()?.seq ?: before, page.olderCursor ?: Long.MAX_VALUE)
        val ids = loaded.mapTo(HashSet()) { it.id }
        val gone = shown.filter { it.id in unconfirmed && it.id !in ids && it.seq < before && (it.seq >= from || page.olderCursor == null) }.mapTo(HashSet()) { it.id }
        val oldest = shown.filter { it.delivery == Delivery.SENT && it.id !in gone }.minOfOrNull { it.seq } ?: before
        unconfirmed -= ids
        unconfirmed -= gone
        // Those before the oldest shown wait until they are asked for.
        mutableState.update { s -> s.copy(messages = merge(loaded.filter { it.seq >= oldest }, s.messages.filter { it.id !in gone }, keepOlderThan = null)) }
        if (from <= oldest || page.olderCursor == null) {
            olderCursor = oldest.takeIf { page.olderCursor != null || from < oldest }
            mutableState.update { it.copy(hasOlder = olderCursor != null) }
        }
    }

    /** Tells the device how the chat looks besides its messages, when that has changed. */
    private fun keepLook() {
        if (kept == null || cursor == null) return
        val look = lookOf(state.value)
        if (look == keptLook) return
        if (keptLook != null) kept.looks(look)
        keptLook = look
    }

    private fun loadSoon() {
        if (again?.isActive == true) return
        again = scope.launch {
            delay(retryMillis)
            again = null
            load()
        }
    }

    /**
     * Loads the newest page again, keeping messages still being sent. [userInitiated] marks a load
     * the person asked for (Try now): a live connection that dropped then tries again at once
     * instead of after its wait.
     */
    suspend fun load(userInitiated: Boolean = false) = loadLock.withLock {
        if (userInitiated) {
            wake.tryEmit(Unit)
            mutableState.update { it.copy(trying = it.offline) }
        }
        val loaded = answered { api.threadsGet(botId = target.botId, groupId = target.groupId) }
        if (userInitiated) mutableState.update { it.copy(trying = false) }
        when (val result = loaded) {
            is Nadi2Result.Success -> {
                val thread = result.value
                if (cursor == null || thread.cursor > cursor!!) cursor = thread.cursor
                threadId = thread.threadId
                val (atWork, stored) = thread.messages.partition { LiveHelper.isLive(it.id) }
                val (live, saved) = stored.partition { LiveRow.isLive(it.id) }
                val loaded = saved.map { it.toChatMessage() }
                val newest = loaded.maxOfOrNull { it.seq } ?: -1
                val liveHelpers = atWork.mapNotNull { row -> (row.blocks.firstOrNull() as? JsonObject)?.let { LiveHelper.of(it, row.runId, row.botId, row.createdAt, row.seq, newest) } }
                val liveRows = live.associate { it.id to LiveRow(it.blocks, it.seq) }
                val waits = waitsOf(loaded, thread)
                // One that ended while the events were read stays ended.
                val active = thread.activeRuns.orEmpty().filter { it.status in ACTIVE && it.id !in endedRuns }
                val first = loaded.firstOrNull()?.seq
                val fromDevice = state.value.messages.filter { m -> m.id in unconfirmed && loaded.none { it.id == m.id } }
                val pageFrom = thread.olderCursor?.let { minOf(it, first ?: Long.MIN_VALUE) }
                val (older, deleted) = fromDevice.partition { pageFrom != null && it.seq < pageFrom }
                val gone = deleted.mapTo(HashSet()) { it.id }
                loadedUpTo = maxOf(loadedUpTo, thread.cursor)
                thread.activeRuns.orEmpty().forEach { runsHeard.told(it.id, thread.cursor, standOf(it.status)) }
                loaded.forEach { m -> m.runId?.let { runsHeard.told(it, thread.cursor) } }
                if (older.isNotEmpty()) olderCursor = older.minOf { it.seq } else if (!readsBackFrom(thread.messages.firstOrNull()?.seq)) olderCursor = thread.olderCursor
                mutableState.update { s ->
                    val known = s.messages.mapTo(HashSet()) { it.id }.apply { removeAll(unconfirmed) }
                    // One the stream told of since is ahead of this answer; any other the server left out is over.
                    val told = liveHelpers.mapTo(HashSet()) { it.message.id }
                    s.copy(
                        helpers = liveHelpers.fold(s.helpers.filter { it.message.id in told || it.heardSeq > thread.cursor }) { all, next -> all.with(next) }.without(loaded),
                        messages = sortForShow(
                            merge(loaded, s.messages, keepOlderThan = first).filter { it.id !in gone }.map { m ->
                                val placed = waits[m.id]?.let { m.waited(it, known = m.id in known, s.messages) } ?: m
                                if (placed.queued && placed.delivery == Delivery.SENT && active.none { it.id in placed.sentDuring }) placed.copy(queued = false) else placed
                            },
                        ),
                        loading = false,
                        opening = false,
                        hasOlder = olderCursor != null,
                        error = null,
                        members = thread.members.orEmpty().map { ChatMember(it.botId, it.name, it.color, isLogoAvatarSet(it.avatarSet)) },
                        runs = active.map { run ->
                            caughtUp(s.runs.firstOrNull { it.runId == run.id }, LiveRun(run.id, run.botId), liveRows[LiveRow.idOf(run.id)], loaded, thread.cursor)
                                .copy(waiting = run.status in WAITING, userId = run.userId, queued = run.status in QUEUED, routineName = run.routineName.takeIf { run.trigger == ROUTINE })
                        },
                        failures = thread.run?.takeIf { it.status == "failed" }
                            ?.let { listOf(RunFailure(it.id, it.botId, it.error ?: FAILED_REPLY, it.retryable == true)) }
                            .orEmpty(),
                        stopping = s.stopping && active.isNotEmpty(),
                        runTriggers = s.runTriggers + (listOfNotNull(thread.run?.let { it.id to it.trigger }) + thread.activeRuns.orEmpty().map { it.id to it.trigger }),
                    )
                }
                unconfirmed -= gone
                unconfirmed -= loaded.mapTo(HashSet()) { it.id }
                notice.requestAnswered()
                confirm(thread.olderCursor, kept?.loaded(thread))
                keptLook = null
                keepLook()
                if (state.value.olderWaits) scope.launch { loadOlder() }
                sendUnsent()
                learnUser()
                if (!readOnly) markRead()
            }
            is Nadi2Result.Failure -> failed(result.error)
        }
    }

    /**
     * Whether the messages shown go further back than a newest page starting at [first], with none
     * missing between the two: the next older page is then still the one before the oldest shown.
     */
    private fun readsBackFrom(first: Long?): Boolean {
        val shown = state.value.messages.filter { it.delivery == Delivery.SENT && it.id !in unconfirmed }
        if (first == null || shown.isEmpty()) return false
        return shown.minOf { it.seq } < first && shown.maxOf { it.seq } >= first - 1
    }

    /**
     * How the messages of yours in [loaded] that went to a bot already at work fared, by message
     * id. The messages do not say whether the bot has taken one, but the chat's events do, so the
     * newest of those are read again, and only when there is such a message to place.
     */
    private suspend fun waitsOf(loaded: List<ChatMessage>, thread: ThreadsGetResponse): Map<String, MessageWait> {
        if (readOnly) return emptyMap()
        val shown = state.value.messages.filter { it.id !in unconfirmed }.associateBy { it.id }
        val answers = loaded.flatMapTo(HashSet()) { it.blocks.answerMessageIds }
        val active = thread.activeRuns.orEmpty().mapTo(HashSet()) { it.id }
        val named = HashSet<String>()
        // The first message of a run most often started it, but a run can be older than that: only the events tell.
        val (first, later) = loaded.filter { it.role == MessageRole.USER && it.runId != null && it.id !in answers }.partition { named.add(it.runId!!) }
        val open = first.filter { m -> shown[m.id].let { it == null || it.queued || it.belowId != null } } + later.filter { shown[it.id]?.queued != false }
        val from = open.filter { m -> m in later || m.runId in active || m.id in shown }.minOfOrNull { it.seq } ?: return emptyMap()
        val events = ArrayList<ThreadsSubscribeEvent>()
        withTimeoutOrNull(EVENTS_WAIT_MILLIS) {
            api.threadsSubscribe(maxOf(-1, thread.cursor - EVENTS_READ), target.botId, target.groupId)
                .catch { if (it is CancellationException) throw it }
                .firstOrNull { item ->
                    val event = (item as? SseItem.Event)?.value ?: return@firstOrNull false
                    events += event
                    event.seq >= thread.cursor
                }
        }
        // No message starts a new bot's introduction, also when one was sent before that began.
        val triggers = state.value.runTriggers.toList() + thread.activeRuns.orEmpty().map { it.id to it.trigger } + events.filter { it.type == "run.started" }.map { it.runId to it.payload.string("trigger") }
        val introductions = triggers.mapNotNull { (id, trigger) -> id.takeIf { trigger == INTRODUCTION } }
        return open.filter { it.seq >= from }.mapNotNull { m ->
            val earlier = loaded.filter { it.seq < m.seq }.mapNotNullTo(introductions.toHashSet()) { it.runId }
            MessageWait.of(m, events, earlier)?.let { m.id to it }
        }.toMap()
    }

    /**
     * With what the events say of its [wait]. One already [shown] can have been taken since they were
     * read, so it is never put back in the queue. It leaves its place under a message that answers it.
     */
    private fun ChatMessage.waited(wait: MessageWait, known: Boolean, shown: List<ChatMessage>): ChatMessage {
        val taken = wait.during.filterTo(HashSet()) { seq < (takenBefore[it] ?: 0) }
        val read = readBy + wait.readBy + taken
        val during = sentDuring - read + (wait.during - taken)
        return copy(
            queued = (queued || !known) && !wait.taken && taken.isEmpty() && during.any { it !in wait.ended && it !in endedRuns },
            sentDuring = during,
            readBy = read,
            belowId = wait.belowId ?: belowId?.takeIf { id -> shown.none { it.id == id && it.runId in wait.readBy } },
        )
    }

    /** In a shared space a card may wait for someone else; `GET /me` says who is asking. */
    private suspend fun learnUser() {
        val s = state.value
        if (s.userId != null || s.runs.none { it.userId != null } || s.messages.none { it.hasOpenCard }) return
        val me = api.me().getOrNull()?.userId ?: return
        mutableState.update { it.copy(userId = me) }
    }

    /**
     * Makes sure [messageId] is loaded, reading older pages until it is, at most [maxPages] of
     * them. Returns false when the chat no longer has it.
     */
    suspend fun reveal(messageId: String, maxPages: Int = 25): Boolean {
        repeat(maxPages) {
            if (state.value.messages.any { it.id == messageId }) return true
            if (!state.value.hasOlder) return false
            val before = olderCursor
            loadOlder()
            // A page that did not load (offline) ends the search.
            if (olderCursor == before) return state.value.messages.any { it.id == messageId }
        }
        return state.value.messages.any { it.id == messageId }
    }

    /**
     * Loads the page before the oldest message shown. Without a network the state says
     * [ThreadState.olderWaits], and the page loads once the chat has loaded again.
     */
    suspend fun loadOlder() {
        val before = olderCursor ?: return
        if (state.value.loadingOlder) return
        mutableState.update { it.copy(loadingOlder = true) }
        try {
            if (showKeptOlder(before)) return
            mutableState.update { it.copy(olderWaits = it.olderWaits || it.offline) }
            when (val result = answered { api.threadsMessages(botId = target.botId, groupId = target.groupId, before = before) }) {
                is Nadi2Result.Success -> {
                    // Cleared meanwhile: these messages are gone.
                    if (olderCursor == null) return
                    olderCursor = result.value.olderCursor
                    val older = result.value.messages.map { it.toChatMessage() }
                    mutableState.update { s ->
                        s.copy(messages = merge(older, s.messages, keepOlderThan = null), olderWaits = false, hasOlder = result.value.olderCursor != null)
                    }
                }
                is Nadi2Result.Failure -> {
                    mutableState.update { it.copy(olderWaits = result.error is Nadi2Error.Network) }
                    failed(result.error, quiet = true)
                }
            }
        } finally {
            // Also when the screen that asked is gone, or nothing older would load again.
            mutableState.update { it.copy(loadingOlder = false) }
        }
    }

    /** The same from the device, at once and without a network. Answers whether it had any; the server's copies then take their place. */
    private suspend fun showKeptOlder(before: Long): Boolean {
        val page = kept?.older(before) ?: return false
        // Cleared meanwhile, or gone on from elsewhere.
        if (olderCursor != before) return true
        val known = state.value.messages.mapTo(HashSet()) { it.id }
        val older = page.messages.filter { it.id !in known }
        if (older.isEmpty()) return false
        older.mapTo(unconfirmed) { it.id }
        olderCursor = older.first().seq.takeIf { page.older }
        mutableState.update { s -> s.copy(messages = merge(older, s.messages, keepOlderThan = null), hasOlder = page.older) }
        // One that is reading back already comes to these too.
        if (cursor != null && confirming?.isActive != true) confirm(before, null)
        return true
    }

    /**
     * What a bot of this chat and [peerBotId] said to each other, to read on its own. It takes the whole
     * chat, with other bots' runs, whatever this store has loaded.
     */
    fun peerChat(botId: String?, peerBotId: String): PeerChat = PeerChat(botId, peerBotId) { before ->
        val page = api.threadsMessages(botId = target.botId, groupId = target.groupId, before = before, includePeerRuns = true)
        if (page is Nadi2Result.Failure && page.error is Nadi2Error.Unauthorized) onSessionRefused()
        page.map { result -> PeerHistoryPage(result.messages.map { it.toChatMessage() }, result.olderCursor) }
    }

    private suspend fun follow(from: Long) {
        var connectedBefore = false
        var trying: Job? = null
        api.threadUpdates(from, target.botId, target.groupId, wake = wake).collect { update ->
            trying?.cancel()
            when (update) {
                LiveUpdate.Connected -> {
                    mutableState.update { it.copy(live = true, trying = false) }
                    notice.connected()
                    sendUnsent()
                    if (connectedBefore || notice.failed) scope.launch { load() }
                    if (connectedBefore) {
                        scope.launch { learnMissed() }
                    } else {
                        missedUpTo = from
                    }
                    connectedBefore = true
                }
                is LiveUpdate.Event -> apply(update.value)
                is LiveUpdate.Reconnecting -> {
                    missedUpTo = Long.MAX_VALUE
                    mutableState.update { it.copy(live = false, trying = false) }
                    notice.connectionDropped()
                    trying = scope.launch {
                        delay(update.delayMillis)
                        mutableState.update { it.copy(trying = true) }
                    }
                }
                is LiveUpdate.Stopped -> {
                    mutableState.update { it.copy(live = false) }
                    onSessionRefused()
                }
            }
        }
    }

    /**
     * A saved reply's run ends at once. One that is still going a moment later saved a message on
     * its way, and shows as at work again also when nothing more is heard from it.
     */
    private fun settleSaved() {
        settling?.cancel()
        settling = scope.launch {
            delay(SAVED_ENDS_MILLIS)
            mutableState.update { s -> s.copy(runs = s.runs.map { if (it.justSaved) it.copy(justSaved = false) else it }) }
        }
    }

    /** After a reconnect the stream first tells what was missed, which is old news: finds out where the new begins. */
    private suspend fun learnMissed() {
        val head = api.threadsHead(target.botId, target.groupId).getOrNull()
        if (head != null) {
            missedUpTo = head.cursor
            if (finishedMeanwhile.any { it > missedUpTo }) mutableDone.tryEmit(Unit)
        }
        finishedMeanwhile.clear()
    }

    /** The transcript of a meeting is shown as the chat has it, not as [event] does (see [MeetingTranscript.marked]). */
    private suspend fun readTranscript(event: ThreadsSubscribeEvent) {
        val id = event.payload.string("messageId") ?: event.id
        val before = event.payload.long("seq")?.plus(1)
        val page = answered { api.threadsMessages(botId = target.botId, groupId = target.groupId, before = before) }
        val blocks = page.getOrNull()?.messages?.firstOrNull { it.id == id }?.let { (Nadi2Json.encodeToJsonElement(it) as JsonObject)["blocks"] as? JsonArray }
        // The whole chat has it too, and is read again when the connection is back.
        if (blocks == null) load() else apply(event.copy(payload = JsonObject(event.payload + ("blocks" to blocks))))
    }

    /** Applies one live event to the state. Internal so tests can feed events directly. */
    internal fun apply(event: ThreadsSubscribeEvent) {
        val payload = event.payload
        if (event.type == "thread.message.created" && MeetingTranscript.marked(payload)) {
            scope.launch { readTranscript(event) }
            return
        }
        val sentTo = if (event.seq > loadedUpTo) runsHeard.sentTo(event) else null
        runsHeard.hear(event)
        when (event.type) {
            "thread.message.created" -> {
                val id = payload.string("messageId") ?: event.id
                val message = ChatMessage.from(
                    id = id,
                    seq = payload.long("seq") ?: state.value.messages.firstOrNull { it.id == id }?.seq ?: nextSeq(),
                    role = payload.string("role") ?: "system",
                    blocks = ChatMessage.blocksOf(payload),
                    createdAt = event.createdAt,
                    botId = event.botId.takeIf { payload.string("role") == "bot" },
                    authorName = (payload["author"] as? JsonObject)?.string("name"),
                    authorId = (payload["author"] as? JsonObject)?.string("id"),
                    runId = event.runId,
                    replyToMessageId = payload.string("replyToMessageId"),
                    replyQuote = payload.string("replyQuote"),
                    quotes = (payload["replyQuotes"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { q ->
                        q.string("quote")?.let { QuotedPassage(q.string("messageId").orEmpty(), it, q.string("comment")) }
                    },
                    preview = (payload["replyPreview"] as? JsonObject)?.let { ChatMessage.previewLine(it.string("text"), (it["attachment"] as? JsonObject)?.string("name"), it.bool("page")) },
                )
                mutableState.update { s ->
                    val stored = s.messages.any { it.id == id }
                    s.copy(
                        messages = upsert(s.messages, message).let { all ->
                            when {
                                // The bot wrote this without having read what waits for it.
                                message.role == MessageRole.BOT -> sortForShow(all.map { m -> if (event.runId in m.sentDuring && !m.answeredIn(all)) m.copy(belowId = id) else m })
                                sentTo == null || stored -> all
                                else -> all.map { if (it.id == id) it.wentTo(sentTo) else it }
                            }
                        },
                        // The bot's message replaces what streamed in so far for its run.
                        runs = s.runs.map { if (it.runId == event.runId && message.role == MessageRole.BOT && !message.isMidTurnCard) it.saved(withSteps = message.hasSteps) else it },
                        helpers = s.helpers.without(listOf(message)),
                        failures = if (message.role == MessageRole.USER) emptyList() else s.failures,
                    )
                }
                kept?.happened(event, message.seq)
                if (state.value.runs.any { it.justSaved }) settleSaved()
                if (message.role == MessageRole.BOT) scheduleRead()
                if (message.replyToMessageId != null && state.value.pendingReactions.isNotEmpty()) settleReactions()
                if (message.hasOpenCard && state.value.userId == null) scope.launch { learnUser() }
            }
            "thread.message.updated" -> {
                val id = payload.string("messageId") ?: return
                val blocks = ChatMessage.blocksOf(payload)
                val parts = blocks.mapNotNull(ChatMessage::partOf)
                val facts = BlockFacts.of(blocks)
                mutableState.update { s ->
                    s.copy(messages = s.messages.map { if (it.id == id) it.copy(parts = parts, blocks = facts) else it })
                }
                kept?.happened(event, null)
            }
            "run.started", "run.waiting_input", "computer.takeover.requested" -> {
                val runId = event.runId ?: return
                val waiting = event.type != "run.started"
                mutableState.update { s ->
                    val run = s.runs.firstOrNull { it.runId == runId } ?: LiveRun(runId, event.botId)
                    val trigger = payload.string("trigger")
                    val next = run.copy(
                        botId = run.botId ?: event.botId,
                        waiting = waiting,
                        userId = payload.string("userId") ?: run.userId,
                        queued = false,
                        routineName = if (trigger == null) run.routineName else payload.string("routineName").takeIf { trigger == ROUTINE },
                        justSaved = false,
                    ).let {
                        when {
                            // What it was doing ends when it stops for an answer.
                            waiting -> it.copy(activity = null, wait = null, heardSeq = -1, textAtStep = it.text.length, stepWaits = false)
                            // The wait for the usage limit is over.
                            it.wait is ModelWait.Quota -> it.copy(activity = null, wait = null).heard(it.heardSeq)
                            else -> it
                        }
                    }
                    s.copy(
                        messages = if (waiting) s.messages.map { it.helpersStopped(runId) } else s.messages,
                        helpers = if (waiting) s.helpers.settled(runId) else s.helpers,
                        runs = if (s.runs.any { it.runId == runId }) s.runs.map { if (it.runId == runId) next else it } else s.runs + next,
                        failures = s.failures.filter { it.runId != runId },
                        runTriggers = trigger?.let { s.runTriggers + (runId to it) } ?: s.runTriggers,
                    )
                }
                if (waiting && state.value.userId == null) scope.launch { learnUser() }
            }
            "thread.progress" -> {
                val runId = event.runId ?: return
                mutableState.update { s ->
                    val run = s.runs.firstOrNull { it.runId == runId } ?: LiveRun(runId, event.botId)
                    val next = progressed(run, payload).copy(waiting = false, justSaved = false).heard(event.seq, thinking = payload.string("thinkingDelta") != null)
                    s.copy(runs = if (s.runs.any { it.runId == runId }) s.runs.map { if (it.runId == runId) next else it } else s.runs + next)
                }
            }
            "thread.subagent" -> mutableState.update { s ->
                val next = LiveHelper.of(event, afterSeq = s.messages.filter { it.delivery == Delivery.SENT }.maxOfOrNull { it.seq } ?: -1) ?: return@update s
                // Its card is saved already: this is old news, told again after a reconnect.
                s.copy(helpers = s.helpers.with(next).without(s.messages))
            }
            "agent.tool.called" -> {
                val runId = event.runId ?: return
                val name = payload.string("name").orEmpty()
                mutableState.update { s ->
                    val run = s.runs.firstOrNull { it.runId == runId } ?: LiveRun(runId, event.botId)
                    if (runId in endedRuns) return@update s
                    val at = if (isStep(name)) run.wentOnToStep() else run
                    // A load can have counted the call already. The text around it still comes in order.
                    val next = if (event.seq <= run.stepsSeq) at else at.copy(calls = run.calls.called(name, payload.string("executionId")), stepsSeq = event.seq).heard(event.seq)
                    s.copy(runs = if (s.runs.any { it.runId == runId }) s.runs.map { if (it.runId == runId) next else it } else s.runs + next)
                }
            }
            "agent.tool.completed" -> {
                val runId = event.runId ?: return
                val id = payload.string("executionId") ?: return
                val failed = when (payload.string("outcome")) {
                    "succeeded" -> false
                    "error" -> true
                    // "paused": the call waits for an answer and has not ended.
                    else -> return
                }
                // Not checked against stepsSeq: a load can be ahead of the stream, and has no results.
                mutableState.update { s ->
                    if (runId in endedRuns) return@update s
                    val run = s.runs.firstOrNull { it.runId == runId } ?: LiveRun(runId, event.botId)
                    val next = run.copy(calls = run.calls.ended(payload.string("name").orEmpty(), id, failed), justSaved = false)
                    s.copy(runs = if (s.runs.any { it.runId == runId }) s.runs.map { if (it.runId == runId) next else it } else s.runs + next)
                }
            }
            "run.steering.claimed" -> {
                // The bot took what was sent while it worked, up to this place in the chat.
                val before = payload.long("nextMessageSeq") ?: return
                val runId = event.runId ?: return
                takenBefore[runId] = maxOf(before, takenBefore[runId] ?: 0)
                mutableState.update { s ->
                    s.copy(messages = s.messages.map { if (runId in it.sentDuring && it.seq < before) it.copy(queued = false, sentDuring = it.sentDuring - runId, readBy = it.readBy + runId) else it })
                }
            }
            "run.completed", "run.cancelled", "run.failed" -> {
                val runId = event.runId ?: return
                if (endedRuns.add(runId) && event.type == "run.completed") {
                    if (event.seq > missedUpTo) mutableDone.tryEmit(Unit) else if (missedUpTo == Long.MAX_VALUE) finishedMeanwhile += event.seq
                }
                mutableState.update { s ->
                    val ended = s.runs.firstOrNull { it.runId == runId }
                    val runs = s.runs.filter { it.runId != runId }
                    val failure = if (event.type == "run.failed") {
                        RunFailure(
                            runId,
                            ended?.botId ?: event.botId,
                            payload.string("error")?.takeIf { it.isNotBlank() } ?: FAILED_REPLY,
                            // The server takes a retry only for a failure it marked retryable.
                            (payload["retryable"] as? JsonPrimitive)?.booleanOrNull == true,
                        )
                    } else {
                        null
                    }
                    s.copy(
                        messages = s.messages.map { m -> if (m.queued && runId in m.sentDuring && runs.none { it.runId in m.sentDuring }) m.copy(queued = false) else m.helpersStopped(runId) },
                        helpers = s.helpers.settled(runId),
                        runs = runs,
                        failures = s.failures.filter { it.runId != runId } + listOfNotNull(failure),
                        stopping = s.stopping && runs.isNotEmpty(),
                    )
                }
            }
            "thread.message.reaction" -> {
                // A reaction taken back: its message goes.
                if ((payload["removed"] as? JsonPrimitive)?.booleanOrNull != true) return
                val id = payload.string("messageId") ?: return
                mutableState.update { s -> s.copy(messages = s.messages.filter { it.id != id }) }
                kept?.happened(event, null)
                settleReactions()
            }
            "thread.cleared" -> {
                mutableState.update { it.copy(messages = it.messages.filter { m -> m.delivery != Delivery.SENT }, helpers = emptyList(), hasOlder = false, olderWaits = false) }
                olderCursor = null
                confirming?.cancel()
                unconfirmed.clear()
                kept?.happened(event, null)
            }
        }
        cursor = maxOf(cursor ?: event.seq, event.seq)
        keepLook()
    }

    /**
     * Sends [text] as your message, with the composer's [files]. It shows at once as being sent;
     * the server's copy replaces it when it arrives. While a bot works it is queued until the bot
     * takes it, between two steps of its turn or after it. Files still uploading are waited for, and
     * a failed one is tried once more. [connectionIds] are the connections the message names with
     * `@`, and [quotes] the passages it answers one by one, in place of [reply]. Returns false when there is
     * neither text, a file nor a quote.
     */
    fun send(text: String, reply: ReplyQuote? = null, connectionIds: List<String> = emptyList(), quotes: List<QuotedPassage> = emptyList()): Boolean =
        send(text, reply, connectionIds, quotes, withFiles = true)

    /** Has the bot sum up the chat so far. What is in the composer stays there. */
    fun compact() {
        send(COMPACT_COMMAND, null, emptyList(), emptyList(), withFiles = false)
    }

    private fun send(text: String, reply: ReplyQuote?, connectionIds: List<String>, quotes: List<QuotedPassage>, withFiles: Boolean): Boolean {
        // What the person wrote on the pictures they marked goes under what they wrote here.
        val notes = if (withFiles) files?.notes().orEmpty() else ""
        val body = listOf(text.trim(), notes).filter { it.isNotEmpty() }.joinToString("\n\n")
        val attached = if (!withFiles || files?.state?.value?.files.isNullOrEmpty()) emptyList() else files!!.take()
        if (body.isEmpty() && attached.isEmpty() && quotes.isEmpty()) return false
        val nonce = secureRandomBytes(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        val toHelper = chat != null && quotes.isEmpty() && reply != null && isRunningHelper(reply.messageId)
        val busy = if (toHelper) emptySet() else busyRuns()
        val message = ChatMessage(
            id = "local-$nonce",
            seq = Long.MAX_VALUE,
            role = MessageRole.USER,
            parts = attached.map { file ->
                if (file.image) MessagePart.Image("", file.name, file.mimeType) else MessagePart.File("", file.name, file.mimeType, file.size)
            } + listOfNotNull(body.takeIf { it.isNotEmpty() }?.let { MessagePart.Text(it) }),
            createdAt = Clock.System.now(),
            delivery = Delivery.SENDING,
            clientNonce = nonce,
            reply = reply.takeIf { quotes.isEmpty() },
            quotes = quotes,
            sentDuring = busy,
            queued = busy.isNotEmpty(),
        )
        if (attached.isNotEmpty()) outgoingFiles[message.id] = attached
        if (connectionIds.isNotEmpty()) outgoingConnections[message.id] = connectionIds
        if (toHelper) toHelpers += message.id
        caughtUp()
        // After the messages that wait for the server, if any do.
        val behind = lineJob?.isActive == true || state.value.messages.any { it.unreached }
        mutableState.update { it.copy(messages = it.messages + message, notice = null) }
        if (behind) lineUp(message.id) else scope.launch { deliver(message) }
        return true
    }

    private fun isRunningHelper(messageId: String): Boolean =
        state.value.messages.any { m -> m.id == messageId && m.parts.any { it is MessagePart.Helper && it.status == HelperStatus.RUNNING } }

    private fun busyRuns(): Set<String> = state.value.runs.filter { !it.waiting }.mapTo(LinkedHashSet()) { it.runId }

    /**
     * Sends a message that could not be sent again, with the same nonce so the server keeps one copy.
     * One that did not reach the server goes with the others that wait for it, in their order.
     */
    fun resend(messageId: String) {
        val message = state.value.messages.firstOrNull { it.id == messageId && it.delivery == Delivery.FAILED } ?: return
        if (message.unreached) return sendUnsent()
        val sending = message.sentAgain()
        mutableState.update { s -> s.copy(messages = s.messages.map { if (it.id == messageId) sending else it }, notice = null) }
        scope.launch { deliver(sending) }
    }

    /**
     * Sends the messages that did not reach the server, one after the other in the order they were
     * written. Never those the server refused. Each is shown as being sent from here on, so it is
     * not taken up twice.
     */
    private fun sendUnsent() {
        // An open chat loads first, or an old message with the same words could pass for one of these.
        if (cursor == null && job?.isActive == true) return
        if (state.value.messages.any { it.unreached }) lineUp(null)
    }

    /** Puts the messages that wait for the server in the line, then [last], a new one. */
    private fun lineUp(last: String?) {
        sendAgain?.cancel()
        val waiting = state.value.messages.filter { it.unreached }.associate { it.id to it.sentAgain() }
        mutableState.update { s -> s.copy(messages = s.messages.map { waiting[it.id] ?: it }, notice = null) }
        line += waiting.keys
        if (last != null) line += last
        if (lineJob?.isActive != true) lineJob = scope.launch { sendLine() }
    }

    private suspend fun sendLine() {
        var accepted = false
        while (line.isNotEmpty()) {
            val id = line.removeFirst()
            // The server's copy may have come meanwhile: only the answer was lost.
            val message = state.value.messages.firstOrNull { it.id == id && it.beingSent } ?: continue
            when (deliver(message)) {
                Sent.ACCEPTED -> accepted = true
                Sent.REFUSED -> Unit
                Sent.UNREACHED -> {
                    val rest = line.toSet()
                    line.clear()
                    mutableState.update { s -> s.copy(messages = s.messages.map { if (it.id in rest && it.beingSent) it.notReached() else it }) }
                }
            }
        }
        // The server may have had one of them all along, with its reply finished since.
        if (accepted && job?.isActive == true) scope.launch { load() }
    }

    private fun ChatMessage.sentAgain(): ChatMessage {
        val busy = if (id in toHelpers) emptySet() else busyRuns()
        return copy(delivery = Delivery.SENDING, sendError = null, unreached = false, failedFile = null, sentDuring = busy, readBy = emptySet(), queued = busy.isNotEmpty(), belowId = null)
    }

    /** The server's word on where it went takes the place of what the app took to be so when it was sent. */
    private fun ChatMessage.wentTo(runs: SentTo): ChatMessage {
        val during = sentDuring - runs.readBy + runs.during
        return copy(sentDuring = during, readBy = readBy + runs.readBy, queued = during.any { it !in endedRuns })
    }

    /** While the live connection is up, or not wanted, nothing else would start the next try. */
    private fun sendUnsentSoon() {
        if (sendAgain?.isActive == true || !state.value.live && job?.isActive == true) return
        val pause = SEND_PAUSE.delayFor(++missed)
        sendAgain = scope.launch {
            delay(pause)
            sendAgain = null
            sendUnsent()
        }
    }

    /** Removes a message that could not be sent. */
    fun discard(messageId: String) {
        if (state.value.messages.any { it.id == messageId && it.delivery == Delivery.FAILED }) {
            outgoingFiles.remove(messageId)?.forEach { it.discard() }
            outgoingConnections.remove(messageId)
            toHelpers -= messageId
        }
        mutableState.update { s -> s.copy(messages = s.messages.filterNot { it.id == messageId && it.delivery == Delivery.FAILED }) }
    }

    private enum class Sent { ACCEPTED, REFUSED, UNREACHED }

    private suspend fun deliver(message: ChatMessage): Sent {
        val attached = outgoingFiles[message.id].orEmpty()
        val fileIds = ArrayList<String>(attached.size)
        for (file in attached) {
            when (val uploaded = file.fileId()) {
                is Nadi2Result.Success -> fileIds += uploaded.value
                is Nadi2Result.Failure -> return notSent(message, uploaded.error, file.name)
            }
        }
        val request = ThreadsSendRequest(
            botId = target.botId,
            groupId = target.groupId,
            text = message.plainText.takeIf { it.isNotBlank() },
            artifactIds = fileIds.takeIf { it.isNotEmpty() },
            mentions = outgoingConnections[message.id]?.map { id -> JsonObject(mapOf("kind" to JsonPrimitive("connector"), "id" to JsonPrimitive(id))) },
            replyToMessageId = message.reply?.messageId,
            replyQuote = message.reply?.sent,
            replyQuotes = message.quotes.mapNotNull { q -> q.sent?.let { ThreadsSendRequest.ReplyQuotesItem(q.messageId, it, q.comment?.ifBlank { null }) } }.ifEmpty { null },
            clientNonce = message.clientNonce,
        )
        val toHelper = message.id in toHelpers
        when (val result = if (toHelper) chat!!.sendToHelper(request) else api.threadsSend(request)) {
            is Nadi2Result.Success -> {
                missed = 0
                outgoingFiles.remove(message.id)?.forEach { it.discard() }
                outgoingConnections.remove(message.id)
                if (toHelper) {
                    // The helper works on, and the bot has nothing to do for it. The server's copy comes with the events.
                    toHelpers -= message.id
                    mutableState.update { s -> s.copy(messages = s.messages.map { if (it.id == message.id) it.copy(delivery = Delivery.SENT) else it }) }
                    return Sent.ACCEPTED
                }
                val runIds = result.value.runIds?.takeIf { it.isNotEmpty() } ?: listOf(result.value.runId)
                mutableDone.tryEmit(Unit)
                // Runs an earlier message had started already, even when both were sent before the first answer.
                // Not those that have taken this message since, nor those it answers. This is until its event comes, which says for sure.
                val seq = result.value.seq
                val joined = runIds.filter { id ->
                    val starter = runStarters[id]?.takeIf { it.second <= seq } ?: (message.id to seq).also { runStarters[id] = it }
                    starter.first != message.id && seq >= (takenBefore[id] ?: 0) && !runsHeard.asks(id)
                }
                mutableState.update { s ->
                    // Its copy is here already, from an earlier send whose answer was lost.
                    val here = s.messages.any { it.delivery == Delivery.SENT && it.role == MessageRole.USER && it.seq == seq }
                    s.copy(
                        messages = s.messages.filterNot { here && it.id == message.id }.map { m ->
                            if (m.id != message.id && (m.seq != seq || m.runId != null)) return@map m
                            val during = m.sentDuring + joined
                            val held = runIds.any { id -> id in during && s.runs.any { it.runId == id && !it.waiting } }
                            m.copy(acceptedSeq = seq.takeIf { m.id == message.id }, sentDuring = during, queued = held && (m.queued || joined.any { it !in m.sentDuring }))
                        },
                        // A typed answer sets the waiting reply going again.
                        runs = s.runs.map { if (it.runId in runIds) it.copy(waiting = false) else it } + runIds.filter { id -> id !in endedRuns && s.runs.none { it.runId == id } }.map { LiveRun(it, target.botId, queued = true) },
                        failures = emptyList(),
                    )
                }
            }
            is Nadi2Result.Failure -> return notSent(message, result.error, file = null)
        }
        return Sent.ACCEPTED
    }

    /** [message] was not sent: refused with a reason to show, or the server was not reached and it waits for that. */
    private suspend fun notSent(message: ChatMessage, error: Nadi2Error, file: String?): Sent {
        val unreached = error is Nadi2Error.Network
        mutableState.update { s ->
            // Taken for the server's copy of another: it is still not sent.
            val gone = unreached && s.messages.none { it.id == message.id }
            s.copy(
                messages = (if (gone) s.messages + message else s.messages).map {
                    when {
                        it.id != message.id -> it
                        unreached -> it.notReached().copy(sendError = error.takeIf { file != null }, failedFile = file)
                        else -> it.copy(delivery = Delivery.FAILED, sendError = error.takeIf { e -> file != null || e.message.isNotBlank() }, failedFile = file, queued = false)
                    }
                },
            )
        }
        if (error is Nadi2Error.Unauthorized) onSessionRefused()
        if (!unreached) return Sent.REFUSED
        sendUnsentSoon()
        return Sent.UNREACHED
    }

    /** Without a connection there is nothing to say but that it was not sent. */
    private fun ChatMessage.notReached() = copy(delivery = Delivery.FAILED, unreached = true, queued = false)

    /** Asks the server to stop the replies being written. */
    /**
     * Puts the person's [emoji] on [messageId], or takes it back when it is there: each person has
     * one of each emoji on a message. It shows at once and the server's copy takes its place.
     */
    suspend fun react(messageId: String, emoji: String) {
        val key = ReactionKey(messageId, emoji)
        val add = !state.value.hasReacted(messageId, emoji)
        mutableState.update { it.copy(pendingReactions = it.pendingReactions + (key to add), notice = null) }
        val nonce = secureRandomBytes(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        when (val result = api.threadsReact(ThreadsReactRequest(target.botId, target.groupId, messageId, emoji, nonce, active = add))) {
            is Nadi2Result.Success -> {
                mutableState.update { it.copy(pendingReactions = it.pendingReactions + (key to result.value.reacted)) }
                settleReactions()
                // The live update may never come (the stream is down): load the chat again instead.
                if (key in state.value.pendingReactions) {
                    delay(REACTION_SETTLE_MS)
                    if (key in state.value.pendingReactions) {
                        load()
                        mutableState.update { it.copy(pendingReactions = it.pendingReactions - key) }
                    }
                }
            }
            is Nadi2Result.Failure -> {
                mutableState.update { it.copy(pendingReactions = it.pendingReactions - key) }
                failed(result.error, quiet = true)
                mutableState.update { it.copy(notice = FailedAction(FailedAction.Kind.REACT, result.error)) }
            }
        }
    }

    /** Drops the reactions being sent that the messages now show as wanted. */
    private fun settleReactions() {
        mutableState.update { s ->
            if (s.pendingReactions.isEmpty() || s.userId == null) return@update s
            s.copy(
                pendingReactions = s.pendingReactions.filter { (key, add) ->
                    add != s.messages.any { it.replyToMessageId == key.messageId && it.authorId == s.userId && messageReaction(it) == key.emoji }
                },
            )
        }
    }

    /** Leaves the picture [artifactId] of the person's message [messageId] out of the model's next turns. The chat says so at once. */
    suspend fun skipImage(pictures: PictureApi, messageId: String, artifactId: String): Boolean {
        fun mark(skipped: Boolean) = mutableState.update { s ->
            s.copy(
                messages = s.messages.map { m ->
                    if (m.id != messageId) m else m.copy(parts = m.parts.map { if (it is MessagePart.Image && it.artifactId == artifactId) it.copy(skipped = skipped) else it })
                },
                notice = null,
            )
        }
        mark(true)
        return when (val result = pictures.skip(target, messageId, artifactId)) {
            is Nadi2Result.Success -> true
            is Nadi2Result.Failure -> {
                mark(false)
                failed(result.error, quiet = true)
                mutableState.update { it.copy(notice = FailedAction(FailedAction.Kind.SKIP_IMAGE, result.error)) }
                false
            }
        }
    }

    /** Stops the one helper the card [messageId] stands for; the chat's turn and other helpers go on. */
    suspend fun stopHelper(messageId: String): Boolean =
        when (val result = api.threadsStopHelper(ThreadsStopHelperRequest(target.botId, target.groupId, messageId))) {
            is Nadi2Result.Success -> true
            is Nadi2Result.Failure -> {
                failed(result.error, quiet = true)
                mutableState.update { it.copy(notice = FailedAction(FailedAction.Kind.STOP_HELPER, result.error)) }
                false
            }
        }

    suspend fun stopReplies() {
        if (!state.value.working) return
        mutableState.update { it.copy(stopping = true, notice = null) }
        when (val result = api.threadsStop(ThreadsStopRequest(botId = target.botId, groupId = target.groupId))) {
            is Nadi2Result.Success -> Unit
            is Nadi2Result.Failure -> {
                mutableState.update { it.copy(stopping = false, notice = FailedAction(FailedAction.Kind.STOP, result.error)) }
                if (result.error is Nadi2Error.Unauthorized) onSessionRefused()
            }
        }
    }

    /** Runs a failed reply again. */
    suspend fun retry(runId: String) {
        val failure = state.value.failures.firstOrNull { it.runId == runId } ?: return
        mutableState.update { s -> s.copy(failures = s.failures - failure, notice = null) }
        when (val result = api.threadsRetry(ThreadsRetryRequest(botId = target.botId, groupId = target.groupId, runId = runId))) {
            is Nadi2Result.Success -> {
                val id = result.value.runId
                // No message starts it.
                runsHeard.told(id, cursor ?: -1)
                mutableState.update { s ->
                    s.copy(runs = if (id in endedRuns || s.runs.any { it.runId == id }) s.runs else s.runs + LiveRun(id, failure.botId, queued = true))
                }
            }
            is Nadi2Result.Failure -> {
                mutableState.update { s -> s.copy(failures = s.failures + failure, notice = FailedAction(FailedAction.Kind.RETRY, result.error)) }
                if (result.error is Nadi2Error.Unauthorized) onSessionRefused()
            }
        }
    }

    /** Answers the question or request on message [messageId] with an action id, an option id or a draft. */
    suspend fun answer(messageId: String, answer: String): Boolean = sendAnswer(messageId, answer) { runId ->
        api.threadsAnswer(ThreadsAnswerRequest(target.botId, target.groupId, runId, messageId, answer))
    }

    /** Turns down a question that can be dismissed. */
    suspend fun dismiss(messageId: String): Boolean = sendAnswer(messageId, "") { runId ->
        api.threadsAnswer(ThreadsAnswerRequest(target.botId, target.groupId, runId, messageId, answer = "", dismiss = true))
    }

    /** Sends the key, password or code a card asked for. Returns whether the server took it. */
    suspend fun answerSecret(messageId: String, value: String): Boolean = sendAnswer(messageId, "", secret = true) { runId ->
        api.threadsAnswer(ThreadsAnswerRequest(target.botId, target.groupId, runId, messageId, value))
    }

    /** Sends a login, to save in the Vault or, without [remember], to use this once. Returns whether the server took it. */
    suspend fun answerLogin(messageId: String, values: List<LoginValue>, remember: Boolean): Boolean = sendAnswer(messageId, "", secret = true) { runId ->
        api.threadsAnswer(
            ThreadsAnswerRequest(
                target.botId, target.groupId, runId, messageId, answer = "",
                fields = values.map { ThreadsAnswerRequest.FieldsItem(it.label, it.value, it.hidden) },
                remember = if (remember) null else false,
            ),
        )
    }

    /** Sends a tool's form back filled in ([values]), or declines it (null). */
    suspend fun answerToolQuestion(messageId: String, values: JsonObject?) {
        val action = if (values == null) "decline" else "accept"
        sendAnswer(messageId, action) {
            api.threadsAnswerToolQuestion(ThreadsAnswerToolQuestionRequest(target.botId, target.groupId, messageId, action, values))
        }
    }

    /**
     * Answers the [MessagePart.Choice] of message [messageId] with one of its options. The server
     * marks the question and writes the bot's reply, with the apps to connect, into the chat.
     */
    suspend fun choose(messageId: String, optionId: String): Boolean = answerChoice(messageId, optionId) { api, botId -> api.chooseFocus(botId, optionId) }

    /** Closes the [MessagePart.Choice] of message [messageId] without an answer. */
    suspend fun dismissChoice(messageId: String): Boolean = answerChoice(messageId, DISMISSED_CHOICE) { api, botId -> api.dismissFocus(botId) }

    private suspend fun answerChoice(messageId: String, answer: String, send: suspend (OnboardingApi, botId: String) -> Nadi2Result<Unit>): Boolean {
        val api = onboarding ?: return false
        val botId = target.botId ?: return false
        return sendCard(messageId, answer) { send(api, botId) }
    }

    /** Sends the answer of a card a reply waits on. */
    private suspend fun sendAnswer(messageId: String, answer: String, secret: Boolean = false, send: suspend (runId: String) -> Nadi2Result<*>): Boolean {
        val runId = state.value.messages.firstOrNull { it.id == messageId }?.runId ?: return false
        return sendCard(messageId, answer, secret) { send(runId) }
    }

    /** Sends a card's answer once, then loads the chat, which shows it as the server recorded it. */
    private suspend fun sendCard(messageId: String, answer: String, secret: Boolean = false, send: suspend () -> Nadi2Result<*>): Boolean {
        if (state.value.answers[messageId]?.busy == true) return false
        caughtUp()
        mutableState.update { it.copy(answers = it.answers + (messageId to CardSend(answer)), notice = null) }
        return when (val result = send()) {
            is Nadi2Result.Success<*> -> {
                mutableDone.tryEmit(Unit)
                load()
                true
            }
            is Nadi2Result.Failure -> {
                val error = result.error
                val closed = error is Nadi2Error.Http && error.status == 409
                val why = when {
                    error is Nadi2Error.Network -> CardError.Offline
                    secret && secretError(error.message) !is CardError.Refused -> secretError(error.message)
                    closed -> CardError.Closed
                    secret -> secretError(error.message)
                    else -> CardError.Refused(error.message)
                }
                mutableState.update { it.copy(answers = it.answers + (messageId to CardSend(answer, why))) }
                if (error is Nadi2Error.Unauthorized) onSessionRefused()
                // Someone answered it elsewhere, or it ended: show how it stands now.
                if (closed) load()
                false
            }
        }
    }

    /** After the newest stored message. One still being sent has the highest number there is, and none comes after it. */
    private fun nextSeq(): Long = (state.value.messages.maxOfOrNull { if (it.seq == Long.MAX_VALUE) -1 else it.seq } ?: -1) + 1

    private fun scheduleRead() {
        readJob?.cancel()
        readJob = scope.launch {
            delay(READ_DEBOUNCE_MILLIS)
            markRead()
        }
    }

    private suspend fun markRead() {
        val answer = api.threadsMarkRead(ThreadsMarkReadRequest(botId = target.botId, groupId = target.groupId)).getOrNull() ?: return
        if (readBoundaryKnown) return
        readBoundaryKnown = true
        mutableState.update { it.copy(readUpTo = answer.unreadAfterSeq) }
    }

    /** Writing in the chat means the person has read it, so the line over the new messages goes. */
    private fun caughtUp() {
        readBoundaryKnown = true
        mutableState.update { it.copy(readUpTo = null) }
    }

    private suspend fun failed(error: Nadi2Error, quiet: Boolean = false) {
        if (error is Nadi2Error.Network) {
            notice.requestFailed()
            // With the live connection up nothing else would ask again.
            if (state.value.live) loadSoon()
        } else if (!quiet) {
            mutableState.update { it.copy(loading = false, error = error) }
            notice.requestAnswered()
        }
        if (error is Nadi2Error.Unauthorized) onSessionRefused()
    }

    internal companion object {
        const val READ_DEBOUNCE_MILLIS = 800L

        /** The pauses between tries to send while only sending fails. */
        val SEND_PAUSE = Backoff(initialMillis = 3_000)
        const val FAILED_REPLY = "The bot could not finish this reply."

        /** How long a reaction the server took waits for its live update before the chat loads again. */
        const val REACTION_SETTLE_MS = 5_000L

        /** How many of the chat's newest events a load reads to tell which messages still wait, and for how long. */
        const val EVENTS_READ = 1_000L
        const val EVENTS_WAIT_MILLIS = 1_000L

        /** How long after its message is saved a reply may take to end. */
        const val SAVED_ENDS_MILLIS = 1_000L

        /** The pause between two pages read only to make sure of what the device keeps. */
        const val CONFIRM_PAUSE_MILLIS = 400L

        /** How many runs the device remembers the start of. */
        private const val KEPT_TRIGGERS = 60

        private fun lookOf(state: ThreadState) = KeptLook(
            members = state.members.map { KeptLook.Member(it.botId, it.name, it.color, it.logoAvatar) },
            waiting = state.runs.filter { it.waiting }.map { KeptLook.Run(it.runId, it.botId, it.userId, it.routineName) },
            failures = state.failures.map { KeptLook.Failure(it.runId, it.botId, it.message, it.retryable) },
            triggers = state.runTriggers.entries.toList().takeLast(KEPT_TRIGGERS).associate { it.key to it.value },
        )

        /** How a chat nobody has open looks besides its messages. */
        fun lookOf(thread: ThreadsGetResponse) = KeptLook(
            members = thread.members.orEmpty().map { KeptLook.Member(it.botId, it.name, it.color, isLogoAvatarSet(it.avatarSet)) },
            waiting = thread.activeRuns.orEmpty().filter { it.status in WAITING }.map { run -> KeptLook.Run(run.id, run.botId, run.userId, run.routineName.takeIf { run.trigger == ROUTINE }) },
            failures = listOfNotNull(thread.run?.takeIf { it.status == "failed" }?.let { KeptLook.Failure(it.id, it.botId, it.error ?: FAILED_REPLY, it.retryable == true) }),
            triggers = (listOfNotNull(thread.run?.let { it.id to it.trigger }) + thread.activeRuns.orEmpty().map { it.id to it.trigger }).toMap(),
        )

        /** Stopped until the person answers, or does something at the bot's computer. */
        val WAITING = setOf("waiting_input", "waiting_takeover")

        private fun standOf(status: String) = when (status) {
            "waiting_input" -> RunsHeard.Stand.ASKS
            "waiting_takeover" -> RunsHeard.Stand.HANDED_OVER
            else -> RunsHeard.Stand.AT_WORK
        }

        private val ChatMessage.hasOpenCard: Boolean
            get() = parts.any { (it is MessagePart.Ask && !it.answered) || (it is MessagePart.Secret && !it.answered) || (it is MessagePart.ToolQuestion && it.status == ToolQuestionStatus.PENDING) || (it is MessagePart.Computer && it.request == ComputerRequest.WAITING) }

        /** A card a tool posts while the reply is still written: the reply goes on under it. */
        private val ChatMessage.isMidTurnCard: Boolean get() = blocks.kinds.isNotEmpty() && blocks.kinds.all { it == "products" || it == "feedback_receipt" }

        private val ChatMessage.hasSteps: Boolean get() = parts.any { it is MessagePart.Steps }

        /**
         * A reply being written after a load: [known] is what the app showed, [row] what the
         * server holds of it at [cursor]. Text is taken only for a reply the app just learned of,
         * as the live connection carries on with the rest. The longer list of steps wins, since
         * either side can be ahead.
         */
        private fun caughtUp(known: LiveRun?, fresh: LiveRun, row: LiveRow?, loaded: List<ChatMessage>, cursor: Long): LiveRun {
            val run = (known ?: fresh.copy(text = row?.text.orEmpty(), activity = row?.activity, wait = row?.wait, textAtStep = row?.textAtStep ?: 0, stepWaits = row?.stepWaits == true)).let { it.copy(heardSeq = maxOf(it.heardSeq, row?.seq ?: -1)) }
            return when {
                row != null && row.calls.size >= run.calls.calls.size -> run.copy(calls = run.calls.caughtUp(row.calls), stepsSeq = maxOf(run.stepsSeq, cursor))
                // The reply is saved with its steps; the run only has to end.
                row == null && loaded.any { it.runId == run.runId && it.hasSteps } -> run.copy(calls = LiveCalls())
                else -> run
            }
        }

        /** Run statuses that mean a bot is still on it. */
        private val ACTIVE = setOf("queued", "leased", "running", "waiting_input", "waiting_takeover")

        /** Those of them the server has not started yet. */
        private val QUEUED = setOf("queued", "leased")

        /** What starts a routine's runs. */
        private const val ROUTINE = "routine"

        /** What starts a new bot's introduction. */
        private const val INTRODUCTION = "created"

        /** Told of by the event [seq]. A run with nothing to show for it, not even that it is [thinking], was not. */
        private fun LiveRun.heard(seq: Long, thinking: Boolean = false): LiveRun =
            copy(heardSeq = if (thinking || text.isNotEmpty() || activity != null || steps.isNotEmpty()) maxOf(heardSeq, seq) else -1)

        /** After the bot's message that replaces what streamed in, [withSteps] when it holds the steps too. */
        private fun LiveRun.saved(withSteps: Boolean): LiveRun {
            val calls = if (withSteps) LiveCalls() else calls
            return copy(
                text = "", activity = null, wait = null, calls = calls, heardSeq = if (calls.steps.isEmpty()) -1 else heardSeq,
                textAtStep = 0, stepWaits = false, justSaved = composing || justSaved,
            )
        }

        /**
         * One `thread.progress` payload applied to a run: `delta` appends to the reply, `text` with
         * `streaming` replaces it, `reset` clears it first, and text with `activity` (or without
         * `streaming`) says what the bot is doing, or why its model request waits.
         */
        fun progressed(run: LiveRun, payload: JsonObject): LiveRun {
            val text = payload.string("text")
            val delta = payload.string("delta")
            val streaming = payload.bool("streaming")
            val activity = payload.bool("activity")
            val base = if (payload.bool("reset")) run.copy(text = "", activity = null, wait = null, textAtStep = 0, stepWaits = false) else run
            return when {
                delta != null -> base.wrote(base.text + delta)
                text != null && streaming && !activity -> base.wrote(text)
                text != null -> base.copy(activity = text.takeIf { it.isNotBlank() }, wait = if (activity && text.isNotBlank()) modelWait(payload) else null)
                else -> base
            }
        }

        /**
         * Puts [incoming] in [current]: a message with the same id is replaced; your own message
         * still being sent is replaced by the server's copy with the same text. Sorted by seq.
         */
        fun upsert(current: List<ChatMessage>, incoming: ChatMessage): List<ChatMessage> {
            val pendingMatch = if (incoming.role != MessageRole.USER || current.any { it.id == incoming.id }) -1 else {
                val same = current.withIndex().filter { (_, m) -> m.lacksCopy && sameMessage(m, incoming) }
                (current.withIndex().firstOrNull { (_, m) -> m.acceptedSeq == incoming.seq } ?: same.firstOrNull { it.value.acceptedSeq == null } ?: same.firstOrNull())?.index ?: -1
            }
            val known = current.firstOrNull { it.id == incoming.id } ?: current.getOrNull(pendingMatch)
            val without = current.filterIndexed { i, m -> m.id != incoming.id && i != pendingMatch }
            return sortForShow(without + (known?.let { incoming.placedAs(it) } ?: incoming))
        }

        /**
         * Merges a loaded page into what is shown: loaded messages win, shown messages the page
         * does not cover stay (older pages, newer live ones, and messages being sent).
         */
        fun merge(loaded: List<ChatMessage>, shown: List<ChatMessage>, keepOlderThan: Long?): List<ChatMessage> {
            val ids = loaded.mapTo(HashSet()) { it.id }
            val newest = loaded.lastOrNull()?.seq ?: -1
            // Only a message newer than those shown can be the copy of one that is not known to be there.
            val known = shown.filter { it.delivery == Delivery.SENT }.maxOfOrNull { it.seq }
            val loadedMine = loaded.filter { it.role == MessageRole.USER && it.seq > (known ?: -1) }.toMutableList()
            val copies = shown.filter { it.id in ids }.associateByTo(HashMap()) { it.id }
            val kept = shown.filter { m ->
                when {
                    m.id in ids -> false
                    m.acceptedSeq != null -> {
                        loaded.firstOrNull { it.seq == m.acceptedSeq }?.let { copies.getOrPut(it.id) { m } }
                        newest < m.acceptedSeq
                    }
                    // With nothing shown yet, an old message with the same words could pass for one that failed.
                    m.lacksCopy && (known != null || m.delivery == Delivery.SENDING) ->
                        loadedMine.firstOrNull { sameMessage(m, it) }?.let { copies[it.id] = m; loadedMine.remove(it) } != true
                    m.delivery == Delivery.FAILED -> true
                    keepOlderThan == null -> true
                    else -> m.seq < keepOlderThan || m.seq > (loaded.lastOrNull()?.seq ?: Long.MAX_VALUE)
                }
            }
            return sortForShow(loaded.map { m -> copies[m.id]?.let { m.placedAs(it) } ?: m } + kept)
        }

        /** The server's copy of [shown], keeping what only the app knows: its nonce (so its row stays the same), that it waits and its place. */
        private fun ChatMessage.placedAs(shown: ChatMessage): ChatMessage =
            copy(clientNonce = shown.clientNonce, sentDuring = shown.sentDuring, readBy = shown.readBy, queued = shown.queued, belowId = shown.belowId)

        /** Whether a run that has read it has written since, under where it shows. It stays over that. */
        private fun ChatMessage.answeredIn(all: List<ChatMessage>): Boolean {
            val place = maxOf(seq, all.firstOrNull { it.id == belowId }?.seq ?: seq)
            return all.any { it.role == MessageRole.BOT && it.runId in readBy && it.seq > place }
        }

        /** The server may have it, and its copy is still to come. */
        private val ChatMessage.lacksCopy: Boolean get() = delivery == Delivery.SENDING || unreached

        /**
         * Whether the server's [stored] message is the copy of [sending]: the same text, and as many
         * files and quotes. A quote the server left out has its comment before the text instead.
         */
        private fun sameMessage(sending: ChatMessage, stored: ChatMessage): Boolean {
            if (sending.fileCount != stored.fileCount || sending.quotes.size < stored.quotes.size) return false
            val kept = stored.quotes.mapTo(ArrayList()) { it.messageId to it.comment.orEmpty() }
            val leftOut = if (sending.quotes.size == kept.size) emptyList() else sending.quotes.filterNot { kept.remove(it.messageId to it.comment.orEmpty()) }
            val words = (leftOut.map { it.comment.orEmpty() } + sending.plainText).map { it.trim() }.filter { it.isNotEmpty() }
            return words.joinToString("\n\n") == stored.plainText.trim()
        }

        private val ChatMessage.fileCount: Int get() = parts.count { it is MessagePart.Image || it is MessagePart.File }

        /**
         * Sent messages by seq, but one that waited under the reply it waited for ([ChatMessage.belowId]);
         * messages being sent or not sent stay at the end in the order written.
         */
        private fun sortForShow(messages: List<ChatMessage>): List<ChatMessage> {
            val (sent, local) = messages.partition { it.delivery == Delivery.SENT }
            if (sent.none { it.belowId != null }) return sent.sortedBy { it.seq } + local
            val places = sent.associate { it.id to it.seq }
            val under = sent.associate { m -> m.id to (places[m.belowId]?.takeIf { it > m.seq }) }
            return sent.sortedWith(compareBy({ under[it.id] ?: it.seq }, { under[it.id] != null }, { it.seq })) + local
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
        private fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
    }
}

internal fun ThreadsGetResponse.MessagesItem.toChatMessage() =
    ChatMessage.from(id, seq, role, blocks, createdAt, botId, author?.name, runId, replyToMessageId, replyQuote, replyQuotes.orEmpty().map { QuotedPassage(it.messageId, it.quote, it.comment) }, authorId = author?.id, preview = replyPreview?.let { ChatMessage.previewLine(it.text, it.attachment?.name, it.page == true) })

internal fun ThreadsMessagesResponse.MessagesItem.toChatMessage() =
    ChatMessage.from(id, seq, role, blocks, createdAt, botId, author?.name, runId, replyToMessageId, replyQuote, replyQuotes.orEmpty().map { QuotedPassage(it.messageId, it.quote, it.comment) }, authorId = author?.id, preview = replyPreview?.let { ChatMessage.previewLine(it.text, it.attachment?.name, it.page == true) })
