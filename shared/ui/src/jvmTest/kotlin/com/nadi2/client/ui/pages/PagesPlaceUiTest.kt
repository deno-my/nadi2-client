package com.nadi2.client.ui.pages

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.spaces.Held
import com.nadi2.client.ui.spaces.OneMainThread
import com.nadi2.client.ui.spaces.hasSpaces
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The pages of a Space and those others shared, each a place of a computer's icon bar. Anything else has neither. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PagesPlaceUiTest {
    private val desktop = Nadi2FormFactor.DESKTOP
    private val touch = Nadi2FormFactor.TOUCH
    private val commands = AppCommands()

    /** The address of every list of pages asked for: the words searched for, and the cursor. */
    private val lists = CopyOnWriteArrayList<Pair<String?, String?>>()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(OneMainThread)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class Made(val id: String, val title: String, val minutes: Int, val of: String = "personal-bot", val pinned: Boolean = false)

    private val weekend = Made("p1", "Penang weekend", 40, pinned = true)
    private val budget = Made("p2", "House budget", 10)
    private val flights = Made("p3", "Flight prices", 20)

    private fun json(page: Made, pinned: Boolean = page.pinned) =
        """{"id":"${page.id}","title":"${page.title}","botId":"${page.of}","groupId":null,"visibility":"private","currentVersion":1,"pinned":$pinned,"icon":"plane","iconColor":"blue","createdAt":"2026-12-01T00:00:00.000Z","updatedAt":"2026-12-24T01:${60 - page.minutes}:00.000Z"}"""

    private fun listOf(vararg pages: Made, next: String? = null) = """{"items":[${pages.joinToString(",") { json(it) }}],"nextCursor":${next?.let { "\"$it\"" }}}"""

    private fun server(vararg spaces: String = arrayOf("Personal"), pages: List<Made> = listOf<Made>(weekend, budget, flights), without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        hasSpaces(*spaces)
        answer("/apps/catalog", """{"categories":[],"apps":[]}""")
        answer("/apps/accounts", """{"accounts":[]}""")
        answer("/artifacts", """{"items":[],"nextCursor":null}""")
        answer("/collections", "[]")
        answer("/page-reviews", """{"items":[{"id":"k1","title":"Kitchen plan","owner":"Farid Hassan","updatedAt":"2026-12-25T01:00:00.000Z","comments":3}],"nextCursor":null}""")
        answer("/page-reviews/k1", """{"id":"k1","title":"Kitchen plan","html":"<p>Oak</p>","currentVersion":2,"version":2}""")
        answer("/sidebar-pins", pins(*pages.filter { it.pinned }.toTypedArray()))
        answersTo["/pages"] = { asked ->
            lists += asked["query"] to asked["cursor"]
            200 to listOf(*pages.filter { it.title.contains(asked["query"].orEmpty(), ignoreCase = true) }.toTypedArray())
        }
        for (page in pages) answer("/pages/${page.id}", saved(page))
    }

    private fun saved(page: Made) = """{"id":"${page.id}","title":"${page.title}","html":"<p>${page.id}</p>","updatedAt":"2026-12-24T01:00:00.000Z"}"""

    private fun pins(vararg pages: Made) = pages.joinToString(",", "[", "]") { """{"id":"s${it.id}","pageId":"${it.id}","page":{"id":"${it.id}","title":"${it.title}"}}""" }

    /** Draws a page as "page p1". */
    private val drawn: @Composable (@Composable () -> Unit) -> Unit = { content ->
        CompositionLocalProvider(LocalPageWeb provides { html, modifier, _, _ -> BasicText("page " + html.substringAfter("<p>").substringBefore("</p>"), modifier) }, content = content)
    }

    private fun FakeHome.home(form: Nadi2FormFactor = desktop, destination: Destination = Destination.PAGES, shown: String = "House budget", size: DpSize = DpSize(1100.dp, 700.dp), test: ComposeUiTest.() -> Unit) =
        open(form, chat = null, shown = shown, destination = destination, size = size, touchSize = size, commands = commands, around = drawn, test = test)

    private val onPhone = DpSize(390.dp, 700.dp)

    private fun row(title: String): SemanticsMatcher = hasText(title) and hasClickAction()

    private fun ComposeUiTest.press(name: String) {
        onAllNodes(hasContentDescription(name) and hasClickAction()).onFirst().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.open(page: Made) {
        onAllNodes(row(page.title)).onFirst().performClick()
        waitFor("page ${page.id}")
    }

    private fun ComposeUiTest.choose(title: String, item: String) {
        onAllNodes(row(title)).onFirst().performMouseInput { rightClick() }
        waitFor(item)
        onAllNodesWithText(item).onLast().performClick()
        waitForIdle()
    }

    /** The icon bar's places from top to bottom, by the names a screen reader says. */
    private fun ComposeUiTest.bar(): List<String> = onAllNodes(isSelectable() and hasAnyAncestor(hasContentDescription("Main sections"))).fetchSemanticsNodes()
        .sortedBy { it.boundsInRoot.top }.map { it.config[SemanticsProperties.ContentDescription].single() }

    private fun ComposeUiTest.titles(vararg of: Made): List<String> = of.map { it.title }.filter(::shows).sortedBy { onAllNodes(row(it)).onFirst().fetchSemanticsNode().boundsInRoot.top }

    private fun ComposeUiTest.waitForOrder(vararg pages: Made) = waitUntil("the order is ${pages.map { it.title }}", 10_000) { titles(*(listOf<Made>(weekend, budget, flights) + pages).distinct().toTypedArray()) == pages.map { it.title } }

    @Test
    fun pagesIsUnderBotsAndWhatOthersSharedIsUnderTheLine() {
        for (spaces in listOf(arrayOf("Personal"), arrayOf("Personal", "Work", "School"))) server(*spaces).home {
            assertEquals(listOf<String>("Bots", "Pages", "Artifacts", "Boards", "Plugins", "Usage", "Space settings", "Shared with me", "Settings"), bar())
            onNode(hasContentDescription("Pages") and isSelectable()).assertIsSelected()
        }
    }

    @Test
    fun theListHasThePinnedFirstAndWhoMadeEach() = server("Personal", "Work").home {
        assertEquals(listOf<String>("Penang weekend", "House budget", "Flight prices"), titles(weekend, budget, flights))
        assertTrue(shows("Search pages in Personal") && shows("Choose a page"))
        val first = onAllNodes(row("Penang weekend")).onFirst().fetchSemanticsNode().config
        assertEquals("Pinned", first.getOrNull(SemanticsProperties.StateDescription))
        assertTrue(first[SemanticsProperties.Text].any { it.text == "Personal bot" })
        assertFalse(shows("page p1"), "nothing opens by itself")
    }

    @Test
    fun withOneSpaceTheWordsNameNone() {
        server().home { assertTrue(shows("Search pages") && !shows("Search pages in Personal")) }
        server(pages = emptyList()).home(shown = "No pages yet") { assertFalse(shows("Search pages")) }
    }

    @Test
    fun anEmptySpaceSaysSo() = server("Personal", "Work", "School", pages = emptyList()).home(shown = "No pages in Personal yet") {
        assertTrue(shows("Pages your bots build, like dashboards, trackers and plans, collect here."))
    }

    @Test
    fun aSearchAsksTheServer() = server("Personal", "Work").home {
        onNode(hasSetTextAction()).performTextInput("flight")
        waitGone("House budget")
        assertTrue(shows("Flight prices"))
        assertEquals("flight" to null, lists.last())
        onNode(hasSetTextAction()).performTextInput("zz")
        waitFor("No pages match “flightzz”.")
        onNode(hasSetTextAction()).performTextClearance()
        waitFor("House budget")
    }

    @Test
    fun aListThatFailsCanBeTriedAgain() {
        val server = server()
        val works = server.answersTo.getValue("/pages")
        server.answersTo["/pages"] = { 503 to """{"code":"X","status":503,"message":"No"}""" }
        server.home(shown = "Could not load the pages.") {
            server.answersTo["/pages"] = works
            onNodeWithText("Try again").performClick()
            waitFor("House budget")
            assertFalse(shows("Could not load the pages."))
        }
    }

    @Test
    fun moreLoadAtTheEndOfTheList() {
        val many = List(30) { Made("m$it", "Page number $it", 10) }
        val server = server()
        server.answersTo["/pages"] = { asked ->
            lists += asked["query"] to asked["cursor"]
            200 to if (asked["cursor"] == null) listOf(*many.toTypedArray(), next = "c1") else listOf(Made("last", "The last one", 50))
        }
        server.home(shown = "Page number 0") {
            assertEquals(listOf<Pair<String?, String?>>(null to null), lists.distinct())
            onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex)).performScrollToIndex(29)
            waitUntil("the next ones are asked for", 10_000) { null to "c1" in lists }
            waitForIdle()
            onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex)).performScrollToIndex(30)
            waitFor("The last one")
            assertEquals(1, lists.count { it.second == "c1" })
        }
    }

    @Test
    fun aPageOpensBesideTheListWithItsOwnActions() = server("Personal", "Work").home {
        open(budget)
        assertEquals(true, onAllNodes(row("House budget")).onFirst().fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))
        assertTrue(shows("Pin page") && shows("Share page") && shows("Full size"))
        assertFalse(shows("Close page"))
        val page = onNodeWithText("page p2").fetchSemanticsNode().boundsInRoot
        assertTrue(page.left >= onAllNodes(row("House budget")).onFirst().fetchSemanticsNode().boundsInRoot.right)
        open(flights)
        assertFalse(shows("page p2"))
        press("Full size")
        waitFor("Back to the side")
        assertEquals(0f, onNodeWithText("page p3").fetchSemanticsNode().boundsInRoot.left, "it is over the whole window")
        press("Back to the side")
        waitFor("Full size")
        assertTrue(onNodeWithText("page p3").fetchSemanticsNode().boundsInRoot.left > 320f)
        // Elsewhere and back, it is still open.
        press("Artifacts")
        assertFalse(shows("page p3"))
        press("Pages")
        waitFor("page p3")
    }

    @Test
    fun aPinMovesItsRow() {
        val server = server()
        server.home {
            open(flights)
            waitFor("Pin page")
            server.answer("/sidebar-pins", pins(weekend, flights))
            press("Pin page")
            waitForOrder(weekend, flights, budget)
            assertEquals("""{"pageId":"p3"}""", server.sentTo("/sidebar-pins").single())
            server.answer("/sidebar-pins", pins(flights))
            server.answer("/sidebar-pins/remove", """{"ok":true}""")
            choose("Penang weekend", "Unpin page")
            waitForOrder(flights, budget, weekend)
            assertEquals("""{"pageId":"p1"}""", server.sentTo("/sidebar-pins/remove").single())
        }
    }

    /** A list longer than the window keeps its top in sight, and so the page that moved there. */
    @Test
    fun aPageThatIsPinnedStaysInSight() {
        val notes = (1..20).map { Made("n$it", "Note $it", 10 + it) }
        val server = server(pages = notes)
        server.home(shown = "Note 1") {
            open(notes[2])
            waitFor("Pin page")
            server.answer("/sidebar-pins", pins(notes[2]))
            press("Pin page")
            waitForOrder(notes[2], notes[0], notes[1])
            onAllNodes(row("Note 3")).onFirst().assertIsDisplayed()
        }
    }

    @Test
    fun aPinThatIsRefusedGoesBackAndSaysSo() {
        val server = server()
        server.answers["/sidebar-pins"] = { sent -> if (sent.isEmpty()) 200 to pins(weekend) else 500 to "{}" }
        server.home {
            choose("Flight prices", "Pin page")
            waitFor("Could not pin the page")
            waitForOrder(weekend, budget, flights)
        }
    }

    @Test
    fun aDeletedPageLeavesTheListAndThePane() {
        val server = server()
        server.home {
            open(budget)
            choose("House budget", "Delete")
            waitFor("Delete \"House budget\"?")
            assertEquals(emptyList(), server.sentTo("/pages/p2/remove"), "only once the person agrees")
            server.answer("/pages/p2/remove", """{"code":"X","status":500,"message":"No"}""", 500)
            onNode(hasText("Delete") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
            waitFor("Could not delete the page. Try again.")
            server.answer("/pages/p2/remove", """{"ok":true}""")
            onNode(hasText("Delete") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
            waitGone("House budget")
            assertFalse(shows("page p2"))
            assertTrue(shows("Choose a page") && shows("Flight prices"))
        }
    }

    @Test
    fun aPageDeletedElsewhereSaysSoAndLeavesTheList() {
        val server = server()
        server.answer("/pages/p2", """{"code":"NOT_FOUND","status":404,"message":"No"}""", 404)
        server.answer("/pages/p3", """{"code":"X","status":500,"message":"No"}""", 500)
        server.home {
            onAllNodes(row("House budget")).onFirst().performClick()
            waitFor("This page was deleted, or you can't open it.")
            waitGone("House budget")
            assertFalse(shows("Try again"))
            // Any other trouble may pass.
            onAllNodes(row("Flight prices")).onFirst().performClick()
            waitFor("Try again")
            assertFalse(shows("This page was deleted, or you can't open it."))
        }
    }

    @Test
    fun anotherSpaceNeverShowsThePagesOfTheOneBefore() {
        val server = server("Personal", "Work", "School")
        val late = Held(listOf(Made("late", "Late from Personal", 1)))
        val work = Held(listOf(Made("w1", "Invoices", 5, of = "work-bot")))
        server.home {
            open(budget)
            // Personal is asked again, and answers only after Work has.
            server.answersTo.remove("/pages")
            server.answers["personal:/pages"] = late
            server.answers["work:/pages"] = work
            press("Artifacts")
            press("Pages")
            mainClock.autoAdvance = false
            onAllNodes(hasContentDescription("Work") and hasClickAction()).onFirst().performClick()
            var ofWork = 0
            repeat(30) { frame ->
                mainClock.advanceTimeByFrame()
                if (!onNode(hasContentDescription("Work") and isSelectable()).fetchSemanticsNode().config[SemanticsProperties.Selected]) return@repeat
                ofWork++
                for (old in listOf<String>("House budget", "Flight prices", "page p2")) assertFalse(shows(old), "$old at frame $frame")
            }
            assertTrue(ofWork > 20, "$ofWork frames of Work")
            mainClock.autoAdvance = true
            waitForIdle()
            assertFalse(shows("House budget") || shows("page p2"))
            work.letGo()
            waitFor("Invoices")
            late.letGo()
            waitForIdle()
            assertFalse(shows("Late from Personal") || shows("House budget"))
            assertEquals("work", server.askedIn("/pages").last())
            press("Personal")
            waitFor("Late from Personal")
            assertFalse(shows("Invoices"))
        }
    }

    @Test
    fun whatOthersSharedIsOfNoSpace() {
        server("Personal", "Work").home(destination = Destination.SHARED_PAGES, shown = "Kitchen plan") {
            waitFor("page Oak")
            assertTrue(shows("Your account") && shows("These pages come from other people and show in every Space."))
            assertFalse(shows("Work") || shows("Yours"))
            press("Artifacts")
            waitFor("No files in Personal yet")
            assertFalse(shows("Yours") || onAllNodesWithText("Shared with me").fetchSemanticsNodes().isNotEmpty(), "Artifacts has files only")
            press("Shared with me")
            waitFor("Kitchen plan")
        }
        server().home(destination = Destination.SHARED_PAGES, shown = "Kitchen plan") {
            assertFalse(shows("Your account") || shows("These pages come from other people and show in every Space."), "one Space is not spoken of")
        }
    }

    @Test
    fun theLinksOpenThePlaces() = server("Personal", "Work").home(destination = Destination.CHATS, shown = "Personal bot") {
        assertTrue(commands.openLink("nadi2://shared-pages"))
        waitFor("Shared by Farid Hassan")
        assertTrue(commands.openLink("nadi2://pages"))
        waitFor("House budget")
        assertTrue(commands.openLink("nadi2://artifacts"))
        waitFor("No files in Personal yet")
    }

    @Test
    fun aServerWithoutTheListHasNoPlaceForIt() {
        server(without = setOf(ServerRoute.PAGES)).home(destination = Destination.CHATS, shown = "Personal bot") {
            waitFor("Shared with me")
            assertEquals(listOf<String>("Bots", "Artifacts", "Boards"), bar().take(3))
            assertTrue(commands.openLink("nadi2://pages"))
            waitFor("No artifacts yet")
            assertEquals(emptyList(), lists)
        }
        server(without = setOf(ServerRoute.PAGE_REVIEWS)).home {
            assertFalse("Shared with me" in bar())
            assertTrue(commands.openLink("nadi2://shared-pages"))
            waitFor("No artifacts yet")
        }
    }

    @Test
    fun theKeyboardReachesThePlacesAndThePages() = server().home(destination = Destination.ARTIFACTS, shown = "No artifacts yet") {
        waitFor("Shared with me")
        onNode(hasContentDescription("Bots") and isSelectable()).requestFocus()
        onNode(hasContentDescription("Bots") and isSelectable()).performKeyInput { pressKey(Key.Tab) }
        onNode(hasContentDescription("Pages") and isSelectable()).assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        waitFor("House budget")
        onAllNodes(row("House budget")).onFirst().requestFocus()
        onAllNodes(row("House budget")).onFirst().performKeyInput { pressKey(Key.Enter) }
        waitFor("page p2")
    }

    /** The keyboard's place has an outline, also in the list. A click gives it the focus and no outline. */
    @Test
    fun onlyTheKeyboardDrawsAnOutline() = server().home {
        waitFor("House budget")
        fun outlined(node: SemanticsNodeInteraction): Boolean = node.captureToImage().toPixelMap().let { it[it.width / 2, 1] != it[it.width / 2, 5] }
        val place = onNode(hasContentDescription("Pages") and isSelectable())
        for (node in listOf<SemanticsNodeInteraction>(place, onAllNodes(row("House budget")).onFirst())) {
            node.performClick()
            waitForIdle()
            assertFalse(outlined(node), "after a click")
            onNode(hasSetTextAction()).requestFocus()
            waitForIdle()
            node.requestFocus()
            waitForIdle()
            assertTrue(outlined(node), "after the keyboard")
        }
    }

    @Test
    fun theListCollapsesAndItsIconBringsItBack() = server().home {
        open(budget)
        press("Collapse sidebar")
        waitGone("Flight prices")
        assertTrue(shows("page p2"))
        press("Pages")
        waitFor("Flight prices")
    }

    @Test
    fun aNarrowWindowHasThemInArtifactsAsBefore() = server().home(destination = Destination.SHARED_PAGES, shown = "Kitchen plan", size = onPhone) {
        // The first one opens over the list, which is then there with its tabs.
        press("Close page")
        assertTrue(shows("Yours"))
        onNode(hasText("Artifacts") and isSelectable()).assertIsSelected()
    }

    /** An iPhone is as it was: no Pages, and what others shared is in Artifacts. */
    @Test
    fun aPhoneHasNoPagesAndSharedIsStillInArtifacts() = server("Personal", "Work").home(touch, Destination.CHATS, shown = "Personal bot", size = onPhone) {
        val row = onAllNodes(isSelectable() and hasAnyAncestor(hasContentDescription("Main sections"))).fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.left }.map { it.config[SemanticsProperties.Text].single().text }
        assertEquals(listOf<String>("Bots", "Boards", "Plugins", "Artifacts", "Settings"), row)
        assertFalse(shows("Shared with me"))
        for (link in listOf<String>("nadi2://shared-pages", "nadi2://pages")) {
            assertTrue(commands.openLink(link))
            waitFor("No files in Personal yet")
            onNode(hasText("Artifacts") and isSelectable()).assertIsSelected()
            assertTrue(shows("Yours") && shows("Shared with me"))
            onAllNodes(hasText("Bots") and isSelectable()).onLast().performClick()
            waitFor("Personal bot")
        }
        assertTrue(commands.openLink("nadi2://artifacts"))
        waitFor("Shared with me")
        onNodeWithText("Shared with me").performClick()
        waitFor("Kitchen plan")
        assertEquals(emptyList(), lists, "the list of pages is not read")
    }

    /** The same on its side, and on an iPad, where the icon bar stands. */
    @Test
    fun touchWithTheIconBarIsAsItWasToo() = server("Personal", "Work").home(touch, Destination.ARTIFACTS, shown = "Yours", size = DpSize(852.dp, 700.dp)) {
        assertEquals(listOf<String>("Bots", "Artifacts", "Boards", "Plugins", "Usage", "Space settings", "Settings"), bar())
        onNodeWithText("Shared with me").performClick()
        waitFor("Kitchen plan")
        assertTrue(commands.openLink("nadi2://shared-pages"))
        waitForIdle()
        onNode(hasContentDescription("Artifacts") and isSelectable()).assertIsSelected()
        assertNotEquals(true, shows("Your account"))
    }
}
