package com.nadi2.client.data.calls

import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.ThreadsAnswerRequest
import com.nadi2.client.api.app.ThreadsSendRequest
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlinx.serialization.json.JsonPrimitive

/**
 * The [CallWork] of the call [callId] in [botId]'s chat. All of it stays in the chat the call began in:
 * when the bot moves to another one, the server refuses the next words instead of showing them there.
 * [api] and [calls] have to keep the space of the call, also when the person opens another one.
 */
class ChatCallWork(
    private val api: Nadi2AppApi,
    private val calls: CallApi,
    private val botId: String,
    private val callId: String,
    /** The chat as it is known now; null before it has loaded. */
    private val threadId: () -> String?,
) : CallWork {
    private var first: String? = null

    private fun chat(): String? = first ?: threadId().also { first = it }

    override suspend fun send(text: String): Nadi2Result<String> =
        api.threadsSend(ThreadsSendRequest(botId = botId, text = text, clientNonce = CallApi.newNonce(callId), expectedThreadId = chat())).map { it.runId }

    override suspend fun answer(runId: String, messageId: String, text: String): Nadi2Result<Unit> =
        api.threadsAnswer(ThreadsAnswerRequest(botId = botId, runId = runId, messageId = messageId, answer = JsonPrimitive(text))).map { }

    override suspend fun followUp(text: String): Nadi2Result<Unit> = calls.followUp(botId, text, CallApi.newNonce(callId), chat())

    override suspend fun end(seconds: Int): Nadi2Result<Unit> = calls.end(botId, callId, seconds)
}
