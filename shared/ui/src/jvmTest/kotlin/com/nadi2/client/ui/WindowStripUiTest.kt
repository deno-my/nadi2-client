package com.nadi2.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class WindowStripUiTest {
    private var zooms = 0
    private var presses = 0

    private fun ComposeUiTest.strip() = setContent {
        Row(Modifier.testTag("strip").size(400.dp, 40.dp).onDoublePress { zooms++ }) {
            Box(Modifier.testTag("button").size(40.dp).clickable { presses++ })
        }
    }

    @Test
    fun aDoubleClickOnTheEmptyStripCountsOnce() = runComposeUiTest {
        strip()
        onNodeWithTag("strip").performMouseInput { doubleClick() }
        assertEquals(1, zooms)
        mainClock.advanceTimeBy(1_000)
        onNodeWithTag("strip").performMouseInput { doubleClick() }
        assertEquals(2, zooms)
    }

    @Test
    fun twoSlowClicksAndARightClickDoNothing() = runComposeUiTest {
        strip()
        onNodeWithTag("strip").performMouseInput {
            click()
            advanceEventTime(1_000)
            click()
            advanceEventTime(1_000)
            rightClick()
            advanceEventTime(60)
            rightClick()
        }
        assertEquals(0, zooms)
    }

    @Test
    fun aButtonInTheStripKeepsItsClicks() = runComposeUiTest {
        strip()
        onNodeWithTag("button").performMouseInput { doubleClick() }
        assertEquals(0, zooms)
        assertEquals(2, presses)
    }

    @Test
    fun theStripDoesWhatSystemSettingsSays() {
        assertEquals(TitleBarAction.ZOOM, titleBarAction(null))
        assertEquals(TitleBarAction.ZOOM, titleBarAction("Maximize"))
        assertEquals(TitleBarAction.ZOOM, titleBarAction("Fill"))
        assertEquals(TitleBarAction.MINIMIZE, titleBarAction("Minimize"))
        assertEquals(TitleBarAction.NOTHING, titleBarAction("None"))
    }
}
