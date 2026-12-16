package com.nadi2.client.data

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.AccountProblem
import com.nadi2.client.data.auth.AppApiAccountSettings
import com.nadi2.client.data.auth.DeletionProof
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SubscriptionStore
import com.nadi2.client.data.auth.accountProblem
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
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AccountSettingsApiTest {
    private val config = Nadi2Config("https://example.test")
    private val sent = mutableListOf<String>()

    private suspend fun TestScope.session(vararg answers: Pair<String, Pair<Int, String>>): SessionManager {
        val tokens = SessionTokenStore(InMemorySecureStore())
        tokens.saveToken(config, "old-token")
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                val path = request.url.encodedPath.removePrefix("/api/app")
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                sent += "${request.headers[HttpHeaders.Authorization]} ${request.method.value} $path $body".trim()
                val (status, answer) = answers.toMap()[path] ?: (404 to "")
                respond(answer, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        return SessionManager(tokens, { null }, config, engine).also { it.restore() }
    }

    @Test
    fun readsHowTheAccountSignsInAndItsPasskeys() = runTest {
        val api = AppApiAccountSettings(
            session(
                "/account/security" to (200 to """{"hasPassword":true,"passwordChangeEnabled":true,"linkedProviderIds":["credential","google"],"emailDeletion":false,"passkeys":true}"""),
                "/account/passkeys" to (200 to """[{"id":"k1","name":null,"createdAt":"2026-11-03T01:02:03.000Z"}]"""),
                "/billing/store-subscription" to (200 to """{"store":"app_store"}"""),
            ).appTransport(),
        )
        assertTrue(api.security().getOrNull()!!.googleLinked)
        assertEquals("2026-11-03T01:02:03Z", api.passkeys().getOrNull()!!.single().createdAt.toString())
        assertEquals(SubscriptionStore.APP_STORE, api.storeSubscription().getOrNull())
    }

    @Test
    fun aNewPasswordsTokenIsKeptAndSentFromThenOn() = runTest {
        val session = session("/account/password" to (200 to """{"token":"new-token","expiresAt":"2027-01-01T00:00:00.000Z"}"""), "/account/name" to (200 to """{"ok":true}"""))
        val api = AppApiAccountSettings(session.appTransport())
        session.onPasswordChanged(api.changePassword("old", "new password").getOrNull()!!)
        assertTrue(assertIs<SessionState.SignedIn>(session.state.value).passwordChanged)
        // A late refusal of the old token does not sign out the new one.
        session.onSessionRefused("old-token")
        api.rename("Aina")
        assertEquals(
            listOf(
                """Bearer old-token POST /account/password {"currentPassword":"old","newPassword":"new password"}""",
                """Bearer new-token POST /account/name {"name":"Aina"}""",
            ),
            sent,
        )
    }

    @Test
    fun sendsTheProofOfADeletionAndWhatGoogleGave() = runTest {
        val ok = 200 to """{"ok":true}"""
        val api = AppApiAccountSettings(session("/account/delete" to ok, "/account/google" to ok, "/account/passkeys/k1/remove" to ok).appTransport())
        api.delete(DeletionProof.Password("secret"))
        api.delete(DeletionProof.Code("123456"))
        api.linkGoogle(SocialCredential.Google("c", "v", "r", "i"))
        api.removePasskey("k1")
        assertEquals(
            listOf(
                """/account/delete {"password":"secret"}""", """/account/delete {"code":"123456"}""",
                """/account/google {"code":"c","codeVerifier":"v","redirectUri":"r","clientId":"i"}""", "/account/passkeys/k1/remove {}",
            ),
            sent.map { it.substringAfter("POST ") },
        )
    }

    @Test
    fun knowsWhyAChangeWasRefused() = runTest {
        val api = AppApiAccountSettings(session("/account/delete" to (400 to """{"code":"INVALID_PASSWORD","status":400,"message":"Invalid password"}""")).appTransport())
        val refused = assertIs<Nadi2Result.Failure>(api.delete(DeletionProof.Password("wrong"))).error
        assertEquals(AccountProblem.WRONG_PASSWORD, accountProblem(refused))
        assertEquals(AccountProblem.GOOGLE_EMAIL, accountProblem(Nadi2Error.Http(422, "", "email_does_not_match")))
        assertEquals(null, accountProblem(Nadi2Error.Network("offline")))
    }
}
