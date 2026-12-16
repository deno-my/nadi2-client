package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.BrowserAuthLauncher
import com.nadi2.client.data.auth.BrowserCallback
import com.nadi2.client.data.thread.CardError
import com.nadi2.client.data.thread.CardSend
import com.nadi2.client.data.thread.FakeThreadServer
import com.nadi2.client.data.thread.MessagePart
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.errors.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppConnectionsTest {
    private val notion = MessagePart.AppConnect("Notion", appId = "notion")

    /** A server whose bot can use Notion once the sign-in `mobile-1` is completed. */
    private class Apps(scope: TestScope, comesBack: suspend () -> String?) {
        val server = FakeThreadServer(scope)
        val opened = mutableListOf<String>()
        private var connected = false
        private val browser = BrowserAuthLauncher { url ->
            opened += url("nadi2://mcp-oauth")
            comesBack()?.let { BrowserCallback("nadi2://mcp-oauth", it) }
        }
        val connections = AppConnections(AppApiApps(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)), "b1", browser)

        init {
            server.json(START, """{"status":"authorization_required","sessionId":"mobile-1","authorizationUrl":"https://notion.test/authorize"}""")
            server.routes[COMPLETE] = { connected = true; respond("""{"ok":true}""", HttpStatusCode.OK, FakeThreadServer.JSON) }
            server.routes[LIST] = { respond("""{"connected":[${if (connected) "\"notion\"" else ""}]}""", HttpStatusCode.OK, FakeThreadServer.JSON) }
        }

        val state get() = connections.state.value
        fun completed() = server.paths(COMPLETE).size
    }

    @Test
    fun signsInFinishesOnTheServerAndShowsConnected() = runTest {
        val apps = Apps(this) { "nadi2://mcp-oauth?code=c%2B1&state=mobile-1" }

        apps.connections.connect(notion)

        assertEquals(listOf("https://notion.test/authorize"), apps.opened)
        assertEquals(listOf("""{"botId":"b1","appId":"notion"}""", """{"sessionId":"mobile-1","code":"c+1","state":"mobile-1"}"""), apps.server.bodies)
        assertEquals(AppConnectionsState(connected = setOf("notion")), apps.state)
    }

    @Test
    fun theCardIsBusyWhileThePageIsOpenAndOpensOnlyOne() = runTest {
        val page = CompletableDeferred<String?>()
        val apps = Apps(this) { page.await() }
        backgroundScope.launch { apps.connections.connect(notion) }
        runCurrent()
        assertEquals(mapOf("notion" to CardSend("notion")), apps.state.sending)

        apps.connections.connect(notion)
        assertEquals(1, apps.opened.size)

        page.complete(null)
        runCurrent()
        assertEquals(AppConnectionsState(), apps.state)
    }

    @Test
    fun closingThePageLeavesTheCardAsItWas() = runTest {
        val apps = Apps(this) { null }
        apps.connections.connect(notion)
        assertEquals(AppConnectionsState(), apps.state)
        assertEquals(0, apps.completed())
    }

    @Test
    fun denyingAccessLeavesTheCardAsItWas() = runTest {
        val apps = Apps(this) { "nadi2://mcp-oauth?error=access_denied&state=mobile-1" }
        apps.connections.connect(notion)
        assertEquals(AppConnectionsState(), apps.state)
        assertEquals(0, apps.completed())
    }

    @Test
    fun anAnswerFromAnotherSignInIsRefused() = runTest {
        val apps = Apps(this) { "nadi2://mcp-oauth?code=c1&state=mobile-2" }
        apps.connections.connect(notion)
        assertEquals(mapOf("notion" to CardSend("notion", CardError.Refused(""))), apps.state.sending)
        assertEquals(0, apps.completed())
    }

    @Test
    fun anAnswerAtAnotherAddressIsRefused() = runTest {
        val apps = Apps(this) { "nadi2://other?code=c1&state=mobile-1" }
        apps.connections.connect(notion)
        assertEquals(mapOf("notion" to CardSend("notion", CardError.Refused(""))), apps.state.sending)
        assertEquals(0, apps.completed())
    }

    @Test
    fun anotherProblemOnThePageSaysItDidNotConnect() = runTest {
        val apps = Apps(this) { "nadi2://mcp-oauth?error=server_error&state=mobile-1" }
        apps.connections.connect(notion)
        assertEquals(mapOf("notion" to CardSend("notion", CardError.Refused(""))), apps.state.sending)
    }

    @Test
    fun aPageThatCannotOpenSaysItDidNotConnect() = runTest {
        val apps = Apps(this) { throw BrowserUnavailable("no window") }
        apps.connections.connect(notion)
        assertEquals(mapOf("notion" to CardSend("notion", CardError.Refused(""))), apps.state.sending)
    }

    @Test
    fun aRefusedFinishSaysWhyAndCanBeTriedAgain() = runTest {
        val apps = Apps(this) { "nadi2://mcp-oauth?code=c1&state=mobile-1" }
        val finish = apps.server.routes.getValue(COMPLETE)
        apps.server.json(COMPLETE, """{"code":"BAD_REQUEST","status":400,"message":"That sign-in has expired."}""", HttpStatusCode.BadRequest)
        apps.connections.connect(notion)
        assertEquals(mapOf("notion" to CardSend("notion", CardError.Refused("That sign-in has expired."))), apps.state.sending)

        apps.server.routes[COMPLETE] = finish
        apps.connections.connect(notion)
        assertEquals(AppConnectionsState(connected = setOf("notion")), apps.state)
    }

    @Test
    fun offlineSaysSo() = runTest {
        val apps = Apps(this) { null }
        apps.server.routes[START] = { throw IOException("offline") }
        apps.connections.connect(notion)
        assertEquals(mapOf("notion" to CardSend("notion", CardError.Offline)), apps.state.sending)
    }

    @Test
    fun anAppTheAccountAlreadyHasNeedsNoPage() = runTest {
        val apps = Apps(this) { error("opened a page") }
        apps.server.json(START, """{"status":"already_connected"}""")
        apps.server.json(LIST, """{"connected":["notion"]}""")
        apps.connections.connect(notion)
        assertEquals(AppConnectionsState(connected = setOf("notion")), apps.state)
    }

    @Test
    fun anAppThatNeedsAKeyOrAnOlderServerIsComingSoonAndNotAskedAgain() = runTest {
        for ((answer, status) in listOf(
            """{"code":"APP_NEEDS_WEB","status":400,"message":"Connect this app in the web app."}""" to HttpStatusCode.BadRequest,
            """{"code":"NOT_FOUND","status":404,"message":"Not found"}""" to HttpStatusCode.NotFound,
        )) {
            val apps = Apps(this) { error("opened a page") }
            apps.server.json(START, answer, status)
            assertFalse(apps.state.isComingSoon(notion))
            apps.connections.connect(notion)
            assertEquals(AppConnectionsState(comingSoon = setOf("notion")), apps.state)
            assertTrue(apps.state.isComingSoon(notion))
            apps.connections.connect(notion)
            assertEquals(1, apps.server.paths(START).size)
        }
    }

    @Test
    fun anAppOfTheOtherKindIsComingSoonFromTheStart() = runTest {
        val apps = Apps(this) { error("opened a page") }
        val gmail = MessagePart.AppConnect("Gmail")
        assertTrue(apps.state.isComingSoon(gmail))
        apps.connections.connect(gmail)
        assertEquals(emptyList(), apps.server.requests.toList())
    }

    @Test
    fun withoutASignInPageOfItsOwnEveryAppIsComingSoon() = runTest {
        val server = FakeThreadServer(this)
        val connections = AppConnections(AppApiApps(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)), "b1", browser = null)
        assertTrue(connections.state.value.isComingSoon(notion))
        connections.connect(notion)
        assertEquals(emptyList(), server.requests.toList())
    }

    @Test
    fun readsWhatWasConnectedElsewhereAndKeepsItWhenAReadFails() = runTest {
        val apps = Apps(this) { null }
        apps.server.json(LIST, """{"connected":["notion"]}""")
        apps.connections.refresh()
        assertEquals(setOf("notion"), apps.state.connected)
        apps.server.routes[LIST] = { throw IOException("offline") }
        apps.connections.refresh()
        assertEquals(setOf("notion"), apps.state.connected)
    }

    private companion object {
        const val START = "/api/app/apps/connect"
        const val COMPLETE = "/api/app/apps/connect/complete"
        const val LIST = "/api/app/bots/b1/apps"
    }
}
