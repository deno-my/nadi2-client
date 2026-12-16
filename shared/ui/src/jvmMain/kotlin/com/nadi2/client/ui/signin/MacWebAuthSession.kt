package com.nadi2.client.ui.signin

import com.nadi2.client.data.apps.BrowserUnavailable
import com.nadi2.client.data.auth.BrowserAuthLauncher
import com.nadi2.client.data.auth.BrowserCallback
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.pages.MacWebView
import com.sun.jna.Callback
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import kotlinx.coroutines.CompletableDeferred

/** The Mac's sign-in window for pages that return to [redirectUri]; null on other systems. */
fun macWebAuthSession(redirectUri: String): BrowserAuthLauncher? = if (MacWebAuthSession.available) MacWebAuthSession(redirectUri) else null

/**
 * Sign-in pages on a Mac with `ASWebAuthenticationSession`, the system's sign-in window, called
 * through the Objective-C runtime with JNA. The system hands the return link straight back and
 * closes the window, so the app registers no URL scheme. The app comes to the front again after.
 */
internal class MacWebAuthSession(private val redirectUri: String) : BrowserAuthLauncher {
    override suspend fun authenticate(authorizeUrl: (redirectUri: String) -> String): BrowserCallback? {
        val answer = CompletableDeferred<String?>()
        val page = authorizeUrl(redirectUri)
        // Main thread only.
        var session: Pointer? = null
        val queued = MacSharePicker.runOnMain {
            runCatching { session = open(page, answer) }.onFailure { answer.completeExceptionally(BrowserUnavailable(it.message.orEmpty())) }
        }
        if (!queued) throw BrowserUnavailable("No main thread")
        try {
            return answer.await()?.let { BrowserCallback(redirectUri, it) }
        } finally {
            MacSharePicker.runOnMain {
                session?.let {
                    // Closes the window when the chat was left before it answered; nothing otherwise.
                    send(it, "cancel")
                    send(it, "release")
                }
                comeToFront()
            }
        }
    }

    private fun open(page: String, answer: CompletableDeferred<String?>): Pointer {
        MacWebView.window() ?: error("No window")
        val url = send(cls("NSURL"), "URLWithString:", nsString(page)) ?: error("Not an address")
        val handler = MacWebView.AnswerBlock { link, problem ->
            when {
                link != null -> answer.complete(text(send(link, "absoluteString")))
                problem == null || Pointer.nativeValue(send(problem, "code")) == CANCELLED -> answer.complete(null)
                else -> answer.completeExceptionally(BrowserUnavailable(text(send(problem, "localizedDescription")).orEmpty()))
            }
        }
        val session = o.objc_msgSend(
            send(cls("ASWebAuthenticationSession"), "alloc"), sel("initWithURL:callbackURLScheme:completionHandler:"),
            url, nsString(redirectUri.substringBefore(':')), handler.pointer,
        ) ?: error("No session")
        send(session, "setPresentationContextProvider:", anchorProvider)
        if (Pointer.nativeValue(send(session, "start")) and 0xff == 0L) {
            send(session, "release")
            error("The sign-in window did not open")
        }
        return session
    }

    private fun comeToFront() {
        o.objc_msgSend(send(cls("NSApplication"), "sharedApplication"), sel("activateIgnoringOtherApps:"), 1)
        MacWebView.window()?.let { send(it, "makeKeyAndOrderFront:", null) }
    }

    private interface Anchor : Callback {
        fun invoke(self: Pointer?, selector: Pointer?, session: Pointer?): Pointer?
    }

    companion object {
        val available: Boolean by lazy {
            System.getProperty("os.name").orEmpty().startsWith("Mac") &&
                runCatching { NativeLibrary.getInstance("AuthenticationServices"); cls("ASWebAuthenticationSession") != null }.getOrDefault(false)
        }

        /** `ASWebAuthenticationSessionErrorCodeCanceledLogin`. */
        private const val CANCELLED = 1L

        private val o: MacWebView.WebObjC by lazy { Native.load("objc", MacWebView.WebObjC::class.java) }

        private val anchor = object : Anchor {
            override fun invoke(self: Pointer?, selector: Pointer?, session: Pointer?): Pointer? = MacWebView.window()
        }

        /** Says which window the sign-in belongs to: an object of a class made here, one for every session. */
        private val anchorProvider: Pointer? by lazy {
            val type = o.objc_allocateClassPair(cls("NSObject"), "NadiWebSignInAnchor", 0) ?: return@lazy null
            o.class_addMethod(type, sel("presentationAnchorForWebAuthenticationSession:"), anchor, "@@:@")
            o.objc_registerClassPair(type)
            send(send(type, "alloc"), "init")
        }

        private fun sel(name: String): Pointer = o.sel_registerName(name)

        private fun cls(name: String): Pointer? = o.objc_getClass(name)

        private fun send(receiver: Pointer?, selector: String): Pointer? = o.objc_msgSend(receiver, sel(selector))

        private fun send(receiver: Pointer?, selector: String, argument: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), argument)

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
}
