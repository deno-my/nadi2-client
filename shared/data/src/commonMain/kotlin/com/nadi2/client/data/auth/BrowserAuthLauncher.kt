package com.nadi2.client.data.auth

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Opens a sign-in page in the browser and waits for the app's callback URL. */
fun interface BrowserAuthLauncher {
    /**
     * Opens [url] and returns the URL the browser was sent back to, which starts with
     * [callbackScheme]`:`. Returns null when the person cancelled or the browser could not open.
     */
    suspend fun authenticate(url: String, callbackScheme: String): String?
}

/**
 * Links the operating system hands the app, such as `nadi2://sign-in?...` after a browser
 * sign-in. Platform code calls [deliver]; the sign-in flow waits on [links].
 */
class DeepLinkInbox {
    private val flow = MutableSharedFlow<String>(extraBufferCapacity = 8)

    val links: SharedFlow<String> = flow.asSharedFlow()

    /** Hands a link to whoever is waiting. Links nobody waits for are dropped. */
    fun deliver(url: String): Boolean = flow.tryEmit(url)
}

/**
 * Browser sign-in for platforms where the system browser returns through a registered URL
 * scheme: Android, and the macOS desktop app when packaged. [openUrl] opens the system browser
 * and returns false when it could not.
 */
class DeepLinkBrowserAuthLauncher(
    private val inbox: DeepLinkInbox,
    private val timeoutMillis: Long = 10 * 60_000L,
    private val openUrl: (String) -> Boolean,
) : BrowserAuthLauncher {
    override suspend fun authenticate(url: String, callbackScheme: String): String? = coroutineScope {
        // Listen before opening the browser, so a fast callback is not missed.
        val callback = async(start = CoroutineStart.UNDISPATCHED) {
            inbox.links.first { it.startsWith("$callbackScheme:", ignoreCase = true) }
        }
        if (!openUrl(url)) {
            callback.cancel()
            return@coroutineScope null
        }
        withTimeoutOrNull(timeoutMillis) { callback.await() }.also { callback.cancel() }
    }
}
