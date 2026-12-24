package com.nadi2.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.OpenSwipe
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SwipeAction
import com.nadi2.client.ui.components.SwipeRow
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.Haptics
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.haptics.rememberHaptics
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalTestApi::class)
class HapticsUiTest {
    private val felt = mutableListOf<HapticMoment>()

    private fun touch(content: @androidx.compose.runtime.Composable () -> Unit): @androidx.compose.runtime.Composable () -> Unit = {
        CompositionLocalProvider(LocalHaptics provides Haptics { felt += it }) {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH, content = content)
        }
    }

    @Test
    fun buttonsAndNewChoicesAreFeltAndTheSameChoiceIsNot() = runComposeUiTest {
        setContent(touch {
            var on by remember { mutableStateOf("Light") }
            var open by remember { mutableStateOf(true) }
            Column {
                Nadi2Button("Save", {})
                Nadi2Button("Off", {}, enabled = false)
                SegmentedControl(listOf(Segment("Light", "Light"), Segment("Dark", "Dark")), on, { on = it })
                Nadi2Dropdown(open, {}) {
                    DropdownChoice("One", checked = true, picks = true) {}
                    DropdownChoice("Two", picks = true) {}
                    DropdownChoice("Rename") { open = false }
                }
            }
        })
        onNodeWithText("Two").performClick()
        assertEquals(listOf(HapticMoment.SELECTION), felt)
        onNodeWithText("One").performClick()
        onNodeWithText("Rename").performClick()
        assertEquals(1, felt.size)
        felt.clear()
        onNodeWithText("Off").performClick()
        onNodeWithText("Light").performClick()
        assertEquals(emptyList(), felt)
        onNodeWithText("Dark").performClick()
        onNodeWithText("Save").performClick()
        assertEquals(listOf(HapticMoment.SELECTION, HapticMoment.IMPACT), felt)
    }

    @Test
    fun aListSwipeIsFeltWhereItWouldAct() = runComposeUiTest {
        setContent(touch {
            SwipeRow("a", remember { OpenSwipe() }, SwipeAction("Read", Nadi2Icons.Check, Color.Blue) {}, emptyList()) { Text("Row", Modifier.fillMaxWidth()) }
        })
        onNode(hasText("Row")).performTouchInput {
            down(center)
            repeat(6) { moveBy(Offset(10.dp.toPx(), 0f)) }
        }
        assertEquals(emptyList(), felt)
        onNode(hasText("Row")).performTouchInput { repeat(6) { moveBy(Offset(10.dp.toPx(), 0f)) } }
        assertEquals(listOf(HapticMoment.SELECTION), felt)
    }

    @Test
    fun somethingMadeIsFeltAndANewNameOrAFailureIsNot() = runComposeUiTest {
        var made by mutableStateOf(false)
        var answer: Nadi2Result<Unit> = Nadi2Result.Failure(Nadi2Error.Network("down"))
        setContent(touch { androidx.compose.runtime.key(made) { NameQuestion("Title", "Name", "OK", {}, initial = if (made) "Old" else "", send = { answer }) } })
        onNode(hasSetTextAction()).performTextInput("Trips")
        onNodeWithText("OK").performClick()
        waitForIdle()
        assertFalse(HapticMoment.SUCCESS in felt)
        answer = Nadi2Result.Success(Unit)
        onNodeWithText("OK").performClick()
        waitForIdle()
        assertEquals(1, felt.count { it == HapticMoment.SUCCESS })
        made = true
        waitForIdle()
        onNode(hasSetTextAction()).performTextInput("New ")
        onNodeWithText("OK").performClick()
        waitForIdle()
        assertEquals(1, felt.count { it == HapticMoment.SUCCESS })
    }

    @Test
    fun aComputerHasNone() = runComposeUiTest {
        var haptics: Haptics? = null
        setContent { haptics = rememberHaptics(on = true) }
        waitForIdle()
        assertFalse(haptics!!.available)
    }
}
