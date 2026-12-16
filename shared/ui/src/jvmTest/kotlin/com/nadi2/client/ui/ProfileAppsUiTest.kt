package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** "Connect apps" in a bot's profile leads to App Connect, inside the app. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ProfileAppsUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val bot = """{"id":"writer","spaceId":"home","name":"Writer","title":"","description":"","instructions":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,
        "sectionId":null,"archivedAt":null,"unread":false,"parentBotId":null,"memoryScope":null,"threadId":"t","preview":"hi","status":"idle","computerMode":"team",
        "updatedAt":"2026-12-10T08:15:00Z","createdAt":"2026-12-01T08:15:00Z","voiceId":null,"autoSpeak":false,"modelProvider":null,"modelId":null,"thinkingLevel":null,
        "teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false}"""

    private fun ComposeUiTest.shows(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun profile(form: Nadi2FormFactor, width: Int, test: ComposeUiTest.() -> Unit) = runDesktopComposeUiTest(width = width, height = 900) {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            when (val path = request.url.encodedPath.removePrefix("/api/app")) {
                "/spaces" -> respond(
                    """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,
                        "hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[$bot]}]}""",
                    HttpStatusCode.OK, json,
                )
                "/bots/writer" -> respond(bot, HttpStatusCode.OK, json)
                "/thread" -> respond("""{"threadId":"t","botId":"writer","cursor":0,"olderCursor":null,"messages":[]}""", HttpStatusCode.OK, json)
                else -> if (path.endsWith("/events")) respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
                else respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
            }
        }
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        runBlocking {
            tokens.saveToken(config, "t")
            session.restore()
        }
        val noBrowser = object : UriHandler {
            override fun openUri(uri: String) = error("opened $uri")
        }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                CompositionLocalProvider(LocalUriHandler provides noBrowser) {
                    Box(Modifier.requiredSize(width.dp, 900.dp)) {
                        HomeScreen(session, session.state.value as SessionState.SignedIn, start = HomeStart(chatWithBot = "writer", profileOfBot = "writer"))
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { shows("Connect apps") }
        waitForIdle()
        onNodeWithText("Coming soon", substring = true).assertDoesNotExist()
        onNodeWithText("Connect apps").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("App Connect").assertExists()
        onNodeWithText("Coming soon").assertExists()
        test()
        waitUntil(timeoutMillis = 5_000) { shows("Connect apps") }
    }

    @Test
    fun onAPhoneTheRowOpensAppConnectAndBackReturnsToTheProfile() = profile(Nadi2FormFactor.TOUCH, 390) {
        onNodeWithContentDescription("Back").performClick()
    }

    @Test
    fun onAComputerTheRowOpensAppConnectAndChatsReturnsToTheProfile() = profile(Nadi2FormFactor.DESKTOP, 1200) {
        onNodeWithContentDescription("Chats").performClick()
    }
}
