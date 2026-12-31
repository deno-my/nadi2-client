package com.nadi2.client.ui.spaces

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The voice, models and approvals of a made-up server, which keeps the account's and each space's apart as the real
 * one does. A `scope` in a request says whose is meant. Without one, the voice is the account's, and models and
 * approvals are those that apply in the space. Connections and their keys are the account's alone.
 */
internal class FakeOwnSettings {
    class Copy(
        var voiceProvider: String? = null,
        var voice: String = "",
        var speechModel: String = "",
        var main: String? = null,
        var image: String? = null,
        var mode: String = "ask",
        val rules: LinkedHashMap<String, String> = linkedMapOf(),
    )

    val account = Copy()

    /** What each space has in place of the account's, by the space. */
    val ofSpaces = mutableMapOf<String, Copy>()

    /** The settings each of them has of its own. */
    val own = mutableMapOf<String, Set<String>>()

    /** The voice providers and the model connections the person has. */
    val voices = mutableSetOf("openai")
    val connections = mutableSetOf("openrouter")

    /** What was asked and sent, each with the scope it named: `POST /voice/voice space`. */
    val calls = CopyOnWriteArrayList<String>()

    private var made = 0

    fun ownSettings(space: String?): String = own[space ?: HOME].orEmpty().joinToString(",", "[", "]") { "\"$it\"" }

    /** The answer of a path below `/api/app`, or null for one that is not about these. */
    @Synchronized
    fun answer(method: String, path: String, query: (String) -> String?, body: String, askedIn: String?): String? {
        val space = askedIn ?: HOME
        val post = method == "POST"
        val sent = if (post && body.isNotEmpty()) Json.parseToJsonElement(body).jsonObject else JsonObject(emptyMap())
        fun field(name: String) = sent[name]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
        val scope = if (post) field("scope") else query("scope")
        fun copy(setting: String): Copy {
            val whose = scope ?: if (setting != "voice" && setting in own[space].orEmpty()) "space" else "account"
            return if (whose == "space") ofSpaces.getOrPut(space, ::Copy) else account
        }
        val last = path.substringAfterLast('/')
        val answer = when {
            path == "/space-settings" -> ownSettings(space)
            path == "/voice/voices" -> copy("voice").let { of ->
                if ((query("provider") ?: of.voiceProvider) == null) "[]" else """[{"id":"alloy","label":"Alloy"},{"id":"echo","label":"Echo"},{"id":"sage","label":"Sage"}]"""
            }
            path == "/voice/speech-models" -> """[{"id":"tts-1","label":"TTS-1"},{"id":"tts-2","label":"TTS-2"}]"""
            path == "/voice/lookup" -> """{"id":"${query("voiceId")}","label":"Found"}"""
            path.startsWith("/voice/") && last in setOf("settings", "connect", "disconnect", "voice", "speech-model") -> copy("voice").let { of ->
                when (last) {
                    "connect" -> {
                        voices += field("provider")!!
                        of.voiceProvider = field("provider")
                        of.voice = "alloy"
                    }
                    // The key goes, and with it what the account and every space chose.
                    "disconnect" -> {
                        voices -= field("provider")!!
                        for (each in ofSpaces.values + account) if (each.voiceProvider == field("provider")) each.voiceProvider = null
                    }
                    "voice" -> {
                        of.voiceProvider = field("provider")
                        of.voice = field("voiceId")!!
                    }
                    "speech-model" -> of.speechModel = field("speechModel")!!
                }
                voiceOf(of)
            }
            path == "/models" -> MODELS
            path == "/models/credentials" && post -> {
                connections += field("provider")!!
                if (field("makeDefault") == "true") copy("models").main = field("modelId") ?: "haiku"
                """{"id":"c-${field("provider")}"}"""
            }
            path == "/models/credentials" -> connections.joinToString(",", "[", "]") { """{"id":"c-$it","provider":"$it","label":"$it","hasKey":true,"isDefault":false}""" }
            path == "/models/media" || path.startsWith("/models/media/") -> copy("models").let { of ->
                if (post) of.image = field("modelId")
                val options = listOf("flux", "pixel", "canvas").joinToString(",") { """{"credentialId":"c1","modelId":"$it","label":"${it.replaceFirstChar(Char::uppercase)}","provider":"openrouter","connectionLabel":"OpenRouter"}""" }
                """{"image":{"options":[$options],"selected":${of.image?.let { """{"credentialId":"c1","modelId":"$it"}""" }}},"video":{"options":[],"selected":null}}"""
            }
            path.startsWith("/models/roles/") && last == "options" -> MODELS
            path.startsWith("/models/roles/") -> copy("models").let { of ->
                val main = last == "main"
                if (post && main && "primary" in sent) of.main = (sent["primary"] as? JsonObject)?.get("modelId")?.jsonPrimitive?.content
                """{"primary":${of.main?.takeIf { main }?.let { """{"provider":"openrouter","modelId":"$it"}""" }},"backups":[],"deploymentPrimary":null,"seesImages":true}"""
            }
            path == "/approvals/mode" -> copy("confirmations").let { of ->
                field("mode")?.let { of.mode = it }
                """{"mode":"${of.mode}","checkerAvailable":true}"""
            }
            path == "/approvals/rules/preview" -> """{"checked":true,"interpretation":"Read","effect":"deny"}"""
            path == "/approvals/rules" -> copy("confirmations").let { of ->
                if (post) "r${++made}".let { id ->
                    of.rules[id] = field("sentence")!!
                    rule(id, of.rules.getValue(id))
                } else """{"rules":[${of.rules.entries.joinToString(",") { (id, words) -> rule(id, words) }}]}"""
            }
            // A rule in words is found by its id, whoever has it.
            path.startsWith("/approvals/rules/") && last == "remove" -> {
                for (each in ofSpaces.values + account) each.rules -= path.split('/')[3]
                """{"ok":true}"""
            }
            path.startsWith("/approvals/rules/") -> {
                for (each in ofSpaces.values + account) if (last in each.rules) each.rules[last] = field("sentence")!!
                rule(last, field("sentence")!!)
            }
            path == "/approvals/spending-limit" -> """{"limit":null,"spent":0,"shown":false}"""
            else -> return null
        }
        calls += "$method $path ${scope ?: "none"}"
        return answer
    }

    private fun rule(id: String, words: String) =
        """{"id":"$id","kind":"sentence","sentence":${JsonPrimitive(words)},"effect":"deny","createdAt":"2026-12-10T07:12:00Z","appliesIn":["auto"]}"""

    private fun voiceOf(of: Copy): String {
        val providers = listOf("openai" to "OpenAI", "xai" to "xAI").joinToString(",") { (id, name) ->
            val mine = id == of.voiceProvider
            """{"id":"$id","name":"$name","connected":${id in voices},"voiceId":"${if (mine) of.voice else ""}","speechModel":"${if (mine) of.speechModel else ""}","takesSpeechModel":true,"takesVoiceId":true,"voiceLookup":true,"minKeyLength":8}"""
        }
        return """{"included":false,"transcribe":${of.voiceProvider != null},"realtime":false,"provider":${of.voiceProvider?.let { "\"$it\"" }},"voiceId":"${of.voice}","providers":[$providers]}"""
    }

    companion object {
        /** The space a request without one is in. */
        const val HOME = "home"

        private val MODELS = listOf("sonnet" to "Sonnet", "opus" to "Opus", "haiku" to "Haiku").joinToString(",", "[", "]") { (id, name) ->
            """{"provider":"openrouter","id":"$id","label":"$name","billing":"b","providerName":"OpenRouter"}"""
        }
    }
}
