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
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The divider of a real [SplitPanel], moved with a mouse. */
@OptIn(ExperimentalTestApi::class)
class SplitPanelUiTest {
    private val divider = "Resize the sidebar. Double-click to reset its width."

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
            moveBy(Offset(80f, 0f))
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

    @Composable
    private fun Split(widths: SplitWidthsViewModel, window: Dp, shown: () -> Float = { 1f }) {
        val state by widths.state.collectAsState()
        Nadi2Theme {
            SplitPanel(
                leftWidth = state.widthOf(SplitScreen.BOTS),
                windowWidth = window,
                onDrag = { widths.drag(SplitScreen.BOTS, it) },
                onDragEnd = { widths.commit(SplitScreen.BOTS) },
                onReset = { widths.reset(SplitScreen.BOTS) },
                leftShown = shown(),
                modifier = Modifier.size(1000.dp, 600.dp),
                left = { Box(Modifier.fillMaxSize().testTag("left")) },
                right = { Box(Modifier.fillMaxSize().testTag("right")) },
            )
        }
    }
}
