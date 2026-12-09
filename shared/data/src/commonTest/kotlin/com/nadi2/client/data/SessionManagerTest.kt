package com.nadi2.client.data

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.BrowserAuthLauncher
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLParameter
import io.ktor.http.headersOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class SessionManagerTest {
    private val config = Nadi2Config("https://example.test")
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val signOutCalls = mutableListOf<String?>()

    private var engine: io.ktor.client.engine.HttpClientEngine? = null

    /** The mock runs on the test's scheduler, so virtual time and the mock's answers line up. */
    private fun TestScope.mockEngine() = MockEngine.create {
        dispatcher = StandardTestDispatcher(testScheduler)
        addHandler { request ->
        when (request.url.encodedPath) {
            "/api/auth/sign-in/social" -> respond("""{"url":"https://idp.example/authorize?state=s1"}""", HttpStatusCode.OK, json)
            "/api/auth/sign-out" -> {
                signOutCalls += request.headers[HttpHeaders.Authorization]
                respond("""{"success":true}""", HttpStatusCode.OK, json)
            }
            "/api/auth/sign-in/email-otp" -> respond("{}", HttpStatusCode.OK, headersOf("set-auth-token", "code-token"))
            else -> respond("", HttpStatusCode.NotFound)
        }
        }
    }.also { engine = it }

    private fun callbackWith(token: String) =
        "nadi2://sign-in?cookie=" + "better-auth.session_token=$token; Path=/".encodeURLParameter()

    private fun TestScope.manager(
        store: SecureStore = InMemorySecureStore(),
        browser: BrowserAuthLauncher = BrowserAuthLauncher { _, _ -> callbackWith("browser-token") },
    ) = SessionManager(SessionTokenStore(store), browser, config, engine ?: mockEngine())

    @Test
    fun startsSignedOutWithoutAStoredToken() = runTest {
        val manager = manager()
        assertEquals(SessionState.Loading, manager.state.value)
        manager.restore()
        assertEquals(SessionState.SignedOut(config), manager.state.value)
    }

    @Test
    fun browserSignInStoresTheToken() = runTest {
        val store = InMemorySecureStore()
        var opened: String? = null
        val manager = manager(store) { url, scheme ->
            opened = url
            assertEquals("nadi2", scheme)
            callbackWith("browser-token")
        }
        manager.restore()

        assertEquals(Nadi2Result.Success(Unit), manager.signInWithBrowser("google"))

        assertEquals(SessionState.SignedIn(config, "browser-token"), manager.state.value)
        assertEquals("browser-token", SessionTokenStore(store).token(config))
        assertEquals(true, opened!!.startsWith("https://example.test/api/auth/expo-authorization-proxy?authorizationURL="))

        // A new launch finds the session again.
        val again = SessionManager(SessionTokenStore(store), { _, _ -> null }, config, mockEngine())
        again.restore()
        assertEquals(SessionState.SignedIn(config, "browser-token"), again.state.value)
    }

    @Test
    fun cancelledBrowserSignInStaysSignedOut() = runTest {
        val manager = manager(browser = { _, _ -> null })
        manager.restore()
        assertIs<Nadi2Result.Failure>(manager.signInWithBrowser("google"))
        assertIs<SessionState.SignedOut>(manager.state.value)
    }

    @Test
    fun emailCodeSignInStoresTheToken() = runTest {
        val manager = manager()
        manager.restore()
        assertEquals(Nadi2Result.Success(Unit), manager.signInWithCode("a@example.test", "123456"))
        assertEquals(SessionState.SignedIn(config, "code-token"), manager.state.value)
    }

    @Test
    fun signOutEndsTheServerSessionAndForgetsTheToken() = runTest {
        val store = InMemorySecureStore()
        val manager = manager(store)
        manager.restore()
        manager.signInWithBrowser("google")

        manager.signOut()

        assertEquals(SessionState.SignedOut(config), manager.state.value)
        assertNull(SessionTokenStore(store).token(config))
        assertEquals(listOf<String?>("Bearer browser-token"), signOutCalls)
    }

    @Test
    fun aRefusedSessionIsForgottenOnlyIfItIsCurrent() = runTest {
        val manager = manager()
        manager.restore()
        manager.signInWithBrowser("google")

        manager.onSessionRefused("old-token")
        assertIs<SessionState.SignedIn>(manager.state.value)

        manager.onSessionRefused("browser-token")
        assertIs<SessionState.SignedOut>(manager.state.value)
        assertEquals(emptyList(), signOutCalls)
    }

    @Test
    fun aStoreThatCannotSaveFailsTheSignInAndEndsTheSession() = runTest {
        val broken = object : SecureStore {
            override suspend fun read(key: String): String? = null
            override suspend fun write(key: String, value: String) = error("locked")
            override suspend fun delete(key: String) = Unit
        }
        val manager = manager(broken)
        manager.restore()

        val result = manager.signInWithBrowser("google")

        assertIs<Nadi2Error.Unexpected>((result as Nadi2Result.Failure).error)
        assertIs<SessionState.SignedOut>(manager.state.value)
        assertEquals(listOf<String?>("Bearer browser-token"), signOutCalls)
    }

    @Test
    fun changesServerOnlyWhileSignedOut() = runTest {
        val manager = manager()
        manager.restore()
        assertEquals(Nadi2Result.Success(Nadi2Config(Nadi2Config.DEV_BASE_URL)), manager.setServer("http://127.0.0.1:3100/"))
        assertEquals(Nadi2Config.DEV_BASE_URL, manager.config.baseUrl)
        assertIs<Nadi2Result.Failure>(manager.setServer("http://example.com"))

        manager.signInWithBrowser("google")
        assertIs<Nadi2Result.Failure>(manager.setServer("https://example.test"))
    }

    @Test
    fun tokenIsNotInToString() {
        assertEquals("SignedIn(server=https://example.test)", SessionState.SignedIn(config, "secret").toString())
    }
}
