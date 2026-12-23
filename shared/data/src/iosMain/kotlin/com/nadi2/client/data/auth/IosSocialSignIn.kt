@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.nadi2.client.data.auth

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.Pkce
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AuthenticationServices.ASAuthorization
import platform.AuthenticationServices.ASAuthorizationAppleIDCredential
import platform.AuthenticationServices.ASAuthorizationAppleIDProvider
import platform.AuthenticationServices.ASAuthorizationController
import platform.AuthenticationServices.ASAuthorizationControllerDelegateProtocol
import platform.AuthenticationServices.ASAuthorizationControllerPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASAuthorizationErrorCanceled
import platform.AuthenticationServices.ASAuthorizationScopeEmail
import platform.AuthenticationServices.ASAuthorizationScopeFullName
import platform.AuthenticationServices.ASPresentationAnchor
import platform.Foundation.NSError
import platform.Foundation.NSPersonNameComponentsFormatter
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.darwin.NSObject
import kotlin.coroutines.resume

/** Apple's own sign-in sheet, and Google's page in the system's sign-in sheet. */
class IosSocialSignIn : SocialSignIn {
    override val providers: Set<SocialProvider> = setOf(SocialProvider.APPLE, SocialProvider.GOOGLE)
    override val passkeys: DevicePasskeys? = IosPasskeys.ofThisApp()

    override suspend fun credential(provider: SocialProvider, options: SignInOptions): Nadi2Result<SocialCredential?> = when (provider) {
        SocialProvider.APPLE -> apple()
        SocialProvider.GOOGLE -> googleCredential(options.googleClientId, WebAuthSessionLauncher(googleIosRedirect(options.googleClientId.orEmpty())))
    }

    private suspend fun apple(): Nadi2Result<SocialCredential?> = withContext(Dispatchers.Main) {
        // Apple signs the challenge into its token; only the server, given the verifier, can match the two.
        val pkce = Pkce.create()
        val request = ASAuthorizationAppleIDProvider().createRequest().apply {
            requestedScopes = listOf(ASAuthorizationScopeFullName, ASAuthorizationScopeEmail)
            nonce = pkce.challenge
        }
        val controller = ASAuthorizationController(listOf(request))
        var sheet: AppleSheet? = null
        val answer = suspendCancellableCoroutine { continuation ->
            // The controller keeps neither of its helpers, so this function does until it answers.
            sheet = AppleSheet(pkce.verifier) { if (continuation.isActive) continuation.resume(it) }
            controller.delegate = sheet
            controller.presentationContextProvider = sheet
            controller.performRequests()
        }
        sheet = null
        answer
    }
}

private class AppleSheet(private val nonce: String, private val done: (Nadi2Result<SocialCredential?>) -> Unit) :
    NSObject(), ASAuthorizationControllerDelegateProtocol, ASAuthorizationControllerPresentationContextProvidingProtocol {
    override fun presentationAnchorForAuthorizationController(controller: ASAuthorizationController): ASPresentationAnchor = frontWindow()

    override fun authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization: ASAuthorization) {
        val credential = didCompleteWithAuthorization.credential as? ASAuthorizationAppleIDCredential
        val token = credential?.identityToken?.let { NSString.create(it, NSUTF8StringEncoding) }?.toString()
        // Apple gives the name once, the first time the person signs in.
        val name = credential?.fullName?.let { NSPersonNameComponentsFormatter().stringFromPersonNameComponents(it) }?.takeIf { it.isNotBlank() }
        done(if (token == null) Nadi2Result.Failure(Nadi2Error.Unexpected("Apple sent no identity token")) else Nadi2Result.Success(SocialCredential.Apple(token, nonce, name)))
    }

    override fun authorizationController(controller: ASAuthorizationController, didCompleteWithError: NSError) =
        done(if (didCompleteWithError.code == ASAuthorizationErrorCanceled) Nadi2Result.Success(null) else Nadi2Result.Failure(Nadi2Error.Unexpected(didCompleteWithError.localizedDescription)))
}
