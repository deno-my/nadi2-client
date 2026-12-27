package com.nadi2.client.ui.computers

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The open chat beside a computer that has the full window. */
@OptIn(ExperimentalTestApi::class)
internal class FullWindowChatUiTest : BotComputerTest() {
    private val laptop = DpSize(1470.dp, 923.dp)
    private val desktop = Nadi2FormFactor.DESKTOP
    private val preferences = InMemoryLocalPreferences()

    private fun ComposeUiTest.press(name: String) = onAllNodes((hasText(name) or hasContentDescription(name)) and hasClickAction()).onLast().performClick()

    private fun ComposeUiTest.fullWindow() {
        openPanel()
        waitFor("screen to see")
        press("Full window")
        waitFor("Beside the chat")
        waitFor("screen to see")
    }

    private fun ComposeUiTest.messageBox() = onNode(hasSetTextAction() and hasText("Half a thought"))

    private fun ComposeUiTest.close(): Rect = onNodeWithContentDescription("Close the computer").fetchSemanticsNode().boundsInRoot

    private fun FakeHome.reads() = asked.count { it == "/thread" }

    @Test
    fun theSameChatShowsAndHidesWhileTheScreenStaysConnected() {
        val server = server()
        val messages = (2..60).map { FakeHome.message("m$it", it, "bot", """{"kind":"text","text":"line $it"}""").replace("01:1$it:00", "01:10:${it.toString().padStart(2, '0')}".take(8)) }
        server.answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"}""", *messages.toTypedArray()))
        server.openHomeAt("line 60") {
            onAllNodes(hasSetTextAction()).onLast().performTextInput("Half a thought")
            fullWindow()
            assertTrue(shows("Show chat") && !shows("Hide chat"), "it is hidden at first")
            onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(30)
            waitForIdle()
            val place = onAllNodes(hasScrollToIndexAction()).onLast().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            val screens = server.sentTo("$base/screen").size
            val reads = server.reads()
            val closeAt = close()

            press("Show chat")
            waitFor("Hide chat")
            waitForIdle()
            val box = messageBox().fetchSemanticsNode().boundsInRoot
            assertTrue(box.left >= 8f && box.right <= 388f, "the chat stands at the left: $box")
            assertFalse(shows(LIST), "the chat list stays hidden")
            assertEquals(closeAt, close(), "no button of the computer moves")
            assertTrue(drawnWidths.last() <= 1_470 - 397, "the screen makes room: ${drawnWidths.last()}")
            assertEquals(place, onAllNodes(hasScrollToIndexAction()).onLast().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value())
            messageBox().performClick()

            press("Hide chat")
            waitFor("Show chat")
            waitForIdle()
            messageBox().assertIsNotFocused()
            assertEquals(screens, server.sentTo("$base/screen").size, "the screen was never asked for again")
            assertEquals(reads, server.reads(), "the chat was never opened again")
            assertEquals(0, server.sentTo("$base/takeover").size + server.sentTo("$base/release").size)

            press("Beside the chat")
            waitFor("Full window")
            messageBox().assertExists()
            assertFalse(shows("Show chat") || shows("Hide chat"))
        }
    }

    private fun FakeHome.openHomeAt(shown: String, test: ComposeUiTest.() -> Unit) = openHome(desktop, size = laptop, preferences = preferences, shown = shown, test = test)

    @Test
    fun theLastChoiceIsKeptOnThisDevice() {
        assertNull(preferences.boolean(BotComputers.KEY_CHAT))
        server().openHomeAt("Here is the plan") {
            fullWindow()
            press("Show chat")
            waitFor("Hide chat")
        }
        assertEquals(true, preferences.boolean(BotComputers.KEY_CHAT))
        server().openHomeAt("Here is the plan") {
            fullWindow()
            waitFor("Hide chat")
            press("Hide chat")
            waitFor("Show chat")
        }
        assertEquals(false, preferences.boolean(BotComputers.KEY_CHAT))
        server().openHomeAt("Here is the plan") {
            fullWindow()
            assertTrue(shows("Show chat"))
        }
    }

    @Test
    fun takeControlInTheChatStillOpensTheFullWindowAndWorksBesideIt() {
        preferences.setBoolean(BotComputers.KEY_CHAT, true)
        val server = server()
        server.asksInChat()
        server.openHomeAt("Here is the plan") {
            waitFor("Take control")
            press("Take control")
            waitFor("Hide chat")
            waitFor("screen to use")
            press("Hide chat")
            waitFor("Show chat")
            press("Show chat")
            waitFor("Hide chat")
            assertTrue(shows("screen to use"))
            assertFalse(shows("Take control"), "the card in the chat does not offer what the person has")
            assertEquals(1, server.sentTo("$base/takeover").size)
            assertEquals(0, server.sentTo("$base/release").size, "control stays where it is")
            press("I’m done")
            waitGone("Writer’s computer")
            waitFor(LIST)
        }
    }

    @Test
    fun aWindowWithoutRoomForBothOffersNoChat() {
        preferences.setBoolean(BotComputers.KEY_CHAT, true)
        server().openHome(desktop, size = DpSize(810.dp, 700.dp), preferences = preferences) {
            openPanel()
            waitFor("screen to see")
            press("Full window")
            waitFor("Beside the chat")
            assertFalse(shows("Show chat") || shows("Hide chat"))
        }
    }

    @Test
    fun itsButtonIsInMalay() {
        server().openHome(desktop, size = laptop, malay = true) {
            waitFor("Komputer bot")
            onNodeWithContentDescription("Komputer bot").performClick()
            waitFor("Tetingkap penuh")
            press("Tetingkap penuh")
            waitFor("Tunjuk chat")
            press("Tunjuk chat")
            waitFor("Sembunyi chat")
        }
    }

    private companion object {
        /** Only there beside a list that shows. */
        const val LIST = "Resize the sidebar. Double-click to reset its width."
    }
}
