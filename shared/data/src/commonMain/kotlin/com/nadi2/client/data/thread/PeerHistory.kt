package com.nadi2.client.data.thread

import com.nadi2.client.api.app.ThreadsPeerMessagesResponse
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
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
    /** Where the message is in the chat it was read from. */
    val seq: Long = 0,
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
        collected += message to PeerMessage(message.id, receipt.sent, receipt.botId, receipt.botName, receipt.text, message.createdAt, attached, message.seq)
    }
    for ((markerId, replies) in unreturnedPeerReplies(foldPeerReplies(messages, TranscriptOptions(includePeerReceipts = true)))) {
        val from = byId[markerId]?.blocks?.peerReceipts?.firstOrNull { !it.sent } ?: continue
        for (reply in replies) {
            val attached = reply.parts.filter { it.isPeerAttachment }
            collected += reply to PeerMessage(reply.id, sent = true, from.botId, from.botName, reply.plainText, reply.createdAt, attached, reply.seq)
        }
    }
    val order = messages.withIndex().associate { (index, message) -> message.id to index }
    return collected.sortedWith(compareBy({ it.first.createdAt }, { order[it.first.id] })).map { it.second }
}

/** What a bot's message to another shows besides its text. */
private val MessagePart.isPeerAttachment: Boolean
    get() = this is MessagePart.File || this is MessagePart.Image || this is MessagePart.Chart || this is MessagePart.Products || this is MessagePart.Page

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

/**
 * Some of what two bots said to each other, oldest first. It holds all of it from [olderCursor] on,
 * which is where the page before it ends; null when nothing is older. It can hold nothing and still
 * have older ones before it.
 */
class PeerMessagePage(val messages: List<PeerMessage>, val olderCursor: Long?)

/** All that [botId], or with null any bot, and [peerBotId] said to each other in this whole chat. */
internal fun List<ChatMessage>.exchange(botId: String?, peerBotId: String): PeerMessagePage {
    val own = filter { botId == null || it.botId == null || it.botId == botId }
    return PeerMessagePage(peerConversations(own).firstOrNull { it.peerBotId == peerBotId }?.messages.orEmpty(), olderCursor = null)
}

/** One page from the server, or a failure when it takes longer than a page may. */
internal suspend fun peerPageInTime(load: suspend () -> Nadi2Result<PeerMessagePage>): Nadi2Result<PeerMessagePage> =
    withTimeoutOrNull(PEER_PAGE_MILLIS) { load() } ?: LATE

internal fun ThreadsPeerMessagesResponse.toPage() = PeerMessagePage(
    messages.map { message ->
        PeerMessage(
            messageId = message.messageId,
            sent = message.direction == "sent",
            peerBotId = message.peerBotId,
            peerBotName = message.peerBotName,
            text = message.text,
            createdAt = runCatching { Instant.parse(message.createdAt) }.getOrNull(),
            // Text blocks are in the text already.
            parts = message.blocks.orEmpty().mapNotNull(ChatMessage::partOf).filter { it.isPeerAttachment },
            seq = message.seq,
        )
    },
    olderCursor,
)

/**
 * These but for the ones [known] has. One stored message can hold several to the same bot, all with its
 * id and `seq` and even the same words, so as many of a kind go as [known] has of it.
 */
private fun List<PeerMessage>.without(known: List<PeerMessage>): List<PeerMessage> {
    fun PeerMessage.kind() = Triple(messageId, sent, text)
    val left = known.groupingBy { it.kind() }.eachCount().toMutableMap()
    return filter { message ->
        val count = left[message.kind()] ?: 0
        if (count > 0) left[message.kind()] = count - 1
        count == 0
    }
}

/** What the view of two bots' conversation shows. */
data class PeerChatState(
    /** The newest messages are being read. */
    val loading: Boolean = true,
    /** The chat has been read at least once, so with no [conversation] the bots have not talked. */
    val loaded: Boolean = false,
    /** The messages read so far. */
    val conversation: PeerConversation? = null,
    /** The last read of the newest messages did not work. What was read before stays. */
    val failed: Boolean = false,
    /** There are messages older than the [conversation]'s. */
    val hasOlder: Boolean = false,
    val loadingOlder: Boolean = false,
    /** The last read of older messages did not work. */
    val olderFailed: Boolean = false,
)

/**
 * The conversation between a bot and [peerBotId] while it is open, read a page at a time from the
 * newest message back. In a group, where several bots write, [botId] says whose messages these are;
 * null for all of them.
 */
class PeerChat internal constructor(
    val botId: String?,
    val peerBotId: String,
    private val loadPage: suspend (before: Long?) -> Nadi2Result<PeerMessagePage>,
) {
    private val mutableState = MutableStateFlow(PeerChatState())
    val state: StateFlow<PeerChatState> = mutableState.asStateFlow()
    private val one = Mutex()

    /** Everything read so far. Changed only by whoever holds [one]. */
    private var held = PeerMessagePage(emptyList(), null)

    /**
     * Reads the newest messages, and reads them again when the chat they are from, [thread], gets a
     * message between bots, or is connected again after a read that failed. It goes on until cancelled.
     */
    suspend fun follow(thread: Flow<ThreadState>) {
        var read: List<String>? = null
        thread.map { it.peerActivity to it.live }.distinctUntilChanged().conflate().collect { (activity, live) ->
            if (activity != read || live && state.value.failed) {
                read = activity
                load()
            }
            if (live && state.value.olderFailed) loadOlder()
        }
    }

    /**
     * Reads the newest messages: one page, or as many as it takes to reach those read before, so that
     * none in between is missing. Reads run one after another, so an older answer never replaces a
     * newer one.
     */
    suspend fun load() = one.withLock {
        mutableState.update { it.copy(loading = true) }
        try {
            when (val fresh = readNewest(held.messages.maxOfOrNull { it.seq })) {
                is Nadi2Result.Success -> {
                    show(held.under(fresh.value))
                    mutableState.update { it.copy(loaded = true, failed = false, olderFailed = it.olderFailed && it.hasOlder) }
                }
                is Nadi2Result.Failure -> mutableState.update { it.copy(failed = true) }
            }
        } finally {
            mutableState.update { it.copy(loading = false) }
        }
    }

    /**
     * Reads the page before the oldest message shown, passing over at most [EMPTY_PAGES] that hold
     * nothing. While another read is under way it waits, and reads nothing if that one got further back.
     */
    suspend fun loadOlder() {
        val from = held.olderCursor ?: return
        mutableState.update { it.copy(loadingOlder = true, olderFailed = false) }
        try {
            one.withLock {
                if (held.olderCursor != from || state.value.olderFailed) return
                repeat(EMPTY_PAGES) {
                    val before = held.olderCursor ?: return
                    when (val page = readPage(before)) {
                        is Nadi2Result.Success -> {
                            val older = page.value.messages.without(held.messages)
                            show(PeerMessagePage(older + held.messages, page.value.olderCursor))
                            if (older.isNotEmpty()) return
                        }
                        is Nadi2Result.Failure -> {
                            mutableState.update { it.copy(olderFailed = true) }
                            return
                        }
                    }
                }
            }
        } finally {
            // Also when the view that asked is gone, or nothing older would load again.
            mutableState.update { it.copy(loadingOlder = false) }
        }
    }

    /** Reads again what could not be read. */
    suspend fun retry() {
        val was = state.value
        if (was.failed || !was.loaded) load()
        if (was.olderFailed) loadOlder()
    }

    /** From the newest page back until something shows and it reaches [newestHeld], when there is one. */
    private suspend fun readNewest(newestHeld: Long?): Nadi2Result<PeerMessagePage> {
        var read = PeerMessagePage(emptyList(), null)
        do {
            when (val page = readPage(read.olderCursor)) {
                is Nadi2Result.Success -> read = PeerMessagePage(page.value.messages + read.messages, page.value.olderCursor)
                is Nadi2Result.Failure -> return page
            }
            val edge = read.olderCursor
        } while (edge != null && (read.messages.isEmpty() || newestHeld != null && edge > newestHeld))
        return Nadi2Result.Success(read)
    }

    /** A page that says it has older ones, but not where before [before], ends the reading. */
    private suspend fun readPage(before: Long?): Nadi2Result<PeerMessagePage> =
        loadPage(before).map { page -> PeerMessagePage(page.messages, page.olderCursor?.takeIf { before == null || it < before }) }

    /** These with the [fresh] newest ones in place of their own: a page has every message from the `seq` it goes down to. */
    private fun PeerMessagePage.under(fresh: PeerMessagePage): PeerMessagePage {
        val edge = fresh.olderCursor ?: return fresh
        val older = messages.filter { it.seq < edge }
        return if (older.isEmpty()) fresh else PeerMessagePage(older + fresh.messages, olderCursor)
    }

    private fun show(all: PeerMessagePage) {
        held = PeerMessagePage(all.messages.sortedWith(compareBy({ it.createdAt }, { it.seq })), all.olderCursor)
        val said = held.messages
        mutableState.update { it.copy(conversation = said.lastOrNull()?.let { last -> PeerConversation(peerBotId, last.peerBotName, said) }, hasOlder = held.olderCursor != null) }
    }

    private companion object {
        /** The server looks through thousands of messages for each page, so this many are a long way back. */
        const val EMPTY_PAGES = 10
    }
}
