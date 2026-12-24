package com.nadi2.client.desktop.fake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Made-up model providers behind the `/models/...` routes: what can be connected and what is. */
class FakeProviders(
    /** The server can change the default models; an older one answers 404. */
    private val roles: Boolean = false,
) {
    private var main = Json.parseToJsonElement(
        """{"primary":{"provider":"anthropic","modelId":"claude-sonnet-5-5"},"backups":[{"provider":"openai-codex","modelId":"gpt-6-codex","credentialId":"c-chatgpt"},{"provider":"openrouter","modelId":"deepseek-v4","credentialId":"c-openrouter"}],"seesImages":true}""",
    ).jsonObject
    private val media = mutableMapOf("image" to "null", "video" to "null")

    private fun mediaView(): String {
        fun option(id: String, label: String) = """{"credentialId":"c-openrouter","modelId":"$id","label":"$label","provider":"openrouter","connectionLabel":"OpenRouter (Work)"}"""
        return """{"image":{"options":[${option("nano-banana-2", "Nano Banana 2")},${option("gpt-image-2", "GPT Image 2")}],"selected":${media["image"]}},
            "video":{"options":[${option("veo-4", "Veo 4")}],"selected":${media["video"]},"usesMainModel":true}}"""
    }

    /** What a request is answered with. */
    data class Answer(val body: String, val status: Int = 200)

    enum class SignIn { PENDING, READY, EXPIRED }

    private val connections = mutableListOf(
        connection("c-chatgpt", "openai-codex", "aina@example.com", "oauth", reconnect = true),
        connection("c-claude", "anthropic", "aina@example.com", "oauth"),
        connection("c-openrouter", "openrouter", "Work", "api_key", retention = true),
        connection("c-mistral", "mistral", "Mistral", "api_key"),
        connection("c-cerebras", "cerebras", "Cerebras", "api_key"),
        JsonObject(
            connection("c-server", "openai-compatible", "Office server", "openai_compatible") + buildJsonObject {
                put("baseUrl", "https://models.example.com/v1")
                put("modelId", "qwen3-32b")
            },
        ),
    )

    /** A key of these is refused, as a provider does. */
    var refuseKeys = false

    /** A saved key is checked forever. */
    var checking = false
    var signIn = SignIn.PENDING
    var serverAnswers = true

    /** Adds a second OpenRouter account. */
    fun addSecondAccount() {
        connections += connection("c-openrouter-2", "openrouter", "Personal", "api_key")
    }

    @Synchronized
    fun credentials(): String = JsonArray(connections).toString()

    @Synchronized
    fun answer(method: String, path: String, body: JsonObject): Answer? {
        val parts = path.removePrefix("/api/app/").split('/')
        fun text(key: String) = body[key]?.jsonPrimitive?.contentOrNull
        return when {
            path == "/api/app/billing/status" -> Answer("""{"access":true,"balanceUsd":12.4}""")
            path == "/api/app/models" -> Answer(MODELS)
            roles && path == "/api/app/models/media" -> Answer(mediaView())
            roles && parts.getOrNull(1) == "media" -> {
                media[parts[2]] = if (text("modelId") == null) "null" else body.toString()
                Answer(mediaView())
            }
            roles && path.endsWith("/options") -> Answer(MODELS)
            roles && parts.getOrNull(1) == "roles" -> {
                if (parts[2] != "main") return Answer("""{"primary":null,"backups":[]}""")
                main = JsonObject(main + body.filterKeys { it == "primary" || it == "backups" })
                Answer(main.toString())
            }
            path == "/api/app/models/credentials" && method == "GET" -> Answer(credentials())
            path == "/api/app/models/credentials" -> {
                if (refuseKeys) return Answer("""{"message":"API key was rejected by the provider.","code":"BAD_REQUEST","status":400}""", 400)
                val old = text("credentialId")
                val id = old ?: "c-new-${connections.size}"
                val provider = text("provider").orEmpty()
                val before = connections.firstOrNull { it["id"]?.jsonPrimitive?.content == id }
                connections.removeAll { it["id"]?.jsonPrimitive?.content == id }
                val made = JsonObject(
                    (before ?: connection(id, provider, text("label") ?: provider, if (provider == "openai-compatible") "openai_compatible" else "api_key")) +
                        body.filterKeys { it in setOf("modelId", "baseUrl", "zeroDataRetention", "apiProtocol", "enabledModelIds") },
                )
                connections += made
                Answer(made.toString())
            }
            path == "/api/app/models/probe" ->
                if (serverAnswers) Answer("""{"models":["qwen3-32b","llama-4-scout","gemma-3-27b"]}""") else Answer("""{"message":"Could not reach this model server","code":"BAD_REQUEST","status":400}""", 400)
            path == "/api/app/models/sign-in" -> {
                val codex = text("provider") == "openai-codex"
                Answer(
                    if (codex) """{"loginId":"login","type":"device-code","verificationUri":"https://auth.openai.com/codex/device","userCode":"WDJB-MJHT","expiresInSeconds":900,"intervalSeconds":5}"""
                    else """{"loginId":"login","type":"auth-url","verificationUri":"https://claude.ai/oauth/authorize","expiresInSeconds":900}""",
                )
            }
            parts.getOrNull(1) == "sign-in" -> when (parts.getOrNull(3)) {
                null -> Answer(
                    when (signIn) {
                        SignIn.PENDING -> """{"status":"pending"}"""
                        SignIn.READY -> """{"status":"ready"}"""
                        SignIn.EXPIRED -> """{"status":"error","error":"This code expired. Start again."}"""
                    },
                )
                "finish" -> {
                    val made = connection("c-signed-in", "openai-codex", "aina@example.com", "oauth")
                    connections += made
                    Answer(made.toString())
                }
                else -> OK
            }
            parts.getOrNull(1) == "credentials" && parts.size == 4 -> {
                val id = parts[2]
                val index = connections.indexOfFirst { it["id"]?.jsonPrimitive?.content == id }
                when (parts[3]) {
                    "remove-preview" -> Answer("""{"mainModel":false,"otherChoice":true,"usedBy":["Travel planner","Researcher"],"usedByTotal":2}""")
                    "remove" -> OK.also { connections.removeAt(index) }
                    "rename" -> OK.also { connections[index] = JsonObject(connections[index] + ("label" to JsonPrimitive(text("label")))) }
                    else -> OK
                }
            }
            else -> null
        }
    }

    private companion object {
        val OK = Answer("""{"ok":true}""")

        fun connection(id: String, provider: String, label: String, kind: String, reconnect: Boolean = false, retention: Boolean = false) = buildJsonObject {
            put("id", id)
            put("provider", provider)
            put("label", label)
            put("authKind", kind)
            put("hasKey", kind == "api_key")
            put("isDefault", false)
            if (reconnect) put("reconnectRequired", true)
            if (retention) put("zeroDataRetention", true)
        }

        fun offer(provider: String, name: String, id: String = "$provider-model", label: String = "$name model", more: String = "") =
            """{"provider":"$provider","id":"$id","label":"$label","providerName":"$name","billing":"Uses your key","thinkingLevels":["off","low","medium","high"]$more}"""

        val MODELS = buildList {
            for ((id, label) in listOf("claude-sonnet-5-5" to "Claude Sonnet 5.5", "claude-opus-5-5" to "Claude Opus 5.5", "claude-haiku-5-5" to "Claude Haiku 5.5", "gemini-3-pro" to "Gemini 3 Pro", "gpt-5-2" to "GPT-5.2")) {
                add(offer("anthropic", "Nadi Bot Credit", id, label, ""","managed":true,"ownKeyProviderName":"Anthropic","auth":"both","subscriptionName":"Claude subscription","oauthLabel":"Sign in with Claude""""))
            }
            add(
                offer(
                    "openai-codex", "ChatGPT subscription", "gpt-6-codex", "GPT-6 Codex",
                    ""","auth":"oauth","subscription":true,"subscriptionName":"ChatGPT subscription","oauthLabel":"Sign in with ChatGPT",""" +
                        """"signInSetup":{"label":"Turn on device code sign-in in ChatGPT security settings","url":"https://chatgpt.com/#settings/Security","note":"Workspace accounts need an admin to turn this on."}""",
                ),
            )
            for ((id, label) in listOf("claude-haiku-5.5" to "Claude Haiku 5.5", "claude-opus-5.5" to "Claude Opus 5.5", "claude-sonnet-5.5" to "Claude Sonnet 5.5", "deepseek-v4" to "DeepSeek V4")) {
                add(offer("openrouter", "OpenRouter", id, label, ""","dataRetentionControl":true,"contextWindow":200000,"maxTokens":64000"""))
            }
            add(offer("openai", "OpenAI", "gpt-6", "GPT-6"))
            add(offer("google", "Google Gemini", "gemini-3-pro", "Gemini 3 Pro"))
            add(offer("cloudflare-ai-gateway", "Cloudflare AI Gateway", more = ""","routingFields":["accountId","gatewayId"]"""))
            for ((id, name) in listOf("amazon-bedrock" to "Amazon Bedrock", "cerebras" to "Cerebras", "deepseek" to "DeepSeek", "groq" to "Groq", "mistral" to "Mistral", "xai" to "xAI")) add(offer(id, name))
            add(offer("openai-compatible", "OpenAI-compatible", "custom", "Custom", ""","placeholder":true"""))
        }.joinToString(",", "[", "]")
    }
}
