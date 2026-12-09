package com.nadi2.client.api

import com.nadi2.client.core.ClientBuild
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.decodeURLPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The sign-in options a server offers, from `GET /api/auth/capabilities`. Unknown fields are ignored. */
@Serializable
data class AuthCapabilities(
    val sso: Sso? = null,
    val providers: List<Provider>? = null,
    val passwordAuth: Boolean = false,
    val emailCode: Boolean? = null,
) {
    @Serializable
    data class Sso(val name: String, val availability: String? = null)

    @Serializable
    data class Provider(val id: String, val name: String)

    /**
     * The buttons to show for browser sign-in. Servers that predate `providers` list only `sso`,
     * which signs in through the `oidc` provider.
     */
    val browserProviders: List<Provider>
        get() = providers ?: listOfNotNull(sso?.let { Provider(id = "oidc", name = it.name) })
}

/**
 * The sign-in routes under `/api/auth`. They are not part of the App API description, so they are
 * written by hand and kept to what the apps need.
 *
 * Browser sign-in is the flow the Nadi2 mobile app uses to get a session token for a native client:
 * 1. [startBrowserSignIn] asks the server to start the provider's sign-in and returns a URL.
 * 2. The app opens that URL in the system browser (an auth session on iOS).
 * 3. After sign-in the server sends the browser to [CALLBACK_URL] with the session in a `cookie`
 *    parameter, which [tokenFromCallback] reads.
 *
 * Every request names the app as origin `nadi2://`, which the server trusts for these routes.
 */
class Nadi2AuthApi(
    val config: Nadi2Config,
    engine: HttpClientEngine? = null,
    private val clientBuild: String = ClientBuild.headerValue(),
) {
    private val client: HttpClient = HttpClient(engine ?: defaultHttpClientEngine()) {
        expectSuccess = false
    }

    suspend fun capabilities(): Nadi2Result<AuthCapabilities> = call(
        request = { client.get("${config.authUrl}/capabilities") { common() } },
        onSuccess = { Nadi2Json.decodeFromString(AuthCapabilities.serializer(), it.bodyAsText()) },
    )

    /** Starts browser sign-in with [provider] and returns the URL to open in the browser. */
    suspend fun startBrowserSignIn(provider: String): Nadi2Result<String> = call(
        request = {
            client.post("${config.authUrl}/sign-in/social") {
                common()
                // The server answers with the provider URL instead of redirecting.
                header("x-skip-oauth-proxy", "true")
                json(
                    buildJsonObject {
                        put("provider", provider)
                        put("callbackURL", CALLBACK_URL)
                        put("errorCallbackURL", CALLBACK_URL)
                        put("disableRedirect", true)
                    },
                )
            }
        },
        onSuccess = { response ->
            val body = Nadi2Json.parseToJsonElement(response.bodyAsText()).jsonObject
            val authorizationUrl = body["url"]?.jsonPrimitive?.content
                ?: throw AppApiException(Nadi2Error.Unexpected("The server did not start sign-in."))
            val parsed = Url(authorizationUrl)
            if (parsed.protocol.name != "https" || parsed.parameters["state"].isNullOrEmpty()) {
                throw AppApiException(Nadi2Error.Unexpected("The server sent a sign-in address this app does not trust."))
            }
            URLBuilder("${config.authUrl}/expo-authorization-proxy").apply {
                parameters.append("authorizationURL", authorizationUrl)
                oauthStateCookie(response)?.let { parameters.append("oauthState", it) }
            }.buildString()
        },
    )

    /** Emails a sign-in code to [email]. Succeeds whether or not the address has an account. */
    suspend fun sendSignInCode(email: String): Nadi2Result<Unit> = call(
        request = {
            client.post("${config.authUrl}/email-otp/send-verification-otp") {
                common()
                json(
                    buildJsonObject {
                        put("email", email.trim())
                        put("type", "sign-in")
                    },
                )
            }
        },
        onSuccess = { },
    )

    /** Signs in with the code from the email and returns the session token. */
    suspend fun signInWithCode(email: String, code: String): Nadi2Result<String> = call(
        request = {
            client.post("${config.authUrl}/sign-in/email-otp") {
                common()
                json(
                    buildJsonObject {
                        put("email", email.trim())
                        put("otp", code.trim())
                    },
                )
            }
        },
        onSuccess = { response ->
            tokenFromResponse(response) ?: throw AppApiException(Nadi2Error.Unexpected("Sign-in did not return a session."))
        },
    )

    /** Ends the session on the server. The caller forgets the token whatever the answer. */
    suspend fun signOut(token: String): Nadi2Result<Unit> = call(
        request = {
            client.post("${config.authUrl}/sign-out") {
                common()
                header(HttpHeaders.Authorization, "Bearer $token")
                json(JsonObject(emptyMap()))
            }
        },
        onSuccess = { },
    )

    fun close() = client.close()

    private fun HttpRequestBuilder.common() {
        header(HttpHeaders.Origin, APP_ORIGIN)
        header(ClientBuild.HEADER, clientBuild)
    }

    private fun HttpRequestBuilder.json(body: JsonObject) {
        contentType(ContentType.Application.Json)
        setBody(body.toString())
    }

    private suspend fun <T> call(
        request: suspend () -> HttpResponse,
        onSuccess: suspend (HttpResponse) -> T,
    ): Nadi2Result<T> = try {
        val response = request()
        if (response.status.isSuccess()) {
            Nadi2Result.Success(onSuccess(response))
        } else {
            Nadi2Result.Failure(AppApiTransport.errorFor(response))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: AppApiException) {
        Nadi2Result.Failure(e.error)
    } catch (e: Exception) {
        Nadi2Result.Failure(Nadi2Error.Network(e.message ?: e::class.simpleName ?: "Network error"))
    }

    companion object {
        /** Where the server sends the browser back to after sign-in. */
        const val CALLBACK_URL: String = "nadi2://sign-in"

        /** The URL scheme of [CALLBACK_URL], which the apps register or pass to the browser session. */
        const val CALLBACK_SCHEME: String = "nadi2"

        /** The origin the server trusts for requests from the Nadi2 apps. */
        const val APP_ORIGIN: String = "nadi2://"

        private val SESSION_COOKIE = Regex("""(?:^|[,;]\s*)(?:__Secure-)?better-auth\.session_token=([^;,]*)""")
        private val STATE_COOKIE = Regex("""(?:^|[,;]\s*)(?:__Secure-)?better-auth\.oauth_state=([^;,]*)""")

        /**
         * Reads the session token from the URL the browser came back with, such as
         * `nadi2://sign-in?cookie=...`. Fails when sign-in was refused or the URL is not ours.
         */
        fun tokenFromCallback(url: String): Nadi2Result<String> {
            val parsed = runCatching { Url(url) }.getOrNull()
            if (parsed == null ||
                parsed.protocol.name != CALLBACK_SCHEME ||
                parsed.host != "sign-in" ||
                parsed.encodedPath.trim('/').isNotEmpty()
            ) {
                return Nadi2Result.Failure(Nadi2Error.Unexpected("Sign-in came back to an unexpected address."))
            }
            parsed.parameters["error"]?.let { error ->
                return Nadi2Result.Failure(Nadi2Error.Unauthorized("Sign-in did not finish ($error)."))
            }
            val cookie = parsed.parameters["cookie"]
            val token = cookie?.let { sessionTokenFromCookies(it) }
            return if (token.isNullOrEmpty()) {
                Nadi2Result.Failure(Nadi2Error.Unexpected("Sign-in did not return a session."))
            } else {
                Nadi2Result.Success(token)
            }
        }

        /** The session token in a `Set-Cookie` value, URL-decoded; null when there is none. */
        fun sessionTokenFromCookies(setCookie: String): String? =
            SESSION_COOKIE.find(setCookie)?.groupValues?.get(1)
                ?.let { runCatching { it.decodeURLPart() }.getOrNull() }
                ?.takeIf { it.isNotEmpty() }

        private fun oauthStateCookie(response: HttpResponse): String? =
            response.headers.getAll(HttpHeaders.SetCookie).orEmpty().firstNotNullOfOrNull { cookie ->
                STATE_COOKIE.find(cookie)?.groupValues?.get(1)?.let { runCatching { it.decodeURLPart() }.getOrNull() }
            }

        private suspend fun tokenFromResponse(response: HttpResponse): String? {
            response.headers["set-auth-token"]?.takeIf { it.isNotBlank() }?.let {
                return runCatching { it.decodeURLPart() }.getOrDefault(it)
            }
            response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
                .firstNotNullOfOrNull { sessionTokenFromCookies(it) }
                ?.let { return it }
            val body = runCatching { Nadi2Json.parseToJsonElement(response.bodyAsText()).jsonObject }.getOrNull()
                ?: return null
            body["token"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() }?.let { return it }
            return body["session"]?.jsonObject?.get("token")?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() }
        }
    }
}
