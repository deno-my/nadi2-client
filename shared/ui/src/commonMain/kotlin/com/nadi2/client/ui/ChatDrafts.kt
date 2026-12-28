package com.nadi2.client.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.pages.PageCitation
import com.nadi2.client.data.thread.AttachmentLimits
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.FileUploader
import com.nadi2.client.data.thread.MentionApp
import com.nadi2.client.data.thread.ReplyQuote
import com.nadi2.client.data.thread.Skill
import com.nadi2.client.data.thread.ThreadStores
import com.nadi2.client.ui.quotes.CiteDraft
import kotlinx.coroutines.CoroutineScope

/** What waits in one chat's composer: the text typed, the passages quoted in it and the [files] attached. */
@Stable
class ChatDraft(val files: ComposerFiles? = null) {
    val text = TextFieldState()

    /** The passages quoted in [text], where each stands as a chip. */
    val cites = CiteDraft()

    /** The whole message the next one answers. */
    var quote: ReplyQuote? by mutableStateOf(null)

    /** What the message says of the page open beside the chat. */
    val pages = mutableStateListOf<PageCitation>()

    /** The skills picked with `/`, sent before the text. */
    val skills = mutableStateListOf<Skill>()

    /** The apps picked with `@`; one whose name is deleted from the text is left out when it is sent. */
    val apps = mutableStateListOf<MentionApp>()

    /** The bots picked with `@`, each with the place of its name in [text]. */
    internal val bots = BotTags(text)

    /** The long text pasted last, until the text changes again. */
    internal var largePaste: LargePaste? by mutableStateOf(null)

    /** The message is on its way: the composer is empty again. Its [files] were taken with it. */
    internal fun sent() {
        text.clearText()
        skills.clear()
        apps.clear()
        bots.clear()
        pages.clear()
        quote = null
        largePaste = null
    }
}

/**
 * The drafts of every chat opened since signing in, so going to another chat and back finds the
 * composer as it was left. Uploads run in [scope], which outlives the open chat.
 */
@Stable
class ChatDrafts(private val scope: CoroutineScope, private val uploader: (ChatRow) -> FileUploader) {
    private val drafts = HashMap<ChatKey, ChatDraft>()
    private val sides = HashMap<String, ChatDraft>()

    /** The open chats, and those left with a message not sent yet. */
    val stores = ThreadStores(scope)

    /** The server's limits for attached files. */
    var limits: AttachmentLimits = AttachmentLimits()
        set(value) {
            field = value
            (drafts.values + sides.values).forEach { it.files?.refreshLimits() }
        }

    fun of(row: ChatRow): ChatDraft = drafts.getOrPut(row.key) { draft(row) }

    /** The draft of a side chat beside [row]'s chat. */
    fun ofSide(row: ChatRow, sideChatId: String): ChatDraft = sides.getOrPut(sideChatId) { draft(row) }

    private fun draft(row: ChatRow) = ChatDraft(ComposerFiles(row.target, scope, uploader(row), limits = { limits }))
}
