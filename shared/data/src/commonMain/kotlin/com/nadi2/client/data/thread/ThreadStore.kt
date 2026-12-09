package com.nadi2.client.data.thread

import com.nadi2.client.api.LiveUpdate
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.ThreadsGetResponse
import com.nadi2.client.api.app.ThreadsMarkReadRequest
import com.nadi2.client.api.app.ThreadsSubscribeEvent
import com.nadi2.client.api.threadUpdates
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Which chat: a bot's (by [botId]) or a group's (by [groupId]), never both. */
data class ChatTarget(val botId: String? = null, val groupId: String? = null) {
    init {
        require((botId == null) != (groupId == null)) { "A chat is a bot's or a group's." }
    }

    val isGroup: Boolean get() = groupId != null
}

/** A bot in a group chat, for its messages' name and avatar. */
data class ChatMember(val botId: String, val name: String, val color: String)

/** What a chat screen shows. */
data class ThreadState(
    /** Oldest first. */
    val messages: List<ChatMessage> = emptyList(),
    /** True until the first load answers. */
    val loading: Boolean = true,
    val loadingOlder: Boolean = false,
    /** More messages exist before the first one shown. */
    val hasOlder: Boolean = false,
    /** The last load failed for a reason other than the connection. */
    val error: Nadi2Error? = null,
    /** The server could not be reached on the last load. */
    val unreachable: Boolean = false,
    /** The chat's live connection is open. */
    val live: Boolean = false,
    /** Group members, empty for a bot's chat. */
    val members: List<ChatMember> = emptyList(),
) {
    val offline: Boolean get() = unreachable || (!live && !loading && error == null)
}

/**
 * One open chat: loads its newest messages with `GET /thread`, pages back with
 * `GET /thread/messages?before=`, follows `GET /thread/events` from the loaded cursor, and marks
 * the chat read. After a reconnect it loads again to catch up, as the App API docs advise.
 *
 * @param onSessionRefused Called when the server refuses the session, so the app can sign out.
 */
class ThreadStore(
    private val api: Nadi2AppApi,
    val target: ChatTarget,
    private val scope: CoroutineScope,
    private val onSessionRefused: suspend () -> Unit = {},
    private val retryMillis: Long = 3_000,
) {
    private val mutableState = MutableStateFlow(ThreadState())
    private val loadLock = Mutex()
    private var olderCursor: Long? = null
    private var cursor: Long? = null
    private var job: Job? = null
    private var readJob: Job? = null

    val state: StateFlow<ThreadState> = mutableState.asStateFlow()

    /** Loads the chat and follows it until [stop]. Calling it again does nothing while it runs. */
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            // Until the first load works (offline at open), try again every few seconds.
            while (cursor == null) {
                load()
                if (cursor == null) {
                    if (state.value.error is Nadi2Error.Unauthorized) return@launch
                    delay(retryMillis)
                }
            }
            follow(cursor!!)
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** Loads the newest page again, keeping messages still being sent. */
    suspend fun load() = loadLock.withLock {
        when (val result = api.threadsGet(botId = target.botId, groupId = target.groupId)) {
            is Nadi2Result.Success -> {
                val thread = result.value
                if (cursor == null || thread.cursor > cursor!!) cursor = thread.cursor
                olderCursor = thread.olderCursor
                val loaded = thread.messages.map { it.toChatMessage() }
                mutableState.update { s ->
                    s.copy(
                        messages = merge(loaded, s.messages, keepOlderThan = loaded.firstOrNull()?.seq),
                        loading = false,
                        hasOlder = thread.olderCursor != null || s.messages.any { m -> loaded.firstOrNull()?.let { m.seq < it.seq } == true },
                        error = null,
                        unreachable = false,
                        members = thread.members.orEmpty().map { ChatMember(it.botId, it.name, it.color) },
                    )
                }
                markRead()
            }
            is Nadi2Result.Failure -> failed(result.error)
        }
    }

    /** Loads the page before the oldest message shown. */
    suspend fun loadOlder() {
        val before = olderCursor ?: return
        if (state.value.loadingOlder) return
        mutableState.update { it.copy(loadingOlder = true) }
        when (val result = api.threadsMessages(botId = target.botId, groupId = target.groupId, before = before)) {
            is Nadi2Result.Success -> {
                olderCursor = result.value.olderCursor
                val older = result.value.messages.map {
                    ChatMessage.from(it.id, it.seq, it.role, it.blocks, it.createdAt, it.botId, it.author?.name, it.runId)
                }
                mutableState.update { s ->
                    s.copy(
                        messages = merge(older, s.messages, keepOlderThan = null),
                        loadingOlder = false,
                        hasOlder = result.value.olderCursor != null,
                    )
                }
            }
            is Nadi2Result.Failure -> {
                mutableState.update { it.copy(loadingOlder = false) }
                failed(result.error, quiet = true)
            }
        }
    }

    private suspend fun follow(from: Long) {
        var connectedBefore = false
        api.threadUpdates(from, target.botId, target.groupId).collect { update ->
            when (update) {
                LiveUpdate.Connected -> {
                    mutableState.update { it.copy(live = true) }
                    if (connectedBefore) scope.launch { load() }
                    connectedBefore = true
                }
                is LiveUpdate.Event -> apply(update.value)
                is LiveUpdate.Reconnecting -> mutableState.update { it.copy(live = false) }
                is LiveUpdate.Stopped -> {
                    mutableState.update { it.copy(live = false) }
                    onSessionRefused()
                }
            }
        }
    }

    /** Applies one live event to the state. Internal so tests can feed events directly. */
    internal fun apply(event: ThreadsSubscribeEvent) {
        val payload = event.payload
        when (event.type) {
            "thread.message.created" -> {
                val id = payload.string("messageId") ?: event.id
                val message = ChatMessage.from(
                    id = id,
                    seq = payload.long("seq") ?: nextSeq(),
                    role = payload.string("role") ?: "system",
                    blocks = ChatMessage.blocksOf(payload),
                    createdAt = event.createdAt,
                    botId = event.botId.takeIf { payload.string("role") == "bot" },
                    authorName = (payload["author"] as? JsonObject)?.string("name"),
                    runId = event.runId,
                )
                mutableState.update { s -> s.copy(messages = upsert(s.messages, message)) }
                if (message.role == MessageRole.BOT) scheduleRead()
            }
            "thread.message.updated" -> {
                val id = payload.string("messageId") ?: return
                val parts = ChatMessage.blocksOf(payload).mapNotNull(ChatMessage::partOf)
                mutableState.update { s ->
                    s.copy(messages = s.messages.map { if (it.id == id) it.copy(parts = parts) else it })
                }
            }
            "thread.cleared" -> {
                mutableState.update { it.copy(messages = it.messages.filter { m -> m.delivery != Delivery.SENT }, hasOlder = false) }
                olderCursor = null
            }
        }
        cursor = maxOf(cursor ?: event.seq, event.seq)
    }

    private fun nextSeq(): Long = (state.value.messages.maxOfOrNull { it.seq } ?: -1) + 1

    private fun scheduleRead() {
        readJob?.cancel()
        readJob = scope.launch {
            delay(READ_DEBOUNCE_MILLIS)
            markRead()
        }
    }

    private suspend fun markRead() {
        api.threadsMarkRead(ThreadsMarkReadRequest(botId = target.botId, groupId = target.groupId))
    }

    private suspend fun failed(error: Nadi2Error, quiet: Boolean = false) {
        mutableState.update {
            when {
                error is Nadi2Error.Network -> it.copy(loading = false, unreachable = true)
                quiet -> it
                else -> it.copy(loading = false, error = error, unreachable = false)
            }
        }
        if (error is Nadi2Error.Unauthorized) onSessionRefused()
    }

    private fun ThreadsGetResponse.MessagesItem.toChatMessage() =
        ChatMessage.from(id, seq, role, blocks, createdAt, botId, author?.name, runId)

    internal companion object {
        const val READ_DEBOUNCE_MILLIS = 800L

        /**
         * Puts [incoming] in [current]: a message with the same id is replaced; your own message
         * still being sent is replaced by the server's copy with the same text. Sorted by seq.
         */
        fun upsert(current: List<ChatMessage>, incoming: ChatMessage): List<ChatMessage> {
            val pendingMatch = if (incoming.role == MessageRole.USER) {
                current.indexOfFirst { it.delivery == Delivery.SENDING && it.plainText.trim() == incoming.plainText.trim() }
            } else {
                -1
            }
            val without = current.filterIndexed { i, m -> m.id != incoming.id && i != pendingMatch }
            return sortForShow(without + incoming)
        }

        /**
         * Merges a loaded page into what is shown: loaded messages win, shown messages the page
         * does not cover stay (older pages, newer live ones, and messages being sent).
         */
        fun merge(loaded: List<ChatMessage>, shown: List<ChatMessage>, keepOlderThan: Long?): List<ChatMessage> {
            val ids = loaded.mapTo(HashSet()) { it.id }
            val loadedTexts = loaded.filter { it.role == MessageRole.USER }.map { it.plainText.trim() }.toMutableList()
            val kept = shown.filter { m ->
                when {
                    m.id in ids -> false
                    m.delivery == Delivery.SENDING -> !loadedTexts.remove(m.plainText.trim())
                    m.delivery == Delivery.FAILED -> true
                    keepOlderThan == null -> true
                    else -> m.seq < keepOlderThan || m.seq > (loaded.lastOrNull()?.seq ?: Long.MAX_VALUE)
                }
            }
            return sortForShow(loaded + kept)
        }

        /** Sent messages by seq; messages being sent or not sent stay at the end in the order written. */
        private fun sortForShow(messages: List<ChatMessage>): List<ChatMessage> {
            val (sent, local) = messages.partition { it.delivery == Delivery.SENT }
            return sent.sortedBy { it.seq } + local
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    }
}
