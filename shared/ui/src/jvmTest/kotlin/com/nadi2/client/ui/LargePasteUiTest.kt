package com.nadi2.client.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextRange
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.AttachmentLimits
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

@OptIn(ExperimentalTestApi::class)
class LargePasteUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Nadi", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val long = "x".repeat(LARGE_PASTE_THRESHOLD + 1)

    @AfterTest
    fun stop() = scope.cancel()

    private fun files(limits: AttachmentLimits = AttachmentLimits()) =
        ComposerFiles(ChatTarget(FakeChat.BOT), scope, { _, _, _, _, _ -> Nadi2Result.Failure(Nadi2Error.Network("offline")) }, { limits })

    private fun composer(files: ComposerFiles, block: androidx.compose.ui.test.ComposeUiTest.(ChatDraft) -> Unit) = runComposeUiTest {
        val draft = ChatDraft(files)
        val store = FakeChat().store(scope, files = files).also { it.start() }
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { ChatScreen(store, row.header(), wide = true, onBack = {}, draft = draft) }
        }
        block(draft)
    }

    @Test
    fun aLongPasteCanGoAsAFileAndTheTextIsAsItWas() = composer(files()) { draft ->
        onNode(hasSetTextAction()).performTextInput("Read this: ")
        onNodeWithText("Attach as file").assertDoesNotExist()
        onNode(hasSetTextAction()).performTextInput(long)
        onNodeWithText("Attach as file").performClick()
        assertEquals("Read this: ", draft.text.text.toString())
        assertEquals(TextRange(11), draft.text.selection)
        assertEquals(listOf("pasted-text.txt" to 4_001L), draft.files!!.state.value.files.map { it.name to it.size })
        onNodeWithText("Attach as file").assertDoesNotExist()
    }

    @Test
    fun itStaysInTheMessageWhenKeptOrWhenTheTextChanges() = composer(files()) { draft ->
        onNode(hasSetTextAction()).performTextInput(long)
        onNodeWithText("Keep inline").performClick()
        onNodeWithText("Keep inline").assertDoesNotExist()
        onNode(hasSetTextAction()).performTextInput(long)
        onNodeWithText("Keep inline").assertExists()
        onNode(hasSetTextAction()).performTextInput("!")
        onNodeWithText("Keep inline").assertDoesNotExist()
        assertEquals(8_003, draft.text.text.length)
    }

    @Test
    fun aTextAtTheLimitIsNotOfferedAndARefusedFileLeavesTheText() = composer(files(AttachmentLimits(maxCount = 0))) { draft ->
        onNode(hasSetTextAction()).performTextInput("x".repeat(LARGE_PASTE_THRESHOLD))
        onNodeWithText("Attach as file").assertDoesNotExist()
        onNode(hasSetTextAction()).performTextInput(long)
        onNodeWithText("Attach as file").performClick()
        assertEquals(8_001, draft.text.text.length)
    }
}
