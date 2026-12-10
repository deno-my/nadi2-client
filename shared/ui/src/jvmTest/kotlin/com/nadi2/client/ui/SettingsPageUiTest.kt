package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test

/** A real computer Settings page, laid out in right panes of different widths. */
@OptIn(ExperimentalTestApi::class)
class SettingsPageUiTest {
    @Test
    fun aWidePaneKeepsThePageAt990StartingAt128() = runDesktopComposeUiTest(width = 1700, height = 700) {
        setContent { Page(1600.dp) }
        onNodeWithTag(SettingsPageContentTag).assertWidthIsEqualTo(990.dp).assertLeftPositionInRootIsEqualTo(128.dp)
    }

    @Test
    fun aMiddlePaneShrinksThePage() = runComposeUiTest {
        setContent { Page(800.dp) }
        onNodeWithTag(SettingsPageContentTag).assertWidthIsEqualTo(736.dp).assertLeftPositionInRootIsEqualTo(32.dp)
    }

    @Test
    fun aNarrowPaneStopsAt480() = runComposeUiTest {
        setContent { Page(420.dp) }
        onNodeWithTag(SettingsPageContentTag).assertWidthIsEqualTo(480.dp)
    }

    @androidx.compose.runtime.Composable
    private fun Page(width: Dp) {
        Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
            DesktopSettingsPage(SettingsPage.entries.first(), Modifier.size(width, 600.dp)) { Box(Modifier.height(200.dp)) }
        }
    }
}
