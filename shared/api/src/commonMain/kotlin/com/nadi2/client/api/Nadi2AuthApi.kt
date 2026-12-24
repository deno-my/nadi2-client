package com.nadi2.client.api

import com.nadi2.client.api.app.AuthSessionResponse
import com.nadi2.client.api.app.AuthTokenRequest
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.ClientBuild
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.Pkce
import io.ktor.client.engine.HttpClientEngine
import io.ktor.http.URLBuilder
import io.ktor.http.parseQueryString

/** An app token from the sign-in code exchange. The token is kept out of [toString]. */
class AppToken(val token: String, val expiresAt: String) {
    override fun toString(): String = "AppToken(expiresAt=$expiresAt)"
}

/**
 * Browser sign-in for the native apps (the App API's `/auth` routes), OAuth's authorization code
 * flow with PKCE:
 * 1. [authorizeUrl] is opened in the system browser. The person signs in on the Nadi2 website and
 *    confirms the app.
 * 2. The browser returns to the app's return link with a one-time `code`, which [codeFromCallback]
 *    reads after checking the link and the `state`.
 * 3. [exchange] trades the code and the verifier for an app token, which works only on the App API.
 *
 * [signOut] ends the token on the server; [session] says who it signs in as.
 */
class Nadi2AuthApi(
    val config: Nadi2Config,
    engine: HttpClientEngine? = null,
    clientBuild: String = ClientBuild.headerValue(),
) {
    private var token: String? = null
    private val transport = AppApiTransport(config, token = { token }, clientBuild = clientBuild, engine = engine)
    private val api = Nadi2AppApi(transport)

    /** The page to open in the browser for one sign-in attempt that returns to [redirectUri]. With [confirm] the person signs in again there, to prove who is there. */
    fun authorizeUrl(pkce: Pkce, redirectUri: String, confirm: Boolean = false): String =
        URLBuilder("${config.appApiUrl}/auth/authorize").apply {
            parameters.append("code_challenge", pkce.challenge)
            parameters.append("code_challenge_method", Pkce.METHOD)
            parameters.append("redirect_uri", redirectUri)
            parameters.append("state", pkce.state)
            if (confirm) parameters.append("confirm", "1")
        }.buildString()

    /** Trades a sign-in code for an app token. A code works once; a failed exchange spends it. */
    suspend fun exchange(code: String, pkce: Pkce, redirectUri: String): Nadi2Result<AppToken> =
        when (val result = api.authToken(AuthTokenRequest(code = code, codeVerifier = pkce.verifier, redirectUri = redirectUri))) {
            is Nadi2Result.Success -> Nadi2Result.Success(AppToken(result.value.token, result.value.expiresAt))
            is Nadi2Result.Failure -> {
                val error = result.error
                Nadi2Result.Failure(
                    if (error is Nadi2Error.Http && error.code == INVALID_CODE) {
                        Nadi2Error.Unexpected(AppMessages.SIGN_IN_EXPIRED)
                    } else {
                        error
                    },
                )
            }
        }

    /** Who [appToken] signs in as. */
    suspend fun session(appToken: String): Nadi2Result<AuthSessionResponse> = withToken(appToken) { api.authSession() }

    /** Ends [appToken] on the server. The caller forgets it whatever the answer. */
    suspend fun signOut(appToken: String): Nadi2Result<Unit> = when (val result = withToken(appToken) { api.authSignOut() }) {
        is Nadi2Result.Success -> Nadi2Result.Success(Unit)
        is Nadi2Result.Failure -> result
    }

    fun close() = transport.close()

    private suspend fun <T> withToken(appToken: String, block: suspend () -> T): T {
        token = appToken
        return try {
            block()
        } finally {
            token = null
        }
    }

    companion object {
        /** Where the phone apps' browser sign-in returns. A scheme of its own, apart from the older apps' `nadi2://`. */
        const val APP_REDIRECT_URI: String = "nadi2app://auth/callback"

        /** The URL scheme of [APP_REDIRECT_URI]. */
        const val APP_CALLBACK_SCHEME: String = "nadi2app"

        private const val INVALID_CODE = "INVALID_SIGN_IN_CODE"

        /** The desktop app's return link: a loopback port it listens on for one sign-in (RFC 8252). */
        fun loopbackRedirectUri(port: Int): String {
            require(port in 1..65535) { "Not a port: $port" }
            return "http://127.0.0.1:$port/callback"
        }

        /**
         * Reads the sign-in code from the link the browser returned to. It must be [redirectUri]
         * itself with a query, and carry [state]; a cancelled sign-in comes back with
         * `error=access_denied`.
         */
        fun codeFromCallback(url: String, redirectUri: String, state: String): Nadi2Result<String> {
            val base = url.substringBefore('#').substringBefore('?')
            if (!base.equals(redirectUri, ignoreCase = false)) {
                return Nadi2Result.Failure(Nadi2Error.Unexpected("Sign-in came back to an unexpected address."))
            }
            val query = parseQueryString(url.substringBefore('#').substringAfter('?', ""))
            if (query["state"] != state) {
                return Nadi2Result.Failure(Nadi2Error.Unexpected("Sign-in came back from a different attempt. Try again."))
            }
            query["error"]?.let { error ->
                // Not Unauthorized: that reads as "your sign-in has ended", which a refusal in the browser is not.
                val text = if (error == "access_denied") "Sign-in was cancelled." else "Sign-in did not finish ($error)."
                return Nadi2Result.Failure(Nadi2Error.Unexpected(text))
            }
            val code = query["code"]
            return if (code.isNullOrEmpty()) {
                Nadi2Result.Failure(Nadi2Error.Unexpected("Sign-in did not return a code."))
            } else {
                Nadi2Result.Success(code)
            }
        }
    }
}
