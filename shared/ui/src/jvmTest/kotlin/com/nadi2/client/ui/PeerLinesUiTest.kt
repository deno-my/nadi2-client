package com.nadi2.client.ui

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Messages between two bots show as the web app shows them: small grey lines on the right with the
 * other bot's avatar, never what one bot said to the other as a bubble, and receipts in a row with
 * one bot as one "N messages with X" line. Each is a button (what it opens is in [PeerChatUiTest]).
 * Same on a Mac and an iPhone.
 */
@OptIn(ExperimentalTestApi::class)
class PeerLinesUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Ops", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    @AfterTest
    fun stop() = scope.cancel()

    private var seq = 0

    private fun message(role: String, vararg blocks: String, runId: String? = null): String {
        val id = "m${++seq}"
        val extra = runId?.let { "\"runId\":\"$it\"," } ?: ""
        return """{"id":"$id","threadId":"t","seq":$seq,"role":"$role","blocks":[${blocks.joinToString(",")}],$extra"createdAt":"2026-12-09T10:0${seq % 10}:00.000Z"}"""
    }

    private fun text(value: String) = """{"kind":"text","text":${JsonPrimitive(value)}}"""
    private fun sent(to: String, value: String) = """{"kind":"bot_message_sent","toBotId":"${to.lowercase()}","toBotName":"$to","text":${JsonPrimitive(value)}}"""
    private fun received(from: String, value: String) =
        """{"kind":"bot_message_received","fromBotId":"${from.lowercase()}","fromBotName":"$from","text":${JsonPrimitive(value)},"intent":"result"}"""

    private val report = "## Otto report\n\n- **Disk** 62% full\n- Backups ran at 02:00"

    private fun chat(): List<String> {
        seq = 0
        return listOf(
            message("user", text("Ask Otto for the report, then copy the file.")),
            message("bot", sent("Otto", report), runId = "r1"),
            message("bot", text("Asked Otto."), runId = "r1"),
            message("bot", received("Otto", report), runId = "r2"),
            message("bot", text("Otto says the disk is 62% full."), runId = "r2"),
            message("bot", sent("Copier", "Copy report.txt to the shared folder."), runId = "r3"),
            message("bot", sent("Copier", "Also keep a copy in Archive."), runId = "r4"),
            message("bot", sent("Copier", "Tell me when it is done."), runId = "r5"),
        )
    }

    private fun ComposeUiTest.show(phone: Boolean, dark: Boolean = false) {
        val store = FakeChat(chat()).store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = dark, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                ChatScreen(store, row.header(), wide = !phone, onBack = {})
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Asked Otto.").fetchSemanticsNodes().isNotEmpty() && !store.state.value.loading }
        waitForIdle()
    }

    private fun ComposeUiTest.save(name: String) {
        val folder = System.getenv("NADI2_PEER_SHOTS")?.takeIf { it.isNotBlank() } ?: return
        File(folder).mkdirs()
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(folder, "$name.png"))
    }

    @Test
    fun peerMessagesAreLinesOnTheRightAndEachIsAButton() {
        for (phone in listOf(false, true)) for (dark in listOf(false, true)) runComposeUiTest {
            show(phone, dark)
            val form = if (phone) "iphone" else "mac"
            // What the bots said to each other is no bubble.
            onAllNodesWithText("Otto report", substring = true).assertCountEquals(0)
            onAllNodesWithText("Copy report.txt", substring = true).assertCountEquals(0)
            onNodeWithContentDescription("Messaged Otto").assertExists()
            onNodeWithContentDescription("Message from Otto").assertExists()
            // The relayed reply stays a bubble, under its line.
            val from = onNodeWithContentDescription("Message from Otto").getUnclippedBoundsInRoot()
            val relay = onNodeWithText("Otto says the disk is 62% full.").getUnclippedBoundsInRoot()
            assertTrue(relay.top >= from.bottom, "line $from, reply $relay")
            // On the right.
            val user = onNodeWithText("Ask Otto for the report, then copy the file.").getUnclippedBoundsInRoot()
            assertTrue(from.right >= user.right - 40.dp, "line $from, user bubble $user")

            onNodeWithContentDescription("3 messages with Copier").assertExists()
            onAllNodesWithContentDescription("Messaged Copier").assertCountEquals(0)
            save("peer-lines-$form-${if (dark) "dark" else "light"}")
            for (line in listOf("Messaged Otto", "Message from Otto", "3 messages with Copier")) {
                val button = onNode(hasContentDescription(line) and hasClickAction())
                button.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                if (phone) assertTrue(button.getUnclippedBoundsInRoot().height >= 44.dp, line)
            }
        }
    }

    /** What one bot sends another while the chat is open has its line at once, on a Mac as on an iPhone. */
    @Test
    fun aBotMessageThatArrivesHasItsLineToo() {
        for (phone in listOf(false, true)) runComposeUiTest {
            seq = 0
            val chat = FakeChat(listOf(message("user", text("Good morning"))))
            val store = chat.store(scope).also { it.start() }
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                    ChatScreen(store, row.header(), wide = !phone, onBack = {})
                }
            }
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Good morning").fetchSemanticsNodes().isNotEmpty() }
            chat.event(10, "thread.message.created", """{"messageId":"n1","role":"bot","blocks":[${received("Otto", report)}]}""", runId = "r2")
            chat.event(11, "thread.message.created", """{"messageId":"n2","role":"bot","blocks":[${text("Otto says all is well.")}]}""", runId = "r2")
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Otto says all is well.").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithContentDescription("Message from Otto").assertExists()
            onAllNodesWithText("Otto report", substring = true).assertCountEquals(0)
        }
    }
}
