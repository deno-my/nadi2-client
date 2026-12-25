package com.nadi2.client.data.pages

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.FakeThreadServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

class PageReviewsTest {
    private val page = ReviewStanding(owner = true, version = 2, currentVersion = 2, canRequestRevision = true)
    private val comment = PageComment("c", 2, "Saturday", body = "Later?", createdAt = "2026-12-25T01:00:00Z")

    @Test
    fun whoMayDoWhatAboutAComment() {
        assertEquals(CommentActions(resolve = true, ask = true, draft = null), commentActions(comment, page))
        val reader = page.copy(owner = false)
        assertEquals(CommentActions(resolve = false, ask = false, draft = null), commentActions(comment, reader))
        assertEquals(CommentActions(resolve = true, ask = true, draft = null), commentActions(comment.copy(mine = true), reader))
        assertEquals(false, commentActions(comment.copy(mine = true), reader.copy(canRequestRevision = false)).ask)
        assertEquals(false, commentActions(comment.copy(version = 1), page).ask, "about an earlier version")
        assertEquals(false, commentActions(comment.copy(resolvedAt = "x"), page).ask)
        for (status in RevisionStatus.entries) {
            val actions = commentActions(comment.copy(revision = PageRevision("q", status)), page)
            assertEquals(status == RevisionStatus.FAILED || status == RevisionStatus.CANCELLED, actions.ask, "$status")
            assertEquals("q".takeIf { status == RevisionStatus.READY }, actions.draft, "$status")
        }
        assertNull(commentActions(comment.copy(mine = true, revision = PageRevision("q", RevisionStatus.READY)), reader).draft, "only the owner publishes")
    }

    @Test
    fun theWordsACommentIsAboutComeApart() {
        val body = PageComment.bodyOf(" Too early? ", "Ferry at \u201C8\u201D")
        assertEquals("Ferry at \u201C8\u201D" to "Too early?", comment.copy(body = body).parts)
        assertEquals(null to "\u201CHi\u201D he said", comment.copy(body = "\u201CHi\u201D he said").parts)
        assertEquals("Hello", PageComment.bodyOf("Hello ", null))
    }

    @Test
    fun sectionsWithTheSameWordsAreNumbered() {
        val sections = listOf(PageSection("Timeline", 0), PageSection("Budget", 0), PageSection("Timeline", 1))
        assertEquals(sections.zip(listOf("Timeline (1)", "Budget", "Timeline (2)")) { section, label -> SectionChoice(section, label) }, sectionChoices(sections))
        assertEquals(emptyList(), sectionChoices(emptyList()))
    }

    @Test
    fun theServerIsAskedByTheseNames() = runTest {
        val server = FakeThreadServer(this)
        val api = PageReviewsApi(AppApiTransport(Nadi2Config("https://example.test"), { "t" }, engine = server.engine))
        server.json("/api/app/page-reviews", """{"items":[{"id":"p","title":"Kitchen","owner":"Farid","updatedAt":"2026-12-25T01:00:00Z","comments":3},{"id":"q","title":"Old"}],"nextCursor":"n"}""")
        val shared = (api.shared("c") as Nadi2Result.Success).value
        assertEquals("c", server.requests.last().url.parameters["cursor"])
        assertEquals(SharedPage("q", "Old"), shared.items[1])
        server.json("/api/app/page-reviews/p/comments", """{"id":"c1"}""")
        api.comment("p", "s-1", 2, PageSection("Saturday", 1), "Hi")
        api.comment("p", "s-2", 2, PageSection("Budget"), "Hi")
        api.askRevision("p", "c1", retryOf = null)
        api.askRevision("p", "c1", retryOf = "q")
        assertEquals(
            listOf(
                """{"submissionId":"s-1","version":2,"section":"Saturday","sectionOccurrence":1,"body":"Hi"}""",
                """{"submissionId":"s-2","version":2,"section":"Budget","body":"Hi"}""", "{}", """{"retryOf":"q"}""",
            ),
            server.bodies,
        )
        server.json("/api/app/page-reviews/p/drafts/q/publish", """{"version":3}""")
        assertEquals(Nadi2Result.Success(3), api.publish("p", "q"))
    }
}
