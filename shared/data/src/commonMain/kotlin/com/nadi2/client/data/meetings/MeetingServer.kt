package com.nadi2.client.data.meetings

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.core.map
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.voice.VoiceApi
import com.nadi2.client.data.voice.VoiceRecording
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What a recording needs of the server. */
interface MeetingServer {
    /** Who is signed in. */
    suspend fun user(): Nadi2Result<String>

    /** [chat] as it is now: which one it is, and who can read it. */
    suspend fun look(chat: MeetingChat): Nadi2Result<MeetingChat>

    /** Asks before speech may go to the voice service; the error when it may not. */
    suspend fun consent(spaceId: String?): Nadi2Error?

    /** The words in an M4A file. */
    suspend fun transcribe(spaceId: String?, audio: ByteArray): Nadi2Result<String>

    /** Sends one part of a transcript to [chat], and to no other: the server refuses it when the bot's chat is another one now. */
    suspend fun send(chat: MeetingChat, transcript: String, nonce: String): Nadi2Result<Unit>
}

/** The server that [session] is signed in to. */
class SessionMeetingServer(private val session: SessionManager) : MeetingServer {
    private var transports = emptyMap<Pair<String, String?>, AppApiTransport>()

    private fun transport(spaceId: String?): AppApiTransport {
        val key = session.config.baseUrl to spaceId
        return transports[key] ?: session.appTransport { spaceId }.also { transports = transports + (key to it) }
    }

    override suspend fun user(): Nadi2Result<String> = session.appApi().me().map { it.userId }

    override suspend fun look(chat: MeetingChat): Nadi2Result<MeetingChat> {
        val transport = transport(chat.spaceId)
        val head = transport.get("/thread/head", listOf("botId" to chat.botId), JsonObject.serializer())
        val bot = transport.get("/bots/${chat.botId.encodeURLPathPart()}", emptyList(), JsonObject.serializer())
        if (head is Nadi2Result.Failure) return head
        if (bot is Nadi2Result.Failure) return bot
        val privacy = when (bot.getOrNull()?.text("conversationMode")) {
            "private" -> ChatPrivacy.PRIVATE
            "shared" -> ChatPrivacy.SHARED
            else -> null
        }
        return Nadi2Result.Success(chat.copy(botName = bot.getOrNull()?.text("name") ?: chat.botName, threadId = head.getOrNull()?.text("threadId"), privacy = privacy))
    }

    override suspend fun consent(spaceId: String?): Nadi2Error? =
        transport(spaceId).let { session.consent.check(it, spaceId ?: session.homeSpace.value, "POST", "/voice/transcribe", JsonObject(emptyMap())) }

    override suspend fun transcribe(spaceId: String?, audio: ByteArray): Nadi2Result<String> =
        // No language: people in one room may speak several.
        VoiceApi(transport(spaceId)).transcribe(VoiceRecording(audio, MeetingAudio.M4A), language = null)

    override suspend fun send(chat: MeetingChat, transcript: String, nonce: String): Nadi2Result<Unit> = transport(chat.spaceId).send(
        "POST", "/thread/send", emptyList(),
        JsonObject(
            mapOf(
                "botId" to JsonPrimitive(chat.botId), "expectedThreadId" to JsonPrimitive(chat.threadId),
                "meetingTranscript" to JsonPrimitive(transcript), "clientNonce" to JsonPrimitive(nonce),
            ),
        ),
        JsonObject.serializer(), JsonElement.serializer(),
    ).map { }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
