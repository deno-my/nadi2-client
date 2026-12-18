package com.nadi2.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.Composer
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test

/** A screen reader names a field by its placeholder, once, as on the web, where it is the field's own. */
@OptIn(ExperimentalTestApi::class)
class FieldNamesUiTest {
    private fun ComposeUiTest.show(form: Nadi2FormFactor, content: @Composable () -> Unit) =
        setContent { Nadi2Theme(darkTheme = false, formFactor = form) { Column(Modifier.width(360.dp)) { content() } } }

    private fun ComposeUiTest.namedOnce(name: String) {
        onNode(hasSetTextAction() and hasContentDescription(name)).assertExists(name)
        // The placeholder drawn in the field is not read a second time.
        onAllNodes(hasText(name) or hasContentDescription(name)).assertCountEquals(1)
    }

    @Test
    fun searchFieldsAndTheMessageBoxHaveNames() {
        for (form in listOf(Nadi2FormFactor.TOUCH, Nadi2FormFactor.DESKTOP)) runComposeUiTest {
            show(form) {
                SearchField(TextFieldState(), placeholder = "Search providers")
                SearchField(TextFieldState())
                Composer(TextFieldState(), "Message Nadi", onSend = {})
            }
            namedOnce("Search providers")
            namedOnce("Search")
            namedOnce("Message Nadi")
        }
    }

    @Test
    fun aFieldWithTextKeepsItsName() = runComposeUiTest {
        show(Nadi2FormFactor.TOUCH) { SearchField(TextFieldState("gem"), placeholder = "Search providers") }
        onNode(hasSetTextAction() and hasContentDescription("Search providers") and hasText("gem")).assertExists()
    }

    @Test
    fun aDrawnLabelStillNamesTheField() = runComposeUiTest {
        show(Nadi2FormFactor.DESKTOP) { Nadi2TextField(TextFieldState(), "you@example.com", label = "Email") }
        onNode(hasSetTextAction() and hasContentDescription("Email")).assertExists()
        onAllNodesWithText("you@example.com").assertCountEquals(0)
        onNodeWithText("you@example.com", useUnmergedTree = true).assertDoesNotExist()
    }
}
