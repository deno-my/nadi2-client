@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.data.auth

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
 * Browser sign-in on iOS with `ASWebAuthenticationSession`, the system sign-in sheet. It hands the
 * callback URL straight back, so the app needs no URL scheme registered for sign-in.
 */
class WebAuthSessionLauncher : BrowserAuthLauncher {
    override suspend fun authenticate(url: String, callbackScheme: String): String? = withContext(Dispatchers.Main) {
        val target = NSURL.URLWithString(url) ?: return@withContext null
        val anchor = PresentationAnchor()
        suspendCancellableCoroutine { continuation ->
            val session = ASWebAuthenticationSession(uRL = target, callbackURLScheme = callbackScheme) { callback, _ ->
                if (continuation.isActive) continuation.resume(callback?.absoluteString)
            }
            session.presentationContextProvider = anchor
            // Shares cookies with Safari, so someone signed in to their identity provider there is not asked again.
            session.prefersEphemeralWebBrowserSession = false
            continuation.invokeOnCancellation { session.cancel() }
            if (!session.start() && continuation.isActive) continuation.resume(null)
        }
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
