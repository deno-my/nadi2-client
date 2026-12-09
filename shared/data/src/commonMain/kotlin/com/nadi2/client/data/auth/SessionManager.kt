package com.nadi2.client.data.auth

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.AuthCapabilities
import com.nadi2.client.api.Nadi2AuthApi
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/** Whether someone is signed in, and to which server. */
sealed interface SessionState {
    data object Loading : SessionState

    data class SignedOut(val config: Nadi2Config) : SessionState

    /** The token is kept out of [toString] so it never lands in a log. */
    class SignedIn(val config: Nadi2Config, val token: String) : SessionState {
        override fun toString(): String = "SignedIn(server=${config.baseUrl})"
        override fun equals(other: Any?): Boolean = other is SignedIn && other.config == config && other.token == token
        override fun hashCode(): Int = config.hashCode() * 31 + token.hashCode()
    }
}

/**
 * Signs the person in and out, and keeps the session token in [tokens].
 *
 * @param engine Pass a MockEngine in tests. Defaults to the platform engine.
 */
class SessionManager(
    private val tokens: SessionTokenStore,
    private val browser: BrowserAuthLauncher,
    private val defaultConfig: Nadi2Config = Nadi2Config(),
    private val engine: HttpClientEngine? = null,
) {
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Loading)

    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    /** The server in use, signed in or not. */
    val config: Nadi2Config
        get() = when (val s = state.value) {
            is SessionState.SignedIn -> s.config
            is SessionState.SignedOut -> s.config
            SessionState.Loading -> defaultConfig
        }

    /** Reads the stored server and token. Call once at start-up. */
    suspend fun restore() {
        val config = try {
            tokens.lastServer()?.let { runCatching { Nadi2Config.fromUserInput(it) }.getOrNull() } ?: defaultConfig
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            defaultConfig
        }
        val token = try {
            tokens.token(config)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        mutableState.value = if (token != null) SessionState.SignedIn(config, token) else SessionState.SignedOut(config)
    }

    /** Points the app at another server. Only while signed out. */
    suspend fun setServer(input: String): Nadi2Result<Nadi2Config> {
        if (state.value is SessionState.SignedIn) {
            return Nadi2Result.Failure(Nadi2Error.Unexpected("Sign out before you change the server."))
        }
        val config = try {
            Nadi2Config.fromUserInput(input)
        } catch (e: IllegalArgumentException) {
            return Nadi2Result.Failure(Nadi2Error.Unexpected("Enter an https:// address, or http:// for a server on this computer."))
        }
        guard { tokens.saveLastServer(config) }
        val token = guard { tokens.token(config) }
        mutableState.value = if (token != null) SessionState.SignedIn(config, token) else SessionState.SignedOut(config)
        return Nadi2Result.Success(config)
    }

    /** The sign-in options the current server offers. */
    suspend fun signInOptions(): Nadi2Result<AuthCapabilities> = withAuth { it.capabilities() }

    /**
     * Signs in through the system browser with [providerId], one of
     * [AuthCapabilities.browserProviders]. Returns a failure when sign-in was cancelled or refused.
     */
    suspend fun signInWithBrowser(providerId: String): Nadi2Result<Unit> {
        val start = withAuth { it.startBrowserSignIn(providerId) }
        val url = when (start) {
            is Nadi2Result.Failure -> return start
            is Nadi2Result.Success -> start.value
        }
        val callback = browser.authenticate(url, Nadi2AuthApi.CALLBACK_SCHEME)
            ?: return Nadi2Result.Failure(Nadi2Error.Unexpected("Sign-in was cancelled."))
        return when (val token = Nadi2AuthApi.tokenFromCallback(callback)) {
            is Nadi2Result.Failure -> token
            is Nadi2Result.Success -> completeSignIn(token.value)
        }
    }

    /** Emails a sign-in code to [email]. */
    suspend fun sendSignInCode(email: String): Nadi2Result<Unit> = withAuth { it.sendSignInCode(email) }

    /** Signs in with the code from the email. */
    suspend fun signInWithCode(email: String, code: String): Nadi2Result<Unit> =
        when (val token = withAuth { it.signInWithCode(email, code) }) {
            is Nadi2Result.Failure -> token
            is Nadi2Result.Success -> completeSignIn(token.value)
        }

    /**
     * Ends the session on the server when it answers within a few seconds, then forgets the token
     * on this device whatever the answer, so signing out always works offline.
     */
    suspend fun signOut() {
        val signedIn = state.value as? SessionState.SignedIn ?: return
        withTimeoutOrNull(SIGN_OUT_TIMEOUT_MILLIS) { withAuth(signedIn.config) { it.signOut(signedIn.token) } }
        forget(signedIn.config)
    }

    /**
     * Forgets the session after the server refused it (401), without calling the server. Only
     * when [token] is still the current one, so a refusal of an old request cannot sign out a
     * newer session.
     */
    suspend fun onSessionRefused(token: String) {
        val signedIn = state.value as? SessionState.SignedIn ?: return
        if (signedIn.token == token) forget(signedIn.config)
    }

    /** A client for the App API on the current server, sending the current token. */
    fun appApi(spaceId: () -> String? = { null }): Nadi2AppApi {
        val config = config
        return Nadi2AppApi(
            AppApiTransport(
                config = config,
                token = { (state.value as? SessionState.SignedIn)?.takeIf { it.config == config }?.token },
                spaceId = spaceId,
                engine = engine,
            ),
        )
    }

    private suspend fun completeSignIn(token: String): Nadi2Result<Unit> {
        val config = config
        val saved = try {
            tokens.saveToken(config, token)
            tokens.saveLastServer(config)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        if (!saved) {
            // A session nobody can find again should not stay open on the server.
            withTimeoutOrNull(SIGN_OUT_TIMEOUT_MILLIS) { withAuth(config) { it.signOut(token) } }
            return Nadi2Result.Failure(Nadi2Error.Unexpected("Could not save your sign-in on this device. Try again."))
        }
        mutableState.value = SessionState.SignedIn(config, token)
        return Nadi2Result.Success(Unit)
    }

    private suspend fun forget(config: Nadi2Config) {
        guard { tokens.clearToken(config) }
        mutableState.value = SessionState.SignedOut(config)
    }

    private suspend fun <T> withAuth(config: Nadi2Config = this.config, block: suspend (Nadi2AuthApi) -> T): T {
        val auth = Nadi2AuthApi(config, engine)
        return try {
            block(auth)
        } finally {
            auth.close()
        }
    }

    private suspend fun <T> guard(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val SIGN_OUT_TIMEOUT_MILLIS = 5_000L
    }
}
