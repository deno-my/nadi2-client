package com.nadi2.client.ui.pages

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.links.AppLink
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.SidebarViewModel
import com.nadi2.client.ui.computers.BotComputerTest
import com.nadi2.client.ui.computers.BotComputers
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The chat list makes room for a page beside the chat as it does for a computer, and through a change from one to the other. */
@OptIn(ExperimentalTestApi::class)
internal class PageRoomUiTest : BotComputerTest() {
    private val laptop = DpSize(1470.dp, 923.dp)
    private val desktop = Nadi2FormFactor.DESKTOP
    private val commands = AppCommands()
    private val saved = InMemoryLocalPreferences()
    private val listHidden get() = InMemoryLocalPreferences(mapOf(SidebarViewModel.KEY_EXPANDED to false))

    /** Draws a page as the words "page one" or "page two". */
    private val drawnPages: @Composable (@Composable () -> Unit) -> Unit = { content ->
        CompositionLocalProvider(LocalPageWeb provides { html, modifier, _, _ -> Text(if ("Hello" in html) "page one" else "page two", modifier) }, content = content)
    }

    private val cards = """{"kind":"text","text":"Here is the plan"},{"kind":"page","pageId":"p1","title":"Penang weekend"},{"kind":"page","pageId":"p2","title":"Weekly plan"}"""

    private fun pages() = server().apply {
        answer("/thread", FakeHome.thread(cards))
        answer("/pages/p1", """{"id":"p1","title":"Penang weekend","html":"<p>Hello</p>","updatedAt":"2026-12-24T01:00:00.000Z"}""")
        answer("/pages/p2", """{"id":"p2","title":"Weekly plan","html":"<p>Monday</p>","updatedAt":"2026-12-24T01:00:00.000Z"}""")
    }

    private fun FakeHome.home(size: DpSize = laptop, preferences: LocalPreferences = saved, form: Nadi2FormFactor = desktop, start: HomeStart? = null, shown: String? = null, test: ComposeUiTest.() -> Unit) =
        openHome(form, size = size, preferences = preferences, commands = commands, start = start, shown = shown, around = drawnPages, test = test)

    private fun ComposeUiTest.card(title: String) = onAllNodes(hasText(title) and hasClickAction()).onLast().performClick()

    private fun ComposeUiTest.openFirst() {
        waitFor("Penang weekend")
        card("Penang weekend")
        waitFor("page one")
    }

    private fun ComposeUiTest.press(name: String) = onNodeWithContentDescription(name).performClick()

    private fun ComposeUiTest.waitForList(shown: Boolean) = waitUntil(conditionDescription = "the list ${if (shown) "shows" else "is hidden"}", timeoutMillis = 10_000) { shows(LIST) == shown }

    /** Does [change] and looks at every frame until [done] shows and a while after: the list is [shown] in all of them. */
    private fun ComposeUiTest.listStays(shown: Boolean, done: String, change: () -> Unit) {
        waitForIdle()
        mainClock.autoAdvance = false
        change()
        var after = 0
        val end = System.currentTimeMillis() + 10_000
        while (after < 30) {
            assertTrue(System.currentTimeMillis() < end, "\"$done\" shows")
            mainClock.advanceTimeByFrame()
            assertEquals(shown, shows(LIST), "the list shows")
            assertEquals(!shown, shows(EXPAND), "the sidebar button offers it")
            if (after > 0 || shows(done)) after++ else Thread.sleep(2)
        }
        mainClock.autoAdvance = true
    }

    @Test
    fun theListMakesRoomForAPageAndComesBackAfterIt() {
        pages().home {
            waitForList(true)
            openFirst()
            waitForList(false)
            press(CLOSE_PAGE)
            waitForList(true)
        }
        assertNull(saved.boolean(SidebarViewModel.KEY_EXPANDED), "the kept choice is left alone")
    }

    @Test
    fun theListStaysInTheSameWindowsForAPageAsForAComputer() {
        for ((width, stays) in listOf(1761 to false, 1762 to true)) pages().home(DpSize(width.dp, 923.dp)) {
            openFirst()
            waitForIdle()
            waitForList(stays)
            press(CLOSE_PAGE)
            waitForList(true)
            openPanel()
            waitForIdle()
            waitForList(stays)
        }
    }

    @Test
    fun aListThePersonHidStaysHidden() {
        val preferences = listHidden
        pages().home(DpSize(1920.dp, 1050.dp), preferences) {
            openFirst()
            waitForList(false)
            press(CLOSE_PAGE)
            waitGone("page one")
            waitForIdle()
            waitForList(false)
        }
        assertEquals(false, preferences.boolean(SidebarViewModel.KEY_EXPANDED))
    }

    @Test
    fun everyWayToTheListBringsItBackUntilThePageCloses() {
        val ways = listOf<Pair<String, ComposeUiTest.() -> Unit>>(
            "the sidebar button" to { press(EXPAND) },
            "the shortcut" to { commands.send(AppCommand.ToggleSidebar) },
            "the Bots icon" to { onNode(hasContentDescription("Chats") and isSelectable()).performClick() },
            "search" to { commands.send(AppCommand.Search) },
            "a new bot" to { commands.send(AppCommand.New) },
        )
        for ((way, bring) in ways) {
            val preferences = listHidden
            pages().home(preferences = preferences) {
                openFirst()
                waitForList(false)
                bring()
                waitForList(true)
                assertTrue(shows("page one"), "$way leaves the page open")
            }
            assertEquals(false, preferences.boolean(SidebarViewModel.KEY_EXPANDED), "$way is not kept")
        }
        pages().home {
            openFirst()
            waitForList(false)
            press(EXPAND)
            waitForList(true)
            press(CLOSE_PAGE)
            waitGone("page one")
            openFirst()
            waitForList(false)
        }
    }

    @Test
    fun aChangeOfWhatStandsThereNeitherShowsTheListNorLosesTheChoice() {
        for (broughtBack in listOf(false, true)) {
            val preferences = InMemoryLocalPreferences()
            pages().home(preferences = preferences) {
                openFirst()
                waitForList(false)
                if (broughtBack) {
                    press(EXPAND)
                    waitForList(true)
                }
                listStays(broughtBack, "page two") { card("Weekly plan") }
                listStays(broughtBack, "Writer’s computer") { press("Bot’s computer") }
                assertFalse(shows("page two"), "the computer took its place")
                listStays(broughtBack, "page one") { card("Penang weekend") }
                assertFalse(shows("Writer’s computer"), "the page took its place")
                // A link closes what is open before its page opens.
                listStays(broughtBack, "page two") { commands.send(AppCommand.OpenLink(AppLink.Page("p2", "a"))) }
                press("Bot’s computer")
                waitFor("Writer’s computer")
                listStays(broughtBack, "page one") { commands.send(AppCommand.OpenLink(AppLink.Page("p1"))) }
                press(CLOSE_PAGE)
                waitForList(true)
            }
            assertNull(preferences.boolean(SidebarViewModel.KEY_EXPANDED))
        }
    }

    @Test
    fun aListHiddenBeforeIsHiddenAgainAfterAChange() = pages().home(preferences = listHidden) {
        openFirst()
        press(EXPAND)
        waitForList(true)
        press("Bot’s computer")
        waitFor("Writer’s computer")
        waitForList(true)
        press("Close the computer")
        waitForList(false)
    }

    @Test
    fun anotherChatClosesThePageAndStartsAfresh() {
        val server = pages()
        server.answer("/sidebar-pins", """[{"id":"s1","pageId":"p2","position":0,"createdAt":"2026-12-20T10:00:00.000Z","page":{"id":"p2","title":"Pinned plan","icon":null,"botId":"b","groupId":null}}]""")
        server.home {
            openFirst()
            waitForList(false)
            press(EXPAND)
            waitForList(true)
            // The list does not hide for a moment as the page goes with its chat.
            listStays(true, "Researcher") { onAllNodes(hasText("Researcher")).onFirst().performClick() }
            waitGone("page one")
            openFirst()
            waitForList(false)
            press(EXPAND)
            waitFor("Pinned plan")
            onAllNodes(hasText("Writer")).onFirst().performClick()
            waitGone("page one")
            openFirst()
            press(EXPAND)
            waitForList(true)
            // The pinned page opens beside its own bot's chat, where nothing was chosen yet.
            onNodeWithText("Pinned plan").performClick()
            waitFor("page two")
            waitForList(false)
        }
    }

    @Test
    fun fullSizeAndBackKeepTheListAsItWas() {
        for (broughtBack in listOf(false, true)) pages().home(preferences = InMemoryLocalPreferences()) {
            openFirst()
            waitForList(false)
            if (broughtBack) press(EXPAND)
            waitForList(broughtBack)
            listStays(broughtBack, "Back to the side") { press("Full size") }
            listStays(broughtBack, "Full size") { press("Back to the side") }
        }
    }

    @Test
    fun aComputerOverAPageKeepsTheListAsItWas() {
        for (broughtBack in listOf(false, true)) {
            held = false
            val server = pages()
            server.asksInChat()
            server.answers["/thread"]!!("").let { (_, body) -> server.answer("/thread", body.replace("""{"kind":"text","text":"Here is the plan"}""", cards)) }
            server.home(preferences = InMemoryLocalPreferences()) {
                openFirst()
                waitForList(false)
                if (broughtBack) press(EXPAND)
                waitForList(broughtBack)
                listStays(broughtBack, "screen to use") { onAllNodes(hasText("Take control") and hasClickAction()).onFirst().performClick() }
                listStays(broughtBack, "page one") { onAllNodes(hasContentDescription("Close the computer") and hasClickAction()).onLast().performClick() }
                waitGone("Writer’s computer")
                assertTrue(shows("page one"), "the page is there as before")
                waitForList(broughtBack)
            }
        }
    }

    @Test
    fun theChatBesideAComputerOverAPageLeavesThePageAndTheListAsTheyWere() {
        for (broughtBack in listOf(false, true)) {
            held = false
            val server = pages()
            server.asksInChat()
            server.answers["/thread"]!!("").let { (_, body) -> server.answer("/thread", body.replace("""{"kind":"text","text":"Here is the plan"}""", cards)) }
            server.home(preferences = InMemoryLocalPreferences(mapOf(BotComputers.KEY_CHAT to true))) {
                openFirst()
                waitForList(false)
                if (broughtBack) press(EXPAND)
                waitForList(broughtBack)
                onAllNodes(hasText("Take control") and hasClickAction()).onFirst().performClick()
                waitFor("screen to use")
                waitFor("Hide chat")
                waitForList(false)
                assertTrue(shows("Penang weekend"), "the chat stands beside the computer")
                assertFalse(shows("page one"), "the page is not drawn over it")
                onAllNodes(hasContentDescription("Close the computer") and hasClickAction()).onLast().performClick()
                waitGone("Writer’s computer")
                waitFor("page one")
                waitForList(broughtBack)
            }
        }
    }

    @Test
    fun aPageWithNoChatBesideItLeavesTheListAlone() = pages().home(start = HomeStart(), shown = "Writer") {
        waitForList(true)
        commands.send(AppCommand.OpenLink(AppLink.Page("p1")))
        waitFor("page one")
        waitForIdle()
        waitForList(true)
        assertTrue(shows("Back to the side"), "it is over the whole window")
    }

    @Test
    fun aChoiceIsKeptWithAPageInArtifactsOrInANarrowWindow() {
        val narrow = InMemoryLocalPreferences()
        pages().home(DpSize(600.dp, 700.dp), narrow) {
            openFirst()
            commands.send(AppCommand.ToggleSidebar)
            waitForIdle()
        }
        assertEquals(false, narrow.boolean(SidebarViewModel.KEY_EXPANDED), "the phone layout has no list beside the chat")

        val artifacts = listHidden
        val server = pages()
        server.answer("/page-reviews", """{"items":[{"id":"k1","title":"Kitchen plan","owner":"Farid","updatedAt":"2026-12-25T01:00:00.000Z","comments":0}],"nextCursor":null}""")
        server.answer("/page-reviews/k1", """{"id":"k1","title":"Kitchen plan","html":"<p>Hello</p>","document":"<p>Hello</p>","currentVersion":1,"version":1,"owner":false,"canRequestRevision":false}""")
        server.answer("/page-reviews/k1/comments", """{"items":[],"nextCursor":null}""")
        server.open(desktop, chat = null, shown = "Shared with me", destination = Destination.ARTIFACTS, size = laptop, preferences = artifacts, commands = commands, around = drawnPages) {
            onNodeWithText("Shared with me").performClick()
            waitFor("Kitchen plan")
            onAllNodes(hasText("Kitchen plan")).onFirst().performClick()
            waitFor("page one")
            commands.send(AppCommand.ToggleSidebar)
            waitForList(true)
        }
        assertEquals(true, artifacts.boolean(SidebarViewModel.KEY_EXPANDED))
    }

    private companion object {
        /** Only there beside a list that shows. */
        const val LIST = "Resize the sidebar. Double-click to reset its width."
        const val EXPAND = "Expand sidebar"
        const val CLOSE_PAGE = "Close page"
    }
}
