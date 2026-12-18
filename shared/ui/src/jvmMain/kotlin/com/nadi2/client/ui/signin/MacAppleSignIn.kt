package com.nadi2.client.ui.signin

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.Pkce
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.pages.MacWebView
import com.sun.jna.Callback
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import kotlinx.coroutines.CompletableDeferred

/**
 * Apple's own sign-in sheet on a Mac (`ASAuthorizationController`), called through the Objective-C
 * runtime with JNA. It works only in an app signed with Apple's sign-in entitlement and its
 * provisioning profile; in any other build Apple answers with an error, which is what this returns.
 */
internal object MacAppleSignIn {
    val available: Boolean by lazy {
        System.getProperty("os.name").orEmpty().startsWith("Mac") && runCatching { framework; cls("ASAuthorizationAppleIDProvider") != null }.getOrDefault(false)
    }

    private val o: MacWebView.WebObjC by lazy { Native.load("objc", MacWebView.WebObjC::class.java) }
    private val framework: NativeLibrary by lazy { NativeLibrary.getInstance("AuthenticationServices") }

    /** The sign-in under way. The delegate, which is one object for all of them, answers it. */
    @Volatile
    private var waiting: Request? = null

    private class Request(val nonce: String, val answer: CompletableDeferred<Nadi2Result<SocialCredential?>>)

    suspend fun credential(): Nadi2Result<SocialCredential?> {
        val pkce = Pkce.create()
        val request = Request(pkce.verifier, CompletableDeferred())
        waiting = request
        val queued = MacSharePicker.runOnMain {
            runCatching { ask(pkce.challenge) }.onFailure { request.answer.complete(failure(it.message)) }
        }
        if (!queued) return failure("No main thread")
        return try {
            request.answer.await()
        } finally {
            if (waiting === request) waiting = null
        }
    }

    private fun ask(challenge: String) {
        val provider = send(send(cls("ASAuthorizationAppleIDProvider"), "alloc"), "init")
        val request = send(provider, "createRequest") ?: error("No request")
        val scopes = send(cls("NSMutableArray"), "array")
        for (scope in listOf("ASAuthorizationScopeFullName", "ASAuthorizationScopeEmail")) send(scopes, "addObject:", framework.getGlobalVariableAddress(scope).getPointer(0))
        send(request, "setRequestedScopes:", scopes)
        send(request, "setNonce:", nsString(challenge))
        val requests = send(cls("NSArray"), "arrayWithObject:", request)
        // Never let go of: the sheet may still call back after it has answered, and a person signs in seldom.
        val controller = send(send(cls("ASAuthorizationController"), "alloc"), "initWithAuthorizationRequests:", requests)
        send(controller, "setDelegate:", delegate)
        send(controller, "setPresentationContextProvider:", delegate)
        send(controller, "performRequests")
    }

    private fun failure(message: String?) = Nadi2Result.Failure(Nadi2Error.Unexpected(message.orEmpty()))

    private val completed = object : Answered {
        override fun invoke(self: Pointer?, selector: Pointer?, controller: Pointer?, value: Pointer?) {
            val request = waiting ?: return
            request.answer.complete(
                runCatching {
                    val credential = send(value, "credential")
                    val data = send(credential, "identityToken") ?: error("Apple sent no identity token")
                    val token = text(send(send(cls("NSString"), "alloc"), "initWithData:encoding:", data, Pointer(UTF8))) ?: error("Apple sent no identity token")
                    // Apple gives the name once, the first time the person signs in.
                    val person = send(credential, "fullName")
                    val name = listOf("givenName", "familyName").mapNotNull { text(send(person, it)) }.joinToString(" ").takeIf { it.isNotBlank() }
                    Nadi2Result.Success(SocialCredential.Apple(token, request.nonce, name))
                }.getOrElse { failure(it.message) },
            )
        }
    }

    private val failed = object : Answered {
        override fun invoke(self: Pointer?, selector: Pointer?, controller: Pointer?, value: Pointer?) {
            val code = Pointer.nativeValue(send(value, "code"))
            waiting?.answer?.complete(if (code == CANCELLED) Nadi2Result.Success(null) else failure(text(send(value, "localizedDescription"))))
        }
    }

    private val anchor = object : Anchor {
        override fun invoke(self: Pointer?, selector: Pointer?, controller: Pointer?): Pointer? = MacWebView.window()
    }

    private val delegate: Pointer? by lazy {
        val type = o.objc_allocateClassPair(cls("NSObject"), "NadiAppleSignIn", 0) ?: return@lazy null
        o.class_addMethod(type, sel("authorizationController:didCompleteWithAuthorization:"), completed, "v@:@@")
        o.class_addMethod(type, sel("authorizationController:didCompleteWithError:"), failed, "v@:@@")
        o.class_addMethod(type, sel("presentationAnchorForAuthorizationController:"), anchor, "@@:@")
        o.objc_registerClassPair(type)
        send(send(type, "alloc"), "init")
    }

    private interface Answered : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, controller: Pointer?, value: Pointer?)
    }

    private interface Anchor : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, controller: Pointer?): Pointer?
    }

    /** `ASAuthorizationErrorCanceled`. */
    private const val CANCELLED = 1001L

    /** `NSUTF8StringEncoding`. */
    private const val UTF8 = 4L

    private fun sel(name: String): Pointer = o.sel_registerName(name)

    private fun cls(name: String): Pointer? = o.objc_getClass(name)

    private fun send(receiver: Pointer?, selector: String): Pointer? = o.objc_msgSend(receiver, sel(selector))

    private fun send(receiver: Pointer?, selector: String, argument: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), argument)

    private fun send(receiver: Pointer?, selector: String, a: Pointer?, b: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), a, b)

    private fun text(string: Pointer?): String? = string?.let { send(it, "UTF8String") }?.getString(0, "UTF-8")

    private fun nsString(value: String): Pointer? {
        val utf8 = value.encodeToByteArray()
        val chars = Memory(utf8.size + 1L).apply {
            write(0, utf8, 0, utf8.size)
            setByte(utf8.size.toLong(), 0)
        }
        return send(cls("NSString"), "stringWithUTF8String:", chars)
    }
}
