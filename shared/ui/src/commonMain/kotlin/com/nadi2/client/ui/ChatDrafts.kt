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
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ThreadStores
import com.nadi2.client.data.thread.UnsentMessage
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
 * composer as it was left. Uploads run in [scope], which outlives the open chat. When the session gives way to
 * another of the same account they [end] with it and [goOn] with the next, see [DraftsKeeper].
 */
@Stable
class ChatDrafts(private var scope: CoroutineScope, private var uploader: (ChatRow) -> FileUploader) {
    private class Kept(val row: ChatRow, val draft: ChatDraft)

    private val drafts = HashMap<ChatKey, Kept>()
    private val sides = HashMap<String, Kept>()
    private val uploaders = HashMap<ChatKey, FileUploader>()

    /** What is typed about the bots of this account and not saved. */
    internal val instructions = UnsavedInstructions()
    private val all get() = drafts.values + sides.values

    /** The scope of the session in use, asked for anew by every upload. */
    private val uploads = object : CoroutineScope {
        override val coroutineContext get() = scope.coroutineContext
    }

    /** The open chats, and those left with a message not sent yet. */
    var stores = ThreadStores(scope)
        private set

    /** What was not sent as the session ended, by chat. */
    private var unsent: Map<Any, List<UnsentMessage>> = emptyMap()

    /** The id of the account that writes these; null until the server or the device has said it. */
    internal var owner: String? = null

    /** The server's limits for attached files. */
    var limits: AttachmentLimits = AttachmentLimits()
        set(value) {
            field = value
            all.forEach { it.draft.files?.refreshLimits() }
        }

    fun of(row: ChatRow): ChatDraft = drafts.getOrPut(row.key) { Kept(row, draft(row)) }.draft

    /** The draft of a side chat beside [row]'s chat. */
    fun ofSide(row: ChatRow, sideChatId: String): ChatDraft = sides.getOrPut(sideChatId) { Kept(row, draft(row)) }.draft

    private fun draft(row: ChatRow) = ChatDraft(
        ComposerFiles(
            row.target, uploads,
            { target, file, mimeType, nonce, onProgress -> uploaders.getOrPut(row.key) { uploader(row) }.upload(target, file, mimeType, nonce, onProgress) },
            limits = { limits },
        ),
    )

    /** The session is over: nothing more is sent or uploaded. */
    internal fun end() {
        unsent = stores.close()
    }

    /** Another session of the same account goes on, in [scope]. Files that were not uploaded yet start again. */
    internal fun goOn(scope: CoroutineScope, uploader: (ChatRow) -> FileUploader) {
        this.scope = scope
        this.uploader = uploader
        uploaders.clear()
        stores = ThreadStores(scope, unsent)
        unsent = emptyMap()
        all.forEach { it.draft.files?.goOn() }
    }

    /** Sends what an earlier session had not, also in chats that are not open. [make] is a store for a chat, or for a side chat of it. */
    internal fun sendWaiting(make: (row: ChatRow, sideChatId: String?, draft: ChatDraft, life: CoroutineScope) -> ThreadStore) {
        for (kept in drafts.values.toList()) stores.sendWaiting(storeKey(kept.row)) { make(kept.row, null, kept.draft, it) }
        for ((id, kept) in sides.toList()) stores.sendWaiting(sideStoreKey(id)) { make(kept.row, id, kept.draft, it) }
    }

    /** Nobody will go on with these: the app's copies of the files go. */
    internal fun clear() {
        all.forEach { it.draft.files?.clear() }
        unsent.values.flatten().forEach { it.discard() }
        unsent = emptyMap()
        drafts.clear()
        sides.clear()
        instructions.clear()
    }

    internal companion object {
        /** What names a chat's store in [stores]. An archived chat has one of its own. */
        fun storeKey(row: ChatRow, readOnly: Boolean = false): Any = row.key to readOnly

        fun sideStoreKey(sideChatId: String): Any = "side-$sideChatId"
    }
}
