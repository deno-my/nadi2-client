package com.nadi2.client.data.auth

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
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
    /** An emailed code signs in in place of the password. */
    val emailCode: Boolean = false,
    /** This kind of app can use a passkey on the server. */
    val passkeys: Boolean = false,
    /** For how many days a new account can add the code of who invited it; null where the server takes none. */
    val referralCodeDays: Int? = null,
)

/** What a server says of referral codes, where it takes them. */
@Serializable
internal class ReferralCodeAnswer(val windowDays: Int)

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
enum class SignInProblem { WRONG_PASSWORD, EMAIL_TAKEN, CLOSED, NOT_ALLOWED, NOT_READY, WRONG_CODE }

fun signInProblem(error: Nadi2Error): SignInProblem? = when {
    error is Nadi2Error.Unauthorized -> SignInProblem.WRONG_PASSWORD
    error !is Nadi2Error.Http -> null
    error.code?.startsWith("USER_ALREADY_EXISTS") == true -> SignInProblem.EMAIL_TAKEN
    error.code == "REGISTRATION_CLOSED" -> SignInProblem.CLOSED
    error.code == "EMAIL_NOT_ALLOWED" -> SignInProblem.NOT_ALLOWED
    error.code in setOf("INVALID_OTP", "OTP_EXPIRED", "TOO_MANY_ATTEMPTS") -> SignInProblem.WRONG_CODE
    error.status == 404 -> SignInProblem.NOT_READY
    else -> null
}

/** What the server says of a link that verifies an address. */
enum class EmailLinkAnswer {
    VERIFIED,

    /** Invalid, expired, or of an account that is gone. */
    REFUSED,

    /** The link alone does not verify: its page in the browser asks who the person is. */
    BROWSER,
}

/** Signing in and up inside the app, before there is a session. */
interface AccountApi {
    suspend fun options(): Nadi2Result<SignInOptions>

    /** [SignInOptions.referralCodeDays], for a server whose [options] do not say it. */
    suspend fun referralCodeDays(): Int? = null
    suspend fun signIn(email: String, password: String): Nadi2Result<SignInAnswer>
    suspend fun signUp(name: String, email: String, password: String): Nadi2Result<SignInAnswer>
    suspend fun signInWith(credential: SocialCredential): Nadi2Result<SignInAnswer>

    /** Emails a code to sign in with. Says the same whether or not the address may. */
    suspend fun sendCode(email: String): Nadi2Result<Unit>
    suspend fun signInWithCode(email: String, code: String): Nadi2Result<SignInAnswer>
    suspend fun passkeyChallenge(): Nadi2Result<PasskeyChallenge<PasskeyRequest>>
    suspend fun signInWithPasskey(ceremony: String, response: JsonObject): Nadi2Result<SignInAnswer>

    /** Emails a link to set a new password at [redirectTo]. Says the same whether or not the account exists. */
    suspend fun requestPasswordReset(email: String, redirectTo: String?): Nadi2Result<Unit>

    /** Emails a new link that verifies [email]. */
    suspend fun resendVerification(email: String): Nadi2Result<Unit>

    /**
     * Opens the link with [token] that was emailed to verify an address. Never signs anyone in. A
     * failure says nothing about the link, which may still work.
     */
    suspend fun openEmailLink(token: String): Nadi2Result<EmailLinkAnswer>
    fun close()
}

/** What the server says of a verification link that is invalid, expired or of a deleted account. */
private val LINK_REFUSED = setOf("TOKEN_EXPIRED", "INVALID_TOKEN", "USER_NOT_FOUND")

/** The server's WebAuthn options, with what names them when they are answered. */
@Serializable
internal class ChallengeAnswer(val ceremony: String, val options: JsonObject)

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
        if (own is Nadi2Result.Failure && (own.error as? Nadi2Error.Http)?.status == 404) return capabilities()
        return own.map { it.options() }
    }

    override suspend fun referralCodeDays(): Int? = capabilities().getOrNull()?.referralCodeDays

    private suspend fun capabilities() = site.get("/capabilities", emptyList(), CapabilitiesAnswer.serializer()).map { it.options() }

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

    override suspend fun sendCode(email: String) = app.send("POST", "/auth/code", emptyList(), EmailOnly(email), EmailOnly.serializer(), JsonObject.serializer()).map { }

    override suspend fun signInWithCode(email: String, code: String) = enter("/auth/sign-in/code", CodeSignIn(email, code), CodeSignIn.serializer())

    override suspend fun passkeyChallenge(): Nadi2Result<PasskeyChallenge<PasskeyRequest>> =
        when (val answer = app.send("POST", "/auth/passkey/options", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), ChallengeAnswer.serializer())) {
            is Nadi2Result.Failure -> answer
            is Nadi2Result.Success -> PasskeyRequest.of(answer.value.options)?.let { Nadi2Result.Success(PasskeyChallenge(answer.value.ceremony, it)) } ?: Nadi2Result.Failure(Nadi2Error.Unexpected(""))
        }

    override suspend fun signInWithPasskey(ceremony: String, response: JsonObject) = enter("/auth/sign-in/passkey", PasskeySignIn(ceremony, response), PasskeySignIn.serializer())

    override suspend fun requestPasswordReset(email: String, redirectTo: String?) =
        site.send("POST", "/request-password-reset", emptyList(), ResetRequest(email, redirectTo), ResetRequest.serializer(), JsonObject.serializer()).map { }

    override suspend fun resendVerification(email: String) =
        site.send("POST", "/send-verification-email", emptyList(), EmailOnly(email), EmailOnly.serializer(), JsonObject.serializer()).map { }

    override suspend fun openEmailLink(token: String): Nadi2Result<EmailLinkAnswer> {
        val answer = site.get("/verify-email", listOf("token" to token), JsonObject.serializer())
        if (answer !is Nadi2Result.Failure) return Nadi2Result.Success(EmailLinkAnswer.VERIFIED)
        val code = (answer.error as? Nadi2Error.Http)?.code
        return when {
            // Asked without a session, so a 401 is about the link too.
            answer.error is Nadi2Error.Unauthorized || code in LINK_REFUSED -> Nadi2Result.Success(EmailLinkAnswer.REFUSED)
            code == "VERIFICATION_CONFIRMATION_REQUIRED" -> Nadi2Result.Success(EmailLinkAnswer.BROWSER)
            else -> answer
        }
    }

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
    private class CodeSignIn(val email: String, val code: String)

    @Serializable
    private class PasskeySignIn(val ceremony: String, val response: JsonObject)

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
        val emailCode: Boolean = false,
        val passkeys: Boolean = false,
        val referralCode: ReferralCodeAnswer? = null,
    ) {
        fun options() = SignInOptions(
            password, signUp, passwordReset, resetUrl,
            providers = setOfNotNull(SocialProvider.APPLE.takeIf { apple }, SocialProvider.GOOGLE.takeIf { googleClientId != null }),
            googleClientId, emailCode, passkeys, referralCode?.windowDays,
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
        val referralCode: ReferralCodeAnswer? = null,
    ) {
        @Serializable
        class Provider(val id: String)

        fun options() = SignInOptions(passwordAuth, registrationOpen, passwordReset, resetUrl, SocialProvider.entries.filterTo(mutableSetOf()) { p -> providers.any { it.id == p.id } }, referralCodeDays = referralCode?.windowDays)
    }
}
