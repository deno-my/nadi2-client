package com.nadi2.client.data.needsyou

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.ThreadsAnswerRequest
import com.nadi2.client.api.app.ThreadsAnswerToolQuestionRequest
import com.nadi2.client.api.app.ThreadsMessagesResponse
import com.nadi2.client.core.map
import com.nadi2.client.data.apps.TeamChatsApi
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.AskPicks
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.toChatMessage
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A card that waits for the signed-in person, and the chat it is in. */
data class WaitingCard(
    val spaceId: String,
    /** The card's message as its chat shows it, with this card as its only part. */
    val message: ChatMessage,
    val runId: String,
    val botId: String,
    val botName: String,
    val since: Instant,
    val groupId: String? = null,
    val groupName: String? = null,
    /** Set when it is in a side chat of the bot's chat. */
    val sideChatId: String? = null,
    /** Set when it is in a connected team chat, such as a Slack channel. */
    val teamChatId: String? = null,
) {
    val id: String get() = message.id

    /** Null for a card this version does not know. Only its chat says more. */
    val card: MessagePart? get() = message.parts.firstOrNull { it.isCard }

    /**
     * Whether it can be answered without its chat. What is typed for a site or done at a computer
     * needs the chat around it, and a question without choices needs its message box.
     */
    val answersAnywhere: Boolean
        get() = when (val card = card) {
            is MessagePart.Ask -> card.approval || card.draft != null || card.actions.isNotEmpty()
            is MessagePart.ToolQuestion -> teamChatId == null
            else -> false
        }

    /** The chat it is in; for a side chat, the bot's chat that one is beside. */
    val chat: ChatTarget get() = if (groupId != null) ChatTarget(groupId = groupId, spaceId = spaceId) else ChatTarget(botId = botId, spaceId = spaceId)

    /** Whether it is in [chat], or in a side chat of it. */
    fun isIn(chat: ChatTarget): Boolean = teamChatId == null && this.chat.let { it.groupId == chat.groupId && it.botId == chat.botId }

    /** Whether the chat [row] opens leads to it. */
    fun isOf(row: ChatRow): Boolean = isIn(if (row.kind == ChatRow.Kind.GROUP) ChatTarget(groupId = row.id) else ChatTarget(botId = row.id))
}

/** The cards that wait in one Space, oldest first. */
data class WaitingCards(
    val cards: List<WaitingCard>,
    /** Every card that waits, also those not in [cards]. */
    val total: Int,
    /** More wait than the server sends at once. */
    val more: Boolean = false,
)

/**
 * What waits for the person in a Space (`GET /waiting-cards`), and its answers, which go to the
 * routes the card's own chat uses.
 *
 * @param transport The App API acting in the Space, and with an id in that side chat of it.
 */
class WaitingCardsApi(private val spaceId: String, private val transport: (sideChatId: String?) -> AppApiTransport) {
    suspend fun list(): Nadi2Result<WaitingCards> = transport(null).get("/waiting-cards", listOf("limit" to LIMIT), Answer.serializer()).map { answer ->
        // An answer to a message goes to its first open ask, so only that one is offered and counted.
        val cards = answer.cards.map { it.toCard(spaceId) }.distinctBy { it.id }
        WaitingCards(cards, answer.total - (answer.cards.size - cards.size), more = answer.total > answer.cards.size)
    }

    /** Answers a question or a permission with an action's or an option's id, or a draft as it is to go. */
    suspend fun answer(card: WaitingCard, answer: String): Nadi2Result<Unit> = card.teamChatId?.let { TeamChatsApi(transport(null)).answer(it, card.runId, card.id, answer) }
        ?: Nadi2AppApi(transport(card.sideChatId)).threadsAnswer(ThreadsAnswerRequest(card.chat.botId, card.groupId, card.runId, card.id, JsonPrimitive(answer))).map { }

    /** Answers a question that takes several options. */
    suspend fun answer(card: WaitingCard, picks: AskPicks): Nadi2Result<Unit> = card.teamChatId?.let { TeamChatsApi(transport(null)).answer(it, card.runId, card.id, picks) }
        ?: Nadi2AppApi(transport(card.sideChatId)).threadsAnswer(ThreadsAnswerRequest(card.chat.botId, card.groupId, card.runId, card.id, picks.json())).map { }

    /** Turns down a question that can be dismissed. */
    suspend fun dismiss(card: WaitingCard): Nadi2Result<Unit> = card.teamChatId?.let { TeamChatsApi(transport(null)).dismiss(it, card.runId, card.id) }
        ?: Nadi2AppApi(transport(card.sideChatId)).threadsAnswer(ThreadsAnswerRequest(card.chat.botId, card.groupId, card.runId, card.id, answer = JsonPrimitive(""), dismiss = true)).map { }

    /** Sends a tool's form back filled in ([values]), or declines it (null). */
    suspend fun answerTool(card: WaitingCard, values: JsonObject?): Nadi2Result<Unit> = Nadi2AppApi(transport(card.sideChatId))
        .threadsAnswerToolQuestion(ThreadsAnswerToolQuestionRequest(card.chat.botId, card.groupId, card.id, if (values == null) "decline" else "accept", values)).map { }

    @Serializable
    private class Answer(val cards: List<Item> = emptyList(), val total: Int = 0)

    @Serializable
    private class Item(
        val runId: String,
        val botId: String,
        val botName: String = "",
        val groupId: String? = null,
        val groupName: String? = null,
        val sideThreadId: String? = null,
        val externalConversationId: String? = null,
        val waitingSince: String,
        val message: ThreadsMessagesResponse.MessagesItem,
    ) {
        fun toCard(spaceId: String) = WaitingCard(
            spaceId, message.toChatMessage(), runId, botId, botName, Instant.parseOrNull(waitingSince) ?: Instant.DISTANT_PAST, groupId, groupName, sideThreadId, externalConversationId,
        )
    }

    private companion object {
        /** The most the server sends. */
        const val LIMIT = "100"
    }
}
