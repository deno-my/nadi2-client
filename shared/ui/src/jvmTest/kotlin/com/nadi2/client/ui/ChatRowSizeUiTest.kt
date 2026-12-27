package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ChatRowSizeUiTest {
    private fun row(form: Nadi2FormFactor, compact: Boolean, height: Dp, gap: Dp) = runComposeUiTest {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form) {
                Box(Modifier.width(300.dp)) {
                    ChatRowItem("Recipes for every weeknight of the year", "Tonight: ginger chicken", "Wednesday", unread = true, modifier = Modifier.testTag("row"), compact = compact) {
                        Box(Modifier.size(if (compact) 26.dp else Nadi2Theme.dimens.chatAvatar).testTag("avatar"))
                    }
                }
            }
        }
        onNodeWithTag("row").assertHeightIsEqualTo(height)
        val name = onNodeWithText("Recipes for every weeknight of the year", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(gap.value, (name.left - onNodeWithTag("avatar", useUnmergedTree = true).getUnclippedBoundsInRoot().right).value, 0.5f)
    }

    @Test
    fun aRowOnAComputerIs62High() = row(Nadi2FormFactor.DESKTOP, compact = false, height = 62.dp, gap = 12.dp)

    @Test
    fun aCompactRowKeepsItsSize() = row(Nadi2FormFactor.DESKTOP, compact = true, height = 34.dp, gap = 10.dp)

    @Test
    fun aPhonesRowKeepsItsSize() = row(Nadi2FormFactor.TOUCH, compact = false, height = 72.dp, gap = 12.dp)

    @Test
    fun theSearchFieldIs34HighOnAComputer() = runComposeUiTest {
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { SearchField(rememberTextFieldState(), Modifier.testTag("search")) } }
        onNodeWithTag("search").assertHeightIsEqualTo(34.dp)
    }
}
