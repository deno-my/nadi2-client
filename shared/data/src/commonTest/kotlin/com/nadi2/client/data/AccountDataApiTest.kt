package com.nadi2.client.data

import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.AppApiAccountData
import com.nadi2.client.data.auth.BrowserCallback
import com.nadi2.client.data.auth.IdentityProof
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.auth.asksWhoIsThere
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AccountDataApiTest {
    private val sent = mutableListOf<String>()
    private var back: (String) -> String? = { null }
    private val answers = mutableMapOf<String, Pair<Int, String>>()

    private suspend fun session(): SessionManager {
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore()).also { it.saveToken(config, "mine") }
        val engine = MockEngine { request ->
            val path = request.url.encodedPath.removePrefix("/api/app")
            val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString() ?: "${request.body.contentType}"
            sent += "$path $body"
            val (status, answer) = answers[path] ?: (200 to """{"ok":true}""")
            respond(answer, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
        }
        return SessionManager(tokens, { url -> back(url("nadi2app://auth/callback"))?.let { BrowserCallback("nadi2app://auth/callback", it) } }, config, engine).also { it.restore() }
    }

    @Test
    fun keysAndDataSayWhenTheServerAsksWhoIsThere() = runTest {
        val api = AppApiAccountData(session().appTransport())
        answers["/api-keys"] = 403 to """{"code":"IDENTITY_CONFIRMATION_REQUIRED","status":403,"message":"Confirm"}"""
        assertEquals(true, assertIs<Nadi2Result.Failure>(api.createKey("Home")).error.asksWhoIsThere)
        answers["/account/export"] = 200 to """{"token":"a+b/c="}"""
        assertEquals("https://example.test/api/account/export?token=a%2Bb%2Fc%3D", api.exportUrl().getOrNull())
        api.import(BytesUploadBody(byteArrayOf(1)))
        assertEquals("/account/import application/zip", sent.last())
    }

    @Test
    fun signingInAgainInTheBrowserProvesWhoIsThere() = runTest {
        val session = session()
        assertNull(assertIs<Nadi2Result.Success<*>>(session.signInAgain()).value)
        var asked = ""
        back = {
            asked = it
            "nadi2app://auth/callback?code=c1&state=${Url(it).parameters["state"]}"
        }
        val proof = assertNotNull(session.signInAgain().getOrNull())
        assertEquals("1", Url(asked).parameters["confirm"])
        AppApiAccountData(session.appTransport()).confirm(IdentityProof.Browser(proof))
        assertEquals("""/account/confirm/sso {"code":"c1","codeVerifier":"${proof.codeVerifier}","redirectUri":"nadi2app://auth/callback"}""", sent.last())
        back = { "nadi2app://auth/callback?error=access_denied" }
        assertNull(assertIs<Nadi2Result.Success<*>>(session.signInAgain()).value)
        back = { "nadi2app://auth/callback?code=c1&state=another" }
        assertIs<Nadi2Result.Failure>(session.signInAgain())
    }

    @Test
    fun verifyingTheAddressToRedeemTakesTheNewSignIn() = runTest {
        val session = session()
        answers["/auth/sign-in/code"] = 400 to """{"code":"INVALID_OTP","status":400,"message":"Invalid OTP"}"""
        assertIs<Nadi2Result.Failure>(session.verifyToRedeem("aina@example.com", "000000", "WELCOME"))
        assertEquals("mine", assertIs<SessionState.SignedIn>(session.state.value).token)
        answers["/auth/sign-in/code"] = 200 to """{"token":"new","expiresAt":"2036-01-01T00:00:00Z"}"""
        assertIs<Nadi2Result.Success<Unit>>(session.verifyToRedeem("aina@example.com", "123456", "WELCOME"))
        val now = assertIs<SessionState.SignedIn>(session.state.value)
        assertEquals("new" to "WELCOME", now.token to now.redeeming)
    }
}
