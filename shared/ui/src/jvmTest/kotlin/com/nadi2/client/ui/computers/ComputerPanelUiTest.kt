package com.nadi2.client.ui.computers

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.SidebarViewModel
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The one bar of an open computer, the chat list that makes room for it, and Take control in the chat. */
@OptIn(ExperimentalTestApi::class)
internal class ComputerPanelUiTest : BotComputerTest() {
    private val laptop = DpSize(1470.dp, 923.dp)
    private val wide = DpSize(1920.dp, 1050.dp)
    private val desktop = Nadi2FormFactor.DESKTOP

    private fun ComposeUiTest.button(name: String): SemanticsNodeInteraction = onNode((hasText(name) or hasContentDescription(name)) and hasClickAction())

    /** The last one, which is the bar's where the chat has a card too. */
    private fun ComposeUiTest.barButton(name: String): SemanticsNodeInteraction = onAllNodes((hasText(name) or hasContentDescription(name)) and hasClickAction()).onLast()

    private fun ComposeUiTest.placeOf(name: String): Rect = barButton(name).fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.computerWidth(): Float =
        onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Writer’s computer")).fetchSemanticsNode().boundsInRoot.width

    private fun ComposeUiTest.waitForList(shown: Boolean) = waitUntil(conditionDescription = "the list ${if (shown) "shows" else "is hidden"}", timeoutMillis = 10_000) { shows(LIST) == shown }

    private fun assertNear(expected: Float, actual: Float, what: String) = assertTrue(abs(expected - actual) <= 1f, "$what: $expected, was $actual")

    // The bar

    @Test
    fun noButtonMovesBetweenTheWindowAndTheFullWindow() {
        // Nothing asked, in control, and asked by the bot.
        for (asked in listOf(false, true)) {
            asks = asked
            held = false
            server().openHome(desktop, size = laptop) {
                openPanel()
                waitFor("screen to see")
                fun ComposeUiTest.sameInBoth(vararg names: String) {
                    val all = names.toList() + listOf("Save screenshot", "More for this computer", "Close the computer")
                    val before = all.associateWith { placeOf(it) } + ("resize" to placeOf("Full window"))
                    button("Full window").performClick()
                    waitFor("Beside the chat")
                    assertEquals(before, all.associateWith { placeOf(it) } + ("resize" to placeOf("Beside the chat")))
                    button("Beside the chat").performClick()
                    waitFor("Full window")
                }
                sameInBoth("Take control")
                val take = placeOf("Take control")
                assertEquals(52f, take.top)
                assertEquals(152f, 1470 - take.right)
                button("Take control").performClick()
                waitFor("screen to use")
                val end = if (asked) "I’m done" else "Hand back control"
                assertEquals(take.right, placeOf(end).right, "what ends control ends at the same place")
                if (asked) sameInBoth("Skip", "I’m done") else sameInBoth("Hand back control")
            }
        }
    }

    @Test
    fun itSaysHowTheBotStandsBesideTheName() {
        server().openHome(desktop, size = laptop) {
            openPanel()
            waitFor("Not working now")
            val name = onNodeWithText("Writer’s computer").fetchSemanticsNode().boundsInRoot
            val said = onNodeWithText("Not working now").fetchSemanticsNode().boundsInRoot
            assertTrue(said.left > name.right && said.top < name.bottom && name.top < said.bottom, "$name $said")
        }
        busy = "Researcher"
        server().openHome(desktop, size = laptop) {
            openPanel()
            waitFor("Researcher is using it")
        }
        busy = null
        more = ""","controlledByOther":true"""
        server().openHome(desktop, size = laptop) {
            openPanel()
            waitFor("Someone else is in control")
            assertFalse(shows("Take control"))
        }
    }

    @Test
    fun whatTheBotAsksForStandsInTheBarAndShowsInFullUnderThePointer() {
        val server = server()
        server.asksInChat()
        val full = "Writer needs you. $REQUEST"
        server.openHome(desktop, size = laptop) {
            openPanel()
            waitFor(full)
            onNodeWithText(full).performMouseInput { moveTo(center) }
            mainClock.advanceTimeBy(1_000)
            waitForIdle()
            assertEquals(1, onAllNodesWithText(full).fetchSemanticsNodes().size, "it is not cut, so nothing opens")
        }
        val long = "Sign in to the hotel site with the family account, choose the room with a view of the sea, and stop before the page that asks for the card."
        server.answers["/thread"]!!("").let { (_, body) -> server.answer("/thread", body.replace(REQUEST, long)) }
        server.openHome(desktop, size = laptop) {
            openPanel()
            val said = "Writer needs you. $long"
            waitFor(said)
            onNodeWithText(said).performMouseInput { moveTo(center) }
            waitUntil(conditionDescription = "the whole request shows", timeoutMillis = 10_000) { onAllNodesWithText(said).fetchSemanticsNodes().size == 2 }
        }
    }

    @Test
    fun inANarrowPanelTheWordsGiveWayAndCameraAndFullWindowMoveIntoTheMenu() {
        // The computer covers the chat here, and with the list back it has under 420.
        val window = DpSize(860.dp, 700.dp)
        val preferences = InMemoryLocalPreferences(mapOf("sidebar.listOpen" to true)).apply { setString("split.bots.leftWidth", "420") }
        val server = server()
        server.answers["$base/preview"] = { 500 to "{}" }
        server.openHome(desktop, size = window, preferences = preferences) {
            openPanel()
            waitFor("screen to see")
            waitForList(false)
            assertTrue(shows("Save screenshot") && shows("Full window") && shows("Not working now"))
            onNodeWithContentDescription("Expand sidebar").performClick()
            waitForList(true)
            assertTrue(computerWidth() < 420, "${computerWidth()}")
            waitGone("Save screenshot")
            assertFalse(shows("Full window"), "it is in the menu")
            assertFalse(shows("Not working now"), "too little of it would show")
            assertTrue(onAllNodes(hasStateDescription("Not working now")).fetchSemanticsNodes().isNotEmpty(), "a screen reader still says it")
            assertTrue(shows("Take control") && shows("Close the computer"))

            onNodeWithContentDescription("More for this computer").performClick()
            waitFor("Save screenshot")
            assertTrue(shows("Keep awake") && shows("Stop") && shows("Force restart…") && shows("Restore last save…"))
            onNodeWithText("Save screenshot").performClick()
            waitFor("Could not save the screenshot. Try again.")
            assertContains(server.asked, "$base/preview")

            onNodeWithContentDescription("More for this computer").performClick()
            waitFor("Full window")
            onNodeWithText("Full window").performClick()
            waitFor("Beside the chat")
            assertTrue(shows("Save screenshot"), "the full window has room for its buttons")
            assertTrue(shows("Could not save the screenshot. Try again."), "what was said stays in sight")
        }
    }

    @Test
    fun theLongestWordsKeepCloseInTheBar() {
        asks = true
        val window = DpSize(860.dp, 700.dp)
        val preferences = InMemoryLocalPreferences().apply { setString("split.bots.leftWidth", "420") }
        server().openHome(desktop, size = window, preferences = preferences, malay = true) {
            waitFor("Komputer bot")
            onNodeWithContentDescription("Komputer bot").performClick()
            waitFor("Ambil alih kawalan")
            button("Ambil alih kawalan").performClick()
            waitFor("Saya sudah selesai")
            waitForList(false)
            onNodeWithContentDescription("Kembangkan bar sisi").performClick()
            waitUntil(timeoutMillis = 10_000) { !shows("Simpan tangkapan skrin") }
            val close = placeOf("Tutup komputer")
            assertEquals(28f, close.width)
            assertEquals(860f - 8 - 8, close.right)
            assertTrue(placeOf("Langkau").right < placeOf("Saya sudah selesai").left)
            assertTrue(placeOf("Saya sudah selesai").right < placeOf("Lagi untuk komputer ini").left)
        }
    }

    // The chat list

    @Test
    fun theListMakesRoomForTheComputerAndComesBackAfterIt() {
        val preferences = InMemoryLocalPreferences()
        server().openHome(desktop, size = laptop, preferences = preferences) {
            waitForList(true)
            openPanel()
            waitForList(false)
            assertNear(849f, computerWidth(), "the computer")
            onNodeWithContentDescription("Close the computer").performClick()
            waitForList(true)
        }
        assertNull(preferences.boolean(SidebarViewModel.KEY_EXPANDED), "the kept choice is left alone")
    }

    @Test
    fun aWideWindowKeepsTheList() = server().openHome(desktop, size = wide) {
        openPanel()
        waitFor("screen to see")
        waitForIdle()
        waitForList(true)
        assertNear(998f, computerWidth(), "the computer")
    }

    @Test
    fun aListThePersonHidStaysHidden() {
        val preferences = InMemoryLocalPreferences(mapOf(SidebarViewModel.KEY_EXPANDED to false))
        server().openHome(desktop, size = wide, preferences = preferences) {
            openPanel()
            waitFor("screen to see")
            waitForList(false)
            onNodeWithContentDescription("Close the computer").performClick()
            waitGone("Writer’s computer")
            waitForList(false)
        }
        assertEquals(false, preferences.boolean(SidebarViewModel.KEY_EXPANDED))
    }

    @Test
    fun everyWayToTheListBringsItBackUntilTheComputerCloses() {
        val commands = AppCommands()
        val ways = listOf<Pair<String, ComposeUiTest.() -> Unit>>(
            "the sidebar button" to { onNodeWithContentDescription("Expand sidebar").performClick() },
            "the shortcut" to { commands.send(AppCommand.ToggleSidebar) },
            "the Bots icon" to { botsIcon().performClick() },
            "search" to { commands.send(AppCommand.Search) },
            "a new bot" to { commands.send(AppCommand.New) },
        )
        val preferences = InMemoryLocalPreferences()
        for ((way, bring) in ways) server().openHome(desktop, size = laptop, preferences = preferences, commands = commands) {
            openPanel()
            waitForList(false)
            bring()
            waitForList(true)
            assertNear(728f, computerWidth(), "the computer after $way")
            assertNull(preferences.boolean(SidebarViewModel.KEY_EXPANDED), "$way is not kept")
        }
    }

    @Test
    fun theBotsIconShowsTheListAndNeverHidesIt() {
        val preferences = InMemoryLocalPreferences(mapOf(SidebarViewModel.KEY_EXPANDED to false))
        server().openHome(desktop, size = laptop, preferences = preferences) {
            waitForList(false)
            botsIcon().performClick()
            waitForList(true)
            botsIcon().performClick()
            waitForIdle()
            waitForList(true)
        }
        assertEquals(true, preferences.boolean(SidebarViewModel.KEY_EXPANDED), "with no computer open it is a choice like any other")
    }

    private fun ComposeUiTest.botsIcon() = onNode(hasContentDescription("Chats") and isSelectable())

    // Take control in the chat

    @Test
    fun takeControlInTheChatOpensTheFullWindowAtOnce() {
        val server = server()
        server.asksInChat()
        server.openHome(desktop, size = laptop) {
            waitForList(true)
            waitFor("Take control")
            button("Take control").performClick()
            waitFor("Beside the chat")
            waitFor("screen to use")
            assertEquals(1, server.sentTo("$base/takeover").size)
            assertTrue(drawnWidths.isNotEmpty() && drawnWidths.all { it > 1_000 }, "it never showed beside the chat first: $drawnWidths")
            // The answer leads back to the chat, with its list.
            barButton("I’m done").performClick()
            waitGone("Writer’s computer")
            waitForList(true)
            assertContains(server.sentTo("$base/release").single(), "done")
        }
    }

    @Test
    fun skipAndCloseLeadBackToTheChatToo() {
        for (way in listOf("Skip", "Close the computer")) {
            held = false
            val server = server()
            server.asksInChat()
            server.openHome(desktop, size = laptop) {
                waitFor("Take control")
                button("Take control").performClick()
                waitFor("screen to use")
                barButton(way).performClick()
                waitGone("Writer’s computer")
                waitForList(true)
                waitUntil(timeoutMillis = 10_000) { server.sentTo("$base/release").size == 1 }
            }
        }
    }

    @Test
    fun anOpenPanelGoesToTheFullWindowAndComesBack() {
        for (way in listOf("I’m done", "Close the computer")) {
            held = false
            val server = server()
            server.asksInChat()
            server.openHome(desktop, size = laptop) {
                openPanel()
                waitFor("screen to see")
                onAllNodes(hasText("Take control") and hasClickAction())[0].performClick()
                waitFor("Beside the chat")
                waitFor("screen to use")
                barButton(way).performClick()
                waitFor("Full window")
                waitFor("screen to see")
                assertTrue(shows("Writer’s computer"))
                waitUntil(timeoutMillis = 10_000) { server.sentTo("$base/release").size == 1 }
            }
        }
    }

    @Test
    fun theFullWindowButtonGoesFromThereToThePanelWhichThenIsOneLikeAnyOther() {
        val server = server()
        server.asksInChat()
        server.openHome(desktop, size = laptop) {
            waitFor("Take control")
            button("Take control").performClick()
            waitFor("screen to use")
            button("Beside the chat").performClick()
            waitFor("Full window")
            waitForList(false)
            assertTrue(shows("screen to use"), "control stays")
            barButton("I’m done").performClick()
            waitFor("screen to see")
            assertTrue(shows("Writer’s computer"), "the panel stays, as when it was opened by its button")
        }
    }

    @Test
    fun controlThatIsRefusedSaysSoInTheFullWindow() {
        refuses = true
        val server = server()
        server.asksInChat()
        server.openHome(desktop, size = laptop) {
            waitFor("Take control")
            button("Take control").performClick()
            waitFor("Beside the chat")
            waitFor("Could not take control. Try again.")
            waitFor("screen to see")
            barButton("Close the computer").performClick()
            waitGone("Writer’s computer")
            waitForList(true)
        }
    }

    @Test
    fun handingControlBackStaysInTheFullWindow() {
        val server = server()
        server.asksInChat()
        server.openHome(desktop, size = laptop) {
            waitFor("Take control")
            // The bot does not wait for the person any more once they are there.
            asks = false
            button("Take control").performClick()
            waitFor("Hand back control")
            button("Hand back control").performClick()
            waitFor("screen to see")
            waitForIdle()
            assertTrue(shows("Beside the chat"))
        }
    }

    @Test
    fun takeControlInThePanelStaysInThePanel() = server().openHome(desktop, size = laptop) {
        openPanel()
        waitFor("Take control")
        button("Take control").performClick()
        waitFor("screen to use")
        assertTrue(shows("Full window"))
    }

    private companion object {
        /** Only there beside a list that shows. */
        const val LIST = "Resize the sidebar. Double-click to reset its width."
    }
}
