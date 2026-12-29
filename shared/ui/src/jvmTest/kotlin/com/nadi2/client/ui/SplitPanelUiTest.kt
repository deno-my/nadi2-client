package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The divider of a real [SplitPanel], moved with a mouse. */
@OptIn(ExperimentalTestApi::class)
class SplitPanelUiTest {
    private val divider = "Resize the sidebar. Double-click to reset its width."
    private val profileDivider = "Resize the bot profile. Double-click to reset its width."

    @Test
    fun draggingTheDividerResizesTheLeftPaneAndSavesWhenItEnds() = runComposeUiTest {
        val prefs = InMemoryLocalPreferences()
        val widths = SplitWidthsViewModel(prefs)
        setContent { Split(widths, window = 1280.dp) }

        onNodeWithTag("left").assertWidthIsEqualTo(SidebarWidth)
        onNodeWithContentDescription(divider).performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(20f, 0f))
            moveBy(Offset(60f, 0f))
            release()
        }
        waitForIdle()
        val width = widths.state.value.widthOf(SplitScreen.BOTS)
        assertEquals(400f, width.value, 1f)
        onNodeWithTag("left").assertWidthIsEqualTo(width)
        assertEquals(width, SplitWidthsViewModel(prefs).state.value.widthOf(SplitScreen.BOTS), "saved at the end of the drag")
    }

    @Test
    fun draggingPastTheLimitStopsAtTheMaximum() = runComposeUiTest {
        val widths = SplitWidthsViewModel(InMemoryLocalPreferences())
        setContent { Split(widths, window = 800.dp) }
        onNodeWithContentDescription(divider).performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(20f, 0f))
            moveBy(Offset(400f, 0f))
            release()
        }
        waitForIdle()
        // 45% of an 800 point window.
        onNodeWithTag("left").assertWidthIsEqualTo(360.dp)
    }

    @Test
    fun doubleClickPutsBackTheDefault() = runComposeUiTest {
        val widths = SplitWidthsViewModel(InMemoryLocalPreferences())
        widths.drag(SplitScreen.BOTS, 380.dp)
        setContent { Split(widths, window = 1280.dp) }
        onNodeWithTag("left").assertWidthIsEqualTo(380.dp)
        onNodeWithContentDescription(divider).performMouseInput { doubleClick() }
        waitForIdle()
        onNodeWithTag("left").assertWidthIsEqualTo(SidebarWidth)
    }

    @Test
    fun aCollapsedLeftPaneLeavesNoDivider() = runComposeUiTest {
        val widths = SplitWidthsViewModel(InMemoryLocalPreferences())
        var shown by mutableStateOf(1f)
        setContent { Split(widths, window = 1280.dp, shown = { shown }) }
        onNodeWithContentDescription(divider).assertExists()
        shown = 0f
        waitForIdle()
        onNodeWithContentDescription(divider).assertDoesNotExist()
        onNodeWithTag("right").assertWidthIsEqualTo(1000.dp)
    }

    @Test
    fun theProfileJoinsThePanelAndItsLineResizesIt() = runComposeUiTest {
        val prefs = InMemoryLocalPreferences()
        val widths = SplitWidthsViewModel(prefs)
        setContent { Split(widths, window = 1280.dp, shown = { 0f }, profile = { 1f }) }
        // A 1000 panel with the chat list collapsed: the chat, a line, the profile at 340.
        onNodeWithTag("end").assertWidthIsEqualTo(340.dp)
        onNodeWithTag("right").assertWidthIsEqualTo(1000.dp - 340.dp - Nadi2Layout.hairline)
        onNodeWithContentDescription(profileDivider).performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(-20f, 0f))
            moveBy(Offset(-40f, 0f))
            release()
        }
        waitForIdle()
        val width = widths.state.value.endWidthOf(SplitScreen.BOTS)
        assertEquals(400f, width.value, 1f)
        onNodeWithTag("end").assertWidthIsEqualTo(width)
        assertEquals(width, SplitWidthsViewModel(prefs).state.value.endWidthOf(SplitScreen.BOTS), "saved at the end of the drag")
        onNodeWithContentDescription(profileDivider).performMouseInput { doubleClick() }
        waitForIdle()
        onNodeWithTag("end").assertWidthIsEqualTo(SplitEndPaneWidth.Default)
    }

    @Test
    fun theProfileNeverSqueezesTheChatBelow420() = runComposeUiTest {
        val widths = SplitWidthsViewModel(InMemoryLocalPreferences())
        widths.drag(SplitScreen.BOTS, 220.dp)
        setContent { Split(widths, window = 1280.dp, profile = { 1f }) }
        onNodeWithContentDescription(profileDivider).performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(-20f, 0f))
            moveBy(Offset(-400f, 0f))
            release()
        }
        waitForIdle()
        // 1000 less a 220 chat list and two lines leaves 778: the chat keeps 420, the profile gets 358.
        onNodeWithTag("right").assertWidthIsEqualTo(420.dp)
        onNodeWithTag("end").assertWidthIsEqualTo(358.dp)
    }

    @Test
    fun closingTheProfileRemovesItAndItsLine() = runComposeUiTest {
        val widths = SplitWidthsViewModel(InMemoryLocalPreferences())
        var profile by mutableStateOf(1f)
        setContent { Split(widths, window = 1280.dp, shown = { 0f }, profile = { profile }) }
        onNodeWithContentDescription(profileDivider).assertExists()
        profile = 0f
        waitForIdle()
        onNodeWithContentDescription(profileDivider).assertDoesNotExist()
        onNodeWithTag("end").assertDoesNotExist()
        onNodeWithTag("right").assertWidthIsEqualTo(1000.dp)
    }

    @Test
    fun withoutRoomTheProfileCoversTheChatsEnd() = runComposeUiTest {
        val widths = SplitWidthsViewModel(InMemoryLocalPreferences())
        setContent { Split(widths, window = 1280.dp, profile = { 1f }, panelWidth = 900.dp) }
        // 900 less 321 leaves 578 for the chat and the profile: too little for both.
        onNodeWithContentDescription(profileDivider).assertDoesNotExist()
        onNodeWithTag("right").assertWidthIsEqualTo(900.dp - SidebarWidth - Nadi2Layout.hairline)
        onNodeWithTag("end").assertWidthIsEqualTo(SplitEndPaneWidth.Default)
    }

    @Composable
    private fun Split(widths: SplitWidthsViewModel, window: Dp, shown: () -> Float = { 1f }, profile: (() -> Float)? = null, panelWidth: Dp = 1000.dp) {
        val state by widths.state.collectAsState()
        Nadi2Theme {
            SplitPanel(
                leftWidth = state.widthOf(SplitScreen.BOTS),
                windowWidth = window,
                onDrag = { widths.drag(SplitScreen.BOTS, it) },
                onDragEnd = { widths.commit(SplitScreen.BOTS) },
                onReset = { widths.reset(SplitScreen.BOTS) },
                leftShown = shown(),
                modifier = Modifier.size(panelWidth, 600.dp),
                end = profile?.invoke()?.takeIf { it > 0f }?.let { endShown ->
                    SplitEnd(
                        width = state.endWidthOf(SplitScreen.BOTS),
                        shown = endShown,
                        onDrag = { widths.dragEnd(SplitScreen.BOTS, it) },
                        onDragEnd = { widths.commitEnd(SplitScreen.BOTS) },
                        onReset = { widths.resetEnd(SplitScreen.BOTS) },
                    ) { Box(Modifier.fillMaxSize().testTag("end")) }
                },
                left = { Box(Modifier.fillMaxSize().testTag("left")) },
                right = { Box(Modifier.fillMaxSize().testTag("right")) },
            )
        }
    }
}
