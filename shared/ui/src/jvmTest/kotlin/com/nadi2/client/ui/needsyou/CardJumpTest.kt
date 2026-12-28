@file:OptIn(ExperimentalTestApi::class)

package com.nadi2.client.ui.needsyou

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.ChatScreen
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.header
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** The jump to a card while the chat is still coming in. */
class CardJumpTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Travel", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val card = """{"id":"c1","threadId":"t","seq":1,"role":"bot","botId":"${FakeChat.BOT}","runId":"r-c1","createdAt":"2026-12-09T10:01:00.000Z","blocks":[{"kind":"ask","text":"Which hotel first?","status":"pending","actions":[{"id":"a","label":"Areca"},{"id":"b","label":"Seven"}]}]}"""
    private val waiting = ""","activeRuns":[{"id":"r-c1","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"waiting_input","trigger":"user","createdAt":"2026-12-09T10:00:00.000Z"}]"""

    @AfterTest
    fun stop() = scope.cancel()

    private fun ComposeUiTest.rings() = onAllNodesWithTag(NEEDS_YOU_RING_TAG, useUnmergedTree = true).fetchSemanticsNodes().size

    /** A chat opened from what the device keeps hears of a bot at work a moment later, in any frame of the jump. */
    @Test
    fun aBotThatStartsMeanwhileDoesNotStopTheJump() {
        for (frames in 0..8) runComposeUiTest {
            val server = FakeChat(listOf(card, FakeChat.message("m2", 2, "bot", "I looked at the ferry times")), waiting)
            val store = server.store(scope).also { it.start() }
            var jump by mutableStateOf<String?>(null)
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                    Box(Modifier.requiredSize(390.dp, 700.dp)) {
                        ChatScreen(store, row.header(), wide = false, onBack = {}, jumpRequest = jump, jumpToCard = true, onJumpHandled = { jump = null })
                    }
                }
            }
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Areca").fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            mainClock.autoAdvance = false
            jump = "c1"
            repeat(frames) { mainClock.advanceTimeByFrame() }
            val before = store.state.value.runs.size
            server.event(10, "run.started", "{}", runId = "r2")
            val until = System.nanoTime() + 5_000_000_000
            while (store.state.value.runs.size == before && System.nanoTime() < until) Thread.sleep(2)
            assertTrue(store.state.value.runs.size > before, "the run was not heard of")
            var ringed = false
            repeat(80) {
                mainClock.advanceTimeByFrame()
                if (rings() > 0) ringed = true
            }
            assertTrue(ringed, "no ring when the bot starts in frame $frames")
            store.stop()
        }
    }
}
