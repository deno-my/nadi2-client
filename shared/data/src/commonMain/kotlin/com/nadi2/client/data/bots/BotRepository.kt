package com.nadi2.client.data.bots

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.BotsGetResponse
import com.nadi2.client.api.app.BotsModelsSaveRequest
import com.nadi2.client.api.app.BotsRemoveRequest
import com.nadi2.client.api.app.MeResponse
import com.nadi2.client.api.app.ModelsListItem
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.artifacts.ArtifactsApi
import com.nadi2.client.data.memory.AppApiMemory
import com.nadi2.client.data.memory.MemoryApi
import com.nadi2.client.data.memory.MemorySuggestionsApi
import com.nadi2.client.data.models.OPENAI_COMPATIBLE
import com.nadi2.client.data.openwork.OpenWorkApi
import com.nadi2.client.data.routines.RoutinesApi
import io.ktor.http.encodeURLPathPart
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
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
    /** The stored avatar value: `#RRGGBB`, `#RRGGBB::shape_N`, or a photo (see [isBotPhoto]). */
    val color: String?,
    /** The bot's own model; both null when it follows the account's default. */
    val modelProvider: String?,
    val modelId: String?,
    /** The connection its model runs on, when the server names it. */
    val modelCredentialId: String? = null,
    /** How hard the model thinks (`off`, `low`, `medium`, `high`, ...); null leaves it to the model. */
    val thinkingLevel: String? = null,
    /** Tell the person when a reply finishes. */
    val notifyOnFinish: Boolean,
    /** The bot is in the logo avatar set (see [isLogoAvatarSet]). */
    val logoAvatar: Boolean = false,
    val settings: BotSettings = BotSettings(),
) {
    val followsDefaultModel: Boolean get() = modelProvider == null || modelId == null

    /** The bot's photo, when it has one instead of a colour. */
    val photo: String? get() = color?.takeIf(::isBotPhoto)
}

/** Where the server serves bot photos; the roster sends a photo as a path under it. */
const val BOT_PHOTO_PATH: String = "/api/v1/bot-avatars/"

/** The longest avatar value the server stores (`BOT_AVATAR_VALUE_MAX_LENGTH`): a photo must shrink to fit. */
const val BOT_PHOTO_MAX_LENGTH: Int = 200_000

/** True when a bot's avatar value is a photo: a `data:image/...` URL, or the server's file path for one. */
fun isBotPhoto(value: String): Boolean = value.startsWith("data:image/") || value.startsWith(BOT_PHOTO_PATH)

/** True for the server's avatar set that draws the Nadi2 tile; every other value is the drawn bodies. */
fun isLogoAvatarSet(set: String?): Boolean = set == "nadi2"

/** A bot that was archived: it left the chat list, and its chat and memories are kept. */
data class ArchivedBot(
    val id: String,
    val name: String,
    val color: String?,
    /** The last message of its chat. */
    val preview: String,
    /** When its chat last changed, as the server wrote it (ISO 8601). */
    val updatedAt: String?,
    /** The space the bot is in; restoring it or reading its chat names it. */
    val spaceId: String? = null,
    val logoAvatar: Boolean = false,
)

/** A model the bot can run on, from `GET /models`. */
data class ModelChoice(
    val provider: String,
    val id: String,
    val label: String,
    val recommended: Boolean,
    /** Runs on Nadi Bot Credit rather than the person's own key. */
    val credit: Boolean = false,
    /** The server runs it without a key of the person's own. */
    val managed: Boolean = credit,
    /** The server's name for the provider. */
    val serverProviderName: String? = null,
    /** The thinking levels it can run at; empty when it has none or the server does not say. */
    val thinkingLevels: List<String> = emptyList(),
    /** The provider is used by signing in to it, not with a key. */
    val signsIn: Boolean = false,
    /** Names the credit that pays for it, where a save has to. */
    val creditOfferingId: String? = null,
) {
    /** Unique within a catalog, for list keys. */
    val key: String get() = "$provider/$id"

    /** The id of the [ModelAccount] it belongs to. */
    val accountId: String get() = if (credit) ModelAccount.CREDIT else canonicalProvider(provider)

    /** The label without the maker routers put before it: "Claude Opus 5.5" for "Anthropic: Claude Opus 5.5". */
    val name: String get() = label.substringAfter(": ", "").ifBlank { label }

    /** The provider as a person reads it: "Amazon Bedrock" for `amazon-bedrock`. */
    val providerName: String get() = serverProviderName ?: providerNames[provider] ?: provider.split('-', '_').joinToString(" ") { part -> words[part] ?: part.replaceFirstChar(Char::uppercaseChar) }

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

/** One connection of a provider; [label] is what it is called. */
data class ConnectedAccount(
    val id: String,
    val provider: String,
    val label: String,
    /** The models switched on for a custom server, which `GET /models` does not list. */
    val serverModels: List<String> = emptyList(),
)

/** The providers whose models the person can run with a connection of their own. */
data class ConnectedProviders(
    val ids: Set<String>,
    /** False when the server does not list connections, so [ids] is a guess: the providers the space's bots use. */
    val known: Boolean,
    /** Each connection, as a provider can have several; empty when they are not known. */
    val connections: List<ConnectedAccount> = emptyList(),
) {
    companion object {
        val UNKNOWN = ConnectedProviders(emptySet(), known = false)
    }
}

/** The models on offer, which one the account uses by default, and the providers it has connected. */
data class ModelCatalog(
    val models: List<ModelChoice>,
    val defaultProvider: String?,
    val defaultModel: String?,
    val connected: ConnectedProviders = ConnectedProviders.UNKNOWN,
) {
    fun find(provider: String?, id: String?): ModelChoice? {
        if (provider == null || id == null) return null
        return byId[canonicalProvider(provider) to id]
    }

    private val byId: Map<Pair<String, String>, ModelChoice> by lazy {
        HashMap<Pair<String, String>, ModelChoice>().also { map -> models.forEach { map.getOrPut(canonicalProvider(it.provider) to it.id) { it } } }
    }

    /** Every account with its models: Nadi Bot Credit first, then the providers by name. */
    val accounts: List<ModelAccount> by lazy {
        models.groupBy { it.accountId }
            .map { (id, models) -> ModelAccount(id, if (id == ModelAccount.CREDIT) CREDIT_NAME else models.first().providerName, models) }
            .sortedWith(compareByDescending<ModelAccount> { it.isCredit }.thenBy { it.name.lowercase() })
    }

    /**
     * The accounts to pick models from: Nadi Bot Credit and the connected providers. Of a provider
     * that is not connected, only the models the server runs without a key are offered.
     *
     * When the server does not say what is connected, a provider also counts when the default
     * model is on it or it is one of [inUse], the providers the bot itself uses.
     */
    fun accountsToPick(inUse: Set<String> = emptySet()): List<ModelAccount> {
        val ids = (if (connected.known) connected.ids else connected.ids + inUse).mapTo(HashSet()) { canonicalProvider(it) }
        if (!connected.known) default?.let { ids += it.accountId }
        return accounts.mapNotNull { account ->
            if (account.isCredit || account.id in ids) return@mapNotNull account
            if (!connected.known) return@mapNotNull account.takeIf { it.models.any(ModelChoice::managed) }
            account.models.filter { it.managed }.ifEmpty { null }?.let { account.copy(models = it) }
        }.flatMap(::perConnection)
    }

    /** The account once for each of its provider's connections, named apart when there are several. */
    private fun perConnection(account: ModelAccount): List<ModelAccount> {
        if (account.isCredit) return listOf(account)
        val own = connectionsOf(account.id)
        fun label(connection: ConnectedAccount) = connection.labelIn(account.name)
        if (own.size < 2) return listOf(account.copy(label = own.firstOrNull()?.let(::label)))
        // The server lists the one changed last first, and runs a model with no connection named on it.
        val unnamed = own.first()
        return own.sortedWith(compareBy<ConnectedAccount> { label(it) != null }.thenBy { it.label.lowercase() }).mapIndexed { index, connection ->
            val label = label(connection)
            account.copy(
                id = "${account.id} ${connection.id}",
                models = if (connection.provider == OPENAI_COMPATIBLE) account.models.filter { it.id in connection.serverModels } else account.models,
                credentialId = connection.id,
                label = label,
                // "2" for "OpenRouter 2", "W" for "Work".
                badge = if (index == 0) null else (label?.removePrefix(account.name)?.trim()?.ifEmpty { null } ?: "${index + 1}").take(1).uppercase(),
                runsUnnamed = connection === unnamed,
            )
        }
    }

    private fun connectionsOf(provider: String) = connected.connections.filter { canonicalProvider(it.provider) == canonicalProvider(provider) }

    private fun ConnectedAccount.labelIn(providerName: String): String? = label.trim().takeUnless { it.isEmpty() || it == provider || it == providerName }

    /** What runs [model], without its models: Nadi Bot Credit, or the connection it names or else the server would take. */
    fun sourceOf(model: BotModel): ModelAccount {
        val choice = find(model.provider, model.modelId)
        if (model.creditOfferingId != null || model.credentialId == null && choice?.credit == true) return ModelAccount(ModelAccount.CREDIT, CREDIT_NAME, emptyList())
        val own = connectionsOf(model.provider)
        val connection = own.firstOrNull { it.id == model.credentialId } ?: own.firstOrNull()
        val name = (choice ?: ModelChoice(model.provider, model.modelId, model.modelId, recommended = false)).providerName
        // The email of the only sign-in says nothing here.
        val label = connection?.labelIn(name)?.takeUnless { own.size == 1 && '@' in it }
        return ModelAccount(canonicalProvider(model.provider), name, emptyList(), credentialId = connection?.id, label = label)
    }

    /** The one of [accounts] that runs on a connection; null until the catalog has that connection. */
    fun accountOn(connectionId: String, accounts: List<ModelAccount>): ModelAccount? {
        val connection = connected.connections.firstOrNull { it.id == connectionId } ?: return null
        return accounts.firstOrNull { it.credentialId == connectionId }
            ?: accounts.firstOrNull { it.credentialId == null && it.provider == canonicalProvider(connection.provider) }
    }

    /** The account a model belongs to, also when it is not one of [models]. */
    fun accountOf(provider: String, id: String): ModelAccount? = choiceOf(provider, id).accountId.let { account -> accounts.firstOrNull { it.id == account } }

    /** The model with that id. One that is not in [models] has its id for a label. */
    fun choiceOf(provider: String, id: String): ModelChoice = find(provider, id) ?: ModelChoice(provider, id, id, recommended = false)

    /** The model a bot that follows the default runs on, when the account names one. */
    val default: ModelChoice? get() = find(defaultProvider, defaultModel)

    /** What to call that model, also when it is not one of [models]. Null when the account names none. */
    val defaultName: String? get() = defaultModel?.let { nameOf(defaultProvider, it) }

    /** That model, also when it is not one of [models]. Null when the account names none. */
    val defaultChoice: ModelChoice? get() = defaultModel?.let { choiceOf(defaultProvider.orEmpty(), it) }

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
        /** A product name, the same in every language. */
        const val CREDIT_NAME: String = "Nadi Bot Credit"

        val EMPTY = ModelCatalog(emptyList(), null, null)
    }
}

/** What the New bot form sends. */
data class NewBot(
    val name: String,
    /** A `#RRGGBB` colour, or a photo as a `data:image/...` URL. */
    val color: String,
    /** The body family (0-9) of the organic avatar; the server picks an id that draws it. */
    val avatarFamily: Int?,
    val instructions: String = "",
    /** The bot's own model; null follows the account's default. */
    val model: ModelChange.To? = null,
    /** How hard [model] thinks; null leaves it to the model. */
    val thinkingLevel: String? = null,
)

/** A model change: back to the account's default, or one model. */
sealed interface ModelChange {
    data object Default : ModelChange

    /** [credentialId] names the connection, when its provider has several. */
    data class To(val provider: String, val id: String, val credentialId: String? = null) : ModelChange
}

/** A thinking change: [level] is `off`, `low`, `medium` or `high`, or null to leave it to the model. */
data class ThinkingChange(val level: String?)

/** Changes to a bot; null fields stay as they are. */
data class BotChanges(
    val name: String? = null,
    val description: String? = null,
    val instructions: String? = null,
    /** A `#RRGGBB` colour or a photo `data:image/...` URL; either replaces the other. */
    val color: String? = null,
    val model: ModelChange? = null,
    val thinking: ThinkingChange? = null,
    val notifyOnFinish: Boolean? = null,
    val pinned: Boolean? = null,
    val section: SectionChange? = null,
    /** The instructions the editor opened, so a change made elsewhere meanwhile is not overwritten. */
    val expectedInstructions: String? = null,
    /** Any switch but [BotSwitch.OWN_COMPUTER], which [BotRepository.setSwitch] changes on its own. */
    val switch: SwitchChange? = null,
    /** Every member gets a chat of their own with the bot, or all share one. */
    val privateChats: Boolean? = null,
    val tools: ToolsChange? = null,
    val voice: BotVoice? = null,
) {
    val isEmpty: Boolean get() = this == BotChanges()
}

/** The voice a bot speaks in, or the account's with null. */
data class BotVoice(val id: String?)

/** Everything that is off for the bot from now on, and what was off when the person looked. */
data class ToolsChange(val off: List<String>, val expected: List<String>)

/** Puts the bot's chat in the section [id] of its space, or in none with null. */
data class SectionChange(val id: String?)

/** Reads and changes bots. */
interface BotRepository {
    suspend fun profile(botId: String): Nadi2Result<BotProfile>

    /** The bots' routines in this space, or null where the app has no server to ask. */
    fun routines(): RoutinesApi? = null

    /** The bots' open work in this space, or null where the app has no server to ask. */
    fun openWork(): OpenWorkApi? = null

    /** The space's Artifacts, or null where the app has no server to ask. */
    fun artifacts(): ArtifactsApi? = null

    /** What the space's bots remember, or null where the app has no server to ask. */
    fun memory(): MemoryApi? = null

    /** What the space's bots suggest to remember, or null where the app has no server to ask. */
    fun memorySuggestions(): MemorySuggestionsApi? = null

    /** The models on offer, with the providers that are connected now. */
    suspend fun models(): Nadi2Result<ModelCatalog>

    /** The person's default model changed, so [models] must be read again. */
    fun mainModelChanged() = Unit

    /** The bot's main model and its backups. */
    suspend fun botModels(botId: String): Nadi2Result<BotModels>

    /** Replaces the bot's whole list of models: the main one and the backups. */
    suspend fun saveModels(botId: String, models: BotModels): Nadi2Result<BotModels>

    suspend fun create(bot: NewBot): Nadi2Result<BotProfile>

    suspend fun update(botId: String, changes: BotChanges): Nadi2Result<BotProfile>

    /** Turns one of the bot's switches on or off. */
    suspend fun setSwitch(botId: String, change: SwitchChange): Nadi2Result<BotProfile> = update(botId, BotChanges(switch = change))

    /** Puts earlier instructions back over the [expected] ones; a conflict (409) when they changed since. */
    suspend fun restoreInstructions(botId: String, versionId: String, expected: String): Nadi2Result<BotProfile> = Nadi2Result.Failure(Nadi2Error.Network("no server"))

    /** Takes the bot out of the chat list; its chat and memories are kept. */
    suspend fun archive(botId: String): Nadi2Result<Unit>

    /** Puts an archived bot back in the chat list. */
    suspend fun restore(botId: String): Nadi2Result<Unit>

    /** The archived bots of the space, newest change first. */
    suspend fun archived(): Nadi2Result<List<ArchivedBot>>

    /** The names of the groups that [remove] would delete too, as too few bots would be left in them. */
    suspend fun removePreview(botId: String): Nadi2Result<List<String>>

    /**
     * Deletes the bot for good, archived or not, and answers the ids of the groups deleted with
     * it. Its memories are kept unless [deleteMemories]. A bot that is already gone is a success.
     */
    suspend fun remove(botId: String, deleteMemories: Boolean): Nadi2Result<Set<String>>

    /** A bot photo the server serves at [path] (under [BOT_PHOTO_PATH]), read with the session's token. */
    suspend fun photo(path: String): Nadi2Result<ByteArray>

    /** The bot's email address; null for a bot that is not the person's own, and on a server that receives no email. */
    suspend fun email(botId: String): Nadi2Result<BotEmail?> = Nadi2Result.Success(null)

    /** Claims an address with this [name] for good, and answers it whole. */
    suspend fun claimEmail(botId: String, name: String): Nadi2Result<String> = Nadi2Result.Failure(Nadi2Error.Unexpected("No server to ask."))
}

/**
 * Bots over the App API: `GET /bots/{botId}`, `GET /models`, `GET /models/credentials` and `GET /me` to read; `POST /bots`,
 * `POST /bots/{botId}`, `/archive` and `/restore` to change; `GET /bots/archived`;
 * `GET /bots/{botId}/remove-preview` and `POST /bots/{botId}/remove` to delete; `/bots/{botId}/email` for its address. The bodies of
 * creating and updating are built by hand, because a change sends `null` to clear a model and leaves out
 * what does not change, which the generated request classes cannot tell apart.
 */
class AppApiBotRepository(private val transport: AppApiTransport) : BotRepository {
    private val api = Nadi2AppApi(transport)
    private val routinesApi by lazy { RoutinesApi(transport) }
    private val openWorkApi by lazy { OpenWorkApi(transport) }

    override fun routines(): RoutinesApi = routinesApi

    override fun openWork(): OpenWorkApi = openWorkApi
    override fun artifacts(): ArtifactsApi = ArtifactsApi(transport)

    private val memoryApi by lazy { AppApiMemory(transport) }

    override fun memory(): MemoryApi = memoryApi

    override fun memorySuggestions(): MemorySuggestionsApi = MemorySuggestionsApi(transport)

    override suspend fun profile(botId: String): Nadi2Result<BotProfile> = transport.get("/bots/${botId.encodeURLPathPart()}", emptyList(), BotAnswer)

    private val catalogLock = Mutex()
    private var catalog: Pair<TimeMark, ModelCatalog>? = null

    override fun mainModelChanged() {
        catalog = null
    }

    /**
     * The list is long and every open chat asks for it, so it is kept for a minute. The connected
     * providers are read each time, and a change in them reads the list again, as a connection can
     * bring models of its own.
     */
    override suspend fun models(): Nadi2Result<ModelCatalog> = catalogLock.withLock {
        coroutineScope {
            val connecting = async { connectedProviders() }
            val kept = catalog?.takeIf { (at, _) -> at.elapsedNow() < CATALOG_AGE }?.second
            val loading = if (kept == null) async { loadModels() } else null
            val connected = connecting.await()
            if (kept != null && kept.connected == connected) return@coroutineScope Nadi2Result.Success(kept)
            (loading?.await() ?: loadModels()).map { it.copy(models = it.models + connected.serverChoices(), connected = connected) }.also {
                if (it is Nadi2Result.Success && it.value.defaultModel != null) catalog = TimeSource.Monotonic.markNow() to it.value
            }
        }
    }

    /**
     * What the server lists. When that fails it is what it listed last, or, as on a server without
     * the route, the providers the space's bots use.
     */
    private suspend fun connectedProviders(): ConnectedProviders = when (val result = api.modelsCredentials()) {
        is Nadi2Result.Success -> ConnectedProviders(
            result.value.mapTo(LinkedHashSet()) { it.provider }, known = true,
            connections = result.value.map {
                val serverModels = if (it.provider == OPENAI_COMPATIBLE) (listOfNotNull(it.modelId) + it.enabledModelIds.orEmpty()).distinct() else emptyList()
                ConnectedAccount(it.id, it.provider, it.label, serverModels)
            },
        )
        is Nadi2Result.Failure -> catalog?.second?.connected?.takeIf { it.known } ?: run {
            val bots = (api.botsList() as? Nadi2Result.Success)?.value.orEmpty()
            ConnectedProviders(bots.mapNotNullTo(LinkedHashSet()) { it.modelProvider }, known = false)
        }
    }

    private fun ConnectedProviders.serverChoices(): List<ModelChoice> = connections.flatMap { it.serverModels }.distinct()
        .map { ModelChoice(OPENAI_COMPATIBLE, it, it, recommended = false, serverProviderName = "OpenAI-compatible") }

    private suspend fun loadModels(): Nadi2Result<ModelCatalog> {
        val models = when (val result = api.modelsList()) {
            is Nadi2Result.Success -> result.value
            is Nadi2Result.Failure -> return result
        }
        // The default model is a nicety: without /me the picker still works.
        val me = (api.me() as? Nadi2Result.Success<MeResponse>)?.value
        return Nadi2Result.Success(ModelCatalog(models.toChoices(), me?.defaultProvider, me?.defaultModel))
    }

    override suspend fun botModels(botId: String): Nadi2Result<BotModels> = coroutineScope {
        val bot = async { api.botsGet(botId) }
        val backups = when (val result = api.botsModelsGet(botId)) {
            is Nadi2Result.Success -> result.value.fallbacks.map { BotModel(it.provider, it.modelId, it.credentialId, it.thinkingLevel) }
            is Nadi2Result.Failure -> {
                bot.cancel()
                return@coroutineScope result
            }
        }
        bot.await().map { botModelsOf(it.modelProvider, it.modelId, it.modelCredentialId, it.thinkingLevel, backups) }
    }

    override suspend fun saveModels(botId: String, models: BotModels): Nadi2Result<BotModels> {
        val items = models.toSave.map { BotsModelsSaveRequest.ModelsItem(it.provider, it.modelId, it.credentialId, it.thinking) }
        return api.botsModelsSave(BotsModelsSaveRequest(items), botId).map { saved ->
            val bot = saved.bot
            botModelsOf(
                bot.modelProvider, bot.modelId, bot.modelCredentialId ?: models.main?.credentialId, bot.thinkingLevel,
                saved.fallbacks.map { BotModel(it.provider, it.modelId, it.credentialId, it.thinkingLevel) },
            )
        }
    }

    private fun botModelsOf(provider: String?, id: String?, credentialId: String?, thinking: String?, backups: List<BotModel>): BotModels =
        if (provider == null || id == null) BotModels(main = null, defaultThinking = thinking)
        else BotModels(BotModel(provider, id, credentialId, thinking), backups)

    /**
     * Creates the bot, then sets its model, which `POST /bots` does not take. The bot exists once
     * the first call succeeds, so a model the server then refuses does not fail the whole: the bot
     * comes back on the account's default, and its profile shows that.
     */
    override suspend fun create(bot: NewBot): Nadi2Result<BotProfile> {
        val created = when (val result = transport.send("POST", "/bots", emptyList(), createBody(bot), JsonObject.serializer(), BotsGetResponse.serializer())) {
            is Nadi2Result.Success -> result.value.toProfile()
            is Nadi2Result.Failure -> return result
        }
        val model = bot.model ?: return Nadi2Result.Success(created)
        if (model.credentialId != null) {
            // Only the list of models can name a connection.
            val saved = saveModels(created.id, BotModels(BotModel(model.provider, model.id, model.credentialId, bot.thinkingLevel)))
            return if (saved is Nadi2Result.Success) profile(created.id).let { if (it is Nadi2Result.Success) it else Nadi2Result.Success(created) } else Nadi2Result.Success(created)
        }
        val changes = BotChanges(model = model, thinking = bot.thinkingLevel?.let(::ThinkingChange))
        return when (val result = update(created.id, changes)) {
            is Nadi2Result.Success -> result
            is Nadi2Result.Failure -> Nadi2Result.Success(created)
        }
    }

    override suspend fun update(botId: String, changes: BotChanges): Nadi2Result<BotProfile> {
        val body = updateBody(botId, changes)
        return transport.send("POST", "/bots/${botId.encodeURLPathPart()}", emptyList(), body, JsonObject.serializer(), BotAnswer)
    }

    override suspend fun setSwitch(botId: String, change: SwitchChange): Nadi2Result<BotProfile> {
        if (change.switch != BotSwitch.OWN_COMPUTER) return update(botId, BotChanges(switch = change))
        val body = JsonObject(mapOf("mode" to JsonPrimitive(if (change.on) BotSettings.DEDICATED else BotSettings.TEAM)))
        return transport.send("POST", "/bots/${botId.encodeURLPathPart()}/computer/mode", emptyList(), body, JsonObject.serializer(), BotAnswer)
    }

    override suspend fun restoreInstructions(botId: String, versionId: String, expected: String): Nadi2Result<BotProfile> = transport.send(
        "POST", "/bots/${botId.encodeURLPathPart()}/instructions/restore", emptyList(),
        JsonObject(mapOf("versionId" to JsonPrimitive(versionId), "expectedInstructions" to JsonPrimitive(expected))), JsonObject.serializer(), BotAnswer,
    )

    override suspend fun archive(botId: String): Nadi2Result<Unit> = api.botsArchive(botId).map { }

    override suspend fun restore(botId: String): Nadi2Result<Unit> = api.botsRestore(botId).map { }

    override suspend fun archived(): Nadi2Result<List<ArchivedBot>> = api.botsListArchived().map { list ->
        list.map { ArchivedBot(it.id, it.name, it.color.ifBlank { null }, it.preview, it.updatedAt, it.spaceId, isLogoAvatarSet(it.avatarSet)) }.sortedByDescending { it.updatedAt }
    }

    override suspend fun removePreview(botId: String): Nadi2Result<List<String>> =
        api.botsRemovePreview(botId).map { groups -> groups.map { it.name } }.orIfGone(emptyList())

    override suspend fun remove(botId: String, deleteMemories: Boolean): Nadi2Result<Set<String>> =
        api.botsRemove(BotsRemoveRequest(deleteMemories = deleteMemories), botId).map { it.removedGroupIds.orEmpty().toSet() }.orIfGone(emptySet())

    /** [value] when the server does not know the bot, as after it was deleted on another device. */
    private fun <T> Nadi2Result<T>.orIfGone(value: T): Nadi2Result<T> =
        if (((this as? Nadi2Result.Failure)?.error as? Nadi2Error.Http)?.status == 404) Nadi2Result.Success(value) else this

    override suspend fun photo(path: String): Nadi2Result<ByteArray> = transport.bytes(path)

    override suspend fun email(botId: String): Nadi2Result<BotEmail?> = transport.get("/bots/${botId.encodeURLPathPart()}/email", emptyList(), EmailAnswer.serializer().nullable).map { answer ->
        answer?.let { BotEmail(it.domain, it.address, canClaim = it.address != null || (api.me() as? Nadi2Result.Success)?.value?.emailVerified != false) }
    }

    override suspend fun claimEmail(botId: String, name: String): Nadi2Result<String> =
        transport.send("POST", "/bots/${botId.encodeURLPathPart()}/email", emptyList(), JsonObject(mapOf("name" to JsonPrimitive(emailName(name)))), JsonObject.serializer(), ClaimedEmail.serializer()).map { it.address }

    @Serializable
    private class EmailAnswer(val domain: String, val address: String? = null)

    @Serializable
    private class ClaimedEmail(val address: String)

    companion object {
        private val CATALOG_AGE = 1.minutes

        /** The `bots.create` input for [bot]. */
        fun createBody(bot: NewBot): JsonObject = buildJsonObject {
            put("name", bot.name.trim())
            put("color", bot.color)
            bot.instructions.trim().takeIf { it.isNotEmpty() }?.let { put("instructions", it) }
            bot.avatarFamily?.let { put("avatarFamily", it) }
        }

        /** The `bots.update` input for [changes]: only the fields that change, and both model fields together. */
        fun updateBody(botId: String, changes: BotChanges): JsonObject = buildJsonObject {
            put("botId", botId)
            changes.name?.let { put("name", it.trim()) }
            changes.description?.let { put("description", it.trim()) }
            changes.instructions?.let { put("instructions", it.trim()) }
            changes.expectedInstructions?.let { put("expectedInstructions", it) }
            changes.color?.let { put("color", it) }
            changes.notifyOnFinish?.let { put("notifyOnFinish", it) }
            changes.pinned?.let { put("pinned", it) }
            changes.section?.let { put("sectionId", it.id?.let(::JsonPrimitive) ?: JsonNull) }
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
            changes.thinking?.let { put("thinkingLevel", it.level?.let(::JsonPrimitive) ?: JsonNull) }
            changes.voice?.let { put("voiceId", it.id?.let(::JsonPrimitive) ?: JsonNull) }
            changes.privateChats?.let { put("conversationMode", if (it) BotSettings.PRIVATE else BotSettings.SHARED) }
            changes.tools?.let { tools ->
                put("disabledBuiltinTools", JsonArray(tools.off.map(::JsonPrimitive)))
                put("expectedDisabledBuiltinTools", JsonArray(tools.expected.map(::JsonPrimitive)))
            }
            changes.switch?.let { (switch, on) ->
                when (switch) {
                    BotSwitch.OWN_COMPUTER -> Unit
                    BotSwitch.CHECK_INS -> put("dailyCheckIns", on)
                    BotSwitch.SHORT_TEXTS -> put("replyMode", if (on) BotSettings.MESSAGES else BotSettings.CHAT)
                    BotSwitch.READ_ALOUD -> put("autoSpeak", on)
                    BotSwitch.OTHER_BOTS -> put("fleetManagement", on)
                    BotSwitch.CROSS_SPACE -> put("crossSpaceCommunication", on)
                    BotSwitch.INTERNAL_MEETINGS -> put("speakInInternalMeetings", on)
                    BotSwitch.EXTERNAL_MEETINGS -> put("speakInExternalMeetings", on)
                }
            }
        }

        /**
         * Chat models a person can pick: no placeholders or decision-only models. Those on Nadi2
         * Credit come first, in the server's order, then the rest, recommended first. With
         * [decisions] the models that only answer yes or no are there too, which can approve.
         */
        fun List<ModelsListItem>.toChoices(decisions: Boolean = false): List<ModelChoice> = asSequence()
            .filter { it.placeholder != true && (decisions || it.protocol != "decisions") }
            .map {
                val credit = it.ownKeyProviderName != null || it.creditOfferingId != null
                ModelChoice(
                    it.provider, it.id, it.label, it.recommended == true, credit,
                    managed = credit || it.managed == true,
                    serverProviderName = it.ownKeyProviderName ?: it.providerName,
                    signsIn = it.auth == "oauth" || it.auth == "cli",
                    thinkingLevels = it.thinkingLevels ?: it.defaultCapabilities?.thinkingLevels.orEmpty(),
                    creditOfferingId = it.creditOfferingId,
                )
            }
            .distinctBy { it.provider to it.id }
            .partition { it.credit }
            .let { (credit, own) -> credit + own.sortedWith(compareByDescending<ModelChoice> { it.recommended }.thenBy { it.label.lowercase() }) }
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
    modelCredentialId = modelCredentialId,
    thinkingLevel = thinkingLevel,
    notifyOnFinish = notifyOnFinish,
    logoAvatar = isLogoAvatarSet(avatarSet),
)

/** A bot's answer read twice: what the pinned description names, and the newer [BotSettings]. */
private object BotAnswer : DeserializationStrategy<BotProfile> {
    override val descriptor = JsonObject.serializer().descriptor

    override fun deserialize(decoder: Decoder): BotProfile {
        val json = (decoder as JsonDecoder)
        val bot = json.decodeJsonElement()
        return json.json.decodeFromJsonElement(BotsGetResponse.serializer(), bot).toProfile().copy(settings = json.json.decodeFromJsonElement(BotSettings.serializer(), bot))
    }
}
