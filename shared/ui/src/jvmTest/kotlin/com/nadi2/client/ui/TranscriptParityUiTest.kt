package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.AskAction
import com.nadi2.client.data.thread.ComputerAsk
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.cards.SETTLED_APPROVAL_TAG
import com.nadi2.client.ui.cards.SETTLED_DETAIL_TAG
import com.nadi2.client.ui.cards.SettledApprovalRow
import com.nadi2.client.ui.components.REACTIONS_TAG
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The chat shows a conversation as the current Nadi2 app does: what woke a bot stays hidden,
 * reactions are chips under the message they answer, and an answered permission is one quiet line
 * that opens to what it covered, while one still waiting keeps its full card.
 */
@OptIn(ExperimentalTestApi::class)
class TranscriptParityUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Ops", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    @AfterTest
    fun stop() = scope.cancel()

    private var seq = 0

    private fun message(role: String, vararg blocks: String, runId: String? = null, replyTo: String? = null): String {
        val id = "m${++seq}"
        val extra = (runId?.let { "\"runId\":\"$it\"," } ?: "") + (replyTo?.let { "\"replyToMessageId\":\"$it\"," } ?: "")
        return """{"id":"$id","threadId":"t","seq":$seq,"role":"$role","blocks":[${blocks.joinToString(",")}],$extra"createdAt":"2026-12-09T10:0${seq % 10}:00.000Z"}"""
    }

    private fun text(value: String) = """{"kind":"text","text":${JsonPrimitive(value)}}"""

    private fun approval(text: String, detail: String, answer: String?, format: String = "code", actions: String = """[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Deny"}]""") =
        """{"kind":"ask","approvalEffectId":"e$seq","text":${JsonPrimitive(text)},"detail":${JsonPrimitive(detail)},"detailFormat":"$format","actions":$actions,""" +
            (if (answer == null) """"status":"pending"}""" else """"status":"answered","answer":"$answer"}""")

    private fun ComposeUiTest.show(messages: List<String>, dark: Boolean = false, phone: Boolean = false, threadExtra: String = "") {
        val store = FakeChat(messages, threadExtra).store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = dark, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                ChatScreen(store, row.header(), wide = !phone, onBack = {})
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Ops", substring = true).fetchSemanticsNodes().isNotEmpty() && !store.state.value.loading }
        waitForIdle()
    }

    private fun ComposeUiTest.waitFor(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    // What woke the bot.

    @Test
    fun aRoutinesPromptStaysHiddenAndTheBotsReplyShows() = runComposeUiTest {
        show(
            listOf(
                message("user", """{"kind":"delivery"}""", text("Run routine \"Morning check\":\nCheck the disk.\n<untrusted_delivery_payload>{}</untrusted_delivery_payload>"), runId = "r1"),
                message("bot", text("The disk is 62% full."), runId = "r1"),
            ),
        )
        waitFor("The disk is 62% full.")
        onAllNodesWithText("Run routine", substring = true).assertCountEquals(0)
        onAllNodesWithText("untrusted_delivery_payload", substring = true).assertCountEquals(0)
    }

    // Reactions.

    private fun reacted(): List<String> {
        seq = 0
        return listOf(
            message("user", text("Is the disk fine?")),
            message("bot", text("The disk is 62% full.")),
            message("user", text("❤️"), replyTo = "m2"),
            message("user", text("❤️"), replyTo = "m2"),
            message("user", text("👍"), replyTo = "m1"),
            message("user", text("👍 thanks"), replyTo = "m2"),
        )
    }

    @Test
    fun aReactionIsAChipUnderItsMessageOnEitherSideInEveryLookAndForm() {
        for (dark in listOf(false, true)) for (phone in listOf(false, true)) runComposeUiTest {
            show(reacted(), dark = dark, phone = phone)
            waitFor("❤️ 2")
            // The emoji messages are gone; a reply with words stays a message.
            onAllNodesWithText("❤️").assertCountEquals(0)
            onNodeWithText("👍 thanks").assertExists()
            val chips = onAllNodesWithTag(REACTIONS_TAG).fetchSemanticsNodes().map { it.boundsInRoot }
            assertEquals(2, chips.size, "dark $dark, phone $phone")
            // Under the bot's message on its left, under the person's on their right.
            val heart = onNodeWithText("❤️ 2").getUnclippedBoundsInRoot()
            val bot = onNodeWithText("The disk is 62% full.").getUnclippedBoundsInRoot()
            assertTrue(heart.top >= bot.bottom && heart.left < bot.right, "heart at $heart, bubble $bot")
            val thumb = onNodeWithText("👍").getUnclippedBoundsInRoot()
            val asked = onNodeWithText("Is the disk fine?").getUnclippedBoundsInRoot()
            assertTrue(thumb.top >= asked.bottom && thumb.right > asked.left + (asked.right - asked.left) / 2, "thumb at $thumb, bubble $asked")
        }
    }

    // Answered permissions.

    private val command = "grep -rn \"isDeliveryMessage\" ~/code/app/src"

    @Test
    fun anAnsweredApprovalIsOneLineThatOpensToItsCommand() = runComposeUiTest {
        show(listOf(message("user", text("Find it.")), message("bot", approval("Run on your computer?", command, "allow"))))
        waitFor("Run on your computer")
        onAllNodesWithText("Run on your computer?").assertCountEquals(0)
        onNodeWithText("Allowed once").assertExists()
        onAllNodesWithText("Allow once").assertCountEquals(0)
        onNodeWithTag(SETTLED_DETAIL_TAG).assertDoesNotExist()
        val folded = onNodeWithTag(SETTLED_APPROVAL_TAG).getUnclippedBoundsInRoot()
        assertTrue(folded.bottom - folded.top < 32.dp, "a folded line is one row: $folded")
        onNodeWithText("Run on your computer").performClick()
        onNodeWithTag(SETTLED_DETAIL_TAG).assertExists()
        onNodeWithText(command).assertExists()
        onNodeWithText("Run on your computer").performClick()
        onNodeWithTag(SETTLED_DETAIL_TAG).assertDoesNotExist()
    }

    @Test
    fun severalAnsweredApprovalsInARowSitClose() = runComposeUiTest {
        show(
            listOf(
                message("user", text("Find it.")),
                message("bot", approval("Run on your computer?", "ls", "allow"), runId = "r"),
                message("bot", approval("Run on your computer?", "pwd", "allow"), runId = "r"),
                message("bot", approval("Allow Write file?", "~/notes.md", "always", actions = """[{"id":"allow","label":"Allow once"},{"id":"always","label":"Always allow this tool"},{"id":"deny","label":"Deny"}]"""), runId = "r"),
            ),
        )
        waitFor("Write file")
        val lines = onAllNodesWithTag(SETTLED_APPROVAL_TAG).fetchSemanticsNodes().map { it.boundsInRoot }.sortedBy { it.top }
        assertEquals(3, lines.size)
        for ((above, below) in lines.zipWithNext()) {
            assertTrue(below.top - above.bottom < 6f * density.density, "lines $above and $below are ${below.top - above.bottom}px apart")
        }
        onNodeWithText("Always allowed").assertExists()
    }

    @Test
    fun aPendingApprovalKeepsItsFullCardWithItsButtons() = runComposeUiTest {
        val waiting = ""","activeRuns":[{"id":"r9","botId":"${FakeChat.BOT}","threadId":"t","taskId":"k","status":"waiting_input","trigger":"user","routineId":null,"modelProvider":null,"modelId":null,"error":null,"startedAt":null,"completedAt":null,"createdAt":"2026-12-09T10:00:00.000Z"}]"""
        show(listOf(message("user", text("Clean up.")), message("bot", approval("Run on your computer?", "rm -rf build", null), runId = "r9")), threadExtra = waiting)
        waitFor("Run on your computer?")
        onNodeWithText("Allow once").assertExists()
        onNodeWithText("Deny").assertExists()
        onNodeWithText("rm -rf build").assertExists()
        onNodeWithTag(SETTLED_APPROVAL_TAG).assertDoesNotExist()
    }

    @Test
    fun aWrittenFileAndACopyAreQuietLinesTooAndTheCopyOpensToItsLines() = runComposeUiTest {
        val title = "Copy “visibility-rules-and-every-case-the-transcript-tests-hold-for-both-apps.md” to “Studio MacBook Pro”?"
        val lines = "From /workspace/notes/rules.md on the bot's computer\nTo ~/Documents/Notes/rules.md\n4.2 KB\nThis creates any missing folders."
        show(
            listOf(
                message("user", text("Write the note and copy it over.")),
                message("bot", approval("Allow Write file?", "~/code/app/notes.md\nA new file of 14 lines", "allow")),
                message("bot", approval(title, lines, "deny", format = "text")),
            ),
        )
        waitFor("Write file")
        onNodeWithText("Allowed once").assertExists()
        onNodeWithText("Denied").assertExists()
        val shown = title.removeSuffix("?")
        val folded = onNodeWithText(shown).getUnclippedBoundsInRoot()
        onNodeWithText(shown).performClick()
        onNodeWithText(lines).assertExists()
        // Folded, the long title keeps to one line; opened, it wraps.
        val opened = onNodeWithText(shown).getUnclippedBoundsInRoot()
        assertTrue(opened.bottom - opened.top > folded.bottom - folded.top, "folded $folded, opened $opened")
    }

    // Every outcome, in the app's words.

    private fun ComposeUiTest.settled(ask: MessagePart.Ask) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { SettledApprovalRow(ask, key = "k") }
    }

    private val actions = listOf(AskAction("allow", "Allow once"), AskAction("always", "Always allow this tool"), AskAction("run", "Allow for rest of this run"), AskAction("deny", "Deny"))

    private fun answered(answer: String?, actions: List<AskAction> = this.actions, expired: Boolean = false) =
        MessagePart.Ask("Run on your computer?", approval = true, actions = actions, detail = "ls", detailIsCode = true, answered = true, answer = answer, expired = expired)

    @Test
    fun eachOutcomeSaysWhatBecameOfThePermission() {
        val cases = listOf(
            answered("allow") to "Allowed once",
            answered("allow", listOf(AskAction("allow", "Allow in this space"), AskAction("deny", "Deny"))) to "Allowed in this space",
            answered("allow", listOf(AskAction("allow", "Apply now"), AskAction("deny", "Deny"))) to "Approved",
            answered("always") to "Always allowed",
            answered("always_any_site") to "Always allowed",
            answered("run") to "Allowed for this run",
            answered("deny") to "Denied",
            answered("allow", listOf(AskAction("allow", "Create space", "created"), AskAction("deny", "Deny"))) to "Created",
            answered("deny", listOf(AskAction("allow", "Allow once"), AskAction("deny", "Cancel", "cancelled"))) to "Cancelled",
            answered("allow", expired = true) to "Expired",
            answered(null) to "Answered",
        )
        for ((ask, words) in cases) runComposeUiTest {
            settled(ask)
            onNodeWithText("Run on your computer").assertExists()
            onNodeWithText(words).assertExists()
        }
    }

    @Test
    fun aComputerCallAnotherBotAskedForIsTitledByBothAndHidesWhyItAsked() = runComposeUiTest {
        settled(answered("allow").copy(computer = ComputerAsk("Agent-In", "Bobby", "Laptop", null, null), readOutsideContent = true))
        onNodeWithText("Bobby wants to run this on Laptop").assertExists()
        onAllNodesWithText("Asking because", substring = true).assertCountEquals(0)
    }

    @Test
    fun aLineWithNothingToShowDoesNotOpen() = runComposeUiTest {
        settled(answered("allow").copy(detail = null))
        onNodeWithText("Run on your computer").performClick()
        onNodeWithTag(SETTLED_DETAIL_TAG).assertDoesNotExist()
    }
}
