package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.thread.FakeThreadServer
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class AppsStoreTest {
    private val catalog =
        """{"categories":[{"id":"productivity","name":"Productivity"}],"apps":[""" +
            """{"id":"notion","name":"Notion","category":"productivity","line":"Docs","about":"","abilities":[],"keywords":["wiki"],"connect":"sign_in","logo":"/apps/logos/notion?v=abc"},""" +
            """{"id":"github","name":"GitHub","category":"productivity","line":"Repos","about":"","abilities":[],"keywords":[],"connect":"key","logo":null}]}"""

    private fun account(id: String, appId: String = "notion", allBots: Boolean = false, bots: List<String> = emptyList(), status: String = "connected") =
        """{"id":"$id","appId":"$appId","name":"Work","status":"$status","toolCount":3,"allBots":$allBots,"botIds":[${bots.joinToString(",") { "\"$it\"" }}],""" +
            """"keyHint":null,"kind":"sign_in","canManage":true,"organization":false}"""

    private fun accounts(vararg rows: String) = """{"accounts":[${rows.joinToString(",")}]}"""

    private fun store(server: FakeThreadServer, mode: AppSignInMode? = null) =
        AppsStore(AppsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)), mode)

    @Test
    fun anUnchangedCatalogIsNotSentAgain() = runTest {
        val server = FakeThreadServer(this)
        server.routes["/api/app/apps/catalog"] = { request ->
            if (request.headers[HttpHeaders.IfNoneMatch] == "\"v1\"") {
                respond("", HttpStatusCode.NotModified)
            } else {
                respond(catalog, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.ETag to listOf("\"v1\"")))
            }
        }
        server.json("/api/app/apps/accounts", accounts(account("s1", allBots = true)))
        val store = store(server)
        store.refresh()
        assertTrue(store.state.value.ready)
        assertEquals(AppMark.CONNECTED, store.state.value.mark("notion"))
        assertEquals(AppMark.NONE, store.state.value.mark("github"))

        store.refresh()
        assertEquals(listOf(null, "\"v1\""), server.paths("/api/app/apps/catalog").map { it.headers[HttpHeaders.IfNoneMatch] })
        assertEquals(2, store.state.value.catalog?.apps?.size)
    }

    @Test
    fun aCatalogThatCannotBeReadSaysSo() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/catalog", """{"message":"Down for a moment.","code":"UNAVAILABLE","status":503}""", HttpStatusCode.ServiceUnavailable)
        server.json("/api/app/apps/accounts", accounts())
        val store = store(server)
        store.refresh()
        assertFalse(store.state.value.ready)
        assertEquals("Down for a moment.", store.state.value.error)
    }

    @Test
    fun aBotChangeTheServerRefusesGoesBack() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/accounts", accounts(account("s1", bots = listOf("b1"))))
        server.json("/api/app/apps/accounts/s1/bots", """{"message":"You cannot change this bot.","code":"FORBIDDEN","status":403}""", HttpStatusCode.Forbidden)
        val store = store(server)
        store.readAccounts()
        assertFalse(store.setBots("s1", false, listOf("b1", "b2")))
        assertEquals(listOf("b1"), store.state.value.accounts.single().botIds)
        assertEquals(AppsNotice.Refused("You cannot change this bot."), store.state.value.notice)
    }

    @Test
    fun turningOffAnAllBotsAccountForOneBotKeepsItForTheOthers() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/accounts", accounts(account("s1", allBots = true)))
        server.json("/api/app/apps/accounts/s1/bots", account("s1", bots = listOf("b2", "b3")))
        val store = store(server)
        store.readAccounts()
        assertTrue(store.setForBot("s1", "b1", on = false, everyBot = listOf("b1", "b2", "b3")))
        assertEquals("""{"allBots":false,"botIds":["b2","b3"]}""", server.bodies.last())
        assertFalse(store.state.value.accounts.single().usableBy("b1"))
    }

    @Test
    fun aRefusedKeyAnswersTheServersSentence() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/connect", """{"message":"GitHub did not accept this key.","code":"KEY_REFUSED","status":400}""", HttpStatusCode.BadRequest)
        val store = store(server)
        val github = CatalogApp("github", "GitHub", "productivity", connect = ConnectKind.KEY)
        assertEquals(ConnectOutcome.KeyRefused("GitHub did not accept this key."), store.connect(github, key = " bad-key "))
        assertTrue(server.bodies.last().contains("\"key\":\"bad-key\""))
    }

    private fun signInServer(server: FakeThreadServer) {
        server.json("/api/app/apps/connect", """{"status":"authorization_required","sessionId":"mobile-s9","authorizationUrl":"https://notion.example/auth","accountId":"s9"}""")
        server.json("/api/app/apps/accounts", accounts())
    }

    private val notion = CatalogApp("notion", "Notion", "productivity", connect = ConnectKind.SIGN_IN)

    @Test
    fun aCancelledSignInConnectsNothing() = runTest {
        val server = FakeThreadServer(this)
        signInServer(server)
        val store = store(server, AppSignInMode.Sheet { null })
        assertEquals(ConnectOutcome.Cancelled, store.connect(notion))
        assertEquals(AppsNotice.SignInCancelled, store.state.value.notice)
        assertTrue(server.paths("/api/app/apps/connect/complete").isEmpty())
        assertNull(store.state.value.signingIn)
    }

    @Test
    fun aSignInLinkFromAnotherSessionIsIgnored() = runTest {
        val server = FakeThreadServer(this)
        signInServer(server)
        val store = store(server, AppSignInMode.Sheet { "nadi2://mcp-oauth?code=c1&state=mobile-other" })
        assertEquals(ConnectOutcome.Cancelled, store.connect(notion))
        assertTrue(server.paths("/api/app/apps/connect/complete").isEmpty())
    }

    @Test
    fun aSignInFromThePhoneIsFinishedWithItsCode() = runTest {
        val server = FakeThreadServer(this)
        signInServer(server)
        var opened: String? = null
        val store = store(server, AppSignInMode.Sheet { opened = it; "nadi2://mcp-oauth?code=c1&state=mobile-s9" })
        assertEquals(ConnectOutcome.Connected("s9"), store.connect(notion, botId = "b1", botOnly = true))
        assertEquals("https://notion.example/auth", opened)
        assertEquals("""{"sessionId":"mobile-s9","code":"c1","state":"mobile-s9"}""", server.bodies.last { it.contains("code") })
        assertEquals("""{"appId":"notion","botId":"b1","botOnly":true,"client":"mobile"}""", server.bodies.first())
    }

    @Test
    fun aSignInInTheComputersBrowserEndsWhenTheAccountIsConnected() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/connect", """{"status":"authorization_required","sessionId":"desktop-s9","authorizationUrl":"https://notion.example/auth","accountId":"s9"}""")
        var done = false
        server.routes["/api/app/apps/accounts"] = {
            respond(if (done) accounts(account("s9", allBots = true)) else accounts(), HttpStatusCode.OK, FakeThreadServer.JSON)
        }
        val store = store(server, AppSignInMode.Browser({ true }, checkEvery = 3.seconds))
        var outcome: ConnectOutcome? = null
        val job = launch { outcome = store.connect(notion) }
        advanceTimeBy(7.seconds)
        runCurrent()
        assertTrue(store.state.value.signingIn?.inBrowser == true)
        assertNull(outcome)
        assertTrue(server.bodies.first().contains("\"client\":\"desktop\""))

        done = true
        // The window came back to the front: read at once, not on the next tick.
        store.recheck()
        runCurrent()
        job.join()
        assertEquals(ConnectOutcome.Connected("s9"), outcome)
        assertNull(store.state.value.signingIn)
    }

    private val outlook = CatalogApp("outlook", "Outlook", "productivity", connect = ConnectKind.MICROSOFT, signInPath = "/apps/microsoft/connect")

    private fun microsoftServer(server: FakeThreadServer) {
        server.json(
            "/api/app/apps/microsoft/connect",
            """{"status":"authorization_required","accountId":"c1","authorizationUrl":"https://login.example/authorize","returnUrl":"nadi2://outlook","state":"ms1.s"}""",
        )
        server.json(
            "/api/app/apps/microsoft/complete",
            """{"id":"c1","appId":"outlook","name":"aina@example.test","status":"connected","toolCount":null,"allBots":true,"botIds":[],"keyHint":null,"kind":"microsoft","canManage":false,"organization":false}""",
        )
        server.json("/api/app/apps/accounts", accounts())
    }

    @Test
    fun aMicrosoftSignInFromThePhoneIsFinishedWithItsState() = runTest {
        val server = FakeThreadServer(this)
        microsoftServer(server)
        var opened: String? = null
        val store = store(server, AppSignInMode.Sheet { opened = it; "nadi2://outlook?state=ms1.s&code=c9" })
        assertEquals(ConnectOutcome.Connected("c1"), store.connect(outlook))
        assertEquals("https://login.example/authorize", opened)
        assertEquals("""{"appId":"outlook","client":"mobile"}""", server.bodies.first())
        assertEquals("""{"accountId":"c1","state":"ms1.s","code":"c9"}""", server.bodies.last { it.contains("code") })
        assertTrue(server.paths("/api/app/apps/connect").isEmpty())
    }

    @Test
    fun aMicrosoftLinkFromAnotherSignInOrAnotherAppIsIgnored() = runTest {
        for (link in listOf("nadi2://outlook?state=ms1.other&code=c9", "nadi2://microsoft?state=ms1.s&code=c9", "nadi2://outlook?state=ms1.s&error=access_denied")) {
            val server = FakeThreadServer(this)
            microsoftServer(server)
            assertEquals(ConnectOutcome.Cancelled, store(server, AppSignInMode.Sheet { link }).connect(outlook), link)
            assertTrue(server.paths("/api/app/apps/microsoft/complete").isEmpty(), link)
        }
    }

    @Test
    fun aMicrosoftSignInOnTheComputerOpensTheBrowserAndEndsWhenConnected() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/microsoft/connect", """{"status":"authorization_required","accountId":"c1","authorizationUrl":"https://web.example/start?ticket=t"}""")
        server.json("/api/app/apps/accounts", accounts(account("c1", appId = "outlook", allBots = true)))
        var opened: String? = null
        val store = store(server, AppSignInMode.Browser({ opened = it; true }, checkEvery = 3.seconds))
        assertEquals(ConnectOutcome.Connected("c1"), store.connect(outlook))
        assertEquals("https://web.example/start?ticket=t", opened)
        assertEquals("""{"appId":"outlook","client":"desktop"}""", server.bodies.first())
    }

    @Test
    fun logosAreReadOnceAndKeptByVersion() = runTest {
        val server = FakeThreadServer(this)
        server.routes["/api/app/apps/logos/notion"] = { respond(byteArrayOf(1, 2, 3), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/png")) }
        val logos = AppLogos(AppsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine)), MemoryFileCacheDisk())
        assertContentEquals(byteArrayOf(1, 2, 3), logos.bytes("/apps/logos/notion?v=abc"))
        assertContentEquals(byteArrayOf(1, 2, 3), logos.bytes("/apps/logos/notion?v=abc"))
        assertEquals(1, server.paths("/api/app/apps/logos/notion").size)
        assertEquals("applogo-notion-abc", AppLogos.logoKey("/apps/logos/notion?v=abc"))
    }

    private val figma = CatalogApp("figma", "Figma", "design", connect = ConnectKind.SIGN_IN)

    @Test
    fun anAppsOwnAddressIsSentWithIt() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/connect", """{"status":"already_connected","accountId":"s1"}""")
        server.json("/api/app/apps/accounts", accounts())
        val t3 = CatalogApp("t3-code", "T3 Code", "code", connect = ConnectKind.WEB, setup = AppSetup(AppSetup.ADDRESS, signIn = true))
        assertTrue(t3.asksAddress && t3.asksFirst && !t3.webOnly)
        assertEquals(ConnectOutcome.Connected("s1"), store(server).connect(t3, address = " https://pc.example/mcp "))
        assertTrue(server.bodies.any { it.contains("\"endpoint\":\"https://pc.example/mcp\"") })
    }

    @Test
    fun aSetupThisAppDoesNotKnowIsLeftToTheWeb() {
        assertTrue(CatalogApp("x", "X", "code", connect = ConnectKind.WEB).webOnly)
        assertTrue(CatalogApp("x", "X", "code", connect = ConnectKind.WEB, setup = AppSetup("something_new")).webOnly)
    }

    @Test
    fun aCloudAgentConnectsForItsBots() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/cloud-agents/connect", """{"id":"c1","appId":"cursor-cloud","name":"Personal","cloudAgent":true,"kind":"key"}""")
        server.json("/api/app/apps/accounts", accounts())
        val cursor = CatalogApp("cursor-cloud", "Cursor", "code", connect = ConnectKind.WEB, setup = AppSetup(AppSetup.CLOUD_AGENT))
        assertEquals(ConnectOutcome.Connected("c1"), store(server).connectCloudAgent(cursor, " crsr_1 ", " ", BotAccess(false, listOf("b1"))))
        assertTrue(server.bodies.any { it == """{"appId":"cursor-cloud","key":"crsr_1","allBots":false,"botIds":["b1"]}""" }, server.bodies.toString())
    }

    @Test
    fun aServiceThatMustKnowItsClientsLeavesTheAccountAskingForOne() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/connect", """{"message":"Add a client.","code":"MCP_OAUTH_CLIENT_REQUIRED","status":400}""", HttpStatusCode.BadRequest)
        server.json("/api/app/apps/accounts", """{"accounts":[${account("f1", "figma", status = "needs_client")}],"redirectUri":"https://nadi.example/cb"}""")
        val store = store(server)
        assertEquals(ConnectOutcome.NeedsClient("f1"), store.connect(figma))
        assertEquals("https://nadi.example/cb", store.state.value.redirectUri)

        server.json("/api/app/apps/accounts/f1/client", """{"status":"already_connected","accountId":"f1"}""")
        assertEquals(ConnectOutcome.Connected("f1"), store.saveClient(store.state.value.accounts.single(), " id-1 ", ""))
        assertTrue(server.bodies.any { it.startsWith("""{"clientId":"id-1","client":""") }, server.bodies.toString())
    }

    @Test
    fun anAddressIsCheckedAsTheWebDoes() {
        assertNull(addressProblem("https://pc.example.ts.net/mcp/"))
        assertNull(addressProblem("https://pc.example:8443/a/mcp?x=1"))
        assertEquals(AddressProblem.INVALID, addressProblem("pc.example/mcp"))
        assertEquals(AddressProblem.INVALID, addressProblem("https://"))
        assertEquals(AddressProblem.NOT_HTTPS, addressProblem("http://pc.example/mcp"))
        assertEquals(AddressProblem.CREDENTIALS, addressProblem("https://me:pw@pc.example/mcp"))
        assertEquals(AddressProblem.FRAGMENT, addressProblem("https://pc.example/mcp#top"))
        for (host in listOf("localhost", "127.0.0.1", "[::1]", "nas", "nas.local")) assertEquals(AddressProblem.LOCAL_HOST, addressProblem("https://$host/mcp"), host)
        assertEquals(AddressProblem.PATH, addressProblem("https://pc.example/"))
    }

    @Test
    fun turningABotOffWhileEveryBotHasItKeepsTheOthers() {
        val bots = listOf("b1", "b2", "b3")
        assertEquals(BotAccess(false, listOf("b1", "b3")), BotAccess().with("b2", false, bots))
        assertEquals(BotAccess(false, listOf("b1", "b2")), BotAccess(false, listOf("b1")).with("b2", true, bots))
        assertEquals(BotAccess(false, bots), BotAccess().every(false, bots))
    }

    private val wiki = ServerAccess(ServerTransport.STREAMABLE_HTTP, "https://wiki.example/mcp", secret = "t0")

    @Test
    fun aCustomServerIsAddedForEveryBot() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/servers", """{"id":"w1","name":"Wiki","status":"connected"}""")
        server.json("/api/app/apps/accounts", """{"accounts":[{"id":"w1","name":"Wiki","status":"connected"}]}""")
        assertEquals(ConnectOutcome.Connected("w1"), store(server).addServer(" Wiki ", wiki, signsIn = false, client = null))
        assertEquals("""{"name":"Wiki","transport":"streamable_http","endpoint":"https://wiki.example/mcp","secret":"t0"}""", server.bodies.single { it.isNotEmpty() })
    }

    @Test
    fun aServerWhoseSignInFailsStaysAddedAndSaysWhy() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/servers", """{"id":"w1","name":"Wiki","status":"needs_sign_in","kind":"sign_in"}""")
        server.json("/api/app/apps/accounts", """{"accounts":[{"id":"w1","name":"Wiki","status":"needs_sign_in","kind":"sign_in"}]}""")
        server.json("/api/app/apps/accounts/w1/sign-in", """{"message":"No sign-in there.","code":"BAD_REQUEST","status":400}""", HttpStatusCode.BadRequest)
        val store = store(server)
        assertEquals(ConnectOutcome.Connected("w1"), store.addServer("Wiki", wiki, signsIn = true, client = null))
        assertEquals(AppsNotice.Refused("No sign-in there."), store.state.value.notice)

        server.json("/api/app/apps/accounts/w1/sign-in", """{"message":"Add a client.","code":"MCP_OAUTH_CLIENT_REQUIRED","status":400}""", HttpStatusCode.BadRequest)
        assertEquals(ConnectOutcome.NeedsClient("w1"), store.addServer("Wiki", wiki, signsIn = true, client = null))
    }

    @Test
    fun aNewDescriptionAloneLeavesTheServersSettings() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/apps/accounts", """{"accounts":[{"id":"w1","name":"Wiki","editable":true}]}""")
        server.json("/api/app/apps/accounts/w1/rename", """{"id":"w1","name":"Wiki"}""")
        val store = store(server)
        store.readAccounts()
        store.saveServer("w1", null, "Wiki", "Specs")
        assertEquals("""{"name":"Wiki","description":"Specs"}""", server.bodies.last { it.isNotEmpty() })
        assertTrue(server.paths("/api/app/apps/servers/w1").isEmpty())
    }
}
