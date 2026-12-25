package com.nadi2.client.ui.cards

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonPrimitive

/** The card that asks before a bot writes to addresses it has not written to before. */
@OptIn(ExperimentalTestApi::class)
class EmailCardUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val answers = mutableListOf<String>()

    @AfterTest
    fun stop() = scope.cancel()

    private fun ComposeUiTest.card(body: String, desktop: Boolean = true) {
        val detail = JsonPrimitive("Your order\n\n$body").toString()
        val part = ChatMessage.partOf(
            Nadi2Json.parseToJsonElement(
                """{"kind":"ask","text":"Allow Gmail send email?","approvalEffectId":"e","actions":[{"id":"allow","label":"Allow once"},{"id":"always","label":"Allow recipients for this bot"},{"id":"deny","label":"Deny"}],
                    "detail":$detail,"detailFormat":"text","emailEnvelope":{"to":["jo@example.org","mei@example.com"],"cc":["ops@example.com"]},"emailRecipients":["jo@example.org"]}""",
            ),
        ) as MessagePart.Ask
        val chat = FakeChat(emptyList())
        val cards = ChatCards(chat.chatApi(), chat.store(scope).also { it.start() }, scope, ServerRoute.entries.toSet(), onOpenPlace = { _, _ -> })
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = if (desktop) Nadi2FormFactor.DESKTOP else Nadi2FormFactor.TOUCH) {
                CompositionLocalProvider(LocalChatCards provides cards, LocalChatBot provides "b1") { AskCard(part, CardAccess.OPEN, null, { answers += it }, {}) }
            }
        }
    }

    @Test
    fun itSaysWhoGetsItAndWhoIsNew() = runComposeUiTest {
        card("Hi Jo,\n\nIt is ready.")
        for (text in listOf("Send email?", "To", "Cc", "jo@example.org", "mei@example.com", "ops@example.com", "Your order")) onNodeWithText(text).assertExists()
        // Only one of the three is new to the bot.
        onAllNodesWithText("New").assertCountEquals(1)
        onNodeWithText("Show more").assertDoesNotExist()
        onNodeWithText("Allow Gmail send email?").assertDoesNotExist()
        onNodeWithText("Allow recipients for this bot").performClick()
        waitForIdle()
        assertEquals(listOf("always"), answers)
    }

    @Test
    fun aLongEmailOpensOnRequest() = runComposeUiTest {
        card((1..20).joinToString("\n") { "Line $it" }, desktop = false)
        onNodeWithText("Line 20", substring = true).assertDoesNotExist()
        onNodeWithText("Show more").performClick()
        onNodeWithText("Line 20", substring = true).assertExists()
        onNodeWithText("Show less").performClick()
        onNodeWithText("Line 20", substring = true).assertDoesNotExist()
    }

    @Test
    fun theStartOfAnEmail() {
        assertEquals("a\nb", emailStart("a\nb"))
        assertEquals(8, emailStart((1..20).joinToString("\n")).lines().size)
        assertEquals(600, emailStart("x".repeat(2000)).length)
    }
}
