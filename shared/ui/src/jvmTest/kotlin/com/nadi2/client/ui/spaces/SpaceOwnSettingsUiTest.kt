package com.nadi2.client.ui.spaces

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AppApiAccountData
import com.nadi2.client.data.auth.AppApiAccountSettings
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.memory.AppApiMemory
import com.nadi2.client.data.memory.AppApiMemoryProvider
import com.nadi2.client.data.spaces.AppApiSpaces
import com.nadi2.client.data.vault.AppApiVault
import com.nadi2.client.ui.AccountDataViewModel
import com.nadi2.client.ui.AccountViewModel
import com.nadi2.client.ui.memory.MemorySettingsViewModel
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.vault.VaultViewModel
import io.ktor.http.HttpStatusCode
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SpaceOwnSettingsUiTest {
    private val server = SpacesServer("home" to "Personal", "work" to "Work")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        answer("GET /space-settings", "[]")
        answer("GET /memory-provider", "null")
        answer("GET /memory-provider/options", """[{"id":"notebook","displayName":"Notebook","fields":[{"key":"apiKey","label":"API key","kind":"secret","required":true}]}]""")
        answer("GET /vault", "[]")
    }

    @AfterTest
    fun stop() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun answer(call: String, body: String, status: HttpStatusCode = HttpStatusCode.OK) {
        server.answers[call] = status to body
    }

    private fun space(check: ComposeUiTest.(SpacesArea) -> Unit) = runComposeUiTest {
        val account = AccountViewModel(AppApiAccountSettings(server.transport(null)), { emptySet() }, { Nadi2Result.Success(null) }, {}, {}, {})
        val area = SpacesArea(
            SpacesViewModel(ChatListStore(server::transport, scope), shown = { "home" }, onShow = {}, onRemoved = { _, _ -> }, ownSettings = { scope ->
                SpaceOwnSettings(
                    AppApiSpaces(server::transport),
                    vaultOf = { id -> VaultViewModel(AppApiVault(server.transport(id), { emptyList() }), { AccountDataViewModel(AppApiAccountData(server.transport(null)), { Nadi2Result.Success(null) }, {}, it) }, scope = scope) },
                    memoryOf = { id -> MemorySettingsViewModel({ emptyList() }, { AppApiMemory(server.transport(id)) }, AppApiMemoryProvider(server.transport(id), ofSpace = true), scope) },
                    scope,
                )
            }),
            account,
        )
        area.open()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Column { area.pages().last().content() }
                area.Questions()
            }
        }
        waitUntilExactlyOneExists(hasText("Work"))
        onNodeWithText("Work").performClick()
        waitUntilExactlyOneExists(hasText("Settings for this Space"))
        check(area)
    }

    @Test
    fun aSpaceGetsAVaultOfItsOwnAndGivesItUpAfterAsking() = space { area ->
        waitUntil { onAllNodes(hasText("Customize")).fetchSemanticsNodes().size == 2 }
        answer("POST /space-settings", """["credentials"]""")
        onAllNodes(hasText("Customize"))[0].performClick()
        // The new vault opens, empty.
        waitUntilExactlyOneExists(hasText("Add item"))
        assertEquals("""POST /space-settings {"setting":"credentials","enabled":true}""", server.sent.single())
        area.back()
        waitUntilExactlyOneExists(hasText("Settings for this Space"))
        onNodeWithText("Vault").performClick()
        waitUntilExactlyOneExists(hasText("Use account settings"))

        answer("POST /space-settings", """{"message":"Boom"}""", HttpStatusCode.InternalServerError)
        onNodeWithText("Use account settings").performClick()
        onNodeWithText("Delete this Space's credentials?").assertExists()
        onNodeWithText("Delete").performClick()
        waitUntil { server.sent.size == 2 }
        waitForIdle()
        // It failed, so the vault is still there and the question with it.
        onNodeWithText("Delete this Space's credentials?").assertExists()
        answer("POST /space-settings", "[]")
        onNodeWithText("Delete").performClick()
        waitUntilExactlyOneExists(hasText("Settings for this Space"))
        assertEquals("""POST /space-settings {"setting":"credentials","enabled":false}""", server.sent.last())
    }

    @Test
    fun aSpaceConnectsAMemoryProviderOfItsOwn() = space { area ->
        waitUntilExactlyOneExists(hasText("Memory provider"))
        answer("POST /memory-provider", """{"provider":"notebook","settings":{},"defaultMemoryScope":"isolated"}""")
        onAllNodes(hasText("Customize"))[1].performClick()
        onNode(hasSetTextAction()).performTextInput("k-1")
        onNodeWithText("Connect").performClick()
        waitUntilExactlyOneExists(hasText("Notebook"))
        assertTrue(server.sent.single().startsWith("""POST /memory-provider {"scope":"space","provider":"notebook""""), server.sent.single())
        onNodeWithText("Memory provider").performClick()
        onNodeWithText("Use account settings").performClick()
        onNodeWithText("Disconnect this Space's memory provider?").assertExists()
        onNodeWithText("Disconnect").performClick()
        waitUntil { onAllNodes(hasText("Customize")).fetchSemanticsNodes().size == 2 }
        assertEquals("""POST /memory-provider/disconnect {"scope":"space"}""", server.sent.last())
        assertEquals(true, area.back())
    }

    @Test
    fun onlyTheOwnerIsShownTheMemoryProvider() {
        server.joined += "work"
        space {
            onNodeWithText("Vault").assertExists()
            waitForIdle()
            onNodeWithText("Memory provider").assertDoesNotExist()
        }
    }

    @Test
    fun settingsThatCannotBeReadCanBeTriedAgain() = runComposeUiTest {
        answer("GET /space-settings", """{"message":"Boom"}""", HttpStatusCode.InternalServerError)
        val model = SpaceOwnSettings(
            AppApiSpaces(server::transport), { VaultViewModel(AppApiVault(server.transport(it), { emptyList() }), { s -> AccountDataViewModel(AppApiAccountData(server.transport(null)), { Nadi2Result.Success(null) }, {}, s) }, scope = scope) },
            { error("not the owner") }, scope,
        )
        model.open("work", owned = false)
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) { Column { SpaceOwnSection(model) } } }
        waitUntilExactlyOneExists(hasText("Try again"))
        answer("GET /space-settings", "[]")
        onNodeWithText("Try again").performClick()
        waitUntilExactlyOneExists(hasText("Same as your account"))
    }
}
