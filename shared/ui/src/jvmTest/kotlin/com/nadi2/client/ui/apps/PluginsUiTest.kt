package com.nadi2.client.ui.apps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.apps.AppSignInMode
import com.nadi2.client.data.apps.AppsApi
import com.nadi2.client.data.apps.AppsStore
import com.nadi2.client.data.apps.PluginKind
import com.nadi2.client.data.apps.PluginRow
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.spaces.AppApiSpaces
import com.nadi2.client.ui.components.DROPDOWN_TAG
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

        /** The Space whose accounts cannot be read. */
        @Volatile var silent: String? = null

        /** Holds the next answer of where things work back, as it was when it was asked for. */
        @Volatile var heldRead: CompletableDeferred<Unit>? = null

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
                    refuses?.let { return@MockEngine respond("""{"message":"Something the server says","code":"${if (it == HttpStatusCode.Conflict) "CONFLICT" else "NOT_FOUND"}","status":${it.value}}""", it, json) }
                    if (path == "/space-items") chosen(space, body)
                    else {
                        val ids = Regex("\"spaceIds\":\\[(.*?)]").find(body)!!.groupValues[1].split(',').map { it.trim('"') }
                        val all = "\"allSpaces\":true" in body
                        items = items!!.map { if ("\"id\":\"${it.id}\"" in body) Item(it.kind, it.id, it.name, *(if (all) emptyList() else ids).toTypedArray()) else it }
                        return@MockEngine respond("""{"allSpaces":$all,"spaceIds":[${ids.joinToString(",") { "\"$it\"" }}]}""", HttpStatusCode.OK, json)
                    }
                    return@MockEngine respond("""{"ok":true}""", HttpStatusCode.OK, json)
                }
                val answer = when {
                    path == "/apps/catalog" -> CATALOG
                    path == "/apps/accounts" -> if (space == silent) null else """{"accounts":[${accounts[space].orEmpty()}],"redirectUri":"https://nadi.example/cb"}"""
                    path == "/skills/library" -> """{"skills":[${if (space == "work") """{"id":"k1","name":"quote-writer","kind":"yours","botIds":["b2"]}""" else ""}],"ready":[],"taught":[]}"""
                    path == "/space-items" -> items?.joinToString(",", "[", "]") { it.json() }
                    else -> null
                }
                if (path == "/space-items") heldRead?.let {
                    heldRead = null
                    it.await()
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

    private fun named(name: String = "Work", organization: String? = "Rahman Studio", chooses: Boolean = false) = listOf(SpaceName("personal", "Personal", Nadi2Icons.UserRound), SpaceName("work", name, Nadi2Icons.LayoutGrid), SpaceName("school", "School", Nadi2Icons.LayoutGrid))
        .let { NamedSpaces(it[1], it, organization, chooses) }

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
    fun aNameThatIsShortButWideIsNotCutOnAPhone() = runComposeUiTest {
        show(Server(), Nadi2FormFactor.TOUCH, named("Home office"))
        waitUntilExactlyOneExists(hasText("GitHub") and hasText("App"), wait)
        onNode(hasText("Add") and hasClickAction()).assertExists()
        onNodeWithText("Add to Home office").assertDoesNotExist()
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
        onNode(hasSetTextAction()).performTextReplacement("aina@")
        waitUntilExactlyOneExists(hasText("Outlook"), wait)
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
            onNodeWithText("After you add it, check which bots in Work can use it. It keeps working in Personal.").assertExists()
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
        waitUntilExactlyOneExists(hasText("After you add it, check which bots in Work can use it. It keeps working in Personal."))
        confirm()
        waitUntilExactlyOneExists(hasText("GitHub") and hasText("App, no bots"), wait)
    }

    @Test
    fun theQuestionSaysToCheckTheBotsOfAnAppOrAServerButNotOfASkill() {
        for (form in both) runComposeUiTest {
            val server = Server(items = listOf(Item("mcpServer", "m3", "GitHub", "personal"), Item("skill", "k2", "recipe-box", "personal"), Item("mcpServer", "m5", "Stock", "personal"), Item("install", "p1", "desk", "personal")))
            server.accounts["personal"] = listOf(account("m3", "github", "GitHub"), account("m5", null, "Stock"), account("m6", null, "desk: tools")).joinToString(",")
            // Nothing in Work, so that every row is in the window.
            server.accounts["work"] = ""
            show(server, form)
            waitUntilExactlyOneExists(hasText("desk") and hasText("MCP server"), wait)
            val check = "After you add it, check which bots in Work can use it."
            for ((name, who) in listOf("GitHub" to check, "Stock" to check, "desk" to check, "recipe-box" to "All your bots in Work can use it.")) {
                onNodeWithContentDescription("Add $name to Work").performClick()
                waitUntilExactlyOneExists(hasText("Add $name to Work?"))
                onNodeWithText("$who It keeps working in Personal.").assertExists()
                onNodeWithText("Cancel").performClick()
                waitForIdle()
            }
        }
    }

    @Test
    fun theNoteUnderAllBotsNamesTheSpaceOnlyWithSeveral() {
        for (form in both) for (several in listOf(true, false)) runComposeUiTest {
            val model = show(Server(), form, if (several) named() else null)
            waitUntilExactlyOneExists(hasText("quote-writer"), wait)
            val note = if (several) "With All bots on, bots you make later in Work can use it too." else "With All bots on, bots you make later can use it too."
            runOnIdle { model.openPlugin("skill:k1") }
            waitUntilExactlyOneExists(hasText(note), wait)
            // A computer's menu of an account's bots has no note.
            if (form == Nadi2FormFactor.DESKTOP) return@runComposeUiTest
            runOnIdle { model.openPlugin("account:m2") }
            waitUntilExactlyOneExists(hasText("Bots that can use it"), wait)
            onNodeWithText("Bots that can use it").performClick()
            waitUntilExactlyOneExists(hasText(note), wait)
        }
    }

    @Test
    fun twoAddedAtOnceBothStay() = runComposeUiTest {
        val server = Server().apply {
            items = items!! + Item("skill", "k2", "recipe-box", "personal")
            held = CompletableDeferred()
        }
        val model = show(server, Nadi2FormFactor.DESKTOP)
        waitUntilExactlyOneExists(hasText("GitHub") and hasText("App"), wait)
        for (name in listOf("GitHub", "recipe-box")) {
            onNodeWithContentDescription("Add $name to Work").performClick()
            waitUntilExactlyOneExists(hasText("Add $name to Work?"))
            confirm()
        }
        waitUntil(timeoutMillis = wait) { model.places.state.value.changing.size == 2 && server.count("work: POST /space-items") == 1 }
        server.held!!.complete(Unit)
        waitUntil(timeoutMillis = wait) { model.places.state.value.changing.isEmpty() }
        val sent = server.requests.filter { it.startsWith("work: POST /space-items") }
        assertEquals(2, sent.size)
        assertTrue("\"id\":\"m3\"" in sent.last(), "the first is sent along with the second")
        assertTrue(server.items!!.filter { it.id == "m3" || it.id == "k2" }.all { "work" in it.spaces })
    }

    @Test
    fun whatMovedStaysListedWhenItsNewSpaceDoesNotAnswer() = runComposeUiTest {
        val server = Server()
        val model = show(server, Nadi2FormFactor.DESKTOP, named(chooses = true))
        waitUntilExactlyOneExists(hasText("GitHub") and hasText("App"), wait)
        server.silent = "personal"
        model.places.place(model.places.state.value.items!!.single { it.id == "m2" }.let { PluginRow(it.id, PluginKind.SERVER, it.name, item = it) }, listOf("personal"))
        server.accounts["work"] = account("m1", "linear", "Linear")
        waitUntil(timeoutMillis = wait) { onAllNodes(hasContentDescription("Add Price list to Work")).fetchSemanticsNodes().isNotEmpty() && model.places.state.value.changing.isEmpty() }
        waitForIdle()
        onNodeWithContentDescription("Add Price list to Work").assertExists()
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

    /** The button that says where [name] works. */
    private fun worksIn(name: String) = hasContentDescription("$name, Works in, ", substring = true) and hasClickAction()

    private fun Server.placed() = requests.filter { "POST /space-items/set" in it }

    @Test
    fun withoutTheRouteWhereItWorksIsOnlySaid() {
        for (form in both) runComposeUiTest {
            show(Server(), form)
            waitUntilExactlyOneExists(hasText("Linear"), wait)
            onNode(worksIn("Linear")).assertDoesNotExist()
            onNodeWithText("Linear").performClick()
            waitUntilExactlyOneExists(if (form == Nadi2FormFactor.DESKTOP) hasText("Works in") and hasAnyAncestor(hasTestTag(CONNECT_SHEET_TAG)) else hasText("Works in"), wait)
            assertEquals(0, onAllNodes(hasText("Choose Spaces")).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun eachChoiceIsSentFromASpaceItWorksIn() {
        for (form in both) runComposeUiTest {
            val server = Server()
            show(server, form, named(chooses = true))
            waitUntilExactlyOneExists(worksIn("quote-writer"), wait)
            onNode(worksIn("quote-writer")).performClick()
            onNode(hasText("Only Work") and isSelected()).assertExists()
            onNode(hasText("All Spaces") and hasAnyAncestor(hasTestTag(DROPDOWN_TAG))).performClick()
            waitUntil("it is in every Space", wait) { onAllNodes(hasContentDescription("quote-writer, Works in, All Spaces")).fetchSemanticsNodes().isNotEmpty() }
            waitUntil("the button can be pressed again", wait) { onAllNodes(worksIn("quote-writer") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            assertEquals("""work: POST /space-items/set {"kind":"skill","id":"k1","allSpaces":true,"spaceIds":["work"]}""", server.placed().last())

            onNode(worksIn("quote-writer")).performClick()
            onNode(hasText("Only Work") and hasAnyAncestor(hasTestTag(DROPDOWN_TAG))).performClick()
            waitUntil("it is only here", wait) { onAllNodes(hasContentDescription("quote-writer, Works in, Only Work") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            assertEquals("""work: POST /space-items/set {"kind":"skill","id":"k1","allSpaces":false,"spaceIds":["work"]}""", server.placed().last())

            onNode(worksIn("quote-writer")).performClick()
            onNodeWithText("Choose Spaces").performClick()
            waitUntilExactlyOneExists(hasText("Where quote-writer works"), wait)
            onNodeWithText("It will not be added to Spaces you make later. Choose All Spaces for that.").assertExists()
            onNode(hasText("School") and isToggleable()).performClick()
            onNodeWithText("Save").performClick()
            waitUntil(timeoutMillis = wait) { server.placed().size == 3 }
            assertEquals("""work: POST /space-items/set {"kind":"skill","id":"k1","allSpaces":false,"spaceIds":["work","school"]}""", server.placed().last())
        }
    }

    @Test
    fun noSpaceAtAllCannotBeSaved() {
        for (form in both) runComposeUiTest {
            val server = Server()
            show(server, form, named(chooses = true))
            for ((name, how) in listOf("quote-writer" to "To remove it everywhere, remove the skill.", "Price list" to "To remove it everywhere, disconnect it.")) {
                waitUntilExactlyOneExists(worksIn(name), wait)
                onNode(worksIn(name)).performClick()
                onNodeWithText("Choose Spaces").performClick()
                waitUntilExactlyOneExists(hasText("Where $name works"), wait)
                while (onAllNodes(isToggleable() and isOn()).fetchSemanticsNodes().isNotEmpty()) onAllNodes(isToggleable() and isOn())[0].performClick()
                onNodeWithText(how).assertExists()
                onNodeWithText("Save").assertIsNotEnabled()
                onNode(hasText("Work") and isToggleable()).performClick()
                onNodeWithText("Save").assertIsEnabled().performClick()
                waitUntil(timeoutMillis = wait) { onAllNodes(hasText("Where $name works")).fetchSemanticsNodes().isEmpty() }
            }
            // The skill was only in Work, so nothing changed for it.
            waitUntil(timeoutMillis = wait) { server.placed().size == 1 }
        }
    }

    @Test
    fun leavingThisSpaceMovesTheRowAndClosesItsPage() {
        for (form in both) runComposeUiTest {
            val server = Server()
            server.accounts["school"] = account("m2", null, "Price list")
            val model = show(server, form, named(chooses = true))
            waitUntilExactlyOneExists(worksIn("Price list"), wait)
            runOnIdle { model.openPlugin("account:m2") }
            val row = if (form == Nadi2FormFactor.DESKTOP) worksIn("Price list") and hasAnyAncestor(hasTestTag(CONNECT_SHEET_TAG)) else hasText("Works in") and hasClickAction()
            waitUntilExactlyOneExists(row, wait)
            onNode(row).performClick()
            onNodeWithText("Choose Spaces").performClick()
            waitUntilExactlyOneExists(hasText("Where Price list works"), wait)
            onNode(hasText("Work") and isToggleable()).performClick()
            onNodeWithText("Save").performClick()
            waitUntil(timeoutMillis = wait) { model.open.value == null }
            assertEquals("""work: POST /space-items/set {"kind":"mcpServer","id":"m2","allSpaces":false,"spaceIds":["school"]}""", server.placed().last())
            waitUntil("it can be added back", wait) { onAllNodes(hasContentDescription("Add Price list to Work")).fetchSemanticsNodes().isNotEmpty() }
            onNode(worksIn("Price list")).assertDoesNotExist()
        }
    }

    @Test
    fun theBotsOfAnOrganizationsServerAreOnlyRead() {
        for (form in both) runComposeUiTest {
            val model = show(Server(), form)
            waitUntilExactlyOneExists(hasText("Company wiki"), wait)
            val bots = { name: String -> if (form == Nadi2FormFactor.DESKTOP) hasText(name) and hasAnyAncestor(hasTestTag(CONNECT_SHEET_TAG)) else hasText("Bots that can use it") }
            runOnIdle { model.openPlugin("account:m2") }
            waitUntilExactlyOneExists(bots("Proposal writer") and hasClickAction(), wait)
            runOnIdle { model.openPlugin("account:o1") }
            waitUntilExactlyOneExists(bots("All bots"), wait)
            assertEquals(0, onAllNodes(bots("All bots") and hasClickAction()).fetchSemanticsNodes().size, "the server refuses every change")
        }
    }

    @Test
    fun aBotsAppsPageDoesNotTurnAnOrganizationsServerOff() {
        for (form in both) runComposeUiTest {
            val model = Server().model()
            setContent { Nadi2Theme(darkTheme = false, formFactor = form) { BotAppsContent(model, "b1", "Nadi", bots, onConnectAnother = {}) } }
            waitUntilExactlyOneExists(hasText("Company wiki"), wait)
            // Linear, Price list and Outlook can be changed; the last, Company wiki, cannot.
            assertEquals(listOf(true, true, true, false), onAllNodes(isToggleable()).fetchSemanticsNodes().map { SemanticsProperties.Disabled !in it.config }.sortedDescending())
        }
    }

    @Test
    fun aRefusalPutsTheOldChoiceBack() = runComposeUiTest {
        val server = Server().apply { refuses = HttpStatusCode.Conflict; held = CompletableDeferred() }
        show(server, Nadi2FormFactor.TOUCH, named(chooses = true))
        waitUntilExactlyOneExists(worksIn("quote-writer"), wait)
        onNode(worksIn("quote-writer")).performClick()
        onNode(hasText("All Spaces") and hasAnyAncestor(hasTestTag(DROPDOWN_TAG))).performClick()
        waitUntil("the choice shows at once", wait) { onAllNodes(hasContentDescription("quote-writer, Works in, All Spaces")).fetchSemanticsNodes().isNotEmpty() }
        server.held!!.complete(Unit)
        waitUntilExactlyOneExists(hasText("Another plugin there is already called quote-writer."), wait)
        onNode(hasContentDescription("quote-writer, Works in, Only Work")).assertExists()
    }

    @Test
    fun whatWasMovedElsewhereIsReadAgainOnceTheServerDoesNotFindIt() {
        for (form in both) runComposeUiTest {
            val server = Server()
            show(server, form, named(chooses = true))
            waitUntilExactlyOneExists(worksIn("Price list"), wait)
            server.items = server.items!!.map { if (it.id == "m2") Item("mcpServer", "m2", "Price list", "school") else it }
            server.accounts["school"] = account("m2", null, "Price list")
            server.accounts["work"] = account("m1", "linear", "Linear")
            server.refuses = HttpStatusCode.NotFound
            onNode(worksIn("Price list")).performClick()
            onNode(hasText("All Spaces") and hasAnyAncestor(hasTestTag(DROPDOWN_TAG))).performClick()
            waitUntil("it can be added back", wait) { onAllNodes(hasContentDescription("Add Price list to Work") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            onNode(worksIn("Price list")).assertDoesNotExist()
            onNodeWithText("Price list no longer works in Work.").assertExists()
            onNodeWithText("Something the server says").assertDoesNotExist()
        }
    }

    @Test
    fun whatWasRemovedElsewhereIsSaidInTheServersWords() {
        for (form in both) runComposeUiTest {
            val server = Server()
            show(server, form, named(chooses = true))
            waitUntilExactlyOneExists(worksIn("Price list"), wait)
            server.items = server.items!!.filter { it.id != "m2" }
            server.accounts["work"] = account("m1", "linear", "Linear")
            server.refuses = HttpStatusCode.NotFound
            onNode(worksIn("Price list")).performClick()
            onNode(hasText("All Spaces") and hasAnyAncestor(hasTestTag(DROPDOWN_TAG))).performClick()
            waitUntilExactlyOneExists(hasText("Something the server says"), wait)
            waitUntil("the list was read again", wait) { onAllNodes(worksIn("Price list")).fetchSemanticsNodes().isEmpty() }
            onNodeWithText("Price list no longer works in Work.").assertDoesNotExist()
        }
    }

    @Test
    fun anAnswerFromBeforeAChangeDoesNotUndoIt() = runComposeUiTest {
        val server = Server()
        val model = show(server, Nadi2FormFactor.TOUCH, named(chooses = true))
        waitUntilExactlyOneExists(worksIn("quote-writer"), wait)
        val old = CompletableDeferred<Unit>()
        server.heldRead = old
        model.places.reload()
        waitUntil(timeoutMillis = wait) { server.heldRead == null }
        onNode(worksIn("quote-writer")).performClick()
        onNode(hasText("All Spaces") and hasAnyAncestor(hasTestTag(DROPDOWN_TAG))).performClick()
        waitUntil(timeoutMillis = wait) { server.placed().size == 1 && model.places.state.value.changing.isEmpty() }
        waitForIdle()
        val reads = server.count("work: GET /space-items")
        old.complete(Unit)
        waitUntil(timeoutMillis = wait) { server.count("work: GET /space-items") > reads }
        waitForIdle()
        assertTrue(model.places.state.value.items!!.single { it.id == "k1" }.availability.allSpaces)
    }

    @Test
    fun aSpaceTheListDoesNotHaveStaysChosen() = runComposeUiTest {
        val server = Server(items = listOf(Item("skill", "k1", "quote-writer", "work", "elsewhere")))
        show(server, Nadi2FormFactor.DESKTOP, named(chooses = true))
        waitUntilExactlyOneExists(hasContentDescription("quote-writer, Works in, 2 Spaces"), wait)
        onNode(worksIn("quote-writer")).performClick()
        onNodeWithText("Choose Spaces").performClick()
        waitUntilExactlyOneExists(hasText("Where quote-writer works"), wait)
        onNode(hasText("Personal") and isToggleable()).performClick()
        onNodeWithText("Save").performClick()
        waitUntil(timeoutMillis = wait) { server.placed().isNotEmpty() }
        assertTrue("\"spaceIds\":[\"personal\",\"work\",\"elsewhere\"]" in server.placed().single())
    }

    @Test
    fun addingUsesTheRouteForOnePlugin() = runComposeUiTest {
        val server = Server()
        show(server, Nadi2FormFactor.DESKTOP, named(chooses = true))
        waitUntilExactlyOneExists(hasText("GitHub") and hasText("App"), wait)
        onNodeWithText("Add to Work").performClick()
        waitUntilExactlyOneExists(hasText("Add GitHub to Work?"))
        confirm()
        waitUntil(timeoutMillis = wait) { server.placed().isNotEmpty() }
        assertEquals("""personal: POST /space-items/set {"kind":"mcpServer","id":"m3","allSpaces":false,"spaceIds":["personal","work"]}""", server.placed().single())
        assertEquals(0, server.requests.count { "POST /space-items {" in it })
    }

    private companion object {
        const val CATALOG = """{"categories":[{"id":"work","name":"Work apps"}],"apps":[{"id":"linear","name":"Linear","category":"work","line":"Issues","about":"","abilities":[],"keywords":[],"connect":"sign_in"},
            {"id":"github","name":"GitHub","category":"work","line":"Code","about":"","abilities":[],"keywords":[],"connect":"sign_in"},{"id":"outlook","name":"Outlook","category":"work","line":"Email","about":"","abilities":[],"keywords":[],"connect":"microsoft"}]}"""
    }
}
