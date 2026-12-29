package com.nadi2.client.ui.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.rightClick
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** An open page asks things of the app, as its document would. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PageTalkUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    /** Stands for the web view: what it was given to show, what the app told it, and a way to speak as the page. */
    private class FakeWeb {
        @Volatile var showing: PageBridge.Showing? = null
        @Volatile var html = ""
        val told = CopyOnWriteArrayList<String>()
        val opened = CopyOnWriteArrayList<String>()
        private val taps = AtomicInteger()

        val around: @Composable (@Composable () -> Unit) -> Unit = { content ->
            val links = object : UriHandler {
                override fun openUri(uri: String) {
                    opened += uri
                }
            }
            CompositionLocalProvider(
                LocalUriHandler provides links,
                LocalPageWeb provides { html, modifier, bridge, _ ->
                    this.html = html
                    DisposableEffect(bridge) {
                        val here = bridge?.showing { told += it.envelope }
                        showing = here
                        onDispose { here?.gone() }
                    }
                    Box(modifier)
                },
                content = content,
            )
        }

        fun says(test: ComposeUiTest, fields: String, tapped: Boolean = true) {
            val pass = html.substringAfter("const pass = \"").substringBefore("\"")
            test.runOnIdle { showing!!.hear("""{"pass":"$pass",$fields${if (tapped) ",\"gesture\":${taps.incrementAndGet()}" else ""}}""") }
            test.waitForIdle()
        }
    }

    private val document = """<!DOCTYPE html><html><head><meta charset=\"utf-8\"></head><body><h2>Saturday</h2></body></html>"""

    private fun page(extra: String = "") =
        """{"id":"p2","title":"Penang weekend","html":"<p>Hello</p>","document":"$document","version":3,"currentVersion":3,"botId":"a","groupId":null,"visibility":"private","abilities":["ask"],"readerState":{},"canRequestRevision":true$extra}"""

    private fun server(without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"},{"kind":"page","pageId":"p2","title":"Penang weekend"}"""))
        answer("/pages/p2", page())
        answer("/page-reviews/p2/comments", """{"items":[],"nextCursor":null}""")
        answer("/pages/p2/visibility", """{"visibility":"private","shareUrl":null}""")
        answer("/pages/p2/routine-action", """{"name":"Morning brief","revision":"rev1"}""")
        answer("/pages/p2/routine-action/run", """{"runId":"r1","groupId":null}""")
        answer("/pages/p2/source", """{"value":31,"asOf":"2026-12-25T01:00:00.000Z"}""")
        answer("/pages/p2/ask", "event: message\ndata: {\"kind\":\"working\"}\n\nevent: message\ndata: {\"kind\":\"answer\",\"text\":\"12 km\"}\n\n")
        answer("/page-reviews/p2/state", """{"ok":true}""")
        answer("/thread/send", """{"messageId":"m9","seq":9,"runId":"r9"}""")
    }

    private fun opened(server: FakeHome = server(), form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, test: ComposeUiTest.(FakeWeb) -> Unit) {
        val web = FakeWeb()
        server.open(form, around = web.around) {
            waitFor("Penang weekend")
            onNodeWithText("Penang weekend").performClick()
            waitUntil(timeoutMillis = 10_000) { web.showing != null }
            waitForIdle()
            test(web)
        }
    }

    private val quote = """"type":"nadi2-page:quote","text":"Walk along Armenian Street","section":"Saturday","sectionOccurrence":0"""

    @Test
    fun aQuoteStandsOverTheMessageBoxAndGoesWithTheMessage() {
        val server = server()
        opened(server) { web ->
            web.says(this, quote)
            waitFor("Walk along Armenian Street")
            assertEquals(emptyList(), server.sentTo("/thread/send"), "the person sends it")
            onAllNodes(hasSetTextAction()).onLast().performTextInput("Make it earlier")
            onNodeWithContentDescription("Send").performClick()
            waitUntil(timeoutMillis = 10_000) { server.sentTo("/thread/send").isNotEmpty() }
            val sent = server.sentTo("/thread/send").single()
            assertContains(sent, "> Saturday\\n> Walk along Armenian Street\\n\\nMake it earlier")
            assertContains(sent, "\"replyToMessageId\":\"m1\"")
        }
    }

    @Test
    fun wordsAPageSaysWithoutATapDoNothing() {
        val server = server()
        opened(server) { web ->
            web.says(this, quote, tapped = false)
            web.says(this, """"type":"nadi2-page:reply","text":"Send my money"""", tapped = false)
            web.says(this, """"type":"nadi2-page:run-routine","id":"rt"""", tapped = false)
            web.says(this, """"type":"nadi2-page:open-link","url":"https://evil.example"""", tapped = false)
            web.says(this, """"type":"nadi2-page:ask","id":"a1","text":"Hi"""", tapped = false)
            web.says(this, """"type":"nadi2-page:copy","id":"c1","text":"x"""", tapped = false)
            assertFalse(shows("Walk along Armenian Street") || shows("Send my money") || shows("Run this routine?"))
            assertEquals(emptyList(), web.opened.toList())
            assertEquals(emptyList(), server.posted.map { it.first }.filter { it.startsWith("/pages/p2/") })
            assertEquals(listOf(""""type":"nadi2-page:answer","id":"a1","ok":false""", """"type":"nadi2-page:copied","id":"c1","ok":false"""), web.told.map { it.substringAfter("\"say\":{").removeSuffix("}}") }.filter { "\"id\"" in it })
        }
    }

    @Test
    fun wordsFromAnyoneElseAreNotHeard() {
        val server = server()
        opened(server) { web ->
            for (pass in listOf("", "guess", "undefined")) runOnIdle { web.showing!!.hear("""{"pass":"$pass",$quote,"gesture":9}""") }
            runOnIdle { web.showing!!.hear("""{$quote,"gesture":9}""") }
            waitForIdle()
            assertFalse(shows("Walk along Armenian Street"))
        }
    }

    @Test
    fun aRoutineRunsOnlyAfterItWasShownAndAgreedTo() {
        val server = server()
        opened(server) { web ->
            web.says(this, """"type":"nadi2-page:run-routine","id":"rt","name":"Harmless"""")
            waitFor("Run this routine?")
            assertTrue(shows("This page asks to run “Morning brief”."), "the server's name for it, not the page's")
            assertEquals(emptyList(), server.sentTo("/pages/p2/routine-action/run"))
            // A second one while the question stands changes nothing.
            web.says(this, """"type":"nadi2-page:run-routine","id":"other"""")
            assertEquals(1, server.sentTo("/pages/p2/routine-action").size)
            onNodeWithText("Cancel").performClick()
            waitGone("Run this routine?")
            assertEquals(emptyList(), server.sentTo("/pages/p2/routine-action/run"))
            web.says(this, """"type":"nadi2-page:run-routine","id":"rt"""")
            waitFor("Run now")
            onNodeWithText("Run now").performClick()
            waitFor("Routine started")
            assertContains(server.sentTo("/pages/p2/routine-action/run").single(), "\"revision\":\"rev1\"")
        }
    }

    @Test
    fun aRoutineThatMayHaveStartedIsTriedAgainAsTheSameOne() {
        val server = server().apply { answer("/pages/p2/routine-action/run", "{}", 502) }
        opened(server) { web ->
            web.says(this, """"type":"nadi2-page:run-routine","id":"rt"""")
            waitFor("Run now")
            onNodeWithText("Run now").performClick()
            waitFor("Couldn’t confirm that the routine started. Trying again will not run it twice.")
            server.answer("/pages/p2/routine-action/run", """{"runId":"r1","groupId":null}""")
            onNodeWithText("Try again").performClick()
            waitFor("Routine started")
            assertEquals(1, server.sentTo("/pages/p2/routine-action/run").toSet().size, "the same request both times")
            assertEquals(2, server.sentTo("/pages/p2/routine-action/run").size)
        }
    }

    @Test
    fun aSharedOrGroupPageRunsNoRoutine() {
        for (extra in listOf(",\"visibility\":\"link\"", ",\"groupId\":\"g\"")) {
            val server = server().apply { answer("/pages/p2", page().let { if ("link" in extra) it.replace("\"private\"", "\"link\"") else it.replace("\"groupId\":null", "\"groupId\":\"g\"") }) }
            opened(server) { web ->
                assertFalse("data-run-routine" in web.html.substringAfter("srcdoc="))
                web.says(this, """"type":"nadi2-page:run-routine","id":"rt"""")
                assertEquals(emptyList(), server.sentTo("/pages/p2/routine-action"))
            }
        }
    }

    @Test
    fun aPageGetsItsReadingsAnswersAndTicks() {
        val server = server()
        opened(server) { web ->
            web.says(this, """"type":"nadi2-page:source-fetch","id":"weather"""", tapped = false)
            waitUntil(timeoutMillis = 10_000) { web.told.any { "\"value\":31" in it } }
            assertEquals("""{"version":3,"sourceId":"weather"}""", server.sentTo("/pages/p2/source").single())
            web.says(this, """"type":"nadi2-page:ask","id":"a1","text":"How far?"""")
            waitUntil(timeoutMillis = 10_000) { web.told.any { "\"id\":\"a1\",\"ok\":true,\"text\":\"12 km\"" in it } }
            web.says(this, """"type":"nadi2-page:state","values":{"done":true}""", tapped = false)
            waitUntil(timeoutMillis = 10_000) { server.sentTo("/page-reviews/p2/state").isNotEmpty() }
            assertEquals("""{"values":{"done":true}}""", server.sentTo("/page-reviews/p2/state").single())
        }
    }

    @Test
    fun linksGoThroughTheAppsOwnQuestion() = opened { web ->
        web.says(this, """"type":"nadi2-page:open-link","url":"javascript:alert(1)"""")
        web.says(this, """"type":"nadi2-page:open-link","url":"nadi2://sign-in"""")
        assertEquals(emptyList(), web.opened.toList())
        web.says(this, """"type":"nadi2-page:open-link","url":"https://example.com/menu"""")
        waitFor("Open external link?")
        assertEquals(emptyList(), web.opened.toList())
        onNodeWithText("Open").performClick()
        waitForIdle()
        assertEquals(listOf("https://example.com/menu"), web.opened.toList())
    }

    @Test
    fun aReplyFromAPageWaitsInTheMessageBox() {
        val server = server()
        opened(server) { web ->
            web.says(this, """"type":"nadi2-page:reply","text":"Book the ferry"""")
            waitFor("Book the ferry")
            assertTrue(shows("About the page Penang weekend"))
            assertEquals(emptyList(), server.sentTo("/thread/send"))
        }
    }

    @Test
    fun aCommentOnAPassageIsFiledUnderItsHeading() {
        val server = server()
        opened(server) { web ->
            web.says(this, quote.replace(":quote", ":comment"))
            waitFor("Write a comment")
            assertTrue(shows("Walk along Armenian Street"))
            assertFalse(shows("Section") || shows("Section name"), "the words bring their section")
            server.answers["/page-reviews/p2/comments"] = { body -> if (body.isEmpty()) 200 to """{"items":[{"id":"c1","version":3,"section":"Saturday","sectionOccurrence":0,"body":"“Walk along Armenian Street”\n\nToo hot","author":"Aina","mine":true,"createdAt":"2026-12-25T01:00:00.000Z","resolvedAt":null,"revision":null}],"nextCursor":null}""" else 200 to "{}" }
            onAllNodes(hasSetTextAction()).onLast().performTextInput("Too hot")
            onNodeWithContentDescription("Post comment").performClick()
            waitFor("Ask bot to revise")
            val sent = server.sentTo("/page-reviews/p2/comments").single()
            assertContains(sent, """"version":3,"section":"Saturday","sectionOccurrence":0,"body":"“Walk along Armenian Street”\n\nToo hot"""")
            waitUntil(timeoutMillis = 10_000) { web.told.any { "nadi2-app:marks" in it && "Armenian" in it } }
            assertTrue(shows("Saturday"), "the list says where it is, under the words too")
        }
    }

    private val comments = "/page-reviews/p2/comments"
    private val headings = """"type":"nadi2-page:sections","anchors":[{"section":"Saturday","sectionOccurrence":0},{"section":"Budget","sectionOccurrence":0},{"section":"Saturday","sectionOccurrence":1}]"""

    private fun ComposeUiTest.openComments(web: FakeWeb, sections: String? = headings) {
        sections?.let { web.says(this, it, tapped = false) }
        onNodeWithContentDescription("Comments").performClick()
        waitFor("Write a comment")
    }

    private fun ComposeUiTest.write(words: String) = onAllNodes(hasSetTextAction()).onLast().performTextInput(words)

    private fun ComposeUiTest.post() = onNodeWithContentDescription("Post comment")

    private fun ComposeUiTest.choose(section: String) {
        onNodeWithContentDescription("Section").performClick()
        waitFor(section)
        onNodeWithText(section).performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.assertChosen(section: String) = onNodeWithContentDescription("Section").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, section))

    /** What each comment was sent as, without the id that tells one from another. */
    private fun FakeHome.commented() = sentTo(comments).map { it.replace(Regex("\"submissionId\":\"[^\"]+\","), "") }

    @Test
    fun aCommentIsPostedOnlyOnceASectionIsChosen() {
        val server = server()
        opened(server) { web ->
            openComments(web)
            assertChosen("Choose a section")
            post().assertIsNotEnabled()
            write("Too early")
            post().assertIsNotEnabled()
            onNodeWithContentDescription("Section").performClick()
            waitFor("Saturday (1)")
            assertTrue(shows("Saturday (2)") && shows("Budget"))
            assertFalse(shows("Whole page"))
            onNodeWithText("Saturday (2)").performClick()
            waitForIdle()
            assertChosen("Saturday (2)")
            post().assertIsEnabled().performClick()
            waitUntil(timeoutMillis = 10_000) { server.sentTo(comments).size == 1 }
            assertEquals("""{"version":3,"section":"Saturday","sectionOccurrence":1,"body":"Too early"}""", server.commented().single())
            // As on the web, the section stays for the next comment and the words go.
            waitForIdle()
            assertChosen("Saturday (2)")
            post().assertIsNotEnabled()
            write("And too long")
            post().assertIsEnabled()
        }
    }

    @Test
    fun aSectionThePageNoLongerHasIsNotSent() = opened { web ->
        openComments(web)
        write("How much?")
        choose("Budget")
        post().assertIsEnabled()
        web.says(this, """"type":"nadi2-page:sections","anchors":[{"section":"Saturday","sectionOccurrence":0}]""", tapped = false)
        assertChosen("Choose a section")
        post().assertIsNotEnabled()
    }

    @Test
    fun aPageWithoutSectionsAsksWhatToCallIt() {
        val server = server()
        opened(server) { web ->
            openComments(web, sections = null)
            assertTrue(shows("Section name"))
            assertFalse(shows("Choose a section"))
            write("Too early")
            post().assertIsNotEnabled()
            val name = onNodeWithContentDescription("Section name")
            name.performTextInput("  ")
            post().assertIsNotEnabled()
            name.performTextInput("Ferry ")
            post().assertIsEnabled().performClick()
            waitUntil(timeoutMillis = 10_000) { server.sentTo(comments).size == 1 }
            assertEquals("""{"version":3,"section":"Ferry","body":"Too early"}""", server.commented().single())
        }
    }

    @Test
    fun droppingTheWordsLeavesNoSectionChosen() {
        val server = server()
        opened(server) { web ->
            openComments(web)
            choose("Budget")
            web.says(this, quote.replace(":quote", ":comment"))
            waitFor("Walk along Armenian Street")
            write("Too hot")
            post().assertIsEnabled()
            onNodeWithContentDescription("Remove quote").performClick()
            waitGone("Walk along Armenian Street")
            assertChosen("Choose a section")
            post().assertIsNotEnabled()
            choose("Budget")
            post().performClick()
            waitUntil(timeoutMillis = 10_000) { server.sentTo(comments).size == 1 }
            assertEquals("""{"version":3,"section":"Budget","sectionOccurrence":0,"body":"Too hot"}""", server.commented().single())
        }
    }

    private fun ComposeUiTest.reload(web: FakeWeb) {
        val before = web.showing
        // With the comments open, the first press only closes them.
        onNodeWithContentDescription("More").performClick()
        waitForIdle()
        if (!shows("Load again")) onNodeWithContentDescription("More").performClick()
        waitFor("Load again")
        onNodeWithText("Load again").performClick()
        waitUntil(timeoutMillis = 8_000) { web.showing != null && web.showing !== before }
        waitForIdle()
    }

    @Test
    fun aCommentBeingTypedIsThereAfterThePageLoadsAgain() {
        val server = server()
        opened(server) { web ->
            openComments(web, sections = null)
            web.says(this, quote.replace(":quote", ":comment"))
            onAllNodes(hasSetTextAction()).onLast().performTextInput("Too hot")
            reload(web)
            onNodeWithContentDescription("Comments").performClick()
            waitFor("Too hot")
            assertTrue(shows("Walk along Armenian Street"), "with the words it is about")
            post().performClick()
            waitUntil(timeoutMillis = 8_000) { server.sentTo(comments).size == 1 }
            waitGone("Too hot")
            // Once posted it does not come back.
            reload(web)
            onNodeWithContentDescription("Comments").performClick()
            waitFor("Write a comment")
            assertFalse(shows("Too hot"))
        }
    }

    @Test
    fun aCommentSentAgainIsTheSameOneUntilItsSectionChanges() {
        val server = server()
        opened(server) { web ->
            server.answers[comments] = { body -> if (body.isEmpty()) 200 to """{"items":[],"nextCursor":null}""" else 502 to "{}" }
            openComments(web)
            write("Too early")
            choose("Saturday (1)")
            for (tries in 1..2) {
                post().performClick()
                waitUntil(timeoutMillis = 10_000) { server.sentTo(comments).size == tries }
                waitUntil(timeoutMillis = 10_000) { shows("Could not send the comment. Try again.") }
                waitForIdle()
            }
            choose("Saturday (2)")
            post().performClick()
            waitUntil(timeoutMillis = 10_000) { server.sentTo(comments).size == 3 }
            val (first, again, other) = server.sentTo(comments)
            assertEquals(first, again)
            assertNotEquals(first.substringBefore(",\"version\""), other.substringBefore(",\"version\""), "about another section it is another comment")
        }
    }

    @Test
    fun aServerWithoutTheNewRoutesShowsThePageAsBefore() {
        val without = setOf(ServerRoute.SHARE_PAGE, ServerRoute.PAGE_REVIEWS, ServerRoute.PAGE_ROUTINE, ServerRoute.PAGE_SOURCE, ServerRoute.ASK_FROM_PAGE, ServerRoute.REPLY_PAGE)
        val server = server(without).apply { answer("/pages/p2", """{"id":"p2","title":"Penang weekend","html":"<p>Hello</p>","updatedAt":"2026-12-24T01:00:00.000Z"}""") }
        val web = FakeWeb()
        server.open(Nadi2FormFactor.DESKTOP, around = web.around) {
            waitFor("Penang weekend")
            onNodeWithText("Penang weekend").performClick()
            waitUntil(timeoutMillis = 10_000) { web.html.isNotEmpty() }
            waitForIdle()
            assertEquals("<p>Hello</p>", web.html)
            assertEquals(null, web.showing)
            assertFalse(shows("Comments") || shows("Share page"))
            assertEquals(emptyList(), server.asked.filter { "review" in it || "visibility" in it })
        }
    }

    @Test
    fun sharingSaysWhoCanOpenThePageAndChangesOnlyWhenPressed() {
        val server = server()
        opened(server) { _ ->
            onNodeWithContentDescription("Share page").performClick()
            waitFor("Share “Penang weekend”")
            waitForIdle()
            assertEquals(emptyList(), server.sentTo("/pages/p2/visibility"))
            server.answer("/pages/p2/visibility", """{"visibility":"people","shareUrl":"https://example.test/review/p2"}""")
            server.answers["/page-reviews/p2/grants"] = { body -> 200 to if (body.isEmpty()) "[]" else """{"id":"g1","email":"farid@example.com","name":"Farid Hassan"}""" }
            onNodeWithText("Specific people").performClick()
            waitFor("Account email")
            onAllNodes(hasSetTextAction()).onLast().performTextInput("farid@example.com")
            onNodeWithText("Add").performClick()
            waitFor("Farid Hassan")
            assertEquals("""{"email":"farid@example.com"}""", server.sentTo("/page-reviews/p2/grants").single())
            assertTrue(shows("Anyone can view. Removes people you added."))
            // The answer is lost: nobody knows who can open it, and the screen reads it again.
            server.answers["/pages/p2/visibility"] = { body -> if (body.isEmpty()) 200 to """{"visibility":"link","shareUrl":"https://example.test/p/x"}""" else 502 to "{}" }
            onNodeWithText("Anyone with the link").performClick()
            waitFor("Could not change who can view this page. Try again.")
            waitFor("The shared link stops working")
        }
    }

    @Test
    fun aPhoneHasShareInItsMenuAndCommentsInItsBar() = opened(form = Nadi2FormFactor.TOUCH) { _ ->
        assertTrue(shows("Comments"))
        assertFalse(shows("Share page"))
        onNodeWithContentDescription("More").performClick()
        waitFor("Share…")
        onNodeWithText("Share…").performClick()
        waitFor("Share “Penang weekend”")
    }

    @Test
    fun aReplyBecomesAPageOnlyAfterAYesAndOpensWithShare() {
        val server = server().apply {
            answer("/thread/reply-page", """{"pageId":"p7"}""")
            answer("/pages/p7", page().replace("p2", "p7").replace("Penang weekend", "Here is the plan too"))
            answer("/pages/p7/visibility", """{"visibility":"private","shareUrl":null}""")
        }
        val web = FakeWeb()
        server.open(Nadi2FormFactor.DESKTOP, around = web.around) {
            waitFor("Here is the plan")
            openReplyMenu()
            onNodeWithText("Share as page").performClick()
            waitFor("Create a private page?")
            assertTrue(shows("Only this reply’s text will be copied. Files and other messages stay in the chat."))
            assertEquals(emptyList(), server.sentTo("/thread/reply-page"))
            onNodeWithText("Create page").performClick()
            waitFor("Share “Here is the plan too”")
            assertEquals("""{"botId":"a","messageId":"m1"}""", server.sentTo("/thread/reply-page").single())
            assertEquals(emptyList(), server.sentTo("/pages/p7/visibility"), "it stays the person's own")
        }
    }

    private fun ComposeUiTest.openReplyMenu() {
        onNodeWithText("Here is the plan").performMouseInput { rightClick() }
        waitFor("Share as page")
    }

    @Test
    fun artifactsShowsWhatOthersShared() {
        val server = server().apply {
            answer("/page-reviews", """{"items":[{"id":"k1","title":"Kitchen plan and costs","owner":"Farid Hassan","updatedAt":"2026-12-25T01:00:00.000Z","comments":3},{"id":"k2","title":"Weekly plan","owner":"Mei Ling"}],"nextCursor":null}""")
            answer("/page-reviews/k1", """{"id":"k1","title":"Kitchen plan and costs","html":"<p>Oak</p>","document":"$document","currentVersion":2,"version":2,"owner":false,"canRequestRevision":false}""")
            answer("/page-reviews/k1/comments", """{"items":[],"nextCursor":null}""")
        }
        val web = FakeWeb()
        server.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Shared with me", destination = Destination.ARTIFACTS, around = web.around) {
            onNodeWithText("Shared with me").performClick()
            waitFor("Shared by Farid Hassan")
            waitUntil(timeoutMillis = 10_000) { web.showing != null }
            assertFalse(shows("Share page") || shows("Close page") || shows("Pin page"), "it is someone else's")
            assertFalse("Quote" in web.html.substringAfter("srcdoc=").substringBefore("].filter"), "there is no message box beside it")
            web.says(this, """"type":"nadi2-page:run-routine","id":"rt"""")
            web.says(this, """"type":"nadi2-page:source-fetch","id":"mail"""", tapped = false)
            assertEquals(emptyList(), server.posted.map { it.first }.filter { it.startsWith("/pages/") })
            onAllNodes(hasSetTextAction()).onFirst().performTextInput("mei")
            waitGone("From Farid Hassan")
            assertTrue(shows("Weekly plan"))
        }
    }
}
