package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Tagged
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A group of apps in the catalog, in the person's language: "Productivity". */
@Serializable
data class AppCategory(val id: String, val name: String)

/** How an app connects, as the server says. */
@Serializable
enum class ConnectKind {
    /** A sign-in on the app's own page. */
    @SerialName("sign_in") SIGN_IN,

    /** An API key the person pastes. */
    @SerialName("key") KEY,

    /** A sign-in, or a key instead. */
    @SerialName("sign_in_or_key") SIGN_IN_OR_KEY,

    /** Nothing to sign in to. */
    @SerialName("open") OPEN,

    /** Only the web app can connect it. */
    @SerialName("web") WEB,
}

/** An app in the catalog. [logo] is its picture's path under the App API, or null when there is none. */
@Serializable
data class CatalogApp(
    val id: String,
    val name: String,
    val category: String,
    val line: String = "",
    val about: String = "",
    val abilities: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val connect: ConnectKind = ConnectKind.WEB,
    val keyHelpUrl: String? = null,
    val keyPlaceholder: String? = null,
    val logo: String? = null,
) {
    val takesKey: Boolean get() = connect == ConnectKind.KEY || connect == ConnectKind.SIGN_IN_OR_KEY
    val signsIn: Boolean get() = connect == ConnectKind.SIGN_IN || connect == ConnectKind.SIGN_IN_OR_KEY
}

@Serializable
data class AppCatalog(val categories: List<AppCategory> = emptyList(), val apps: List<CatalogApp> = emptyList())

/** Where an account stands. */
@Serializable
enum class AccountStatus {
    @SerialName("connected") CONNECTED,
    @SerialName("needs_sign_in") NEEDS_SIGN_IN,
    @SerialName("not_working") NOT_WORKING,
    @SerialName("needs_client") NEEDS_CLIENT,
    @SerialName("disabled") DISABLED,
    @SerialName("pending") PENDING,
}

/** How an account was connected, which says how to mend it: sign in again, or a new key. */
@Serializable
enum class AccountKind {
    @SerialName("sign_in") SIGN_IN,
    @SerialName("key") KEY,
    @SerialName("open") OPEN,
}

/** One account of an app, or a custom server made on the web ([appId] null). */
@Serializable
data class AppAccount(
    val id: String,
    val appId: String? = null,
    val name: String,
    val status: AccountStatus = AccountStatus.CONNECTED,
    val message: String? = null,
    val toolCount: Int? = null,
    val allBots: Boolean = false,
    val botIds: List<String> = emptyList(),
    val keyHint: String? = null,
    val kind: AccountKind = AccountKind.OPEN,
    val canManage: Boolean = true,
    val organization: Boolean = false,
) {
    val connected: Boolean get() = status == AccountStatus.CONNECTED

    /** Bots cannot use it until the person does something. */
    val needsYou: Boolean get() = !connected

    fun usableBy(botId: String): Boolean = allBots || botId in botIds
}

@Serializable
data class AppAccounts(val accounts: List<AppAccount> = emptyList())

/** What starting a sign-in or a connect answers. */
@Serializable
data class AppSignInStart(
    val status: String,
    val sessionId: String? = null,
    val authorizationUrl: String? = null,
    val accountId: String? = null,
) {
    val needsSignIn: Boolean get() = status == "authorization_required" && authorizationUrl != null && sessionId != null
}

/** Where a sign-in comes back: the phone's sign-in sheet, or the server for the computer's browser. */
enum class SignInClient(val wire: String) { MOBILE("mobile"), DESKTOP("desktop") }

@Serializable
private data class ConnectBody(
    val appId: String,
    val botId: String? = null,
    val botOnly: Boolean? = null,
    val newAccount: Boolean? = null,
    val label: String? = null,
    val key: String? = null,
    val client: String,
)

@Serializable
private data class CompleteBody(val sessionId: String, val code: String, val state: String)

@Serializable
private data class BotsBody(val allBots: Boolean, val botIds: List<String>)

@Serializable
private data class RenameBody(val name: String)

@Serializable
private data class KeyBody(val key: String)

@Serializable
private data class ClientBody(val client: String)

@Serializable
private data class UseBody(val threadId: String? = null, val messageId: String? = null)

@Serializable
private data class Connected(val connected: List<String> = emptyList())

@Serializable
private data class Ok(val ok: Boolean = true)

/** App Connect on the App API: the catalog, the person's accounts, and connecting. */
class AppsApi(private val transport: AppApiTransport) {
    /** The catalog in the person's language; [Tagged.NotModified] while [etag] still matches. */
    suspend fun catalog(etag: String?): Nadi2Result<Tagged<AppCatalog>> =
        transport.getTagged("/apps/catalog", emptyList(), etag, AppCatalog.serializer())

    suspend fun accounts(): Nadi2Result<List<AppAccount>> =
        transport.get("/apps/accounts", emptyList(), AppAccounts.serializer()).map { it.accounts }

    /**
     * Connects [appId]: with a [key] for a key app, or by starting a sign-in. [newAccount] adds
     * another account; [botId] with [botOnly] gives the new account to that bot alone.
     */
    suspend fun connect(
        appId: String,
        client: SignInClient,
        key: String? = null,
        label: String? = null,
        newAccount: Boolean = false,
        botId: String? = null,
        botOnly: Boolean = false,
    ): Nadi2Result<AppSignInStart> = transport.send(
        "POST", "/apps/connect", emptyList(),
        ConnectBody(appId, botId, botOnly.takeIf { it }, newAccount.takeIf { it }, label, key, client.wire),
        ConnectBody.serializer(), AppSignInStart.serializer(),
    )

    /** Finishes a sign-in the phone's sign-in sheet came back from. */
    suspend fun complete(sessionId: String, code: String, state: String): Nadi2Result<Unit> =
        transport.send("POST", "/apps/connect/complete", emptyList(), CompleteBody(sessionId, code, state), CompleteBody.serializer(), JsonObject.serializer()).map { }

    /** Signs the account in again. */
    suspend fun signInAgain(id: String, client: SignInClient): Nadi2Result<AppSignInStart> =
        transport.send("POST", "${account(id)}/sign-in", emptyList(), ClientBody(client.wire), ClientBody.serializer(), AppSignInStart.serializer())

    suspend fun setBots(id: String, allBots: Boolean, botIds: List<String>): Nadi2Result<AppAccount> =
        transport.send("POST", "${account(id)}/bots", emptyList(), BotsBody(allBots, if (allBots) emptyList() else botIds), BotsBody.serializer(), AppAccount.serializer())

    /** Connects to the account once and answers how it stands. */
    suspend fun test(id: String): Nadi2Result<AppAccount> =
        transport.send("POST", "${account(id)}/test", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), AppAccount.serializer())

    suspend fun rename(id: String, name: String): Nadi2Result<Unit> =
        transport.send("POST", "${account(id)}/rename", emptyList(), RenameBody(name), RenameBody.serializer(), JsonObject.serializer()).map { }

    /** Puts a new key on a key account; the app is asked first, and a refused key changes nothing. */
    suspend fun updateKey(id: String, key: String): Nadi2Result<Unit> =
        transport.send("POST", "${account(id)}/key", emptyList(), KeyBody(key), KeyBody.serializer(), JsonObject.serializer()).map { }

    suspend fun remove(id: String): Nadi2Result<Unit> =
        transport.send("POST", "${account(id)}/remove", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), Ok.serializer()).map { }

    /** The apps [botId] can use now, by catalog id. */
    suspend fun botApps(botId: String): Nadi2Result<List<String>> =
        transport.get("/bots/${botId.encodeURLPathPart()}/apps", emptyList(), Connected.serializer()).map { it.connected }

    /** Lets [botId] use the account, as a chat card's "Use in" does. */
    suspend fun useInBot(botId: String, accountId: String, threadId: String? = null, messageId: String? = null): Nadi2Result<AppAccount> =
        transport.send(
            "POST", "/bots/${botId.encodeURLPathPart()}/apps/${accountId.encodeURLPathPart()}/use", emptyList(),
            UseBody(threadId, messageId), UseBody.serializer(), AppAccount.serializer(),
        )

    /** A logo's bytes, from the path the catalog gives. */
    suspend fun logo(path: String): Nadi2Result<ByteArray> = transport.bytes("/api/app$path")

    private fun account(id: String) = "/apps/accounts/${id.encodeURLPathPart()}"
}
