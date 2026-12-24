package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.FakeThreadServer
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MoreAppsStoreTest {
    private val more = "/api/app/apps/more"

    private fun app(slug: String, name: String) = """{"id":"composio:$slug","name":"$name","logo":"/apps/more/logos/composio%3A$slug?v=1","connected":false,"noAuth":false,"chatApp":${slug == "slack"}}"""

    private fun page(vararg apps: String, total: Int = apps.size, next: Int? = null) = """{"apps":[${apps.joinToString(",")}],"total":$total,"nextCursor":$next}"""

    private fun account(id: String, slug: String = "slack", name: String = "Slack", status: String = "connected", organization: Boolean = false) =
        """{"id":"$id","appId":"composio:$slug","name":"$name","status":"$status","organization":$organization,"canManage":true}"""

    private fun accounts(vararg rows: String, organization: String? = null) =
        """{"accounts":[${rows.joinToString(",")}],"apps":[${if (rows.isEmpty()) "" else app("slack", "Slack")}],"organization":${organization?.let { "\"$it\"" }}}"""

    private fun FakeThreadServer.offers(accounts: String = accounts()) {
        json(more, page(app("discord", "Discord"), app("slack", "Slack"), total = 3, next = 2))
        json("$more/accounts", accounts)
        json("$more/composio:slack/tools", """{"tools":[{"name":"Send a message"},{"name":"List channels"}]}""")
        json("$more/composio%3Aslack/tools", """{"tools":[{"name":"Send a message"},{"name":"List channels"}]}""")
    }

    private fun store(server: FakeThreadServer, open: (String) -> Boolean = { true }) =
        MoreAppsStore(MoreAppsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)), SignInClient.MOBILE, open)

    private val slack = MoreApp("composio:slack", "Slack")

    @Test
    fun aServerWithoutTheRouteOffersNoMoreApps() = runTest {
        val server = FakeThreadServer(this)
        server.json(more, """{"message":"Not found","code":"NOT_FOUND","status":404}""", HttpStatusCode.NotFound)
        val store = store(server)
        store.refresh()
        assertFalse(store.state.value.offered)
        assertTrue(server.paths("$more/accounts").isEmpty())
    }

    @Test
    fun anEmptyListOffersNoMoreApps() = runTest {
        val server = FakeThreadServer(this)
        server.json(more, page())
        server.json("$more/accounts", accounts())
        val store = store(server)
        store.refresh()
        assertFalse(store.state.value.offered)
    }

    @Test
    fun theListIsReadAPageAtATime() = runTest {
        val server = FakeThreadServer(this)
        server.offers()
        val first = server.routes[more]!!
        server.routes[more] = { request ->
            if (request.url.parameters["cursor"] == "2") respond(page(app("zoom", "Zoom"), total = 3), HttpStatusCode.OK, FakeThreadServer.JSON) else first(request)
        }
        val store = store(server)
        store.refresh()
        assertEquals(listOf("Discord", "Slack"), store.state.value.all.apps.map { it.name })
        assertEquals(3, store.state.value.all.total)
        store.readMore()
        assertEquals(listOf("Discord", "Slack", "Zoom"), store.state.value.all.apps.map { it.name })
        // Past the last page there is nothing to ask, and opening the page again keeps what was read.
        store.readMore()
        store.refresh()
        assertEquals(3, store.state.value.all.apps.size)
        assertEquals(3, server.paths(more).size)
    }

    @Test
    fun aSearchIsTheServersAndAnOldAnswerDoesNotReplaceANewOne() = runTest {
        val server = FakeThreadServer(this)
        server.offers()
        val store = store(server)
        store.refresh()
        server.routes[more] = { request -> respond(page(app(request.url.parameters["query"]!!, request.url.parameters["query"]!!)), HttpStatusCode.OK, FakeThreadServer.JSON) }
        val old = launch { store.search("sla") }
        val new = launch { store.search("slack") }
        old.join()
        new.join()
        assertEquals("slack", store.state.value.found?.query)
        assertEquals(listOf("slack"), store.state.value.found?.apps?.map { it.name })
        store.search(" ")
        assertNull(store.state.value.found)
        assertEquals(2, store.state.value.all.apps.size)
    }

    @Test
    fun aSignInIsAskedAboutEveryTwoSecondsUntilItFinished() = runTest {
        val server = FakeThreadServer(this)
        server.offers()
        server.json("$more/connect", """{"status":"authorization_required","accountId":"c1","authorizationUrl":"https://slack.example/auth"}""")
        server.json("$more/complete", """{"status":"pending"}""")
        var opened: String? = null
        val store = store(server) { opened = it; true }
        var outcome: ConnectOutcome? = null
        launch { outcome = store.connect(slack) }
        runCurrent()
        advanceTimeBy(5_000)
        assertEquals("https://slack.example/auth", opened)
        assertEquals(MoreSignIn("composio:slack", "c1"), store.state.value.signingIn)
        assertEquals("""{"appId":"composio:slack","client":"mobile"}""", server.bodies.first())
        server.json("$more/complete", """{"status":"connected"}""")
        server.json("$more/accounts", accounts(account("c1")))
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(ConnectOutcome.Connected("c1"), outcome)
        assertNull(store.state.value.signingIn)
        assertEquals(AppMark.CONNECTED, store.state.value.mark("composio:slack"))
        assertEquals(listOf("Send a message", "List channels"), store.state.value.tools["composio:slack"])
    }

    @Test
    fun aSlowSignInIsAskedAboutAgainWhenTheAppIsInFront() = runTest {
        val server = FakeThreadServer(this)
        server.offers()
        server.json("$more/connect", """{"status":"authorization_required","accountId":"c1","authorizationUrl":"https://slack.example/auth"}""")
        server.json("$more/complete", """{"status":"pending"}""")
        val store = store(server)
        var outcome: ConnectOutcome? = null
        launch { outcome = store.connect(slack) }
        advanceTimeBy(91_000)
        runCurrent()
        assertEquals(45, server.paths("$more/complete").size)
        assertTrue(store.state.value.signingIn!!.slow)
        server.json("$more/complete", """{"status":"connected"}""")
        store.recheck()
        runCurrent()
        assertEquals(ConnectOutcome.Connected("c1"), outcome)
    }

    @Test
    fun anAttemptThatIsGoneEndsTheWait() = runTest {
        val server = FakeThreadServer(this)
        server.offers()
        server.json("$more/connect", """{"status":"pending","accountId":"c1"}""")
        server.json("$more/complete", """{"message":"Not found","code":"NOT_FOUND","status":404}""", HttpStatusCode.NotFound)
        assertEquals(ConnectOutcome.Cancelled, store(server).connect(slack))
    }

    @Test
    fun anOrganizationsAccountHasItsOwnRoute() = runTest {
        val server = FakeThreadServer(this)
        server.offers(accounts(account("c2", organization = true), organization = "Rahman Studio"))
        server.json("$more/connect-organization", """{"status":"connected","accountId":"c2"}""")
        val store = store(server)
        assertEquals(ConnectOutcome.Connected("c2"), store.connect(slack, organization = true))
        assertEquals("Rahman Studio", store.state.value.organization)
        assertTrue(store.state.value.accounts.single().organization)
    }

    @Test
    fun aRefusedConnectSaysWhy() = runTest {
        val server = FakeThreadServer(this)
        server.json("$more/connect", """{"message":"Choose a plan first.","code":"SUBSCRIPTION_REQUIRED","status":402}""", HttpStatusCode.PaymentRequired)
        val store = store(server)
        assertEquals(ConnectOutcome.Failed("Choose a plan first."), store.connect(slack))
        assertEquals(AppsNotice.Refused("Choose a plan first."), store.state.value.notice)
    }

    @Test
    fun aRefusedNameGoesBackAndARemovedAccountIsGone() = runTest {
        val server = FakeThreadServer(this)
        server.offers(accounts(account("c1")))
        val store = store(server)
        store.refresh()
        server.json("$more/accounts/c1/rename", """{"message":"No.","code":"FORBIDDEN","status":403}""", HttpStatusCode.Forbidden)
        assertFalse(store.rename("c1", "Work"))
        assertEquals("Slack", store.state.value.accounts.single().name)
        server.json("$more/accounts/c1/rename", account("c1", name = "Work"))
        assertTrue(store.rename("c1", " Work "))
        assertEquals("Work", store.state.value.accounts.single().name)
        server.json("$more/accounts", accounts())
        assertTrue(store.remove("c1"))
        assertEquals(AppMark.NONE, store.state.value.mark("composio:slack"))
    }
}
