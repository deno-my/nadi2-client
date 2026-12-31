package com.nadi2.client.ui.spaces

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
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

/** A phone: the Spaces' tabs, the row of places under them, and the place that shows. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PhoneFrameUiTest {
    private val home = FakeHome()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(OneMainThread)
        home.answer("/apps/catalog", """{"categories":[],"apps":[]}""")
        home.answer("/apps/accounts", """{"accounts":[]}""")
        home.answer("/artifacts", """{"items":[],"nextCursor":null}""")
        home.answer("/collections", """[]""")
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val places = listOf("Bots", "Artifacts", "Boards", "Plugins", "Settings")

    private fun tab(name: String): SemanticsMatcher = isSelectable() and hasClickAction() and (hasText(name) or hasContentDescription(name))

    private fun ComposeUiTest.press(tab: String) {
        onAllNodes(tab(tab)).onFirst().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.pressButton(name: String) {
        onAllNodes(hasClickAction() and (hasText(name) or hasContentDescription(name))).onFirst().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.boundsOf(tab: String) = onAllNodes(tab(tab)).onFirst().fetchSemanticsNode().boundsInRoot

    private fun open(vararg spaces: String, empty: Set<String> = emptySet(), test: ComposeUiTest.() -> Unit) {
        home.hasSpaces(*spaces, empty = empty)
        home.open(Nadi2FormFactor.TOUCH, chat = null, shown = "${spaces[0]} bot", test = test)
    }

    @Test
    fun theTabsAndThePlacesStayWhereTheyAreOnEveryPlace() = open("Personal", "Work", "School") {
        val seen = places.map { place ->
            press(place)
            onNode(tab(place)).assertIsSelected()
            for (other in places - place) onNode(tab(other)).assertIsNotSelected()
            onNode(tab("Personal")).assertIsSelected()
            listOf(boundsOf("Personal")) + places.map { boundsOf(it) }
        }
        assertEquals(1, seen.toSet().size, "$seen")
        val row = seen[0].drop(1)
        assertTrue(row[0].top >= seen[0][0].bottom, "the places are under the tabs: $seen")
        assertEquals(1, row.map { it.width }.toSet().size, "$row")
        assertTrue(row.all { it.width >= 44f && it.height >= 44f && it.left >= 0f && it.right <= 390f }, "$row")
    }

    @Test
    fun oneSpaceHasThePlacesAndNoTabsOrName() = open("Personal") {
        for (place in places) {
            press(place)
            onNode(tab(place)).assertIsSelected()
            assertFalse(shows("Spaces") || shows("Personal") || shows("Personal settings"), place)
        }
        assertTrue(shows("Space settings"))
        assertFalse(shows("Only you in Personal") || shows("Everyone in Personal"))
    }

    @Test
    fun aTabChangesTheSpaceAndNotThePlace() = open("Personal", "Work", "School", empty = setOf("School")) {
        press("Settings")
        waitFor("Personal settings")
        press("Work")
        waitFor("Work settings")
        assertFalse(shows("Personal settings"))
        press("Artifacts")
        waitFor("No files in Work yet")
        press("School")
        waitFor("No files in School yet")
        assertFalse(shows("No files in Work yet"))
        press("Boards")
        waitFor("No boards in School yet")
        press("Bots")
        waitFor("No bots in School yet")
        onNode(tab("School")).assertIsSelected()
    }

    @Test
    fun theSearchSaysWhatItSearches() = open("Personal", "Work") {
        assertTrue(shows("Search all Spaces"))
        press("Artifacts")
        waitFor("Search files in Personal")
        press("Plugins")
        waitFor("Search plugins in Personal")
        press("Work")
        waitFor("Search plugins in Work")
        press("Settings")
        assertEquals(0, onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
    }

    private fun filesOf(space: String) =
        """{"items":[{"id":"${idOf(space)}-file","botId":"${idOf(space)}-bot","name":"$space plan.txt","mimeType":"text/plain","size":12,"version":1,"createdAt":"2026-12-24T01:00:00.000Z","versionCount":1,"latestId":"${idOf(space)}-file"}],"nextCursor":null}"""

    @Test
    fun filesAreOfTheShownSpaceAndALateListIsDropped() = open("Personal", "Work", "School") {
        for (space in listOf("Work", "School")) home.answer("${idOf(space)}:/artifacts", filesOf(space))
        val late = Held(filesOf("Personal")).also { home.answers["personal:/artifacts"] = it }
        press("Artifacts")
        press("Work")
        waitFor("Work plan.txt")
        late.letGo()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertFalse(shows("Personal plan.txt"))
        press("School")
        assertFalse(shows("Work plan.txt"))
        waitFor("School plan.txt")
    }

    private fun peopleOf(space: String) =
        """{"spaceName":"$space","canManage":true,"openInvites":0,"takesSpaceInvites":true,"members":[{"userId":"u1","name":"$space owner","email":"${idOf(space)}@example.com","role":"owner"}],"addable":[]}"""

    @Test
    fun settingsAreOfTheShownSpaceAndALateAnswerIsDropped() = open("Personal", "Work") {
        home.answer("/spaces/work/members", peopleOf("Work"))
        val late = Held(peopleOf("Personal")).also { home.answers["/spaces/personal/members"] = it }
        press("Settings")
        press("Work")
        assertFalse(shows("Personal settings"))
        pressButton("Members")
        waitFor("Work owner")
        late.letGo()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertFalse(shows("Personal owner"))
        pressButton("Back")
        waitFor("Work settings")
        onNode(tab("Settings")).assertIsSelected()
    }

    private fun usageOf(cost: Int) =
        """{"bots":[],"modelOptions":[],"totals":{"runs":7,"totalTokens":10,"costUsd":$cost.0,"tokensPartial":false},"models":[],"overTimeUnit":"day","overTime":[]}"""

    @Test
    fun usageIsOfTheShownSpaceAndALateAnswerIsDropped() = open("Personal", "Work") {
        home.answer("work:/usage", usageOf(22))
        val late = Held(usageOf(11)).also { home.answers["personal:/usage"] = it }
        press("Settings")
        onAllNodes(hasText("Usage") and hasClickAction()).onFirst().performScrollTo().performClick()
        waitForIdle()
        pressButton("Back")
        press("Work")
        onAllNodes(hasText("Usage") and hasClickAction()).onFirst().performScrollTo().performClick()
        waitFor("\$22.00")
        late.letGo()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertFalse(shows("\$11.00"))
        pressButton("Back")
        waitFor("Work settings")
    }

    @Test
    fun aSearchTakesTheRowsPlaceAndGivesItBack() = open("Personal", "Work") {
        onNode(hasSetTextAction()).performTextInput("bot")
        waitFor("Work bot")
        assertFalse(shows("Artifacts"))
        assertEquals(0, onAllNodes(tab("Personal")).fetchSemanticsNodes().size)
        pressButton("Clear search")
        waitFor("Artifacts")
        onNode(tab("Bots")).assertIsSelected()
        onNode(tab("Personal")).assertIsSelected()
    }

    @Test
    fun thePictureOpensTheAccountOverThePlaceAndLeavesIt() = open("Personal", "Work") {
        press("Work")
        press("Artifacts")
        waitFor("No files in Work yet")
        onAllNodes(hasContentDescription("Your account, ", substring = true)).onFirst().performClick()
        waitFor("Your account")
        for (name in listOf("Work settings", "Usage")) assertFalse(shows(name), name)
        pressButton("Close")
        waitGone("Your account")
        onNode(tab("Artifacts")).assertIsSelected()
        onNode(tab("Work")).assertIsSelected()
        assertTrue(shows("No files in Work yet"))
    }

    /** What a chat leads to is over the chat, and back leads to it. */
    @Test
    fun aPlaceOpenedFromAChatGoesBackToTheChat() {
        home.hasSpaces("Personal", "Work")
        val commands = AppCommands()
        home.open(Nadi2FormFactor.TOUCH, chat = "personal-bot", shown = "Here is the plan", commands = commands) {
            commands.send(AppCommand.ConnectApps)
            waitFor("Search plugins in Personal")
            assertEquals(0, onAllNodes(tab("Bots")).fetchSemanticsNodes().size)
            pressButton("Back")
            waitGone("Search plugins in Personal")
            assertTrue(shows("Here is the plan"))
        }
    }

    @Test
    fun longNamesAndLargeTextKeepEveryPlaceInReach() {
        val long = "A very long name for a Space that nobody can read in one go"
        home.hasSpaces(long, "Work", "School")
        for (scale in listOf(1f, 2f, 3f)) home.open(
            Nadi2FormFactor.TOUCH, chat = null, shown = "$long bot",
            around = { page -> CompositionLocalProvider(LocalDensity provides Density(1f, scale), content = page) },
        ) {
            for (place in places) {
                onNode(tab(place)).performScrollTo().assertIsDisplayed()
                press(place)
                onNode(tab(place)).assertIsSelected()
                assertTrue(boundsOf(place).run { left >= 0f && right <= 390f }, "$place at $scale: ${boundsOf(place)}")
            }
            onNode(tab("Work")).performScrollTo().performClick()
            onNode(tab("Work")).assertIsSelected()
        }
    }
}
