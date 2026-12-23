package com.nadi2.client.ui.signin

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.DevicePasskeys
import com.nadi2.client.data.auth.PasskeyCreation
import com.nadi2.client.data.auth.PasskeyRequest
import com.nadi2.client.data.auth.createdPasskey
import com.nadi2.client.data.auth.signedPasskey
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.pages.MacWebView
import com.sun.jna.Callback
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonObject

/**
 * The passkey sheet of a Mac, called through the Objective-C runtime with JNA as [MacAppleSignIn]
 * is. Only an app signed for the server's domain may use its passkeys, so [ofThisApp] is null in
 * any other build.
 */
internal class MacPasskeys private constructor(private val domains: Set<String>) : DevicePasskeys {
    override suspend fun create(options: PasskeyCreation) = ask(options.domain) { provider ->
        send(provider, "createCredentialRegistrationRequestWithChallenge:name:userID:", data(options.challenge), string(options.userName), data(options.userId))
    }

    override suspend fun sign(options: PasskeyRequest) = ask(options.domain) { provider -> send(provider, "createCredentialAssertionRequestWithChallenge:", data(options.challenge)) }

    private suspend fun ask(domain: String, request: (provider: Pointer?) -> Pointer?): Nadi2Result<JsonObject?> {
        if (domain !in domains) return failure("This app is not signed for $domain")
        val answer = CompletableDeferred<Nadi2Result<JsonObject?>>()
        waiting = answer
        val queued = MacSharePicker.runOnMain {
            runCatching {
                val provider = send(send(cls("ASAuthorizationPlatformPublicKeyCredentialProvider"), "alloc"), "initWithRelyingPartyIdentifier:", string(domain))
                val requests = send(cls("NSArray"), "arrayWithObject:", request(provider) ?: error("No request"))
                // Never let go of: the sheet may still call back after it has answered, and a person signs in seldom.
                val controller = send(send(cls("ASAuthorizationController"), "alloc"), "initWithAuthorizationRequests:", requests)
                send(controller, "setDelegate:", delegate)
                send(controller, "setPresentationContextProvider:", delegate)
                send(controller, "performRequests")
            }.onFailure { answer.complete(failure(it.message)) }
        }
        if (!queued) return failure("No main thread")
        return try {
            answer.await()
        } finally {
            if (waiting === answer) waiting = null
        }
    }

    internal companion object {
        /** The domains whose passkeys this app may use, from the entitlements it was signed with. */
        fun ofThisApp(): DevicePasskeys? = signedDomains().takeIf { it.isNotEmpty() }?.let(::MacPasskeys)

        private val o: MacWebView.WebObjC by lazy { Native.load("objc", MacWebView.WebObjC::class.java) }

        /** The sheet under way. The delegate, which is one object for all of them, answers it. */
        @Volatile
        private var waiting: CompletableDeferred<Nadi2Result<JsonObject?>>? = null

        private fun signedDomains(): Set<String> {
            if (!System.getProperty("os.name").orEmpty().startsWith("Mac")) return emptySet()
            return runCatching {
                val security = NativeLibrary.getInstance("Security")
                NativeLibrary.getInstance("AuthenticationServices")
                val task = security.getFunction("SecTaskCreateFromSelf").invokePointer(arrayOf<Any?>(null)) ?: return emptySet()
                val list = security.getFunction("SecTaskCopyValueForEntitlement").invokePointer(arrayOf(task, string("com.apple.developer.associated-domains"), null)) ?: return emptySet()
                val joined = text(send(list, "componentsJoinedByString:", string("\n"))).orEmpty()
                passkeyDomains(joined.lines())
            }.getOrDefault(emptySet())
        }

        /** `webcredentials:nadi.bot?mode=developer` names `nadi.bot`. */
        internal fun passkeyDomains(entitlement: List<String>): Set<String> =
            entitlement.filter { it.startsWith("webcredentials:") }.mapTo(mutableSetOf()) { it.removePrefix("webcredentials:").substringBefore('?').lowercase() }

        private val completed = object : Answered {
            override fun invoke(self: Pointer?, selector: Pointer?, controller: Pointer?, value: Pointer?) {
                val answer = waiting ?: return
                answer.complete(
                    runCatching {
                        val credential = send(value, "credential") ?: error("No passkey came back")
                        val id = bytes(send(credential, "credentialID"))
                        val client = bytes(send(credential, "rawClientDataJSON"))
                        val made = Pointer.nativeValue(send(credential, "isKindOfClass:", cls("ASAuthorizationPlatformPublicKeyCredentialRegistration"))) and 0xff != 0L
                        Nadi2Result.Success(
                            if (made) createdPasskey(id, client, bytes(send(credential, "rawAttestationObject")))
                            else signedPasskey(id, client, bytes(send(credential, "rawAuthenticatorData")), bytes(send(credential, "signature")), bytes(send(credential, "userID"))),
                        )
                    }.getOrElse { failure(it.message) },
                )
            }
        }

        private val failed = object : Answered {
            override fun invoke(self: Pointer?, selector: Pointer?, controller: Pointer?, value: Pointer?) {
                val cancelled = Pointer.nativeValue(send(value, "code")) == CANCELLED
                waiting?.complete(if (cancelled) Nadi2Result.Success(null) else failure(text(send(value, "localizedDescription"))))
            }
        }

        private val anchor = object : Anchor {
            override fun invoke(self: Pointer?, selector: Pointer?, controller: Pointer?): Pointer? = MacWebView.window()
        }

        private val delegate: Pointer? by lazy {
            val type = o.objc_allocateClassPair(cls("NSObject"), "NadiPasskeys", 0) ?: return@lazy null
            o.class_addMethod(type, sel("authorizationController:didCompleteWithAuthorization:"), completed, "v@:@@")
            o.class_addMethod(type, sel("authorizationController:didCompleteWithError:"), failed, "v@:@@")
            o.class_addMethod(type, sel("presentationAnchorForAuthorizationController:"), anchor, "@@:@")
            o.objc_registerClassPair(type)
            send(send(type, "alloc"), "init")
        }

        /** `ASAuthorizationErrorCanceled`. */
        private const val CANCELLED = 1001L

        private fun failure(message: String?) = Nadi2Result.Failure(Nadi2Error.Unexpected(message.orEmpty()))

        private fun sel(name: String): Pointer = o.sel_registerName(name)

        private fun cls(name: String): Pointer? = o.objc_getClass(name)

        private fun send(receiver: Pointer?, selector: String): Pointer? = o.objc_msgSend(receiver, sel(selector))

        private fun send(receiver: Pointer?, selector: String, argument: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), argument)

        private fun send(receiver: Pointer?, selector: String, a: Pointer?, b: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), a, b)

        private fun send(receiver: Pointer?, selector: String, a: Pointer?, b: Pointer?, c: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), a, b, c)

        private fun text(string: Pointer?): String? = string?.let { send(it, "UTF8String") }?.getString(0, "UTF-8")

        private fun string(value: String): Pointer? = send(cls("NSString"), "stringWithUTF8String:", memory(value.encodeToByteArray() + 0))

        private fun data(value: ByteArray): Pointer? = send(cls("NSData"), "dataWithBytes:length:", memory(value), Pointer(value.size.toLong()))

        private fun memory(value: ByteArray) = Memory(maxOf(1, value.size).toLong()).apply { write(0, value, 0, value.size) }

        private fun bytes(data: Pointer?): ByteArray {
            val length = Pointer.nativeValue(send(data, "length")).toInt()
            return if (length == 0) ByteArray(0) else send(data, "bytes")?.getByteArray(0, length) ?: ByteArray(0)
        }
    }

    private interface Answered : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, controller: Pointer?, value: Pointer?)
    }

    private interface Anchor : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, controller: Pointer?): Pointer?
    }
}
