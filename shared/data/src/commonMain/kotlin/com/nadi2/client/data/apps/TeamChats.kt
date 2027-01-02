package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.ThreadsGetResponse
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.thread.AskPicks
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.LoginValue
import com.nadi2.client.data.thread.toChatMessage
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.roundToInt

/** What a bot does with the messages of an app that writes in a team chat by itself. */
@Serializable
enum class SenderMode {
    @SerialName("ignore") IGNORE,

    /** Reads them together, every few hours. */
    @SerialName("rollup") GROUP,

    @SerialName("action") ACT,

    @SerialName("user") PERSON,
}

@Serializable
data class SenderPolicy(val name: String, val mode: SenderMode, val rollupHours: Int? = null) {
    companion object {
        const val DEFAULT_HOURS = 6
        val HOURS = 1..720
    }
}

/** An app that writes in a team chat by itself. */
@Serializable
data class AutomatedSender(val id: String, val name: String)

/** Which messages of a team chat the bot answers. */
enum class RepliesTo(internal val wire: Boolean?) {
    /** As the bot itself is set. */
    SAME_AS_BOT(null),
    EVERY_MESSAGE(true),
    MENTIONS(false),
    ;

    companion object {
        fun of(value: Boolean?): RepliesTo = entries.first { it.wire == value }
    }
}

/** How a bot takes part in one team chat. */
data class TeamChatPolicy(
    val repliesTo: RepliesTo = RepliesTo.SAME_AS_BOT,
    /** Null follows the bot's own instructions for team chats. */
    val instructions: String? = null,
    val senders: Map<String, SenderPolicy> = emptyMap(),
) {
    /** What happens to the messages of [sender]; one without a policy is ignored. */
    fun of(sender: AutomatedSender): SenderPolicy = senders[sender.id] ?: SenderPolicy(sender.name, SenderMode.IGNORE)

    fun with(sender: AutomatedSender, mode: SenderMode): TeamChatPolicy =
        copy(senders = senders + (sender.id to SenderPolicy(sender.name, mode, if (mode == SenderMode.GROUP) senders[sender.id]?.rollupHours ?: SenderPolicy.DEFAULT_HOURS else null)))

    /** Groups the messages of [sender] every [hours], kept to what the server takes. */
    fun withHours(sender: AutomatedSender, hours: Double): TeamChatPolicy =
        copy(senders = senders + (sender.id to SenderPolicy(sender.name, SenderMode.GROUP, if (hours.isNaN()) SenderPolicy.DEFAULT_HOURS else hours.coerceIn(1.0, SenderPolicy.HOURS.last.toDouble()).roundToInt())))

    companion object {
        const val MAX_INSTRUCTIONS = 4_000
    }
}

/** A chat of a team app, such as a Slack channel, that a bot of the Space takes part in. */
@Serializable
data class TeamChat(
    val id: String,
    val botId: String,
    val provider: String = "",
    val connected: Boolean = true,
    /** The person brought it in, so they may change it and answer what waits there. */
    val owned: Boolean = false,
    val displayName: String? = null,
    val participantNames: List<String> = emptyList(),
    val teamChatAmbientEnabled: Boolean? = null,
    val teamChatRules: String? = null,
    val automatedSenderPolicies: Map<String, SenderPolicy> = emptyMap(),
    val automatedSenders: List<AutomatedSender> = emptyList(),
) {
    /** Exactly as the server has it. */
    internal val saved: TeamChatPolicy get() = TeamChatPolicy(RepliesTo.of(teamChatAmbientEnabled), teamChatRules, automatedSenderPolicies)

    /** Empty instructions follow the bot, as none do. */
    val policy: TeamChatPolicy get() = saved.copy(instructions = teamChatRules?.ifEmpty { null })

    /** The apps seen in the chat and those with a policy in [policy], by name. */
    fun senders(policy: TeamChatPolicy = this.policy): List<AutomatedSender> =
        (policy.senders.map { (id, saved) -> AutomatedSender(id, saved.name) } + automatedSenders).associateBy { it.id }.values.sortedBy { it.name.lowercase() }
}

/** How a bot answers team chats that follow it. */
@Serializable
data class TeamChatBot(val id: String, val name: String = "", val teamChatAmbientEnabled: Boolean = false, val teamChatRules: String = "")

data class TeamChats(val chats: List<TeamChat> = emptyList(), val bots: List<TeamChatBot> = emptyList())

@Serializable
private data class SpacesAnswer(val current: Current) {
    @Serializable
    data class Current(val externalConversations: List<TeamChat> = emptyList(), val bots: List<TeamChatBot> = emptyList())
}

/** What waits for the person in one team chat, oldest first. */
data class TeamChatAsks(val title: String, val messages: List<ChatMessage>)

@Serializable
private data class AsksAnswer(val title: String = "", val messages: List<ThreadsGetResponse.MessagesItem> = emptyList())

/** The team chats of a Space on the App API. */
class TeamChatsApi(private val transport: AppApiTransport) {
    suspend fun list(): Nadi2Result<TeamChats> = transport.get("/spaces", emptyList(), SpacesAnswer.serializer()).map { TeamChats(it.current.externalConversations, it.current.bots) }

    /** The bots a team chat can have. */
    suspend fun bots(chatId: String): Nadi2Result<List<ChannelBot>> = transport.get("${path(chatId)}/bots", emptyList(), ListSerializer(ChannelBot.serializer()))

    /**
     * Saves how the bot takes part in [chat], as it was read: the server refuses it (409) when it was
     * changed since. [botId] moves the chat to another bot; null leaves it.
     */
    suspend fun save(chat: TeamChat, policy: TeamChatPolicy, botId: String? = null): Nadi2Result<Unit> =
        send(path(chat.id), policy.json() + listOfNotNull("previousPolicy" to JsonObject(chat.saved.json()), botId?.let { "botId" to JsonPrimitive(it) }))

    /** Forgets the chat and its history. Nothing changes in the team app. */
    suspend fun remove(chatId: String): Nadi2Result<Unit> = send("${path(chatId)}/remove", JsonObject(emptyMap()))

    suspend fun asks(chatId: String): Nadi2Result<TeamChatAsks> =
        transport.get("${path(chatId)}/asks", emptyList(), AsksAnswer.serializer()).map { answer -> TeamChatAsks(answer.title, answer.messages.map { it.toChatMessage() }) }

    /** Answers a question. [fields] are a login's, kept in the Vault unless [remember] is false. */
    suspend fun answer(chatId: String, runId: String, messageId: String, answer: String, fields: List<LoginValue> = emptyList(), remember: Boolean = true): Nadi2Result<Unit> = send(
        "${path(chatId)}/answer",
        answerBody(runId, messageId, answer) + listOfNotNull(
            fields.takeIf { it.isNotEmpty() }?.let { list -> "fields" to JsonArray(list.map { JsonObject(mapOf("label" to JsonPrimitive(it.label), "value" to JsonPrimitive(it.value), "hidden" to JsonPrimitive(it.hidden))) }) },
            if (remember) null else "remember" to JsonPrimitive(false),
        ),
    )

    /** Answers a question that takes several options. */
    suspend fun answer(chatId: String, runId: String, messageId: String, picks: AskPicks): Nadi2Result<Unit> =
        send("${path(chatId)}/answer", answerBody(runId, messageId, "") + ("answer" to picks.json()))

    suspend fun dismiss(chatId: String, runId: String, messageId: String): Nadi2Result<Unit> =
        send("${path(chatId)}/answer", answerBody(runId, messageId, "") + ("dismiss" to JsonPrimitive(true)))

    private fun answerBody(runId: String, messageId: String, answer: String) =
        mapOf("runId" to JsonPrimitive(runId), "messageId" to JsonPrimitive(messageId), "answer" to JsonPrimitive(answer))

    private suspend fun send(path: String, body: Map<String, JsonElement>): Nadi2Result<Unit> =
        transport.send("POST", path, emptyList(), JsonObject(body), JsonObject.serializer(), JsonElement.serializer()).map { }

    private fun path(chatId: String) = "/channels/conversations/${chatId.encodeURLPathPart()}"
}

private fun TeamChatPolicy.json(): Map<String, JsonElement> = mapOf(
    "teamChatAmbientEnabled" to JsonPrimitive(repliesTo.wire),
    "teamChatRules" to (instructions?.let { JsonPrimitive(it) } ?: JsonNull),
    "automatedSenderPolicies" to JsonObject(
        senders.mapValues { (_, sender) ->
            JsonObject(
                listOfNotNull("name" to JsonPrimitive(sender.name), "mode" to JsonPrimitive(WIRE.getValue(sender.mode)), sender.rollupHours?.let { "rollupHours" to JsonPrimitive(it) }).toMap(),
            )
        },
    ),
)

private val WIRE = mapOf(SenderMode.IGNORE to "ignore", SenderMode.GROUP to "rollup", SenderMode.ACT to "action", SenderMode.PERSON to "user")
