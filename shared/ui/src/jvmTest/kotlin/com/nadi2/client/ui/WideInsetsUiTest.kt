@file:OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)

package com.nadi2.client.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.computers.BotComputerTest
import com.nadi2.client.ui.pages.LocalPageWeb
import com.nadi2.client.ui.speech.HeardSpeech
import com.nadi2.client.ui.speech.LocalSystemSpeech
import com.nadi2.client.ui.speech.SystemSpeech
import com.nadi2.client.ui.theme.Nadi2FormFactor
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Deferred

/** Has the message box show its Dictate button on Linux too, where the app does not record. */
private object NoSpeech : SystemSpeech {
    override val settings: String? = null

    override suspend fun listen(language: String, stop: Deferred<Unit>, onLevel: (Float) -> Unit) = HeardSpeech("")
}

/** The wide layout under an iPad's clock and battery, and over its keyboard. */
internal class WideInsetsUiTest : BotComputerTest() {
    private val ipad = DpSize(1376.dp, 1032.dp)
    private var clock by mutableIntStateOf(0)
    private var keyboard by mutableIntStateOf(0)

    private val insets = object : PlatformWindowInsets {
        override val statusBars = PlatformInsets(getTop = { clock })
        override val systemBars = PlatformInsets(getTop = { clock })
        override val ime = PlatformInsets(getBottom = { keyboard })
    }

    private fun home(form: Nadi2FormFactor = Nadi2FormFactor.TOUCH, size: DpSize = ipad, listOpen: Boolean = true, server: FakeHome = server(), shown: String = "Here is the plan", test: ComposeUiTest.() -> Unit) = server.open(
        form, shown = shown, size = size, touchSize = size,
        preferences = InMemoryLocalPreferences(mapOf(SidebarViewModel.KEY_EXPANDED to listOpen)),
        around = { home ->
            CompositionLocalProvider(LocalPlatformWindowInsets provides insets, LocalPageWeb provides { _, modifier, _, _ -> Text("the page", modifier) }, LocalSystemSpeech provides NoSpeech, content = home)
        },
    ) {
        waitFor("Dictate")
        waitForIdle()
        test()
    }

    private fun ComposeUiTest.place(name: String): Rect = onNode(hasContentDescription(name)).fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.places(vararg names: String): Map<String, Rect> = names.associateWith { place(it) }

    private val lowerRow = arrayOf("Attach", "Model: Model", "Dictate", "Send")

    private fun near(expected: Float, actual: Float, what: String) = assertTrue(abs(expected - actual) <= 1.5f, "$what: expected $expected, got $actual")

    @Test
    fun theStripStartsBelowTheClockAndTheBattery() {
        for (listOpen in listOf(true, false)) {
            clock = 0
            home(listOpen = listOpen) {
                val sidebar = if (listOpen) "Collapse sidebar" else "Expand sidebar"
                fun title() = onAllNodes(hasText("Writer") and hasClickAction()).onFirst().fetchSemanticsNode().boundsInRoot
                val before = places(sidebar, "Bot profile", "Bots") + ("title" to title())
                val end = place("Send").bottom
                clock = 32
                waitForIdle()
                val after = places(sidebar, "Bot profile", "Bots") + ("title" to title())
                assertEquals(before.mapValues { it.value.translate(0f, 32f) }, after)
                assertEquals(32f, after.getValue(sidebar).top)
                assertEquals(32f, after.getValue("Bot profile").top)
                assertEquals(end, place("Send").bottom, "the message box stays")
            }
        }
    }

    /** A Mac, Windows and Linux: where everything was before this layout knew of a clock or a keyboard. */
    @Test
    fun aComputersWindowIsAsItWas() = home(Nadi2FormFactor.DESKTOP) {
        val expected = mapOf(
            "Collapse sidebar" to Rect(10f, 8f, 38f, 36f),
            "Bot’s computer" to Rect(1304f, 8f, 1332f, 36f),
            "Bot profile" to Rect(1336f, 8f, 1364f, 36f),
            "Main sections" to Rect(0f, 44f, 52f, 1024f),
            "Bots" to Rect(8f, 48f, 44f, 84f),
            "Pages" to Rect(8f, 88f, 44f, 124f),
            "Plugins" to Rect(8f, 208f, 44f, 244f),
            "Usage" to Rect(8f, 248f, 44f, 284f),
            "Shared with me" to Rect(8f, 904f, 44f, 940f),
            "Settings" to Rect(8f, 944f, 44f, 980f),
            "example.test" to Rect(8f, 984f, 44f, 1020f),
            "Search" to Rect(97f, 64f, 320f, 83f),
            "New" to Rect(336f, 59f, 364f, 87f),
            "Attach" to Rect(411f, 968f, 443f, 1000f),
            "Model: Model" to Rect(447f, 970f, 533f, 998f),
            "Dictate" to Rect(1262f, 968f, 1294f, 1000f),
            "Send" to Rect(1298f, 968f, 1330f, 1000f),
        )
        assertEquals(expected, places(*expected.keys.toTypedArray()))
        assertEquals(Rect(405f, 930f, 1336f, 1006f), onNodeWithTag(MESSAGE_BOX_TAG).fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun allUnderTheStripEndsAboveTheKeyboard() {
        // An iPad's keyboard and its short bar, and an iPhone's keyboard on its side, where it hides the clock.
        for ((size, height) in listOf(ipad to 498, ipad to 68, DpSize(874.dp, 402.dp) to 210)) {
            clock = if (size == ipad) 32 else 0
            keyboard = 0
            home(size = size) {
                val strip = places("Collapse sidebar", "Bot profile")
                val before = places(*lowerRow)
                keyboard = height
                waitForIdle()
                assertEquals(strip, places("Collapse sidebar", "Bot profile"), "the strip stays")
                assertEquals(before.mapValues { it.value.translate(0f, -height.toFloat()) }, places(*lowerRow))
                val top = size.height.value - height
                assertTrue(places(*lowerRow).values.all { it.bottom < top }, "over the keyboard")
                assertEquals(top - 8, place("Main sections").bottom, "the icon bar")
                assertTrue(place("example.test").let { it.bottom < top && it.height == 36f }, "the account's picture")
                keyboard = 0
                waitForIdle()
                assertEquals(before, places(*lowerRow), "back in place")
            }
        }
    }

    /** An iPad's small keyboard can float anywhere, and is reported as if all below its top were covered. */
    @Test
    fun aKeyboardFloatingAtTheTopLeavesTheChatWhole() {
        clock = 32
        keyboard = 0
        home {
            val before = places("Collapse sidebar", "Main sections", *lowerRow)
            keyboard = 921
            waitForIdle()
            assertEquals(before, places("Collapse sidebar", "Main sections", *lowerRow))
        }
    }

    @Test
    fun theMessagesKeepTheirPlaceOverTheMessageBox() {
        val more = (2..40).map { FakeHome.message("m$it", 1, if (it % 2 == 0) "user" else "bot", """{"kind":"text","text":"Message $it"}""").replace("\"seq\":1,", "\"seq\":$it,") }
        val server = server().apply { answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"}""", *more.toTypedArray())) }
        clock = 32
        keyboard = 0
        home(server = server, shown = "Message 40") {
            fun over(text: String) = place("Send").top - onNodeWithText(text).fetchSemanticsNode().positionInRoot.y
            val newest = over("Message 40")
            for (height in listOf(498, 68, 0)) {
                keyboard = height
                waitForIdle()
                near(newest, over("Message 40"), "the newest message over a keyboard of $height")
            }
            onAllNodes(hasScrollToIndexAction()).onLast().performTouchInput {
                down(Offset(centerX, 150f))
                repeat(20) { moveBy(Offset(0f, 20f), delayMillis = 30) }
                repeat(3) { moveBy(Offset.Zero, delayMillis = 60) }
                up()
            }
            waitForIdle()
            val read = over("Message 32")
            assertTrue(!shows("Message 40"), "further up")
            for (height in listOf(498, 68, 0)) {
                keyboard = height
                waitForIdle()
                near(read, over("Message 32"), "what is read over a keyboard of $height")
            }
        }
    }

    @Test
    fun aPageInTheFullWindowKeepsClearOfBoth() {
        val server = server().apply {
            answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"},{"kind":"page","pageId":"p1","title":"Penang weekend"}"""))
            answer("/pages/p1", """{"id":"p1","title":"Penang weekend","html":"<p>Hello</p>","updatedAt":"2026-12-24T01:00:00.000Z"}""")
        }
        clock = 0
        keyboard = 0
        home(server = server, shown = "Penang weekend") {
            onAllNodes(hasText("Penang weekend") and hasClickAction()).onLast().performClick()
            waitFor("Full size")
            onNodeWithContentDescription("Full size").performClick()
            waitFor("Back to the side")
            waitForIdle()
            val button = place("Back to the side")
            val end = onNodeWithText("the page").fetchSemanticsNode().boundsInRoot.bottom
            clock = 32
            keyboard = 498
            waitForIdle()
            assertEquals(button.translate(0f, 32f), place("Back to the side"))
            assertEquals(end - 498, onNodeWithText("the page").fetchSemanticsNode().boundsInRoot.bottom)
        }
    }

    @Test
    fun aComputerInTheFullWindowKeepsClearOfBoth() {
        clock = 32
        keyboard = 0
        server().openHome(Nadi2FormFactor.DESKTOP, size = ipad, around = { home -> CompositionLocalProvider(LocalPlatformWindowInsets provides insets, content = home) }) {
            openPanel()
            waitFor("screen to see")
            fun close() = onAllNodesWithContentDescription("Close the computer").onLast().fetchSemanticsNode().boundsInRoot
            val beside = close()
            onNodeWithContentDescription("Full window").performClick()
            waitFor("Beside the chat")
            waitForIdle()
            assertEquals(beside, close(), "no button moves between the two")
            onNodeWithContentDescription("Show chat").performClick()
            waitFor("Hide chat")
            waitForIdle()
            assertEquals(32f + 8f, place("Hide chat").top)
            val send = onAllNodesWithContentDescription("Send").onLast().fetchSemanticsNode().boundsInRoot
            keyboard = 498
            waitForIdle()
            assertEquals(send.translate(0f, -498f), onAllNodesWithContentDescription("Send").onLast().fetchSemanticsNode().boundsInRoot)
            assertEquals(beside, close(), "the bar stays")
            assertTrue(onNodeWithText("screen to see").fetchSemanticsNode().boundsInRoot.bottom <= 1032f - 498f, "the screen shows whole")
        }
    }
}
