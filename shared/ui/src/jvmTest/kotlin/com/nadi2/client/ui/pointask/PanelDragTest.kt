package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The answer panel while the person has hold of it. */
@OptIn(ExperimentalTestApi::class)
class PanelDragTest {
    private var pointer: ScreenPlace? = ScreenPlace(700.0, 120.0)
    private var held = false
    private var place = ScreenBox(600, 100, 480, 384)
    private val dropped = mutableListOf<Pair<ScreenBox, ScreenPlace>>()
    private var scale by mutableStateOf(2f)
    private lateinit var drag: PanelDrag

    private fun dragged(check: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            val scope = rememberCoroutineScope()
            drag = remember { PanelDrag(scope, { pointer }, { held }, { place }, { place = it }) { box, at -> dropped += box to at } }
            CompositionLocalProvider(LocalDensity provides Density(scale)) { Box(Modifier.size(200.dp).testTag("bar").drags(drag)) }
        }
        held = true
        onNodeWithTag("bar").performMouseInput {
            moveTo(Offset(40f, 40f))
            press()
            moveBy(Offset(30f, 0f))
        }
        waitForIdle()
        assertTrue(drag.active)
        check()
    }

    private fun ComposeUiTest.pointerAt(x: Int, y: Int) {
        pointer = ScreenPlace(x.toDouble(), y.toDouble())
        mainClock.advanceTimeBy(50)
        waitForIdle()
    }

    private fun at(x: Int, y: Int) = ScreenBox(x, y, 480, 384)

    @Test
    fun itFollowsThePointerOntoAScreenOfAnotherScale() = dragged {
        pointerAt(1200, 130)
        assertEquals(at(1100, 110), place)
        // As Compose hears of it once most of the window is on the other screen.
        scale = 1f
        waitForIdle()
        pointerAt(1900, 200)
        assertEquals(at(1800, 180), place)
        pointerAt(1900, -700)
        assertEquals(at(1800, -720), place, "above the first")
        assertEquals(emptyList(), dropped)
        held = false
        mainClock.advanceTimeBy(50)
        waitForIdle()
        assertEquals(listOf(at(1800, -720) to ScreenPlace(1900.0, -700.0)), dropped, "its release is not missed either")
        pointerAt(0, 0)
        assertEquals(at(1800, -720), place)
    }

    @Test
    fun itIsDroppedOnceWhereThePointerWasLast() = dragged {
        pointer = ScreenPlace(-900.0, 300.0)
        onNodeWithTag("bar").performMouseInput { release() }
        held = false
        mainClock.advanceTimeBy(50)
        waitForIdle()
        assertEquals(listOf(at(-1000, 280) to ScreenPlace(-900.0, 300.0)), dropped)
        assertFalse(drag.active)
    }

    @Test
    fun withoutAWordFromTheSystemItStaysWhereItWas() = dragged {
        pointerAt(800, 140)
        pointer = null
        mainClock.advanceTimeBy(50)
        drag.end()
        drag.end()
        assertEquals(listOf(at(700, 120) to ScreenPlace(800.0, 140.0)), dropped)
    }
}
