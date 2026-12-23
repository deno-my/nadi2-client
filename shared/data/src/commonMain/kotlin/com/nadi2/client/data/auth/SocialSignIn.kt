package com.nadi2.client.data.auth

import com.nadi2.client.api.Nadi2AuthApi
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.Pkce
import io.ktor.http.URLBuilder

/** The device's own ways to sign in: Apple's, Google's and its passkeys. */
interface SocialSignIn {
    /** What this device can do. */
    val providers: Set<SocialProvider>

    /** Null where this app cannot use the server's passkeys. */
    val passkeys: DevicePasskeys? get() = null

    /** Asks the person, and returns what the server needs to sign them in; null when they cancelled. */
    suspend fun credential(provider: SocialProvider, options: SignInOptions): Nadi2Result<SocialCredential?>

    object None : SocialSignIn {
        override val providers: Set<SocialProvider> = emptySet()
        override suspend fun credential(provider: SocialProvider, options: SignInOptions) = Nadi2Result.Success(null)
    }
}

/**
 * Signs in on Google's own page, which Google lets no app replace: the system's sign-in sheet on an
 * iPhone, the browser on a computer. [browser] shows it and returns to this app with a one-time code.
 */
suspend fun googleCredential(clientId: String?, browser: BrowserAuthLauncher): Nadi2Result<SocialCredential?> {
    // The server has not been set up for this app yet, which reads as a route it does not have.
    if (clientId == null) return Nadi2Result.Failure(Nadi2Error.Http(404, ""))
    val pkce = Pkce.create()
    val callback = browser.authenticate { redirectUri ->
        URLBuilder("https://accounts.google.com/o/oauth2/v2/auth").apply {
            parameters.append("client_id", clientId)
            parameters.append("redirect_uri", redirectUri)
            parameters.append("response_type", "code")
            parameters.append("scope", "openid email profile")
            parameters.append("code_challenge", pkce.challenge)
            parameters.append("code_challenge_method", Pkce.METHOD)
            parameters.append("state", pkce.state)
        }.buildString()
    } ?: return Nadi2Result.Success(null)
    if ("error=access_denied" in callback.url) return Nadi2Result.Success(null)
    return when (val code = Nadi2AuthApi.codeFromCallback(callback.url, callback.redirectUri, pkce.state)) {
        is Nadi2Result.Failure -> code
        is Nadi2Result.Success -> Nadi2Result.Success(SocialCredential.Google(code.value, pkce.verifier, callback.redirectUri, clientId))
    }
}

/** Where Google returns to an iPhone app: its client id with the parts turned round, as a URL scheme. */
fun googleIosRedirect(clientId: String): String = clientId.split('.').reversed().joinToString(".") + ":/oauth2redirect"
