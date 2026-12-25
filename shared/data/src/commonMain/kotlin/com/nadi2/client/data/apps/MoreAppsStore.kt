package com.nadi2.client.data.apps

import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.said
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The apps that match [query], as far as they have been read. */
data class MoreAppList(
    val query: String = "",
    val apps: List<MoreApp> = emptyList(),
    val total: Int = 0,
    val nextCursor: Int? = null,
    val reading: Boolean = false,
    /** Why it could not be read. */
    val error: String? = null,
) {
    /** Read, and nothing matches. */
    val empty: Boolean get() = apps.isEmpty() && !reading && error == null
}

/** A sign-in on its way. It is [slow] once the app has asked for a while and now waits for the person to come back. */
data class MoreSignIn(val appId: String, val accountId: String? = null, val slow: Boolean = false)

data class MoreAppsState(
    /** The server offers these apps. False until it has said so, and on one that is too old. */
    val offered: Boolean = false,
    val all: MoreAppList = MoreAppList(),
    /** The apps of the search, null while there is none. */
    val found: MoreAppList? = null,
    val accounts: List<MoreAppAccount> = emptyList(),
    /** The apps of [accounts]. */
    val connected: List<MoreApp> = emptyList(),
    /** The organization the person may connect an app for. */
    val organization: String? = null,
    /** What bots can do with each connected app that was opened. */
    val tools: Map<String, List<String>> = emptyMap(),
    /** The app last opened, which stays when the search it was found by ends. */
    val opened: MoreApp? = null,
    val signingIn: MoreSignIn? = null,
    val notice: AppsNotice? = null,
) {
    fun app(id: String): MoreApp? = connected.firstOrNull { it.id == id } ?: opened?.takeIf { it.id == id } ?: all.apps.firstOrNull { it.id == id }

    fun accountsOf(appId: String): List<MoreAppAccount> = accounts.filter { it.appId == appId }

    fun mark(appId: String): AppMark {
        val mine = accountsOf(appId)
        return when {
            mine.isEmpty() -> AppMark.NONE
            mine.any { !it.connected } -> AppMark.NEEDS_YOU
            else -> AppMark.CONNECTED
        }
    }
}

/**
 * The apps beyond the catalog: the list, a page at a time, a search the server makes, the person's
 * accounts, and connecting. The sign-in is in the system browser and does not come back by itself,
 * so the app asks whether it finished [checkEvery], and after [checks] times when it is in front again.
 */
class MoreAppsStore(
    private val api: MoreAppsApi,
    private val client: SignInClient,
    /** Opens a page in the system browser, and answers whether it could. */
    private val open: (url: String) -> Boolean,
    private val checkEvery: Duration = 2.seconds,
    private val checks: Int = 45,
    private val giveUpAfter: Duration = 10.minutes,
) {
    private val mutableState = MutableStateFlow(MoreAppsState())
    val state: StateFlow<MoreAppsState> = mutableState.asStateFlow()

    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Reads the first apps and the accounts. A server without them offers none. */
    suspend fun refresh() {
        when (val read = api.list()) {
            is Nadi2Result.Success -> {
                mutableState.update { it.copy(offered = read.value.apps.isNotEmpty() || it.accounts.isNotEmpty(), all = it.all.refreshed(read.value)) }
                readAccounts()
            }
            is Nadi2Result.Failure -> mutableState.update {
                if (read.error.missingRoute) MoreAppsState() else it.copy(all = if (it.all.apps.isEmpty()) it.all.copy(error = read.error.said) else it.all)
            }
        }
    }

    // Reading again keeps the pages already read, unless the list has changed length.
    private fun MoreAppList.refreshed(page: MoreAppPage) =
        if (apps.size > page.apps.size && total == page.total) copy(apps = page.apps + apps.drop(page.apps.size), error = null) else page.asList("")

    private fun MoreAppPage.asList(query: String) = MoreAppList(query, apps, total, nextCursor)

    suspend fun readAccounts() {
        val read = (api.accounts() as? Nadi2Result.Success)?.value ?: return
        mutableState.update {
            it.copy(offered = it.offered || read.accounts.isNotEmpty(), accounts = read.accounts, connected = read.apps, organization = read.organization)
        }
    }

    /** Searches for [query], or ends the search when it is blank. */
    suspend fun search(query: String) {
        val words = query.trim()
        if (words.isEmpty() || !state.value.offered) {
            mutableState.update { it.copy(found = null) }
            return
        }
        // What the last words found stays until these have an answer.
        mutableState.update { it.copy(found = (it.found ?: MoreAppList()).copy(query = words, reading = true, error = null)) }
        val read = api.list(words)
        mutableState.update {
            when {
                it.found?.query != words -> it
                read is Nadi2Result.Success -> it.copy(found = read.value.asList(words))
                else -> it.copy(found = MoreAppList(words, error = (read as Nadi2Result.Failure).error.said))
            }
        }
    }

    /** Reads the next apps of the search, or of the whole list. */
    suspend fun readMore() {
        val list = state.value.found ?: state.value.all
        val cursor = list.nextCursor ?: return
        if (list.reading) return
        replace(list.query) { it.copy(reading = true) }
        val read = api.list(list.query, cursor)
        replace(list.query) {
            when (read) {
                is Nadi2Result.Success -> MoreAppList(it.query, (it.apps + read.value.apps).distinctBy(MoreApp::id), read.value.total, read.value.nextCursor)
                // Reaching the end of the list again tries again.
                is Nadi2Result.Failure -> it.copy(reading = false)
            }
        }
    }

    private fun replace(query: String, change: (MoreAppList) -> MoreAppList) = mutableState.update {
        if (query.isEmpty()) it.copy(all = change(it.all)) else if (it.found?.query == query) it.copy(found = change(it.found)) else it
    }

    /** The app is in front again: a sign-in in the browser may have finished. */
    fun recheck() {
        wake.trySend(Unit)
    }

    /** Keeps the app whose page is opened. */
    fun keep(app: MoreApp) = mutableState.update { it.copy(opened = app) }

    fun dismissNotice() = mutableState.update { it.copy(notice = null) }

    /** Connects one more account of [app], for the person or for their [organization]. */
    suspend fun connect(app: MoreApp, organization: Boolean = false): ConnectOutcome = signIn(app.id) { api.connect(app.id, client, organization) }

    /** Signs an organization's [account] in again. */
    suspend fun signInAgain(account: MoreAppAccount): ConnectOutcome = signIn(account.appId) { api.reconnect(account.id, client) }

    private suspend fun signIn(appId: String, begin: suspend () -> Nadi2Result<MoreAppStart>): ConnectOutcome {
        mutableState.update { it.copy(signingIn = MoreSignIn(appId), notice = null) }
        val outcome = try {
            when (val started = begin()) {
                is Nadi2Result.Success -> finish(started.value)
                is Nadi2Result.Failure -> ConnectOutcome.Failed(started.error.said)
            }
        } finally {
            mutableState.update { it.copy(signingIn = null) }
        }
        if (outcome is ConnectOutcome.Failed) mutableState.update { it.copy(notice = AppsNotice.Refused(outcome.message)) }
        readAccounts()
        if (outcome is ConnectOutcome.Connected) readTools(appId, again = true)
        return outcome
    }

    private suspend fun finish(start: MoreAppStart): ConnectOutcome {
        if (start.connected) return ConnectOutcome.Connected(start.accountId)
        mutableState.update { it.copy(signingIn = it.signingIn?.copy(accountId = start.accountId)) }
        // A focus from before the browser opened says nothing yet.
        wake.tryReceive()
        if (start.authorizationUrl != null && !open(start.authorizationUrl)) return ConnectOutcome.Failed(AppMessages.BROWSER_NOT_OPENED)
        val began = TimeSource.Monotonic.markNow()
        var asked = 0
        while (began.elapsedNow() < giveUpAfter) {
            val slow = asked >= checks
            if (slow) mutableState.update { it.copy(signingIn = it.signingIn?.copy(slow = true)) }
            withTimeoutOrNull(if (slow) giveUpAfter - began.elapsedNow() else checkEvery) { wake.receive() }
            asked++
            when (val checked = api.check(start.accountId)) {
                is Nadi2Result.Success -> when (checked.value) {
                    SignInCheck.CONNECTED -> return ConnectOutcome.Connected(start.accountId)
                    SignInCheck.CANCELLED -> return ConnectOutcome.Cancelled
                    SignInCheck.PENDING -> Unit
                }
                is Nadi2Result.Failure -> if ((checked.error as? Nadi2Error.Http)?.status == NOT_FOUND) return ConnectOutcome.Cancelled
            }
        }
        return ConnectOutcome.Cancelled
    }

    /** Reads what bots can do with [appId], once unless [again]. */
    suspend fun readTools(appId: String, again: Boolean = false) {
        if (!again && appId in state.value.tools) return
        val tools = (api.tools(appId) as? Nadi2Result.Success)?.value ?: return
        mutableState.update { it.copy(tools = it.tools + (appId to tools)) }
    }

    /** Renames an account. Shows at once; goes back if the server refuses. */
    suspend fun rename(accountId: String, name: String): Boolean {
        val before = state.value.accounts.firstOrNull { it.id == accountId } ?: return false
        val words = name.trim().takeIf { it.isNotEmpty() } ?: return false
        replace(before.copy(name = words))
        return when (val renamed = api.rename(accountId, words)) {
            is Nadi2Result.Success -> {
                replace(renamed.value)
                true
            }
            is Nadi2Result.Failure -> {
                replace(before)
                refuse(renamed.error)
            }
        }
    }

    private fun replace(account: MoreAppAccount) = mutableState.update { s -> s.copy(accounts = s.accounts.map { if (it.id == account.id) account else it }) }

    /** Disconnects an account for good. */
    suspend fun remove(accountId: String): Boolean = when (val removed = api.remove(accountId)) {
        is Nadi2Result.Success -> {
            mutableState.update { s ->
                val gone = s.accounts.firstOrNull { it.id == accountId }
                s.copy(accounts = s.accounts.filterNot { it.id == accountId }, tools = if (gone == null) s.tools else s.tools - gone.appId)
            }
            readAccounts()
            true
        }
        is Nadi2Result.Failure -> refuse(removed.error)
    }

    private fun refuse(error: Nadi2Error): Boolean {
        mutableState.update { it.copy(notice = AppsNotice.Refused(error.said)) }
        return false
    }
}

private const val NOT_FOUND = 404

/** The server is older than the route. */
internal val Nadi2Error.missingRoute: Boolean get() = this is Nadi2Error.Http && (status == NOT_FOUND || status == 405)
