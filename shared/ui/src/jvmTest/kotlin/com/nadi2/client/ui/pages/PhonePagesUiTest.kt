package com.nadi2.client.ui.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.spaces.Held
import com.nadi2.client.ui.spaces.OneMainThread
import com.nadi2.client.ui.spaces.chooseSpace
import com.nadi2.client.ui.spaces.hasSpaces
import com.nadi2.client.ui.spaces.spaceSwitcher
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Pages on a phone, and in a window as narrow as one: those of the shown Space, and those others shared. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PhonePagesUiTest {
    private val touch = Nadi2FormFactor.TOUCH
    private val upright = DpSize(390.dp, 700.dp)
    private val commands = AppCommands()
    private val locale = Locale.getDefault()

    /** The size of the screen, which a test may turn on its side. */
    private var screen by mutableStateOf(upright)

    /** Every list asked for, by its words and its cursor. */
    private val lists = CopyOnWriteArrayList<Pair<String?, String?>>()

    /** The cursor each list of shared pages was asked with. */
    private val sharedLists = CopyOnWriteArrayList<String?>()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(OneMainThread)

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        Locale.setDefault(locale)
    }

    private class Made(val id: String, val title: String, val minutes: Int = 10, val pinned: Boolean = false)

    private val weekend = Made("p1", "Penang weekend", 40, pinned = true)
    private val budget = Made("p2", "House budget", 10)
    private val flights = Made("p3", "Flight prices", 20)
    private val three = listOf(weekend, budget, flights)
    private val many = List(30) { Made("m$it", "Page number $it", it) }

    private fun listOfPages(pages: List<Made>, next: String? = null, bot: String = "personal-bot") = pages.joinToString(",", """{"items":[""", """],"nextCursor":${next?.let { "\"$it\"" }}}""") {
        """{"id":"${it.id}","title":"${it.title}","botId":"$bot","groupId":null,"pinned":${it.pinned},"icon":"plane","iconColor":"blue","updatedAt":"2026-12-24T01:${(59 - it.minutes).toString().padStart(2, '0')}:00.000Z"}"""
    }

    private fun sharedList(pages: List<Made>, next: String? = null) = pages.joinToString(",", """{"items":[""", """],"nextCursor":${next?.let { "\"$it\"" }}}""") {
        """{"id":"${it.id}","title":"${it.title}","owner":"Farid Hassan","updatedAt":"2026-12-25T01:00:00.000Z","comments":3}"""
    }

    private fun pins(vararg pages: Made) = pages.joinToString(",", "[", "]") { """{"id":"s${it.id}","pageId":"${it.id}","page":{"id":"${it.id}","title":"${it.title}"}}""" }

    private val kitchen = Made("k1", "Kitchen plan")

    private fun server(vararg spaces: String = arrayOf("Personal", "Work"), pages: List<Made> = three, shared: List<Made> = listOf(kitchen), without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        hasSpaces(*spaces)
        answer("/apps/catalog", """{"categories":[],"apps":[]}""")
        answer("/apps/accounts", """{"accounts":[]}""")
        answer("/artifacts", """{"items":[],"nextCursor":null}""")
        answer("/collections", "[]")
        answer("/sidebar-pins", pins(*pages.filter { it.pinned }.toTypedArray()))
        answersTo["/page-reviews"] = { asked ->
            sharedLists += asked["cursor"]
            200 to sharedList(shared)
        }
        answersTo["/pages"] = { asked ->
            lists += asked["query"] to asked["cursor"]
            200 to listOfPages(pages.filter { it.title.contains(asked["query"].orEmpty(), ignoreCase = true) })
        }
        for (page in pages) answer("/pages/${page.id}", """{"id":"${page.id}","title":"${page.title}","html":"<p>${page.id}</p>","updatedAt":"2026-12-24T01:00:00.000Z"}""")
        for (page in shared) answer("/page-reviews/${page.id}", """{"id":"${page.id}","title":"${page.title}","html":"<p>${page.id}</p>","currentVersion":2,"version":2}""")
    }

    private fun FakeHome.phone(destination: Destination = Destination.PAGES, shown: String = "House budget", form: Nadi2FormFactor = touch, still: Boolean = true, language: String = "en", test: ComposeUiTest.() -> Unit) {
        val most = DpSize(1000.dp, 700.dp)
        screen = upright
        open(
            form, chat = null, shown = shown, destination = destination, size = most, touchSize = most, commands = commands, still = still,
            around = { content ->
                ProvideAppLanguage(language) {
                    // Draws a page as "page p1".
                    CompositionLocalProvider(LocalPageWeb provides { html, modifier, _, _ -> BasicText("page " + html.substringAfter("<p>").substringBefore("</p>"), modifier) }) {
                        Box(Modifier.requiredSize(screen)) { content() }
                    }
                }
            },
            test = test,
        )
    }

    private val tabs = isSelectable() and hasAnyAncestor(hasContentDescription("Main sections"))

    private fun ComposeUiTest.row(): List<String> = onAllNodes(tabs).fetchSemanticsNodes().sortedBy { it.boundsInRoot.left }.map { it.config[SemanticsProperties.Text].single().text }

    private fun ComposeUiTest.at(): String = onAllNodes(tabs).fetchSemanticsNodes().single { it.config[SemanticsProperties.Selected] }.config[SemanticsProperties.Text].single().text

    private fun ComposeUiTest.place(name: String) {
        onNode(tabs and hasText(name)).performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.press(name: String) {
        onAllNodes((hasContentDescription(name) or hasText(name)) and hasClickAction()).onLast().performClick()
        waitForIdle()
    }

    private fun entry(title: String): SemanticsMatcher = hasText(title) and hasClickAction()

    private fun ComposeUiTest.top(text: String): Float = onAllNodesWithText(text).onFirst().fetchSemanticsNode().boundsInRoot.top

    private fun ComposeUiTest.hold(title: String) {
        onAllNodes(entry(title)).onFirst().performTouchInput { longClick() }
        waitForIdle()
    }

    private fun ComposeUiTest.openPage(page: Made) {
        onAllNodes(entry(page.title)).onFirst().performClick()
        waitFor("page ${page.id}")
    }

    private fun ComposeUiTest.withMe() {
        press("Shared with me")
        waitFor("Kitchen plan")
    }

    private val list = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)

    private fun ComposeUiTest.type(words: String) {
        onNode(hasSetTextAction()).performTextInput(words)
        waitForIdle()
    }

    private fun ComposeUiTest.link(link: String) {
        assertTrue(commands.openLink(link), link)
        waitForIdle()
    }

    private val note = "These pages come from other people and show in every Space."

    @Test
    fun pagesIsAfterBotsAndHasBothLists() = server().phone {
        assertEquals(listOf("Bots", "Pages", "Boards", "Plugins", "Artifacts", "Settings"), row())
        assertEquals("Pages", at())
        onNode(isSelectable() and hasText("This Space")).assertIsSelected()
        assertTrue(shows("Shared with me"))
        assertTrue(top("Pinned") < top("Penang weekend") && top("Penang weekend") < top("All pages") && top("All pages") < top("House budget") && top("House budget") < top("Flight prices"))
        val first = onAllNodes(entry("Penang weekend")).onFirst().fetchSemanticsNode().config
        assertTrue(first[SemanticsProperties.Text].any { it.text == "Personal bot" })
        assertEquals("Pinned", first.getOrNull(SemanticsProperties.StateDescription))
        assertFalse(shows("Yours") || shows(note))
    }

    @Test
    fun withNothingPinnedThereAreNoHeadings() = server(pages = listOf(budget, flights)).phone { assertFalse(shows("Pinned") || shows("All pages")) }

    @Test
    fun sharedWithMeIsOfNoSpace() {
        server().phone {
            onNode(spaceSwitcher).assertExists()
            withMe()
            assertTrue(shows("All Spaces") && shows(note) && shows("Farid Hassan") && shows("3 comments"))
            onNode(spaceSwitcher).assertDoesNotExist()
            assertFalse(shows("House budget"))
            // It is still there after another place, which names its Space.
            place("Artifacts")
            waitFor("No files in Personal yet")
            assertFalse(shows("All Spaces") || shows("Shared with me") || shows("Yours"), "Artifacts has files only")
            onNode(spaceSwitcher).assertExists()
            place("Pages")
            waitFor("Kitchen plan")
            press("This Space")
            waitFor("House budget")
            onNode(spaceSwitcher).assertExists()
        }
        server("Personal").phone {
            withMe()
            assertFalse(shows("All Spaces") || shows(note), "one Space is not spoken of")
        }
    }

    @Test
    fun aRowIsHeldForWhatCanBeDoneWithThePage() {
        val server = server()
        server.answer("/pages/p2/visibility", """{"visibility":"private","shareUrl":null}""")
        server.phone {
            hold("House budget")
            assertTrue(shows("Share…") && shows("Pin page") && shows("Delete"))
            assertFalse(shows("Open") || shows("page p2"))
            server.answer("/sidebar-pins", pins(weekend, budget))
            press("Pin page")
            waitUntil("it is pinned", 10_000) { top("House budget") < top("All pages") }
            assertEquals("""{"pageId":"p2"}""", server.sentTo("/sidebar-pins").single())
            hold("House budget")
            assertTrue(shows("Unpin page"))
            press("Share…")
            waitUntil("the sheet has what the server says", 10_000) { onAllNodesWithText("House budget", substring = true).fetchSemanticsNodes().size > 1 && "/pages/p2/visibility" in server.asked }
        }
    }

    @Test
    fun withoutTheirRoutesShareAndPinAreNotOffered() = server(without = setOf(ServerRoute.SHARE_PAGE, ServerRoute.SIDEBAR_PINS)).phone {
        hold("House budget")
        assertTrue(shows("Delete"))
        assertFalse(shows("Share…") || shows("Pin page"))
    }

    @Test
    fun aSharedPageCanOnlyBeOpened() = server().phone {
        withMe()
        val config = onAllNodes(entry("Kitchen plan")).onFirst().fetchSemanticsNode().config
        assertEquals(null, config.getOrNull(SemanticsActions.OnLongClick))
        assertEquals(null, config.getOrNull(SemanticsActions.CustomActions))
        openPage(kitchen)
        press("More")
        assertFalse(shows("Share…") || shows("Pin page") || shows("Delete"))
    }

    @Test
    fun deleteAsksFirst() {
        val server = server()
        val agree = hasText("Delete") and hasClickAction() and hasAnyAncestor(isDialog())
        server.phone {
            hold("House budget")
            press("Delete")
            waitFor("Delete \"House budget\"?")
            press("Cancel")
            waitGone("Delete \"House budget\"?")
            assertEquals(emptyList(), server.sentTo("/pages/p2/remove"))
            hold("House budget")
            press("Delete")
            waitFor("Delete \"House budget\"?")
            server.answer("/pages/p2/remove", """{"code":"X","status":500,"message":"No"}""", 500)
            onNode(agree).performClick()
            waitFor("Could not delete the page. Try again.")
            server.answer("/pages/p2/remove", """{"ok":true}""")
            onNode(agree).performClick()
            waitGone("House budget")
            assertTrue(shows("Flight prices"))
        }
    }

    @Test
    fun aPageOpensFullScreenAndBackLeadsToTheSamePlaceInTheList() {
        for (swiped in listOf(false, true)) server(pages = many).phone(shown = "Page number 0") {
            onNode(list).performScrollToIndex(20)
            waitForIdle()
            val before = top("Page number 20")
            openPage(many[20])
            assertEquals(0f, onNodeWithText("page m20").fetchSemanticsNode().boundsInRoot.left)
            assertEquals(emptyList(), row(), "it covers the places")
            assertFalse(shows("Close page"))
            if (swiped) onAllNodes(isRoot()).onFirst().performTouchInput {
                down(Offset(4f, 350f))
                repeat(10) { moveBy(Offset(30f, 0f)) }
                up()
            } else {
                press("Back")
            }
            waitGone("page m20")
            assertEquals(before, top("Page number 20"), "swiped: $swiped")
            assertEquals("Pages", at())
        }
    }

    @Test
    fun aSharedPageGoesBackToItsList() = server().phone {
        withMe()
        openPage(kitchen)
        press("Back")
        waitGone("page k1")
        assertTrue(shows("Kitchen plan") && shows("All Spaces"))
    }

    @Test
    fun aPageThatIsGoneSaysSoAndLeavesItsList() {
        val server = server(shared = listOf(kitchen, Made("k2", "Garden plan")))
        for (path in listOf("/pages/p2", "/page-reviews/k1")) server.answer(path, """{"code":"NOT_FOUND","status":404,"message":"No"}""", 404)
        server.phone {
            onAllNodes(entry("House budget")).onFirst().performClick()
            waitFor("This page was deleted, or you can't open it.")
            press("Back")
            waitGone("House budget")
            assertTrue(shows("Flight prices"))
            withMe()
            onAllNodes(entry("Kitchen plan")).onFirst().performClick()
            waitFor("This page was deleted, or you can't open it.")
            press("Back")
            waitGone("Kitchen plan")
            assertTrue(shows("Garden plan"))
        }
    }

    @Test
    fun theSearchOfTheSpaceIsTheServersAndLeavesTheListWhereItWas() {
        val server = server(pages = many)
        server.phone(shown = "Page number 0") {
            onNode(list).performScrollToIndex(20)
            waitForIdle()
            val before = top("Page number 20")
            press("Search pages in Personal")
            type("number 7")
            waitGone("Page number 20")
            assertTrue(shows("Page number 7"))
            assertEquals("number 7" to null, lists.last())
            type("zz")
            waitFor("No pages match “number 7zz”.")
            press("Close search")
            waitFor("Page number 20")
            assertEquals(before, top("Page number 20"))
        }
    }

    /** The server does not search what others shared, so the app reads the rest of them before it says that none match. */
    @Test
    fun theSearchOfSharedPagesReadsTheRestOfThem() {
        val server = server()
        val rest = Held(sharedList(listOf(Made("k9", "Garden plan"))))
        server.answersTo["/page-reviews"] = { asked ->
            sharedLists += asked["cursor"]
            // A list longer than the screen, so that its end is not in sight.
            if (asked["cursor"] == null) 200 to sharedList(List(20) { if (it == 0) kitchen else Made("s$it", "Shared $it") }, next = "c1") else rest("")
        }
        server.phone {
            withMe()
            assertEquals(listOf<String?>(null), sharedLists.toList())
            press("Search shared pages")
            type("garden")
            assertFalse(shows("No shared pages match."), "not before all are read")
            rest.letGo()
            waitFor("Garden plan")
            assertFalse(shows("Kitchen plan"))
            type("zz")
            waitFor("No shared pages match.")
            assertEquals(listOf(null, "c1"), sharedLists.toList())
            press("Close search")
            waitFor("Kitchen plan")
        }
    }

    @Test
    fun theOtherListStartsWithoutTheSearch() = server().phone {
        press("Search pages in Personal")
        type("flight")
        waitGone("House budget")
        withMe()
        assertTrue(shows("All Spaces"), "the search is closed")
        press("This Space")
        waitFor("House budget")
    }

    @Test
    fun moreAreReadAtTheEndOfBothLists() {
        val server = server()
        var fails = true
        server.answersTo["/pages"] = { asked ->
            lists += asked["query"] to asked["cursor"]
            when {
                asked["cursor"] == null -> 200 to listOfPages(many, next = "c1")
                fails -> 503 to "{}"
                else -> 200 to listOfPages(listOf(Made("last", "The last one", 50)))
            }
        }
        server.answersTo["/page-reviews"] = { asked ->
            sharedLists += asked["cursor"]
            when {
                asked["cursor"] == null -> 200 to sharedList(List(30) { Made("s$it", "Shared $it") }, next = "d1")
                fails -> 503 to "{}"
                else -> 200 to sharedList(listOf(Made("slast", "The last shared")))
            }
        }
        server.phone(shown = "Page number 0") {
            assertEquals(listOf<Pair<String?, String?>>(null to null), lists.distinct())
            onNode(list).performScrollToIndex(30)
            waitUntil("the next ones are asked for", 10_000) { null to "c1" in lists }
            waitForIdle()
            onNode(list).performScrollToIndex(31)
            waitFor("Could not load the pages.")
            assertEquals(1, lists.count { it.second == "c1" }, "it is not asked again by itself")
            fails = false
            press("Try again")
            onNode(list).performScrollToIndex(31)
            waitFor("The last one")

            fails = true
            press("Shared with me")
            waitFor("Shared 0")
            assertEquals(listOf<String?>(null), sharedLists.toList())
            onNode(list).performScrollToIndex(29)
            waitUntil("the next ones are asked for", 10_000) { "d1" in sharedLists }
            waitForIdle()
            onNode(list).performScrollToIndex(30)
            waitFor("Could not load the shared pages.")
            assertEquals(1, sharedLists.count { it == "d1" }, "it is not asked again by itself")
            fails = false
            press("Try again")
            onNode(list).performScrollToIndex(30)
            waitFor("The last shared")
        }
    }

    @Test
    fun emptyListsSaySo() = server(pages = emptyList(), shared = emptyList()).phone(shown = "No pages in Personal yet") {
        assertTrue(shows("Pages your bots build, like dashboards, trackers and plans, collect here."))
        press("Shared with me")
        waitFor("Nothing shared with you yet")
        assertTrue(shows("All Spaces"))
        assertFalse(shows(note))
    }

    @Test
    fun listsThatFailCanBeTriedAgain() {
        val server = server()
        val works = server.answersTo.toMap()
        for (path in works.keys) server.answersTo[path] = { 503 to "{}" }
        server.phone(shown = "Could not load the pages.") {
            server.answersTo["/pages"] = works.getValue("/pages")
            press("Try again")
            waitFor("House budget")
            press("Shared with me")
            waitFor("Could not load the shared pages.")
            server.answersTo["/page-reviews"] = works.getValue("/page-reviews")
            press("Try again")
            waitFor("Kitchen plan")
        }
    }

    @Test
    fun theLinksOpenBothLists() = server().phone(Destination.CHATS, shown = "Personal bot") {
        link("nadi2://shared-pages")
        waitFor("Kitchen plan")
        assertEquals("Pages", at())
        assertTrue(shows("All Spaces"))
        openPage(kitchen)
        // A link leads to the list, also past the page that is open.
        link("nadi2://pages")
        waitFor("House budget")
        waitGone("page k1")
        onNode(isSelectable() and hasText("This Space")).assertIsSelected()
        openPage(budget)
        link("nadi2://shared-pages")
        waitFor("Kitchen plan")
        waitGone("page p2")
        link("nadi2://artifacts")
        waitFor("No files in Personal yet")
        assertEquals("Artifacts", at())
    }

    /** What a chat leads to lies over it, and goes back to it. */
    @Test
    fun aLinkFromAnOpenChatOpensPagesOverIt() {
        val server = server()
        server.answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"}"""))
        server.phone(Destination.CHATS, shown = "Personal bot") {
            press("Personal bot")
            waitFor("Here is the plan")
            link("nadi2://pages")
            waitFor("House budget")
            assertTrue(shows("Pages") && shows("Shared with me"))
            type("flight")
            waitGone("House budget")
            openPage(flights)
            press("Back")
            waitGone("page p3")
            withMe()
            openPage(kitchen)
            press("Back")
            waitGone("page k1")
            press("Back")
            waitFor("Here is the plan")
            assertFalse(shows("Kitchen plan"))
        }
    }

    /** As on a Mac there is no icon for it. What others shared is then where it was: in Artifacts. */
    @Test
    fun withoutTheListOfPagesSharedStaysInArtifacts() = server(without = setOf(ServerRoute.PAGES)).phone(Destination.CHATS, shown = "Personal bot") {
        assertEquals(listOf("Bots", "Boards", "Plugins", "Artifacts", "Settings"), row())
        link("nadi2://pages")
        waitFor("No files in Personal yet")
        assertEquals("Artifacts", at())
        assertTrue(shows("Yours"))
        withMe()
        openPage(kitchen)
        press("Back")
        waitGone("page k1")
        press("Yours")
        place("Bots")
        link("nadi2://shared-pages")
        waitFor("Kitchen plan")
        assertEquals("Artifacts", at())
        assertEquals(emptyList(), lists.toList(), "the list of pages is not asked for")
    }

    @Test
    fun withoutSharedPagesThereIsNoSwitch() {
        server(without = setOf(ServerRoute.PAGE_REVIEWS)).phone {
            assertFalse(shows("This Space") || shows("Shared with me"))
            link("nadi2://shared-pages")
            assertEquals("Pages", at())
            assertTrue(shows("House budget"))
            place("Artifacts")
            waitFor("No files in Personal yet")
            assertFalse(shows("Yours"))
        }
        server(without = setOf(ServerRoute.PAGE_REVIEWS, ServerRoute.PAGES)).phone(Destination.CHATS, shown = "Personal bot") {
            assertEquals(listOf("Bots", "Boards", "Plugins", "Artifacts", "Settings"), row())
            for (link in listOf("nadi2://pages", "nadi2://shared-pages")) {
                link(link)
                waitFor("No files in Personal yet")
                assertFalse(shows("Yours"))
                place("Bots")
            }
        }
    }

    @Test
    fun anotherSpaceNeverShowsThePagesOfTheOneBefore() {
        val server = server()
        val late = Held(listOfPages(listOf(Made("late", "Late from Personal"))))
        val work = Held(listOfPages(listOf(Made("w1", "Invoices")), bot = "work-bot"))
        server.phone {
            server.answersTo.remove("/pages")
            server.answers["personal:/pages"] = late
            server.answers["work:/pages"] = work
            // Personal is asked again, and answers only after Work has.
            place("Artifacts")
            place("Pages")
            onNode(spaceSwitcher).performClick()
            waitForIdle()
            mainClock.autoAdvance = false
            onAllNodes(hasClickAction() and hasContentDescription("Work")).onLast().performClick()
            var ofWork = 0
            repeat(40) { frame ->
                mainClock.advanceTimeByFrame()
                if (onAllNodes(hasContentDescription("Work, opens", substring = true)).fetchSemanticsNodes().isEmpty()) return@repeat
                ofWork++
                for (old in three) assertFalse(shows(old.title), "${old.title} at frame $frame")
            }
            assertTrue(ofWork > 20, "$ofWork frames of Work")
            mainClock.autoAdvance = true
            work.letGo()
            waitFor("Invoices")
            late.letGo()
            waitForIdle()
            assertFalse(shows("Late from Personal") || shows("House budget"))
            assertEquals("work", server.askedIn("/pages").last())
            chooseSpace("Personal")
            waitFor("Late from Personal")
            assertFalse(shows("Invoices"))
        }
    }

    /** A notification of a chat in another Space, over an open page, which must not be seen sliding away. */
    @Test
    fun anOpenPageGoesAtOnceWithItsSpace() {
        val server = server()
        server.answersTo["work:/pages"] = { 200 to listOfPages(listOf(Made("w1", "Invoices")), bot = "work-bot") }
        server.answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"}"""))
        server.phone(still = false) {
            openPage(budget)
            mainClock.autoAdvance = false
            commands.send(AppCommand.OpenChat("work-bot", spaceId = "work"))
            var ofChat = 0
            repeat(60) { frame ->
                mainClock.advanceTimeByFrame()
                if (!shows("Here is the plan") && !shows("Work bot")) return@repeat
                ofChat++
                assertFalse(onAllNodesWithText("page p2", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() || shows("Flight prices"), "frame $frame")
            }
            mainClock.autoAdvance = true
            waitFor("Here is the plan")
            assertTrue(ofChat > 10, "$ofChat frames")
            press("Back")
            place("Pages")
            waitFor("Invoices")
            waitForIdle()
            assertFalse(shows("House budget") || shows("page p2"))
            chooseSpace("Personal")
            waitFor("House budget")
            assertFalse(shows("page p2"), "the page was closed as it was left")
        }
    }

    /** On its side a phone has the icon bar of a tablet, which has no Pages. */
    @Test
    fun aPhoneThatIsTurnedAndTurnedBackIsWhereItWas() = server().phone {
        val side = DpSize(852.dp, 390.dp)
        fun turn(to: DpSize) {
            screen = to
            waitForIdle()
        }
        openPage(budget)
        turn(side)
        waitFor("Yours")
        turn(upright)
        waitFor("page p2")
        press("Back")
        waitGone("page p2")
        withMe()
        turn(side)
        waitFor("Kitchen plan")
        turn(upright)
        waitFor("All Spaces")
        assertEquals("Pages", at())
        place("Artifacts")
        turn(side)
        turn(upright)
        assertEquals("Artifacts", at())
    }

    @Test
    fun aComputersWindowKeepsItsPlaceAsItGetsNarrowAndWide() = server().phone(form = Nadi2FormFactor.DESKTOP) {
        fun wide(wide: Boolean) {
            screen = if (wide) DpSize(1000.dp, 700.dp) else upright
            waitForIdle()
        }
        assertEquals(listOf("Bots", "Pages", "Boards", "Plugins", "Artifacts", "Settings"), row())
        withMe()
        wide(true)
        waitFor("Your account")
        onNode(tabs and hasContentDescription("Shared with me")).assertIsSelected()
        onNode(tabs and hasContentDescription("Pages")).performClick()
        waitFor("House budget")
        wide(false)
        waitFor("This Space")
        assertEquals("Pages", at())
        assertTrue(shows("House budget"))
        // What can be done with a page is under the right button too.
        assertNotNull(onAllNodes(entry("House budget")).onFirst().fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions))
        wide(true)
        onNode(tabs and hasContentDescription("Pages")).assertIsSelected()
    }

    @Test
    fun itSpeaksMalay() {
        val server = server()
        server.phone(language = "ms") {
            for (words in listOf("Halaman", "Ruang ini", "Dikongsi", "Disemat", "Semua halaman")) assertTrue(shows(words), words)
            press("Dikongsi")
            waitFor("Kitchen plan")
            assertTrue(shows("Semua Ruang") && shows("Halaman ini datang daripada orang lain dan ditunjukkan dalam setiap Ruang."))
        }
    }
}
