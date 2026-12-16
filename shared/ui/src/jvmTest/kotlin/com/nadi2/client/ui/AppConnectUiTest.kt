package com.nadi2.client.ui

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.apps.AppConnections
import com.nadi2.client.data.apps.AppSignIn
import com.nadi2.client.data.apps.AppsApi
import com.nadi2.client.data.auth.BrowserAuthLauncher
import com.nadi2.client.data.auth.BrowserCallback
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.awaitCancellation
import kotlin.test.Test
import kotlin.test.assertEquals

/** An app's card in an open chat: whether it is connected comes from the server, not from the message. */
@OptIn(ExperimentalTestApi::class)
class AppConnectUiTest {
    private class Apps(var connected: Set<String> = emptySet(), private val refusal: Nadi2Error? = null) : AppsApi {
        var reads = 0

        override suspend fun connected(botId: String): Nadi2Result<Set<String>> {
            reads++
            return Nadi2Result.Success(connected)
        }

        override suspend fun connect(botId: String, appId: String): Nadi2Result<AppSignIn?> =
            refusal?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(AppSignIn("mobile-1", "https://notion.test"))

        override suspend fun complete(sessionId: String, code: String): Nadi2Result<Unit> {
            if (code != "c1") return Nadi2Result.Failure(Nadi2Error.Unexpected("wrong code"))
            connected = setOf("notion")
            return Nadi2Result.Success(Unit)
        }
    }

    private val card = """{"id":"m1","threadId":"t","seq":1,"role":"bot","blocks":[{"kind":"curated_app_connect","appId":"notion","name":"Notion"}],"botId":"${FakeChat.BOT}","createdAt":"2026-12-09T10:01:00.000Z"}"""

    private fun ComposeUiTest.open(api: Apps, message: String = card, browser: BrowserAuthLauncher? = BrowserAuthLauncher { null }) {
        val chat = FakeChat(listOf(message))
        setContent {
            val scope = rememberCoroutineScope()
            val store = remember { chat.store(scope).also { it.start() } }
            val apps = remember { AppConnections(api, FakeChat.BOT, browser) }
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                ChatScreen(store, ChatHeader("Nadi", botColor = null, group = false) {}, wide = true, onBack = {}, apps = apps)
            }
        }
    }

    @Test
    fun anAppConnectedBeforeShowsConnectedWhenTheChatOpens() = runComposeUiTest {
        open(Apps(connected = setOf("notion")))
        waitUntilAtLeastOneExists(hasText("Connected"), 5_000)
        onNodeWithText("Connect").assertDoesNotExist()
    }

    @Test
    fun connectingShowsConnected() = runComposeUiTest {
        open(Apps()) { BrowserCallback(AppConnections.REDIRECT_URI, "${AppConnections.REDIRECT_URI}?code=c1&state=mobile-1") }
        waitUntilAtLeastOneExists(hasText("Connect"), 5_000)
        onNodeWithText("Connect").performClick()
        waitUntilAtLeastOneExists(hasText("Connected"), 5_000)
    }

    @Test
    fun theCardIsBusyWhileItsPageIsOpen() = runComposeUiTest {
        open(Apps()) { awaitCancellation() }
        waitUntilAtLeastOneExists(hasText("Connect"), 5_000)
        onNodeWithText("Connect").performClick()
        waitUntilAtLeastOneExists(hasText("Connecting"), 5_000)
    }

    @Test
    fun whatCannotBeConnectedFromHereIsComingSoon() {
        val gmail = """{"id":"m1","threadId":"t","seq":1,"role":"bot","blocks":[{"kind":"app_connect","connectId":"c","name":"Gmail","description":"Read and send email.","status":"pending"}],"botId":"${FakeChat.BOT}","createdAt":"2026-12-09T10:01:00.000Z"}"""
        // An app of the other kind, then any app on a device with no sign-in page.
        for ((message, browser) in listOf(gmail to BrowserAuthLauncher { null }, card to null)) runComposeUiTest {
            open(Apps(), message, browser)
            waitUntilAtLeastOneExists(hasText("Coming soon"), 5_000)
            onNodeWithText("Coming soon").assertIsNotEnabled()
            onNodeWithText("Connect").assertDoesNotExist()
        }
    }

    @Test
    fun anAppTheServerCannotConnectFromHereTurnsComingSoon() = runComposeUiTest {
        open(Apps(refusal = Nadi2Error.Http(400, "Connect this app in the web app.", "APP_NEEDS_WEB")))
        waitUntilAtLeastOneExists(hasText("Connect"), 5_000)
        onNodeWithText("Connect").performClick()
        waitUntilAtLeastOneExists(hasText("Coming soon"), 5_000)
        onNodeWithText("Coming soon").assertIsNotEnabled()
        onNodeWithText("web app", substring = true).assertDoesNotExist()
    }

    @Test
    fun aChatWithoutAnAppCardDoesNotAsk() = runComposeUiTest {
        val api = Apps()
        open(api, FakeChat.message("m1", 1, "bot", "Hello"))
        waitUntilAtLeastOneExists(hasText("Hello"), 5_000)
        waitForIdle()
        assertEquals(0, api.reads)
    }
}
