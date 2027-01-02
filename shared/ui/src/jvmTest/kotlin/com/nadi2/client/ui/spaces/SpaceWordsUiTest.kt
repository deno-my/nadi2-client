package com.nadi2.client.ui.spaces

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The pages name the Space they are of, for a person who has several, and never for one who has one. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SpaceWordsUiTest {
    private val home = FakeHome()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(OneMainThread)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun ComposeUiTest.press(name: String) {
        onAllNodes(hasContentDescription(name) and hasClickAction()).onFirst().performClick()
        waitForIdle()
    }

    @Test
    fun aComputerNamesTheSpaceInSearchAndWhereNothingIs() {
        home.hasSpaces("Personal", "Work", empty = setOf("Work"))
        home.answer("/apps/catalog", """{"categories":[],"apps":[]}""")
        home.answer("/apps/accounts", """{"accounts":[]}""")
        home.answer("/artifacts", """{"artifacts":[],"nextCursor":null}""")
        home.answer("/collections", """[]""")
        home.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Personal bot") {
            assertTrue(shows("Search all Spaces"))
            chooseSpace("Work")
            waitFor("No bots in Work yet")
            assertTrue(shows("Make one, and its chat shows here."))
            assertFalse(shows("No chats yet"))
            press("Artifacts")
            waitFor("No files in Work yet")
            press("Boards")
            waitFor("No boards in Work yet")
            press("Plugins")
            waitFor("Search plugins in Work")
            onNodeWithText("Added  0").performClick()
            waitFor("No plugins in Work yet")
            assertTrue(shows("Connect an app, or add a skill or an MCP server. Your bots in Work can then use it."))
        }
    }

    @Test
    fun aPhoneNamesTheSpaceWhereNothingIs() {
        home.hasSpaces("Personal", "Work", empty = setOf("Work"))
        home.open(Nadi2FormFactor.TOUCH, chat = null, shown = "Personal bot") {
            assertTrue(shows("Search all Spaces"))
            chooseSpace("Work")
            waitFor("No bots in Work yet")
        }
    }

    @Test
    fun aPersonWithOneSpaceIsToldOfNone() {
        home.hasSpaces("Personal", empty = setOf("Personal"))
        home.answer("/apps/catalog", """{"categories":[],"apps":[]}""")
        home.answer("/apps/accounts", """{"accounts":[]}""")
        home.answer("/artifacts", """{"artifacts":[],"nextCursor":null}""")
        home.answer("/collections", """[]""")
        home.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "No chats yet") {
            assertTrue(shows("Search"))
            assertFalse(shows("Personal"))
            press("Artifacts")
            waitFor("No artifacts yet")
            press("Boards")
            waitFor("Your boards will be listed here.")
            press("Plugins")
            waitFor("Search apps")
            onNodeWithText("Added  0").performClick()
            waitFor("No plugins yet")
            assertTrue(shows("Search plugins"))
            assertTrue(shows("Connect an app, or add a skill or an MCP server. Your bots can then use it."))
        }
    }
}
