package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A page someone shared with the person. */
@Serializable
data class SharedPage(val id: String, val title: String, val owner: String? = null, val updatedAt: String? = null, val comments: Int = 0)

@Serializable
data class SharedPages(val items: List<SharedPage>, val nextCursor: String? = null)

/** A page as someone it was shared with reads it, or as its owner looks at an earlier version. */
@Serializable
data class ReviewedPage(
    val id: String,
    val title: String,
    val html: String,
    val document: String? = null,
    val currentVersion: Int,
    val version: Int,
    /** The person made it, or their bot did. */
    val owner: Boolean = false,
    val canRequestRevision: Boolean = false,
    val readerState: JsonObject? = null,
) {
    val saved: SavedPage
        get() = SavedPage(
            id, title, html, document = document, version = version, currentVersion = currentVersion, canRequestRevision = canRequestRevision, owner = owner,
            readerState = readerState.takeIf { version == currentVersion },
        )
}

/** What decides who may do what about a comment on a page. */
data class ReviewStanding(val owner: Boolean, val version: Int, val currentVersion: Int, val canRequestRevision: Boolean)

/** How far a bot is with a change asked for in a comment. */
@Serializable
enum class RevisionStatus {
    @SerialName("pending")
    PENDING,

    @SerialName("ready")
    READY,

    @SerialName("published")
    PUBLISHED,

    @SerialName("failed")
    FAILED,

    @SerialName("cancelled")
    CANCELLED,
}

@Serializable
data class PageRevision(val id: String, val status: RevisionStatus, val resultVersion: Int? = null)

@Serializable
data class PageComment(
    val id: String,
    val version: Int,
    val section: String,
    val sectionOccurrence: Int? = null,
    val body: String,
    /** Null once the account is gone. */
    val author: String? = null,
    val mine: Boolean = false,
    val createdAt: String,
    val resolvedAt: String? = null,
    val revision: PageRevision? = null,
) {
    val resolved: Boolean get() = resolvedAt != null

    /** The words it is about and what it says of them. The words came from the page, so they are only shown. */
    val parts: Pair<String?, String>
        get() {
            val quoted = QUOTED.matchAt(body, 0) ?: return null to body
            return quoted.groupValues[1] to body.substring(quoted.range.last + 1)
        }

    companion object {
        const val MAX_BODY = 4_000
        private val QUOTED = Regex("\u201C([\\s\\S]{1,1002}?)\u201D\n\n")

        /** What a comment on [passage] is sent as. */
        fun bodyOf(text: String, passage: String?): String = if (passage == null) text.trim() else "\u201C$passage\u201D\n\n${text.trim()}"
    }
}

/** What the person may do about a comment. */
data class CommentActions(val resolve: Boolean, val ask: Boolean, val draft: String?)

/** The rules of the web app: a change is asked for about the newest version only, by who made the comment or the page. */
fun commentActions(comment: PageComment, page: ReviewStanding): CommentActions {
    val resolve = page.owner || comment.mine
    val current = page.canRequestRevision && comment.version == page.version && page.version == page.currentVersion && !comment.resolved
    val open = comment.revision == null || comment.revision.status == RevisionStatus.FAILED || comment.revision.status == RevisionStatus.CANCELLED
    return CommentActions(resolve, ask = resolve && current && open, draft = comment.revision?.takeIf { page.owner && current && it.status == RevisionStatus.READY }?.id)
}

/** A section a comment can be about, by the name it is chosen by. */
data class SectionChoice(val section: PageSection, val label: String)

/** The sections to choose from. Those with the same words are numbered. */
fun sectionChoices(sections: List<PageSection>): List<SectionChoice> {
    val repeated = sections.filter { (it.occurrence ?: 0) > 0 }.map { it.name }.toSet()
    return sections.map { SectionChoice(it, if (it.name in repeated) "${it.name} (${(it.occurrence ?: 0) + 1})" else it.name) }
}

@Serializable
data class PageComments(val items: List<PageComment>, val nextCursor: String? = null)

/** A bot's draft of a new version, not published. */
@Serializable
data class PageDraft(val html: String, val document: String? = null)

@Serializable
private data class PublishedVersion(val version: Int)

/** Pages shared for review, and the comments on them. */
class PageReviewsApi(private val transport: AppApiTransport) {
    suspend fun shared(cursor: String? = null): Nadi2Result<SharedPages> = transport.get("/page-reviews", listOf("cursor" to cursor), SharedPages.serializer())

    suspend fun page(pageId: String, language: String? = null): Nadi2Result<ReviewedPage> =
        transport.get("/page-reviews/$pageId", listOf("lang" to language), ReviewedPage.serializer())

    suspend fun comments(pageId: String, cursor: String? = null): Nadi2Result<PageComments> =
        transport.get("/page-reviews/$pageId/comments", listOf("cursor" to cursor), PageComments.serializer())

    /** The same [submissionId] is one comment, however often it is sent. */
    suspend fun comment(pageId: String, submissionId: String, version: Int, section: PageSection, body: String): Nadi2Result<Unit> = send(
        "/page-reviews/$pageId/comments", JsonElement.serializer(),
        "submissionId" to JsonPrimitive(submissionId), "version" to JsonPrimitive(version), "section" to JsonPrimitive(section.name),
        "sectionOccurrence" to section.occurrence?.let { JsonPrimitive(it) }, "body" to JsonPrimitive(body),
    ).map { }

    suspend fun resolve(pageId: String, commentId: String, resolved: Boolean): Nadi2Result<Unit> =
        send("/page-reviews/$pageId/comments/$commentId/resolve", JsonElement.serializer(), "resolved" to JsonPrimitive(resolved)).map { }

    /** Has the page's bot draft a new version for a comment. [retryOf] is the try before, which failed. */
    suspend fun askRevision(pageId: String, commentId: String, retryOf: String?): Nadi2Result<Unit> =
        send("/page-reviews/$pageId/comments/$commentId/ask-revision", JsonElement.serializer(), "retryOf" to retryOf?.let { JsonPrimitive(it) }).map { }

    suspend fun draft(pageId: String, requestId: String): Nadi2Result<PageDraft> = transport.get("/page-reviews/$pageId/drafts/$requestId", emptyList(), PageDraft.serializer())

    suspend fun publish(pageId: String, requestId: String): Nadi2Result<Int> =
        send("/page-reviews/$pageId/drafts/$requestId/publish", PublishedVersion.serializer()).map { it.version }

    private suspend fun <T> send(path: String, answer: KSerializer<T>, vararg fields: Pair<String, JsonElement?>): Nadi2Result<T> =
        transport.send("POST", path, emptyList(), JsonObject(fields.mapNotNull { (name, value) -> value?.takeIf { it !is JsonNull }?.let { name to it } }.toMap()), JsonObject.serializer(), answer)
}
