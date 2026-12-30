package com.nadi2.client.data.models

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.ModelsListItem
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.bots.AppApiBotRepository.Companion.toChoices
import com.nadi2.client.data.bots.BotModel
import com.nadi2.client.data.bots.BotModels
import com.nadi2.client.data.bots.MAX_ROLE_BACKUPS
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.bots.canonicalProvider
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What a default model is for. */
enum class ModelRole(val wire: String) {
    /** Bots with no model of their own. */
    MAIN("main"),

    /** Checking what a bot is about to do. */
    APPROVAL("approval"),

    /** Working on a computer's screen. */
    COMPUTER("computer"),
}

/** The model of one role and the fallbacks tried after it. */
data class RoleModels(
    /** Its main model is null while nothing is chosen. */
    val chosen: BotModels,
    /** What the server runs while nothing is chosen. */
    val serverDefault: BotModel? = null,
    /** Of the main role: its model can work on a computer's screen. Null when the server does not know. */
    val seesImages: Boolean? = null,
)

/** The chosen model is gone, and the first fallback takes its place. */
fun BotModels.withoutMain(): BotModels = copy(main = backups.firstOrNull(), backups = backups.drop(1))

/** Nothing is chosen, and the fallbacks stay. */
fun BotModels.withoutChoice(): BotModels = copy(main = null)

/** [choices] can do [role]; what a custom server runs is only in this catalog. */
fun ModelCatalog.forRole(role: ModelRole, choices: List<ModelChoice>, serverDefault: BotModel?): ModelCatalog {
    val ids = connected.ids.mapTo(HashSet(), ::canonicalProvider)
    val offered = choices + models.filter { it.provider == OPENAI_COMPATIBLE && it !in choices }
    return copy(
        // The server works on a computer only with a connection of the person's own, or credit it can name.
        models = if (role != ModelRole.COMPUTER) offered else offered.filter { it.creditOfferingId != null || canonicalProvider(it.provider) in ids },
        defaultProvider = serverDefault?.provider,
        defaultModel = serverDefault?.modelId,
    )
}

enum class MediaKind(val wire: String) { IMAGE("image"), VIDEO("video") }

@Serializable
data class MediaModel(
    val credentialId: String,
    val modelId: String,
    val label: String,
    /** The connection that runs it: "OpenRouter (Work)". */
    val connectionLabel: String,
)

/** The models that make images or videos, and the one bots use. */
@Serializable
data class MediaChoice(
    val options: List<MediaModel>,
    private val selected: Selected?,
    /** While nothing is chosen, the main model makes them itself. */
    val usesMainModel: Boolean = false,
) {
    val chosen: MediaModel? get() = options.firstOrNull { it.credentialId == selected?.credentialId && it.modelId == selected.modelId }

    /** Null chooses none. */
    fun choose(model: MediaModel?) = copy(selected = model?.let { Selected(it.credentialId, it.modelId) })

    @Serializable
    data class Selected(val credentialId: String, val modelId: String)
}

@Serializable
data class MediaModels(val image: MediaChoice, val video: MediaChoice) {
    operator fun get(kind: MediaKind): MediaChoice = if (kind == MediaKind.IMAGE) image else video

    fun with(kind: MediaKind, choice: MediaChoice) = if (kind == MediaKind.IMAGE) copy(image = choice) else copy(video = choice)
}

/** The default models of the account, which its spaces use, or those a space has of its own. */
interface ModelRolesApi {
    /** Whether a model decides which actions need the person, which is all the approval model is for. */
    suspend fun approvesByModel(): Nadi2Result<Boolean>

    suspend fun role(role: ModelRole): Nadi2Result<RoleModels>

    /** The models that can do [role]. */
    suspend fun options(role: ModelRole): Nadi2Result<List<ModelChoice>>

    /** Saves what differs between [before] and [after], so a change of the fallbacks leaves the main model alone. */
    suspend fun save(role: ModelRole, before: BotModels, after: BotModels): Nadi2Result<RoleModels>

    suspend fun media(): Nadi2Result<MediaModels>

    /** Null leaves the kind without a model of its own. */
    suspend fun setMedia(kind: MediaKind, model: MediaModel?): Nadi2Result<MediaModels>
}

/** With [ofSpace] these are the own models of the space [transport] acts in, and not the account's. */
class AppApiModelRoles(private val transport: AppApiTransport, private val ofSpace: Boolean = false) : ModelRolesApi {
    private val whose = if (ofSpace) "space" else "account"

    /** Left out, the server answers and changes whichever of the two applies in the space. */
    private val scope = listOf("scope" to whose)

    /** A space with models of its own can still follow the account's approvals, so there it is the mode that applies. */
    override suspend fun approvesByModel() = transport.get("/approvals/mode", if (ofSpace) emptyList() else scope, ApprovalMode.serializer()).map { it.mode == "auto" }

    override suspend fun role(role: ModelRole) = transport.get("/models/roles/${role.wire}", scope, RoleView.serializer()).map { it.toModels() }

    override suspend fun options(role: ModelRole) =
        transport.get("/models/roles/${role.wire}/options", emptyList(), ListSerializer(ModelsListItem.serializer())).map { it.toChoices(decisions = role == ModelRole.APPROVAL) }

    override suspend fun save(role: ModelRole, before: BotModels, after: BotModels): Nadi2Result<RoleModels> {
        val body = buildJsonObject {
            put("scope", whose)
            if (after.main != before.main) put("primary", after.main?.toJson() ?: JsonNull)
            if (after.backups != before.backups) put("backups", JsonArray(after.backups.map { it.toJson() }))
        }
        return transport.send("POST", "/models/roles/${role.wire}", emptyList(), body, JsonObject.serializer(), RoleView.serializer()).map { it.toModels() }
    }

    override suspend fun media() = transport.get("/models/media", scope, MediaModels.serializer())

    override suspend fun setMedia(kind: MediaKind, model: MediaModel?): Nadi2Result<MediaModels> {
        // Both are sent even when null, which is what clears it.
        val body = buildJsonObject {
            put("scope", whose)
            put("credentialId", model?.credentialId)
            put("modelId", model?.modelId)
        }
        return transport.send("POST", "/models/media/${kind.wire}", emptyList(), body, JsonObject.serializer(), MediaModels.serializer())
    }

    /** The thinking level is sent even when null: left out, the server keeps the one before. */
    private fun BotModel.toJson() = buildJsonObject {
        put("provider", provider)
        put("modelId", modelId)
        put("thinkingLevel", thinking)
        credentialId?.let { put("credentialId", it) }
        creditOfferingId?.let { put("creditOfferingId", it) }
    }

    @Serializable
    private class ApprovalMode(val mode: String)

    @Serializable
    private class RoleView(val primary: Choice?, val backups: List<Choice>, val deploymentPrimary: Choice? = null, val seesImages: Boolean? = null) {
        fun toModels() = RoleModels(BotModels(primary?.toModel(), backups.map { it.toModel() }, maxBackups = MAX_ROLE_BACKUPS, runsWithoutMain = deploymentPrimary != null), deploymentPrimary?.toModel(), seesImages)
    }

    @Serializable
    private class Choice(val provider: String, val modelId: String, val thinkingLevel: String? = null, val credentialId: String? = null, val creditOfferingId: String? = null) {
        fun toModel() = BotModel(provider, modelId, credentialId, thinkingLevel, creditOfferingId)
    }
}
