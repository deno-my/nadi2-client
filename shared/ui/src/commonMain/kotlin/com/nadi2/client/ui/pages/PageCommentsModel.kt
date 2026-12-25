package com.nadi2.client.ui.pages

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.PageComment
import com.nadi2.client.data.pages.PageDraft
import com.nadi2.client.data.pages.PagePassage
import com.nadi2.client.data.pages.PageReviewsApi
import com.nadi2.client.data.pages.PageSection
import com.nadi2.client.data.pages.ReviewStanding
import com.nadi2.client.data.pages.RevisionStatus
import com.nadi2.client.data.pages.commentActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class CommentProblem { READ, SEND, RESOLVE, ASK, DRAFT }

/** A bot's draft being looked at, in place of the page. */
internal class ShownDraft(val requestId: String, val draft: PageDraft)

/** The comments on one open page. */
@Stable
internal class PageCommentsModel(
    private val api: PageReviewsApi,
    private val scope: CoroutineScope,
    private val pageId: String,
    val standing: ReviewStanding,
    private val knownCount: Int?,
    private val onMarks: (List<String>) -> Unit,
    private val askSections: () -> Unit,
    private val onPublished: () -> Unit,
    private val onNotice: (PageNotice) -> Unit,
) {
    /** The newest last; null until read. */
    var items: List<PageComment>? by mutableStateOf(null)
        private set
    private var cursor: String? = null
    var hasOlder: Boolean by mutableStateOf(false)
        private set
    var problem: CommentProblem? by mutableStateOf(null)
        private set

    /** The comment something is being done about. */
    var busyWith: String? by mutableStateOf(null)
        private set
    var sending: Boolean by mutableStateOf(false)
        private set
    var publishing: Boolean by mutableStateOf(false)
        private set
    var draft: ShownDraft? by mutableStateOf(null)
        private set

    val text = TextFieldState()

    /** What the next comment is about; null for the whole page. */
    var section: PageSection? by mutableStateOf(null)
        private set

    /** The words in the page it is about. */
    var passage: String? by mutableStateOf(null)
        private set
    var sections: List<PageSection> by mutableStateOf(emptyList())

    /** How many comments wait. */
    val waiting: Int get() = items?.count { !it.resolved } ?: knownCount ?: 0

    private var submission: Pair<Triple<String, PageSection?, String?>, String>? = null
    private var watching: Job? = null
    private var reading: Job? = null

    fun about(section: PageSection?) {
        this.section = section
        passage = null
    }

    fun about(passage: PagePassage) {
        section = passage.section
        this.passage = passage.text
    }

    fun load() {
        reading?.cancel()
        reading = scope.launch { read() }
    }

    private suspend fun read() {
        when (val result = api.comments(pageId)) {
            is Nadi2Result.Success -> {
                if (problem == CommentProblem.READ) problem = null
                show(result.value.items)
                cursor = result.value.nextCursor
                hasOlder = cursor != null
            }
            is Nadi2Result.Failure -> if (items == null) problem = CommentProblem.READ
        }
    }

    fun loadOlder() {
        val from = cursor ?: return
        if (reading?.isActive == true) return
        reading = scope.launch {
            val result = api.comments(pageId, from)
            if (result is Nadi2Result.Success) {
                show(result.value.items + items.orEmpty())
                cursor = result.value.nextCursor
                hasOlder = cursor != null
            } else {
                problem = CommentProblem.READ
            }
        }
    }

    private fun show(comments: List<PageComment>) {
        val shown = comments.distinctBy { it.id }.sortedByDescending { it.createdAt }
        items = shown
        onMarks(shown.filter { !it.resolved && it.version == standing.version }.mapNotNull { it.parts.first })
    }

    /** The list is on screen: it is read again, and followed while a bot is at work on a change. */
    fun opened() {
        askSections()
        watching?.cancel()
        watching = scope.launch {
            read()
            while (true) {
                delay(FOLLOW_MS)
                if (items.orEmpty().any { it.revision?.status == RevisionStatus.PENDING }) read()
            }
        }
    }

    fun closed() {
        watching?.cancel()
        watching = null
    }

    /** [whole] is what a comment on no section in particular is filed under. */
    fun send(whole: String) {
        val said = text.text.toString()
        val version = standing.version
        val body = PageComment.bodyOf(said, passage)
        if (sending || said.isBlank() || body.length > PageComment.MAX_BODY) return
        val written = Triple(body, section, passage)
        // The same words sent again after a lost answer are the same comment.
        val id = submission?.takeIf { it.first == written }?.second ?: newNonce().also { submission = written to it }
        sending = true
        problem = null
        scope.launch {
            try {
                when (api.comment(pageId, id, version, section ?: PageSection(whole), body)) {
                    is Nadi2Result.Success -> {
                        submission = null
                        if (text.text.toString() == said) text.clearText()
                        about(null)
                        read()
                    }
                    is Nadi2Result.Failure -> problem = CommentProblem.SEND
                }
            } finally {
                sending = false
            }
        }
    }

    fun resolve(comment: PageComment) = change(comment, CommentProblem.RESOLVE) { api.resolve(pageId, comment.id, !comment.resolved) }

    fun askRevision(comment: PageComment) {
        if (commentActions(comment, standing).ask) change(comment, CommentProblem.ASK) { api.askRevision(pageId, comment.id, comment.revision?.id) }
    }

    fun preview(comment: PageComment) {
        val request = commentActions(comment, standing).draft ?: return
        change(comment, CommentProblem.DRAFT) {
            api.draft(pageId, request).also { if (it is Nadi2Result.Success) draft = ShownDraft(request, it.value) }
        }
    }

    fun leaveDraft() {
        if (!publishing) draft = null
    }

    /** Puts the draft in the page's place for everyone who can open it. Only the person's press does. */
    fun publish() {
        val shown = draft ?: return
        if (publishing) return
        publishing = true
        scope.launch {
            val result = api.publish(pageId, shown.requestId)
            publishing = false
            if (result is Nadi2Result.Success) onPublished() else onNotice(PageNotice.PUBLISH_FAILED)
        }
    }

    private fun change(comment: PageComment, failed: CommentProblem, work: suspend () -> Nadi2Result<*>) {
        if (busyWith != null) return
        busyWith = comment.id
        problem = null
        scope.launch {
            try {
                if (work() is Nadi2Result.Failure) problem = failed else read()
            } finally {
                busyWith = null
            }
        }
    }

    fun close() = closed()

    private companion object {
        const val FOLLOW_MS = 5_000L
    }
}
