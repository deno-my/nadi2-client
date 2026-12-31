package com.nadi2.client.ui.spaces

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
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
        answer("GET /memory", "[]")
    }

    @AfterTest
    fun stop() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private fun answer(call: String, body: String, status: HttpStatusCode = HttpStatusCode.OK) {
        server.answers[call] = status to body
    }

    private fun space(section: String, check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val stage = SpaceSettingsStage(server, scope, "work", SpaceParts(), null, null)
        with(stage) { show(Nadi2FormFactor.DESKTOP) }
        openSection(section)
        check()
    }

    @Test
    fun aSpaceGetsAVaultOfItsOwnAndGivesItUpAfterAsking() = space("Vault") {
        waitUntilExactlyOneExists(hasText("Customize"))
        answer("POST /space-settings", """["credentials"]""")
        onNodeWithText("Customize").performClick()
        // The new vault opens, empty.
        waitUntilExactlyOneExists(hasText("Add item"))
        assertEquals("""POST /space-settings {"setting":"credentials","enabled":true}""", server.sent.single())
        openSection("General")
        openSection("Vault")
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
        waitUntilExactlyOneExists(hasText("Customize"))
        assertEquals("""POST /space-settings {"setting":"credentials","enabled":false}""", server.sent.last())
    }

    @Test
    fun aSpaceConnectsAMemoryProviderOfItsOwn() = space("Memory") {
        waitUntilExactlyOneExists(hasText("Memory provider"))
        answer("POST /memory-provider", """{"provider":"notebook","settings":{},"defaultMemoryScope":"isolated"}""")
        onNodeWithText("Customize").performClick()
        onNode(hasSetTextAction()).performTextInput("k-1")
        onNodeWithText("Connect").performClick()
        waitUntil(timeoutMillis = 10_000) { server.sent.isNotEmpty() }
        waitUntilExactlyOneExists(hasText("Notebook"))
        assertTrue(server.sent.single().startsWith("""POST /memory-provider {"scope":"space","provider":"notebook""""), server.sent.single())
        onNodeWithText("Memory provider").performClick()
        onNodeWithText("Use account settings").performClick()
        onNodeWithText("Disconnect this Space's memory provider?").assertExists()
        onNodeWithText("Disconnect").performClick()
        waitUntilExactlyOneExists(hasText("Customize"))
        assertEquals("""POST /memory-provider/disconnect {"scope":"space"}""", server.sent.last())
    }

    @Test
    fun onlyTheOwnerIsShownTheMemoryProvider() {
        server.joined += "work"
        space("Memory") {
            waitFor("Same as account")
            waitForIdle()
            onNodeWithText("Memory provider").assertDoesNotExist()
        }
    }

    @Test
    fun settingsThatCannotBeReadCanBeTriedAgain() {
        answer("GET /space-settings", """{"message":"Boom"}""", HttpStatusCode.InternalServerError)
        space("Vault") {
            waitUntilExactlyOneExists(hasText("Try again"))
            answer("GET /space-settings", "[]")
            onNodeWithText("Try again").performClick()
            waitUntilExactlyOneExists(hasText("Same as your account"))
        }
    }
}
