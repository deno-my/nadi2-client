package com.nadi2.client.data

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.Pkce
import com.nadi2.client.data.auth.BrowserAuthLauncher
import com.nadi2.client.data.auth.BrowserCallback
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionManagerTest {
    private val config = Nadi2Config("https://example.test")
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val signOutCalls = mutableListOf<String?>()
    private val exchanges = mutableListOf<String>()

    private var engine: io.ktor.client.engine.HttpClientEngine? = null

    /** The mock runs on the test's scheduler, so virtual time and the mock's answers line up. */
    private fun TestScope.mockEngine() = MockEngine.create {
        dispatcher = StandardTestDispatcher(testScheduler)
        addHandler { request ->
            when (request.url.encodedPath) {
                "/api/app/auth/token" -> {
                    exchanges += (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                    respond("""{"token":"app-token","tokenType":"Bearer","expiresAt":"2027-01-08T00:00:00.000Z"}""", HttpStatusCode.OK, json)
                }
                "/api/app/auth/sign-out" -> {
                    signOutCalls += request.headers[HttpHeaders.Authorization]
                    respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
                "/api/app/me" -> respond("", HttpStatusCode.Unauthorized)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
    }.also { engine = it }

    /** A browser that approves at once: it returns to the return link with a code and the page's state. */
    private val approvingBrowser = BrowserAuthLauncher { authorize ->
        val redirect = "nadi2app://auth/callback"
        val state = Url(authorize(redirect)).parameters["state"]
        BrowserCallback(redirect, "$redirect?code=the-code&state=$state")
    }

    private fun TestScope.manager(
        store: SecureStore = InMemorySecureStore(),
        browser: BrowserAuthLauncher = approvingBrowser,
    ) = SessionManager(SessionTokenStore(store), browser, config, engine ?: mockEngine())

    @Test
    fun startsSignedOutWithoutAStoredToken() = runTest {
        val manager = manager()
        assertEquals(SessionState.Loading, manager.state.value)
        manager.restore()
        assertEquals(SessionState.SignedOut(config), manager.state.value)
    }

    @Test
    fun browserSignInExchangesTheCodeAndStoresTheToken() = runTest {
        val store = InMemorySecureStore()
        var opened: Url? = null
        val manager = manager(store) { authorize ->
            val redirect = "http://127.0.0.1:4000/callback"
            opened = Url(authorize(redirect))
            BrowserCallback(redirect, "$redirect?code=the-code&state=${opened!!.parameters["state"]}")
        }
        manager.restore()

        assertEquals(Nadi2Result.Success(Unit), manager.signInWithBrowser())

        assertEquals(SessionState.SignedIn(config, "app-token"), manager.state.value)
        assertEquals("app-token", SessionTokenStore(store).token(config))
        val page = opened!!
        assertEquals("/api/app/auth/authorize", page.encodedPath)
        assertEquals("S256", page.parameters["code_challenge_method"])
        assertEquals("http://127.0.0.1:4000/callback", page.parameters["redirect_uri"])
        // The verifier sent in the exchange is the one whose challenge the page got.
        val verifier = Regex("\"codeVerifier\":\"([^\"]+)\"").find(exchanges.single())!!.groupValues[1]
        assertEquals(Pkce.challengeFor(verifier), page.parameters["code_challenge"])
        assertTrue(exchanges.single().contains("\"redirectUri\":\"http://127.0.0.1:4000/callback\""))

        // A new launch finds the session again.
        val again = SessionManager(SessionTokenStore(store), { null }, config, mockEngine())
        again.restore()
        assertEquals(SessionState.SignedIn(config, "app-token"), again.state.value)
    }

    @Test
    fun cancelledBrowserSignInStaysSignedOut() = runTest {
        val manager = manager(browser = { null })
        manager.restore()
        assertIs<Nadi2Result.Failure>(manager.signInWithBrowser())
        assertIs<SessionState.SignedOut>(manager.state.value)
        assertEquals(emptyList(), exchanges)
    }

    @Test
    fun aReturnFromAnotherAttemptIsNotExchanged() = runTest {
        val manager = manager(browser = { BrowserCallback("nadi2app://auth/callback", "nadi2app://auth/callback?code=c&state=forged") })
        manager.restore()
        assertIs<Nadi2Result.Failure>(manager.signInWithBrowser())
        assertIs<SessionState.SignedOut>(manager.state.value)
        assertEquals(emptyList(), exchanges)
    }

    @Test
    fun signOutEndsTheServerSessionAndForgetsTheToken() = runTest {
        val store = InMemorySecureStore()
        val manager = manager(store)
        manager.restore()
        manager.signInWithBrowser()

        manager.signOut()

        assertEquals(SessionState.SignedOut(config), manager.state.value)
        assertNull(SessionTokenStore(store).token(config))
        assertEquals(listOf<String?>("Bearer app-token"), signOutCalls)
    }

    @Test
    fun theFormerAddressGivesWayToTheNewOneOnceSignedOut() = runTest {
        val store = InMemorySecureStore()
        val former = Nadi2Config(Nadi2Config.FORMER_BASE_URL)
        SessionTokenStore(store).saveLastServer(former)
        SessionTokenStore(store).saveToken(former, "old-token")
        val manager = manager(store)

        manager.restore()
        assertEquals(SessionState.SignedIn(former, "old-token"), manager.state.value, "nobody is signed out by the move")

        manager.signOut()
        assertEquals(SessionState.SignedOut(config), manager.state.value)
        val next = manager(store)
        next.restore()
        assertEquals(SessionState.SignedOut(config), next.state.value)
    }

    @Test
    fun aRefusedSpaceIsLeftBeforeTheSession() = runTest {
        val asked = mutableListOf<String?>()
        var me = HttpStatusCode.OK
        val manager = SessionManager(SessionTokenStore(InMemorySecureStore()), approvingBrowser, config, MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                if (request.url.encodedPath != "/api/app/me") return@addHandler respond("""{"token":"app-token","tokenType":"Bearer","expiresAt":"2027-01-08T00:00:00.000Z"}""", HttpStatusCode.OK, json)
                asked += request.headers["x-nadi2-space-id"]
                respond("{}", me, json)
            }
        })
        manager.restore()
        manager.signInWithBrowser()
        manager.actIn("s1")
        manager.appApi().me()
        manager.appApi { "s2" }.me()
        manager.onSessionRefused("app-token")
        // Asked again in no space, the session still stands.
        assertEquals(listOf("s1", "s2", null), asked)
        assertNull(manager.homeSpace.value)
        assertIs<SessionState.SignedIn>(manager.state.value)
        // Nor does a chat open in a space they have left, when no space is set.
        manager.onSessionRefused("app-token")
        assertIs<SessionState.SignedIn>(manager.state.value)
        me = HttpStatusCode.Unauthorized
        manager.actIn("s1")
        manager.onSessionRefused("app-token")
        assertIs<SessionState.SignedOut>(manager.state.value)
    }

    @Test
    fun aRefusedSessionIsForgottenOnlyIfItIsCurrent() = runTest {
        val manager = manager()
        manager.restore()
        manager.signInWithBrowser()

        manager.onSessionRefused("old-token")
        assertIs<SessionState.SignedIn>(manager.state.value)

        manager.onSessionRefused("app-token")
        assertEquals(SessionState.SignedOut(config, refused = true), manager.state.value)
        assertEquals(emptyList(), signOutCalls)
        // The same server confirmed is still that one; another is another account's.
        manager.setServer(config.baseUrl)
        assertEquals(SessionState.SignedOut(config, refused = true), manager.state.value)
        manager.setServer("https://other.example.test")
        assertFalse(assertIs<SessionState.SignedOut>(manager.state.value).refused)
    }

    /** Ending the session has the server refuse it, which the open app may hear first. */
    @Test
    fun aRefusalWhileSigningOutIsStillTheirOwnSignOut() = runTest {
        val manager = manager()
        manager.restore()
        manager.signInWithBrowser()
        manager.onSigningOut = { launch(start = CoroutineStart.UNDISPATCHED) { manager.onSessionRefused("app-token") } }
        manager.signOut()
        assertEquals(SessionState.SignedOut(config), manager.state.value)
    }

    @Test
    fun aNewTokenSaysWhichOneItReplaces() = runTest {
        val manager = manager()
        manager.restore()
        manager.signInWithBrowser()
        assertNull(assertIs<SessionState.SignedIn>(manager.state.value).replaces)
        manager.onPasswordChanged("next-token")
        assertEquals("app-token", assertIs<SessionState.SignedIn>(manager.state.value).replaces)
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

        val result = manager.signInWithBrowser()

        assertIs<Nadi2Error.Unexpected>((result as Nadi2Result.Failure).error)
        assertIs<SessionState.SignedOut>(manager.state.value)
        assertEquals(listOf<String?>("Bearer app-token"), signOutCalls)
    }

    @Test
    fun changesServerOnlyWhileSignedOut() = runTest {
        val manager = manager()
        manager.restore()
        assertEquals(Nadi2Result.Success(Nadi2Config(Nadi2Config.DEV_BASE_URL)), manager.setServer("http://127.0.0.1:3100/"))
        assertEquals(Nadi2Config.DEV_BASE_URL, manager.config.baseUrl)
        assertIs<Nadi2Result.Failure>(manager.setServer("http://example.com"))

        manager.signInWithBrowser()
        assertIs<Nadi2Result.Failure>(manager.setServer("https://example.test"))
    }

    @Test
    fun tokenIsNotInToString() {
        assertEquals("SignedIn(server=https://example.test)", SessionState.SignedIn(config, "secret").toString())
    }
}
