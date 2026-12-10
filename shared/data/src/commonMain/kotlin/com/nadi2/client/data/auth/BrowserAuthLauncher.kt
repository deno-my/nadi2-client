package com.nadi2.client.data.auth

import com.nadi2.client.api.Nadi2AuthApi
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Where the browser came back to after sign-in: the return link used, and the full link with its query. */
data class BrowserCallback(val redirectUri: String, val url: String)

/** Opens the sign-in page in the browser and waits for the browser to come back to the app. */
fun interface BrowserAuthLauncher {
    /**
     * Picks this platform's return link, opens the page [authorizeUrl] builds for it, and returns
     * where the browser came back to. Returns null when the person cancelled, the browser could
     * not open, or nothing came back in time.
     */
    suspend fun authenticate(authorizeUrl: (redirectUri: String) -> String): BrowserCallback?
}

/**
 * Links the operating system hands the app, such as `nadi2app://auth/callback?...` after a
 * browser sign-in. Platform code calls [deliver]; the sign-in flow waits on [links].
 */
class DeepLinkInbox {
    private val flow = MutableSharedFlow<String>(extraBufferCapacity = 8)

    val links: SharedFlow<String> = flow.asSharedFlow()

    /** Hands a link to whoever is waiting. Links nobody waits for are dropped. */
    fun deliver(url: String): Boolean = flow.tryEmit(url)
}

/**
 * Browser sign-in where the system browser returns through a registered URL scheme (Android).
 * [openUrl] opens the system browser and returns false when it could not.
 */
class DeepLinkBrowserAuthLauncher(
    private val inbox: DeepLinkInbox,
    private val redirectUri: String = Nadi2AuthApi.APP_REDIRECT_URI,
    private val timeoutMillis: Long = 10 * 60_000L,
    private val openUrl: (String) -> Boolean,
) : BrowserAuthLauncher {
    override suspend fun authenticate(authorizeUrl: (redirectUri: String) -> String): BrowserCallback? = coroutineScope {
        // Listen before opening the browser, so a fast return is not missed.
        val callback = async(start = CoroutineStart.UNDISPATCHED) {
            inbox.links.first { it.substringBefore('?').substringBefore('#') == redirectUri }
        }
        if (!openUrl(authorizeUrl(redirectUri))) {
            callback.cancel()
            return@coroutineScope null
        }
        withTimeoutOrNull(timeoutMillis) { callback.await() }
            .also { callback.cancel() }
            ?.let { BrowserCallback(redirectUri, it) }
    }
}
