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

    /** It needs more than a sign-in: [CatalogApp.setup] says what, or else only the web app can connect it. */
    @SerialName("web") WEB,

    /** A sign-in with a Microsoft account (Outlook, Microsoft Teams), on Microsoft's own page. */
    @SerialName("microsoft") MICROSOFT,
}

/** What an app with [ConnectKind.WEB] asks for. A [kind] this app does not know is left to the web app. */
@Serializable
data class AppSetup(
    val kind: String,
    /** An [ADDRESS] whose server also signs the person in, and one that takes a key. */
    val signIn: Boolean = false,
    val takesKey: Boolean = false,
    val defaultUrl: String? = null,
    val placeholder: String? = null,
    /** Where the person finds their address, in order. */
    val steps: List<String> = emptyList(),
) {
    companion object {
        /** The address of the person's own server. */
        const val ADDRESS = "address"

        /** A key of a service whose agents bots start. */
        const val CLOUD_AGENT = "cloud_agent"
    }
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
    /** With [ConnectKind.MICROSOFT]: the App API route that starts the sign-in. */
    val signInPath: String? = null,
    val logo: String? = null,
    /** What the person must do or know while connecting, shown beside the form. */
    val notes: List<String> = emptyList(),
    val setup: AppSetup? = null,
    /** The ready-made skills that come with it, by name. */
    val skills: List<String> = emptyList(),
) {
    /** The person gives the address of their own server. */
    val asksAddress: Boolean get() = connect == ConnectKind.WEB && setup?.kind == AppSetup.ADDRESS
    val cloudAgent: Boolean get() = connect == ConnectKind.WEB && setup?.kind == AppSetup.CLOUD_AGENT

    /** Only the web app can connect it. */
    val webOnly: Boolean get() = connect == ConnectKind.WEB && !asksAddress && !cloudAgent

    /** Connecting starts with a form, not with the sign-in. */
    val asksFirst: Boolean get() = connect == ConnectKind.KEY || asksAddress || cloudAgent
    val takesKey: Boolean get() = connect == ConnectKind.KEY || connect == ConnectKind.SIGN_IN_OR_KEY
    val signsIn: Boolean get() = connect == ConnectKind.SIGN_IN || connect == ConnectKind.SIGN_IN_OR_KEY || connect == ConnectKind.MICROSOFT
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

    /** A Microsoft account, signed in again through Microsoft. The web app manages the rest of it. */
    @SerialName("microsoft") MICROSOFT,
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
    /** What bots use it for, in the person's words. */
    val description: String = "",
    /** A key of a service whose agents bots start: nothing to check, and only its key changes. */
    val cloudAgent: Boolean = false,
    /** Its server's settings can be changed here. */
    val editable: Boolean = false,
) {
    val connected: Boolean get() = status == AccountStatus.CONNECTED

    /** Bots cannot use it until the person does something. */
    val needsYou: Boolean get() = !connected

    fun usableBy(botId: String): Boolean = allBots || botId in botIds
}

/** The accounts, and the [redirectUri] to allow in a client registered for a server; null on a server that takes none from an app. */
@Serializable
data class AppAccounts(val accounts: List<AppAccount> = emptyList(), val redirectUri: String? = null)

/** What an account asks for when its service must be told of its clients first. */
@Serializable
data class ClientSetup(
    /** The service, and its page to register a client on, when the server knows it. */
    val providerName: String? = null,
    val createUrl: String? = null,
    val secretRequired: Boolean = false,
    val redirectUri: String = "",
    val clientId: String? = null,
)

/** Which bots use something: every one, those made later too, or only [botIds]. */
data class BotAccess(val allBots: Boolean = true, val botIds: List<String> = emptyList()) {
    /** With [botId] turned [on] or off; turning one off while every bot has it keeps the rest of [everyBot]. */
    fun with(botId: String, on: Boolean, everyBot: List<String>): BotAccess =
        BotAccess(false, if (allBots) everyBot.filter { on || it != botId } else if (on) (botIds + botId).distinct() else botIds - botId)

    /** Every bot, or, turned off, each of [everyBot] by name. */
    fun every(on: Boolean, everyBot: List<String>): BotAccess = if (on) BotAccess() else BotAccess(false, everyBot)

    fun has(botId: String): Boolean = allBots || botId in botIds
}

/**
 * What starting a sign-in or a connect answers. A Microsoft sign-in on the phone names the link it
 * comes back on ([returnUrl]) and the [state] that link must carry, in place of a [sessionId].
 */
@Serializable
data class AppSignInStart(
    val status: String,
    val sessionId: String? = null,
    val authorizationUrl: String? = null,
    val accountId: String? = null,
    val returnUrl: String? = null,
    val state: String? = null,
) {
    val needsSignIn: Boolean get() = status == "authorization_required" && authorizationUrl != null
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
    val endpoint: String? = null,
    val client: String,
)

@Serializable
private data class CloudAgentBody(val appId: String, val key: String, val label: String? = null, val allBots: Boolean, val botIds: List<String>)

@Serializable
private data class OAuthClientBody(val clientId: String, val clientSecret: String? = null, val client: String)

@Serializable
private data class CompleteBody(val sessionId: String, val code: String, val state: String)

@Serializable
private data class MicrosoftConnectBody(val appId: String, val client: String)

@Serializable
private data class MicrosoftCompleteBody(val accountId: String, val state: String, val code: String)

@Serializable
private data class BotsBody(val allBots: Boolean, val botIds: List<String>)

@Serializable
private data class RenameBody(val name: String, val description: String? = null)

@Serializable
private data class KeyBody(val key: String)

@Serializable
private data class ClientBody(val client: String)

@Serializable
private data class UseBody(val threadId: String? = null, val messageId: String? = null)

@Serializable
private data class CardSignInBody(val threadId: String?, val messageId: String, val client: String)

@Serializable
private data class Connected(val connected: List<String> = emptyList())

@Serializable
private data class Ok(val ok: Boolean = true)

/** App Connect on the App API: the catalog, the person's accounts, and connecting. */
class AppsApi(private val transport: AppApiTransport) {
    val servers = CustomServers(transport)

    /** The catalog in the person's language; [Tagged.NotModified] while [etag] still matches. */
    suspend fun catalog(etag: String?): Nadi2Result<Tagged<AppCatalog>> =
        transport.getTagged("/apps/catalog", emptyList(), etag, AppCatalog.serializer())

    suspend fun accounts(): Nadi2Result<AppAccounts> = transport.get("/apps/accounts", emptyList(), AppAccounts.serializer())

    /**
     * Connects [appId]: with a [key] for a key app, or by starting a sign-in. [newAccount] adds
     * another account; [botId] with [botOnly] gives the new account to that bot alone. [endpoint]
     * is the person's own address, for an app that asks for one.
     */
    suspend fun connect(
        appId: String,
        client: SignInClient,
        key: String? = null,
        label: String? = null,
        newAccount: Boolean = false,
        botId: String? = null,
        botOnly: Boolean = false,
        endpoint: String? = null,
    ): Nadi2Result<AppSignInStart> = transport.send(
        "POST", "/apps/connect", emptyList(),
        ConnectBody(appId, botId, botOnly.takeIf { it }, newAccount.takeIf { it }, label, key, endpoint, client.wire),
        ConnectBody.serializer(), AppSignInStart.serializer(),
    )

    /** Connects a service whose agents bots start, with a [key] the service checks first. */
    suspend fun connectCloudAgent(appId: String, key: String, label: String?, access: BotAccess): Nadi2Result<AppAccount> = transport.send(
        "POST", "/apps/cloud-agents/connect", emptyList(), CloudAgentBody(appId, key, label, access.allBots, if (access.allBots) emptyList() else access.botIds),
        CloudAgentBody.serializer(), AppAccount.serializer(),
    )

    /** What the account [id] needs before it can sign in. */
    suspend fun clientSetup(id: String): Nadi2Result<ClientSetup> = transport.get("${account(id)}/client", emptyList(), ClientSetup.serializer())

    /** Saves the client the person registered, then starts the sign-in. A null [secret] keeps the saved one. */
    suspend fun saveClient(id: String, clientId: String, secret: String?, client: SignInClient): Nadi2Result<AppSignInStart> =
        transport.send("POST", "${account(id)}/client", emptyList(), OAuthClientBody(clientId, secret, client.wire), OAuthClientBody.serializer(), AppSignInStart.serializer())

    /** Adds a ready-made skill, one that comes with an app. */
    suspend fun addSkill(name: String): Nadi2Result<Unit> =
        transport.send("POST", "/skills/curated/${name.encodeURLPathPart()}/add", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), JsonObject.serializer()).map {}

    /** Finishes a sign-in the phone's sign-in sheet came back from. */
    suspend fun complete(sessionId: String, code: String, state: String): Nadi2Result<Unit> =
        transport.send("POST", "/apps/connect/complete", emptyList(), CompleteBody(sessionId, code, state), CompleteBody.serializer(), JsonObject.serializer()).map { }

    /**
     * Starts the Microsoft sign-in of [app], at the route the catalog names. Another sign-in adds
     * an account, and one of an account already there signs it in again.
     */
    suspend fun connectMicrosoft(app: CatalogApp, client: SignInClient): Nadi2Result<AppSignInStart> = transport.send(
        "POST", app.signInPath ?: MICROSOFT_SIGN_IN_PATH, emptyList(), MicrosoftConnectBody(app.id, client.wire),
        MicrosoftConnectBody.serializer(), AppSignInStart.serializer(),
    )

    /** Finishes a Microsoft sign-in the phone's sign-in sheet came back from. */
    suspend fun completeMicrosoft(accountId: String, state: String, code: String): Nadi2Result<AppAccount> = transport.send(
        "POST", "/apps/microsoft/complete", emptyList(), MicrosoftCompleteBody(accountId, state, code),
        MicrosoftCompleteBody.serializer(), AppAccount.serializer(),
    )

    /** Signs the account in again. */
    suspend fun signInAgain(id: String, client: SignInClient): Nadi2Result<AppSignInStart> =
        transport.send("POST", "${account(id)}/sign-in", emptyList(), ClientBody(client.wire), ClientBody.serializer(), AppSignInStart.serializer())

    suspend fun setBots(id: String, allBots: Boolean, botIds: List<String>): Nadi2Result<AppAccount> =
        transport.send("POST", "${account(id)}/bots", emptyList(), BotsBody(allBots, if (allBots) emptyList() else botIds), BotsBody.serializer(), AppAccount.serializer())

    /** Connects to the account once and answers how it stands. */
    suspend fun test(id: String): Nadi2Result<AppAccount> =
        transport.send("POST", "${account(id)}/test", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), AppAccount.serializer())

    suspend fun rename(id: String, name: String, description: String? = null): Nadi2Result<Unit> =
        transport.send("POST", "${account(id)}/rename", emptyList(), RenameBody(name, description), RenameBody.serializer(), JsonObject.serializer()).map { }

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

    /** Starts the sign-in to the server a card in [botId]'s chat asks about. */
    suspend fun signInToServer(botId: String, serverId: String, client: SignInClient, threadId: String?, messageId: String): Nadi2Result<AppSignInStart> =
        transport.send(
            "POST", "/bots/${botId.encodeURLPathPart()}/apps/${serverId.encodeURLPathPart()}/sign-in", emptyList(),
            CardSignInBody(threadId, messageId, client.wire), CardSignInBody.serializer(), AppSignInStart.serializer(),
        )

    /** A logo's bytes, from the path the catalog gives. */
    suspend fun logo(path: String): Nadi2Result<ByteArray> = transport.bytes("/api/app$path")

    private fun account(id: String) = "/apps/accounts/${id.encodeURLPathPart()}"

    companion object {
        /** Where a Microsoft sign-in starts when the catalog names no route. */
        const val MICROSOFT_SIGN_IN_PATH = "/apps/microsoft/connect"
    }
}
