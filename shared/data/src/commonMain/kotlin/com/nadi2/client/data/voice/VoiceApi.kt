package com.nadi2.client.data.voice

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.spaces.SpacesApi
import com.nadi2.client.data.spaces.spaceHasOwn
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Something said into the microphone. */
class VoiceRecording(val bytes: ByteArray, val mimeType: String)

/** A voice or a speech model to choose. */
@Serializable
data class VoiceOption(val id: String, val label: String, val description: String? = null)

/** A model connection of the person's that voice can use instead of a key. */
@Serializable
data class VoiceConnection(val id: String, val label: String)

@Serializable
data class VoiceProvider(
    val id: String,
    val name: String,
    val connected: Boolean = false,
    /** It uses a model connection, not a key of its own. */
    val linked: Boolean = false,
    val transcribe: Boolean = false,
    val voiceId: String = "",
    val speechModel: String = "",
    val takesSpeechModel: Boolean = false,
    val defaultSpeechModel: String? = null,
    /** A pasted voice id can be used, and with [voiceLookup] checked first. */
    val takesVoiceId: Boolean = false,
    val voiceLookup: Boolean = false,
    val modelConnections: List<VoiceConnection> = emptyList(),
    /** False for a server of the person's own, whose address is set on the web. */
    val takesKey: Boolean = true,
    val minKeyLength: Int = 0,
) {
    /** Its name in the app: short, as people know it. */
    val label: String get() = if (id == "google") "Gemini" else name
}

/** What speaks and transcribes for the account. */
@Serializable
data class VoiceSettings(
    /** The server speaks without a connection, free on every plan. False while one of the person's own is in use. */
    val included: Boolean = false,
    /** It can be switched to, also while one of the person's own is in use. Null from a server that does not say, which has no [VoiceApi.use] either. */
    val includedAvailable: Boolean? = null,
    /** A recording can be transcribed now. */
    val transcribe: Boolean = false,
    /** The voice in use can hold a live call. False from a server that does not say. */
    val realtime: Boolean = false,
    /** The connection in use; null when there is none, also while others are connected. */
    val provider: String? = null,
    val voiceId: String = "",
    val providers: List<VoiceProvider> = emptyList(),
) {
    /** A call is live only over a voice of the person's own that can do it. The included one goes turn by turn. */
    val live: Boolean get() = realtime && provider in LIVE_PROVIDERS
}

private val LIVE_PROVIDERS = setOf("openai", "google", "xai")

@Serializable
private data class Transcript(val text: String = "")

/**
 * The App API's voice: what is connected, and a recording as words. The settings read and changed are the account's,
 * or with [ofSpace] the own ones of the space [transport] acts in. A connection itself is always the account's.
 */
class VoiceApi(private val transport: AppApiTransport, ofSpace: Boolean = false) {
    private val whose = if (ofSpace) SPACE else ACCOUNT

    /** What speaks for the account, or for the space. For the one of them that applies in a space, see [settingsInUse]. */
    suspend fun settings(): Nadi2Result<VoiceSettings> = settings(whose)

    /** What speaks in the space: its own voice when it has that setting, also with nothing connected, and else the account's. */
    suspend fun settingsInUse(): Nadi2Result<VoiceSettings> = inUse(::settings)

    /** The voices to choose from for a bot of the space, of the provider [settingsInUse] names. */
    suspend fun voicesInUse(): Nadi2Result<List<VoiceOption>> = inUse { voices(null, it) }

    private suspend fun <T> inUse(read: suspend (scope: String) -> Nadi2Result<T>): Nadi2Result<T> = when (val own = transport.spaceHasOwn(SpacesApi.OWN_VOICE)) {
        is Nadi2Result.Failure -> own
        is Nadi2Result.Success -> read(if (own.value) SPACE else ACCOUNT)
    }

    private suspend fun settings(scope: String): Nadi2Result<VoiceSettings> =
        transport.get("/voice/settings", listOf("scope" to scope), VoiceSettings.serializer())

    /** Connects [provider] and uses it, or replaces its key. Every change answers the settings after it. */
    suspend fun connect(provider: String, apiKey: String): Nadi2Result<VoiceSettings> = change("connect", "provider" to provider, "apiKey" to apiKey.trim())

    suspend fun connectWith(provider: String, connection: VoiceConnection): Nadi2Result<VoiceSettings> = change("connect", "provider" to provider, "modelConnectionId" to connection.id)

    /** Removes the connection from the account and from every space, also with [ofSpace]: the server has no other way. */
    suspend fun disconnect(provider: String): Nadi2Result<VoiceSettings> = change("disconnect", "provider" to provider)

    /** Switches to a connected [provider] as it was left, or with null to the server's own voice. No key is sent, and none is removed. */
    suspend fun use(provider: String?): Nadi2Result<VoiceSettings> = change("use", "provider" to provider)

    /** Speaks with this voice of a connected provider, from now on. */
    suspend fun setVoice(provider: String, voiceId: String): Nadi2Result<VoiceSettings> = change("voice", "provider" to provider, "voiceId" to voiceId)

    /** Empty goes back to the provider's default. */
    suspend fun setSpeechModel(provider: String, model: String): Nadi2Result<VoiceSettings> = change("speech-model", "provider" to provider, "speechModel" to model)

    /** The voices of a connected provider, or of the one in use. */
    suspend fun voices(provider: String? = null): Nadi2Result<List<VoiceOption>> = voices(provider, whose)

    private suspend fun voices(provider: String?, scope: String): Nadi2Result<List<VoiceOption>> =
        transport.get("/voice/voices", listOf("provider" to provider, "scope" to scope), ListSerializer(VoiceOption.serializer()))

    suspend fun speechModels(provider: String): Nadi2Result<List<VoiceOption>> =
        transport.get("/voice/speech-models", listOf("provider" to provider, "scope" to whose), ListSerializer(VoiceOption.serializer()))

    /** Checks a pasted voice id with its provider. */
    suspend fun lookup(provider: String, voiceId: String): Nadi2Result<VoiceOption> =
        transport.get("/voice/lookup", listOf("provider" to provider, "voiceId" to voiceId.trim(), "scope" to whose), VoiceOption.serializer())

    /** The words in [recording], empty when it holds none. [language] is the one to expect, such as `ms`, and [callId] the call it was said in. */
    @OptIn(ExperimentalEncodingApi::class)
    suspend fun transcribe(recording: VoiceRecording, language: String?, callId: String? = null): Nadi2Result<String> {
        val body = listOfNotNull("audioBase64" to Base64.encode(recording.bytes), "mimeType" to recording.mimeType, language?.let { "language" to it }, callId?.let { "callId" to it })
        return withTimeoutOrNull(ANSWER_TIME) { transport.send("POST", "/voice/transcribe", emptyList(), json(body), JsonObject.serializer(), Transcript.serializer()) }
            ?.map { it.text.trim() }
            ?: Nadi2Result.Failure(Nadi2Error.Http(408, "Transcription request timed out.", TIMED_OUT))
    }

    private suspend fun change(path: String, vararg fields: Pair<String, String?>): Nadi2Result<VoiceSettings> =
        transport.send("POST", "/voice/$path", emptyList(), json(fields.toList() + ("scope" to whose)), JsonObject.serializer(), VoiceSettings.serializer())

    private fun json(fields: List<Pair<String, String?>>) = JsonObject(fields.associate { (name, value) -> name to JsonPrimitive(value) })

    companion object {
        const val TIMED_OUT = "TRANSCRIPTION_TIMED_OUT"
        private const val ACCOUNT = "account"
        private const val SPACE = "space"
        private val ANSWER_TIME = 70.seconds
    }
}
