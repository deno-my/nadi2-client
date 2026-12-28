package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** An app beyond the catalog, which every bot of the person's can use once it is connected. */
@Serializable
data class MoreApp(
    val id: String,
    val name: String,
    /** Its picture's path under the App API, or null when there is none. */
    val logo: String? = null,
    val connected: Boolean = false,
    /** Nothing to sign in to. */
    val noAuth: Boolean = false,
    /** A chat app: its connected tools also need its channel to message the bots from. */
    val chatApp: Boolean = false,
) {
    /** The name after the provider: `slack` of `composio:slack`. */
    val slug: String get() = id.substringAfter(':')
}

/** Some of the apps, with how many there are; [nextCursor] reads the next ones, null after the last. */
@Serializable
data class MoreAppPage(val apps: List<MoreApp> = emptyList(), val total: Int = 0, val nextCursor: Int? = null)

/** An account of an app beyond the catalog. */
@Serializable
data class MoreAppAccount(
    val id: String,
    val appId: String,
    val name: String,
    val status: AccountStatus = AccountStatus.CONNECTED,
    /** Shared with the whole organization. */
    val organization: Boolean = false,
    val canManage: Boolean = true,
) {
    val connected: Boolean get() = status == AccountStatus.CONNECTED
}

/** The accounts and their apps. [organization] names the one the person may connect an app for, or is null. */
@Serializable
data class MoreAppAccounts(val accounts: List<MoreAppAccount> = emptyList(), val apps: List<MoreApp> = emptyList(), val organization: String? = null)

/** What a connect answers: the page to sign in on, or that there is none to open. */
@Serializable
data class MoreAppStart(val status: String, val accountId: String, val authorizationUrl: String? = null) {
    val connected: Boolean get() = status == "connected"
}

/** Whether a sign-in has finished. */
@Serializable
enum class SignInCheck {
    @SerialName("connected") CONNECTED,
    @SerialName("pending") PENDING,
    @SerialName("cancelled") CANCELLED,
}

@Serializable
private data class MoreAppConnectBody(val appId: String, val client: String)

@Serializable
private data class MoreAppClientBody(val client: String)

@Serializable
private data class MoreAppCompleteBody(val connectionId: String)

@Serializable
private data class MoreAppChecked(val status: SignInCheck)

@Serializable
private data class MoreAppName(val name: String)

@Serializable
private data class MoreAppTools(val tools: List<MoreAppName> = emptyList())

/** The apps beyond the catalog, on the App API. */
class MoreAppsApi(private val transport: AppApiTransport) {
    /** The apps whose names match [query], from [cursor] on. */
    suspend fun list(query: String = "", cursor: Int? = null): Nadi2Result<MoreAppPage> = transport.get(
        "/apps/more",
        listOfNotNull(query.takeIf { it.isNotEmpty() }?.let { "query" to it }, cursor?.let { "cursor" to "$it" }),
        MoreAppPage.serializer(),
    )

    suspend fun accounts(): Nadi2Result<MoreAppAccounts> = transport.get("/apps/more/accounts", emptyList(), MoreAppAccounts.serializer())

    /** Connects an account of [appId] for the person, or for their whole organization. */
    suspend fun connect(appId: String, client: SignInClient, organization: Boolean): Nadi2Result<MoreAppStart> = transport.send(
        "POST", if (organization) "/apps/more/connect-organization" else "/apps/more/connect", emptyList(),
        MoreAppConnectBody(appId, client.wire), MoreAppConnectBody.serializer(), MoreAppStart.serializer(),
    )

    /** Signs an organization's account in again. */
    suspend fun reconnect(accountId: String, client: SignInClient): Nadi2Result<MoreAppStart> =
        transport.send("POST", "${account(accountId)}/reconnect", emptyList(), MoreAppClientBody(client.wire), MoreAppClientBody.serializer(), MoreAppStart.serializer())

    /** Asks whether the sign-in of [accountId] has finished. */
    suspend fun check(accountId: String): Nadi2Result<SignInCheck> =
        transport.send("POST", "/apps/more/complete", emptyList(), MoreAppCompleteBody(accountId), MoreAppCompleteBody.serializer(), MoreAppChecked.serializer()).map { it.status }

    suspend fun rename(accountId: String, name: String): Nadi2Result<MoreAppAccount> =
        transport.send("POST", "${account(accountId)}/rename", emptyList(), MoreAppName(name), MoreAppName.serializer(), MoreAppAccount.serializer())

    suspend fun remove(accountId: String): Nadi2Result<Unit> =
        transport.send("POST", "${account(accountId)}/remove", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), JsonElement.serializer()).map { }

    /** What bots can do with the connected [appId], by name. */
    suspend fun tools(appId: String): Nadi2Result<List<String>> =
        transport.get("/apps/more/${appId.encodeURLPathPart()}/tools", emptyList(), MoreAppTools.serializer()).map { found -> found.tools.map { it.name } }

    private fun account(id: String) = "/apps/more/accounts/${id.encodeURLPathPart()}"
}
