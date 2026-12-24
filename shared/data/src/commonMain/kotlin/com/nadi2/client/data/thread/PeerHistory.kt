package com.nadi2.client.data.thread

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Instant

/*
 * What two bots said to each other, read out of one bot's chat: the conversation a "Messaged X" line
 * opens. The rules are the web app's (packages/core peers/peer-messages.ts and peer-history.ts).
 */

/** One message between this bot and another: [sent] by this bot, or received from the other one. */
data class PeerMessage(
    val messageId: String,
    val sent: Boolean,
    val peerBotId: String,
    /** The other bot's name when the message was written. */
    val peerBotName: String,
    val text: String,
    val createdAt: Instant?,
    /** What came with the text: files and pictures, and in a reply also charts, products and pages. */
    val parts: List<MessagePart> = emptyList(),
)

/** Everything this bot and [peerBotId] said to each other, oldest first. */
data class PeerConversation(
    val peerBotId: String,
    /** The name in the newest message, so a renamed bot shows its new name and a deleted one its last. */
    val peerBotName: String,
    val messages: List<PeerMessage>,
)

/**
 * The messages between bots in [messages], oldest first: what each receipt says, and the replies this
 * bot wrote in another bot's run that were not sent back word for word.
 */
fun peerMessagesFrom(messages: List<ChatMessage>): List<PeerMessage> {
    val byId = messages.associateBy { it.id }
    val collected = mutableListOf<Pair<ChatMessage, PeerMessage>>()
    for (message in messages) for (receipt in message.blocks.peerReceipts) {
        val attached = if (receipt.sent) emptyList() else message.parts.filter { it is MessagePart.File || it is MessagePart.Image }
        collected += message to PeerMessage(message.id, receipt.sent, receipt.botId, receipt.botName, receipt.text, message.createdAt, attached)
    }
    for ((markerId, replies) in unreturnedPeerReplies(foldPeerReplies(messages, TranscriptOptions(includePeerReceipts = true)))) {
        val from = byId[markerId]?.blocks?.peerReceipts?.firstOrNull { !it.sent } ?: continue
        for (reply in replies) {
            val attached = reply.parts.filter { it is MessagePart.File || it is MessagePart.Image || it is MessagePart.Chart || it is MessagePart.Products || it is MessagePart.Page }
            collected += reply to PeerMessage(reply.id, sent = true, from.botId, from.botName, reply.plainText, reply.createdAt, attached)
        }
    }
    val order = messages.withIndex().associate { (index, message) -> message.id to index }
    return collected.sortedWith(compareBy({ it.first.createdAt }, { order[it.first.id] })).map { it.second }
}

/** One conversation for each other bot, the most recently active first. */
fun peerConversations(messages: List<ChatMessage>): List<PeerConversation> =
    peerMessagesFrom(messages).groupBy { it.peerBotId }
        .map { (id, said) -> PeerConversation(id, said.last().peerBotName, said) }
        .sortedByDescending { it.messages.last().createdAt }

/** A page of a chat's messages, oldest first, and where the page before it starts, if there is one. */
class PeerHistoryPage(val messages: List<ChatMessage>, val olderCursor: Long?)

/**
 * Reads a whole chat with [loadPage], newest page first, and returns it oldest first. It fails when a
 * page takes longer than [pageTimeout] milliseconds, or all of them longer than [totalTimeout].
 */
suspend fun loadPeerHistory(
    pageTimeout: Long = PEER_PAGE_MILLIS,
    totalTimeout: Long = PEER_HISTORY_MILLIS,
    loadPage: suspend (before: Long?) -> Nadi2Result<PeerHistoryPage>,
): Nadi2Result<List<ChatMessage>> = withTimeoutOrNull(totalTimeout) {
    val pages = mutableListOf<List<ChatMessage>>()
    var before: Long? = null
    do {
        when (val page = withTimeoutOrNull(pageTimeout) { loadPage(before) } ?: LATE) {
            is Nadi2Result.Success -> {
                pages += page.value.messages
                // Each page starts before the last one, or the reading would never end.
                before = page.value.olderCursor?.takeIf { older -> before.let { it == null || older < it } }
            }
            is Nadi2Result.Failure -> return@withTimeoutOrNull page
        }
    } while (before != null)
    Nadi2Result.Success(pages.asReversed().flatten())
} ?: LATE

private const val PEER_PAGE_MILLIS = 15_000L
private const val PEER_HISTORY_MILLIS = 60_000L
private val LATE = Nadi2Result.Failure(Nadi2Error.Network("No answer in time."))

/** The loaded messages that bots sent each other or wrote in each other's runs: with a new one, a conversation has more. */
private val ThreadState.peerActivity: List<String> get() = messages.filter { it.isPeerReceipt || runTriggers[it.runId] == PEER_RUN_TRIGGER }.map { it.id }

/** What the view of two bots' conversation shows. */
data class PeerChatState(
    /** A load is under way. */
    val loading: Boolean = true,
    /** The chat has been read at least once, so with no [conversation] the bots have not talked. */
    val loaded: Boolean = false,
    val conversation: PeerConversation? = null,
    /** The last load did not work. What was read before stays. */
    val failed: Boolean = false,
)

/**
 * The conversation between a bot and [peerBotId] while it is open. In a group, where several bots
 * write, [botId] says whose messages to read; null takes them all.
 */
class PeerChat internal constructor(
    val botId: String?,
    val peerBotId: String,
    private val loadPage: suspend (before: Long?) -> Nadi2Result<PeerHistoryPage>,
) {
    private val mutableState = MutableStateFlow(PeerChatState())
    val state: StateFlow<PeerChatState> = mutableState.asStateFlow()
    private val one = Mutex()

    /**
     * Reads the conversation, and reads it again when the chat it is from, [thread], gets a message
     * between bots, or is connected again after a read that failed. It goes on until cancelled.
     */
    suspend fun follow(thread: Flow<ThreadState>) {
        var read: List<String>? = null
        thread.map { it.peerActivity to it.live }.distinctUntilChanged().conflate().collect { (activity, live) ->
            if (activity == read && !(live && state.value.failed)) return@collect
            read = activity
            load()
        }
    }

    /** Reads the conversation, or reads it again. Loads run one after another, so an older answer never replaces a newer one. */
    suspend fun load() = one.withLock {
        mutableState.update { it.copy(loading = true) }
        try {
            when (val history = loadPeerHistory(loadPage = loadPage)) {
                is Nadi2Result.Success -> {
                    val own = history.value.filter { botId == null || it.botId == null || it.botId == botId }
                    mutableState.value = PeerChatState(loading = false, loaded = true, peerConversations(own).firstOrNull { it.peerBotId == peerBotId })
                }
                is Nadi2Result.Failure -> mutableState.update { it.copy(failed = true) }
            }
        } finally {
            mutableState.update { it.copy(loading = false) }
        }
    }
}
