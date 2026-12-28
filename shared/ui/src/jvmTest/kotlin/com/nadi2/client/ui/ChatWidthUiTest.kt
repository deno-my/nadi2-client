package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import io.ktor.http.HttpStatusCode
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** How wide the messages, the message box and each message get, for the width there is. */
@OptIn(ExperimentalTestApi::class)
class ChatWidthUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stop() = scope.cancel()

    private val asked = "Asked " + ("about the weekend and the ferry ".repeat(20)).trimEnd()
    private val said = "Said " + ("that the ferry leaves at nine and ".repeat(20)).trimEnd()
    private val answered = "Answered " + ("what was said about the ferry ".repeat(20)).trimEnd()
    private val lines = listOf(
        FakeChat.message("m1", 1, "bot", answered),
        """{"id":"m2","threadId":"t","seq":2,"role":"user","blocks":[{"kind":"text","text":"$asked"}],"replyToMessageId":"m1","replyPreview":{"role":"bot","text":"$answered"},"createdAt":"2026-12-09T10:02:00.000Z"}""",
        FakeChat.message("m3", 3, "bot", said),
        """{"id":"m4","threadId":"t","seq":4,"role":"bot","blocks":[{"kind":"bot_message_sent","toBotId":"otto","toBotName":"Otto","text":"$said"}],"runId":"r1","createdAt":"2026-12-09T10:04:00.000Z"}""",
    )

    /** The plan has ended, so a card on the message box says so. */
    private val ended = ""","run":{"id":"r1","userId":"u1","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"failed","trigger":"user","createdAt":"2026-12-09T10:05:00.000Z","error":"$PAUSED"}"""

    private fun ComposeUiTest.show(form: Nadi2FormFactor, width: Dp, wide: Boolean) {
        val fake = FakeChat(lines, threadExtra = ended)
        fake.answers["/api/app/thread/peer-messages"] = HttpStatusCode.OK to
            """{"olderCursor":null,"peerBotName":"Otto","messages":[{"messageId":"m4","seq":4,"direction":"sent","peerBotId":"otto","peerBotName":"Otto","text":"$said","blocks":[],"createdAt":"2026-12-09T10:04:00.000Z"}]}"""
        val store = fake.store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = true) {
                // Half the pixels, so that a wide window fits the test's.
                CompositionLocalProvider(LocalDensity provides Density(0.5f)) {
                    Box(Modifier.size(width, 1400.dp)) {
                        ChatScreen(store, ChatHeader("Ops", "#2A92FE", group = false, avatar = {}), wide = wide, onBack = {}, knownBots = listOf(ChatMember("otto", "Otto", "#FF781C")))
                    }
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(said).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    /** In points of the chat, which are half the test's. */
    private fun ComposeUiTest.bounds(node: SemanticsNodeInteraction): Pair<Float, Float> =
        with(node.fetchSemanticsNode()) { (positionInRoot.x / 0.5f) to (size.width / 0.5f) }

    private fun ComposeUiTest.bubble(text: String, within: String? = null) = bounds(onNode(hasTestTag(BUBBLE_TAG) and (if (within == null) hasAnyAncestor(hasTestTag(PEER_CHAT_TAG)).not() else hasAnyAncestor(hasTestTag(within))) and hasAnyDescendant(hasText(text)), useUnmergedTree = true))

    private fun near(expected: Float, actual: Float, what: String) = assertEquals(expected, actual, 2.5f, what)

    /** The column is [column] wide and in the middle, and a message in it at most the least of its share and [cap]. */
    private fun check(form: Nadi2FormFactor, window: Dp, wide: Boolean, column: Float, share: Pair<Float, Float>, cap: Float = Float.POSITIVE_INFINITY, peers: Float = 0.70f) = runComposeUiTest {
        show(form, window, wide)
        val at = "$form $window"
        val left = (window.value - column) / 2
        val (user, bot) = min(column * share.first, cap) to min(column * share.second, cap)
        // The card on the message box, and the box.
        val box = bounds(onNodeWithTag(MESSAGE_BOX_TAG))
        val paused = bounds(onNodeWithText(PAUSED, useUnmergedTree = true))
        if (wide) {
            near(left, box.first, "$at box starts")
            near(column, box.second, "$at box")
            near(left + 14, paused.first, "$at paused card starts")
        }
        val said = bubble(said)
        near(left, said.first, "$at bot starts")
        near(bot, said.second, "$at bot")
        val asked = bubble(asked)
        near(left + column, asked.first + asked.second, "$at person ends")
        near(user, asked.second, "$at person")
        // The answered passage over it is as wide: its mark and the space between, then its words.
        val quote = bounds(onAllNodesWithText(answered, useUnmergedTree = true).let { all -> all[(0 until all.fetchSemanticsNodes().size).minBy { all[it].fetchSemanticsNode().size.height }] })
        near(left + column - 4, quote.first + quote.second, "$at quote ends")
        near(user - 28, quote.second, "$at quote")

        onNodeWithContentDescription("Messaged Otto").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag(BUBBLE_TAG) and hasAnyAncestor(hasTestTag(PEER_CHAT_TAG)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
        val peer = bubble(this@ChatWidthUiTest.said, within = PEER_CHAT_TAG)
        // A phone shows it in a sheet, which is as wide as the test's window lets it be.
        val pane = bounds(onNodeWithTag(PEER_CHAT_TAG))
        val peerColumn = if (wide) column else pane.second - 32
        near(pane.first + (pane.second + peerColumn) / 2, peer.first + peer.second, "$at bots' chat ends")
        near(min(peerColumn * peers, cap), peer.second, "$at bots' chat")
    }

    @Test
    fun aWideWindowHasTheWebsColumnAndNoWiderMessages() = check(Nadi2FormFactor.DESKTOP, 1500.dp, wide = true, column = 960f, share = 0.70f to 0.85f, cap = 624f)

    /** 64 of it is the space at the sides. Nothing reaches a limit. */
    @Test
    fun aNarrowWindowSharesOutWhatItHas() = check(Nadi2FormFactor.DESKTOP, 664.dp, wide = true, column = 600f, share = 0.70f to 0.85f, cap = 624f)

    /** Between the two limits a message has its share until that is more than 624. */
    @Test
    fun aMiddlingWindowHasOnlyItsLongestMessagesCut() = check(Nadi2FormFactor.DESKTOP, 864.dp, wide = true, column = 800f, share = 0.70f to 0.85f, cap = 624f)

    @Test
    fun aPhoneIsAsItWas() = check(Nadi2FormFactor.TOUCH, 390.dp, wide = false, column = 390f - 2 * SIDE, share = 0.82f to 0.90f, peers = 0.85f)

    /** An iPad, or a phone on its side with the chat list hidden. */
    @Test
    fun aWideTouchScreenIsAsItWas() = check(Nadi2FormFactor.TOUCH, 1100.dp, wide = true, column = 720f, share = 0.82f to 0.90f, peers = 0.85f)

    private companion object {
        const val SIDE = 20f
        const val PAUSED = "Your subscription has ended, so your bots are paused. Resubscribe to keep running bots."
    }
}
