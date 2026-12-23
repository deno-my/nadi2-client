@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.nadi2.client.data.auth

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import platform.AuthenticationServices.ASAuthorization
import platform.AuthenticationServices.ASAuthorizationController
import platform.AuthenticationServices.ASAuthorizationControllerDelegateProtocol
import platform.AuthenticationServices.ASAuthorizationControllerPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASAuthorizationErrorCanceled
import platform.AuthenticationServices.ASAuthorizationPlatformPublicKeyCredentialAssertion
import platform.AuthenticationServices.ASAuthorizationPlatformPublicKeyCredentialProvider
import platform.AuthenticationServices.ASAuthorizationPlatformPublicKeyCredentialRegistration
import platform.AuthenticationServices.ASAuthorizationRequest
import platform.AuthenticationServices.ASPresentationAnchor
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.create
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.coroutines.resume

/**
 * An iPhone's passkey sheet. [ofThisApp] is null until the app is built with the server's domain
 * (`NadiPasskeyDomain` in Info.plist beside the associated domain), as the system refuses it before.
 */
class IosPasskeys private constructor() : DevicePasskeys {
    override suspend fun create(options: PasskeyCreation) =
        ask(ASAuthorizationPlatformPublicKeyCredentialProvider(options.domain).createCredentialRegistrationRequestWithChallenge(options.challenge.data(), options.userName, options.userId.data()))

    override suspend fun sign(options: PasskeyRequest) =
        ask(ASAuthorizationPlatformPublicKeyCredentialProvider(options.domain).createCredentialAssertionRequestWithChallenge(options.challenge.data()))

    private suspend fun ask(request: ASAuthorizationRequest): Nadi2Result<JsonObject?> = withContext(Dispatchers.Main) {
        val controller = ASAuthorizationController(listOf(request))
        var sheet: PasskeySheet? = null
        val answer = suspendCancellableCoroutine { continuation ->
            // The controller keeps neither of its helpers, so this function does until it answers.
            sheet = PasskeySheet { if (continuation.isActive) continuation.resume(it) }
            controller.delegate = sheet
            controller.presentationContextProvider = sheet
            controller.performRequests()
        }
        sheet = null
        answer
    }

    companion object {
        fun ofThisApp(): DevicePasskeys? = IosPasskeys().takeIf { NSBundle.mainBundle.objectForInfoDictionaryKey("NadiPasskeyDomain") != null }
    }
}

private class PasskeySheet(private val done: (Nadi2Result<JsonObject?>) -> Unit) :
    NSObject(), ASAuthorizationControllerDelegateProtocol, ASAuthorizationControllerPresentationContextProvidingProtocol {
    override fun presentationAnchorForAuthorizationController(controller: ASAuthorizationController): ASPresentationAnchor = frontWindow()

    override fun authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization: ASAuthorization) {
        val answer = when (val credential = didCompleteWithAuthorization.credential) {
            is ASAuthorizationPlatformPublicKeyCredentialRegistration ->
                credential.rawAttestationObject?.let { createdPasskey(credential.credentialID.copied(), credential.rawClientDataJSON.copied(), it.copied()) }
            is ASAuthorizationPlatformPublicKeyCredentialAssertion ->
                signedPasskey(credential.credentialID.copied(), credential.rawClientDataJSON.copied(), credential.rawAuthenticatorData.copied(), credential.signature.copied(), credential.userID.copied())
            else -> null
        }
        done(if (answer == null) Nadi2Result.Failure(Nadi2Error.Unexpected("No passkey came back")) else Nadi2Result.Success(answer))
    }

    override fun authorizationController(controller: ASAuthorizationController, didCompleteWithError: NSError) =
        done(if (didCompleteWithError.code == ASAuthorizationErrorCanceled) Nadi2Result.Success(null) else Nadi2Result.Failure(Nadi2Error.Unexpected(didCompleteWithError.localizedDescription)))
}

private fun ByteArray.data(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

private fun NSData?.copied(): ByteArray {
    val length = this?.length?.toInt() ?: 0
    if (this == null || length == 0) return ByteArray(0)
    return ByteArray(length).also { copy -> copy.usePinned { memcpy(it.addressOf(0), bytes, this.length) } }
}
