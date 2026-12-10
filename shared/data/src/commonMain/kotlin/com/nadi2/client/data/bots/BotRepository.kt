package com.nadi2.client.data.bots

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.BotsGetResponse
import com.nadi2.client.api.app.MeResponse
import com.nadi2.client.api.app.ModelsListItem
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A bot as its profile shows it. */
data class BotProfile(
    val id: String,
    val name: String,
    val description: String,
    val instructions: String,
    /** The stored avatar value, usually `#RRGGBB`. */
    val color: String?,
    /** The bot's own model; both null when it follows the account's default. */
    val modelProvider: String?,
    val modelId: String?,
    /** Tell the person when a reply finishes. */
    val notifyOnFinish: Boolean,
) {
    val followsDefaultModel: Boolean get() = modelProvider == null || modelId == null
}

/** A model the bot can run on, from `GET /models`. */
data class ModelChoice(val provider: String, val id: String, val label: String, val recommended: Boolean) {
    /** Unique within a catalog, for list keys. */
    val key: String get() = "$provider/$id"

    /** The provider as a person reads it: "Amazon Bedrock" for `amazon-bedrock`. */
    val providerName: String get() = providerNames[provider] ?: provider.split('-', '_').joinToString(" ") { part -> words[part] ?: part.replaceFirstChar(Char::uppercaseChar) }

    private companion object {
        val providerNames = mapOf(
            "openrouter" to "OpenRouter",
            "github-copilot" to "GitHub Copilot",
            "huggingface" to "Hugging Face",
            "xai" to "xAI",
            "deepseek" to "DeepSeek",
            "ilmu" to "ILMU",
            "nvidia" to "NVIDIA",
            "vercel-ai-gateway" to "Vercel AI Gateway",
        )

        /** How the words of other provider ids are written: "openai-codex" is "OpenAI Codex". */
        val words = mapOf(
            "ai" to "AI",
            "openai" to "OpenAI",
            "opencode" to "OpenCode",
            "minimax" to "MiniMax",
            "moonshotai" to "Moonshot AI",
            "zai" to "Z.ai",
            "xiaomi" to "Xiaomi",
            "cn" to "CN",
            "ams" to "AMS",
            "sgp" to "SGP",
        )
    }
}

/** The models on offer and which one the account uses by default. */
data class ModelCatalog(val models: List<ModelChoice>, val defaultProvider: String?, val defaultModel: String?) {
    fun find(provider: String?, id: String?): ModelChoice? = models.firstOrNull { it.provider == provider && it.id == id }

    /** The model a bot that follows the default runs on, when the account names one. */
    val default: ModelChoice? get() = find(defaultProvider, defaultModel)

    /** Labels that more than one provider offers, which a list must tell apart by provider. */
    val sharedLabels: Set<String> by lazy { models.groupingBy { it.label }.eachCount().filterValues { it > 1 }.keys }

    /** The models whose name or provider has every word of [query] in it, in catalog order. */
    fun search(query: String): List<ModelChoice> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return models
        return models.filter { model ->
            val text = "${model.label} ${model.providerName} ${model.id}".lowercase()
            words.all { it in text }
        }
    }

    companion object {
        val EMPTY = ModelCatalog(emptyList(), null, null)
    }
}

/** What the New bot form sends. */
data class NewBot(
    val name: String,
    val description: String,
    val color: String,
    /** The body family (0-9) of the organic avatar; the server picks an id that draws it. */
    val avatarFamily: Int?,
)

/** A model change: back to the account's default, or one model. */
sealed interface ModelChange {
    data object Default : ModelChange

    data class To(val provider: String, val id: String) : ModelChange
}

/** Changes to a bot; null fields stay as they are. */
data class BotChanges(
    val name: String? = null,
    val description: String? = null,
    val instructions: String? = null,
    val color: String? = null,
    val model: ModelChange? = null,
    val notifyOnFinish: Boolean? = null,
    /** The instructions the editor opened, so a change made elsewhere meanwhile is not overwritten. */
    val expectedInstructions: String? = null,
) {
    val isEmpty: Boolean get() = this == BotChanges()
}

/** Reads and changes bots. */
interface BotRepository {
    suspend fun profile(botId: String): Nadi2Result<BotProfile>

    suspend fun models(): Nadi2Result<ModelCatalog>

    suspend fun create(bot: NewBot): Nadi2Result<BotProfile>

    suspend fun update(botId: String, changes: BotChanges): Nadi2Result<BotProfile>
}

/**
 * True when the server has no such App API route: it answers 404 or 405 before it looks at the
 * request. The App API of December 2026 can read bots but not create or change them.
 */
val Nadi2Error.isMissingRoute: Boolean
    get() = this is Nadi2Error.Http && (status == 405 || (status == 404 && (code == null || code == "NOT_FOUND")))

/**
 * Bots over the App API. Reading uses the generated client (`GET /bots/{botId}`, `GET /models`,
 * `GET /me`). Creating and changing a bot use `POST /bots` and `POST /bots/{botId}`, the routes
 * the App API would give the server's `bots.create` and `bots.update` procedures; the bodies are
 * those procedures' inputs. Servers without them answer 404, which [isMissingRoute] recognises.
 */
class AppApiBotRepository(private val transport: AppApiTransport) : BotRepository {
    private val api = Nadi2AppApi(transport)

    override suspend fun profile(botId: String): Nadi2Result<BotProfile> = api.botsGet(botId).map { it.toProfile() }

    override suspend fun models(): Nadi2Result<ModelCatalog> {
        val models = when (val result = api.modelsList()) {
            is Nadi2Result.Success -> result.value
            is Nadi2Result.Failure -> return result
        }
        // The default model is a nicety: without /me the picker still works.
        val me = (api.me() as? Nadi2Result.Success<MeResponse>)?.value
        return Nadi2Result.Success(ModelCatalog(models.toChoices(), me?.defaultProvider, me?.defaultModel))
    }

    override suspend fun create(bot: NewBot): Nadi2Result<BotProfile> {
        val body = buildJsonObject {
            put("name", bot.name.trim())
            put("description", bot.description.trim())
            put("color", bot.color)
            bot.avatarFamily?.let { put("avatarFamily", it) }
        }
        return transport.send("POST", "/bots", emptyList(), body, JsonObject.serializer(), BotsGetResponse.serializer()).map { it.toProfile() }
    }

    override suspend fun update(botId: String, changes: BotChanges): Nadi2Result<BotProfile> {
        val body = updateBody(botId, changes)
        return transport.send("POST", "/bots/$botId", emptyList(), body, JsonObject.serializer(), BotsGetResponse.serializer()).map { it.toProfile() }
    }

    companion object {
        /** The `bots.update` input for [changes]: only the fields that change, and both model fields together. */
        fun updateBody(botId: String, changes: BotChanges): JsonObject = buildJsonObject {
            put("botId", botId)
            changes.name?.let { put("name", it.trim()) }
            changes.description?.let { put("description", it.trim()) }
            changes.instructions?.let { put("instructions", it.trim()) }
            changes.expectedInstructions?.let { put("expectedInstructions", it) }
            changes.color?.let { put("color", it) }
            changes.notifyOnFinish?.let { put("notifyOnFinish", it) }
            when (val model = changes.model) {
                null -> Unit
                ModelChange.Default -> {
                    put("modelProvider", JsonNull)
                    put("modelId", JsonNull)
                }
                is ModelChange.To -> {
                    put("modelProvider", JsonPrimitive(model.provider))
                    put("modelId", JsonPrimitive(model.id))
                }
            }
        }

        /** Chat models a person can pick: no placeholders or decision-only models, recommended first. */
        fun List<ModelsListItem>.toChoices(): List<ModelChoice> = asSequence()
            .filter { it.placeholder != true && it.protocol != "decisions" }
            .map { ModelChoice(it.provider, it.id, it.label, it.recommended == true) }
            .distinctBy { it.provider to it.id }
            .sortedWith(compareByDescending<ModelChoice> { it.recommended }.thenBy { it.label.lowercase() })
            .toList()
    }
}

internal fun BotsGetResponse.toProfile() = BotProfile(
    id = id,
    name = name,
    description = description,
    instructions = instructions,
    color = color.ifBlank { null },
    modelProvider = modelProvider,
    modelId = modelId,
    notifyOnFinish = notifyOnFinish,
)
