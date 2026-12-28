package com.nadi2.client.data.organizations

import kotlinx.serialization.Serializable

/** A model everyone in an organization can use. The server never sends back its key. */
@Serializable
data class OrganizationModel(val id: String, val provider: String, val modelId: String, val label: String = "")

@Serializable
data class OrganizationModels(val connections: List<OrganizationModel> = emptyList(), val canManage: Boolean = false)

/** A model to share. Its key is sent once, and is in nothing this prints. */
class NewOrganizationModel(val provider: String, val modelId: String, val label: String, val apiKey: String, /** Of an OpenAI compatible server. */ val baseUrl: String? = null) {
    override fun toString() = "NewOrganizationModel($provider, $modelId)"
}

/** A login the bots of an organization sign in with. */
@Serializable
data class OrganizationLogin(
    val id: String,
    /** The website, as `https://shop.example.com`. */
    val origin: String,
    val name: String,
    /** The bots that may use it. */
    val botIds: List<String> = emptyList(),
    /** Signed in to the website now. */
    val hasSession: Boolean = false,
) {
    /** The website as a person reads it. */
    val site: String get() = origin.substringAfter("://").trimEnd('/')
}

/** The logins an organization shares, without anything protected. */
@Serializable
data class OrganizationVault(
    /** False on a server that cannot sign in for the bots. */
    val signInAvailable: Boolean = false,
    /** The organization's bots, to choose from. */
    val agents: List<Bot> = emptyList(),
    val logins: List<OrganizationLogin> = emptyList(),
) {
    @Serializable
    data class Bot(val id: String, val name: String, val spaceName: String? = null)
}

/**
 * What signing in to a website takes: the page, and what its fields, its button and the page after
 * are called. The name and password are sent once, and are in nothing this prints.
 */
class WebsiteSignIn(
    val url: String,
    val usernameLabel: String,
    val username: String,
    val passwordLabel: String,
    val password: String,
    val submitLabel: String,
    /** The heading of the page that shows when it worked. */
    val successHeading: String,
) {
    override fun toString() = "WebsiteSignIn"
}

/** An app or tool server people of an organization have connected. */
@Serializable
data class OrganizationApp(
    /** `app` or `mcp`. */
    val kind: String,
    /** Null for those that are not named: other apps, or tool servers. */
    val name: String? = null,
    val connectedMembers: Int = 0,
    /** Shared with everyone. */
    val shared: Boolean = false,
) {
    val isServer: Boolean get() = kind == "mcp"
}

/** A typed website as an address the server takes, `https://` and nothing after the host; null for anything else. */
fun websiteOrigin(typed: String): String? {
    val text = typed.trim()
    if ("://" in text && !text.startsWith("https://", ignoreCase = true)) return null
    val host = text.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').lowercase()
    return "https://$host".takeIf { isDomain(host.substringBefore(':')) }
}
