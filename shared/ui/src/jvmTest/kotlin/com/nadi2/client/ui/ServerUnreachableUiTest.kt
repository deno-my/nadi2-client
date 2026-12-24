package com.nadi2.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.ui.components.LocalServerHost
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.ServerUnreachable
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ServerUnreachableUiTest {
    @Test
    fun namesTheServerAndSaysWhenItTriesAgain() = runComposeUiTest {
        var host by mutableStateOf<String?>(null)
        var trying by mutableStateOf(false)
        var pressed = 0
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                CompositionLocalProvider(LocalServerHost provides host) { ServerUnreachable(trying, { pressed++ }) }
            }
        }
        onNodeWithText("Can’t reach Nadi Bot").assertIsDisplayed()
        onNodeWithText("Try again").performClick()
        assertEquals(1, pressed)
        host = "bots.example.com"
        trying = true
        onNodeWithText("Can’t reach bots.example.com").assertIsDisplayed()
        onNodeWithText("Reconnecting…").assertIsDisplayed()
        onNodeWithText("Try again").assertDoesNotExist()
        // A refusal comes at once; the words stay long enough to be read.
        mainClock.autoAdvance = false
        trying = false
        mainClock.advanceTimeBy(300)
        onNodeWithText("Reconnecting…").assertExists()
        mainClock.advanceTimeBy(800)
        onNodeWithText("Try again").assertExists()
    }

    @Test
    fun theBannerSaysSoToo() = runComposeUiTest {
        var trying by mutableStateOf(true)
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { OfflineBanner("Can’t reach Nadi Bot.", trying = trying) {} } }
        onNodeWithText("Reconnecting…").assertIsDisplayed()
        trying = false
        waitUntil(timeoutMillis = 3_000) { runCatching { onNodeWithText("Try now").assertExists() }.isSuccess }
    }
}
