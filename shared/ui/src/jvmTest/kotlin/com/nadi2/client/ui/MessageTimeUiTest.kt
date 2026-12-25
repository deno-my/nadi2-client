package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.components.BUBBLE_TAG
import com.nadi2.client.ui.components.BUTTONS_TIME_TAG
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** The time beside a message's buttons on a computer. */
@OptIn(ExperimentalTestApi::class)
class MessageTimeUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val long = "A long message that fills its bubble to the edge. ".repeat(12).trim()
    private val now = Clock.System.now()
    private val old = now - 200.days
    private lateinit var labels: ChatTimeLabels

    @AfterTest
    fun stop() = scope.cancel()

    private fun ComposeUiTest.show(width: Dp, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP) {
        fun message(id: String, seq: Int, role: String, text: String, at: kotlin.time.Instant) =
            """{"id":"$id","threadId":"t","seq":$seq,"role":"$role","blocks":[{"kind":"text","text":"$text"}],"createdAt":"$at"}"""
        val chat = FakeChat(
            listOf(
                message("o1", 1, "user", "Old one $long", old), message("o2", 2, "bot", "Old two $long", old),
                message("n1", 3, "user", "New one", now), message("n2", 4, "bot", "New two", now),
            ),
        )
        val store = chat.store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                labels = chatTimeLabels()
                Box(Modifier.width(width)) { ChatScreen(store, row.header(), wide = form == Nadi2FormFactor.DESKTOP, onBack = {}) }
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("New two").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun ComposeUiTest.bubbles(): List<DpRect> = onAllNodesWithTag(BUBBLE_TAG).run { fetchSemanticsNodes().indices.map { get(it).getUnclippedBoundsInRoot() } }

    private fun ComposeUiTest.time() = onNodeWithTag(BUTTONS_TIME_TAG)

    private fun ComposeUiTest.buttons(label: String) = onAllNodesWithContentDescription(label).run { fetchSemanticsNodes().indices.map { get(it).getUnclippedBoundsInRoot() } }

    private infix fun DpRect.over(other: DpRect) = left < other.right && other.left < right && top < other.bottom && other.top < bottom

    /** The time alone, for a message of today and for one from months ago, and nothing moves for it. */
    @Test
    fun hoveringAMessageShowsItsTimeByTheButtonsAndMovesNothing() {
        for (width in listOf(1_000.dp, 390.dp)) runComposeUiTest {
            show(width)
            val before = bubbles()
            time().assertDoesNotExist()
            for ((text, at) in listOf("New one" to now, "New two" to now, "Old one" to old, "Old two" to old)) {
                onNodeWithText(text, substring = true).performMouseInput { moveTo(center) }
                waitForIdle()
                val expected = labels.time(at.toLocalDateTime(TimeZone.currentSystemDefault()).time)
                assertEquals(listOf(expected), time().fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }, "$text, $width")
                assertEquals(before, bubbles(), "$text, $width")
                val clock = time().getUnclippedBoundsInRoot()
                assertTrue(clock.left >= 0.dp && clock.right <= width && clock.bottom - clock.top <= 17.dp, "$text, $width: $clock")
                for (other in before + buttons("Reply") + buttons("Message options")) assertTrue(!(clock over other), "$text, $width: $clock over $other")
            }
            // It goes with the buttons.
            onAllNodes(isRoot())[0].performMouseInput { moveTo(Offset(1f, 1f)) }
            waitForIdle()
            time().assertDoesNotExist()
        }
    }

    @Test
    fun theTimeIsPastTheButtonsWhereThereIsRoomAndElseUnderThem() {
        for (width in listOf(1_000.dp, 390.dp)) runComposeUiTest {
            show(width)
            for ((text, mine) in listOf("Old one" to true, "Old two" to false)) {
                val message = onNodeWithText(text, substring = true)
                message.performMouseInput { moveTo(center) }
                waitForIdle()
                val at = message.getUnclippedBoundsInRoot()
                val clock = time().getUnclippedBoundsInRoot()
                val reply = buttons("Reply").minBy { kotlin.math.abs((it.top - at.top).value) }
                val more = buttons("Message options").minBy { kotlin.math.abs((it.top - reply.top).value) }
                if (width > 390.dp) {
                    assertEquals((reply.top + reply.bottom).value / 2, (clock.top + clock.bottom).value / 2, 1f)
                    assertTrue(if (mine) clock.right <= reply.left else clock.left >= more.right, "$text: $clock beside $reply")
                } else if (!mine) {
                    assertTrue(clock.top >= reply.bottom, "$text: $clock under $reply")
                }
            }
        }
    }

    @Test
    fun aPhoneShowsNoTimeThere() = runComposeUiTest {
        show(390.dp, Nadi2FormFactor.TOUCH)
        onNodeWithText("New two").performTouchInput { longClick() }
        time().assertDoesNotExist()
    }
}
