package com.nadi2.client.ui.spaces

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A computer's window: the Spaces' tabs in the strip on every page of a Space, and what stands there otherwise. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class MacFrameUiTest {
    private val home = FakeHome()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(OneMainThread)
        home.answer("/apps/catalog", """{"categories":[],"apps":[]}""")
        home.answer("/apps/accounts", """{"accounts":[]}""")
        home.answer("/artifacts", """{"artifacts":[],"nextCursor":null}""")
        home.answer("/collections", """[]""")
        home.answer("/pages", """{"items":[],"nextCursor":null}""")
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun ComposeUiTest.press(name: String) {
        onAllNodes(hasContentDescription(name) and hasClickAction()).onFirst().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.boundsOf(name: String) = onAllNodes(hasContentDescription(name)).onFirst().fetchSemanticsNode().boundsInRoot

    private fun ComposeUiTest.openBot(name: String) {
        onAllNodes(hasText(name) and hasClickAction()).onFirst().performClick()
        waitFor("Bot profile")
        waitForIdle()
    }

    private fun open(vararg spaces: String, test: ComposeUiTest.() -> Unit) {
        home.hasSpaces(*spaces)
        home.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "${spaces[0]} bot", test = test)
    }

    private val ofTheSpace = listOf("Bots", "Pages", "Artifacts", "Boards", "Plugins", "Usage", "Space settings")

    @Test
    fun theTabsStayInOnePlaceOnEveryPageOfTheSpace() = open("Personal", "Work", "School") {
        val places = ofTheSpace.map { page ->
            press(page)
            onNodeWithContentDescription("Personal").assertIsSelected()
            boundsOf("Personal")
        }
        assertEquals(1, places.toSet().size, "$places")
        assertTrue(places[0].bottom <= 44f, "${places[0]}")
    }

    @Test
    fun aTabChangesTheSpaceAndNotThePage() = open("Personal", "Work", "School") {
        press("Space settings")
        waitFor("Personal settings")
        press("Work")
        waitFor("Work settings")
        assertFalse(shows("Personal settings"))
        press("Pages")
        waitFor("No pages in Work yet")
        press("Artifacts")
        waitFor("No files in Work yet")
        press("School")
        waitFor("No files in School yet")
        assertFalse(shows("No files in Work yet"))
    }

    @Test
    fun oneSpaceHasNoTabsOnAnyPage() = open("Personal") {
        for (page in ofTheSpace + "Settings") {
            press(page)
            assertFalse(shows("Spaces") || shows("Your account"), page)
            // Its own settings are where its name is changed.
            if (page != "Space settings") assertFalse(shows("Personal"), page)
        }
    }

    @Test
    fun theAccountIsNamedWhereTheTabsWere() = open("Personal", "Work") {
        press("Settings")
        waitFor("Your account")
        assertFalse(shows("Work"))
        press("Bots")
        assertFalse(shows("Your account"))
        onNodeWithContentDescription("Personal").assertIsSelected()
    }

    @Test
    fun aSearchIsOfAllSpaces() = open("Personal", "Work") {
        onNodeWithContentDescription("Search all Spaces").performTextInput("work")
        waitFor("All Spaces")
        waitFor("Work bot")
        // Only the results are of every Space.
        press("Artifacts")
        assertFalse(shows("All Spaces"))
        onNodeWithContentDescription("Personal").assertIsSelected()
    }

    @Test
    fun theChatsNameIsABarOnTheChatWithSeveralSpacesAndInTheStripWithOne() {
        open("Personal", "Work") {
            openBot("Personal bot")
            assertTrue(boundsOf("Bot profile").top >= 44f)
            assertTrue(boundsOf("Bot profile").bottom <= 88f)
        }
        open("Personal") {
            openBot("Personal bot")
            assertTrue(boundsOf("Bot profile").bottom <= 44f)
        }
    }

    @Test
    fun theSettingsSectionsCollapseAndTheirIconBringsThemBack() = open("Personal", "Work") {
        press("Space settings")
        waitFor("Personal settings")
        press("Collapse sidebar")
        waitUntil("the sections are gone", 5_000) { !shows("Personal settings") }
        press("Space settings")
        waitFor("Personal settings")
    }

    /** The end of the strip stays free, to drag the window by. */
    @Test
    fun longNamesAndLargeTextStayInTheStrip() {
        val long = "A very long name for a Space that nobody can read in one go"
        home.hasSpaces(long, "Work", "School")
        for (scale in listOf(1f, 2f)) home.open(
            Nadi2FormFactor.DESKTOP, chat = null, shown = "$long bot",
            around = { page -> CompositionLocalProvider(LocalDensity provides Density(1f, scale), content = page) },
        ) {
            val tab = boundsOf(long)
            assertTrue(tab.bottom <= 44f && tab.width < 300f, "$tab at $scale")
            assertTrue(boundsOf("Spaces").right <= 1000f - 44f)
            press("Work")
            onNodeWithContentDescription("Work").assertIsSelected()
        }
    }
}
