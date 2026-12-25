package com.nadi2.client.ui.spaces

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.AppApiAccountData
import com.nadi2.client.data.auth.AppApiAccountSettings
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.memory.AppApiMemory
import com.nadi2.client.data.memory.AppApiMemoryProvider
import com.nadi2.client.data.spaces.AppApiSpaces
import com.nadi2.client.data.vault.AppApiVault
import com.nadi2.client.ui.AccountDataViewModel
import com.nadi2.client.ui.AccountViewModel
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.memory.MemorySettingsViewModel
import com.nadi2.client.ui.organization.flip
import com.nadi2.client.ui.organization.press
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.vault.VaultViewModel
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import io.ktor.http.HttpStatusCode
import java.util.concurrent.CopyOnWriteArrayList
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
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A space's people, its rules and what it has of its own, as its owner and as someone in it. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SpacePeopleUiTest {
    private val server = SpacesServer("home" to "Personal", "work" to "Work")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val left = CopyOnWriteArrayList<Pair<String, String>>()
    private val all = SpaceParts(ServerRoute.entries.toSet())

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        answer("GET /space-settings", "[]")
        answer("GET /memory-provider", "null")
        answer("GET /memory-provider/options", "[]")
        answer("GET /computer-size", """{"size":null,"available":["standard","large"],"canManage":true}""")
        people(owner = true)
        answer("GET /space-policy", policy())
        answer("POST /space-policy", policy())
    }

    @AfterTest
    fun stop() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun answer(call: String, body: String, status: HttpStatusCode = HttpStatusCode.OK) {
        server.answers[call] = status to body
    }

    private fun policy(canEdit: Boolean = true) =
        """{"model":null,"membersCreateBots":true,"allowedTools":null,"canEdit":$canEdit,"tools":[{"key":"app:mail","kind":"app","name":"Mail"},{"key":"mcp:m1","kind":"mcp","name":"House server"},{"key":"capability:c1","kind":"capability","name":"Charts"}]}"""

    private fun people(owner: Boolean, enrolls: Boolean? = false.takeIf { owner }) = answer(
        "GET /spaces/work/members",
        """{"members":[{"userId":"u1","name":"Aina","email":"aina@example.com","role":"owner"},{"userId":"u2","name":"Daniel","email":"daniel@example.com","role":"member"},{"userId":"u3","name":"Jo","email":"jo@else.org","role":"member","guest":true}],
            "canManage":$owner,"openInvites":0,"addable":[],"organizationName":"Bakery","spaceName":"Work"${enrolls?.let { ",\"enrollOrganizationMembers\":$it" }.orEmpty()}}""",
    )

    private val managed = ModelChoice("anthropic", "claude-big", "Claude Big", recommended = true, managed = true)

    private fun space(parts: SpaceParts = all, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, check: ComposeUiTest.(SpacesArea) -> Unit) = runComposeUiTest {
        val account = AccountViewModel(AppApiAccountSettings(server.transport(null)), { emptySet() }, { Nadi2Result.Success(null) }, {}, {}, {})
        val area = SpacesArea(
            SpacesViewModel(
                ChatListStore(server::transport, scope), shown = { "home" }, onShow = {}, onRemoved = { gone, next -> left += gone to next },
                ownSettings = { scope ->
                    SpaceOwnSettings(
                        AppApiSpaces(server::transport),
                        vaultOf = { id -> VaultViewModel(AppApiVault(server.transport(id), { emptyList() }), { AccountDataViewModel(AppApiAccountData(server.transport(null)), { Nadi2Result.Success(null) }, {}, it) }, scope = scope) },
                        memoryOf = { id -> MemorySettingsViewModel({ emptyList() }, { AppApiMemory(server.transport(id)) }, AppApiMemoryProvider(server.transport(id), ofSpace = true), scope) },
                        scope, parts,
                        areasOf = { _, setting -> OwnPage(setting) },
                    )
                },
                parts = parts,
                catalogOf = { ModelCatalog(listOf(managed, ModelChoice("openai", "own", "Own model", recommended = false)), "openai", "own") },
            ),
            account,
        )
        area.open()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                val menus = remember { MenuHost() }
                CompositionLocalProvider(LocalMenuHost provides menus) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { area.pages().last().content() }
                    area.Questions()
                    MenuLayer(menus)
                }
            }
        }
        waitFor("Work")
        press("Work")
        waitFor("Settings for this Space")
        check(area)
    }

    private class OwnPage(private val setting: String) : SettingsArea {
        override fun open() {}

        override fun back() = false

        @Composable
        override fun pages() = listOf(SettingsAreaPage(setting, setting) { Text("Page of $setting") })
    }

    private companion object {
        const val LIMITS = "While this is on, bots here can use only the tools that are on below. An app you connect yourself is turned on too."
    }

    private fun ComposeUiTest.tap(text: String) = press(text, last = true)

    @Test
    fun theOwnerTakesSomeoneOutAfterAsking() = space {
        waitFor("Daniel")
        assertFalse(shows("Leave Space"))
        assertFalse(shows("More for Aina"), "the owner is not taken out")
        onNodeWithContentDescription("More for Daniel").performClick()
        tap("Remove from Space")
        waitFor("Remove Daniel?")
        assertEquals(emptyList(), server.sent.toList())
        answer("POST /spaces/work/members/u2/remove", """{"code":"FORBIDDEN","status":403,"message":"No"}""", HttpStatusCode.Forbidden)
        tap("Remove")
        waitUntil(timeoutMillis = 10_000) { server.sent.size == 1 }
        waitForIdle()
        assertTrue(shows("Remove Daniel?"), "a refusal stays in the question")
        server.answers.remove("POST /spaces/work/members/u2/remove")
        tap("Remove")
        waitGone("Remove Daniel?")
        assertEquals("POST /spaces/work/members/u2/remove {}", server.sent.last())
    }

    @Test
    fun someoneInItLeavesAndChangesNothing() {
        server.joined += "work"
        people(owner = false)
        answer("GET /space-policy", policy(canEdit = false))
        answer("GET /computer-size", """{"size":"large","available":["standard","large"],"canManage":false}""")
        answer("POST /spaces/work/leave", """{"ok":true,"activeSpaceId":"home"}""")
        space {
            waitFor("Leave Space")
            for (hidden in listOf("More for Daniel", "Add everyone in the organization", "Rules for this Space", "Delete Space", "Rename")) assertFalse(shows(hidden), hidden)
            waitFor("Large")
            tap("Computer size")
            assertFalse(shows("Same as yours"), "the size is only read")
            tap("Leave Space")
            waitFor("Leave Work?")
            tap("Leave")
            waitUntil(timeoutMillis = 10_000) { left.isNotEmpty() }
        }
        assertEquals(listOf("work" to "home"), left.toList())
    }

    @Test
    fun whatTheServerHasNoRouteForIsNotShown() {
        space(SpaceParts()) {
            waitFor("Daniel")
            for (hidden in listOf("More for Daniel", "Add everyone in the organization", "Rules for this Space", "Models", "Approvals", "Voice", "Computer size")) assertFalse(shows(hidden), hidden)
        }
        server.joined += "work"
        people(owner = false)
        space(SpaceParts()) {
            waitFor("Daniel")
            assertFalse(shows("Leave Space"))
        }
    }

    @Test
    fun everyoneInTheOrganizationJoinsOnlyAfterTheWarning() = space {
        waitFor("Add everyone in the organization")
        flip("Add everyone in the organization")
        waitFor("Share Work with Bakery?")
        tap("Cancel")
        waitGone("Share Work with Bakery?")
        assertEquals(emptyList(), server.sent.toList())
        flip("Add everyone in the organization")
        people(owner = true, enrolls = true)
        tap("Share Space")
        waitGone("Share Work with Bakery?")
        assertEquals("""POST /spaces/work/enrollment {"spaceName":"Work","enabled":true}""", server.sent.single())
        flip("Add everyone in the organization")
        waitFor("Stop adding new members to Work?")
    }

    @Test
    fun theRulesAreSavedAsTheyChange() = space {
        waitFor("Rules for this Space")
        flip("Same model for every bot")
        // The owner's own model is not one the server runs for everyone, so the first of those is.
        waitFor("Claude Big")
        waitUntil(timeoutMillis = 10_000) { server.sent.size == 1 }
        assertEquals("""POST /space-policy {"model":{"provider":"anthropic","modelId":"claude-big"},"membersCreateBots":true,"allowedTools":null}""", server.sent.single())
        flip("Members can create bots")
        waitUntil(timeoutMillis = 10_000) { server.sent.size == 2 }
        tap("Limit tools")
        waitFor(LIMITS)
        assertFalse(shows("House server"))
        flip("Limit tools")
        waitFor("House server")
        flip("House server")
        waitUntil(timeoutMillis = 10_000) { server.sent.size == 4 }
        assertEquals("""POST /space-policy {"model":{"provider":"anthropic","modelId":"claude-big"},"membersCreateBots":false,"allowedTools":["app:mail","capability:c1"]}""", server.sent.last())
        it.back()
        waitFor("1 tool is off for every bot here")
    }

    @Test
    fun aRuleThatWasNotSavedGoesBack() = space {
        waitFor("Members can create bots")
        answer("POST /space-policy", """{"code":"INTERNAL","status":500,"message":"Boom"}""", HttpStatusCode.InternalServerError)
        tap("Limit tools")
        waitFor(LIMITS)
        flip("Limit tools")
        waitUntil(timeoutMillis = 10_000) { server.sent.isNotEmpty() }
        waitGone("House server")
    }

    @Test
    fun aSettingBecomesTheSpacesOwnAndGoesBack() = space { area ->
        waitFor("Voice")
        answer("POST /space-settings", """["voice"]""")
        // Models, approvals, vault and voice, as no memory provider can be chosen here.
        onAllNodesWithText("Customize").onLast().performScrollTo().performClick()
        waitFor("Page of voice")
        assertEquals("""POST /space-settings {"setting":"voice","enabled":true}""", server.sent.single())
        area.back()
        waitFor("Own settings")
        tap("Voice")
        waitFor("Page of voice")
        answer("POST /space-settings", "[]")
        tap("Use account settings")
        waitGone("Page of voice")
        waitGone("Own settings")
        assertEquals("""POST /space-settings {"setting":"voice","enabled":false}""", server.sent.last())
    }

    @Test
    fun theSizeOfTheSpacesComputersIsChosen() = space(form = Nadi2FormFactor.TOUCH) {
        waitFor("Computer size")
        tap("Computer size")
        waitFor("Standard")
        assertFalse(shows("Extra large"), "only what the server offers")
        answer("GET /computer-size", """{"size":"large","available":["standard","large"],"canManage":true}""")
        tap("Large")
        waitFor("Applies on next start.")
        assertEquals("""POST /computer-size {"scope":"space","size":"large"}""", server.sent.single())
    }
}
