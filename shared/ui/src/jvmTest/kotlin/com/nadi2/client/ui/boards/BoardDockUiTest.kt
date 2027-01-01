package com.nadi2.client.ui.boards

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.SPACE_KEY
import com.nadi2.client.ui.files.CACHE_DIR_PROPERTY
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

private const val POST_FIELDS = """[{"id":"name","name":"Name","type":"text","primary":true,"required":true},
    {"id":"status","name":"Status","type":"select","options":[{"id":"idea","label":"Idea"},{"id":"draft","label":"Draft"},{"id":"planned","label":"Planned"},{"id":"posted","label":"Posted"}]}]"""

private const val WRITER_KEY = "dock.chat.bot.writer"

/** A board beside a chat on a computer and over it on a phone, in the real home against a server that keeps what is changed. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class BoardDockUiTest {
    private val folder: File = Files.createTempDirectory("nadi2-dock-test").toFile()
    private val cacheDir: String? = System.getProperty(CACHE_DIR_PROPERTY)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        System.setProperty(CACHE_DIR_PROPERTY, folder.path)
    }

    @AfterTest
    fun tearDown() {
        if (cacheDir == null) System.clearProperty(CACHE_DIR_PROPERTY) else System.setProperty(CACHE_DIR_PROPERTY, cacheDir)
        folder.deleteRecursively()
        Dispatchers.resetMain()
    }

    private val panel = hasTestTag(DOCKED_BOARD_TAG)
    private val picker = hasTestTag(DOCK_PICKER_TAG)
    private val row = hasTestTag(BOARD_ROW_TAG)
    private fun within(tag: String) = hasAnyAncestor(hasTestTag(tag))

    private fun ComposeUiTest.count(matcher: SemanticsMatcher) = onAllNodes(matcher).fetchSemanticsNodes().size

    private fun ComposeUiTest.awaits(what: String, there: () -> Boolean) = waitUntil(what, timeoutMillis = 8_000) { there() }

    private fun ComposeUiTest.sees(matcher: SemanticsMatcher, what: String) = awaits("$what shows") { count(matcher) > 0 }

    private fun ComposeUiTest.seesNot(matcher: SemanticsMatcher, what: String) = awaits("$what is gone") { count(matcher) == 0 }

    private fun ComposeUiTest.press(matcher: SemanticsMatcher, what: String) {
        sees(matcher and hasClickAction(), what)
        onAllNodes(matcher and hasClickAction()).onLast().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.named(name: String) = press(hasContentDescription(name), name)

    private fun ComposeUiTest.chat(name: String) = press(hasText(name), name)

    private fun ComposeUiTest.bounds(matcher: SemanticsMatcher): Rect = onAllNodes(matcher).onLast().fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.panelHas(text: String) = sees(hasText(text) and within(DOCKED_BOARD_TAG), "“$text” in the panel")

    /** Customers and Tasks at home, and a board of the other Space. */
    private fun server() = BoardsServer().shop().board("tasks", "Tasks").item("tasks", "call", "name" to "Call the printer", "status" to "lead")

    /** A board whose last column is out of sight beside a chat, with more cards than fit under each other. */
    private fun posts() = server().board("posts", "Posts", fields = POST_FIELDS).apply {
        for (n in 1..14) item("posts", "draft$n", "name" to "Draft $n", "status" to "draft")
        for (n in 1..14) item("posts", "posted$n", "name" to "Posted $n", "status" to "posted")
        item("posts", "clip", "name" to "Launch clip", "status" to "idea")
    }

    /** The bot of the open chat begins to work, once the chat hears it. */
    private fun BoardsServer.begins(test: ComposeUiTest) {
        test.awaits("the chat listens") { isHeard }
        test.waitForIdle()
        chat("run.started", "{}")
    }

    private fun open(board: String) = InMemoryLocalPreferences(mapOf(WRITER_KEY to """{"board":"$board"}"""))

    private fun app(server: BoardsServer, preferences: LocalPreferences = InMemoryLocalPreferences(), phone: Boolean = false, window: Int = 1360, test: ComposeUiTest.() -> Unit) =
        boardsApp(server, phone, preferences, Destination.CHATS, window = window, test = test)

    // Opening, swapping and closing

    @Test
    fun aBoardTheBotChangedIsOfferedInTheChatAndOpensBesideIt() {
        val server = server()
        app(server) {
            chat("Writer")
            waitForIdle()
            assertEquals(0, count(panel), "nothing opens by itself")
            server.begins(this)
            server.works("customers", "farid", "status" to "talking")
            sees(row, "the line about the board")
            sees(hasText("1 item changed"), "how many")
            assertEquals(0, count(panel), "a change opens nothing either")
            named("Open the board Customers")
            panelHas("Farid")
            seesNot(row, "the line about the open board")
        }
    }

    @Test
    fun anotherBoardTakesItsPlaceAndOnlyTheXClosesIt() {
        val preferences = open("customers")
        app(server(), preferences) {
            chat("Writer")
            panelHas("Aina")
            press(hasText("Customers") and within(DOCKED_BOARD_TAG), "the board's name")
            sees(hasContentDescription("Tasks, 1 item") and within(DOCK_PICKER_TAG), "the other board")
            assertEquals(1, count(hasContentDescription("Customers, 3 items") and isSelected() and within(DOCK_PICKER_TAG)))
            assertEquals(0, count(hasContentDescription("Clients at work", substring = true)), "a board of another Space is never among them")
            press(hasContentDescription("Tasks, 1 item") and within(DOCK_PICKER_TAG), "Tasks")
            seesNot(picker, "the list of boards")
            panelHas("Call the printer")
            assertEquals(0, count(hasText("Aina")))
            named("Close board")
            seesNot(panel, "the panel")
        }
        app(server(), preferences) {
            chat("Writer")
            waitForIdle()
            assertEquals(0, count(panel), "closed stays closed")
        }
    }

    @Test
    fun theListOfBoardsIsSearchedAndLeftWithTheKeyboard() = app(server(), open("customers")) {
        chat("Writer")
        panelHas("Aina")
        press(hasText("Customers") and within(DOCKED_BOARD_TAG), "the board's name")
        sees(picker, "the list")
        onAllNodes(hasSetTextAction() and within(DOCK_PICKER_TAG)).onLast().performTextInput("tas")
        seesNot(hasContentDescription("Customers, 3 items"), "a board that does not match")
        onAllNodes(hasSetTextAction() and within(DOCK_PICKER_TAG)).onLast().performKeyInput { pressKey(Key.Escape) }
        seesNot(picker, "the list")
        panelHas("Aina")
    }

    @Test
    fun eachChatRemembersItsOwnBoard() {
        val preferences = open("customers")
        app(server(), preferences) {
            chat("Writer")
            panelHas("Aina")
            press(hasText("Customers") and within(DOCKED_BOARD_TAG), "the board's name")
            press(hasContentDescription("Tasks, 1 item") and within(DOCK_PICKER_TAG), "Tasks")
            panelHas("Call the printer")
        }
        assertEquals("""{"board":"tasks"}""", preferences.string(WRITER_KEY))
        app(server(), preferences) {
            chat("Writer")
            panelHas("Call the printer")
        }
    }

    // Spaces

    @Test
    fun anotherSpaceNeverShowsTheOldOnesBoard() {
        val server = server()
        val preferences = InMemoryLocalPreferences(mapOf(WRITER_KEY to """{"board":"customers"}""", "dock.chat.bot.clerk" to """{"board":"clients"}"""))
        app(server, preferences) {
            chat("Writer")
            panelHas("Aina")
            mainClock.autoAdvance = false
            onAllNodes(hasText("Work") and hasClickAction()).onLast().performClick()
            repeat(40) {
                mainClock.advanceTimeByFrame()
                // Only the old chat itself can have its board.
                if (count(hasText("Aina") and within(DOCKED_BOARD_TAG)) > 0) assertEquals(0, count(hasText("Clients at work")))
            }
            mainClock.autoAdvance = true
            chat("Clerk")
            panelHas("Omar")
            assertEquals(0, count(hasText("Aina")))
        }
        assertEquals(setOf("home", "work"), server.readIn.filterNotNull().toSet())
        assertTrue(server.sent.none { it.path.startsWith("collections") })
    }

    // A board that is gone

    @Test
    fun aDeletedBoardSaysSoAndLeadsToTheOthers() {
        val server = server()
        app(server, open("customers")) {
            chat("Writer")
            panelHas("Aina")
            server.remove("customers")
            server.tell()
            panelHas("This board can't be opened")
            press(hasText("Boards") and within(DOCKED_BOARD_TAG), "the way to the others")
            press(hasContentDescription("Tasks, 1 item") and within(DOCK_PICKER_TAG), "Tasks")
            panelHas("Call the printer")
        }
        app(server(), open("long-gone")) {
            chat("Writer")
            panelHas("This board can't be opened")
            named("Close board")
            seesNot(panel, "the panel")
        }
    }

    // Full size

    @Test
    fun fullSizeOpensTheBoardsScreenWithTheBoard() = app(server(), open("tasks")) {
        chat("Writer")
        panelHas("Call the printer")
        named("Full size")
        sees(hasText("Ask a bot"), "the Boards screen")
        seesNot(panel, "the panel")
        sees(hasText("Call the printer"), "the same board")
        assertEquals(0, count(hasContentDescription("Close item")))
        press(hasContentDescription("Bots") and isSelectable(), "Bots")
        panelHas("Call the printer")
    }

    @Test
    fun fullSizeOnAnOpenCardOpensTheScreenWithThatCard() = app(server(), open("customers")) {
        chat("Writer")
        panelHas("Aina")
        press(hasText("Aina") and within(DOCKED_BOARD_TAG), "a card")
        sees(hasContentDescription("Back to the board"), "the way back")
        assertEquals(0, count(hasText("Farid") and within(DOCKED_BOARD_TAG)), "the card takes the board's place")
        panelHas("012-000 0101")
        named("Full size")
        sees(hasContentDescription("Close item"), "the card beside the board")
        sees(hasText("Farid"), "the board")
        sees(hasText("012-000 0101"), "the same card")
    }

    @Test
    fun backFromACardIsTheBoard() = app(server(), open("customers")) {
        chat("Writer")
        panelHas("Aina")
        press(hasText("Aina") and within(DOCKED_BOARD_TAG), "a card")
        named("Back to the board")
        panelHas("Farid")
    }

    // The bar

    @Test
    fun theChatsBarEndsAtTheLineAndKeepsItsButtons() = app(server(), open("customers")) {
        chat("Writer")
        panelHas("Aina")
        val board = bounds(panel)
        val profile = bounds(hasContentDescription("Bot profile"))
        assertTrue(profile.right <= board.left, "the chat's buttons are over the chat")
        assertTrue(abs(bounds(hasContentDescription("Close board")).center.y - profile.center.y) < 2f, "both bars are at the same height")
        assertTrue(profile.top >= board.top && profile.bottom <= board.top + with(density) { 44.dp.toPx() }, "the panel begins at the top of the chat's bar")
        named("Bot profile")
        seesNot(panel, "the board while the profile has its place")
        named("Bot profile")
        panelHas("Aina")
    }

    @Test
    fun theLineBetweenThemIsDraggedAndRemembered() {
        val preferences = open("customers")
        app(server(), preferences) {
            chat("Writer")
            panelHas("Aina")
            val line = hasContentDescription("Resize the chat. Double-click to reset its width.")
            val before = bounds(panel).left
            onAllNodes(line).onLast().performTouchInput {
                down(center)
                for (step in 1..8) moveBy(Offset(10.dp.toPx(), 0f))
                up()
            }
            awaits("the chat is wider") { abs(bounds(panel).left - before - with(density) { 80.dp.toPx() }) < 24f }
        }
        assertTrue(preferences.string(ChatWidthModel.KEY)!!.toFloat() > 430f)
    }

    // A board and a page

    private val pageCard = """{"id":"m1","threadId":"t","seq":1,"role":"bot","botId":"writer","createdAt":"2027-01-12T01:00:00.000Z","blocks":[{"kind":"page","pageId":"p1","title":"Launch plan"}]}"""

    private fun BoardsServer.withPage() = apply {
        talks["writer"] = pageCard
        pages["p1"] = """{"id":"p1","title":"Launch plan","html":"<p>Hello</p>","updatedAt":"2027-01-12T01:00:00.000Z"}"""
    }

    private val tab = { name: String -> hasText(name) and isTab }
    private val isTab = SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)

    @Test
    fun aBoardAndAPageAreTabs() = app(server().withPage(), open("customers")) {
        chat("Writer")
        panelHas("Aina")
        press(hasText("Launch plan"), "the page's card")
        sees(tab("Launch plan") and isSelected(), "the page's tab")
        seesNot(panel, "the board")
        sees(hasContentDescription("Reload") or hasContentDescription("More"), "the page's own buttons")
        press(tab("Customers"), "the board's tab")
        panelHas("Aina")
        press(tab("Customers"), "the board's tab again")
        sees(picker, "the other boards")
        press(hasContentDescription("Tasks, 1 item") and within(DOCK_PICKER_TAG), "Tasks")
        panelHas("Call the printer")
        named("Close page")
        seesNot(isTab and hasText("Launch plan"), "the page's tab")
        panelHas("Call the printer")
        press(hasText("Launch plan"), "the page's card")
        sees(tab("Tasks"), "the board's tab")
        named("Close board")
        seesNot(tab("Tasks"), "the tabs")
        sees(hasContentDescription("Close page"), "the page alone")
    }

    @Test
    fun aPageAloneHasItsOwnBarBesideTheChats() = app(server().withPage()) {
        chat("Writer")
        press(hasText("Launch plan"), "the page's card")
        sees(hasContentDescription("Close page"), "the page")
        assertEquals(0, count(isTab and hasText("Launch plan")))
        val profile = bounds(hasContentDescription("Bot profile"))
        val close = bounds(hasContentDescription("Close page"))
        assertTrue(profile.right < close.left)
        assertTrue(abs(profile.center.y - close.center.y) < 2f, "the page's bar is beside the chat's, and not under it")
        named("Close page")
        seesNot(hasContentDescription("Close page"), "the page")
        awaits("the chat's bar is as wide as the chat again") { bounds(hasContentDescription("Bot profile")).right > with(density) { 1300.dp.toPx() } }
    }

    // Following the bot

    /** All of the card [name] shows in the column [status]. */
    private fun ComposeUiTest.wholly(name: String, status: String): Boolean {
        val card = onAllNodes(hasText(name) and hasClickAction() and within(KANBAN_COLUMN_TAG + status)).fetchSemanticsNodes().lastOrNull() ?: return false
        val board = bounds(panel)
        val seen = card.boundsInRoot
        return seen.left >= board.left && seen.right <= board.right && seen.bottom <= board.bottom && abs(seen.width - card.size.width) < 1f && abs(seen.height - card.size.height) < 1f
    }

    @Test
    fun theBoardScrollsToTheCardTheBotChanges() {
        val server = posts()
        app(server, open("posts"), window = 1180) {
            chat("Writer")
            panelHas("Launch clip")
            assertFalse(wholly("Posted 14", "posted"), "the last column is out of sight")
            server.begins(this)
            server.works("posts", "clip", "status" to "posted")
            awaits("the moved card is wholly in sight") { wholly("Launch clip", "posted") }
            // Changed in place, the last of its column is brought up too.
            server.works("posts", "draft1", "name" to "Draft one", at = "2027-01-12T02:00:10.000Z")
            awaits("the next card is wholly in sight") { wholly("Draft one", "draft") }
        }
    }

    @Test
    fun theBoardStaysWhereThePersonIsUsingIt() {
        val server = posts()
        app(server, open("posts"), window = 1180) {
            chat("Writer")
            panelHas("Launch clip")
            server.begins(this)
            onAllNodes(panel).onLast().performMouseInput {
                moveTo(center)
                scroll(1f)
            }
            mainClock.autoAdvance = false
            server.works("posts", "clip", "status" to "posted")
            val until = System.currentTimeMillis() + 8_000
            while (count(hasText("Launch clip") and hasAnyAncestor(hasTestTag(KANBAN_COLUMN_TAG + "idea"))) > 0) {
                assertTrue(System.currentTimeMillis() < until, "the change arrives")
                mainClock.advanceTimeBy(50)
                Thread.sleep(5)
            }
            repeat(40) {
                mainClock.advanceTimeBy(50)
                assertFalse(wholly("Launch clip", "posted"), "not within a while of the last use")
            }
            mainClock.advanceTimeBy(QUIET_MS)
            mainClock.autoAdvance = true
            awaits("it goes there after the pause") { wholly("Launch clip", "posted") }
        }
    }

    @Test
    fun anOpenCardIsNotLeftForTheOneTheBotChanges() {
        val server = posts()
        app(server, open("posts"), window = 1180) {
            chat("Writer")
            press(hasText("Launch clip") and within(DOCKED_BOARD_TAG), "a card")
            sees(hasContentDescription("Back to the board"), "the open card")
            server.begins(this)
            server.works("posts", "draft1", "name" to "Draft one")
            waitForIdle()
            mainClock.advanceTimeBy(QUIET_MS * 2)
            assertEquals(1, count(hasContentDescription("Back to the board")))
        }
    }

    @Test
    fun anOpenMenuHoldsTheBoardWhereItIs() {
        val server = posts()
        app(server, open("posts"), window = 1180) {
            chat("Writer")
            panelHas("Launch clip")
            server.begins(this)
            onAllNodes(hasText("Draft 1") and hasClickAction() and within(DOCKED_BOARD_TAG)).onLast().performMouseInput { rightClick() }
            sees(hasText("Delete item"), "the menu of a card")
            server.works("posts", "clip", "status" to "posted")
            seesNot(hasText("Launch clip") and within(KANBAN_COLUMN_TAG + "idea"), "the card in its old column")
            mainClock.advanceTimeBy(QUIET_MS * 2)
            assertFalse(wholly("Launch clip", "posted"), "not under an open menu")
            onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.Escape) }
            awaits("it goes there once the menu is closed") { wholly("Launch clip", "posted") }
        }
    }

    // A phone

    @Test
    fun onAPhoneTheBoardLiesOverTheChatAndLeadsBackToIt() {
        val server = server()
        app(server, phone = true) {
            chat("Writer")
            waitForIdle()
            server.begins(this)
            server.works("customers", "farid", "status" to "talking")
            sees(row, "the line about the board")
            assertEquals(0, count(hasText("1 item changed")), "a phone has no room for it")
            named("Open the board Customers")
            panelHas("3 items")
            assertEquals(0, count(hasText("Ask a bot")), "the bot is a step back")
            panelHas("New item")
            press(hasText("Customers") and within(DOCKED_BOARD_TAG), "the board's name")
            sees(hasText("Tasks") and within(DOCK_PICKER_TAG), "the sheet")
            press(hasText("Tasks") and within(DOCK_PICKER_TAG), "Tasks")
            seesNot(picker, "the sheet")
            panelHas("Call the printer")
            press(hasText("Call the printer"), "the card")
            sees(hasText("Lead"), "what the card says")
            onAllNodes(hasContentDescription("Back")).onLast().performClick()
            panelHas("Call the printer")
            press(hasText("Writer") and within(DOCKED_BOARD_TAG), "the way back to the chat")
            seesNot(panel, "the board")
            sees(row, "the chat")
        }
    }

    @Test
    fun aPhonesChatOpensWithoutTheBoardItHadBefore() = app(server(), open("customers"), phone = true) {
        chat("Writer")
        waitForIdle()
        assertEquals(0, count(panel))
    }

    // What is kept

    @Test
    fun whatIsKeptIsUnderNewNamesOnly() {
        val before = mapOf("boards.last.home" to "tasks", "boards.view.customers" to "KANBAN", "split.bots.leftWidth" to "300.0", SPACE_KEY to "home")
        val kept = NotedPreferences(before)
        val server = server()
        app(server, kept) {
            chat("Writer")
            server.begins(this)
            server.works("customers", "farid", "status" to "talking")
            named("Open the board Customers")
            panelHas("Farid")
            press(hasText("Customers") and within(DOCKED_BOARD_TAG), "the board's name")
            press(hasContentDescription("Tasks, 1 item") and within(DOCK_PICKER_TAG), "Tasks")
            panelHas("Call the printer")
        }
        assertEquals(before, before.keys.associateWith { kept.string(it) }, "what an older build reads is as it was")
        assertEquals(setOf(WRITER_KEY), kept.written.filter { it.startsWith("dock.") }.toSet())
        assertTrue(kept.written.none { it.startsWith("boards.") }, "the Boards screen does not hear of it: ${kept.written}")
    }

    private class NotedPreferences(initial: Map<String, Any>, private val inside: InMemoryLocalPreferences = InMemoryLocalPreferences(initial)) : LocalPreferences by inside {
        val written = mutableListOf<String>()

        override fun setString(key: String, value: String) {
            written += key
            inside.setString(key, value)
        }

        override fun setBoolean(key: String, value: Boolean) {
            written += key
            inside.setBoolean(key, value)
        }
    }
}
