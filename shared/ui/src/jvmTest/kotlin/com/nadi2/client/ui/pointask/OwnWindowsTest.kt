package com.nadi2.client.ui.pointask

import com.nadi2.client.data.point.OwnPanels
import com.nadi2.client.data.point.PanelAsks
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest

/** The app's main window when a bot raises another app over it, without a window. */
class OwnWindowsTest {
    private val did = mutableListOf<String>()
    private var front = 1L
    private val here = ScreenBox(100, 100, 900, 700)
    private val spot = ScreenPlace(300.0, 300.0)

    private val main = object : OrdinaryWindow {
        override var place: ScreenBox? = here
        override var hasKeyboard = true
        override var asks = false
        override fun comeBack(withKeyboard: Boolean) {
            did += if (withKeyboard) "main back with the keyboard" else "main back"
        }
    }

    private val panels = object : OwnPanels {
        override suspend fun <T> aside(work: suspend (OwnPanels.Room) -> T): T {
            val room = object : OwnPanels.Room {
                override suspend fun clear(at: ScreenPlace?) {
                    did += "clear"
                }
                override suspend fun goBehind(process: Long, above: List<ScreenBox>) = Unit
                override suspend fun back() {
                    did += "panels back"
                }
            }
            return try {
                work(room)
            } finally {
                room.back()
            }
        }
    }

    private val windows = OwnWindows(panels, main, front = { front }, drawing = EmptyCoroutineContext)

    /** One action on the app with process 7, which is raised for it. */
    private suspend fun OwnPanels.Room.act(above: List<ScreenBox> = listOf(here)) {
        clear(spot)
        goBehind(7, above)
        front = 7
        did += "act"
    }

    @Test
    fun itIsBackOnceAfterAllOfItAndBeforeThePanels() = runTest {
        windows.aside { room ->
            room.act()
            room.act(above = emptyList())
        }
        assertEquals(listOf("clear", "act", "clear", "act", "main back with the keyboard", "panels back"), did)
    }

    @Test
    fun itTakesNoKeyboardItDidNotHave() = runTest {
        main.hasKeyboard = false
        windows.aside { it.act(above = listOf(here.copy(x = 101))) }
        assertEquals("main back", did[2])
    }

    @Test
    fun itIsBackAlsoWhenTheBotFails() = runTest {
        assertFailsWith<IllegalStateException> {
            windows.aside { room ->
                room.act()
                error("refused")
            }
        }
        assertEquals("main back with the keyboard", did[2])
    }

    @Test
    fun whoeverWentToAnotherAppStaysThere() = runTest {
        windows.aside { room ->
            room.act()
            front = 9
        }
        assertEquals(listOf("clear", "act", "panels back"), did)
    }

    @Test
    fun withAQuestionInItNothingIsRaisedOverIt() = runTest {
        main.asks = true
        assertFailsWith<PanelAsks> { windows.aside { it.act() } }
        assertEquals(listOf("clear", "panels back"), did)
        did.clear()
        // Not in front of the bot's window, it is not in the way.
        windows.aside { it.act(above = listOf(ScreenBox(0, 0, 300, 300))) }
        assertEquals(listOf("clear", "act", "panels back"), did)
    }

    @Test
    fun aQuestionThatComesWhileItIsBehindStopsTheBot() = runTest {
        assertFailsWith<PanelAsks> {
            windows.aside { room ->
                room.act()
                main.asks = true
                room.act()
            }
        }
        assertEquals(listOf("clear", "act", "main back with the keyboard", "panels back"), did)
    }
}
