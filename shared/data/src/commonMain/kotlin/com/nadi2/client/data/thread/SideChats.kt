package com.nadi2.client.data.thread

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.secureRandomBytes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** A side chat beside a bot's chat: the message it was started at, and what was asked first. */
@Serializable
data class SideChat(val id: String, val messageId: String, val question: String = "")

private val SIDE_CHAT = Regex("""^/btw(?:\s+([\s\S]*))?$""", RegexOption.IGNORE_CASE)

/** What `/btw` asks: the question, empty for `/btw` alone, or null for any other message. */
fun sideChatQuestion(text: String): String? = SIDE_CHAT.find(text.trim())?.let { it.groups[1]?.value?.trim().orEmpty() }

/** The newest message the server has, which a side chat starts at; null in an empty chat. */
fun ThreadState.sideChatStart(): String? = messages.lastOrNull { it.delivery == Delivery.SENT && !it.id.startsWith("local-") }?.id

/** The side chats beside [botId]'s chat. The bot knows the chat up to the message one starts at, and nothing said in it reaches the chat. */
class SideChatsStore(private val api: ChatApi, private val botId: String) {
    private val mutableChats = MutableStateFlow(emptyList<SideChat>())

    /** Those with a question asked, oldest first. */
    val chats: StateFlow<List<SideChat>> = mutableChats.asStateFlow()

    suspend fun load() {
        // A list that could not be read keeps what it showed.
        (api.sideChats(botId) as? Nadi2Result.Success)?.let { mutableChats.value = it.value }
    }

    /** Starts one at [messageId] and answers its id. */
    suspend fun start(messageId: String): Nadi2Result<String> {
        val nonce = secureRandomBytes(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        var result = api.startSideChat(botId, messageId, nonce)
        // The same one, when the answer was lost on the way.
        if ((result as? Nadi2Result.Failure)?.error is Nadi2Error.Network) result = api.startSideChat(botId, messageId, nonce)
        return result
    }
}
