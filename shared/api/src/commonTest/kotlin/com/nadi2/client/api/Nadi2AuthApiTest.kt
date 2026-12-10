package com.nadi2.client.api

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.Pkce
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Nadi2AuthApiTest {
    private val config = Nadi2Config("https://example.test")
    private val pkce = Pkce("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk", "st-1")
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun HttpRequestData.bodyText() = (body as OutgoingContent.ByteArrayContent).bytes().decodeToString()

    @Test
    fun authorizeUrlCarriesTheChallengeReturnLinkAndState() {
        val url = Url(Nadi2AuthApi(config).authorizeUrl(pkce, Nadi2AuthApi.APP_REDIRECT_URI))
        assertEquals("https://example.test/api/app/auth/authorize", "${url.protocol.name}://${url.host}${url.encodedPath}")
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", url.parameters["code_challenge"])
        assertEquals("S256", url.parameters["code_challenge_method"])
        assertEquals("nadi2app://auth/callback", url.parameters["redirect_uri"])
        assertEquals("st-1", url.parameters["state"])
        // The verifier never leaves the app before the exchange.
        assertTrue(pkce.verifier !in url.toString())
    }

    @Test
    fun loopbackReturnLinkIsTheServersAllowedForm() {
        assertEquals("http://127.0.0.1:53682/callback", Nadi2AuthApi.loopbackRedirectUri(53682))
        assertFailsWith<IllegalArgumentException> { Nadi2AuthApi.loopbackRedirectUri(0) }
    }

    @Test
    fun readsTheCodeFromTheReturnLink() {
        val result = Nadi2AuthApi.codeFromCallback("nadi2app://auth/callback?code=abc&state=st-1", Nadi2AuthApi.APP_REDIRECT_URI, "st-1")
        assertEquals("abc", assertIs<Nadi2Result.Success<String>>(result).value)
        val loopback = Nadi2AuthApi.codeFromCallback("http://127.0.0.1:4000/callback?state=st-1&code=x%2By", "http://127.0.0.1:4000/callback", "st-1")
        assertEquals("x+y", assertIs<Nadi2Result.Success<String>>(loopback).value)
    }

    @Test
    fun refusesAnotherAttemptsStateOrAddress() {
        assertIs<Nadi2Result.Failure>(Nadi2AuthApi.codeFromCallback("nadi2app://auth/callback?code=abc&state=other", Nadi2AuthApi.APP_REDIRECT_URI, "st-1"))
        assertIs<Nadi2Result.Failure>(Nadi2AuthApi.codeFromCallback("nadi2app://auth/callback?code=abc", Nadi2AuthApi.APP_REDIRECT_URI, "st-1"))
        assertIs<Nadi2Result.Failure>(Nadi2AuthApi.codeFromCallback("nadi2app://auth/other?code=abc&state=st-1", Nadi2AuthApi.APP_REDIRECT_URI, "st-1"))
        assertIs<Nadi2Result.Failure>(Nadi2AuthApi.codeFromCallback("nadi2://sign-in?code=abc&state=st-1", Nadi2AuthApi.APP_REDIRECT_URI, "st-1"))
    }

    @Test
    fun cancelledSignInSaysSo() {
        val result = Nadi2AuthApi.codeFromCallback("nadi2app://auth/callback?error=access_denied&state=st-1", Nadi2AuthApi.APP_REDIRECT_URI, "st-1")
        val error = assertIs<Nadi2Result.Failure>(result).error
        assertEquals("Sign-in was cancelled.", error.message)
        assertIs<Nadi2Error.Unexpected>(error, "not shown as an ended session")
    }

    @Test
    fun exchangesTheCodeWithTheVerifier() = runTest {
        var request: HttpRequestData? = null
        val engine = MockEngine { r ->
            request = r
            respond("""{"token":"n2app_secret","tokenType":"Bearer","expiresAt":"2027-01-08T00:00:00.000Z"}""", HttpStatusCode.OK, json)
        }
        val result = Nadi2AuthApi(config, engine, "desktop-native/20261210120000").exchange("abc", pkce, "http://127.0.0.1:4000/callback")

        val token = assertIs<Nadi2Result.Success<AppToken>>(result).value
        assertEquals("n2app_secret", token.token)
        assertTrue("n2app_secret" !in token.toString())
        val sent = request!!
        assertEquals("https://example.test/api/app/auth/token", sent.url.toString())
        assertEquals("desktop-native/20261210120000", sent.headers["x-nadi2-client-build"])
        assertNull(sent.headers[HttpHeaders.Authorization])
        assertEquals(
            """{"code":"abc","codeVerifier":"${pkce.verifier}","redirectUri":"http://127.0.0.1:4000/callback"}""",
            sent.bodyText(),
        )
    }

    @Test
    fun aSpentCodeAsksToStartAgain() = runTest {
        val engine = MockEngine {
            respond("""{"code":"INVALID_SIGN_IN_CODE","status":400,"message":"bad code"}""", HttpStatusCode.BadRequest, json)
        }
        val result = Nadi2AuthApi(config, engine).exchange("abc", pkce, Nadi2AuthApi.APP_REDIRECT_URI)
        assertEquals("That sign-in has expired. Try again.", assertIs<Nadi2Result.Failure>(result).error.message)
    }

    @Test
    fun signOutSendsTheTokenToTheServer() = runTest {
        var request: HttpRequestData? = null
        val engine = MockEngine { r ->
            request = r
            respond("""{"ok":true}""", HttpStatusCode.OK, json)
        }
        val result = Nadi2AuthApi(config, engine).signOut("n2app_secret")
        assertIs<Nadi2Result.Success<Unit>>(result)
        assertEquals("https://example.test/api/app/auth/sign-out", request!!.url.toString())
        assertEquals("POST", request!!.method.value)
        assertEquals("Bearer n2app_secret", request!!.headers[HttpHeaders.Authorization])
    }

    @Test
    fun aRevokedTokenIsUnauthorized() = runTest {
        val engine = MockEngine {
            respond("""{"code":"UNAUTHORIZED","status":401,"message":"Sign in again."}""", HttpStatusCode.Unauthorized, json)
        }
        val result = Nadi2AuthApi(config, engine).session("n2app_old")
        assertIs<Nadi2Error.Unauthorized>(assertIs<Nadi2Result.Failure>(result).error)
    }
}
