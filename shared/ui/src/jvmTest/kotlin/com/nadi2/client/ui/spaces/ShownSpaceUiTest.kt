package com.nadi2.client.ui.spaces

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Usage and App Connect are of the Space that shows, in the whole app. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ShownSpaceUiTest {
    private val home = FakeHome()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        home.hasSpaces("Personal", "Work", "School")
        for (space in listOf("Personal", "Work", "School")) {
            home.answer("${idOf(space)}:/usage", usageOf(space))
            home.answer("${idOf(space)}:/apps/accounts", accountsOf(space))
        }
        home.answer("/apps/catalog", """{"categories":[],"apps":[]}""")
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    /** What each Space's bots cost, to tell them apart. */
    private fun costOf(space: String) = mapOf("Personal" to 11, "Work" to 22, "School" to 33).getValue(space)

    private fun usageOf(space: String) =
        """{"bots":[{"id":"${idOf(space)}-bot","name":"$space bot","deleted":false,"runs":7,"totalTokens":10,"costUsd":1.0}],"modelOptions":[],"totals":{"runs":7,"totalTokens":10,"costUsd":${costOf(space)}.0,"tokensPartial":false},"models":[],"overTimeUnit":"day","overTime":[]}"""

    private fun accountsOf(space: String) =
        """{"accounts":[{"id":"${idOf(space)}-wiki","appId":null,"name":"$space wiki","status":"connected","toolCount":1,"allBots":true,"botIds":[],"keyHint":null,"kind":"key","canManage":true}]}"""

    private fun ComposeUiTest.press(name: String) {
        onAllNodes(hasContentDescription(name) and hasClickAction()).onFirst().performClick()
        waitForIdle()
    }

    private fun open(test: ComposeUiTest.() -> Unit) = home.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Personal bot", test = test)

    @Test
    fun usageIsOfTheShownSpaceAndNeverOfTheOneBefore() = open {
        press("Usage")
        waitFor("\$11.00")
        press("Chats")
        press("Work")
        val late = Held(usageOf("Work")).also { home.answers["work:/usage"] = it }
        press("Usage")
        assertFalse(shows("\$11.00"))
        late.letGo()
        waitFor("\$22.00")
        assertFalse(shows("\$11.00"))
        assertEquals(listOf<String?>("personal", "work"), home.askedIn("/usage").distinct())
    }

    @Test
    fun aLateAnswerForTheSpaceBeforeIsDropped() = open {
        val late = Held(usageOf("Personal")).also { home.answers["personal:/usage"] = it }
        press("Usage")
        press("Chats")
        press("Work")
        press("Usage")
        waitFor("\$22.00")
        late.letGo()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertFalse(shows("\$11.00"))
    }

    @Test
    fun appConnectIsOfTheShownSpaceAndNeverOfTheOneBefore() = open {
        press("App Connect")
        waitUntil("its accounts are read", 10_000) { shows("Connected  1") }
        onNodeWithText("Connected  1").performClick()
        waitFor("Personal wiki")
        press("Chats")
        press("Work")
        val late = Held(accountsOf("Work")).also { home.answers["work:/apps/accounts"] = it }
        press("App Connect")
        assertFalse(shows("Personal wiki"))
        late.letGo()
        // Still on Connected, now of the other Space.
        waitFor("Work wiki")
        assertFalse(shows("Personal wiki"))
        assertEquals(listOf<String?>("personal", "work"), home.askedIn("/apps/accounts").distinct())
        assertEquals(listOf<String?>("personal", "work"), home.askedIn("/channels").distinct())
    }

    @Test
    fun aLateListOfAppsForTheSpaceBeforeIsDropped() = open {
        val late = Held(accountsOf("Personal")).also { home.answers["personal:/apps/accounts"] = it }
        press("App Connect")
        press("Chats")
        press("Work")
        press("App Connect")
        waitUntil("its accounts are read", 10_000) { shows("Connected  1") }
        onNodeWithText("Connected  1").performClick()
        waitFor("Work wiki")
        late.letGo()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertFalse(shows("Personal wiki"))
    }

    @Test
    fun theTabsAreOnlyThereWithSeveralSpaces() {
        for (form in Nadi2FormFactor.entries) {
            home.hasSpaces("Personal")
            home.open(form, chat = null, shown = "Personal bot") { assertFalse(shows("Spaces")) }
            home.hasSpaces("Personal", "Work")
            home.open(form, chat = null, shown = "Personal bot") {
                onNodeWithContentDescription("Personal").assertIsSelected()
                press("Work")
                onNodeWithContentDescription("Work").assertIsSelected()
                waitFor("Work bot")
                assertFalse(shows("Personal bot"))
            }
        }
    }

    @Test
    fun aSearchTakesTheTabsPlaceAndGivesItBack() {
        for (form in Nadi2FormFactor.entries) home.open(form, chat = null, shown = "Personal bot") {
            press("Work")
            onNodeWithContentDescription("Search all Spaces").performTextInput("school")
            waitFor("School bot")
            assertFalse(shows("Personal"))
            onNodeWithText("School bot").performClick()
            waitForIdle()
            if (form == Nadi2FormFactor.DESKTOP) onNodeWithContentDescription("School").assertIsSelected()
        }
    }
}
