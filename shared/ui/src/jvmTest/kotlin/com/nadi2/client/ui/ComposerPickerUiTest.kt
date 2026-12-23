package com.nadi2.client.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInputSelection
import com.nadi2.client.data.apps.AccountKind
import com.nadi2.client.data.apps.AccountStatus
import com.nadi2.client.data.apps.AppAccount
import com.nadi2.client.data.apps.AppCatalog
import com.nadi2.client.data.apps.AppsState
import com.nadi2.client.data.apps.CatalogApp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.MentionApp
import com.nadi2.client.data.thread.Skill
import com.nadi2.client.data.thread.SlashAction
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.jsonPrimitive

@OptIn(ExperimentalTestApi::class)
class ComposerPickerUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val picked = mutableListOf<SlashAction>()
    private var chat = FakeChat()
    private val offers = ComposerOffers(
        skills = listOf(Skill("1", "weekly-report", "The Friday summary"), Skill("2", "pdf", "Read PDF files")),
        apps = listOf(MentionApp("n", "Notion", connected = true), MentionApp("o", "Outlook", connected = true, connectionId = "c-1"), MentionApp("l", "Linear", connected = false)),
        actions = listOf(SlashAction.CHAT_SETTINGS, SlashAction.GENERAL, SlashAction.USAGE),
        onAction = { picked += it },
    )

    @AfterTest
    fun stop() = scope.cancel()

    private fun composer(block: ComposeUiTest.(ChatDraft) -> Unit) = runComposeUiTest {
        val draft = ChatDraft()
        val store = chat.store(scope).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { ChatScreen(store, row.header(), wide = true, onBack = {}, draft = draft, offers = offers) }
        }
        block(draft)
    }

    private fun ComposeUiTest.type(text: String) = onNode(hasSetTextAction()).performTextInput(text)

    private fun ComposeUiTest.press(key: Key) = onNode(hasSetTextAction()).performKeyInput { pressKey(key) }

    private fun ComposeUiTest.sentText(): String {
        waitUntil(timeoutMillis = 5_000) { chat.sent.isNotEmpty() }
        return chat.sent.single().getValue("text").jsonPrimitive.content
    }

    @Test
    fun theKeysMovePickAndCloseTheMenu() = composer { draft ->
        type("/")
        onNodeWithTag(COMPOSER_PICKER_TAG).assertExists()
        onNodeWithText("weekly-report").assertIsSelected()
        press(Key.DirectionDown)
        onNodeWithText("pdf").assertIsSelected()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        onNodeWithText("Settings: Usage").assertIsSelected()
        press(Key.Escape)
        onNodeWithTag(COMPOSER_PICKER_TAG).assertDoesNotExist()
        assertEquals("/", draft.text.text.toString())
        assertEquals(emptyList(), chat.sent.toList())
    }

    @Test
    fun aPickedSkillIsAChipAndLeadsTheMessage() = composer { draft ->
        type("/pdf")
        press(Key.Enter)
        onNodeWithText("pdf").assertExists()
        assertEquals("", draft.text.text.toString())
        type("Make it")
        press(Key.Enter)
        assertEquals("/pdf\nMake it", sentText())
        onNodeWithText("pdf").assertDoesNotExist()
    }

    @Test
    fun aSkillComesOffWithItsButtonOrBackspaceAndCanGoAlone() = composer { draft ->
        type("/pdf")
        press(Key.Tab)
        onNodeWithContentDescription("Remove skill pdf").performClick()
        assertEquals(0, draft.skills.size)
        type("/wee")
        press(Key.Enter)
        press(Key.Backspace)
        assertEquals(0, draft.skills.size)
        type("/wee")
        press(Key.Enter)
        press(Key.Enter)
        assertEquals("/weekly-report", sentText())
    }

    @Test
    fun anActionRunsAndLeavesTheComposerEmpty() = composer { draft ->
        type("/usage")
        onNodeWithText("Settings: Usage").performClick()
        assertEquals(listOf(SlashAction.USAGE), picked)
        assertEquals("", draft.text.text.toString())
    }

    @Test
    fun compactIsSentAsAMessageOfItsOwnAndLeavesTheRestOfTheDraft() = composer { draft ->
        type("Then this")
        onNode(hasSetTextAction()).performTextInputSelection(TextRange(0))
        type("/comp ")
        onNode(hasSetTextAction()).performTextInputSelection(TextRange(5))
        onNodeWithText("Sums up the chat so far").assertExists()
        onNodeWithText("Compact").performClick()
        assertEquals("/compact", sentText())
        assertEquals("Then this", draft.text.text.toString().trim())
        assertEquals(emptyList(), picked)
    }

    @Test
    fun compactIsNotOfferedWhileTheBotIsAtWork() {
        chat = FakeChat(threadExtra = ""","activeRuns":[{"id":"r1","taskId":"k1","botId":"${FakeChat.BOT}","threadId":"t","status":"running","trigger":"user","createdAt":"2026-12-09T10:02:30.000Z"}]""")
        composer {
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Working", substring = true).fetchSemanticsNodes().isNotEmpty() }
            type("/")
            onNodeWithText("Chat Settings").assertExists()
            onNodeWithText("Compact").assertDoesNotExist()
        }
    }

    @Test
    fun anAppIsNamedInTheTextAndTheServerIsToldOfAConnection() = composer { draft ->
        type("Any mail? @out")
        onNodeWithText("Notion").assertDoesNotExist()
        press(Key.Enter)
        assertEquals("Any mail? @Outlook ", draft.text.text.toString())
        onNodeWithTag(COMPOSER_PICKER_TAG).assertDoesNotExist()
        press(Key.Enter)
        assertEquals("Any mail?", sentText())
        assertEquals("""[{"kind":"connector","id":"c-1"}]""", chat.sent.single().getValue("mentions").toString())
    }

    @Test
    fun theAppsAreThoseThisBotCanUseAndTheWorkingOnesComeFirst() {
        val state = AppsState(
            AppCatalog(apps = listOf(CatalogApp("linear", "Linear", "work"), CatalogApp("outlook", "Outlook", "work"))),
            listOf(
                AppAccount("1", "linear", "me", AccountStatus.NEEDS_SIGN_IN, allBots = true),
                AppAccount("2", "outlook", "me@work", allBots = true, kind = AccountKind.MICROSOFT),
                AppAccount("3", null, "Our server", botIds = listOf("other")),
            ),
        )
        assertEquals(listOf("Outlook" to "2", "Linear" to null), state.mentions("bot").map { it.name to it.connectionId })
        assertEquals(listOf("Outlook", "Our server", "Linear"), state.mentions(null).map { it.name })
    }
}
