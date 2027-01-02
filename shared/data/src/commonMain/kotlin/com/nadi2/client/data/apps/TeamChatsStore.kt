package com.nadi2.client.data.apps

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.AskPicks
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.LoginValue
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.secretError
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class TeamChatsState(
    val chats: List<TeamChat> = emptyList(),
    val bots: List<TeamChatBot> = emptyList(),
    val busy: Boolean = false,
    /** Why the last change did not go through, until the next one. */
    val failed: Failed? = null,
) {
    data class Failed(val removing: Boolean, val error: Nadi2Error)

    fun chatsOf(provider: String): List<TeamChat> = chats.filter { it.provider == provider }

    fun bot(id: String): TeamChatBot? = bots.firstOrNull { it.id == id }
}

/** The team chats the bots of a Space take part in, and how. */
class TeamChatsStore(val api: TeamChatsApi) {
    private val mutableState = MutableStateFlow(TeamChatsState())
    val state: StateFlow<TeamChatsState> = mutableState.asStateFlow()

    /** Reads the chats again. A list that cannot be read keeps what it showed. */
    suspend fun refresh() {
        val read = api.list()
        if (read is Nadi2Result.Success) mutableState.update { it.copy(chats = read.value.chats, bots = read.value.bots) }
    }

    /** Saves how the bot takes part in [chat], and with [botId] which bot. Returns whether the server did. */
    suspend fun save(chat: TeamChat, policy: TeamChatPolicy, botId: String?): Boolean =
        change(removing = false) { api.save(chat, policy, botId?.takeIf { it != chat.botId }) }

    suspend fun remove(chat: TeamChat): Boolean = change(removing = true) { api.remove(chat.id) }

    fun dismissFailed() = mutableState.update { it.copy(failed = null) }

    private suspend fun change(removing: Boolean, send: suspend () -> Nadi2Result<Unit>): Boolean {
        if (state.value.busy) return false
        mutableState.update { it.copy(busy = true, failed = null) }
        val sent = send()
        refresh()
        mutableState.update { it.copy(busy = false, failed = (sent as? Nadi2Result.Failure)?.let { refused -> TeamChatsState.Failed(removing, refused.error) }) }
        return sent is Nadi2Result.Success
    }
}

data class TeamChatAsksState(
    /** Null until the first answer. */
    val asks: TeamChatAsks? = null,
    /** The chat is gone, or is another person's. */
    val gone: Boolean = false,
    /** It could not be read for another reason. */
    val failed: Boolean = false,
    /** Answers on their way or refused, by message id. */
    val sends: Map<String, CardSend> = emptyMap(),
)

/** The questions that wait for the person in one team chat, and their answers. */
class TeamChatAsksStore(private val api: TeamChatsApi, val chatId: String) {
    private val mutableState = MutableStateFlow(TeamChatAsksState())
    val state: StateFlow<TeamChatAsksState> = mutableState.asStateFlow()

    suspend fun refresh() = when (val read = api.asks(chatId)) {
        is Nadi2Result.Success -> mutableState.update { s ->
            val waiting = read.value.messages.filter { m -> m.parts.any { it.waitsForAnswer } }
            s.copy(asks = read.value.copy(messages = waiting), gone = false, failed = false, sends = s.sends.filter { (id, send) -> !send.busy && waiting.any { it.id == id } })
        }
        is Nadi2Result.Failure -> {
            val gone = read.error.let { it is Nadi2Error.Http && it.status in GONE }
            mutableState.update { it.copy(gone = gone, failed = !gone && it.asks == null, asks = if (gone) null else it.asks) }
        }
    }

    suspend fun answer(messageId: String, answer: String): Boolean = send(messageId, answer) { api.answer(chatId, it, messageId, answer) }

    /** Answers a question that takes several options. */
    suspend fun answer(messageId: String, picks: AskPicks): Boolean = send(messageId, picks.json().toString()) { api.answer(chatId, it, messageId, picks) }

    suspend fun dismiss(messageId: String): Boolean = send(messageId, "") { api.dismiss(chatId, it, messageId) }

    /** Sends the key, password, code, payment card or contact a question asks for. */
    suspend fun answerSecret(messageId: String, value: String): Boolean = send(messageId, "", secret = true) { api.answer(chatId, it, messageId, value) }

    suspend fun answerLogin(messageId: String, values: List<LoginValue>, remember: Boolean): Boolean =
        send(messageId, "", secret = true) { api.answer(chatId, it, messageId, "", values, remember) }

    private suspend fun send(messageId: String, answer: String, secret: Boolean = false, request: suspend (runId: String) -> Nadi2Result<Unit>): Boolean {
        val runId = state.value.asks?.messages?.firstOrNull { it.id == messageId }?.runId ?: return false
        if (state.value.sends[messageId]?.busy == true) return false
        mutableState.update { it.copy(sends = it.sends + (messageId to CardSend(answer))) }
        when (val sent = request(runId)) {
            is Nadi2Result.Success -> {
                refresh()
                // Until a read says how it stands, the card stays closed to a second answer.
                return true
            }
            is Nadi2Result.Failure -> {
                val error = sent.error
                val closed = error is Nadi2Error.Http && error.status == 409
                val why = when {
                    error is Nadi2Error.Network -> CardError.Offline
                    closed -> CardError.Closed
                    secret -> secretError(error.message)
                    else -> CardError.Refused(error.message)
                }
                mutableState.update { it.copy(sends = it.sends + (messageId to CardSend(answer, why))) }
                if (closed) refresh()
                return false
            }
        }
    }

    private companion object {
        val GONE = setOf(403, 404)
    }
}

/** A question or a request that has no answer yet, and can take one now. */
val MessagePart.waitsForAnswer: Boolean
    get() = this is MessagePart.Ask && !answered && !held || this is MessagePart.Secret && !answered && !held

/** Which of [chats] have something waiting for the person, by id, with how much. Those that cannot be read are left out. */
suspend fun TeamChatsApi.waiting(chats: List<TeamChat>): Map<String, Int> = coroutineScope {
    chats.filter { it.owned }.map { chat ->
        async {
            val asks = (asks(chat.id) as? Nadi2Result.Success)?.value
            chat.id to (asks?.messages?.sumOf { m -> m.parts.count { it.waitsForAnswer } } ?: 0)
        }
    }.associate { it.await() }.filterValues { it > 0 }
}
