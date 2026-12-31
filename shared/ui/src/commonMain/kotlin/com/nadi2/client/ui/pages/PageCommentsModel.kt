package com.nadi2.client.ui.pages

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.pages.PageComment
import com.nadi2.client.data.pages.PageDraft
import com.nadi2.client.data.pages.PagePassage
import com.nadi2.client.data.pages.PageReviewsApi
import com.nadi2.client.data.pages.PageSection
import com.nadi2.client.data.pages.ReviewStanding
import com.nadi2.client.data.pages.RevisionStatus
import com.nadi2.client.data.pages.SectionChoice
import com.nadi2.client.data.pages.commentActions
import com.nadi2.client.data.pages.sectionChoices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class CommentProblem { READ, SEND, RESOLVE, ASK, DRAFT }

/** A bot's draft being looked at, in place of the page. */
internal class ShownDraft(val requestId: String, val draft: PageDraft)

/** The comment being written on a page. It outlives a page that loads again, which starts its comments over. */
@Stable
internal class WrittenComment {
    val text = TextFieldState()
    val sectionName = TextFieldState()
    var passage: PagePassage? by mutableStateOf(null)
    var picked: PageSection? by mutableStateOf(null)

    /** What was sent last without an answer, and its id. */
    var submission: Pair<Pair<PageSection, String>, String>? = null
}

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
    private val written: WrittenComment = WrittenComment(),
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

    val text: TextFieldState get() = written.text

    /** The words in the page the next comment is about, which bring their section with them. */
    var passage: PagePassage? by written::passage
        private set

    /** The page's sections, one of which is chosen for a comment on no words in particular. */
    var sections: List<PageSection> by mutableStateOf(emptyList())
    val choices: List<SectionChoice> get() = sectionChoices(sections)
    private var picked: PageSection? by written::picked

    /** The chosen section, while the page still has it. */
    val chosen: SectionChoice? get() = choices.firstOrNull { it.section == picked }

    /** What the person calls the section, on a page that names none. */
    val sectionName: TextFieldState get() = written.sectionName

    /** Where the next comment goes; null until that is known. */
    private val section: PageSection?
        get() = passage?.section ?: if (sections.isNotEmpty()) chosen?.section else sectionName.text.trim().toString().ifEmpty { null }?.let { PageSection(it) }

    val canSend: Boolean get() = !sending && section != null && text.text.isNotBlank() && body().length <= PageComment.MAX_BODY

    /** How many comments wait. */
    val waiting: Int get() = items?.count { !it.resolved } ?: knownCount ?: 0

    private var submission by written::submission
    private var watching: Job? = null
    private var reading: Job? = null

    fun choose(section: PageSection) {
        picked = section
    }

    fun about(passage: PagePassage) {
        noSection()
        this.passage = passage
    }

    /** Lets go of the words. Their section goes with them, and one is chosen anew. */
    fun dropPassage() {
        passage = null
    }

    private fun noSection() {
        picked = null
        sectionName.clearText()
    }

    private fun body() = PageComment.bodyOf(text.text.toString(), passage?.text)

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
        // What was chosen for a comment already sent is not taken for the next one.
        if (text.text.isBlank()) noSection()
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

    fun send() {
        val about = section ?: return
        if (!canSend) return
        val said = text.text.toString()
        val quoted = passage
        val body = body()
        val written = about to body
        // The same words sent again after a lost answer are the same comment.
        val id = submission?.takeIf { it.first == written }?.second ?: newNonce().also { submission = written to it }
        sending = true
        problem = null
        scope.launch {
            try {
                when (api.comment(pageId, id, standing.version, about, body)) {
                    is Nadi2Result.Success -> {
                        submission = null
                        if (text.text.toString() == said) text.clearText()
                        // The chosen section stays for another comment, as on the web.
                        if (passage === quoted) dropPassage()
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
                when (val result = work()) {
                    is Nadi2Result.Success -> read()
                    // "Not now" is the person's own answer, and no problem to tell of.
                    is Nadi2Result.Failure -> if ((result.error as? Nadi2Error.Http)?.code != AiConsent.CODE) problem = failed
                }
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
