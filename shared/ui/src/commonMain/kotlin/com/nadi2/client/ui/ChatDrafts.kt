package com.nadi2.client.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Stable
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.AttachmentLimits
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.FileUploader
import kotlinx.coroutines.CoroutineScope

/** What waits in one chat's composer: the text typed and the [files] attached. */
@Stable
class ChatDraft(val files: ComposerFiles? = null) {
    val text = TextFieldState()
}

/**
 * The drafts of every chat opened since signing in, so going to another chat and back finds the
 * composer as it was left. Uploads run in [scope], which outlives the open chat.
 */
@Stable
class ChatDrafts(private val scope: CoroutineScope, private val uploader: (ChatRow) -> FileUploader) {
    private val drafts = HashMap<ChatKey, ChatDraft>()

    /** The server's limits for attached files. */
    var limits: AttachmentLimits = AttachmentLimits()
        set(value) {
            field = value
            drafts.values.forEach { it.files?.refreshLimits() }
        }

    fun of(row: ChatRow): ChatDraft = drafts.getOrPut(row.key) {
        ChatDraft(ComposerFiles(row.target, scope, uploader(row), limits = { limits }))
    }
}
