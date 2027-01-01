package com.nadi2.client.desktop.fake

import com.nadi2.client.data.voice.VoiceRecording
import com.nadi2.client.ui.speech.VoiceRecorder
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.Deferred

/** Made-up voice settings and who gets the person's content, below `/voice` and `/ai-consent`. No provider is ever asked. */
class FakeVoice {
    /** Null with none in use, where the server's own voice speaks. */
    @Volatile
    var provider: String? = "openai"

    /** Others with a saved key. */
    @Volatile
    var saved: Set<String> = emptySet()

    /** The same as [provider] for a space with a voice of its own. */
    @Volatile
    var ofSpace: String? = null

    /** The person has not answered yet. */
    @Volatile
    var asks = false

    /** Whether a recording can be transcribed now. */
    @Volatile
    var transcribes = true

    /** What the next recording says, for a call. Without it neither words nor a voice ever come. */
    @Volatile
    var heard: String? = null

    /** Whether the voice can hold a live call. */
    @Volatile
    var realtime = false

    /** The live call that goes on. */
    @Volatile
    var line: FakeCallLine? = null

    /** The status that answers instead of a line. */
    @Volatile
    var lineRefusal: Int? = null

    /** Why a line closes as soon as it is open. */
    @Volatile
    var lineEnds: String? = null

    fun reset() {
        realtime = false
        line = null
        lineRefusal = null
        lineEnds = null
        heard = null
        provider = "openai"
        saved = emptySet()
        ofSpace = null
        asks = false
        transcribes = true
    }

    /** The answer below `/api/app`, or null for a path that is not about these. The voice is the account's, or that of a space's own copy, [ofSpace], where [inSpace] asks for it. */
    fun answer(path: String, inSpace: Boolean): String? = when (path) {
        "voice/voices" -> """[{"id":"alloy","label":"Alloy","description":"Neutral"},{"id":"coral","label":"Coral","description":"Warm"},{"id":"sage","label":"Sage","description":"Calm"}]"""
        "voice/speech-models" -> """[{"id":"gpt-4o-mini-tts","label":"GPT-4o mini TTS"},{"id":"tts-1-hd","label":"TTS-1 HD"}]"""
        "voice/settings" -> if (!inSpace) settings(provider) else if (ofSpace != null) settings(ofSpace, inSpace = true) else """{"included":false,"transcribe":false,"realtime":false,"provider":null,"voiceId":"","providers":[]}"""
        "calls/ticket" -> """{"ticket":"made-up"}"""
        "ai-consent" -> sharing(allowed = !asks)
        "ai-consent/allow", "ai-consent/revoke", "ai-consent/decline" -> sharing(allowed = true)
        else -> null
    }

    private fun settings(provider: String?, inSpace: Boolean = false): String {
        fun one(id: String, name: String, more: String = "") = """{"id":"$id","name":"$name","connected":${id == provider || id in saved},"minKeyLength":8,"transcribe":true$more}"""
        val speech = ""","takesSpeechModel":true,"defaultSpeechModel":"gpt-4o-mini-tts","voiceId":"${if (provider == "openai") "coral" else ""}""""
        val all = listOf(
            one("openai", "OpenAI", speech),
            one("google", "Google Gemini", ""","modelConnections":[{"id":"c1","label":"Google AI Studio"}]"""),
            one("xai", "xAI", ""","takesVoiceId":true,"voiceLookup":true,"voiceId":"${if (provider == "xai" || "xai" in saved) "sage" else ""}""""),
        )
        // As the real server: its own voice is in use while none of the person's is, and a space with a voice of its own has none.
        return """{"included":${provider == null},"includedAvailable":${!inSpace},"transcribe":$transcribes,"realtime":$realtime,"provider":${provider?.let { "\"$it\"" }},"voiceId":"coral","providers":[${all.joinToString(",")}]}"""
    }

    private fun sharing(allowed: Boolean) = """{"scope":"s","version":"v1","privacyUrl":"https://nadi.example/privacy","recipients":[
        {"key":"m1","name":"OpenRouter","use":"model","allowed":$allowed,"detail":"Used by Writer and 2 more bots","privacyUrl":"https://openrouter.ai/privacy"},
        {"key":"v1","name":"OpenAI","use":"voice","allowed":$allowed,"privacyUrl":"https://openai.com/policies/privacy-policy"},
        {"key":"e1","name":"Voyage AI","use":"memory","allowed":$allowed,"optional":true,"privacyUrl":"https://www.voyageai.com/privacy"}]}"""
}

/** A microphone for pictures: a made-up voice, and never the computer's own. */
class FakeRecorder(private val allowed: Boolean = true) : VoiceRecorder {
    override suspend fun allowed() = allowed

    override suspend fun record(stop: Deferred<Unit>, onLevel: (Float) -> Unit): VoiceRecording {
        repeat(90) { onLevel(abs(sin(it * 0.55f) * sin(it * 0.13f + 1f)) * 0.95f) }
        stop.await()
        return VoiceRecording(ByteArray(4), "audio/m4a")
    }
}
