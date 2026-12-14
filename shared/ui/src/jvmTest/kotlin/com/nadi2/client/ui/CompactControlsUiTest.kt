package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.DROPDOWN_TAG
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SendButton
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The compact sizes of controls on a computer (mockup 04). A phone keeps its finger-sized ones. */
@OptIn(ExperimentalTestApi::class)
class CompactControlsUiTest {
    private fun ComposeUiTest.show(form: Nadi2FormFactor, content: @Composable () -> Unit) =
        setContent { Nadi2Theme(darkTheme = false, formFactor = form) { Column(Modifier.width(320.dp)) { content() } } }

    @Composable
    private fun Controls() {
        Nadi2Button("Save", {}, Modifier.testTag("button"))
        Nadi2Button("Choose", {}, Modifier.testTag("small"), size = ButtonSize.SMALL)
        Nadi2IconButton(Nadi2Icons.Plus, "Add", {}, Modifier.testTag("icon"))
        Nadi2TextField(TextFieldState("Writer"), "Name", Modifier.testTag("field"))
        SegmentedControl(listOf(Segment(1, "Light"), Segment(2, "Dark")), 1, {}, Modifier.testTag("segments"))
        SendButton(Nadi2Icons.ArrowUp, "Send", {}, Modifier.testTag("send"))
        SettingsSection(null, Modifier.testTag("settings")) { row("Photo", trailing = SettingsTrailing.Button("Choose") {}) }
    }

    @Test
    fun aComputerHasCompactControls() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { Controls() }
        onNodeWithTag("button").assertHeightIsEqualTo(28.dp)
        onNodeWithTag("small").assertHeightIsEqualTo(24.dp)
        onNodeWithTag("icon").assertHeightIsEqualTo(28.dp).assertWidthIsEqualTo(28.dp)
        onNodeWithTag("field").assertHeightIsEqualTo(28.dp)
        onNodeWithTag("segments").assertHeightIsEqualTo(28.dp)
        onNodeWithTag("send").assertHeightIsEqualTo(32.dp)
        onNodeWithTag("settings").assertHeightIsEqualTo(44.dp)
    }

    @Test
    fun aPhoneKeepsFingerSizedControls() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH) { Controls() }
        onNodeWithTag("button").assertHeightIsEqualTo(48.dp)
        onNodeWithTag("icon").assertHeightIsEqualTo(44.dp)
        onNodeWithTag("field").assertHeightIsEqualTo(50.dp)
    }

    @Test
    fun aDropdownOnAComputerHasTheRowsOfTheChatMenu() = runComposeUiTest {
        val picked = mutableListOf<String>()
        show(Nadi2FormFactor.DESKTOP) {
            Box {
                Nadi2Dropdown(true, {}) {
                    DropdownChoice("English", checked = true) { picked += "English" }
                    DropdownChoice("Bahasa Melayu") { picked += "Malay" }
                }
            }
        }
        // Two rows of 24 and 5 of padding above and below.
        onNodeWithTag(DROPDOWN_TAG).assertHeightIsEqualTo(58.dp).assertWidthIsEqualTo(188.dp)
        onNodeWithText("Bahasa Melayu").performClick()
        assertEquals(listOf("Malay"), picked)
    }

    @Test
    fun escapeClosesADropdown() = runComposeUiTest {
        var closed = 0
        show(Nadi2FormFactor.DESKTOP) { Box { Nadi2Dropdown(true, { closed++ }) { DropdownChoice("English") {} } } }
        onNodeWithTag(DROPDOWN_TAG).performKeyInput { pressKey(Key.Escape) }
        assertEquals(1, closed)
    }
}
