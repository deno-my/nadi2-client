package com.nadi2.client.data.auth

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.client.engine.HttpClientEngine
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Another account to sign in with. */
enum class SocialProvider(val id: String) { APPLE("apple"), GOOGLE("google") }

/** What [SocialProvider] gave this app, for the server to check. Kept out of [toString], as it signs in. */
sealed interface SocialCredential {
    /** Apple's signed token. [name] comes only the first time someone uses this app. */
    class Apple(val identityToken: String, val nonce: String, val name: String?) : SocialCredential

    /** Google's one-time code. The server trades it with [codeVerifier], so no secret is in the app. */
    class Google(val code: String, val codeVerifier: String, val redirectUri: String, val clientId: String) : SocialCredential
}

/** The ways in that a server has. */
data class SignInOptions(
    val password: Boolean = true,
    val signUp: Boolean = true,
    val passwordReset: Boolean = true,
    /** The page that sets a new password, which the emailed link leads to. */
    val resetUrl: String? = null,
    val providers: Set<SocialProvider> = SocialProvider.entries.toSet(),
    /** This app's client id at Google, which Google's page needs; null while the server names none. */
    val googleClientId: String? = null,
)

enum class SignInStep {
    SIGNED_IN,

    /** The server emailed a link to verify the address, and signs in only after that. */
    VERIFY_EMAIL,
}

/** The server's answer to signing in or up: a token, or that the address must be verified first. */
sealed interface SignInAnswer {
    class Token(val token: String) : SignInAnswer
    data object VerifyEmail : SignInAnswer
}

/** Why the server refused to sign someone in or up, where the app has its own words for it. */
enum class SignInProblem { WRONG_PASSWORD, EMAIL_TAKEN, CLOSED, NOT_ALLOWED, NOT_READY }

fun signInProblem(error: Nadi2Error): SignInProblem? = when {
    error is Nadi2Error.Unauthorized -> SignInProblem.WRONG_PASSWORD
    error !is Nadi2Error.Http -> null
    error.code?.startsWith("USER_ALREADY_EXISTS") == true -> SignInProblem.EMAIL_TAKEN
    error.code == "REGISTRATION_CLOSED" -> SignInProblem.CLOSED
    error.code == "EMAIL_NOT_ALLOWED" -> SignInProblem.NOT_ALLOWED
    error.status == 404 -> SignInProblem.NOT_READY
    else -> null
}

/** Signing in and up inside the app, before there is a session. */
interface AccountApi {
    suspend fun options(): Nadi2Result<SignInOptions>
    suspend fun signIn(email: String, password: String): Nadi2Result<SignInAnswer>
    suspend fun signUp(name: String, email: String, password: String): Nadi2Result<SignInAnswer>
    suspend fun signInWith(credential: SocialCredential): Nadi2Result<SignInAnswer>

    /** Emails a link to set a new password at [redirectTo]. Says the same whether or not the account exists. */
    suspend fun requestPasswordReset(email: String, redirectTo: String?): Nadi2Result<Unit>

    /** Emails a new link that verifies [email]. */
    suspend fun resendVerification(email: String): Nadi2Result<Unit>
    fun close()
}

/**
 * [AccountApi] over HTTP. The two emails are routes every server has (`/api/auth`). Signing in for
 * an app token needs the App API's `/auth/options`, `/auth/sign-in/...` and `/auth/sign-up/email`;
 * a server without them answers 404 ([SignInProblem.NOT_READY]).
 */
class HttpAccountApi(config: Nadi2Config, engine: HttpClientEngine? = null) : AccountApi {
    private val app = AppApiTransport(config, token = { null }, engine = engine)
    private val site = AppApiTransport(config, token = { null }, engine = engine, baseUrl = config.authUrl)

    override suspend fun options(): Nadi2Result<SignInOptions> {
        val own = app.get("/auth/options", emptyList(), OptionsAnswer.serializer())
        if (own is Nadi2Result.Failure && (own.error as? Nadi2Error.Http)?.status == 404) {
            return site.get("/capabilities", emptyList(), CapabilitiesAnswer.serializer()).map { it.options() }
        }
        return own.map { it.options() }
    }

    override suspend fun signIn(email: String, password: String) = enter("/auth/sign-in/email", EmailSignIn(email, password), EmailSignIn.serializer())

    override suspend fun signUp(name: String, email: String, password: String) = enter("/auth/sign-up/email", EmailSignUp(name, email, password), EmailSignUp.serializer())

    override suspend fun signInWith(credential: SocialCredential) = when (credential) {
        is SocialCredential.Apple -> enter("/auth/sign-in/apple", AppleSignIn(credential.identityToken, credential.nonce, credential.name), AppleSignIn.serializer())
        is SocialCredential.Google -> enter(
            "/auth/sign-in/google",
            GoogleSignIn(credential.code, credential.codeVerifier, credential.redirectUri, credential.clientId),
            GoogleSignIn.serializer(),
        )
    }

    override suspend fun requestPasswordReset(email: String, redirectTo: String?) =
        site.send("POST", "/request-password-reset", emptyList(), ResetRequest(email, redirectTo), ResetRequest.serializer(), JsonObject.serializer()).map { }

    override suspend fun resendVerification(email: String) =
        site.send("POST", "/send-verification-email", emptyList(), EmailOnly(email), EmailOnly.serializer(), JsonObject.serializer()).map { }

    override fun close() {
        app.close()
        site.close()
    }

    private suspend fun <B> enter(path: String, body: B, serializer: KSerializer<B>): Nadi2Result<SignInAnswer> =
        when (val answer = app.send("POST", path, emptyList(), body, serializer, EnterAnswer.serializer())) {
            is Nadi2Result.Success -> when (val token = answer.value.token) {
                is String -> Nadi2Result.Success(SignInAnswer.Token(token))
                else -> if (answer.value.verificationRequired) Nadi2Result.Success(SignInAnswer.VerifyEmail) else Nadi2Result.Failure(Nadi2Error.Unexpected(""))
            }
            is Nadi2Result.Failure ->
                if ((answer.error as? Nadi2Error.Http)?.code == "EMAIL_NOT_VERIFIED") Nadi2Result.Success(SignInAnswer.VerifyEmail) else answer
        }

    @Serializable
    private class EmailSignIn(val email: String, val password: String)

    @Serializable
    private class EmailSignUp(val name: String, val email: String, val password: String)

    @Serializable
    private class AppleSignIn(val identityToken: String, val nonce: String, val name: String? = null)

    @Serializable
    private class GoogleSignIn(val code: String, val codeVerifier: String, val redirectUri: String, val clientId: String)

    @Serializable
    private class ResetRequest(val email: String, val redirectTo: String? = null)

    @Serializable
    private class EmailOnly(val email: String)

    @Serializable
    private class EnterAnswer(val token: String? = null, val verificationRequired: Boolean = false)

    @Serializable
    private class OptionsAnswer(
        val password: Boolean,
        val signUp: Boolean,
        val passwordReset: Boolean,
        val resetUrl: String? = null,
        val apple: Boolean = false,
        val googleClientId: String? = null,
    ) {
        fun options() = SignInOptions(
            password, signUp, passwordReset, resetUrl,
            providers = setOfNotNull(SocialProvider.APPLE.takeIf { apple }, SocialProvider.GOOGLE.takeIf { googleClientId != null }),
            googleClientId,
        )
    }

    /** What every server says about itself (`/api/auth/capabilities`). */
    @Serializable
    private class CapabilitiesAnswer(
        val passwordAuth: Boolean = true,
        val passwordReset: Boolean = true,
        val resetUrl: String? = null,
        val registrationOpen: Boolean = true,
        val providers: List<Provider> = emptyList(),
    ) {
        @Serializable
        class Provider(val id: String)

        fun options() = SignInOptions(passwordAuth, registrationOpen, passwordReset, resetUrl, SocialProvider.entries.filterTo(mutableSetOf()) { p -> providers.any { it.id == p.id } })
    }
}
