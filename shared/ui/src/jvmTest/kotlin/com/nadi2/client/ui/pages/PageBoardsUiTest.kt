package com.nadi2.client.ui.pages

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.spaces.hasSpaces
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A page that shows a board asks for its records and changes them, as its document would. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PageBoardsUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val document = """<!DOCTYPE html><html><head><meta charset=\"utf-8\"></head><body><h2>Deals</h2></body></html>"""

    private fun page(id: String, title: String) =
        """{"id":"$id","title":"$title","html":"<p>Hello</p>","document":"$document","version":1,"currentVersion":1,"botId":"a","groupId":null,"visibility":"private","abilities":[],"canRequestRevision":true}"""

    private val board = """{"name":"Deals","fields":[],"records":[{"id":"r1","values":{},"createdAt":"2027-01-02T01:00:00.000Z","updatedAt":"2027-01-02T01:00:00.000Z"}],"nextCursor":"c2","can":["create"]}"""

    private fun server(without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"},{"kind":"page","pageId":"p2","title":"Deals page"},{"kind":"page","pageId":"p3","title":"Other page"}"""))
        for ((id, title) in listOf("p2" to "Deals page", "p3" to "Other page")) {
            answer("/pages/$id", page(id, title))
            answer("/page-reviews/$id/comments", """{"items":[],"nextCursor":null}""")
            answers["/pages/$id/records"] = { body -> 200 to if (body.isEmpty()) board else """{"record":null}""" }
        }
    }

    private fun opened(server: FakeHome, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, life: LifecycleOwner? = null, test: ComposeUiTest.(PageTalkUiTest.FakeWeb) -> Unit) {
        val web = PageTalkUiTest.FakeWeb()
        server.open(form, around = { content -> web.around { if (life == null) content() else CompositionLocalProvider(LocalLifecycleOwner provides life, content = content) } }) {
            show(web, "Deals page")
            test(web)
        }
    }

    private fun ComposeUiTest.show(web: PageTalkUiTest.FakeWeb, title: String) {
        waitFor(title)
        val before = web.showing
        onNodeWithText(title).performClick()
        waitUntil(timeoutMillis = 10_000) { web.showing.let { it != null && it !== before } }
        waitForIdle()
    }

    private fun read(id: String, more: String = "") = """"type":"nadi2-page:list","id":"$id","source":"deals","read":{$more}"""
    private val remove = """"type":"nadi2-page:list","id":"x","source":"deals","change":{"kind":"delete","recordId":"r1"}"""

    private fun PageTalkUiTest.FakeWeb.answers() = told.filter { "list-answer" in it }.map { it.substringAfter("list-answer\",").removeSuffix("}}") }
    private fun PageTalkUiTest.FakeWeb.changed() = told.count { "nadi2-page:lists-changed" in it }
    private fun ComposeUiTest.until(what: String, check: () -> Boolean) = waitUntil(what, 10_000) { check() }

    private fun FakeHome.followed(page: String = "p2"): List<ByteChannel> = streams.filter { it.first == "/pages/$page/records/events" }.map { it.second }
    private fun ByteChannel.ticks() = runBlocking {
        writeStringUtf8("event: message\ndata: {\"type\":\"tick\"}\n\n")
        flush()
    }

    /** Whether nobody hears it any more, which a write finds out. */
    private fun ByteChannel.ended() = runBlocking {
        runCatching {
            writeStringUtf8(": still there\n\n")
            flush()
        }.isFailure
    }

    @Test
    fun aPageReadsItsBoardAndChangesItOnceItWasTapped() {
        val server = server()
        opened(server) { web ->
            assertContains(web.html, "data-lists")
            web.says(this, read("1"), tapped = false)
            until("the board is there") { web.answers().size == 1 }
            assertEquals(""""id":"1","ok":true,"result":$board""", web.answers().single())
            web.says(this, remove, tapped = false)
            assertEquals(""""id":"x","ok":false,"error":"failed"""", web.answers().last())
            assertEquals(emptyList(), server.sentTo("/pages/p2/records"), "nobody tapped yet")
            web.says(this, remove)
            until("it is changed") { web.answers().size == 3 }
            assertEquals(""""id":"x","ok":true,"result":{"record":null}""", web.answers().last())
            assertEquals(listOf("""{"sourceId":"deals","change":{"kind":"delete","recordId":"r1"}}"""), server.sentTo("/pages/p2/records"))
            assertEquals(setOf<String?>("home"), server.askedIn("/pages/p2/records").toSet())
            assertEquals(setOf<String?>("t"), server.askedAs.filter { it.first == "/pages/p2/records" }.map { it.second }.toSet())
        }
    }

    @Test
    fun aChangeOfSomeoneElseReachesThePageOnlyWhileItCanBeSeen() {
        val server = server()
        val life = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        }
        opened(server, life = life) { web ->
            assertEquals(0, server.followed().size, "the page has not asked for a board yet")
            web.says(this, read("1"), tapped = false)
            web.says(this, read("2"), tapped = false)
            until("it is followed") { server.followed().size == 1 }
            server.followed().single().ticks()
            until("the page is told") { web.changed() == 1 }
            runOnIdle { life.lifecycle.currentState = Lifecycle.State.CREATED }
            waitForIdle()
            until("the stream ends in the background") { server.followed()[0].ended() }
            runOnIdle { life.lifecycle.currentState = Lifecycle.State.RESUMED }
            until("it opens again") { server.followed().size == 2 }
            server.followed()[1].ticks()
            until("the page is told again") { web.changed() == 2 }
            onNodeWithContentDescription("Close page").performClick()
            until("it ends with the page") { server.followed()[1].ended() }
        }
    }

    @Test
    fun anAnswerNeverReachesTheNextPageAndAChangeIsFinished() {
        val server = server()
        val held = CountDownLatch(1)
        server.answers["/pages/p2/records"] = { body ->
            held.await(10, TimeUnit.SECONDS)
            200 to if (body.isEmpty()) board else """{"record":null}"""
        }
        opened(server) { web ->
            web.says(this, read("1"))
            web.says(this, remove)
            until("both are asked") { server.askedIn("/pages/p2/records").size == 2 }
            val first = web.showing!!
            show(web, "Other page")
            val pass = web.html.substringAfter("const pass = \"").substringBefore("\"")
            web.told.clear()
            held.countDown()
            runOnIdle { first.hear("""{"pass":"$pass",${read("late")}}""") }
            web.says(this, read("3"), tapped = false)
            until("the new page has its own") { web.answers().isNotEmpty() }
            waitForIdle()
            assertEquals(listOf(""""id":"3","ok":true,"result":$board"""), web.answers())
            assertEquals(1, server.askedIn("/pages/p3/records").size)
            assertEquals(1, server.sentTo("/pages/p2/records").size)
            web.says(this, remove, tapped = false)
            assertEquals(emptyList(), server.sentTo("/pages/p3/records"), "the tap was in the page before")
        }
    }

    @Test
    fun aRequestOpenWhenTheSpaceSwitchesStaysInItsSpace() {
        val server = server().apply { hasSpaces("Personal", "Work") }
        val held = CountDownLatch(1)
        server.answers["/pages/p2/records"] = { body ->
            held.await(10, TimeUnit.SECONDS)
            200 to if (body.isEmpty()) board else """{"record":null}"""
        }
        server.answer("/page-reviews", """{"items":[],"nextCursor":null}""")
        server.answer("/pages", """{"items":[{"id":"p2","title":"Deals page","icon":null,"iconColor":null,"botId":"personal-bot","groupId":null,"visibility":"private","currentVersion":1,"pinned":false,"createdAt":"2027-01-02T01:00:00.000Z","updatedAt":"2027-01-02T01:00:00.000Z"}],"nextCursor":null}""")
        val web = PageTalkUiTest.FakeWeb()
        server.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Deals page", destination = Destination.PAGES, around = web.around) {
            show(web, "Deals page")
            web.says(this, read("1"))
            web.says(this, remove)
            until("both are asked") { server.askedIn("/pages/p2/records").size == 2 }
            web.told.clear()
            onNodeWithContentDescription("Work").performClick()
            waitForIdle()
            held.countDown()
            Thread.sleep(300)
            waitForIdle()
            assertEquals(emptyList(), web.answers())
            assertEquals(setOf<String?>("personal"), server.askedIn("/pages/p2/records").toSet())
        }
    }

    @Test
    fun whoMayOnlyLookIsToldSoInTheServersWords() {
        val server = server().apply {
            answer("/page-reviews", """{"items":[{"id":"p9","title":"Kitchen plan","owner":"Farid","updatedAt":"2027-01-02T01:00:00.000Z","comments":0}],"nextCursor":null}""")
            answer("/page-reviews/p9", """{"id":"p9","title":"Kitchen plan","html":"<p>Hi</p>","document":"$document","version":1,"currentVersion":1,"owner":false,"canRequestRevision":false}""")
            answer("/page-reviews/p9/comments", """{"items":[],"nextCursor":null}""")
            answers["/pages/p9/records"] = { body -> if (body.isEmpty()) 200 to board else 403 to """{"code":"FORBIDDEN","status":403,"message":"You can't make this change here."}""" }
        }
        val web = PageTalkUiTest.FakeWeb()
        server.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Kitchen plan", destination = Destination.SHARED_PAGES, around = web.around) {
            until("the page shows") { web.showing != null }
            waitForIdle()
            web.says(this, read("1"), tapped = false)
            until("it is read") { web.answers().size == 1 }
            web.says(this, remove)
            until("it is refused") { web.answers().size == 2 }
            assertEquals(""""id":"x","ok":false,"error":"You can't make this change here."""", web.answers().last())
        }
    }

    @Test
    fun aDraftOfTheBotReadsItsBoardsToo() {
        val server = server().apply {
            answer("/page-reviews/p2/comments", """{"items":[{"id":"c1","version":1,"section":"Deals","body":"Add a column","author":"Aina","mine":true,"createdAt":"2027-01-02T01:00:00.000Z","resolvedAt":null,"revision":{"id":"d1","status":"ready","resultVersion":null}}],"nextCursor":null}""")
            answer("/page-reviews/p2/drafts/d1", """{"html":"<p>Draft</p>","document":"${document.replace("Deals", "Draft deals")}"}""")
        }
        opened(server) { web ->
            val page = web.showing
            onNodeWithContentDescription("Comments, 1 open").performClick()
            waitFor("Preview")
            onNodeWithText("Preview").performClick()
            until("the draft shows") { "Draft deals" in web.html && web.showing !== page }
            waitForIdle()
            assertContains(web.html, "data-lists")
            web.says(this, """"type":"nadi2-page:reply","text":"Hi"""")
            web.says(this, read("1"), tapped = false)
            until("it is read") { web.answers().size == 1 }
            web.says(this, remove)
            until("it is changed") { web.answers().size == 2 }
            assertEquals(1, server.sentTo("/pages/p2/records").size)
        }
    }

    @Test
    fun aServerWithoutBoardsInPagesGetsNoRequest() {
        val server = server(without = setOf(ServerRoute.PAGE_RECORDS))
        opened(server) { web ->
            assertFalse("data-lists" in web.html)
            web.says(this, read("1"))
            assertEquals(listOf(""""id":"1","ok":false,"error":"failed""""), web.answers())
            assertEquals(emptyList(), server.askedIn("/pages/p2/records"))
        }
    }
}
