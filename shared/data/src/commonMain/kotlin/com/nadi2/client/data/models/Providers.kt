package com.nadi2.client.data.models

import com.nadi2.client.data.bots.canonicalProvider

/** The provider id the server gives every OpenAI-compatible server, whoever runs it. */
const val OPENAI_COMPATIBLE: String = "openai-compatible"

/** The longest name a connection can have (`MAX_MODEL_CONNECTION_LABEL`). */
const val MAX_CONNECTION_NAME: Int = 80

/** The shortest key the server takes for a provider it knows. */
const val MIN_KEY_LENGTH: Int = 8

/** The most headers a custom server can be given. */
const val MAX_SERVER_HEADERS: Int = 8

/** The providers listed first, in this order. */
private val PopularProviders = listOf("openai-codex", "anthropic", "openai", "openrouter", "google", "ilmu")

enum class ConnectionKind { API_KEY, SIGN_IN, SERVER, CLI }

/** An id a provider needs besides its key; [wire] is the server's name for it. */
enum class RoutingField(val wire: String) {
    ACCOUNT("accountId"),
    GATEWAY("gatewayId"),
    PROJECT("projectId"),
    REGION("region"),
}

/** How a custom server is spoken to. */
enum class ServerProtocol(val wire: String) {
    CHAT_COMPLETIONS("chat-completions"),
    RESPONSES("responses"),
    ANTHROPIC_MESSAGES("anthropic-messages"),
    ;

    companion object {
        fun of(wire: String?): ServerProtocol = entries.firstOrNull { it.wire == wire } ?: CHAT_COMPLETIONS
    }
}

/** A setting to turn on at the provider before signing in. */
data class SignInSetup(val label: String, val url: String, val note: String?)

data class ProviderModel(
    val id: String,
    val label: String,
    val recommended: Boolean = false,
    val contextWindow: Long? = null,
    val maxTokens: Long? = null,
    val images: Boolean = false,
    val reasoning: Boolean = false,
    /** The efforts it can think at; null when the server does not say. */
    val thinkingLevels: List<String>? = null,
    /** Listed by the provider itself, so the catalog does not know what it can do. */
    val live: Boolean = false,
)

/** A provider that can be connected, or a ready-made custom server ([baseUrl]). */
data class ProviderOffer(
    val provider: String,
    val name: String,
    /** What its subscription is called, as "Claude subscription". */
    val subscriptionName: String? = null,
    val takesKey: Boolean = true,
    val signsIn: Boolean = false,
    /** The words of its sign-in button, as the server has them. */
    val signInLabel: String? = null,
    /** What signing in uses, as "Uses your Claude Pro or Max plan." */
    val signInHint: String? = null,
    val setup: SignInSetup? = null,
    val routing: List<RoutingField> = emptyList(),
    /** It can be told to use only services that keep nothing. */
    val retentionControl: Boolean = false,
    val models: List<ProviderModel> = emptyList(),
    /** The address of a ready-made server. */
    val baseUrl: String? = null,
    val protocol: ServerProtocol = ServerProtocol.CHAT_COMPLETIONS,
) {
    val key: String get() = if (baseUrl == null) provider else "$provider $baseUrl"

    val isServer: Boolean get() = provider == OPENAI_COMPATIBLE

    val popular: Boolean get() = provider in PopularProviders

    /** The model a new connection starts on. */
    val firstModel: ProviderModel? get() = models.firstOrNull { it.recommended } ?: models.firstOrNull()

    internal val rank: Int get() = PopularProviders.indexOf(provider).let { if (it < 0) PopularProviders.size else it }
}

/** What a person set for one model of a connection; null fields follow the model. */
data class ModelLimits(
    val contextWindow: Long? = null,
    val maxTokens: Long? = null,
    val images: Boolean? = null,
    val maxImages: Long? = null,
    val reasoning: Boolean? = null,
    val thinking: String? = null,
) {
    val isEmpty: Boolean get() = this == ModelLimits()
}

/** A provider that is connected. The server never sends back its key. */
data class ProviderConnection(
    val id: String,
    val provider: String,
    /** The provider as a person reads it: "OpenRouter", "Claude subscription". */
    val providerName: String,
    /** What this connection is called, when it has a name of its own: "Work", or an email. */
    val label: String?,
    val kind: ConnectionKind,
    val needsSignIn: Boolean = false,
    val modelId: String? = null,
    val baseUrl: String? = null,
    val protocol: ServerProtocol = ServerProtocol.CHAT_COMPLETIONS,
    val headerNames: List<String> = emptyList(),
    val enabledModels: List<String> = emptyList(),
    val hasKey: Boolean = false,
    val routing: Map<RoutingField, String> = emptyMap(),
    val zeroRetention: Boolean = false,
    val thinking: String? = null,
    /** The limits saved for the whole connection, from before models had their own. */
    val limits: ModelLimits = ModelLimits(),
    val modelLimits: Map<String, ModelLimits> = emptyMap(),
    /** What the server runs each model with when nothing is set. */
    val modelDefaults: Map<String, ModelLimits> = emptyMap(),
    /** The models of its catalog; a custom server's are [enabledModels]. */
    val catalog: List<ProviderModel> = emptyList(),
) {
    /** "OpenRouter (Work)", or the provider's name alone. */
    val name: String
        get() = when {
            // An account signed in is labelled by its email, which its page says under the name.
            label == null || kind == ConnectionKind.SIGN_IN -> providerName
            label.startsWith(providerName, ignoreCase = true) -> label
            else -> "$providerName ($label)"
        }

    /** The server's address without the rest of its URL, to tell unnamed servers apart. */
    val host: String? get() = baseUrl?.substringAfter("://")?.substringBefore('/')

    /** Every model it can run. */
    val models: List<ProviderModel>
        get() = if (kind != ConnectionKind.SERVER) catalog else enabledModels.ifEmpty { listOfNotNull(modelId) }.map { ProviderModel(it, it) }

    fun hasOwnLimits(modelId: String): Boolean = modelLimits[modelId]?.isEmpty == false
}

/** The Nadi2 Credit row: built in, and only its balance is shown. */
data class CreditStatus(val balanceUsd: Double?)

/** Everything the Models page shows. */
data class ProviderCatalog(
    val connections: List<ProviderConnection>,
    val offers: List<ProviderOffer>,
    val credit: CreditStatus?,
    /** Nothing is connected and the person has no model yet, so the first connection becomes theirs. */
    val firstConnection: Boolean = false,
) {
    fun connection(id: String): ProviderConnection? = connections.firstOrNull { it.id == id }

    fun offerOf(connection: ProviderConnection): ProviderOffer? =
        offers.firstOrNull { it.baseUrl == null && canonicalProvider(it.provider) == canonicalProvider(connection.provider) }

    /** What can be picked from the list: every provider but the custom server, which has a row of its own. */
    val choices: List<ProviderOffer> get() = offers.filter { !it.isServer || it.baseUrl != null }

    val customServer: ProviderOffer? get() = offers.firstOrNull { it.isServer && it.baseUrl == null }
}

/** A header for a custom server. Only its name is ever read back. */
data class ServerHeader(val name: String, val value: String) {
    override fun toString(): String = "ServerHeader($name)"
}

/** What a connect form sends. */
data class ConnectRequest(
    val provider: String,
    /** The connection to change; null adds another. */
    val connectionId: String?,
    val label: String? = null,
    /** Null keeps the saved key. */
    val apiKey: String? = null,
    val modelId: String? = null,
    val routing: Map<RoutingField, String> = emptyMap(),
    val zeroRetention: Boolean? = null,
    val baseUrl: String? = null,
    val protocol: ServerProtocol? = null,
    /** Null keeps the saved headers; an empty list removes them. */
    val headers: List<ServerHeader>? = null,
    val enabledModels: List<String>? = null,
    /** Also makes it the person's main model. */
    val makeDefault: Boolean = false,
) {
    /** What must never show in a message. */
    val secrets: List<String> get() = listOfNotNull(apiKey) + headers.orEmpty().map { it.value }

    override fun toString(): String = "ConnectRequest($provider, $connectionId)"
}

/** A sign-in under way at a provider. */
data class ProviderSignIn(
    val id: String,
    /** The provider's page, opened in the browser. */
    val url: String,
    val expiresInSeconds: Long,
    /** The code to type on that page; null when the page shows a code to paste here. */
    val userCode: String?,
) {
    /** "claude.ai", or with its path when there is a code to type there. */
    val place: String
        get() = url.substringAfter("://").substringBefore('?').substringBefore('#').trimEnd('/').let { if (userCode == null) it.substringBefore('/') else it }.removePrefix("www.")
}

sealed interface SignInStatus {
    data object Pending : SignInStatus

    data object Ready : SignInStatus

    data class Failed(val message: String) : SignInStatus
}

/** Why a sign-in stopped, for the server's records. */
enum class SignInStop(val wire: String) { CANCELLED("cancelled"), REPLACED("replaced"), LEFT("left"), INTERRUPTED("interrupted") }

/** What stops working when a connection goes. */
data class DisconnectPreview(val usedBy: List<String>, val usedByTotal: Int, val mainModel: Boolean, val otherChoice: Boolean)
