package com.nadi2.client.ui.photo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.nadi2.client.ui.files.blackScreens
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The crop of a bot's photo is a black screen on a phone, and a dialog on a computer. */
@OptIn(ExperimentalTestApi::class)
class PhotoCropUiTest {
    private var cropping by mutableStateOf(true)

    private fun ComposeUiTest.crop(formFactor: Nadi2FormFactor) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = formFactor) {
            if (cropping) PhotoCropFlow(ImageBitmap(40, 30), onUse = { cropping = false }, onCancel = { cropping = false }, onChooseAnother = null)
        }
    }

    @Test
    fun theStatusBarIsWhiteOverAPhonesCropUntilItCloses() = runDesktopComposeUiTest(width = 390, height = 844) {
        crop(Nadi2FormFactor.TOUCH)
        for (button in listOf("Cancel", "Choose")) {
            cropping = true
            waitFor("Move and scale")
            assertTrue(blackScreens.open)
            onNodeWithText(button).performClick()
            waitGone("Move and scale")
            assertFalse(blackScreens.open, button)
        }
    }

    @Test
    fun aComputersCropIsNoBlackScreen() = runComposeUiTest {
        crop(Nadi2FormFactor.DESKTOP)
        waitFor("Crop photo")
        assertFalse(blackScreens.open)
    }
}
