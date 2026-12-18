package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

@OptIn(ExperimentalTestApi::class)
class UnreadJumpUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private fun bot(i: Int, name: String, unread: Boolean, snoozed: Boolean = false) =
        """{"id":"b$i","spaceId":"home","name":"$name","title":"","color":"#2A92FE","notifyOnFinish":true,"pinned":false,"sectionId":null,"unread":$unread,
            "snoozedUntil":${if (snoozed) "\"${Clock.System.now() + 30.days}\"" else "null"},"parentBotId":null,"preview":"hi","status":"idle","updatedAt":"2026-12-${(30 - i).toString().padStart(2, '0')}T01:00:00Z"}"""

    private fun ComposeUiTest.show() {
        val bots = (1..14).map { bot(it, if (it == 13) "Editor" else "Bot $it", unread = it == 13) } + bot(15, "Sleeper", unread = true, snoozed = true)
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            when (request.url.encodedPath.removePrefix("/api/app")) {
                "/spaces" -> respond(
                    """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[{"id":"home","name":"Home","isDefault":true,
                        "hasContent":true,"groups":[],"externalConversations":[],"botSections":[],"bots":[${bots.joinToString(",")}]}]}""",
                    HttpStatusCode.OK, json,
                )
                else -> respond("""{"ok":true}""", HttpStatusCode.OK, json)
            }
        }
        val store = ChatListStore({ AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = engine) }, scope)
        runBlocking { store.refresh() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                Box(Modifier.size(390.dp, 700.dp)) { ChatListPane(store, wide = false, onOpenChat = {}) }
            }
        }
    }

    @Test
    fun aPillCountsTheUnreadChatBelowAndBringsItIntoView() = runComposeUiTest {
        show()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Bot 1").fetchSemanticsNodes().isNotEmpty() }
        // The snoozed chat is unread too, but does not count.
        onNodeWithContentDescription("1 unread, below").assertExists().performClick()
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithText("Editor").assertIsDisplayed() }.isSuccess }
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithContentDescription("1 unread, below").assertDoesNotExist() }.isSuccess }
        onNodeWithContentDescription("1 unread, above").assertDoesNotExist()
    }
}
