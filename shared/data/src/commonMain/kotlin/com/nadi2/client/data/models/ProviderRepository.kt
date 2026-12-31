package com.nadi2.client.data.models

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.AppMessages
import com.nadi2.client.data.billing.creditBalance
import com.nadi2.client.api.app.ModelsCancelOAuthRequest
import com.nadi2.client.api.app.ModelsCredentialsItem
import com.nadi2.client.api.app.ModelsDisconnectRequest
import com.nadi2.client.api.app.ModelsListItem
import com.nadi2.client.api.app.ModelsProbeOpenAiCompatibleRequest
import com.nadi2.client.api.app.ModelsRenameRequest
import com.nadi2.client.api.app.ModelsSubmitOAuthCodeRequest
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.bots.canonicalProvider
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Connects, changes and disconnects model providers. */
interface ProviderRepository {
    suspend fun load(): Nadi2Result<ProviderCatalog>

    /** Saves a key or a custom server; the server checks it with the provider first. Answers its id. */
    suspend fun connect(request: ConnectRequest): Nadi2Result<String>

    /** The models a custom server lists. */
    suspend fun probe(baseUrl: String, connectionId: String?, apiKey: String?, headers: List<ServerHeader>?, protocol: ServerProtocol): Nadi2Result<List<String>>

    /** Starts signing in; [connectionId] signs that connection in again, null adds another. */
    suspend fun beginSignIn(provider: String, connectionId: String?, label: String?, modelId: String?, makeDefault: Boolean): Nadi2Result<ProviderSignIn>

    suspend fun signInStatus(id: String): Nadi2Result<SignInStatus>

    suspend fun submitCode(id: String, code: String): Nadi2Result<Unit>

    /** Saves the connection of a sign-in that is ready. Answers its id. */
    suspend fun finishSignIn(id: String): Nadi2Result<String>

    suspend fun cancelSignIn(id: String, reason: SignInStop): Nadi2Result<Unit>

    suspend fun rename(connectionId: String, name: String): Nadi2Result<Unit>

    suspend fun disconnectPreview(connection: ProviderConnection): Nadi2Result<DisconnectPreview>

    suspend fun disconnect(connection: ProviderConnection): Nadi2Result<Unit>

    /** Replaces what is set for one model; empty limits put it back on its defaults. */
    suspend fun saveLimits(connectionId: String, modelId: String, limits: ModelLimits): Nadi2Result<Unit>
}

/**
 * Providers over the App API's `/models/...` routes. The bodies that add a connection are built by
 * hand: `credentialId: null` adds one, while leaving it out changes the newest, which the generated
 * request classes cannot tell apart.
 *
 * A connection is always the account's, for every space.
 *
 * @param surface Where the app runs (`desktop`, `ios`, `android` or `web`), for the server's records.
 * @param ofSpace Whose main model a new connection can become: that of the space [transport] acts in, or with false
 * the account's. Null leaves it to the server, which takes the one that applies in the space.
 */
class AppApiProviderRepository(private val transport: AppApiTransport, private val surface: String?, ofSpace: Boolean? = null) : ProviderRepository {
    private val whose = ofSpace?.let { if (it) "space" else "account" }
    private val api = Nadi2AppApi(transport)

    override suspend fun load(): Nadi2Result<ProviderCatalog> = coroutineScope {
        val listing = async { api.modelsList() }
        val billing = async { transport.creditBalance() }
        val me = async { api.me() }
        val credentials = when (val result = api.modelsCredentials()) {
            is Nadi2Result.Success -> result.value
            is Nadi2Result.Failure -> {
                listing.cancel()
                billing.cancel()
                me.cancel()
                return@coroutineScope result
            }
        }
        val models = when (val result = listing.await()) {
            is Nadi2Result.Success -> result.value
            is Nadi2Result.Failure -> {
                billing.cancel()
                me.cancel()
                return@coroutineScope result
            }
        }
        // A server that sells no credit has no such route, or no models on it.
        val status = (billing.await() as? Nadi2Result.Success)?.value
        val credit = if (models.any { it.onCredit }) CreditStatus(status?.balanceUsd) else null
        val needsModel = (me.await() as? Nadi2Result.Success)?.value?.needsModel == true
        Nadi2Result.Success(providerCatalog(models, credentials, credit, firstConnection = needsModel && credentials.isEmpty()))
    }

    override suspend fun connect(request: ConnectRequest): Nadi2Result<String> =
        transport.send("POST", "/models/credentials", emptyList(), connectBody(request, surface, whose), JsonObject.serializer(), JsonObject.serializer())
            .without(request.secrets).id()

    override suspend fun probe(baseUrl: String, connectionId: String?, apiKey: String?, headers: List<ServerHeader>?, protocol: ServerProtocol): Nadi2Result<List<String>> =
        api.modelsProbeOpenAiCompatible(ModelsProbeOpenAiCompatibleRequest(baseUrl, connectionId, headers?.toJson(), apiKey, protocol.wire))
            .without(listOfNotNull(apiKey) + headers.orEmpty().map { it.value })
            .map { it.models }

    override suspend fun beginSignIn(provider: String, connectionId: String?, label: String?, modelId: String?, makeDefault: Boolean): Nadi2Result<ProviderSignIn> {
        val body = buildJsonObject {
            put("provider", provider)
            put("credentialId", connectionId)
            label?.let { put("label", it) }
            modelId?.let { put("modelId", it) }
            put("makeDefault", makeDefault)
            whose?.let { put("scope", it) }
            surface?.let { put("surface", it) }
        }
        return when (val result = transport.send("POST", "/models/sign-in", emptyList(), body, JsonObject.serializer(), JsonObject.serializer())) {
            is Nadi2Result.Failure -> result
            is Nadi2Result.Success -> {
                val id = result.value.text("loginId")
                val url = result.value.text("verificationUri")
                // Opened in the browser, so nothing but a web page will do.
                if (id == null || url == null || !url.startsWith("https://") && !url.startsWith("http://")) Nadi2Result.Failure(Nadi2Error.Unexpected(AppMessages.SIGN_IN_NOT_STARTED))
                else Nadi2Result.Success(ProviderSignIn(id, url, result.value.number("expiresInSeconds") ?: DEFAULT_SIGN_IN_SECONDS, result.value.text("userCode")))
            }
        }
    }

    override suspend fun signInStatus(id: String): Nadi2Result<SignInStatus> = api.modelsCompleteOAuth(id).map { answer ->
        val status = answer as? JsonObject
        when (status?.text("status")) {
            "ready" -> SignInStatus.Ready
            "error" -> SignInStatus.Failed(status.text("error").orEmpty())
            else -> SignInStatus.Pending
        }
    }

    override suspend fun submitCode(id: String, code: String): Nadi2Result<Unit> = api.modelsSubmitOAuthCode(ModelsSubmitOAuthCodeRequest(code = code), id).without(listOf(code)).map { }

    override suspend fun finishSignIn(id: String): Nadi2Result<String> = api.modelsFinishOAuth(id).map { it.id }

    override suspend fun cancelSignIn(id: String, reason: SignInStop): Nadi2Result<Unit> = api.modelsCancelOAuth(ModelsCancelOAuthRequest(reason = reason.wire), id).map { }

    override suspend fun rename(connectionId: String, name: String): Nadi2Result<Unit> = api.modelsRename(ModelsRenameRequest(label = name.trim()), connectionId).map { }

    override suspend fun disconnectPreview(connection: ProviderConnection): Nadi2Result<DisconnectPreview> =
        api.modelsDisconnectPreview(connection.id, connection.provider).map { DisconnectPreview(it.usedBy, it.usedByTotal.toInt(), it.mainModel, it.otherChoice) }

    override suspend fun disconnect(connection: ProviderConnection): Nadi2Result<Unit> = api.modelsDisconnect(ModelsDisconnectRequest(provider = connection.provider), connection.id).map { }

    override suspend fun saveLimits(connectionId: String, modelId: String, limits: ModelLimits): Nadi2Result<Unit> {
        val body = buildJsonObject {
            put("modelId", modelId)
            putJsonObject("settings") {
                limits.contextWindow?.let { put("contextWindow", it) }
                limits.maxTokens?.let { put("maxTokens", it) }
                limits.images?.let { put("images", it) }
                limits.maxImages?.let { put("maxImagesPerPrompt", it) }
                limits.reasoning?.let { put("reasoning", it) }
                limits.thinking?.let { put("thinkingLevel", it) }
            }
        }
        return transport.send("POST", "/models/credentials/${connectionId.encodeURLPathPart()}/model-settings", emptyList(), body, JsonObject.serializer(), JsonElement.serializer()).map { }
    }

    private fun Nadi2Result<JsonObject>.id(): Nadi2Result<String> = when (this) {
        is Nadi2Result.Failure -> this
        is Nadi2Result.Success -> value.text("id")?.let { Nadi2Result.Success(it) } ?: Nadi2Result.Failure(Nadi2Error.Unexpected("The server did not answer with a connection."))
    }

    companion object {
        private const val DEFAULT_SIGN_IN_SECONDS = 900L

        /** The `models.connect` input for [request]. [scope] is whose main model it can become. */
        fun connectBody(request: ConnectRequest, surface: String? = null, scope: String? = null): JsonObject = buildJsonObject {
            put("provider", request.provider)
            put("credentialId", request.connectionId)
            request.label?.let { put("label", it) }
            request.apiKey?.let { put("apiKey", it) }
            request.modelId?.let { put("modelId", it) }
            request.routing.forEach { (field, value) -> put(field.wire, value.trim()) }
            request.zeroRetention?.let { put("zeroDataRetention", it) }
            request.baseUrl?.let { put("baseUrl", it) }
            request.protocol?.let { put("apiProtocol", it.wire) }
            request.headers?.let { put("headers", it.toJson()) }
            request.enabledModels?.let { ids -> putJsonArray("enabledModelIds") { ids.forEach { add(JsonPrimitive(it)) } } }
            // Always said, as a server may otherwise move the person's main model to the new connection.
            put("makeDefault", request.makeDefault)
            scope?.let { put("scope", it) }
            surface?.let { put("surface", it) }
        }

        private fun JsonObjectBuilder.put(key: String, value: JsonObject) = put(key, value as JsonElement)

        private fun List<ServerHeader>.toJson(): JsonObject = buildJsonObject { forEach { put(it.name.trim(), it.value) } }
    }
}

private val ModelsListItem.onCredit: Boolean get() = ownKeyProviderName != null || creditOfferingId != null

/** The page's data from what the server lists. */
internal fun providerCatalog(models: List<ModelsListItem>, credentials: List<ModelsCredentialsItem>, credit: CreditStatus?, firstConnection: Boolean = false): ProviderCatalog {
    val groups = models.groupBy { it.provider }
    val offers = groups.values.mapNotNull { offerOf(it) }.toMutableList()
    val server = offers.firstOrNull { it.isServer }
    if (server != null) {
        models.flatMap { it.endpointPresets.orEmpty() }.distinctBy { it.baseUrl }.mapTo(offers) {
            server.copy(name = it.name, baseUrl = it.baseUrl, protocol = ServerProtocol.of(it.apiProtocol), models = emptyList())
        }
    }
    return ProviderCatalog(
        connections = credentials.map { it.toConnection(groups.entries.firstOrNull { (id, _) -> canonicalProvider(id) == canonicalProvider(it.provider) }?.value.orEmpty()) }
            .sortedBy { it.name.lowercase() },
        offers = offers.sortedWith(compareBy<ProviderOffer> { it.rank }.thenBy { it.name.lowercase() }),
        credit = credit,
        firstConnection = firstConnection,
    )
}

private fun offerOf(entries: List<ModelsListItem>): ProviderOffer? {
    val first = entries.first()
    // A command-line tool is signed in on the computer that runs the server, not from here.
    if (first.auth == "cli") return null
    val name = first.ownKeyProviderName ?: first.providerName ?: first.provider
    return ProviderOffer(
        provider = first.provider,
        name = if (first.auth == "oauth") first.subscriptionName ?: name else name,
        subscriptionName = first.subscriptionName,
        takesKey = first.auth != "oauth",
        signsIn = first.auth == "oauth" || first.auth == "both",
        signInLabel = first.oauthLabel,
        setup = first.signInSetup?.let { SignInSetup(it.label, it.url, it.note) },
        routing = RoutingField.entries.filter { it.wire in first.routingFields.orEmpty() },
        retentionControl = first.dataRetentionControl == true,
        models = entries.filter { it.placeholder != true && it.protocol != "decisions" }.map { it.toModel() },
    )
}

private fun ModelsListItem.toModel() = ProviderModel(
    id, label.substringAfter(": ", "").ifBlank { label },
    recommended = recommended == true,
    contextWindow = contextWindow,
    maxTokens = maxTokens,
    images = defaultCapabilities?.images ?: images ?: false,
    reasoning = defaultCapabilities?.reasoning ?: reasoning ?: false,
    thinkingLevels = if (defaultCapabilities != null) defaultCapabilities?.thinkingLevels else thinkingLevels,
    live = live == true,
)

private fun ModelsCredentialsItem.toConnection(entries: List<ModelsListItem>): ProviderConnection {
    val entry = entries.firstOrNull()
    val kind = when {
        provider == OPENAI_COMPATIBLE || authKind == "openai_compatible" -> ConnectionKind.SERVER
        authKind == "oauth" -> ConnectionKind.SIGN_IN
        authKind == "cli" -> ConnectionKind.CLI
        else -> ConnectionKind.API_KEY
    }
    val plain = entry?.ownKeyProviderName ?: entry?.providerName ?: provider
    val named = when (kind) {
        ConnectionKind.SIGN_IN -> entry?.subscriptionName ?: plain
        ConnectionKind.SERVER -> endpointName ?: plain
        else -> plain
    }
    return ProviderConnection(
        id = id,
        provider = provider,
        providerName = named,
        // A connection nobody named carries one of the provider's own names.
        label = label.trim().takeUnless { it.isEmpty() || it == provider || it == named || it == plain || it == entry?.providerName },
        kind = kind,
        needsSignIn = reconnectRequired == true,
        modelId = modelId,
        baseUrl = baseUrl,
        protocol = ServerProtocol.of(apiProtocol),
        headerNames = headerNames.orEmpty(),
        enabledModels = enabledModelIds.orEmpty(),
        hasKey = hasKey,
        routing = buildMap {
            accountId?.let { put(RoutingField.ACCOUNT, it) }
            gatewayId?.let { put(RoutingField.GATEWAY, it) }
            projectId?.let { put(RoutingField.PROJECT, it) }
            region?.let { put(RoutingField.REGION, it) }
        },
        zeroRetention = zeroDataRetention == true,
        thinking = thinkingLevel,
        limits = ModelLimits(maxTokens = maxTokens),
        modelLimits = modelSettings.toLimits(),
        modelDefaults = modelDefaults.toLimits(),
        catalog = entries.filter { it.placeholder != true && it.protocol != "decisions" }.map { it.toModel() },
    )
}

private fun JsonObject?.toLimits(): Map<String, ModelLimits> = this.orEmpty().mapNotNull { (id, value) ->
    (value as? JsonObject)?.let {
        id to ModelLimits(it.number("contextWindow"), it.number("maxTokens"), it.flag("images"), it.number("maxImagesPerPrompt"), it.flag("reasoning"), it.text("thinkingLevel"))
    }
}.toMap()

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.number(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

/** A failure whose message repeats none of [secrets], as a provider may quote the key it refused. */
private fun <T> Nadi2Result<T>.without(secrets: List<String>): Nadi2Result<T> {
    val error = (this as? Nadi2Result.Failure)?.error ?: return this
    val known = secrets.map { it.trim() }.filter { it.length >= 4 }.sortedByDescending { it.length }
    val clean = known.fold(error.message) { text, secret -> text.replace(secret, "•••") }
    if (clean == error.message) return this
    return Nadi2Result.Failure(if (error is Nadi2Error.Http) Nadi2Error.Http(error.status, clean, error.code) else Nadi2Error.Unexpected(clean))
}
