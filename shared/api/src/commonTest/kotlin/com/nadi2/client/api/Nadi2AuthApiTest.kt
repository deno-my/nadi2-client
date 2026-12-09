package com.nadi2.client.api

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.OutgoingContent
import io.ktor.http.encodeURLParameter
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class Nadi2AuthApiTest {
    private val config = Nadi2Config("https://example.test")

    private fun HttpRequestData.bodyText() = (body as OutgoingContent.ByteArrayContent).bytes().decodeToString()

    @Test
    fun startsBrowserSignInThroughTheServerProxy() = runTest {
        var request: HttpRequestData? = null
        val engine = MockEngine { r ->
            request = r
            respond(
                """{"url":"https://idp.example/authorize?client_id=c&state=abc","redirect":false}""",
                HttpStatusCode.OK,
                headersOf(
                    HttpHeaders.ContentType to listOf("application/json"),
                    HttpHeaders.SetCookie to listOf("__Secure-better-auth.oauth_state=s%3D1; Path=/; HttpOnly"),
                ),
            )
        }
        val result = Nadi2AuthApi(config, engine, "macos/0.1.0+20261209120000").startBrowserSignIn("google")

        val url = Url(assertIs<Nadi2Result.Success<String>>(result).value)
        assertEquals("https://example.test/api/auth/expo-authorization-proxy", "${url.protocol.name}://${url.host}${url.encodedPath}")
        assertEquals("https://idp.example/authorize?client_id=c&state=abc", url.parameters["authorizationURL"])
        assertEquals("s=1", url.parameters["oauthState"])

        val sent = request!!
        assertEquals("https://example.test/api/auth/sign-in/social", sent.url.toString())
        assertEquals("nadi2://", sent.headers[HttpHeaders.Origin])
        assertEquals("true", sent.headers["x-skip-oauth-proxy"])
        assertEquals("macos/0.1.0+20261209120000", sent.headers["x-nadi2-client-build"])
        assertEquals(
            """{"provider":"google","callbackURL":"nadi2://sign-in","errorCallbackURL":"nadi2://sign-in","disableRedirect":true}""",
            sent.bodyText(),
        )
    }

    @Test
    fun refusesAnInsecureProviderUrl() = runTest {
        val engine = MockEngine { respond("""{"url":"http://idp.example/authorize?state=abc"}""", HttpStatusCode.OK) }
        val result = Nadi2AuthApi(config, engine).startBrowserSignIn("oidc")
        assertIs<Nadi2Error.Unexpected>((result as Nadi2Result.Failure).error)
    }

    @Test
    fun readsTheTokenFromTheCallback() {
        // What the server's redirect looks like: the Set-Cookie value, query-encoded.
        val cookie = "__Secure-better-auth.session_token=tok.sig%2Bx%3D; Max-Age=604800; Path=/; HttpOnly; Secure"
        val url = "nadi2://sign-in?cookie=" + cookie.encodeURLParameter()
        assertEquals(Nadi2Result.Success("tok.sig+x="), Nadi2AuthApi.tokenFromCallback(url))
    }

    @Test
    fun rejectsOtherCallbacks() {
        assertIs<Nadi2Result.Failure>(Nadi2AuthApi.tokenFromCallback("nadi2://app/b1?cookie=x"))
        assertIs<Nadi2Result.Failure>(Nadi2AuthApi.tokenFromCallback("https://sign-in?cookie=better-auth.session_token=t"))
        assertIs<Nadi2Result.Failure>(Nadi2AuthApi.tokenFromCallback("nadi2://sign-in"))
        val refused = Nadi2AuthApi.tokenFromCallback("nadi2://sign-in?error=access_denied")
        assertIs<Nadi2Error.Unauthorized>((refused as Nadi2Result.Failure).error)
    }

    @Test
    fun signsInWithAnEmailCode() = runTest {
        val bodies = mutableListOf<String>()
        val engine = MockEngine { r ->
            bodies += r.bodyText()
            if (r.url.encodedPath.endsWith("send-verification-otp")) {
                respond("""{"success":true}""", HttpStatusCode.OK)
            } else {
                respond("""{"token":"t1"}""", HttpStatusCode.OK, headersOf("set-auth-token", "t1.sig"))
            }
        }
        val auth = Nadi2AuthApi(config, engine)
        assertEquals(Nadi2Result.Success(Unit), auth.sendSignInCode(" a@example.test "))
        assertEquals(Nadi2Result.Success("t1.sig"), auth.signInWithCode("a@example.test", " 123456 "))
        assertEquals("""{"email":"a@example.test","type":"sign-in"}""", bodies[0])
        assertEquals("""{"email":"a@example.test","otp":"123456"}""", bodies[1])
    }

    @Test
    fun signOutSendsTheToken() = runTest {
        var auth: String? = null
        val engine = MockEngine { r ->
            auth = r.headers[HttpHeaders.Authorization]
            respond("""{"success":true}""", HttpStatusCode.OK)
        }
        assertEquals(Nadi2Result.Success(Unit), Nadi2AuthApi(config, engine).signOut("t1"))
        assertEquals("Bearer t1", auth)
    }

    @Test
    fun readsCapabilitiesAndFallsBackToSso() = runTest {
        val engine = MockEngine {
            respond("""{"sso":{"name":"Company login","availability":"available"},"passwordAuth":true,"resetUrl":null}""", HttpStatusCode.OK)
        }
        val caps = (Nadi2AuthApi(config, engine).capabilities() as Nadi2Result.Success).value
        assertEquals(listOf(AuthCapabilities.Provider("oidc", "Company login")), caps.browserProviders)
        assertTrue(caps.passwordAuth)
    }
}
