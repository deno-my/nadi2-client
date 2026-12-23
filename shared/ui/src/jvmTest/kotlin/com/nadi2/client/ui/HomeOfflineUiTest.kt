package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A window that lost the server says so once, wherever the list and the chat stand. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class HomeOfflineUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun ComposeUiTest.home(listOpen: Boolean, openBot: String?, threadEvents: MockRequestHandleScope.() -> HttpResponseData = { respond("", HttpStatusCode.ServiceUnavailable) }) {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            when (request.url.encodedPath.removePrefix("/api/app")) {
                "/spaces" -> respond(
                    """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,
                        "hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[{"id":"writer","spaceId":"home","name":"Writer","title":"","color":"#2A92FE",
                        "notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":false,"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-10T01:00:00Z"}]}]}""",
                    HttpStatusCode.OK, json,
                )
                "/thread" -> respond("""{"threadId":"t","botId":"writer","cursor":0,"olderCursor":null,"messages":[]}""", HttpStatusCode.OK, json)
                "/thread/events" -> threadEvents()
                "/notifications/events" -> respond("", HttpStatusCode.ServiceUnavailable)
                else -> respond("""{"code":"NOT_FOUND","status":404,"message":"Not found"}""", HttpStatusCode.NotFound, json)
            }
        }
        val config = Nadi2Config()
        val tokens = SessionTokenStore(InMemorySecureStore())
        val session = SessionManager(tokens, browser = { null }, defaultConfig = config, engine = engine)
        runBlocking {
            tokens.saveToken(config, "t")
            tokens.saveLastServer(config)
            session.restore()
        }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(1100.dp, 700.dp)) {
                    HomeScreen(
                        session, session.state.value as SessionState.SignedIn,
                        preferences = InMemoryLocalPreferences(mapOf(SidebarViewModel.KEY_EXPANDED to listOpen)),
                        start = HomeStart(chatWithBot = openBot),
                    )
                }
            }
        }
        if (openBot != null) waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Message Writer") or hasContentDescription("Message Writer")).fetchSemanticsNodes().isNotEmpty() }
        // The live connection has to stay down for a few seconds first.
        waitUntil(timeoutMillis = 10_000) { notices() > 0 }
        waitForIdle()
    }

    @Test
    fun aChatStillConnectedSaysItForTheList() = runComposeUiTest {
        home(listOpen = false, openBot = "writer", threadEvents = { respond(ByteChannel(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream")) })
        assertEquals(1, notices())
    }

    private fun ComposeUiTest.notices() = onAllNodesWithText("Can’t reach Nadi Bot.", substring = true).fetchSemanticsNodes().size

    @Test
    fun anEmptyPaneSaysIt() = runComposeUiTest {
        home(listOpen = true, openBot = null)
        assertEquals(1, notices())
    }

    @Test
    fun anOpenChatSaysIt() = runComposeUiTest {
        home(listOpen = true, openBot = "writer")
        assertEquals(1, notices())
    }

    @Test
    fun theChatSaysItWhenTheListIsCollapsed() = runComposeUiTest {
        home(listOpen = false, openBot = "writer")
        assertEquals(1, notices())
    }
}
