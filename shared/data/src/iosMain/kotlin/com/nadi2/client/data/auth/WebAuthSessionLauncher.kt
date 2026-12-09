@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.data.auth

import com.nadi2.client.api.Nadi2AuthApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject
import kotlin.coroutines.resume

/**
 * Browser sign-in on iOS with `ASWebAuthenticationSession`, the system sign-in sheet. It returns to
 * `nadi2app://auth/callback` and hands that link straight back, so the app needs no URL scheme
 * registered for sign-in.
 */
class WebAuthSessionLauncher : BrowserAuthLauncher {
    override suspend fun authenticate(authorizeUrl: (redirectUri: String) -> String): BrowserCallback? = withContext(Dispatchers.Main) {
        val redirectUri = Nadi2AuthApi.APP_REDIRECT_URI
        val target = NSURL.URLWithString(authorizeUrl(redirectUri)) ?: return@withContext null
        val anchor = PresentationAnchor()
        val url: String? = suspendCancellableCoroutine { continuation ->
            val session = ASWebAuthenticationSession(uRL = target, callbackURLScheme = Nadi2AuthApi.APP_CALLBACK_SCHEME) { callback, _ ->
                if (continuation.isActive) continuation.resume(callback?.absoluteString)
            }
            session.presentationContextProvider = anchor
            // Shares cookies with Safari, so someone signed in to their identity provider there is not asked again.
            session.prefersEphemeralWebBrowserSession = false
            continuation.invokeOnCancellation { session.cancel() }
            if (!session.start() && continuation.isActive) continuation.resume(null)
        }
        url?.let { BrowserCallback(redirectUri, it) }
    }

    private class PresentationAnchor : NSObject(), ASWebAuthenticationPresentationContextProvidingProtocol {
        override fun presentationAnchorForWebAuthenticationSession(session: ASWebAuthenticationSession): ASPresentationAnchor {
            val scenes = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>()
            return scenes.flatMap { scene -> scene.windows.filterIsInstance<UIWindow>() }.firstOrNull { it.isKeyWindow() }
                ?: scenes.firstOrNull()?.windows?.firstOrNull() as? UIWindow
                ?: UIWindow()
        }
    }
}
