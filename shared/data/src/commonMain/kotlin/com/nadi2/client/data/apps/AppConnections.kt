package com.nadi2.client.data.apps

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.BrowserAuthLauncher
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.MessagePart
import io.ktor.http.parseQueryString
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The sign-in page could not be opened, which is not the person closing it. */
class BrowserUnavailable(message: String) : Exception(message)

/**
 * The apps a bot can use, and by app id the connections being made or that failed.
 *
 * @property comingSoon Apps the server said cannot be connected from here.
 * @property canSignIn This device can show an app's sign-in page.
 */
data class AppConnectionsState(
    val connected: Set<String> = emptySet(),
    val sending: Map<String, CardSend> = emptyMap(),
    val comingSoon: Set<String> = emptySet(),
    val canSignIn: Boolean = true,
) {
    /** [app] cannot be connected in this version of the app. */
    fun isComingSoon(app: MessagePart.AppConnect): Boolean = !canSignIn || app.appId == null || app.appId in comingSoon
}

/**
 * Connects the apps suggested in the chat of bot [botId], as the older mobile app does: the server
 * begins the sign-in, [browser] shows the app's page over this one, and the code it comes back with
 * is handed to the server. Closing the page or denying access changes nothing. An app that cannot be
 * connected from here is marked as coming soon; the web app is never opened instead.
 *
 * @param browser Shows a sign-in page that returns to [REDIRECT_URI]; null where the device has none.
 */
class AppConnections(
    private val api: AppsApi,
    private val botId: String,
    private val browser: BrowserAuthLauncher?,
) {
    private val mutableState = MutableStateFlow(AppConnectionsState(canSignIn = browser != null))
    private val reading = Mutex()

    val state: StateFlow<AppConnectionsState> = mutableState.asStateFlow()

    /** Reads which apps the bot can use. What is known stays when the server cannot be asked. */
    suspend fun refresh() = reading.withLock {
        val result = api.connected(botId)
        if (result is Nadi2Result.Success) mutableState.update { it.copy(connected = result.value) }
    }

    /** Connects [app]. Does nothing while a sign-in to it is open, or when it is coming soon. */
    suspend fun connect(app: MessagePart.AppConnect) {
        val appId = app.appId
        if (appId == null || browser == null || state.value.isComingSoon(app)) return
        if (state.value.sending[appId]?.busy == true) return
        mutableState.update { it.copy(sending = it.sending + (appId to CardSend(appId))) }
        when (val end = signIn(appId, browser)) {
            End.Connected -> {
                mutableState.update { it.copy(connected = it.connected + appId, sending = it.sending - appId) }
                refresh()
            }
            End.Cancelled -> settle(appId)
            End.ComingSoon -> mutableState.update { it.copy(comingSoon = it.comingSoon + appId, sending = it.sending - appId) }
            is End.Failed -> mutableState.update { it.copy(sending = it.sending + (appId to CardSend(appId, end.error))) }
        }
    }

    private fun settle(appId: String) = mutableState.update { it.copy(sending = it.sending - appId) }

    private suspend fun signIn(appId: String, browser: BrowserAuthLauncher): End {
        val started = when (val result = api.connect(botId, appId)) {
            is Nadi2Result.Success -> result.value ?: return End.Connected
            is Nadi2Result.Failure -> return if (notFromHere(result.error)) End.ComingSoon else failed(result.error)
        }
        val callback = try {
            browser.authenticate { started.url }
        } catch (e: BrowserUnavailable) {
            return End.Failed(CardError.Refused(""))
        } ?: return End.Cancelled
        val link = callback.url.substringBefore('#')
        if (link.substringBefore('?') != REDIRECT_URI) return End.Failed(CardError.Refused(""))
        val query = parseQueryString(link.substringAfter('?', ""))
        val code = query["code"]
        if (code.isNullOrEmpty()) {
            val error = query["error"]
            return if (error == null || error == "access_denied") End.Cancelled else End.Failed(CardError.Refused(""))
        }
        if (query["state"] != started.sessionId) return End.Failed(CardError.Refused(""))
        return when (val done = api.complete(started.sessionId, code)) {
            is Nadi2Result.Success -> End.Connected
            is Nadi2Result.Failure -> failed(done.error)
        }
    }

    /** The app asks for a key or an address, or the server is older than these routes. */
    private fun notFromHere(error: Nadi2Error) = error is Nadi2Error.Http && (error.code == NEEDS_WEB || error.status == 404)

    private fun failed(error: Nadi2Error) = End.Failed(if (error is Nadi2Error.Network) CardError.Offline else CardError.Refused(error.message))

    private sealed interface End {
        data object Connected : End

        data object Cancelled : End

        data object ComingSoon : End

        class Failed(val error: CardError) : End
    }

    companion object {
        /** Where an app's sign-in returns: the older mobile app's link, which the website hands every app sign-in to. */
        const val REDIRECT_URI: String = "nadi2://mcp-oauth"

        private const val NEEDS_WEB = "APP_NEEDS_WEB"
    }
}
