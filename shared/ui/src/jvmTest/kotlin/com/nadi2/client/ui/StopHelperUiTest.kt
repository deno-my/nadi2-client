package com.nadi2.client.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.cards.LocalRemoteImages
import com.nadi2.client.ui.cards.OpenHelper
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class StopHelperUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    @AfterTest
    fun stop() = scope.cancel()

    private val helper =
        """{"id":"h1","threadId":"t","seq":2,"role":"bot","blocks":[{"kind":"subagent","agentId":"a","name":"Hotel prices","task":"Compare three hotels","status":"running"}],"createdAt":"2026-12-09T10:02:00.000Z"}"""

    private fun show(test: androidx.compose.ui.test.ComposeUiTest, chat: FakeChat, canStop: Boolean) {
        val store = chat.store(scope).also { it.start() }
        test.setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalRemoteImages provides null) {
                    ChatScreen(store, row.header(), wide = true, onBack = {}, canStopHelpers = canStop)
                }
            }
        }
    }

    @Test
    fun aRunningHelpersStopNamesItsCard() = runComposeUiTest {
        val chat = FakeChat(listOf(FakeChat.message("m1", 1, "user", "Find a hotel"), helper))
        show(this, chat, canStop = true)
        waitUntilExactlyOneExists(hasText("Hotel prices"))
        onNodeWithText("Stop").performClick()
        waitUntil(timeoutMillis = 5_000) { chat.posted.any { it.first == "/api/app/thread/stop-helper" } }
        assertEquals("""{"botId":"${FakeChat.BOT}","messageId":"h1"}""", chat.posted.first { it.first == "/api/app/thread/stop-helper" }.second)
    }

    @Test
    fun aServerWithoutTheRouteOffersNoStop() = runComposeUiTest {
        show(this, FakeChat(listOf(helper)), canStop = false)
        waitUntilExactlyOneExists(hasText("Hotel prices"))
        onNodeWithText("Running").assertExists()
        onNodeWithText("Stop").assertDoesNotExist()
    }

    private val done =
        """{"id":"h2","threadId":"t","seq":2,"role":"bot","blocks":[{"kind":"subagent","agentId":"a","name":"Hotel prices","task":"Compare three hotels","status":"completed","result":"The **Areca** is cheapest","filesMessageId":"m1"}],"createdAt":"2026-12-09T10:02:00.000Z"}"""

    @Test
    fun withNoRoomBesideTheChatTheWorkOpensUnderItsCardAndCanBeAnswered() = runComposeUiTest {
        val chat = FakeChat(listOf(FakeChat.message("m1", 1, "user", "Find a hotel"), done))
        show(this, chat, canStop = true)
        waitUntilExactlyOneExists(hasText("Hotel prices"))
        onNodeWithText("Reply").assertDoesNotExist()
        onNodeWithText("Hotel prices").performClick()
        onNodeWithText("The Areca is cheapest").assertExists()
        onNodeWithText("View files in chat").assertExists()
        onNodeWithText("Reply").performClick()
        // The composer says what is answered, by the helper's name.
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Hotel prices").fetchSemanticsNodes().size == 2 }
    }

    @Test
    fun theWorkOpensBesideTheChatWhereThereIsRoom() = runComposeUiTest {
        val opened = mutableListOf<OpenHelper>()
        val store = FakeChat(listOf(done)).store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                ChatScreen(store, row.header(), wide = true, onBack = {}, onOpenHelper = { opened += it })
            }
        }
        waitUntilExactlyOneExists(hasText("Hotel prices"))
        onNodeWithText("Hotel prices").performClick()
        assertEquals(listOf(OpenHelper("h2", "a")), opened)
        onNodeWithText("Reply").assertDoesNotExist()
    }
}
