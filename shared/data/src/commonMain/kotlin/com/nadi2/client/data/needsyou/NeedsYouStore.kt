package com.nadi2.client.data.needsyou

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.thread.ANSWER_ALLOW
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.DraftEdit
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SavedRule
import com.nadi2.client.data.thread.ToolQuestionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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

    /** What waits in one chat, oldest first. */
    fun inChat(spaceId: String?, botId: String?, groupId: String?, sideChatId: String? = null): List<WaitingCard> =
        spaces[spaceId]?.cards.orEmpty().filter { it.isIn(botId, groupId, sideChatId) }

    /**
     * Whether the chat of [row] waits for the person. The server's list knows it best: it also has
     * groups, and leaves out what waits in a team chat. Without one, or past its end, the bot's status says it.
     */
    fun needsYou(row: ChatRow): Boolean {
        val known = spaces[row.spaceId] ?: return row.waiting
        val listed = known.cards.any { it.teamChatId == null && if (row.kind == ChatRow.Kind.GROUP) it.groupId == row.id else it.groupId == null && it.botId == row.id }
        return listed || row.waiting && known.total > known.cards.size
    }

    /** Whether anything in the Space waits for the person. */
    fun needsYou(space: ChatSpace): Boolean = count(space.spaceId)?.let { it > 0 } ?: space.rows.any { it.waiting }

    private fun card(id: String): WaitingCard? = spaces.values.firstNotNullOfOrNull { s -> s.cards.firstOrNull { it.id == id } }

    internal fun open(id: String): WaitingCard? = card(id)?.takeIf { id !in ended }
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

    private val reading = Mutex()
    private var again: Job? = null
    private var spaceIds: List<String> = emptyList()
    /** The cards answered here, in order. A read that began before one was answered may still have it. */
    private val answered = ArrayList<String>()

    /** Reads what waits in [spaceIds], and forgets every other Space. One that cannot be read keeps what it had. */
    suspend fun refresh(spaceIds: List<String> = this.spaceIds) {
        this.spaceIds = spaceIds
        reading.withLock {
            val from = answered.size
            val read = coroutineScope { spaceIds.map { id -> async { id to apiIn(id).list() } }.awaitAll() }
            val late = answered.drop(from).toSet()
            mutableState.update { s ->
                s.copy(spaces = read.mapNotNull { (id, result) ->
                    val now = when (result) {
                        is Nadi2Result.Success -> result.value.without(late)
                        // An older server, or a Space the person is no longer in.
                        is Nadi2Result.Failure -> if ((result.error as? Nadi2Error.Http)?.status in GONE) null else s.spaces[id]
                    }
                    now?.let { id to it }
                }.toMap()).let { read -> read.copy(sends = read.sends.filter { (id, send) -> send.busy || id in read.ended || read.open(id) != null }) }
            }
        }
    }

    /** Reads again in a moment, once for a burst of news. */
    fun refreshSoon() {
        if (again?.isActive == true || spaceIds.isEmpty()) return
        again = scope.launch {
            delay(SETTLE_MILLIS)
            // News from here on may come too late for this read.
            again = null
            refresh()
        }
    }

    /** Answers a question or a permission. [written] is a draft as it goes out, for what the card then shows. */
    suspend fun answer(id: String, answer: String, written: DraftEdit? = null): Boolean =
        send(id, answer, { it.answered(answer, written) }) { api, card -> api.answer(card, answer) }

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
                refresh()
                return true
            }
            is Nadi2Result.Failure -> {
                val error = sent.error
                val closed = error is Nadi2Error.Http && error.status == 409
                val why = if (error is Nadi2Error.Network) CardError.Offline else if (closed) CardError.Closed else CardError.Refused(error.message)
                mutableState.update { it.copy(sends = it.sends + (id to CardSend(answer, why))) }
                if (closed) {
                    refresh()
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
        return WaitingCards(left, total - (cards.size - left.size))
    }

    private fun MessagePart.answered(answer: String, written: DraftEdit? = null): MessagePart =
        if (this is MessagePart.Ask) copy(answered = true, answer = answer, draft = if (written == null) draft else draft?.copy(written = written)) else this

    private companion object {
        const val SETTLE_MILLIS = 300L
        val GONE = setOf(403, 404)
    }
}
