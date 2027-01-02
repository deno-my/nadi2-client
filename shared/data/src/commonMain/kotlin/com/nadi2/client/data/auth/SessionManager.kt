package com.nadi2.client.data.auth

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2AuthApi
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.core.Pkce
import io.ktor.client.engine.HttpClientEngine
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/** Whether someone is signed in, and to which server. */
sealed interface SessionState {
    data object Loading : SessionState

    /** @param refused The server ended the session by itself, as after a new password on another device: the person did not sign out. */
    data class SignedOut(val config: Nadi2Config, val refused: Boolean = false) : SessionState

    /** The token is kept out of [toString] so it never lands in a log. */
    class SignedIn(
        val config: Nadi2Config,
        val token: String,
        /** The token took the place of another one, as a new password ends every sign-in before it. */
        val passwordChanged: Boolean = false,
        /** The credit code to go on with, now that the account's address is verified. */
        val redeeming: String? = null,
        /** The token of the same account that this one took the place of, without anyone signing in again. */
        val replaces: String? = null,
    ) : SessionState {
        override fun toString(): String = "SignedIn(server=${config.baseUrl})"
        override fun equals(other: Any?): Boolean = other is SignedIn && other.config == config && other.token == token
        override fun hashCode(): Int = config.hashCode() * 31 + token.hashCode()
    }
}

/**
 * Signs the person in and out, and keeps the app token in [tokens].
 *
 * @param engine Pass a MockEngine in tests. Defaults to the platform engine.
 */
class SessionManager(
    private val tokens: SessionTokenStore,
    private val browser: BrowserAuthLauncher,
    private val defaultConfig: Nadi2Config = Nadi2Config(),
    private val engine: HttpClientEngine? = null,
    /** Signing in and up inside the app. Tests and demos may pass a fake. */
    private val accounts: (Nadi2Config) -> AccountApi = { HttpAccountApi(it, engine) },
) {
    private val mutableState = MutableStateFlow<SessionState>(SessionState.Loading)

    /** The token the person is signing out of. The server may refuse it before that is done, which is still their own sign-out. */
    @Volatile
    private var signingOut: String? = null

    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    /** Runs first of all when the person signs out, before the server is asked, for what must not go on meanwhile. */
    var onSigningOut: () -> Unit = {}

    /** Deletes what the device keeps of the account that is signed out, however that came about, before its token goes. */
    var onForgetting: suspend () -> Unit = {}

    /** Asks before what the person writes or says goes to an outside service. */
    val consent: AiConsent = AiConsent()

    private val mutableVoiceChanges = MutableStateFlow(0)

    /** Goes up each time the person changed what speaks. What was asked of the voice before has to be asked again. */
    val voiceChanges: StateFlow<Int> = mutableVoiceChanges.asStateFlow()

    /** Another service may get what is said and read aloud from now on. */
    fun voiceChanged() {
        consent.forget()
        mutableVoiceChanges.update { it + 1 }
    }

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
        mutableState.value = if (token != null) SessionState.SignedIn(config, token) else signedOut(config)
    }

    /** Points the app at another server. Only while signed out. */
    suspend fun setServer(input: String): Nadi2Result<Nadi2Config> {
        if (state.value is SessionState.SignedIn) {
            return Nadi2Result.Failure(Nadi2Error.Unexpected(AppMessages.SIGN_OUT_FIRST))
        }
        val config = try {
            Nadi2Config.fromUserInput(input)
        } catch (e: IllegalArgumentException) {
            return Nadi2Result.Failure(Nadi2Error.Unexpected(AppMessages.SERVER_ADDRESS))
        }
        guard { tokens.saveLastServer(config) }
        val token = guard { tokens.token(config) }
        mutableState.value = if (token != null) SessionState.SignedIn(config, token) else SessionState.SignedOut(config, refused = (state.value as? SessionState.SignedOut)?.let { it.refused && it.config == config } == true)
        return Nadi2Result.Success(config)
    }

    /**
     * Signs in through the system browser: opens the Nadi2 sign-in page with a fresh PKCE
     * challenge, reads the one-time code from the return link, and trades it for an app token,
     * which is kept in the secure store. Returns a failure when sign-in was cancelled or refused.
     */
    suspend fun signInWithBrowser(): Nadi2Result<Unit> {
        val config = config
        val pkce = Pkce.create()
        return withAuth(config) { auth ->
            val callback = browser.authenticate { redirectUri -> auth.authorizeUrl(pkce, redirectUri) }
                ?: return@withAuth Nadi2Result.Failure(Nadi2Error.Unexpected("Sign-in was cancelled."))
            val code = when (val read = Nadi2AuthApi.codeFromCallback(callback.url, callback.redirectUri, pkce.state)) {
                is Nadi2Result.Failure -> return@withAuth read
                is Nadi2Result.Success -> read.value
            }
            when (val token = auth.exchange(code, pkce, callback.redirectUri)) {
                is Nadi2Result.Failure -> token
                is Nadi2Result.Success -> completeSignIn(config, token.value.token)
            }
        }
    }

    /**
     * Has the person sign in again in the browser, for what asks who is there; null when they changed
     * their mind. It signs this app in to nothing: the server only takes it as a proof for this session.
     */
    suspend fun signInAgain(): Nadi2Result<SignedInAgain?> {
        val pkce = Pkce.create()
        return withAuth { auth ->
            val callback = browser.authenticate { redirectUri -> auth.authorizeUrl(pkce, redirectUri, confirm = true) } ?: return@withAuth Nadi2Result.Success(null)
            if ("error=access_denied" in callback.url) return@withAuth Nadi2Result.Success(null)
            Nadi2AuthApi.codeFromCallback(callback.url, callback.redirectUri, pkce.state).map { SignedInAgain(it, pkce.verifier, callback.redirectUri) }
        }
    }

    /** The ways in that the server has. */
    suspend fun signInOptions(): Nadi2Result<SignInOptions> = withAccounts { it.options() }

    suspend fun referralCodeDays(): Int? = withAccounts { it.referralCodeDays() }

    suspend fun signIn(email: String, password: String): Nadi2Result<SignInStep> = enter { it.signIn(email.trim(), password) }

    suspend fun signUp(name: String, email: String, password: String): Nadi2Result<SignInStep> = enter { it.signUp(name.trim(), email.trim(), password) }

    /** Signs in, or up the first time, with what Apple or Google gave. */
    suspend fun signInWith(credential: SocialCredential): Nadi2Result<SignInStep> = enter { it.signInWith(credential) }

    suspend fun sendSignInCode(email: String): Nadi2Result<Unit> = withAccounts { it.sendCode(email.trim()) }

    suspend fun signInWithCode(email: String, code: String): Nadi2Result<SignInStep> = enter { it.signInWithCode(email.trim(), code) }

    /** Signs in with a passkey the person chooses in [passkeys]; null when they changed their mind. */
    suspend fun signInWithPasskey(passkeys: DevicePasskeys): Nadi2Result<SignInStep>? {
        val challenge = when (val asked = withAccounts { it.passkeyChallenge() }) {
            is Nadi2Result.Failure -> return asked
            is Nadi2Result.Success -> asked.value
        }
        return when (val signed = passkeys.sign(challenge.options)) {
            is Nadi2Result.Failure -> signed
            is Nadi2Result.Success -> signed.value?.let { answer -> enter { it.signInWithPasskey(challenge.ceremony, answer) } }
        }
    }

    suspend fun requestPasswordReset(email: String, redirectTo: String?): Nadi2Result<Unit> = withAccounts { it.requestPasswordReset(email.trim(), redirectTo) }

    suspend fun resendVerification(email: String): Nadi2Result<Unit> = withAccounts { it.resendVerification(email) }

    /** Opens the link emailed to verify an address. Changes nothing of who is signed in. */
    suspend fun openEmailLink(token: String): Nadi2Result<EmailLinkAnswer> = withAccounts { it.openEmailLink(token) }

    private suspend fun enter(ask: suspend (AccountApi) -> Nadi2Result<SignInAnswer>): Nadi2Result<SignInStep> {
        val config = config
        return when (val answer = withAccounts(ask)) {
            is Nadi2Result.Failure -> answer
            is Nadi2Result.Success -> when (val step = answer.value) {
                SignInAnswer.VerifyEmail -> Nadi2Result.Success(SignInStep.VERIFY_EMAIL)
                is SignInAnswer.Token -> completeSignIn(config, step.token).map { SignInStep.SIGNED_IN }
            }
        }
    }

    private suspend fun <T> withAccounts(ask: suspend (AccountApi) -> T): T {
        val api = accounts(config)
        return try {
            ask(api)
        } finally {
            api.close()
        }
    }

    /**
     * Ends the app token on the server when it answers within a few seconds, then forgets the
     * token on this device whatever the answer, so signing out always works offline.
     */
    suspend fun signOut() {
        val signedIn = state.value as? SessionState.SignedIn ?: return
        signingOut = signedIn.token
        onSigningOut()
        withTimeoutOrNull(SIGN_OUT_TIMEOUT_MILLIS) { withAuth(signedIn.config) { it.signOut(signedIn.token) } }
        forget(signedIn.config)
    }

    /**
     * The server refused a request (401). That is also its answer for a space the person is no
     * longer in, so the session is forgotten only when the account itself is refused too, and only
     * when [token] is still the current one, so a refusal of an old request cannot sign out a
     * newer session.
     */
    suspend fun onSessionRefused(token: String) {
        val signedIn = state.value as? SessionState.SignedIn ?: return
        if (signedIn.token != token) return
        mutableHomeSpace.value = null
        val still = appApi().me()
        if ((still as? Nadi2Result.Failure)?.error !is Nadi2Error.Unauthorized) return
        // Someone may have signed in again meanwhile.
        if ((state.value as? SessionState.SignedIn)?.token == token) forget(signedIn.config, refused = signingOut != token)
    }

    /** The account is gone and [token] with it, so nothing is asked of the server. */
    suspend fun onAccountDeleted(token: String) {
        val signedIn = state.value as? SessionState.SignedIn ?: return
        if (signedIn.token == token) forget(signedIn.config)
    }

    private val mutableHomeSpace = MutableStateFlow<String?>(null)

    /** The space a request acts in when it names none; null leaves the choice to the server. */
    val homeSpace: StateFlow<String?> = mutableHomeSpace.asStateFlow()

    fun actIn(homeSpace: String?) {
        mutableHomeSpace.value = homeSpace
    }

    /**
     * Goes on with [token], which the server gave for the one it ended with the old password. When it
     * cannot be saved the person stays signed in until the app closes.
     */
    suspend fun onPasswordChanged(token: String) {
        val signedIn = state.value as? SessionState.SignedIn ?: return
        guard { tokens.saveToken(signedIn.config, token) }
        mutableState.value = SessionState.SignedIn(signedIn.config, token, passwordChanged = true, replaces = signedIn.token)
    }

    /**
     * Verifies the account's own [email] with the [code] sent to it, then goes on redeeming the credit
     * code [redeeming]. The server ends every sign-in from before that, this one too, and gives a new one.
     */
    suspend fun verifyToRedeem(email: String, code: String, redeeming: String): Nadi2Result<Unit> {
        val signedIn = state.value as? SessionState.SignedIn ?: return Nadi2Result.Failure(Nadi2Error.Unexpected(""))
        return when (val answer = withAccounts { it.signInWithCode(email.trim(), code) }) {
            is Nadi2Result.Failure -> answer
            is Nadi2Result.Success -> when (val step = answer.value) {
                SignInAnswer.VerifyEmail -> Nadi2Result.Failure(Nadi2Error.Unexpected(""))
                is SignInAnswer.Token -> {
                    guard { tokens.saveToken(signedIn.config, step.token) }
                    mutableState.value = SessionState.SignedIn(signedIn.config, step.token, redeeming = redeeming, replaces = signedIn.token)
                    Nadi2Result.Success(Unit)
                }
            }
        }
    }

    /** A client for the App API on the current server, sending the current token. */
    fun appApi(sideThreadId: String? = null, spaceId: () -> String? = { null }): Nadi2AppApi = Nadi2AppApi(appTransport(sideThreadId, spaceId))

    /**
     * Goes with every message, so that a bot can ask this device for its calendar or, on a Mac, for one of
     * its apps; null where the device or the server has none (see
     * [com.nadi2.client.data.phone.DeviceCalendar] and [com.nadi2.client.data.computer.ComputerApps]).
     */
    @Volatile
    var deviceKey: String? = null

    /**
     * The transport under [appApi], for the few calls the generated client does not have yet
     * (see [com.nadi2.client.data.bots.AppApiBotRepository]).
     *
     * With [sideThreadId] the chat routes read and write that side chat of the bot they name.
     */
    fun appTransport(sideThreadId: String? = null, spaceId: () -> String? = { null }): AppApiTransport {
        val config = config
        val actingIn = { spaceId() ?: homeSpace.value }
        return AppApiTransport(
            config = config,
            token = { (state.value as? SessionState.SignedIn)?.takeIf { it.config == config }?.token },
            spaceId = actingIn,
            engine = engine,
            always = listOfNotNull(sideThreadId?.let { "sideThreadId" to it }),
            alsoTo = { path -> listOfNotNull(deviceKey?.takeIf { path.startsWith("/thread/send") }?.let { "nativeCalendarDeviceKey" to it }) },
            before = { method, path, body -> consent.check(this, actingIn(), method, path, body) },
        )
    }

    private suspend fun completeSignIn(config: Nadi2Config, token: String): Nadi2Result<Unit> {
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
            // A token nobody can find again should not stay valid on the server.
            withTimeoutOrNull(SIGN_OUT_TIMEOUT_MILLIS) { withAuth(config) { it.signOut(token) } }
            return Nadi2Result.Failure(Nadi2Error.Unexpected(AppMessages.SIGN_IN_NOT_SAVED))
        }
        mutableState.value = SessionState.SignedIn(config, token)
        return Nadi2Result.Success(Unit)
    }

    private suspend fun forget(config: Nadi2Config, refused: Boolean = false) {
        guard { onForgetting() }
        guard { tokens.clearToken(config) }
        mutableState.value = signedOut(config).copy(refused = refused)
    }

    /** Signed out of [config]. The former address gives way to the new one here, where no session is lost by it. */
    private fun signedOut(config: Nadi2Config) =
        SessionState.SignedOut(if (config.baseUrl == Nadi2Config.FORMER_BASE_URL) defaultConfig else config)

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
