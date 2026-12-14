package com.nadi2.client.ui

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.MenuChoice
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.contrastRatio
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class MenuHighlightUiTest {
    private fun whiteOnHighlight(dark: Boolean) = runComposeUiTest {
        setContent {
            Nadi2Theme(darkTheme = dark, formFactor = Nadi2FormFactor.DESKTOP) {
                MenuChoice(null, "Pin", Modifier.width(188.dp).testTag("row"), highlighted = true) {}
            }
        }
        val pixels = onNodeWithTag("row").captureToImage().toPixelMap()
        // Near the right end, clear of the words and the rounded corners.
        val fill = pixels[pixels.width - 12, pixels.height / 2]
        val ratio = contrastRatio(Color.White, fill)
        assertTrue(ratio >= 4.5, "white on $fill is $ratio:1")
    }

    @Test
    fun whiteTextIsReadableOnTheLitRowInLight() = whiteOnHighlight(dark = false)

    @Test
    fun whiteTextIsReadableOnTheLitRowInDark() = whiteOnHighlight(dark = true)
}
