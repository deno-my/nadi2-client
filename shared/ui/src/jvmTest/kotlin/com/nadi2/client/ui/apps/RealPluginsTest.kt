package com.nadi2.client.ui.apps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.apps.AppAccount
import com.nadi2.client.data.apps.AppsApi
import com.nadi2.client.data.apps.ServerAccess
import com.nadi2.client.data.apps.ServerTransport
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.bots.NewBot
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.spaces.AppApiSpaces
import com.nadi2.client.data.spaces.SpaceItem
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.components.DROPDOWN_TAG
import com.nadi2.client.ui.spaces.chooseSpace
import com.nadi2.client.ui.spaces.spaceSwitcher
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Locale
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.skia.Image
import org.junit.Assume.assumeTrue

/**
 * Where plugins work and which bots use them, against a real server that runs on this computer, in the
 * whole app. Skipped unless NADI2_TEST_SERVER, NADI2_TEST_SERVER_CONTROL and NADI2_TEST_MCP are set; see
 * docs/development.md.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class RealPluginsTest {
    private val address = System.getenv("NADI2_TEST_SERVER")
    private val control = System.getenv("NADI2_TEST_SERVER_CONTROL")
    private val mcp = System.getenv("NADI2_TEST_MCP")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val locale = Locale.getDefault()

    @BeforeTest
    fun setUp() {
        val all = listOf(address, control, mcp)
        assumeTrue("NADI2_TEST_SERVER is not set", all.none { it.isNullOrBlank() })
        for (server in all) check(URI(server!!).host == "127.0.0.1") { "Only a server on this computer" }
        Dispatchers.setMain(Dispatchers.Unconfined)
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        Locale.setDefault(locale)
        Dispatchers.resetMain()
    }

    private fun <T> Nadi2Result<T>.value(): T = when (this) {
        is Nadi2Result.Success -> value
        is Nadi2Result.Failure -> error("The server refused: $error")
    }

    private fun Nadi2Result<*>.status() = ((this as? Nadi2Result.Failure)?.error as? Nadi2Error.Http)?.status

    /** Someone with the Spaces Personal and Work, and three bots in each. */
    private inner class Person {
        val email = "aina-${UUID.randomUUID()}@example.test"
        val session = SessionManager(SessionTokenStore(InMemorySecureStore()), { null }, Nadi2Config(address!!))
        private val store = ChatListStore({ space -> session.appTransport { space } }, scope)
        val spaces = AppApiSpaces { space -> session.appTransport { space } }
        val home: String
        val work: String
        val homeBots: List<String>
        val workBots: List<String>

        init {
            runBlocking {
                session.signUp("Aina", email, "test-${UUID.randomUUID()}").value()
                store.refresh()
            }
            home = store.state.value.list.spaces.single { it.isDefault }.spaceId
            work = space("Work")
            homeBots = bots(home, "Travel planner", "Recipe helper", "Budget buddy")
            workBots = bots(work, "Proposal writer", "Price checker", "Clerk")
        }

        fun space(name: String): String = runBlocking { store.createSpace(name, home).value() }

        fun bots(space: String, vararg names: String): List<String> = runBlocking {
            names.map { AppApiBotRepository(session.appTransport { space }).create(NewBot(it, "#2A92FE")).value().id }
        }

        fun apps(space: String) = AppsApi(session.appTransport { space })

        /** A server added in [space], as the app's own form does, that works in [only] or in every Space. */
        fun server(space: String, name: String, only: List<String>? = null): SpaceItem {
            val id = runBlocking { apps(space).servers.add(name, ServerAccess(ServerTransport.STREAMABLE_HTTP, mcp!!), null).value().id }
            return placed(item(id), only)
        }

        fun skill(space: String, name: String, only: List<String>? = null): SpaceItem {
            val id = runBlocking { apps(space).skills.write("---\nname: $name\ndescription: How we write\n---\n\nShort words.\n", organization = false).value() }
            return placed(items().single { it.kind == SpaceItem.SKILL && (it.id == id || it.name == name && it.worksIn(space)) }, only)
        }

        /** A plugin with a server in it, which the App API cannot add without a repository to read. */
        fun plugin(space: String, name: String): SpaceItem = item(ask("/plugin", "email" to email, "spaceId" to space, "name" to name).getValue("installId").jsonPrimitive.content)

        fun organizationServer(name: String): String = ask("/orgserver", "spaceId" to home, "name" to name).getValue("id").jsonPrimitive.content

        private fun placed(item: SpaceItem, only: List<String>?): SpaceItem {
            val where = if (only == null) SpaceItem.Availability(true, listOf(home)) else SpaceItem.Availability(false, only)
            runBlocking { spaces.place(item.availability.spaceIds.first(), item, where).value() }
            return item(item.id)
        }

        fun items(): List<SpaceItem> = runBlocking { spaces.items(home).value() }
        fun item(id: String): SpaceItem = items().single { it.id == id }

        /** The Spaces the server has [id] in; null for all of them. */
        fun where(id: String): Set<String>? = item(id).availability.let { if (it.allSpaces) null else it.spaceIds.toSet() }

        /** Who the server lets use the account [id] in [space]: null is every bot. */
        fun users(id: String, space: String): Set<String>? = account(id, space)!!.let { if (it.allBots) null else it.botIds.toSet() }
        fun account(id: String, space: String): AppAccount? = runBlocking { apps(space).accounts().value().accounts.firstOrNull { it.id == id } }
    }

    private fun ask(path: String, vararg fields: Pair<String, String>): JsonObject {
        val body = JsonObject(fields.associate { (name, value) -> name to JsonPrimitive(value) }).toString()
        val answer = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI("$control$path")).POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString())
        check(answer.statusCode() == 200) { answer.body() }
        return Json.parseToJsonElement(answer.body()).jsonObject
    }

    private val both = Nadi2FormFactor.entries

    /** Plugins of the whole app, at the Added tab in Work. */
    private fun Person.open(form: Nadi2FormFactor, test: ComposeUiTest.() -> Unit) {
        val size = if (form == Nadi2FormFactor.DESKTOP) DpSize(1280.dp, 860.dp) else DpSize(402.dp, 874.dp)
        runDesktopComposeUiTest(size.width.value.toInt() * 2, size.height.value.toInt() * 2) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(2f)) {
                    Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = true) { Box(Modifier.requiredSize(size)) { HomeScreen(session, session.state.value as SessionState.SignedIn) } }
                }
            }
            press("Plugins")
            // The tab is of the Space that shows, so the Spaces are waited for first.
            if (form == Nadi2FormFactor.DESKTOP) press("Work") else {
                see(spaceSwitcher)
                chooseSpace("Work")
            }
            press(hasText("Added", substring = true), "Added")
            see(hasText("In Work"))
            test()
        }
    }

    private fun ComposeUiTest.go(space: String, form: Nadi2FormFactor) {
        if (form == Nadi2FormFactor.DESKTOP) press(space) else chooseSpace(space)
        until("the plugins of $space") { any(hasText("In $space")) }
    }

    private fun ComposeUiTest.any(matcher: SemanticsMatcher) = onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.until(what: String, check: () -> Boolean) =
        runCatching { waitUntil(what, 20_000) { check() } }.onFailure { shot("failed-${what.filter { it.isLetterOrDigit() || it == ' ' }}") }.getOrThrow()
    private fun ComposeUiTest.see(matcher: SemanticsMatcher, what: String = matcher.description) = until(what) { any(matcher) }

    private fun ComposeUiTest.press(button: SemanticsMatcher, what: String = button.description) {
        until("$what can be pressed") { any(button and hasClickAction() and isEnabled()) }
        onAllNodes(button and hasClickAction() and isEnabled()).onLast().run {
            try { performScrollTo() } catch (_: AssertionError) { }
            performClick()
        }
        waitForIdle()
    }

    private fun ComposeUiTest.press(words: String) = press(hasText(words) or hasContentDescription(words), words)
    private fun ComposeUiTest.choose(words: String) = press(hasText(words) and hasAnyAncestor(hasTestTag(DROPDOWN_TAG)), words)
    private fun worksIn(name: String, where: String = "") = hasContentDescription("$name, Works in, $where", substring = true) and hasClickAction()

    /** The row of [name], which says [who] can use it. */
    private fun row(name: String, kind: String, who: String, form: Nadi2FormFactor) =
        if (form == Nadi2FormFactor.DESKTOP) hasText(name) and hasText(kind) and hasText(who.replaceFirstChar { it.uppercase() }) else hasText(name) and hasText("$kind, $who")

    private fun ComposeUiTest.shot(name: String) {
        val folder = System.getenv("NADI2_TEST_SHOTS")?.takeIf { it.isNotBlank() } ?: return
        waitForIdle()
        val roots = onAllNodes(isRoot())
        File(folder).mkdirs()
        roots.fetchSemanticsNodes().indices.forEach { at ->
            val image = Image.makeFromBitmap(roots[at].captureToImage().asSkiaBitmap())
            File(folder, if (at == 0) "$name.png" else "$name-over$at.png").writeBytes(image.encodeToData()!!.bytes)
        }
    }

    private val Nadi2FormFactor.short get() = if (this == Nadi2FormFactor.DESKTOP) "mac" else "iphone"

    /** The choice of who uses [name], from its page, which closes again. */
    private fun ComposeUiTest.chooseBots(name: String, form: Nadi2FormFactor, picture: String? = null, change: ComposeUiTest.() -> Unit) {
        press(hasText(name), name)
        press(hasText("All bots") and !hasText(name) or hasText("No bots") and !hasText(name) or hasText("1 bot") or hasText("2 bots") or hasText("Clerk") and !hasText(name), "the bots of $name")
        change()
        picture?.let { shot("$it-${form.short}") }
    }

    @Test
    fun addedListsWhatEachSpaceHas() {
        val aina = Person()
        aina.server(aina.home, "Price list")
        aina.server(aina.home, "Recipe box", listOf(aina.home))
        aina.skill(aina.work, "quote-writer", listOf(aina.work))
        aina.skill(aina.home, "packing-list", listOf(aina.home))
        aina.plugin(aina.home, "desk")
        aina.organizationServer("Company wiki")
        for (form in both) aina.open(form) {
            see(row("Price list", "MCP server", "all bots", form))
            see(worksIn("Price list", "All Spaces"))
            see(row("quote-writer", "Skill", "all bots", form))
            see(worksIn("quote-writer", "Only Work"))
            see(row("Company wiki", "MCP server", "all bots", form))
            see(hasText("Not in Work"))
            for (name in listOf("Recipe box", "packing-list", "desk")) see(hasContentDescription("Add $name to Work"))
            assertFalse(any(worksIn("Company wiki")), "nobody moves an organization's server from here")
            shot("1-added-work-${form.short}")
            go("Personal", form)
            for ((name, where) in listOf("Price list" to "All Spaces", "Recipe box" to "Only Personal", "packing-list" to "Only Personal", "desk" to "Only Personal")) see(worksIn(name, where))
            see(hasContentDescription("Add quote-writer to Personal"))
            shot("1-added-personal-${form.short}")
        }
    }

    @Test
    fun whereItWorksIsOneSpaceThenBothAndBack() {
        for (form in both) {
            val aina = Person()
            val all = listOf(aina.server(aina.work, "Price list", listOf(aina.work)), aina.skill(aina.work, "quote-writer", listOf(aina.work)), aina.plugin(aina.work, "desk"))
            aina.open(form) {
                for (item in all) {
                    see(worksIn(item.name, "Only Work"))
                    press(worksIn(item.name))
                    if (item.name == "quote-writer") shot("2-works-in-${form.short}")
                    choose("Choose Spaces")
                    see(hasText("Where ${item.name} works"))
                    press(hasText("Personal") and isToggleable(), "Personal")
                    if (item.name == "quote-writer") shot("3-choose-spaces-${form.short}")
                    press("Save")
                    see(worksIn(item.name) and isEnabled())
                    until("${item.name} is in both") { aina.where(item.id) == setOf(aina.home, aina.work) }
                    assertTrue(any(worksIn(item.name, "Personal and Work")) || any(worksIn(item.name, "2 Spaces")))
                    press(worksIn(item.name))
                    choose("All Spaces")
                    until("${item.name} is in all") { aina.where(item.id) == null }
                    see(worksIn(item.name, "All Spaces") and isEnabled())
                    press(worksIn(item.name))
                    choose("Only Work")
                    until("${item.name} is back") { aina.where(item.id) == setOf(aina.work) }
                    see(worksIn(item.name, "Only Work") and isEnabled())
                }
                go("Personal", form)
                for (item in all) see(hasContentDescription("Add ${item.name} to Personal"))
            }
        }
    }

    @Test
    fun twoAddedQuicklyBothStay() {
        for (form in both) {
            val aina = Person()
            val all = listOf(aina.server(aina.home, "Price list", listOf(aina.home)), aina.skill(aina.home, "quote-writer", listOf(aina.home)), aina.plugin(aina.home, "desk"))
            aina.open(form) {
                see(hasContentDescription("Add ${all.last().name} to Work") and isEnabled())
                shot("4-before-adding-${form.short}")
                for (item in all) {
                    press(hasContentDescription("Add ${item.name} to Work"), "Add ${item.name}")
                    see(hasText("Add ${item.name} to Work?"))
                    if (item == all[0]) shot("5-add-${form.short}")
                    press(hasText("Add"), "Add")
                }
                for (item in all) until("${item.name} is in both") { aina.where(item.id) == setOf(aina.home, aina.work) }
                for (item in all) see(worksIn(item.name) and isEnabled())
                see(row("Price list", "MCP server", "all bots", form))
                see(row("quote-writer", "Skill", "all bots", form))
                shot("6-added-${form.short}")
            }
        }
    }

    @Test
    fun botsChosenInOneSpaceLeaveTheOther() {
        for (form in both) {
            val aina = Person()
            val id = aina.server(aina.home, "Price list").id
            aina.open(form) {
                see(row("Price list", "MCP server", "all bots", form))
                chooseBots("Price list", form, "7-bots") { press(hasText("Clerk") and hasClickAction(), "Clerk") }
                until("Clerk is out") { aina.users(id, aina.work) == aina.workBots.take(2).toSet() }
                assertEquals(null, aina.users(id, aina.home), "every bot of Personal still has it")
            }
            // Read again by an app that was just opened, then after a change of Space.
            aina.open(form) {
                see(row("Price list", "MCP server", "2 bots", form))
                shot("8-bots-work-${form.short}")
                go("Personal", form)
                see(row("Price list", "MCP server", "all bots", form))
                shot("8-bots-personal-${form.short}")
                go("Work", form)
                see(row("Price list", "MCP server", "2 bots", form))
            }
        }
    }

    @Test
    fun allBotsAfterChoosingOpensNoOtherSpace() {
        for (form in both) {
            val aina = Person()
            val price = aina.server(aina.home, "Price list").id
            val notes = aina.server(aina.work, "Team notes", listOf(aina.work)).id
            runBlocking {
                aina.apps(aina.home).setBots(price, false, aina.homeBots.take(1)).value()
                aina.apps(aina.work).setBots(price, false, aina.workBots.take(1)).value()
                aina.apps(aina.work).setBots(notes, false, aina.workBots.take(1)).value()
                aina.apps(aina.work).setBots(notes, true, emptyList()).value()
            }
            aina.open(form) {
                see(row("Price list", "MCP server", "Proposal writer", form))
                press(hasText("Price list"), "Price list")
                press(hasText("Proposal writer") and !hasText("Price list"), "the bots")
                press(if (form == Nadi2FormFactor.DESKTOP) hasText("All bots") and hasAnyAncestor(hasTestTag(DROPDOWN_TAG)) else isToggleable() and !hasText("Proposal writer") and !hasText("Price checker") and !hasText("Clerk"), "All bots")
                until("every bot of Work has it") { aina.users(price, aina.work) == null }
                assertEquals(aina.homeBots.take(1).toSet(), aina.users(price, aina.home), "Personal keeps its choice")
                shot("9-all-bots-${form.short}")
            }
            val studio = aina.space("Studio")
            aina.bots(studio, "Sketcher")
            assertEquals(emptySet(), aina.users(price, studio), "a new Space starts with no bots")
            aina.open(form) {
                see(row("Price list", "MCP server", "all bots", form))
                go("Personal", form)
                see(row("Price list", "MCP server", "Travel planner", form))
                // Team notes has All bots on in Work, where it was chosen.
                press(hasContentDescription("Add Team notes to Personal"), "Add Team notes")
                see(hasText("Add Team notes to Personal?"))
                shot("10-add-after-choosing-${form.short}")
                press(hasText("Add"), "Add")
                until("Team notes is in both") { aina.where(notes) == setOf(aina.home, aina.work) }
                assertEquals(emptySet(), aina.users(notes, aina.home))
                see(row("Team notes", "MCP server", "no bots", form))
                shot("10-added-after-choosing-${form.short}")
                go("Studio", form)
                see(row("Price list", "MCP server", "no bots", form))
                shot("10-new-space-${form.short}")
            }
        }
    }

    @Test
    fun anOrganizationsServerIsOnlyRead() {
        val aina = Person()
        val id = aina.organizationServer("Company wiki")
        for (where in listOf(SpaceItem.Availability(true, listOf(aina.home)), SpaceItem.Availability(false, listOf(aina.home)))) {
            assertEquals(404, runBlocking { aina.spaces.place(aina.home, SpaceItem(SpaceItem.MCP_SERVER, id, "Company wiki"), where) }.status())
        }
        assertEquals(404, runBlocking { aina.apps(aina.home).setBots(id, false, aina.homeBots.take(1)) }.status())
        for (form in both) aina.open(form) {
            see(row("Company wiki", "MCP server", "all bots", form))
            assertFalse(any(worksIn("Company wiki")) || any(hasContentDescription("Add Company wiki", substring = true)))
            press(hasText("Company wiki"), "Company wiki")
            see(hasText("Bots that can use it") or hasText("All bots"))
            waitForIdle()
            assertFalse(any(hasText("Works in") and hasClickAction()), "nor from its page")
            assertFalse(any((hasText("All bots") or hasText("Bots that can use it")) and hasClickAction() and !hasText("Company wiki")), "nor is it offered to choose its bots")
            shot("11-organization-${form.short}")
        }
    }

    @Test
    fun aRefusalPutsTheOldChoiceBack() {
        for (form in both) {
            val aina = Person()
            val mine = aina.skill(aina.work, "quote-writer", listOf(aina.work))
            // A name is taken in the Spaces of its skill, so the second gets it once they share none.
            val other = aina.skill(aina.home, "price-writer", listOf(aina.home))
            runBlocking { aina.apps(aina.home).skills.rewrite(other.id, "---\nname: quote-writer\ndescription: Another\n---\n\nWords.\n").value() }
            val gone = aina.server(aina.work, "Price list", listOf(aina.work))
            aina.open(form) {
                see(worksIn("quote-writer", "Only Work"))
                see(worksIn("Price list", "Only Work"))
                press(worksIn("quote-writer"))
                choose("All Spaces")
                see(hasText("Another plugin there is already called quote-writer."))
                see(worksIn("quote-writer", "Only Work") and isEnabled())
                assertEquals(setOf(aina.work), aina.where(mine.id))
                shot("12-refused-${form.short}")
                // Another device moved it, so the server does not find it from here any more.
                runBlocking { aina.spaces.place(aina.work, gone, SpaceItem.Availability(false, listOf(aina.home))).value() }
                press(worksIn("Price list"))
                choose("All Spaces")
                see(hasContentDescription("Add Price list to Work") and isEnabled())
                assertFalse(any(worksIn("Price list")))
                assertEquals(setOf(aina.home), aina.where(gone.id))
                shot("12-moved-meanwhile-${form.short}")
            }
        }
    }
}
