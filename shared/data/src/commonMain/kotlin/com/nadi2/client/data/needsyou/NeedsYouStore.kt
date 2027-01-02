package com.nadi2.client.data.needsyou

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.thread.ANSWER_ALLOW
import com.nadi2.client.data.thread.AskPicks
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.DraftEdit
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SavedRule
import com.nadi2.client.data.thread.ToolQuestionStatus
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/** A card on the "Needs you" page. */
data class NeedsYouItem(val card: WaitingCard, /** It no longer waits, and shows what became of it before it goes. */ val over: Boolean = false, /** The answer given here is what ended it. */ val answered: Boolean = false)

data class NeedsYouState(
    /** What waits, by Space. A Space that was not read yet, or on a server that cannot say, is not in it. */
    val spaces: Map<String, WaitingCards> = emptyMap(),
    /** Answers on their way or refused, by message id. */
    val sends: Map<String, CardSend> = emptyMap(),
    /** The cards that ended a moment ago while they were answered here, by message id. */
    val ended: Map<String, NeedsYouItem> = emptyMap(),
    /** Rules saved here together with allowing a card, by message id. */
    val savedRules: Map<String, SavedRule> = emptyMap(),
) {
    /** How many cards wait in the Space; null when the server has not said. */
    fun count(spaceId: String?): Int? = spaces[spaceId]?.total

    /** What the page of the Space shows, oldest first. */
    fun items(spaceId: String?): List<NeedsYouItem> =
        (spaces[spaceId]?.cards.orEmpty().filter { it.id !in ended }.map { NeedsYouItem(it) } + ended.values.filter { it.card.spaceId == spaceId }).sortedBy { it.card.since }

    /** What waits in one chat, oldest first: with a [sideChatId] in that side chat, else in the chat and all its side chats. */
    fun inChat(chat: ChatTarget, sideChatId: String? = null): List<WaitingCard> =
        spaces[chat.spaceId]?.cards.orEmpty().filter { it.isIn(chat) && (sideChatId == null || it.sideChatId == sideChatId) }

    /**
     * Whether the chat of [row] waits for the person. The server's list knows it best: it also has
     * groups, and leaves out what waits in a team chat. Without one, or past its end, the bot's status says it.
     */
    fun needsYou(row: ChatRow): Boolean {
        val known = spaces[row.spaceId] ?: return row.waiting
        return known.cards.any { it.isOf(row) } || row.waiting && known.more
    }

    /** Whether anything in the Space waits for the person. */
    fun needsYou(space: ChatSpace): Boolean = count(space.spaceId)?.let { it > 0 } ?: space.rows.any { it.waiting }

    /** Whether anything outside the chat of [row] waits, in any of [spaces]. */
    fun needsYouBeside(row: ChatRow?, spaces: List<ChatSpace>): Boolean = spaces.any { space ->
        val known = this.spaces[space.spaceId] ?: return@any space.rows.any { it.waiting && (it.kind != row?.kind || it.id != row.id) }
        known.more || known.cards.any { row == null || !it.isOf(row) }
    }

    /** The card can take an answer. */
    fun waits(id: String): Boolean = open(id) != null

    internal fun open(id: String): WaitingCard? = spaces.values.firstNotNullOfOrNull { s -> s.cards.firstOrNull { it.id == id } }?.takeIf { id !in ended }
}

/**
 * The cards that wait for the person in each Space of the account, and their answers from outside
 * their chats. It reads only when told to: the server has no signal of its own for this list.
 *
 * @param apiIn The routes in one Space.
 * @param endedMillis How long an answered card still shows what became of it.
 */
class NeedsYouStore(private val apiIn: (spaceId: String) -> WaitingCardsApi, private val scope: CoroutineScope, private val endedMillis: Long = 3_000) {
    private val mutableState = MutableStateFlow(NeedsYouState())
    val state: StateFlow<NeedsYouState> = mutableState.asStateFlow()

    private val reads = MutableStateFlow(emptyMap<String, SpaceReads>())
    private var again: Job? = null
    private var againEverywhere = false
    private var spaceIds: List<String> = emptyList()
    /** The cards answered here, in order. A read that began before one was answered may still have it. */
    private val answered = ArrayList<String>()

    /** Reads what waits in [spaceIds], and forgets every other Space. One that cannot be read keeps what it had. */
    suspend fun refresh(spaceIds: List<String> = this.spaceIds) {
        this.spaceIds = spaceIds
        mutableState.update { s -> if (s.spaces.keys.all { it in spaceIds }) s else s.copy(spaces = s.spaces.filterKeys { it in spaceIds }) }
        coroutineScope { for (id in spaceIds) launch { read(id) } }
    }

    /**
     * Reads one Space, and returns once a read that began after this call is in. The list is heavy
     * for the server: one read runs at a time, and all who ask meanwhile share the one after it.
     */
    private suspend fun read(spaceId: String) {
        val space = reads.updateAndGet { if (spaceId in it) it else it + (spaceId to SpaceReads()) }.getValue(spaceId)
        val mine = space.asked.updateAndGet { it + 1 }
        space.reading.withLock {
            if (space.readUpTo >= mine) return
            val covers = space.asked.value
            val from = answered.size
            val result = apiIn(spaceId).list()
            val late = answered.drop(from).toSet()
            // An older server, or a Space the person is no longer in.
            space.absent = ((result as? Nadi2Result.Failure)?.error as? Nadi2Error.Http)?.status in GONE
            mutableState.update { s ->
                val now = if (result is Nadi2Result.Success) result.value.without(late) else s.spaces[spaceId].takeIf { !space.absent }
                val read = s.copy(spaces = if (now == null || spaceId !in spaceIds) s.spaces - spaceId else s.spaces + (spaceId to now))
                read.copy(sends = read.sends.filter { (id, send) -> send.busy || id in read.ended || read.open(id) != null })
            }
            space.readUpTo = covers
        }
    }

    /**
     * Reads again in a moment, once for a burst of news. A Space whose server cannot list what waits
     * is not asked again for each piece of news, only with [everywhere].
     */
    fun refreshSoon(everywhere: Boolean = false) {
        if (spaceIds.isEmpty()) return
        againEverywhere = againEverywhere || everywhere
        if (again?.isActive == true) return
        again = scope.launch {
            delay(SETTLE_MILLIS)
            // News from here on may come too late for this read.
            again = null
            val all = againEverywhere
            againEverywhere = false
            for (id in spaceIds) if (all || reads.value[id]?.absent != true) launch { read(id) }
        }
    }

    /** Answers a question or a permission. [written] is a draft as it goes out, for what the card then shows. */
    suspend fun answer(id: String, answer: String, written: DraftEdit? = null): Boolean =
        send(id, answer, { it.answered(answer, written) }) { api, card -> api.answer(card, answer) }

    /** Answers a question that takes several options. */
    suspend fun answer(id: String, picks: AskPicks): Boolean =
        send(id, picks.json().toString(), { if (it is MessagePart.Ask) it.copy(answered = true, selectedIds = picks.selectedIds, otherAnswer = picks.otherAnswer) else it }) { api, card -> api.answer(card, picks) }

    suspend fun dismiss(id: String): Boolean =
        send(id, "", { if (it is MessagePart.Ask) it.copy(answered = true, dismissed = true) else it }) { api, card -> api.dismiss(card) }

    suspend fun answerTool(id: String, values: JsonObject?): Boolean =
        send(id, "", { if (it is MessagePart.ToolQuestion) it.copy(status = if (values == null) ToolQuestionStatus.DECLINED else ToolQuestionStatus.ACCEPTED) else it }) { api, card -> api.answerTool(card, values) }

    /** Allows a request together with a rule that [save] writes for it, and answers whether the person had that rule already. */
    suspend fun allowWithRule(id: String, save: suspend (WaitingCard) -> Nadi2Result<Boolean>): Boolean = send(id, ANSWER_ALLOW, { it.answered(ANSWER_ALLOW) }) { _, card ->
        save(card).also { saved ->
            if (saved is Nadi2Result.Success) mutableState.update { it.copy(savedRules = it.savedRules + (id to if (saved.value) SavedRule.ALREADY else SavedRule.NEW)) }
        }
    }

    /** Forgets that the last answer to card [id] did not go through. */
    fun forgetFailedAnswer(id: String) = mutableState.update { if (it.sends[id]?.busy == false) it.copy(sends = it.sends - id) else it }

    private suspend fun send(id: String, answer: String, result: (MessagePart) -> MessagePart, request: suspend (WaitingCardsApi, WaitingCard) -> Nadi2Result<*>): Boolean {
        val card = state.value.open(id) ?: return false
        if (state.value.sends[id]?.busy == true) return false
        mutableState.update { it.copy(sends = it.sends + (id to CardSend(answer))) }
        when (val sent = request(apiIn(card.spaceId), card)) {
            is Nadi2Result.Success -> {
                answered += id
                end(NeedsYouItem(card.copy(message = card.message.copy(parts = card.message.parts.map(result))), over = true, answered = true))
                read(card.spaceId)
                return true
            }
            is Nadi2Result.Failure -> {
                val error = sent.error
                val closed = error is Nadi2Error.Http && error.status == 409
                val why = if (error is Nadi2Error.Network) CardError.Offline else if (closed) CardError.Closed else CardError.Refused(error.message)
                mutableState.update { it.copy(sends = it.sends + (id to CardSend(answer, why))) }
                if (closed) {
                    read(card.spaceId)
                    // Answered elsewhere, or its reply ended. It says so before it goes.
                    if (state.value.open(id) == null) end(NeedsYouItem(card, over = true))
                }
                return false
            }
        }
    }

    /** Takes a card out of what waits, and shows what became of it for a moment. */
    private fun end(item: NeedsYouItem) {
        val id = item.card.id
        mutableState.update { s -> s.copy(spaces = s.spaces.mapValues { it.value.without(setOf(id)) }, sends = s.sends - id, ended = s.ended + (id to item)) }
        scope.launch {
            delay(endedMillis)
            mutableState.update { it.copy(ended = it.ended - id, savedRules = it.savedRules - id) }
        }
    }

    private fun WaitingCards.without(ids: Set<String>): WaitingCards {
        val left = cards.filter { it.id !in ids }
        return copy(cards = left, total = total - (cards.size - left.size))
    }

    private fun MessagePart.answered(answer: String, written: DraftEdit? = null): MessagePart =
        if (this is MessagePart.Ask) copy(answered = true, answer = answer, draft = if (written == null) draft else draft?.copy(written = written)) else this

    /** How the reads of one Space stand. All but [asked] is only touched while [reading]. */
    private class SpaceReads {
        val reading = Mutex()
        /** How often it was asked for, and up to which of these a finished read answers. */
        val asked = MutableStateFlow(0)
        var readUpTo = 0
        /** Its server has no such list. */
        @Volatile
        var absent = false
    }

    private companion object {
        const val SETTLE_MILLIS = 300L
        val GONE = setOf(403, 404)
    }
}
