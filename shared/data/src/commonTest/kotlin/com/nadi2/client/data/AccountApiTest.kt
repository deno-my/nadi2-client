package com.nadi2.client.data

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.EmailLinkAnswer
import com.nadi2.client.data.auth.HttpAccountApi
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.auth.SignInOptions
import com.nadi2.client.data.auth.SignInProblem
import com.nadi2.client.data.auth.SignInStep
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SocialProvider
import com.nadi2.client.data.auth.signInProblem
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

class AccountApiTest {
    private val config = Nadi2Config("https://example.test")
    private val sent = mutableListOf<Pair<String, String>>()

    /** Answers by path: a status and a body. Any other path is not found. */
    private fun TestScope.engine(vararg answers: Pair<String, Pair<Int, String>>) = MockEngine.create {
        dispatcher = StandardTestDispatcher(testScheduler)
        addHandler { request ->
            val path = request.url.encodedPath
            sent += path to ((request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString() ?: "")
            val (status, body) = answers.toMap()[path] ?: (404 to "")
            respond(body, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
        }
    }

    private suspend fun TestScope.manager(vararg answers: Pair<String, Pair<Int, String>>, store: InMemorySecureStore = InMemorySecureStore()) =
        SessionManager(SessionTokenStore(store), { null }, config, engine(*answers)).also { it.restore() }

    private val token = """{"token":"app-token","expiresAt":"2027-01-08T00:00:00.000Z"}"""

    @Test
    fun anEmailAndPasswordSignInWithAnAppToken() = runTest {
        val store = InMemorySecureStore()
        val manager = manager("/api/app/auth/sign-in/email" to (200 to token), store = store)
        assertEquals(Nadi2Result.Success(SignInStep.SIGNED_IN), manager.signIn(" aina@example.com ", "a password"))
        assertEquals(SessionState.SignedIn(config, "app-token"), manager.state.value)
        assertEquals("app-token", SessionTokenStore(store).token(config))
        assertEquals("""{"email":"aina@example.com","password":"a password"}""", sent.single().second)
    }

    @Test
    fun anAddressNotVerifiedYetIsAskedToCheckItsEmail() = runTest {
        val manager = manager("/api/app/auth/sign-in/email" to (403 to """{"code":"EMAIL_NOT_VERIFIED","status":403,"message":"Email not verified"}"""))
        assertEquals(Nadi2Result.Success(SignInStep.VERIFY_EMAIL), manager.signIn("aina@example.com", "a password"))
        assertIs<SessionState.SignedOut>(manager.state.value)
    }

    @Test
    fun signingUpSignsInOrAsksToVerify() = runTest {
        val open = manager("/api/app/auth/sign-up/email" to (200 to token))
        assertEquals(Nadi2Result.Success(SignInStep.SIGNED_IN), open.signUp(" Aina ", "aina@example.com", "a password"))
        assertEquals("""{"name":"Aina","email":"aina@example.com","password":"a password"}""", sent.single().second)
        val strict = manager("/api/app/auth/sign-up/email" to (200 to """{"verificationRequired":true}"""))
        assertEquals(Nadi2Result.Success(SignInStep.VERIFY_EMAIL), strict.signUp("Aina", "aina@example.com", "a password"))
    }

    @Test
    fun appleAndGoogleSignInWithWhatTheyGave() = runTest {
        val manager = manager("/api/app/auth/sign-in/apple" to (200 to token), "/api/app/auth/sign-in/google" to (200 to token))
        manager.signInWith(SocialCredential.Apple("id-token", "nonce", "Aina Rahman"))
        assertEquals("/api/app/auth/sign-in/apple" to """{"identityToken":"id-token","nonce":"nonce","name":"Aina Rahman"}""", sent.last())
        manager.signOut()
        assertEquals(Nadi2Result.Success(SignInStep.SIGNED_IN), manager.signInWith(SocialCredential.Google("code", "verifier", "scheme:/oauth", "client")))
        assertEquals("/api/app/auth/sign-in/google" to """{"code":"code","codeVerifier":"verifier","redirectUri":"scheme:/oauth","clientId":"client"}""", sent.last())
    }

    @Test
    fun credentialsStayOutOfToString() {
        val shown = listOf(SocialCredential.Apple("secret-a", "n", null), SocialCredential.Google("secret-b", "secret-c", "r", "c")).joinToString()
        assertFalse("secret" in shown, shown)
    }

    @Test
    fun theServerSaysWhichWaysInItHas() = runTest {
        val api = HttpAccountApi(config, engine("/api/app/auth/options" to (200 to """{"password":true,"signUp":false,"passwordReset":true,"resetUrl":"https://example.test/reset","apple":true,"googleClientId":"g-1"}""")))
        assertEquals(
            SignInOptions(password = true, signUp = false, passwordReset = true, resetUrl = "https://example.test/reset", providers = setOf(SocialProvider.APPLE, SocialProvider.GOOGLE), googleClientId = "g-1"),
            api.options().getOrNull(),
        )
    }

    @Test
    fun anOlderServerIsReadFromItsCapabilities() = runTest {
        val api = HttpAccountApi(
            config,
            engine("/api/auth/capabilities" to (200 to """{"passwordAuth":true,"passwordReset":true,"resetUrl":"https://example.test/reset","providers":[{"id":"google","name":"Google"},{"id":"oidc","name":"Work"}]}""")),
        )
        assertEquals(
            SignInOptions(password = true, signUp = true, passwordReset = true, resetUrl = "https://example.test/reset", providers = setOf(SocialProvider.GOOGLE), googleClientId = null),
            api.options().getOrNull(),
        )
    }

    @Test
    fun aServerWithReferralCodesSaysHowLongOneCanBeAdded() = runTest {
        val said = """{"passwordAuth":true,"providers":[],"referralCode":{"windowDays":30}}"""
        assertEquals(30, HttpAccountApi(config, engine("/api/auth/capabilities" to (200 to said))).options().getOrNull()?.referralCodeDays)
        // One whose options leave it out is asked beside them.
        val both = HttpAccountApi(config, engine("/api/app/auth/options" to (200 to """{"password":true,"signUp":true}"""), "/api/auth/capabilities" to (200 to said)))
        assertNull(both.options().getOrNull()?.referralCodeDays)
        assertEquals(30, both.referralCodeDays())
        assertNull(HttpAccountApi(config, engine("/api/auth/capabilities" to (200 to """{"passwordAuth":true,"providers":[]}"""))).referralCodeDays())
        assertNull(HttpAccountApi(config, engine()).referralCodeDays())
    }

    @Test
    fun aResetLinkAndAVerificationLinkAreAskedForByEmail() = runTest {
        val manager = manager("/api/auth/request-password-reset" to (200 to """{"status":true}"""), "/api/auth/send-verification-email" to (200 to """{"status":true}"""))
        assertEquals(Nadi2Result.Success(Unit), manager.requestPasswordReset("aina@example.com", "https://example.test/reset"))
        assertEquals("""{"email":"aina@example.com","redirectTo":"https://example.test/reset"}""", sent.last().second)
        assertEquals(Nadi2Result.Success(Unit), manager.resendVerification("aina@example.com"))
        assertEquals("/api/auth/send-verification-email" to """{"email":"aina@example.com"}""", sent.last())
    }

    @Test
    fun aRefusalIsNamedByWhatThePersonCanDo() {
        assertEquals(SignInProblem.WRONG_PASSWORD, signInProblem(Nadi2Error.Unauthorized("Invalid email or password")))
        assertEquals(SignInProblem.EMAIL_TAKEN, signInProblem(Nadi2Error.Http(422, "x", "USER_ALREADY_EXISTS_USE_ANOTHER_EMAIL")))
        assertEquals(SignInProblem.CLOSED, signInProblem(Nadi2Error.Http(403, "x", "REGISTRATION_CLOSED")))
        assertEquals(SignInProblem.NOT_ALLOWED, signInProblem(Nadi2Error.Http(403, "x", "EMAIL_NOT_ALLOWED")))
        assertEquals(SignInProblem.NOT_READY, signInProblem(Nadi2Error.Http(404, "Not Found")))
        assertNull(signInProblem(Nadi2Error.Network("x")))
    }

    @Test
    fun anEmailedLinkIsAnsweredAndSignsNobodyIn() = runTest {
        val good = manager("/api/auth/verify-email" to (200 to """{"status":true,"user":null}"""))
        assertEquals(Nadi2Result.Success(EmailLinkAnswer.VERIFIED), good.openEmailLink("a.b c"))
        assertIs<SessionState.SignedOut>(good.state.value)
        for (code in listOf("TOKEN_EXPIRED", "INVALID_TOKEN", "USER_NOT_FOUND")) {
            assertEquals(Nadi2Result.Success(EmailLinkAnswer.REFUSED), manager("/api/auth/verify-email" to (401 to """{"code":"$code","message":"no"}""")).openEmailLink("t"), code)
        }
        val confirm = manager("/api/auth/verify-email" to (403 to """{"code":"VERIFICATION_CONFIRMATION_REQUIRED","message":"Open this link in a browser"}"""))
        assertEquals(Nadi2Result.Success(EmailLinkAnswer.BROWSER), confirm.openEmailLink("t"))
        assertEquals(Nadi2Result.Success(EmailLinkAnswer.REFUSED), manager("/api/auth/verify-email" to (400 to """{"code":"INVALID_TOKEN","message":"no"}""")).openEmailLink("t"))
        assertIs<Nadi2Result.Failure>(manager("/api/auth/verify-email" to (500 to "")).openEmailLink("t"), "a fault of the server says nothing about the link")
    }
}

class GoogleSignInTest {
    @Test
    fun googlesPageReturnsACodeForTheServer() = runTest {
        var opened: io.ktor.http.Url? = null
        val answer = com.nadi2.client.data.auth.googleCredential("id-1") { page ->
            val redirect = "http://127.0.0.1:4000/callback"
            opened = io.ktor.http.Url(page(redirect))
            com.nadi2.client.data.auth.BrowserCallback(redirect, "$redirect?code=c&state=${opened!!.parameters["state"]}")
        }
        val credential = assertIs<SocialCredential.Google>(answer.getOrNull())
        assertEquals(listOf("c", "http://127.0.0.1:4000/callback", "id-1"), listOf(credential.code, credential.redirectUri, credential.clientId))
        assertEquals("id-1", opened!!.parameters["client_id"])
        assertEquals("S256", opened!!.parameters["code_challenge_method"])
    }

    @Test
    fun cancellingIsNotAnErrorAndNoClientIdIsNotReady() = runTest {
        assertEquals(Nadi2Result.Success(null), com.nadi2.client.data.auth.googleCredential("id-1") { null })
        val refused = assertIs<Nadi2Result.Failure>(com.nadi2.client.data.auth.googleCredential(null) { null })
        assertEquals(SignInProblem.NOT_READY, signInProblem(refused.error))
    }

    @Test
    fun anIphoneReturnsToTheClientIdTurnedRound() =
        assertEquals("com.googleusercontent.apps.12-ab:/oauth2redirect", com.nadi2.client.data.auth.googleIosRedirect("12-ab.apps.googleusercontent.com"))
}
