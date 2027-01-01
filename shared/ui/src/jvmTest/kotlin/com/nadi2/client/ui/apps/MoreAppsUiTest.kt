package com.nadi2.client.ui.apps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.apps.AppSignInMode
import com.nadi2.client.data.apps.AppsApi
import com.nadi2.client.data.apps.AppsStore
import com.nadi2.client.data.apps.LoopbackReturn
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import javax.swing.SwingUtilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The apps beyond the catalog and the chat apps, in Plugins. */
@OptIn(ExperimentalTestApi::class)
class MoreAppsUiTest {
    /** On the window's thread, as in the app. From another one a list could change while it is being laid out. */
    private val scope = CoroutineScope(SupervisorJob() + Executor { SwingUtilities.invokeLater(it) }.asCoroutineDispatcher())

    @AfterTest
    fun stop() = scope.cancel()

    private val wait = 10_000L

    private inner class Server(
        val older: Boolean = false,
        val organization: String? = null,
        @Volatile var accounts: List<String> = emptyList(),
        @Volatile var links: List<String> = emptyList(),
        @Volatile var workspaces: List<String> = emptyList(),
        val total: Int = 3,
    ) {
        val requests: MutableList<String> = CopyOnWriteArrayList()
        val opened: MutableList<String> = CopyOnWriteArrayList()
        private val json = headersOf(HttpHeaders.ContentType, "application/json")

        private fun app(slug: String, name: String) =
            """{"id":"composio:$slug","name":"$name","logo":null,"connected":${accounts.any { "composio:$slug" in it }},"noAuth":false,"chatApp":${slug == "slack"}}"""

        private fun list(query: String, cursor: Int): String {
            val all = listOf("airtable" to "Airtable", "discord" to "Discord", "slack" to "Slack") + (4..total).map { "app$it" to "App number $it" }
            val found = all.filter { query.lowercase() in it.second.lowercase() }
            val page = found.drop(cursor).take(60)
            val next = (cursor + 60).takeIf { it < found.size }
            return """{"apps":[${page.joinToString(",") { app(it.first, it.second) }}],"total":${found.size},"nextCursor":$next}"""
        }

        private fun channels() = """{"channels":[
            {"provider":"slack","name":"Slack","logo":null,"linked":${workspaces.isNotEmpty()},"connect":"workspace","directMessages":false},
            {"provider":"telegram","name":"Telegram","logo":null,"linked":${links.isNotEmpty()},"connect":"code","directMessages":false}],
            "workspaces":[${workspaces.joinToString(",")}],"links":[${links.joinToString(",")}],
            "linkableBots":[{"id":"b1","name":"Nadi"},{"id":"b2","name":"Writer"}],"workspaceBots":[{"id":"b1","name":"Nadi"},{"id":"b2","name":"Writer"}]}"""

        val api = AppsApi(
            AppApiTransport(
                Nadi2Config("https://example.test"), { "t" },
                engine = MockEngine { request ->
                    val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                    val path = request.url.encodedPath.removePrefix("/api/app").replace("%3A", ":")
                    requests += "${request.method.value} $path $body".trim()
                    val answer = when {
                        path == "/apps/catalog" -> CATALOG
                        path == "/apps/accounts" -> """{"accounts":[]}"""
                        older -> null
                        path == "/apps/more" -> list(request.url.parameters["query"].orEmpty(), request.url.parameters["cursor"]?.toInt() ?: 0)
                        path == "/apps/more/accounts" ->
                            """{"accounts":[${accounts.joinToString(",")}],"apps":[${if (accounts.isEmpty()) "" else app("slack", "Slack")}],"organization":${organization?.let { "\"$it\"" }}}"""
                        path.endsWith("/tools") -> """{"tools":[{"name":"Send a message"},{"name":"List channels"}]}"""
                        path == "/apps/more/connect" || path == "/apps/more/connect-organization" -> """{"status":"authorization_required","accountId":"c1","authorizationUrl":"https://sign-in.example/slack"}"""
                        path == "/apps/more/complete" -> """{"status":"${if (accounts.isEmpty()) "pending" else "connected"}"}"""
                        path.startsWith("/apps/more/accounts/") && path.endsWith("/remove") -> {
                            accounts = emptyList()
                            """{"ok":true}"""
                        }
                        path == "/channels" -> channels()
                        path == "/channels/link" -> """{"code":"K7QM-4XPD","expiresAt":"2099-01-01T00:00:00Z","shared":true,"address":"@example_bot","url":"https://t.me/example_bot?start=K7QM-4XPD"}"""
                        path == "/channels/slack/install" -> """{"url":"https://slack.example/install","state":"s1"}"""
                        path == "/channels/slack/install/complete" -> {
                            workspaces = listOf(WORKSPACE)
                            """{"ok":true}"""
                        }
                        path.startsWith("/channels/links/") && path.endsWith("/remove") -> {
                            links = emptyList()
                            """{"ok":true}"""
                        }
                        path.startsWith("/channels/links/") && path.endsWith("/bot") -> {
                            links = listOf(link("b1", "Nadi"))
                            """{"ok":true}"""
                        }
                        else -> null
                    }
                    if (answer != null) respond(answer, HttpStatusCode.OK, json) else respond("""{"message":"Not found","code":"NOT_FOUND","status":404}""", HttpStatusCode.NotFound, json)
                },
            ),
        )
    }

    private val bots = listOf(bot("b1", "Nadi"), bot("b2", "Writer"))

    private fun bot(id: String, name: String) = ChatRow(id, ChatRow.Kind.BOT, name, "", null, "#F97316", emptyList(), pinned = false, unread = false)

    private fun ComposeUiTest.show(
        server: Server,
        form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP,
        loopback: LoopbackReturn? = null,
        fontScale: Float = 1f,
        content: @Composable (AppsViewModel) -> Unit = { if (form == Nadi2FormFactor.DESKTOP) AppConnectPage(it, bots) else Phone(it) },
    ): AppsViewModel {
        val open = { url: String -> server.opened.add(url) }
        val model = AppsViewModel(AppsStore(server.api, AppSignInMode.Browser(open)), scope, ConnectPages(open, loopback))
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                val menus = remember { MenuHost() }
                CompositionLocalProvider(LocalMenuHost provides menus, LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    Box(Modifier.size(if (form == Nadi2FormFactor.DESKTOP) 1280.dp else 390.dp, 860.dp)) {
                        content(model)
                        MenuLayer(menus)
                    }
                }
            }
        }
        return model
    }

    @Composable
    private fun Phone(model: AppsViewModel) {
        val open = model.open.collectAsState().value
        if (open == null) PhoneAppConnectPage(model, bots, onBack = {}) else PhoneAppPage(model, open, bots, onBack = model::back)
    }

    @Test
    fun anOlderServerHasNoMoreAppsAndNoChatApps() = runComposeUiTest {
        show(Server(older = true))
        waitUntilExactlyOneExists(hasText("Notion"), wait)
        waitForIdle()
        onNodeWithText("More apps").assertDoesNotExist()
        onNodeWithText("Telegram").assertDoesNotExist()
        onNodeWithText("Connect the apps your bots use. You sign in on the app's own page, then choose which bots can use it.").assertExists()
    }

    @Test
    fun aSearchHasTheChatAppAndTheAppOfTheSameName() = runComposeUiTest {
        show(Server())
        waitUntilExactlyOneExists(hasText("More apps"), wait)
        onNodeWithText("Connect the apps your bots use. You sign in on the app's own page.").assertExists()
        onNode(hasSetTextAction()).performTextInput("Slack")
        waitUntilExactlyOneExists(hasText("App"), wait)
        onNodeWithText("Channel").assertExists()
        onNodeWithText("Message your bots from Slack").assertExists()
        onNodeWithText("Discord").assertDoesNotExist()
    }

    @Test
    fun theMoreAppsTabReadsTheNextAppsAsItScrolls() = runComposeUiTest {
        val server = Server(total = 90)
        show(server, Nadi2FormFactor.TOUCH)
        waitUntilExactlyOneExists(hasText("More apps"), wait)
        onNodeWithText("More apps").performScrollTo().performClick()
        waitUntilExactlyOneExists(hasText("Airtable"), wait)
        assertTrue(server.requests.count { it == "GET /apps/more" } == 1)
        onNode(hasScrollToIndexAction()).performScrollToIndex(60)
        // The first of the next apps: the list has them only after the request was counted.
        waitUntilExactlyOneExists(hasText("App number 61"), wait)
        assertEquals(2, server.requests.count { it == "GET /apps/more" })
        onNode(hasScrollToIndexAction()).performScrollToIndex(89)
        waitUntilExactlyOneExists(hasText("App number 90"), wait)
    }

    @Test
    fun anAppIsConnectedForEveryBotAndDisconnected() = runComposeUiTest {
        val server = Server()
        show(server, Nadi2FormFactor.TOUCH)
        waitUntilExactlyOneExists(hasText("More apps"), wait)
        onNodeWithText("More apps").performScrollTo().performClick()
        waitUntilExactlyOneExists(hasText("Slack"), wait)
        onNodeWithText("Slack").performClick()
        waitUntilExactlyOneExists(hasText("Connect"), wait)
        onNodeWithText("Connect").performClick()
        waitUntil(timeoutMillis = wait) { server.opened.isNotEmpty() }
        assertEquals("https://sign-in.example/slack", server.opened.single())
        waitUntilExactlyOneExists(hasText("Cancel"), wait)
        server.accounts = listOf(ACCOUNT)
        waitUntilExactlyOneExists(hasText("Add another account"), wait)
        waitUntilExactlyOneExists(hasText("Connected, 2 tools"), wait)
        onNodeWithText("Tools").performClick()
        onNodeWithText("Send a message\nList channels").assertExists()
        // There is no choice of bots: the account is for all of them.
        onNodeWithText("Writer").assertDoesNotExist()
        onNodeWithContentDescription("More for Slack, Aina", substring = true).performClick()
        onNodeWithText("Disconnect").performClick()
        waitUntilAtLeastOneExists(hasText("Disconnect Slack", substring = true), wait)
        onAllNodesWithText("Disconnect").let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        waitUntilExactlyOneExists(hasText("Connect"), wait)
        assertTrue(server.requests.any { it.startsWith("POST /apps/more/accounts/c1/remove") })
    }

    @Test
    fun onlyAnOrganizationsOwnerOrAdminChoosesWhoAnAccountIsFor() = runComposeUiTest {
        val server = Server(organization = "Example Bakery")
        val model = show(server)
        waitUntilExactlyOneExists(hasText("More apps"), wait)
        model.showTab(AppsTab.MORE)
        waitUntilExactlyOneExists(hasText("Slack"), wait)
        onNodeWithText("Slack").performClick()
        waitUntilExactlyOneExists(hasText("Available to"), wait)
        onNodeWithText("Just me").performClick()
        onNodeWithText("Example Bakery").performClick()
        onNodeWithText("Connect").performClick()
        waitUntil(timeoutMillis = wait) { server.requests.any { it.startsWith("POST /apps/more/connect-organization") } }
    }

    @Test
    fun theAppGoesToItsChatAppAndBack() = runComposeUiTest {
        val model = show(Server(accounts = listOf(ACCOUNT)), Nadi2FormFactor.TOUCH)
        waitUntilExactlyOneExists(hasText("Connected  1"), wait)
        onNodeWithText("Connected  1").performClick()
        waitUntilExactlyOneExists(hasText("1 account, all bots"), wait)
        onNodeWithText("Slack").performClick()
        waitUntilExactlyOneExists(hasText("Chat from Slack"), wait)
        onNodeWithText("Chat from Slack").performClick()
        waitUntilExactlyOneExists(hasText("Message your bots from Slack"), wait)
        // A phone cannot add a workspace, and says where to.
        onNodeWithText("To add a Slack workspace, open Plugins on a Mac or on the web.").assertExists()
        onNodeWithText("Connect").assertDoesNotExist()
        runOnIdle { model.back() }
        waitUntilExactlyOneExists(hasText("Chat from Slack"), wait)
        runOnIdle { model.back() }
        waitUntilExactlyOneExists(hasText("1 account, all bots"), wait)
    }

    @Test
    fun telegramIsLinkedWithACodeChangedAndUnlinked() = runComposeUiTest {
        val server = Server()
        show(server)
        waitUntilExactlyOneExists(hasText("More apps"), wait)
        onNode(hasSetTextAction()).performTextInput("Telegram")
        waitUntilExactlyOneExists(hasText("Message your bots from Telegram"), wait)
        onNodeWithText("Message your bots from Telegram").performClick()
        waitUntilExactlyOneExists(hasText("Connect"), wait)
        onNodeWithText("Nadi").performClick()
        onNodeWithText("Writer").performClick()
        onNodeWithText("Connect").performClick()
        waitUntilExactlyOneExists(hasText("Tap Start within 10 minutes, or send K7QM-4XPD to @example_bot."), wait)
        assertTrue(server.requests.any { it == """POST /channels/link {"provider":"telegram","botId":"b2"}""" })
        onNodeWithContentDescription("QR code to open Telegram").assertExists()
        onNodeWithText("Everyone in this bot's space can read the chats it gets from Telegram.").assertExists()
        server.links = listOf(link("b2", "Writer"))
        waitUntilExactlyOneExists(hasText("@aina"), wait)
        onNodeWithContentDescription("QR code to open Telegram").assertDoesNotExist()
        onNodeWithText("Writer").performClick()
        onNodeWithText("Nadi").performClick()
        waitUntil(timeoutMillis = wait) { server.requests.any { it == """POST /channels/links/i1/bot {"botId":"b1"}""" } }
        onNodeWithContentDescription("@aina", substring = true).performClick()
        onNodeWithText("Unlink").performClick()
        waitUntilExactlyOneExists(hasText("Connect"), wait)
    }

    @Test
    fun aWorkspaceIsAddedOnAComputer() = runComposeUiTest {
        val server = Server()
        val model = show(server, loopback = { start -> start(50_000)?.let { page -> server.opened += page.url; "http://127.0.0.1:50000/messaging-install/callback?code=code-1&state=${page.state}" } })
        waitUntilExactlyOneExists(hasText("More apps"), wait)
        runOnIdle { model.openChannel("slack") }
        waitUntilExactlyOneExists(hasText("Connect"), wait)
        onNodeWithText("Connect").performClick()
        waitUntilExactlyOneExists(hasText("Example Bakery"), wait)
        assertEquals("https://slack.example/install", server.opened.single())
        assertTrue(server.requests.any { it == """POST /channels/slack/install {"botId":"b1","loopbackPort":50000}""" })
        assertTrue(server.requests.any { it == """POST /channels/slack/install/complete {"state":"s1","code":"code-1"}""" })
        onNodeWithText("Add workspace").assertExists()
        onNodeWithText("Link DMs").assertExists()
    }

    @Test
    fun theConnectedTableTagsAppsAndChatApps() = runComposeUiTest {
        val model = show(Server(accounts = listOf(ACCOUNT), links = listOf(link("b2", "Writer")), workspaces = listOf(WORKSPACE)))
        waitUntilExactlyOneExists(hasText("Connected  3"), wait)
        runOnIdle { model.showTab(AppsTab.CONNECTED) }
        waitUntilExactlyOneExists(hasText("2 tools"), wait)
        assertEquals(1, onAllNodesWithText("App").fetchSemanticsNodes().size - 1) // the column's own title
        assertEquals(2, onAllNodesWithText("Channel").fetchSemanticsNodes().size)
        onNodeWithText("All bots").assertExists()
        onNodeWithText("@aina").assertExists()
    }

    @Test
    fun largeWordsScrollThePillsInsteadOfCuttingThem() = runComposeUiTest {
        show(Server(), Nadi2FormFactor.TOUCH, fontScale = 2f)
        waitUntilExactlyOneExists(hasText("More apps"), wait)
        onNodeWithText("More apps").performScrollTo().assertIsDisplayed().performClick()
        waitUntilExactlyOneExists(hasText("Airtable"), wait)
    }

    private companion object {
        const val CATALOG = """{"categories":[{"id":"productivity","name":"Productivity"}],"apps":[{"id":"notion","name":"Notion","category":"productivity","line":"Docs","about":"Notion is where your team works.","abilities":[],"keywords":[],"connect":"sign_in","logo":null}]}"""
        const val ACCOUNT = """{"id":"c1","appId":"composio:slack","name":"Aina","status":"connected","organization":false,"canManage":true}"""
        const val WORKSPACE = """{"id":"w1","provider":"slack","name":"Example Bakery","botId":"b1","botName":"Nadi","bots":[{"id":"b1","name":"Nadi"},{"id":"b2","name":"Writer"}],"directMessages":true}"""

        fun link(bot: String, name: String) = """{"id":"i1","provider":"telegram","name":"@aina","botId":"$bot","botName":"$name","canChangeBot":true}"""
    }
}
