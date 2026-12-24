package com.nadi2.client.data.siri

import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.api.LiveUpdate
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.ThreadsSendRequest
import com.nadi2.client.api.app.ThreadsSendResponse
import com.nadi2.client.api.threadUpdates
import com.nadi2.client.api.uploadFile
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.attachmentMimeType
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A bot as Siri and Shortcuts offer it; [id] is `spaceId/botId`. */
data class SiriBot(val id: String, val name: String)

/** A file a shortcut sends along. */
class SiriFile(val name: String, val mimeType: String?, val bytes: ByteArray)

/**
 * Messages to a bot from Siri and Shortcuts, sent as the message box sends them.
 *
 * @param lastChat the bot whose chat the app opened last, for a message that names none; null before any.
 */
class SiriChats(private val session: SiriSession, private val lastChat: () -> String?) {
    /** The bots of the Space the app showed last; empty when signed out or offline. */
    suspend fun bots(): List<SiriBot> = session.currentSpace()?.let { botsOf(it) }.orEmpty()

    /** The bots with these [ids], for a shortcut that names them, each looked for in its own Space. */
    suspend fun bots(ids: List<String>): List<SiriBot> = ids.mapNotNull(::spaceOf).distinct().flatMap { botsOf(it) }.filter { it.id in ids }

    private suspend fun botsOf(spaceId: String): List<SiriBot> =
        (session.api(spaceId)?.botsList() as? Nadi2Result.Success)?.value.orEmpty().map { SiriBot(siriId(spaceId, it.id), it.name) }

    /** Sends [text] to the bot [id], or to the one whose chat was opened last, and does not wait for what it says. */
    suspend fun message(id: String?, text: String, file: SiriFile? = null): SiriOutcome = deliver(id, text, file) { _, _, _ -> SiriOutcome.Started }

    /** Sends like [message], then waits for the reply about as long as Siri waits comfortably. */
    suspend fun ask(id: String?, text: String, file: SiriFile? = null): SiriOutcome = deliver(id, text, file, ::reply)

    @OptIn(ExperimentalUuidApi::class)
    private suspend fun deliver(id: String?, text: String, file: SiriFile?, then: suspend (Nadi2AppApi, String, ThreadsSendResponse) -> SiriOutcome): SiriOutcome {
        val target = id ?: lastChat()
        val transport = session.transport(target?.let(::spaceOf)) ?: return SiriOutcome.SignedOut
        val botId = target?.substringAfter('/') ?: return SiriOutcome.NoChat
        val api = Nadi2AppApi(transport)
        val files = file?.let {
            val mimeType = attachmentMimeType(it.name, it.mimeType) ?: "application/octet-stream"
            when (val stored = transport.uploadFile(botId, null, it.name, mimeType, "siri:${Uuid.random()}", BytesUploadBody(it.bytes))) {
                is Nadi2Result.Failure -> return session.outcomeOf(stored.error)
                is Nadi2Result.Success -> listOf(stored.value.id)
            }
        }
        val message = ThreadsSendRequest(botId = botId, text = text.trim(), artifactIds = files, imageHandling = files?.let { "confirm" }, clientNonce = "siri:${Uuid.random()}")
        return when (val sent = api.threadsSend(message)) {
            is Nadi2Result.Failure -> session.outcomeOf(sent.error)
            is Nadi2Result.Success -> then(api, botId, sent.value)
        }
    }

    private suspend fun reply(api: Nadi2AppApi, botId: String, sent: ThreadsSendResponse): SiriOutcome {
        // Everything after the message, so a reply that was finished before this listened counts too.
        val ended = withTimeoutOrNull(REPLY_WAIT) {
            api.threadUpdates(sent.seq, botId).firstOrNull { it is LiveUpdate.Event && it.value.runId == sent.runId && it.value.type in ENDS }
        }
        if (ended == null) return SiriOutcome.ReplyLater
        // The message was sent, so whatever goes wrong from here leaves the reply in the app.
        val chat = (withTimeoutOrNull(READ_WAIT) { api.threadsGet(botId) } as? Nadi2Result.Success)?.value ?: return SiriOutcome.ReplyLater
        if (chat.run?.id == sent.runId && chat.run?.status == "failed") return SiriOutcome.Failed
        val words = chat.messages.filter { it.runId == sent.runId && it.role == "bot" }
            .flatMap { it.blocks }.mapNotNull { ((it as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull }
            .joinToString("\n\n")
        return when {
            words.isNotBlank() -> SiriOutcome.Reply(words)
            chat.activeRuns.orEmpty().any { it.id == sent.runId } -> SiriOutcome.NeedsYou
            else -> SiriOutcome.ReplyLater
        }
    }

    private companion object {
        val REPLY_WAIT = 28.seconds
        val READ_WAIT = 5.seconds
        val ENDS = setOf("run.completed", "run.failed", "run.cancelled", "run.waiting_input", "computer.takeover.requested")
    }
}
