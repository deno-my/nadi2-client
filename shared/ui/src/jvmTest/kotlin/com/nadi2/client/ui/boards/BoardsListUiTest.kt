package com.nadi2.client.ui.boards

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.SidebarViewModel
import com.nadi2.client.ui.computers.BotComputerTest
import com.nadi2.client.ui.pages.LocalPageWeb
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The list of boards hides as the chat list does: with the button, and by itself beside an open item. */
@OptIn(ExperimentalTestApi::class)
internal class BoardsListUiTest : BotComputerTest() {
    private val commands = AppCommands()
    private val saved = InMemoryLocalPreferences()
    private val listHidden get() = InMemoryLocalPreferences(mapOf(SidebarViewModel.KEY_BOARDS_EXPANDED to false))

    private fun shop() = BoardsServer().shop().board("suppliers", "Suppliers").item("suppliers", "noor", "name" to "Noor", "status" to "lead")

    private fun boards(server: BoardsServer = shop(), window: Int = LAPTOP, preferences: LocalPreferences = saved, destination: Destination = Destination.BOARDS, test: ComposeUiTest.() -> Unit) =
        boardsApp(server, preferences = preferences, destination = destination, window = window, commands = commands, test = test)

    private fun ComposeUiTest.press(name: String) = onNodeWithContentDescription(name).performClick()

    private fun ComposeUiTest.rail(place: String) = onNode(hasContentDescription(place) and isSelectable()).performClick()

    private fun ComposeUiTest.waitForList(shown: Boolean) = waitUntil(conditionDescription = "the list ${if (shown) "shows" else "is hidden"}", timeoutMillis = 10_000) { shows(LIST) == shown }

    private fun card(name: String, status: String) = hasText(name) and hasAnyAncestor(hasTestTag(KANBAN_COLUMN_TAG + status))

    private fun ComposeUiTest.openItem(name: String, status: String) {
        waitUntil("$name is on the board", 10_000) { onAllNodes(card(name, status)).fetchSemanticsNodes().isNotEmpty() }
        onNode(card(name, status)).performClick()
        waitFor(CLOSE_ITEM)
    }

    private fun ComposeUiTest.closeItem() {
        press(CLOSE_ITEM)
        waitGone(CLOSE_ITEM)
    }

    /** The left edge of the open board's first column. */
    private fun ComposeUiTest.boardStart(): Float = with(density) { onNode(hasTestTag(KANBAN_COLUMN_TAG + "lead")).fetchSemanticsNode().boundsInRoot.left.toDp().value }

    @Test
    fun theButtonAndTheShortcutHideTheListAndTheBoardFillsThePanel() {
        boards {
            waitUntil("the board shows", 10_000) { onAllNodes(card("Farid", "lead")).fetchSemanticsNodes().isNotEmpty() }
            waitForList(true)
            assertEquals(52f + 264f + 1f + 28f, boardStart(), 1f)
            press(COLLAPSE)
            waitForList(false)
            waitFor(EXPAND)
            waitUntil("the board starts after the icon bar", 10_000) { boardStart() < 52f + 28f + 1f }
            onNode(hasContentDescription("Boards") and isSelectable()).assertExists("the icon bar stays")
            assertEquals(false, saved.boolean(SidebarViewModel.KEY_BOARDS_EXPANDED))
            commands.send(AppCommand.ToggleSidebar)
            waitForList(true)
            commands.send(AppCommand.ToggleSidebar)
            waitForList(false)
        }
        assertEquals(false, saved.boolean(SidebarViewModel.KEY_BOARDS_EXPANDED))
        assertNull(saved.boolean(SidebarViewModel.KEY_EXPANDED), "the chat list's choice is its own")
        // The next launch.
        boards {
            waitFor(EXPAND)
            waitForList(false)
            rail("Chats")
            waitForList(true)
            // Leaves only the boards as they are.
            press(COLLAPSE)
            waitForList(false)
            rail("Boards")
            waitForList(true)
        }
        assertEquals(false, saved.boolean(SidebarViewModel.KEY_EXPANDED))
        assertEquals(true, saved.boolean(SidebarViewModel.KEY_BOARDS_EXPANDED), "the Boards icon brings the list back")
    }

    @Test
    fun theListMakesRoomForAnItemAndComesBackAfterIt() {
        boards {
            waitForList(true)
            openItem("Farid", "lead")
            waitForList(false)
            closeItem()
            waitForList(true)
        }
        assertNull(saved.boolean(SidebarViewModel.KEY_BOARDS_EXPANDED), "the kept choice is left alone")
    }

    @Test
    fun everyWayToTheListBringsItBackUntilTheItemCloses() {
        val ways = listOf<Pair<String, ComposeUiTest.() -> Unit>>(
            "the sidebar button" to { press(EXPAND) },
            "the shortcut" to { commands.send(AppCommand.ToggleSidebar) },
            "the Boards icon" to { rail("Boards") },
        )
        for ((way, bring) in ways) {
            val preferences = InMemoryLocalPreferences()
            boards(preferences = preferences) {
                openItem("Farid", "lead")
                waitForList(false)
                bring()
                waitForList(true)
                assertTrue(shows(CLOSE_ITEM), "$way leaves the item open")
                closeItem()
                waitForList(true)
                openItem("Farid", "lead")
                waitForList(false)
            }
            assertNull(preferences.boolean(SidebarViewModel.KEY_BOARDS_EXPANDED), "$way is not kept")
        }
    }

    @Test
    fun aListThePersonHidStaysHiddenAfterAnItem() {
        val preferences = listHidden
        boards(preferences = preferences) {
            openItem("Farid", "lead")
            waitForList(false)
            press(EXPAND)
            waitForList(true)
            closeItem()
            waitForList(false)
        }
        assertEquals(false, preferences.boolean(SidebarViewModel.KEY_BOARDS_EXPANDED))
    }

    @Test
    fun anotherItemOfTheBoardChangesNothingAndAnotherBoardStartsAfresh() = boards {
        openItem("Farid", "lead")
        waitForList(false)
        openItem("Aina", "talking")
        waitForIdle()
        assertFalse(shows(LIST))
        press(EXPAND)
        waitForList(true)
        openItem("Farid", "lead")
        waitForIdle()
        assertTrue(shows(LIST))
        // The other board closes the item, so the list shows as before it.
        onAllNodes(hasContentDescription("Suppliers", substring = true) and hasClickAction()).onFirst().performClick()
        waitGone(CLOSE_ITEM)
        waitForList(true)
        openItem("Noor", "lead")
        waitForList(false)
    }

    @Test
    fun theListStaysWhereTheBoardAndTheItemHaveRoom() {
        for ((window, stays) in listOf(1645 to false, 1646 to true)) boards(window = window, preferences = InMemoryLocalPreferences()) {
            openItem("Farid", "lead")
            waitForIdle()
            waitForList(stays)
        }
    }

    @Test
    fun withNoBoardToShowTheListStaysAndNothingHidesIt() {
        for ((server, says) in listOf(BoardsServer() to "Blank board", BoardsServer(missing = true) to "Boards")) {
            val preferences = listHidden
            boards(server, preferences = preferences) {
                waitFor(says)
                waitForList(true)
                assertFalse(shows(COLLAPSE) || shows(EXPAND), "there is no button that would do nothing")
                commands.send(AppCommand.ToggleSidebar)
                waitForIdle()
                assertTrue(shows(LIST))
            }
            assertEquals(false, preferences.boolean(SidebarViewModel.KEY_BOARDS_EXPANDED), "the kept choice is left alone")
        }
        // The ways to begin a board take the open one's place.
        boards {
            waitForList(true)
            waitFor(COLLAPSE)
            press("New board")
            waitFor("Blank board")
            waitGone(COLLAPSE)
            assertTrue(shows(LIST))
        }
    }

    @Test
    fun otherPagesHaveNoButtonAndTheShortcutLeadsFromThemToTheChats() = boards(destination = Destination.USAGE) {
        waitFor("Usage")
        waitForIdle()
        for (place in listOf("Usage", "Artifacts", "App Connect", "Settings")) {
            rail(place)
            waitForIdle()
            assertFalse(shows(COLLAPSE) || shows(EXPAND), "$place has no sidebar button")
        }
        commands.send(AppCommand.ToggleSidebar)
        waitFor(COLLAPSE)
        onNode(hasContentDescription("Chats") and isSelectable()).fetchSemanticsNode()
        waitForList(true)
        assertNull(saved.boolean(SidebarViewModel.KEY_BOARDS_EXPANDED))
    }

    /** Draws a page as the words "page one". */
    private val drawnPages: @Composable (@Composable () -> Unit) -> Unit = { content ->
        CompositionLocalProvider(LocalPageWeb provides { _, modifier, _, _ -> Text("page one", modifier) }, content = content)
    }

    private fun chatsAndBoards(): FakeHome = server().apply {
        answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"},{"kind":"page","pageId":"p1","title":"Penang weekend"}"""))
        answer("/pages/p1", """{"id":"p1","title":"Penang weekend","html":"<p>Hello</p>","updatedAt":"2026-12-24T01:00:00.000Z"}""")
        answer("/sidebar-pins", "[]")
        answer(
            "/collections",
            """[{"id":"customers","spaceId":"home","name":"Customers","icon":null,"iconColor":null,"createdByBotId":null,"createdByUserId":"me","memberUserId":null,"kind":null,"views":[],"archivedAt":null,"recordCount":1,
                "createdAt":"2027-01-01T00:00:00.000Z","updatedAt":"2027-01-01T00:00:00.000Z","fields":[{"id":"name","name":"Name","type":"text","primary":true,"required":true},
                {"id":"status","name":"Status","type":"select","options":[{"id":"lead","label":"Lead","color":"blue"}]}]}]""",
        )
        answer(
            "/collections/customers/records",
            """[{"id":"farid","collectionId":"customers","spaceId":"home","values":{"name":"Farid","status":"lead"},"startsAt":null,"endsAt":null,"allDay":true,"keys":[],"createdByBotId":null,"createdByUserId":"me",
                "archivedAt":null,"createdAt":"2027-01-08T03:00:00.000Z","updatedAt":"2027-01-08T03:00:00.000Z"}]""",
        )
    }

    /** Goes between the chats and Boards by Back and Forward, which bring no list back. */
    private fun ComposeUiTest.goBack() = commands.send(AppCommand.Back)

    private fun ComposeUiTest.goForward() = commands.send(AppCommand.Forward)

    @Test
    fun nothingLeaksBetweenTheChatsAndBoards() {
        for (computer in listOf(false, true)) {
            val preferences = InMemoryLocalPreferences()
            chatsAndBoards().openHome(Nadi2FormFactor.DESKTOP, size = DpSize(LAPTOP.dp, 923.dp), preferences = preferences, commands = commands, around = drawnPages) {
                waitForList(true)
                rail("Boards")
                openItem("Farid", "lead")
                waitForList(false)
                // The open item is no reason for the chat list to hide.
                goBack()
                waitFor("Here is the plan")
                waitForList(true)
                if (computer) {
                    openPanel()
                } else {
                    onAllNodes(hasText("Penang weekend") and hasClickAction()).onLast().performClick()
                    waitFor("page one")
                }
                waitForList(false)
                press(EXPAND)
                waitForList(true)
                // The chat list was brought back, and the boards' was not.
                goForward()
                waitFor(CLOSE_ITEM)
                waitForList(false)
                closeItem()
                waitForList(true)
                press(COLLAPSE)
                waitForList(false)
                goBack()
                waitFor("Here is the plan")
                waitFor(COLLAPSE)
            }
            assertNull(preferences.boolean(SidebarViewModel.KEY_EXPANDED), "nothing was chosen for the chat list but beside what was open")
            assertEquals(false, preferences.boolean(SidebarViewModel.KEY_BOARDS_EXPANDED))
        }
    }

    private companion object {
        const val LAPTOP = 1470

        /** Only there beside a list that shows. */
        const val LIST = "Resize the sidebar. Double-click to reset its width."
        const val EXPAND = "Expand sidebar"
        const val COLLAPSE = "Collapse sidebar"
        const val CLOSE_ITEM = "Close item"
    }
}
