package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.SavedPage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.pages.PageHost
import com.nadi2.client.ui.pages.PagePanel
import com.nadi2.client.ui.pages.PageRequest
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PagesUiTest {
    private fun ComposeUiTest.card(open: ((String, String) -> Unit)?) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP, reduceMotion = true) {
            CompositionLocalProvider(LocalOpenPage provides open) { Box { BotParts(listOf(MessagePart.Page("p1", "Weekly plan"))) } }
        }
    }

    @Test
    fun theCardOpensItsPage() = runComposeUiTest {
        val opened = mutableListOf<String>()
        card { id, title -> opened += "$id $title" }
        onNodeWithText("Weekly plan").assertHasClickAction().performClick()
        assertEquals(listOf("p1 Weekly plan"), opened)
    }

    @Test
    fun theCardOnlyNamesAPageTheServerCannotGive() = runComposeUiTest {
        card(null)
        onNodeWithText("Weekly plan").assertHasNoClickAction()
    }

    @Test
    fun aPageThatCannotBeReadCanBeTriedAgainAndClosed() = runComposeUiTest {
        var reads = 0
        val host = PageHost {
            reads++
            if (reads == 1) Nadi2Result.Failure(Nadi2Error.Network("down")) else Nadi2Result.Success(SavedPage(it.pageId, "Plan for the week", "<p>Hi</p>"))
        }
        host.open(PageRequest("p1", "Weekly plan", null))
        setContent { Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP, reduceMotion = true) { PagePanel(host, {}) } }
        onNodeWithText("The page could not be opened.").assertExists()
        onNodeWithText("Try again").performClick()
        waitForIdle()
        onNodeWithText("Plan for the week").assertExists()
        onNodeWithContentDescription("Full size").performClick()
        assertTrue(host.fullSize)
        onNodeWithContentDescription("Back to the side").performClick()
        assertFalse(host.fullSize)
        onNodeWithContentDescription("Close page").performClick()
        assertNull(host.request)
        assertEquals(2, reads)
    }
}
