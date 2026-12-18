package com.nadi2.client.ui.routines

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.ChatScreen
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.header
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test

/** A run's reply, opened from the run history, shows in its chat even when it is pages back. */
@OptIn(ExperimentalTestApi::class)
class JumpToReplyUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    @Test
    fun theChatOpensAtTheRunsReply() = runComposeUiTest {
        val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
        val chat = FakeChat((1..30).map { FakeChat.message("j$it", it, if (it % 2 == 0) "bot" else "user", "Line number $it") })
        val store = chat.store(scope).also { it.start() }
        var handled = 0
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                ChatScreen(store, row.header(), wide = true, onBack = {}, showHeader = false, jumpRequest = "j3", onJumpHandled = { handled++ })
            }
        }
        waitUntil(timeoutMillis = 8_000) { handled == 1 }
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithText("Line number 3").assertIsDisplayed() }.isSuccess }
    }
}
