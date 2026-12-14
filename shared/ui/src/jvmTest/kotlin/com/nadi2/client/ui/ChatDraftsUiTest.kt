package com.nadi2.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.data.thread.AttachmentLimits
import com.nadi2.client.data.thread.FileUploader
import com.nadi2.client.api.UploadedFile
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ChatDraftsUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val uploaded = CompletableDeferred<Nadi2Result<UploadedFile>>()
    private val drafts = ChatDrafts(scope, uploader = { FileUploader { _, _, _, _, _ -> uploaded.await() } })

    private fun bot(id: String, name: String) = ChatRow(id, ChatRow.Kind.BOT, name, "", null, "#2A92FE", emptyList(), pinned = false, unread = false)

    private val nadi = bot("bot-nadi-225", "Nadi")
    private val writer = bot("bot-writer-13", "Writer")

    private fun files(row: ChatRow) = drafts.of(row).files!!

    @AfterTest
    fun stop() = scope.cancel()

    @Test
    fun theTextAndFilesOfEachChatAreThereAfterSwitchingAwayAndBack() = runComposeUiTest {
        var open by mutableStateOf(nadi)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                key(open.key) {
                    val draft = drafts.of(open)
                    val store = remember { FakeChat().store(scope, open.id, draft.files).also { it.start() } }
                    ChatScreen(store, open.header(), wide = true, onBack = {}, draft = draft)
                }
            }
        }
        onNode(hasSetTextAction()).performTextInput("Book the ferry")
        files(nadi).add(listOf(AttachmentFile("tickets.pdf", "application/pdf", BytesUploadBody(ByteArray(300)))))
        onNodeWithText("tickets.pdf").assertExists()

        open = writer
        onNode(hasText("Book the ferry")).assertDoesNotExist()
        onNodeWithText("tickets.pdf").assertDoesNotExist()
        onNode(hasSetTextAction()).performTextInput("Draft a note")
        // An upload goes on while its chat is closed.
        uploaded.complete(Nadi2Result.Success(UploadedFile("file-1", "tickets.pdf", "application/pdf", 300)))

        open = nadi
        onNode(hasSetTextAction()).assertTextContains("Book the ferry")
        onNodeWithText("tickets.pdf").assertExists()
        waitUntil(timeoutMillis = 5_000) { files(nadi).state.value.files.single().status.toString().contains("file-1") }

        onNodeWithContentDescription("Send").performClick()
        open = writer
        onNode(hasSetTextAction()).assertTextContains("Draft a note")
        open = nadi
        onNode(hasText("Book the ferry") and hasSetTextAction()).assertDoesNotExist()
        assertEquals(0, files(nadi).state.value.files.size)
    }

    @Test
    fun newLimitsReachEveryDraft() {
        val limits = AttachmentLimits(maxCount = 2)
        val before = files(nadi)
        drafts.limits = limits
        assertEquals(limits, before.state.value.limits)
        assertEquals(limits, files(writer).state.value.limits)
    }
}
