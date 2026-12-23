package com.nadi2.client.data.apps

import com.nadi2.client.api.Tagged
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.said
import io.ktor.http.Parameters
import io.ktor.http.Url
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** How this platform signs in to an app. */
sealed interface AppSignInMode {
    val client: SignInClient

    /**
     * The phone's sign-in sheet. [open] shows the app's page and answers the link it came back
     * on, or null when the person cancelled.
     */
    class Sheet(val open: suspend (url: String) -> String?) : AppSignInMode {
        override val client: SignInClient get() = SignInClient.MOBILE
    }

    /**
     * The computer's own browser. The server finishes the sign-in, so the app reads the account
     * again [checkEvery] and when its window comes back to the front, for up to [giveUpAfter].
     */
    class Browser(
        val open: (url: String) -> Boolean,
        val checkEvery: Duration = 3.seconds,
        val giveUpAfter: Duration = 10.minutes,
    ) : AppSignInMode {
        override val client: SignInClient get() = SignInClient.DESKTOP
    }
}

/** How a connect, a sign-in again or a new key ended. */
sealed interface ConnectOutcome {
    /** Connected; [accountId] names the account when the server said. */
    data class Connected(val accountId: String?) : ConnectOutcome

    /** The sign-in was cancelled or never came back: nothing was connected. */
    data object Cancelled : ConnectOutcome

    /** The app did not accept the key; nothing was saved. [message] is the server's sentence. */
    data class KeyRefused(val message: String) : ConnectOutcome

    /** The service must be told of its clients first. The account is saved, and asks for one. */
    data class NeedsClient(val accountId: String?) : ConnectOutcome

    data class Failed(val message: String) : ConnectOutcome
}

/** A short line the page shows for a moment. */
sealed interface AppsNotice {
    data object SignInCancelled : AppsNotice

    /** A change the server refused, in its words. */
    data class Refused(val message: String) : AppsNotice
}

/** A sign-in on its way: which app, and whether it is in the computer's browser. */
data class SigningIn(val appId: String?, val accountId: String?, val inBrowser: Boolean)

data class AppsState(
    val catalog: AppCatalog? = null,
    /** The person's accounts, and the custom servers made on the web. */
    val accounts: List<AppAccount> = emptyList(),
    val accountsRead: Boolean = false,
    /** The address to allow in a client registered for a server; null while this server takes no custom servers from an app. */
    val redirectUri: String? = null,
    /** Why the catalog could not be read, while there is none to show. */
    val error: String? = null,
    val notice: AppsNotice? = null,
    val signingIn: SigningIn? = null,
) {
    /** Custom servers can be added and edited here. */
    val takesServers: Boolean get() = redirectUri != null

    val ready: Boolean get() = catalog != null && accountsRead

    fun app(appId: String?): CatalogApp? = appId?.let { id -> catalog?.apps?.firstOrNull { it.id == id } }

    fun accountsOf(appId: String): List<AppAccount> = accounts.filter { it.appId == appId }

    /** Custom servers made on the web, which the app shows but does not edit. */
    val custom: List<AppAccount> get() = accounts.filter { it.appId == null || app(it.appId) == null }
}

/** Where an app stands in the catalog's mark: connected, needing the person, or neither. */
enum class AppMark { NONE, CONNECTED, NEEDS_YOU }

fun AppsState.mark(appId: String): AppMark {
    val mine = accountsOf(appId)
    return when {
        mine.isEmpty() -> AppMark.NONE
        mine.any { it.needsYou } -> AppMark.NEEDS_YOU
        else -> AppMark.CONNECTED
    }
}

/** How an app stands for one bot, as a chat card shows it. */
enum class BotAppState { CONNECT, USE_IN_BOT, CONNECTED }

fun AppsState.forBot(appId: String, botId: String): BotAppState {
    val ready = accountsOf(appId).filter { it.connected }
    return when {
        ready.any { it.usableBy(botId) } -> BotAppState.CONNECTED
        ready.isNotEmpty() -> BotAppState.USE_IN_BOT
        else -> BotAppState.CONNECT
    }
}

/**
 * App Connect: the catalog, kept with its ETag so an unchanged one is not sent again, and the
 * person's accounts. Changes to an account's bots show at once and go back if the server refuses.
 * Read on open and on return to the app.
 */
class AppsStore(val api: AppsApi, private val mode: AppSignInMode?) {
    private val mutableState = MutableStateFlow(AppsState())
    val state: StateFlow<AppsState> = mutableState.asStateFlow()

    private val readLock = Mutex()
    private var etag: String? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Reads the catalog, unless it is unchanged, and the accounts. */
    suspend fun refresh() = readLock.withLock {
        coroutineScope {
            val catalog = async { api.catalog(etag) }
            val accounts = async { api.accounts() }
            when (val result = catalog.await()) {
                is Nadi2Result.Success -> when (val tagged = result.value) {
                    is Tagged.Fresh -> {
                        etag = tagged.etag
                        mutableState.update { it.copy(catalog = tagged.value, error = null) }
                    }
                    Tagged.NotModified -> mutableState.update { it.copy(error = null) }
                }
                is Nadi2Result.Failure -> mutableState.update { it.copy(error = if (it.catalog == null) result.error.said else null) }
            }
            take(accounts.await())
        }
    }

    /** Reads the accounts again. */
    suspend fun readAccounts() = take(api.accounts())

    private fun take(result: Nadi2Result<AppAccounts>) {
        when (result) {
            is Nadi2Result.Success -> mutableState.update { it.copy(accounts = result.value.accounts, accountsRead = true, redirectUri = result.value.redirectUri) }
            is Nadi2Result.Failure -> mutableState.update { if (it.accountsRead) it else it.copy(error = it.error ?: result.error.said) }
        }
    }

    /** The computer's window is in front again: a sign-in in the browser may have finished. */
    fun recheck() {
        wake.trySend(Unit)
    }

    fun dismissNotice() = mutableState.update { it.copy(notice = null) }

    /**
     * Connects [app]: with [key] for a key app, or by its sign-in. [newAccount] adds another
     * account; [botId] with [botOnly] gives the new one to that bot alone. [address] is the
     * person's own, for an app that asks for one.
     */
    suspend fun connect(
        app: CatalogApp,
        key: String? = null,
        label: String? = null,
        newAccount: Boolean = false,
        botId: String? = null,
        botOnly: Boolean = false,
        address: String? = null,
    ): ConnectOutcome {
        val client = mode?.client ?: SignInClient.MOBILE
        if (app.connect == ConnectKind.MICROSOFT) return connectMicrosoft(app)
        val start = when (val result = api.connect(app.id, client, key?.trim(), label?.trim()?.takeIf { it.isNotEmpty() }, newAccount, botId, botOnly && botId != null, address?.trim())) {
            is Nadi2Result.Success -> result.value
            is Nadi2Result.Failure -> return refused(result.error, app.id)
        }
        return finish(app.id, start)
    }

    /** Connects a service whose agents bots start. The service checks the key before anything is saved. */
    suspend fun connectCloudAgent(app: CatalogApp, key: String, label: String?, access: BotAccess): ConnectOutcome =
        when (val result = api.connectCloudAgent(app.id, key.trim(), label?.trim()?.takeIf { it.isNotEmpty() }, access)) {
            is Nadi2Result.Success -> {
                readAccounts()
                ConnectOutcome.Connected(result.value.id)
            }
            is Nadi2Result.Failure -> refused(result.error)
        }

    suspend fun clientSetup(account: AppAccount): Nadi2Result<ClientSetup> = api.clientSetup(account.id)

    /** Saves the client [account]'s service asks for, then signs in. */
    suspend fun saveClient(account: AppAccount, clientId: String, secret: String?): ConnectOutcome =
        when (val result = api.saveClient(account.id, clientId.trim(), secret?.trim()?.takeIf { it.isNotEmpty() }, mode?.client ?: SignInClient.MOBILE)) {
            is Nadi2Result.Success -> finish(account.appId, result.value)
            is Nadi2Result.Failure -> refused(result.error, account.appId, account.id)
        }

    /**
     * Signs in with a Microsoft account: a new one adds an account, and one already there is
     * signed in again. On the computer the server finishes it in the browser.
     */
    private suspend fun connectMicrosoft(app: CatalogApp): ConnectOutcome {
        val start = when (val result = api.connectMicrosoft(app, mode?.client ?: SignInClient.MOBILE)) {
            is Nadi2Result.Success -> result.value
            is Nadi2Result.Failure -> return refused(result.error)
        }
        return finish(app.id, start)
    }

    /** Signs [account] in again, which also lets the person pick another account on the app's page. */
    suspend fun signInAgain(account: AppAccount): ConnectOutcome {
        if (account.kind == AccountKind.MICROSOFT) {
            val app = state.value.app(account.appId) ?: return ConnectOutcome.Failed(AppMessages.APP_NOT_LISTED)
            return connectMicrosoft(app)
        }
        val start = when (val result = api.signInAgain(account.id, mode?.client ?: SignInClient.MOBILE)) {
            is Nadi2Result.Success -> result.value
            is Nadi2Result.Failure -> return refused(result.error, account.appId, account.id)
        }
        return finish(account.appId, start)
    }

    /** Signs in to the server a card in [botId]'s chat asks about. */
    suspend fun signInToServer(botId: String, serverId: String, threadId: String?, messageId: String): ConnectOutcome =
        when (val result = api.signInToServer(botId, serverId, mode?.client ?: SignInClient.MOBILE, threadId, messageId)) {
            is Nadi2Result.Success -> finish(null, result.value)
            is Nadi2Result.Failure -> refused(result.error)
        }

    /** Puts a new key on [account]. A key the app refuses changes nothing. */
    suspend fun updateKey(account: AppAccount, key: String): ConnectOutcome = when (val result = api.updateKey(account.id, key.trim())) {
        is Nadi2Result.Success -> {
            readAccounts()
            ConnectOutcome.Connected(account.id)
        }
        is Nadi2Result.Failure -> refused(result.error)
    }

    private suspend fun refused(error: Nadi2Error, appId: String? = null, accountId: String? = null): ConnectOutcome = when ((error as? Nadi2Error.Http)?.code) {
        KEY_REFUSED -> ConnectOutcome.KeyRefused(error.message)
        CLIENT_REQUIRED -> {
            readAccounts()
            // The refusal names no account; the one just made is the app's that now asks for a client.
            ConnectOutcome.NeedsClient(accountId ?: state.value.accounts.lastOrNull { it.appId == appId && it.status == AccountStatus.NEEDS_CLIENT }?.id)
        }
        else -> ConnectOutcome.Failed(error.said)
    }

    private suspend fun finish(appId: String?, start: AppSignInStart): ConnectOutcome {
        if (!start.needsSignIn) {
            readAccounts()
            return ConnectOutcome.Connected(start.accountId)
        }
        val mode = mode ?: return ConnectOutcome.Failed(AppMessages.NO_SIGN_IN_PAGE)
        mutableState.update { it.copy(signingIn = SigningIn(appId, start.accountId, inBrowser = mode is AppSignInMode.Browser)) }
        val outcome = try {
            when (mode) {
                is AppSignInMode.Sheet -> inSheet(mode, start)
                is AppSignInMode.Browser -> inBrowser(mode, start)
            }
        } finally {
            mutableState.update { it.copy(signingIn = null) }
        }
        if (outcome == ConnectOutcome.Cancelled) mutableState.update { it.copy(notice = AppsNotice.SignInCancelled) }
        readAccounts()
        return outcome
    }

    private suspend fun inSheet(mode: AppSignInMode.Sheet, start: AppSignInStart): ConnectOutcome {
        val link = mode.open(start.authorizationUrl!!) ?: return ConnectOutcome.Cancelled
        val query = runCatching { Url(link).parameters }.getOrNull() ?: return ConnectOutcome.Cancelled
        if (start.returnUrl != null) return microsoftReturned(start, link, query)
        val code = query["code"]
        // A link from another sign-in, or one changed on the way, is not finished.
        if (code == null || start.sessionId == null || query["state"] != start.sessionId) return ConnectOutcome.Cancelled
        return when (val done = api.complete(start.sessionId!!, code, start.sessionId)) {
            is Nadi2Result.Success -> ConnectOutcome.Connected(start.accountId)
            is Nadi2Result.Failure -> ConnectOutcome.Failed(done.error.said)
        }
    }

    /** Finishes a Microsoft sign-in that came back on its own link with its own state. */
    private suspend fun microsoftReturned(start: AppSignInStart, link: String, query: Parameters): ConnectOutcome {
        val code = query["code"]
        val state = start.state
        val accountId = start.accountId
        if (link.substringBefore('?') != start.returnUrl || state == null || accountId == null || query["state"] != state) {
            return ConnectOutcome.Cancelled
        }
        if (code == null) {
            return if (query["error"] == "access_denied") ConnectOutcome.Cancelled else ConnectOutcome.Failed(AppMessages.MICROSOFT_UNFINISHED)
        }
        return when (val done = api.completeMicrosoft(accountId, state, code)) {
            is Nadi2Result.Success -> ConnectOutcome.Connected(done.value.id)
            is Nadi2Result.Failure -> ConnectOutcome.Failed(done.error.said)
        }
    }

    private suspend fun inBrowser(mode: AppSignInMode.Browser, start: AppSignInStart): ConnectOutcome {
        if (!mode.open(start.authorizationUrl!!)) return ConnectOutcome.Failed(AppMessages.BROWSER_NOT_OPENED)
        val accountId = start.accountId ?: return ConnectOutcome.Cancelled
        // A focus from before the browser opened says nothing yet.
        wake.tryReceive()
        val began = TimeSource.Monotonic.markNow()
        while (began.elapsedNow() < mode.giveUpAfter) {
            withTimeoutOrNull(mode.checkEvery) { wake.receive() }
            val accounts = (api.accounts() as? Nadi2Result.Success)?.value?.accounts ?: continue
            mutableState.update { it.copy(accounts = accounts, accountsRead = true) }
            if (accounts.any { it.id == accountId && it.connected }) return ConnectOutcome.Connected(accountId)
        }
        return ConnectOutcome.Cancelled
    }

    /** Lets [botIds] use the account, or every bot. Shows at once; goes back if the server refuses. */
    suspend fun setBots(accountId: String, allBots: Boolean, botIds: List<String>): Boolean {
        val before = state.value.accounts.firstOrNull { it.id == accountId } ?: return false
        replace(before.copy(allBots = allBots, botIds = if (allBots) emptyList() else botIds.distinct()))
        return when (val result = api.setBots(accountId, allBots, botIds.distinct())) {
            is Nadi2Result.Success -> {
                replace(result.value)
                true
            }
            is Nadi2Result.Failure -> {
                replace(before)
                mutableState.update { it.copy(notice = AppsNotice.Refused(result.error.said)) }
                false
            }
        }
    }

    /**
     * Turns the account on or off for one bot, as the bot's apps page does. Turning off an account
     * that is on for all bots keeps it for every other bot of [everyBot].
     */
    suspend fun setForBot(accountId: String, botId: String, on: Boolean, everyBot: List<String>): Boolean {
        val account = state.value.accounts.firstOrNull { it.id == accountId } ?: return false
        if (account.usableBy(botId) == on) return true
        return when {
            on -> setBots(accountId, false, account.botIds + botId)
            account.allBots -> setBots(accountId, false, everyBot.filter { it != botId })
            else -> setBots(accountId, false, account.botIds - botId)
        }
    }

    /** Lets [botId] use the account from a chat card's "Use in". */
    suspend fun useInBot(botId: String, accountId: String, threadId: String? = null, messageId: String? = null): Boolean =
        when (val result = api.useInBot(botId, accountId, threadId, messageId)) {
            is Nadi2Result.Success -> {
                replace(result.value)
                true
            }
            is Nadi2Result.Failure -> {
                mutableState.update { it.copy(notice = AppsNotice.Refused(result.error.said)) }
                false
            }
        }

    /** Connects to the account once and shows how it stands. */
    suspend fun test(accountId: String): AppAccount? = when (val result = api.test(accountId)) {
        is Nadi2Result.Success -> result.value.also(::replace)
        is Nadi2Result.Failure -> {
            mutableState.update { it.copy(notice = AppsNotice.Refused(result.error.said)) }
            null
        }
    }

    /**
     * Adds a custom server, and signs in to one that asks for it. It stays added when the sign-in
     * is cancelled or its service wants a client first; its own page goes on from there.
     */
    suspend fun addServer(name: String, access: ServerAccess, signsIn: Boolean, client: ServerClient?): ConnectOutcome {
        val added = when (val result = api.servers.add(name.trim(), access, client)) {
            is Nadi2Result.Success -> result.value
            is Nadi2Result.Failure -> return refused(result.error)
        }
        readAccounts()
        if (!signsIn) return ConnectOutcome.Connected(added.id)
        val outcome = signInAgain(added)
        if (outcome is ConnectOutcome.Connected) api.test(added.id).let { if (it is Nadi2Result.Success) replace(it.value) }
        // Trying again would add it twice, so what went wrong is said on its page.
        if (outcome is ConnectOutcome.Failed) mutableState.update { it.copy(notice = AppsNotice.Refused(outcome.message)) }
        return if (outcome is ConnectOutcome.NeedsClient) outcome else ConnectOutcome.Connected(added.id)
    }

    /** Saves a custom server's settings, then its [description] when that changed. */
    suspend fun saveServer(id: String, edit: ServerEdit?, name: String, description: String?): Nadi2Result<AppAccount> {
        if (edit != null) when (val saved = api.servers.save(id, edit)) {
            is Nadi2Result.Success -> replace(saved.value)
            is Nadi2Result.Failure -> return saved
        }
        val account = state.value.accounts.first { it.id == id }
        if (description == null && name == account.name) return Nadi2Result.Success(account)
        return when (val renamed = api.rename(id, name, description)) {
            is Nadi2Result.Success -> {
                readAccounts()
                Nadi2Result.Success(state.value.accounts.firstOrNull { it.id == id } ?: account)
            }
            is Nadi2Result.Failure -> renamed
        }
    }

    suspend fun rename(accountId: String, name: String): Boolean {
        val before = state.value.accounts.firstOrNull { it.id == accountId } ?: return false
        val words = name.trim().takeIf { it.isNotEmpty() } ?: return false
        replace(before.copy(name = words))
        return when (val result = api.rename(accountId, words)) {
            is Nadi2Result.Success -> true
            is Nadi2Result.Failure -> {
                replace(before)
                mutableState.update { it.copy(notice = AppsNotice.Refused(result.error.said)) }
                false
            }
        }
    }

    /** Disconnects the account for good. */
    suspend fun remove(accountId: String): Boolean = when (val result = api.remove(accountId)) {
        is Nadi2Result.Success -> {
            mutableState.update { s -> s.copy(accounts = s.accounts.filterNot { it.id == accountId }) }
            true
        }
        is Nadi2Result.Failure -> {
            mutableState.update { it.copy(notice = AppsNotice.Refused(result.error.said)) }
            false
        }
    }

    private fun replace(account: AppAccount) = mutableState.update { s ->
        s.copy(accounts = s.accounts.map { if (it.id == account.id) account else it })
    }

    companion object {
        /** The server's code for a key the app did not accept. */
        const val KEY_REFUSED = "KEY_REFUSED"

        /** The server's code for a service that must be told of its clients first. */
        const val CLIENT_REQUIRED = "MCP_OAUTH_CLIENT_REQUIRED"

        /** The link a phone's app sign-in comes back on. */
        const val RETURN_LINK = "nadi2://mcp-oauth"
    }
}
