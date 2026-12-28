package com.nadi2.client.ui.apps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.apps.AccountStatus
import com.nadi2.client.data.apps.AppSignInMode
import com.nadi2.client.data.apps.AppsApi
import com.nadi2.client.data.apps.AppsStore
import com.nadi2.client.data.apps.BotAppState
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.cards.AppConnectCard
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.needsyou.needsYou
import com.nadi2.client.ui.theme.DesktopLightColors
import com.nadi2.client.ui.theme.LightColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.content.OutgoingContent
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AppsUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun app(id: String, name: String, category: String, connect: String = "sign_in", line: String = "$name things") =
        """{"id":"$id","name":"$name","category":"$category","line":"$line","about":"$name is where your team works.","abilities":["Read $name pages"],"keywords":[],"connect":"$connect","logo":null${if (connect == "key") ""","keyHelpUrl":"https://example.test/keys"""" else ""}}"""

    private val catalog = """{"categories":[{"id":"productivity","name":"Productivity"},{"id":"engineering","name":"Engineering"}],"apps":[""" +
        listOf(
            app("notion", "Notion", "productivity", line = "Docs, wikis and databases"),
            app("linear", "Linear", "productivity"),
            app("trello", "Trello", "productivity"),
            app("asana", "Asana", "productivity"),
            app("clickup", "ClickUp", "productivity"),
            app("github", "GitHub", "engineering", connect = "key"),
        ).joinToString(",") + "]}"

    private fun account(id: String, appId: String?, name: String = "Work", status: String = "connected", allBots: Boolean = true, bots: List<String> = emptyList(), kind: String = "sign_in", canManage: Boolean = true) =
        """{"id":"$id","appId":${appId?.let { "\"$it\"" } ?: "null"},"name":"$name","status":"$status","toolCount":14,"allBots":$allBots,"botIds":[${bots.joinToString(",") { "\"$it\"" }}],"keyHint":null,"kind":"$kind","canManage":$canManage,"organization":${!canManage}}"""

    /** A made-up App API with [accounts], and the requests it saw with their bodies. */
    private inner class Server(var accounts: List<String> = emptyList(), val refuseKey: Boolean = false, val catalog: String = this@AppsUiTest.catalog, val takesServers: Boolean = false) {
        val requests: MutableList<String> = CopyOnWriteArrayList()
        val api = AppsApi(
            AppApiTransport(
                Nadi2Config("https://example.test"), { "t" },
                engine = MockEngine { request ->
                    val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                    val path = request.url.encodedPath.removePrefix("/api/app")
                    requests += "${request.method.value} $path $body".trim()
                    when {
                        path == "/apps/catalog" -> respond(catalog, HttpStatusCode.OK, json)
                        path == "/apps/accounts" -> respond("""{"accounts":[${accounts.joinToString(",")}]${if (takesServers) ""","redirectUri":"https://nadi.example/cb"""" else ""}}""", HttpStatusCode.OK, json)
                        path.endsWith("/client") && request.method.value == "GET" ->
                            respond("""{"providerName":"Notion","createUrl":"https://notion.example/apps","secretRequired":true,"redirectUri":"https://nadi.example/cb","clientId":null}""", HttpStatusCode.OK, json)
                        path == "/apps/connect" && refuseKey -> respond(
                            """{"code":"KEY_REFUSED","status":400,"message":"GitHub did not accept this key."}""", HttpStatusCode.BadRequest, json,
                        )
                        path == "/skills/library" -> respond(library, HttpStatusCode.OK, json)
                        path.endsWith("/document") -> respond("""{"content":"---\nname: notes\n---\nDo this.","body":"Do this."}""", HttpStatusCode.OK, json)
                        path == "/skills/import/preview" -> respond(
                            """{"name":"pack","source":"https://github.com/o/r@abc","digest":"d1","skills":[{"name":"menus","description":"Writes menus","files":2}],"notAdded":["1 hook"]}""", HttpStatusCode.OK, json,
                        )
                        path == "/skills/s1/bots" -> respond("""{"botIds":["b1"]}""", HttpStatusCode.OK, json)
                        path == "/skills" -> respond("""{"code":"BAD_REQUEST","status":400,"message":"SKILL.md needs a description."}""", HttpStatusCode.BadRequest, json)
                        path == "/apps/servers/test" -> respond("""{"status":"ok","tools":["search","read","write","list"]}""", HttpStatusCode.OK, json)
                        path == "/apps/servers/s3" && request.method.value == "GET" ->
                            respond("""{"id":"s3","name":"Company wiki","endpoint":"https://wiki.example/mcp","headerKeys":["X-Team"],"hasSecret":true,"revision":3}""", HttpStatusCode.OK, json)
                        path.startsWith("/apps/servers") -> respond(account("s3", null, name = "Company wiki"), HttpStatusCode.OK, json)
                        path.endsWith("/bots") -> respond(account("s1", "notion", allBots = false, bots = listOf("b2")), HttpStatusCode.OK, json)
                        path.endsWith("/remove") -> {
                            accounts = emptyList()
                            respond("""{"ok":true}""", HttpStatusCode.OK, json)
                        }
                        else -> respond("""{"status":"already_connected"}""", HttpStatusCode.OK, json)
                    }
                },
            ),
        )
    }

    private val library = """{"skills":[{"id":"s1","name":"notes","description":"Takes notes","kind":"yours","editable":true,"removable":true,"removesAlso":["minutes"],"everySpace":true,"botIds":["b1","b2"]},
        {"id":"s2","name":"pdf","kind":"curated","category":"Documents","line":"Read PDFs","botIds":[]}],
        "ready":[{"name":"pdf","category":"Documents","line":"Read PDFs","skillId":"s2"},{"name":"slides","category":"Documents","line":"Make slides"}],"taught":[{"id":"t1","name":"Post the menu","botId":"b1","botName":"Nadi"}]}"""

    private val bots = listOf(bot("b1", "Nadi"), bot("b2", "Writer"))

    private fun bot(id: String, name: String) = ChatRow(id, ChatRow.Kind.BOT, name, "", null, "#F97316", emptyList(), pinned = false, unread = false)

    private fun ComposeUiTest.show(server: Server, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, content: @androidx.compose.runtime.Composable (AppsViewModel) -> Unit = { AppConnectPage(it, bots) }): AppsViewModel {
        val model = AppsViewModel(AppsStore(server.api, AppSignInMode.Browser({ true })), scope)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                val menus = remember { MenuHost() }
                CompositionLocalProvider(LocalMenuHost provides menus) {
                    Box(Modifier.size(if (form == Nadi2FormFactor.DESKTOP) 1280.dp else 400.dp, 860.dp)) {
                        content(model)
                        MenuLayer(menus)
                    }
                }
            }
        }
        return model
    }

    @Test
    fun theCatalogShowsEachCategorysFirstRowAndSeeAllShowsTheRest() = runComposeUiTest {
        show(Server(listOf(account("s1", "notion"), account("s2", "github", status = "not_working", kind = "key"))))
        waitUntilExactlyOneExists(hasText("Engineering"), timeoutMillis = 10_000)
        onNodeWithText("Connect the apps your bots use. You sign in on the app's own page, then choose which bots can use it.").assertExists()
        onNode(hasText("Notion") and hasStateDescription("Connected")).assertExists()
        onNode(hasText("GitHub") and hasStateDescription("Needs you")).assertExists()
        // Four columns at this width: the fifth app waits for See all.
        onNodeWithText("ClickUp").assertDoesNotExist()
        onAllNodesWithText("See all")[0].performClick()
        waitUntilExactlyOneExists(hasText("ClickUp"))
        onNodeWithText("5 apps").assertExists()
    }

    @Test
    fun aSearchWithNoMatchSaysToAskTheBot() = runComposeUiTest {
        show(Server())
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        onNode(hasSetTextAction()).performTextInput("gmial")
        waitUntilExactlyOneExists(hasText("No app matches “gmial”"))
        onNodeWithText("Check the spelling, or ask your bot in a chat. It can find and connect apps that are not listed here.").assertExists()
    }

    @Test
    fun anAppNotConnectedSaysHowItSignsIn() = runComposeUiTest {
        show(Server())
        waitUntilExactlyOneExists(hasText("Linear"), timeoutMillis = 10_000)
        onNodeWithText("Linear").performClick()
        waitUntilExactlyOneExists(hasText("You sign in on Linear's own page. Nadi Bot never sees your password."))
        onNodeWithText("Connect").assertExists()
        onNodeWithText("What bots can do").assertExists()
        onNodeWithText("Read Linear pages").assertExists()
    }

    @Test
    fun aConnectedAppShowsItsAccountAndDisconnectAsks() = runComposeUiTest {
        val server = Server(listOf(account("s1", "notion")))
        show(server)
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        onNodeWithText("Notion").performClick()
        waitUntilExactlyOneExists(hasText("Connected, 14 tools"))
        onNodeWithText("Add another account").assertExists()
        onNodeWithText("All bots").assertExists()
        onNodeWithContentDescription("More for Notion, Work").performClick()
        onNodeWithText("Check connection").assertExists()
        onNodeWithText("Disconnect").performClick()
        waitUntilExactlyOneExists(hasText("Disconnect Notion (Work)?"))
        onNodeWithText("Disconnect").performClick()
        waitUntil(timeoutMillis = 5_000) { server.requests.any { it.startsWith("POST /apps/accounts/s1/remove") } }
        waitUntilExactlyOneExists(hasText("Connect"))
    }

    @Test
    fun anAccountThatNeedsThePersonHasTheRedOfTheList() {
        for (form in Nadi2FormFactor.entries) for (status in AccountStatus.entries) runComposeUiTest {
            setContent { Nadi2Theme(darkTheme = false, formFactor = form) { Box(Modifier.testTag("line")) { AccountStatusLine(status, null) } } }
            waitForIdle()
            val colors = if (form == Nadi2FormFactor.DESKTOP) DesktopLightColors else LightColors
            val pixels = onNodeWithTag("line").captureToImage().toPixelMap()
            fun has(color: Color) = (0 until pixels.height).any { y -> (0 until pixels.width).any { x -> pixels[x, y] == color } }
            assertEquals(status != AccountStatus.CONNECTED && status != AccountStatus.DISABLED, has(colors.needsYou), "$status $form")
            assertFalse(has(colors.warning), "$status $form")
        }
    }

    @Test
    fun anAccountThatDoesNotWorkHasTheHandOnItsPage() = runComposeUiTest {
        // The icon before the words: the same one for both.
        fun icon(status: AccountStatus) = onNodeWithTag(status.name).captureToImage().toPixelMap().let { p -> (0 until p.height).map { y -> (0 until 13).map { x -> p[x, y] } } }
        val both = listOf(AccountStatus.NEEDS_SIGN_IN, AccountStatus.NOT_WORKING)
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { Column { for (status in both) Box(Modifier.testTag(status.name)) { AccountStatusLine(status, null) } } } }
        waitForIdle()
        onNodeWithText("Not working").assertExists()
        assertTrue(icon(both[0]).flatten().distinct().size > 1, "an icon is there")
        assertEquals(icon(both[0]), icon(both[1]))
    }

    @Test
    fun anAccountThatNeedsSignInSaysWhy() = runComposeUiTest {
        show(Server(listOf(account("s1", "notion", status = "needs_sign_in"))))
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        onNodeWithText("Notion").performClick()
        waitUntilExactlyOneExists(hasText("Notion asked for a new sign-in, so bots cannot use the Work account until you sign in again."))
        onNodeWithText("Sign in").assertExists()
    }

    @Test
    fun anOrganizationsAccountCannotBeChanged() = runComposeUiTest {
        show(Server(listOf(account("s1", "notion", canManage = false))))
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        onNodeWithText("Notion").performClick()
        waitUntilExactlyOneExists(hasText("Managed by your organization."))
        onNodeWithContentDescription("More for Notion, Work").performClick()
        onNodeWithText("Check connection").assertExists()
        onNodeWithText("Disconnect").assertDoesNotExist()
    }

    @Test
    fun aRefusedKeyShowsTheAppsSentenceUnderTheField() = runComposeUiTest {
        val server = Server(refuseKey = true)
        show(server)
        waitUntilExactlyOneExists(hasText("GitHub"), timeoutMillis = 10_000)
        onNodeWithText("GitHub").performClick()
        waitUntilExactlyOneExists(hasText("Connect"))
        onNodeWithText("Connect").performClick()
        waitUntilExactlyOneExists(hasText("Get a GitHub API key"))
        onNode(hasContentDescription("API key") and hasSetTextAction()).performTextInput("ghp_wrong")
        onAllNodesWithText("Connect").fetchSemanticsNodes().size.let { assertTrue(it >= 1) }
        onNodeWithText("Connect").performClick()
        waitUntilExactlyOneExists(hasText("GitHub did not accept this key. Check that you copied all of it."), timeoutMillis = 5_000)
        // Esc leaves the key field, and the next Esc closes the app.
        onNode(hasContentDescription("API key") and hasSetTextAction()).performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        onRoot().performKeyInput { pressKey(Key.Escape) }
        waitUntilDoesNotExist(hasText("Get a GitHub API key"))
    }

    @Test
    fun nothingConnectedOffersToBrowse() = runComposeUiTest {
        val model = show(Server())
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        model.showTab(AppsTab.CONNECTED)
        waitUntilExactlyOneExists(hasText("Nothing connected yet"))
        onNodeWithText("Browse apps").performClick()
        waitUntilExactlyOneExists(hasText("Notion"))
    }

    private val withOutlook = catalog.removeSuffix("]}") + "," + app("outlook", "Outlook", "productivity", connect = "microsoft") + "]}"

    @Test
    fun outlookSaysItSignsInWithMicrosoft() = runComposeUiTest {
        show(Server(catalog = withOutlook))
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        onNode(hasSetTextAction()).performTextInput("outlook")
        waitUntilExactlyOneExists(hasText("Outlook"))
        onNodeWithText("Outlook").performClick()
        waitUntilExactlyOneExists(hasText("You sign in with your Microsoft account on Microsoft's own page. Nadi Bot never sees your password."))
        onNodeWithText("Connect").assertExists()
    }

    @Test
    fun aMicrosoftAccountIsARowOfItsAppThatOnlySignsInAgainHere() = runComposeUiTest {
        val outlook = account("c1", "outlook", name = "aina@example.test", kind = "microsoft", canManage = false)
        val model = show(Server(listOf(outlook), catalog = withOutlook))
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        model.showTab(AppsTab.CONNECTED)
        waitUntilExactlyOneExists(hasText("1 app, 1 account"))
        onNodeWithText("aina@example.test").assertExists()
        onNodeWithText("Custom servers are added and edited in the web app. Here you can choose their bots or disconnect them.").assertDoesNotExist()
        onNodeWithText("Outlook").performClick()
        waitUntilExactlyOneExists(hasText("Add another account"))
        onNodeWithText("Managed by your organization.").assertDoesNotExist()
        onNodeWithContentDescription("More for Outlook, aina@example.test").assertDoesNotExist()
    }

    @Test
    fun theConnectedTableHasARowPerAccountAndTheCustomServers() = runComposeUiTest {
        val model = show(Server(listOf(account("s1", "notion"), account("s2", "notion", name = "Personal", allBots = false, bots = listOf("b2")), account("s3", null, name = "Company wiki"))))
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        model.showTab(AppsTab.CONNECTED)
        waitUntilExactlyOneExists(hasText("1 app, 2 accounts"))
        onNodeWithText("Writer").assertExists()
        onNodeWithText("Company wiki").assertExists()
        onNodeWithText("Custom servers are added and edited in the web app. Here you can choose their bots or disconnect them.").assertExists()
    }

    @Test
    fun aPhoneShowsTheCatalogAsGroupedRows() = runComposeUiTest {
        show(Server(listOf(account("s1", "notion"))), Nadi2FormFactor.TOUCH) { PhoneAppConnectPage(it, bots, onBack = {}) }
        waitUntilExactlyOneExists(hasText("Productivity"), timeoutMillis = 10_000)
        onNodeWithText("Docs, wikis and databases").assertExists()
        onAllNodesWithText("See all").fetchSemanticsNodes().size.let { assertEquals(2, it) }
    }

    @Test
    fun aPhonesAppPageShowsWhoCanUseTheAccount() = runComposeUiTest {
        val model = show(Server(listOf(account("s1", "notion"))), Nadi2FormFactor.TOUCH) { PhoneAppPage(it, "notion", bots, onBack = {}) }
        model.refresh()
        waitUntilExactlyOneExists(hasText("Bots that can use it"), timeoutMillis = 10_000)
        onNodeWithText("All bots").assertExists()
        onNodeWithText("Add another account").assertExists()
    }

    @Test
    fun turningOffAnAllBotsAppForOneBotKeepsItForTheOthers() = runComposeUiTest {
        val server = Server(listOf(account("s1", "notion")))
        show(server, Nadi2FormFactor.TOUCH) { BotAppsContent(it, "b1", "Nadi", bots, onConnectAnother = {}) }
        waitUntilExactlyOneExists(hasText("On for all bots"), timeoutMillis = 10_000)
        onNodeWithText("Turning off an app that is on for all bots keeps it on for your other bots.").assertExists()
        onNode(androidx.compose.ui.test.isToggleable()).performClick()
        waitUntil(timeoutMillis = 5_000) { server.requests.any { it.startsWith("POST /apps/accounts/s1/bots") } }
        assertTrue(server.requests.any { it == """POST /apps/accounts/s1/bots {"allBots":false,"botIds":["b2"]}""" }, server.requests.toString())
    }

    @Test
    fun theBotProfilesAppsRowCountsAndOpensTheBotsApps() = runComposeUiTest {
        var opened = 0
        show(Server(listOf(account("s1", "notion"), account("s2", "linear", allBots = false, bots = listOf("b2"))))) {
            BotAppsSection(it, "b1", "Nadi", label = { text -> androidx.compose.material3.Text(text) }) { opened++ }
        }
        waitUntilExactlyOneExists(hasText("1"), timeoutMillis = 10_000)
        onNodeWithText("Apps Nadi can use").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun theChatCardShowsConnectUseInTheBotOrConnected() = runComposeUiTest {
        val card = MessagePart.AppConnect("Linear", "Issues, projects and cycles", appId = "linear")
        var used = 0
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                androidx.compose.foundation.layout.Column {
                    AppConnectCard(card, onConnect = {}, state = BotAppState.CONNECT)
                    AppConnectCard(card, onConnect = {}, state = BotAppState.USE_IN_BOT, botName = "Nadi", onUseInBot = { used++ })
                    AppConnectCard(card, onConnect = {}, state = BotAppState.CONNECTED)
                }
            }
        }
        onNodeWithText("Connect").assertExists()
        onNodeWithText("Connected").assertExists()
        onNodeWithText("Use in Nadi").performClick()
        assertEquals(1, used)
    }

    private fun withApp(id: String, name: String, setup: String) = catalog.removeSuffix("]}") + "," + app(id, name, "engineering", connect = "web").removeSuffix("}") + ""","setup":$setup}]}"""

    @Test
    fun anAppOnAPersonsOwnServerAsksForItsAddress() = runComposeUiTest {
        val server = Server(catalog = withApp("t3-code", "T3 Code", """{"kind":"address","signIn":true,"steps":["Open T3 Code."]}"""))
        show(server)
        waitUntilExactlyOneExists(hasText("T3 Code"), timeoutMillis = 10_000)
        onNodeWithText("T3 Code").performClick()
        waitUntilExactlyOneExists(hasText("Connect"), timeoutMillis = 10_000)
        onNodeWithText("Connect").performClick()
        waitUntilExactlyOneExists(hasText("Open T3 Code."), timeoutMillis = 10_000)
        onNode(hasContentDescription("MCP URL") and hasSetTextAction()).performTextInput("http://pc.example/mcp")
        waitUntilExactlyOneExists(hasText("Use an https:// URL."), timeoutMillis = 10_000)
        onNode(hasContentDescription("MCP URL") and hasSetTextAction()).performTextReplacement("https://pc.example/mcp")
        waitUntilDoesNotExist(hasText("Use an https:// URL."), timeoutMillis = 10_000)
        onNodeWithText("Connect").performClick()
        waitUntil(timeoutMillis = 5_000) { server.requests.any { it.startsWith("POST /apps/connect") && "https://pc.example/mcp" in it } }
    }

    @Test
    fun anAppThatIsOnlyForTheWebSaysSo() = runComposeUiTest {
        show(Server(catalog = withApp("other", "Other", """{"kind":"something_new"}""")))
        waitUntilExactlyOneExists(hasText("Other"), timeoutMillis = 10_000)
        onNodeWithText("Other").performClick()
        waitUntilExactlyOneExists(hasText("Other is connected in the web app, as it needs more than a sign-in."), timeoutMillis = 10_000)
        onNodeWithText("Connect").assertDoesNotExist()
    }

    @Test
    fun anAccountThatNeedsAClientTakesOneHere() = runComposeUiTest {
        val server = Server(listOf(account("s1", "notion", status = "needs_client")), takesServers = true)
        show(server)
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        onNodeWithText("Notion").performClick()
        waitUntilExactlyOneExists(hasText("Notion asks you to register an OAuth client before you can sign in."), timeoutMillis = 10_000)
        onNodeWithText("Sign in").performClick()
        waitUntilExactlyOneExists(hasText("https://nadi.example/cb"), timeoutMillis = 5_000)
        onNode(hasContentDescription("Client ID") and hasSetTextAction()).performTextInput("id-1")
        onNode(hasContentDescription("Client secret") and hasSetTextAction()).performTextInput("made-up")
        onNodeWithText("Save and sign in").performClick()
        waitUntil(timeoutMillis = 5_000) { server.requests.any { it.startsWith("""POST /apps/accounts/s1/client {"clientId":"id-1","clientSecret":"made-up"""") } }
    }

    @Test
    fun anOlderServerTakesAClientOnTheWeb() = runComposeUiTest {
        show(Server(listOf(account("s1", "notion", status = "needs_client"))))
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        onNodeWithText("Notion").performClick()
        waitUntilExactlyOneExists(hasText("This account needs a change in the web app before bots can use it."), timeoutMillis = 10_000)
    }

    @Test
    fun aCustomServerIsTestedAndSaved() = runComposeUiTest {
        val server = Server(takesServers = true)
        show(server)
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        onNodeWithText("Add custom").performClick()
        waitUntilExactlyOneExists(hasText("Custom MCP server"), timeoutMillis = 10_000)
        onNodeWithText("Custom MCP server").performClick()
        waitUntilExactlyOneExists(hasText("Connect a custom MCP server"), timeoutMillis = 10_000)
        onNode(hasContentDescription("Name") and hasSetTextAction()).performTextInput("Company wiki")
        onNode(hasContentDescription("Server URL") and hasSetTextAction()).performTextInput("https://wiki.example/mcp")
        onNodeWithText("Test connection").performClick()
        waitUntilExactlyOneExists(hasText("Connected, 4 tools found"), timeoutMillis = 5_000)
        onNodeWithText("search, read, write +1 more").assertExists()
        // A change after the test says nothing of the new settings yet.
        onNode(hasContentDescription("Server URL") and hasSetTextAction()).performTextReplacement("https://wiki.example/v2/mcp")
        waitUntilDoesNotExist(hasText("Connected, 4 tools found"), timeoutMillis = 10_000)
        server.accounts = listOf(account("s3", null, name = "Company wiki"))
        onNodeWithText("Save").performClick()
        waitUntil(timeoutMillis = 5_000) { server.requests.any { it == """POST /apps/servers {"name":"Company wiki","transport":"streamable_http","endpoint":"https://wiki.example/v2/mcp"}""" } }
        waitUntilDoesNotExist(hasText("Connect a custom MCP server"), timeoutMillis = 10_000)
    }

    @Test
    fun aCustomServersSettingsAreEditedWithTheRevisionTheyWereReadAt() = runComposeUiTest {
        val server = Server(listOf(account("s3", null, name = "Company wiki").removeSuffix("}") + ""","editable":true}"""), takesServers = true)
        val model = show(server)
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        model.showTab(AppsTab.CONNECTED)
        waitUntilExactlyOneExists(hasText("Custom server"), timeoutMillis = 10_000)
        onNodeWithText("Company wiki").performClick()
        onNodeWithContentDescription("More for Company wiki, Company wiki").performClick()
        onNodeWithText("Edit").performClick()
        waitUntilExactlyOneExists(hasText("Advanced"), timeoutMillis = 5_000)
        onNodeWithText("Advanced").performClick()
        onNode(hasContentDescription("Header name") and hasSetTextAction()).performTextReplacement("X-Squad")
        waitUntilExactlyOneExists(hasText("Enter a value for the renamed header."), timeoutMillis = 10_000)
        onNode(hasContentDescription("Header name") and hasSetTextAction()).performTextReplacement("X-Team")
        onNode(hasContentDescription("Server URL") and hasSetTextAction()).performTextReplacement("https://wiki.example/v2/mcp")
        onNodeWithText("Save").performScrollTo().performClick()
        val saved = """POST /apps/servers/s3 {"expectedRevision":3,"name":"Company wiki","transport":"streamable_http","endpoint":"https://wiki.example/v2/mcp","token":"","headerName":"X-Team","headerValue":"","""
        waitUntil(timeoutMillis = 5_000) { server.requests.any { it.startsWith(saved) } }
    }

    private fun ComposeUiTest.showSkills(server: Server) = show(server).also { model ->
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        model.showTab(AppsTab.SKILLS)
        waitUntilExactlyOneExists(hasText("Your skills"), timeoutMillis = 10_000)
    }

    @Test
    fun theSkillsTabHasThePersonsOwnAndTheReadyMadeOnes() = runComposeUiTest {
        showSkills(Server(takesServers = true))
        onNodeWithText("Taught to Nadi").assertExists()
        // One that is added shows once, with its check.
        onNode(hasText("pdf") and hasStateDescription("Connected")).assertExists()
        onNode(hasSetTextAction()).performTextInput("slid")
        waitUntilDoesNotExist(hasText("notes"), timeoutMillis = 10_000)
        onNodeWithText("slides").assertExists()
    }

    @Test
    fun aSkillIsTurnedOffForOneBotAndRemovedWithWhatCameWithIt() = runComposeUiTest {
        val server = Server(takesServers = true)
        showSkills(server)
        onNodeWithText("notes").performClick()
        waitUntilExactlyOneExists(hasText("Do this."), timeoutMillis = 10_000)
        onNode(androidx.compose.ui.test.isToggleable()).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(androidx.compose.ui.test.isToggleable()).fetchSemanticsNodes().size == 1 || server.requests.any { it.startsWith("POST /skills/s1/bots") } }
        onNodeWithText("Remove skill").performScrollTo().performClick()
        waitUntilExactlyOneExists(hasText("Remove notes from every space?"), timeoutMillis = 10_000)
        onNodeWithText("This also removes minutes, added with it.").assertExists()
        onNodeWithText("Remove").performClick()
        waitUntil(timeoutMillis = 5_000) { "POST /skills/s1/remove {}" in server.requests }
    }

    @Test
    fun aGitHubRepoIsShownBeforeItIsAdded() = runComposeUiTest {
        val server = Server(takesServers = true)
        val model = showSkills(server)
        model.add(AddCustom.SKILL_FROM_GITHUB)
        waitUntilExactlyOneExists(hasText("Import from GitHub"), timeoutMillis = 10_000)
        onNode(hasContentDescription("GitHub repo or folder") and hasSetTextAction()).performTextInput("github.com/o/r")
        onNodeWithText("Preview").performClick()
        waitUntilExactlyOneExists(hasText("Not added: 1 hook"), timeoutMillis = 10_000)
        onNodeWithText("Writes menus\n2 files").assertExists()
        onNodeWithText("Add").performClick()
        waitUntil(timeoutMillis = 5_000) { """POST /skills/import {"source":"https://github.com/o/r@abc","digest":"d1"}""" in server.requests }
    }

    @Test
    fun aSkillTheServerCannotReadSaysWhyAndStaysOpen() = runComposeUiTest {
        val model = showSkills(Server(takesServers = true))
        model.add(AddCustom.SKILL)
        waitUntilExactlyOneExists(hasText("New skill"), timeoutMillis = 10_000)
        onNodeWithText("Save").performClick()
        waitUntilExactlyOneExists(hasText("SKILL.md needs a description."), timeoutMillis = 10_000)
        onNodeWithText("New skill").assertExists()
    }

    @Test
    fun anOlderServerHasNoSkillsTab() = runComposeUiTest {
        show(Server())
        waitUntilExactlyOneExists(hasText("Notion"), timeoutMillis = 10_000)
        onNodeWithText("Skills").assertDoesNotExist()
        onNodeWithText("Add custom").assertDoesNotExist()
    }
}
