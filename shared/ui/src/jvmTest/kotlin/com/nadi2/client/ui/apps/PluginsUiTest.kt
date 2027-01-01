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
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.apps.AppSignInMode
import com.nadi2.client.data.apps.AppsApi
import com.nadi2.client.data.apps.AppsStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.spaces.AppApiSpaces
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.spaces.LocalSpaceName
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** The Added tab of a person in several Spaces, open in Work. */
@OptIn(ExperimentalTestApi::class)
class PluginsUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val wait = 10_000L

    /** One of the person's plugins: [spaces] are those it works in, and none are all of them. */
    private class Item(val kind: String, val id: String, val name: String, vararg val spaces: String) {
        fun json() = """{"kind":"$kind","id":"$id","name":"$name","availability":{"allSpaces":${spaces.isEmpty()},"spaceIds":[${spaces.joinToString(",") { "\"$it\"" }}]}}"""
    }

    private inner class Server(
        @Volatile var items: List<Item>? = listOf(Item("mcpServer", "m1", "Linear"), Item("skill", "k1", "quote-writer", "work"), Item("mcpServer", "m2", "Price list", "work", "school"), Item("mcpServer", "m3", "GitHub", "personal")),
        /** The accounts of each Space. */
        val accounts: MutableMap<String, String> = mutableMapOf(
            "work" to listOf(account("m1", "linear", "Linear"), account("m2", null, "Price list", bots = listOf("b2")), account("c1", "outlook", "aina@example.test", more = ""","kind":"microsoft","canManage":false"""), account("o1", null, "Company wiki", more = ""","organization":true,"canManage":false""")).joinToString(","),
            "personal" to account("m3", "github", "GitHub"),
        ),
    ) {
        val requests: MutableList<String> = CopyOnWriteArrayList()

        /** Refuses each change of where something works with this status. */
        @Volatile var refuses: HttpStatusCode? = null

        /** Holds a change back until the test lets it go. */
        @Volatile var held: CompletableDeferred<Unit>? = null

        private fun chosen(space: String, body: String) {
            val ids = Regex("\"id\":\"(\\w+)\"").findAll(body).map { it.groupValues[1] }.toSet()
            items = items!!.map { if (it.id in ids && it.spaces.isNotEmpty() && space !in it.spaces) Item(it.kind, it.id, it.name, *it.spaces, space) else it }
            // What was added has its accounts here too.
            accounts[space] = (listOf(accounts[space].orEmpty()) + accounts.filterKeys { it != space }.values.filter { other -> ids.any { "\"id\":\"$it\"" in other } }).filter { it.isNotEmpty() }.joinToString(",")
        }

        private fun transport(space: String) = AppApiTransport(
            Nadi2Config("https://example.test"), { "t" }, spaceId = { space },
            engine = MockEngine { request ->
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                val path = request.url.encodedPath.removePrefix("/api/app")
                requests += "$space: ${request.method.value} $path $body".trim()
                if (request.method.value == "POST" && path.startsWith("/space-items")) {
                    held?.await()
                    refuses?.let { return@MockEngine respond("""{"message":"Something the server says","code":"CONFLICT","status":${it.value}}""", it, json) }
                    if (path == "/space-items") chosen(space, body)
                    return@MockEngine respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
                val answer = when {
                    path == "/apps/catalog" -> CATALOG
                    path == "/apps/accounts" -> """{"accounts":[${accounts[space].orEmpty()}],"redirectUri":"https://nadi.example/cb"}"""
                    path == "/skills/library" -> """{"skills":[${if (space == "work") """{"id":"k1","name":"quote-writer","kind":"yours","botIds":["b2"]}""" else ""}],"ready":[],"taught":[]}"""
                    path == "/space-items" -> items?.joinToString(",", "[", "]") { it.json() }
                    else -> null
                }
                if (answer != null) respond(answer, HttpStatusCode.OK, json) else respond("""{"message":"Not found","code":"NOT_FOUND","status":404}""", HttpStatusCode.NotFound, json)
            },
        )

        fun model() = AppsViewModel(AppsStore(AppsApi(transport("work")), AppSignInMode.Browser({ true })), scope, spaces = PluginSpaces("work", AppApiSpaces { transport(it!!) }) { AppsApi(transport(it)) })

        fun count(request: String) = requests.count { it.startsWith(request) }
    }

    private fun account(id: String, app: String?, name: String, bots: List<String>? = null, more: String = "") =
        """{"id":"$id","appId":${app?.let { "\"$it\"" }},"name":"$name","status":"connected","allBots":${bots == null},"botIds":[${bots.orEmpty().joinToString(",") { "\"$it\"" }}]$more}"""

    private val bots = listOf("b1" to "Nadi", "b2" to "Proposal writer").map { (id, name) -> ChatRow(id, ChatRow.Kind.BOT, name, "", null, "#F97316", emptyList(), pinned = false, unread = false) }

    private fun named(name: String = "Work", organization: String? = "Rahman Studio") = listOf(SpaceName("personal", "Personal", Nadi2Icons.UserRound), SpaceName("work", name, Nadi2Icons.LayoutGrid), SpaceName("school", "School", Nadi2Icons.LayoutGrid))
        .let { NamedSpaces(it[1], it, organization) }

    private fun ComposeUiTest.show(server: Server, form: Nadi2FormFactor, spaces: NamedSpaces? = named(), fontScale: Float = 1f): AppsViewModel {
        val model = server.model().apply { showTab(AppsTab.CONNECTED) }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                val menus = remember { MenuHost() }
                CompositionLocalProvider(LocalMenuHost provides menus, LocalNamedSpaces provides spaces, LocalSpaceName provides spaces?.shown?.name, LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    Box(Modifier.size(if (form == Nadi2FormFactor.DESKTOP) 1280.dp else 390.dp, 860.dp)) {
                        if (form == Nadi2FormFactor.DESKTOP) AppConnectPage(model, bots) else Phone(model)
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

    private val both = Nadi2FormFactor.entries

    @Test
    fun theListSaysWhatWorksHereAndWhereElse() {
        for (form in both) runComposeUiTest {
            val desktop = form == Nadi2FormFactor.DESKTOP
            show(Server(), form)
            waitUntilExactlyOneExists(hasText("In Work"), wait)
            // Outlook stands among the apps.
            onNodeWithText("Added  5").assertExists()
            val line = { kind: String, who: String -> if (desktop) hasText(kind) and hasText(if (who == "all bots") "All bots" else who) else hasText("$kind, $who") }
            onNode(hasText("Linear") and line("App", "all bots") and hasText("All Spaces")).assertExists()
            onNode(hasText("Outlook") and line("App", "all bots") and hasText("Only Work")).assertExists()
            onNode(hasText("quote-writer") and line("Skill", "Proposal writer") and hasText("Only Work")).assertExists()
            onNode(hasText("Company wiki") and line("MCP server", "all bots") and hasText(if (desktop) "From Rahman Studio" else "Rahman Studio")).assertExists()
            onNode(hasText("Price list") and hasText(if (desktop) "Work and School" else "2 Spaces")).assertExists()
            onNodeWithText("Not in Work").assertExists()
            waitUntilExactlyOneExists(hasText("GitHub"), wait)
            if (desktop) onNodeWithText("Only Personal").assertExists()
        }
    }

    @Test
    fun theKindOfWhatIsElsewhereIsAskedOnceOfItsSpace() = runComposeUiTest {
        val server = Server(items = listOf(Item("mcpServer", "m3", "GitHub", "personal"), Item("mcpServer", "m4", "Notion", "personal"), Item("skill", "k2", "recipe-box", "school")))
        server.accounts["personal"] = account("m3", "github", "GitHub") + "," + account("m4", "linear", "Notion")
        show(server, Nadi2FormFactor.TOUCH)
        waitUntil(timeoutMillis = wait) { server.count("personal: GET /apps/accounts") == 1 }
        waitForIdle()
        assertEquals(0, server.count("school: GET /apps/accounts"), "a skill says itself that it is one")
        assertEquals(0, server.count("personal: GET /skills/library"))
        onNodeWithText("recipe-box").assertExists()
    }

    @Test
    fun aPersonWithOneSpaceReadsOfNone() {
        for (form in both) runComposeUiTest {
            show(Server(), form, spaces = null)
            waitUntilExactlyOneExists(hasText("quote-writer"), wait)
            for (words in listOf("In Work", "Not in Work", "All Spaces", "Only Work", "Works in", "GitHub")) onNodeWithText(words).assertDoesNotExist()
            onNode(hasText("Linear") and hasClickAction()).assertExists()
        }
    }

    @Test
    fun aServerThatDoesNotSayWhereHasTheListWithoutSpaces() {
        for (form in both) runComposeUiTest {
            show(Server(items = null), form)
            waitUntilExactlyOneExists(hasText("Linear"), wait)
            onNodeWithText("Outlook").assertExists()
            for (words in listOf("In Work", "All Spaces", "Only Work", "Works in")) onNodeWithText(words).assertDoesNotExist()
        }
    }

    @Test
    fun aLongNameOfASpaceIsCountedNotCut() {
        for (form in both) runComposeUiTest {
            show(Server(), form, named("Marketing and communications"))
            waitUntilExactlyOneExists(hasText("In Marketing and communications"), wait)
            onNode(hasText("Outlook") and hasText("1 Space")).assertExists()
            onNode(hasText("Price list") and hasText("2 Spaces")).assertExists()
            waitUntilExactlyOneExists(hasText("Add") and hasClickAction(), wait)
        }
    }

    @Test
    fun theLargestWordsHaveWhereItWorksUnderTheName() = runComposeUiTest {
        show(Server(), Nadi2FormFactor.TOUCH, fontScale = 2f)
        waitUntilExactlyOneExists(hasText("All Spaces"), wait)
        val name = onNodeWithText("Linear", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val where = onNodeWithText("All Spaces", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(where.top > name.bottom, "$where is under $name")
    }

    @Test
    fun theSearchFindsInWhatWasAdded() = runComposeUiTest {
        show(Server(), Nadi2FormFactor.DESKTOP)
        waitUntilExactlyOneExists(hasText("GitHub"), wait)
        onNode(hasSetTextAction()).performTextInput("git")
        waitUntil(timeoutMillis = wait) { onAllNodes(hasText("Linear")).fetchSemanticsNodes().isEmpty() }
        onNodeWithText("GitHub").assertExists()
        onNodeWithText("In Work").assertDoesNotExist()
    }

    /** The dialog's own button, not the row's. */
    private fun ComposeUiTest.confirm() = onNode(hasText("Add") and hasClickAction()).performClick()

    @Test
    fun addingAsksFirstThenMovesTheRowAndSaysSo() {
        for (form in both) runComposeUiTest {
            val server = Server()
            show(server, form)
            waitUntilExactlyOneExists(hasText("GitHub") and hasText("App"), wait)
            onNodeWithText("Add to Work").performClick()
            waitUntilExactlyOneExists(hasText("Add GitHub to Work?"))
            onNodeWithText("All your bots in Work can use it. It keeps working in Personal.").assertExists()
            onNodeWithText("Cancel").performClick()
            waitForIdle()
            assertEquals(0, server.count("work: POST"))
            onNodeWithText("Add to Work").performClick()
            waitUntilExactlyOneExists(hasText("Add GitHub to Work?"))
            confirm()
            waitUntilExactlyOneExists(hasText("Added  6"), wait)
            onNodeWithText("Not in Work").assertDoesNotExist()
            onNodeWithContentDescription("GitHub works in Work now.").assertExists()
            onNode(hasText("GitHub") and hasText(if (form == Nadi2FormFactor.DESKTOP) "Personal and Work" else "2 Spaces")).assertExists()
            val sent = server.requests.single { it.startsWith("work: POST /space-items") }
            for (id in listOf("m1", "k1", "m2", "m3")) assertTrue("\"id\":\"$id\"" in sent, "$id stays in $sent")
            waitUntil("the light goes out", wait) { onAllNodes(hasContentDescription("GitHub works in Work now.")).fetchSemanticsNodes().isEmpty() }
        }
    }

    @Test
    fun onePluginForChosenBotsArrivesForNone() = runComposeUiTest {
        val server = Server()
        server.accounts["personal"] = account("m3", "github", "GitHub", bots = listOf("p1"))
        show(server, Nadi2FormFactor.TOUCH)
        waitUntilExactlyOneExists(hasText("GitHub") and hasText("App"), wait)
        onNodeWithText("Add to Work").performClick()
        waitUntilExactlyOneExists(hasText("Choose its bots in Work after you add it. It keeps working in Personal."))
        confirm()
        waitUntilExactlyOneExists(hasText("GitHub") and hasText("App, no bots"), wait)
    }

    @Test
    fun pressingTwiceSendsOnce() = runComposeUiTest {
        val server = Server().apply { held = CompletableDeferred() }
        val model = show(server, Nadi2FormFactor.DESKTOP)
        waitUntilExactlyOneExists(hasText("GitHub") and hasText("App"), wait)
        onNodeWithText("Add to Work").performClick()
        waitUntilExactlyOneExists(hasText("Add GitHub to Work?"))
        val row = model.places.state.value.adding!!
        confirm()
        runOnIdle { model.places.add(row) }
        waitUntil(timeoutMillis = wait) { server.count("work: POST /space-items") == 1 }
        onNode(hasText("Add to Work") and hasClickAction()).assertIsNotEnabled()
        server.held!!.complete(Unit)
        waitUntilExactlyOneExists(hasText("Added  6"), wait)
        assertEquals(1, server.count("work: POST /space-items"))
    }

    @Test
    fun aNameThatIsTakenIsSaidInPlainWords() = runComposeUiTest {
        val server = Server().apply { refuses = HttpStatusCode.Conflict }
        show(server, Nadi2FormFactor.TOUCH)
        waitUntilExactlyOneExists(hasText("GitHub") and hasText("App"), wait)
        onNodeWithText("Add to Work").performClick()
        waitUntilExactlyOneExists(hasText("Add GitHub to Work?"))
        confirm()
        waitUntilExactlyOneExists(hasText("Another plugin there is already called GitHub."), wait)
        onNodeWithText("Not in Work").assertExists()
        onNodeWithText("Add to Work").assertIsEnabled()
    }

    private companion object {
        const val CATALOG = """{"categories":[{"id":"work","name":"Work apps"}],"apps":[{"id":"linear","name":"Linear","category":"work","line":"Issues","about":"","abilities":[],"keywords":[],"connect":"sign_in"},
            {"id":"github","name":"GitHub","category":"work","line":"Code","about":"","abilities":[],"keywords":[],"connect":"sign_in"},{"id":"outlook","name":"Outlook","category":"work","line":"Email","about":"","abilities":[],"keywords":[],"connect":"microsoft"}]}"""
    }
}
