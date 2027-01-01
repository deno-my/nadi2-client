package com.nadi2.client.ui.pointask

import androidx.compose.runtime.Stable
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointChat
import com.nadi2.client.ui.BotFace
import com.nadi2.client.ui.speech.VoiceTyping
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What was asked from the screen and what came of it, one bot at a time, with a box to ask more. It is the bot's own
 * chat, of which only this is shown. While it is open each bot asked keeps what it was asked. For the drawing thread.
 */
@Stable
class AnswerPanel(
    scope: CoroutineScope,
    /** The bot that was asked, and its chat with the question. */
    bot: PointBot,
    chat: PointChat,
    /** Those that can be asked; null while nobody is signed in. */
    val bots: StateFlow<List<PointBot>?>,
    /** Holds the chat of a bot; null for one that is gone. */
    private val chatOf: (PointBot) -> PointChat?,
    val faceOf: suspend (botId: String) -> BotFace?,
    private val onOpenChat: (PointBot) -> Unit,
    /** The person is done with it. */
    val onClose: () -> Unit,
    /** Voice typing for the chat of a bot; null where it has none. */
    private val voiceOf: (PointBot) -> VoiceTyping? = { null },
) {
    class Talk(val bot: PointBot, val chat: PointChat)

    private val talks = LinkedHashMap<String, Talk>()
    private val mutableTalk = MutableStateFlow(begin(bot, chat))

    /** The bot asked now. */
    val talk: StateFlow<Talk> = mutableTalk.asStateFlow()

    /** Whether something in it waits for the person's answer. */
    val asks: Boolean get() = talk.value.chat.store.state.value.asksPerson || writing.asks

    private val question = PointSender(scope, onSent = ::sent, onAsking = ::openChat)
    val writing: PointWriting get() = question.writing

    init {
        writing.open = true
        writing.voice = voiceOf(bot)
    }

    private fun begin(bot: PointBot, chat: PointChat) = Talk(bot, chat).also {
        talks[bot.id] = it
        chat.follow()
    }

    /** What is written goes to [bot] instead. A question that may have reached the other one stays with it. */
    fun changeBot(bot: PointBot) {
        if (!question.free || bot.id == talk.value.bot.id) return
        val next = talks[bot.id] ?: chatOf(bot)?.let { begin(bot, it) } ?: return
        question.giveUp()
        writing.hush()
        writing.voice = voiceOf(next.bot)
        mutableTalk.value = next
    }

    /** Sends an ordinary message to the same chat, with what is being said. */
    fun send() = writing.sendSaid { question.send(talk.value.chat, emptyList()) }

    private fun sent() {
        writing.clear()
    }

    /** Goes on in the app, at the chat of the bot asked now. */
    fun openChat() = onOpenChat(talk.value.bot)

    /** The bot goes on. A question that failed is given up only when the person closed it, and is otherwise in the chat. */
    fun close(gaveUp: Boolean) {
        writing.hush()
        if (gaveUp) question.giveUp()
        talks.values.forEach { it.chat.close() }
    }
}
