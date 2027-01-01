package com.nadi2.client.ui.spaces

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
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

/** Every page is of the Space whose tab is chosen, and never shows what is of the one before. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ShownSpaceUiTest {
    private val home = FakeHome()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(OneMainThread)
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
        val late = Held(usageOf("Work")).also { home.answers["work:/usage"] = it }
        press("Work")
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
        press("Work")
        waitFor("\$22.00")
        late.letGo()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertFalse(shows("\$11.00"))
    }

    @Test
    fun appConnectIsOfTheShownSpaceAndNeverOfTheOneBefore() = open {
        press("Plugins")
        waitUntil("its accounts are read", 10_000) { shows("Connected  1") }
        onNodeWithText("Connected  1").performClick()
        waitFor("Personal wiki")
        val late = Held(accountsOf("Work")).also { home.answers["work:/apps/accounts"] = it }
        press("Work")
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
        press("Plugins")
        press("Work")
        waitUntil("its accounts are read", 10_000) { shows("Connected  1") }
        onNodeWithText("Connected  1").performClick()
        waitFor("Work wiki")
        late.letGo()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertFalse(shows("Personal wiki"))
    }

    private fun filesOf(space: String) =
        """{"items":[{"id":"${idOf(space)}-file","botId":"${idOf(space)}-bot","name":"$space plan.txt","mimeType":"text/plain","size":12,"version":1,"createdAt":"2026-12-24T01:00:00.000Z","versionCount":1,"latestId":"${idOf(space)}-file"}],"nextCursor":null}"""

    @Test
    fun filesAreOfTheShownSpaceAndALateListIsDropped() = open {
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
    fun settingsAreOfTheShownSpaceAndALateAnswerIsDropped() = open {
        for (space in listOf("Work", "School")) home.answer("/spaces/${idOf(space)}/members", peopleOf(space))
        val late = Held(peopleOf("Personal")).also { home.answers["/spaces/personal/members"] = it }
        press("Space settings")
        press("Work")
        waitFor("Work owner")
        late.letGo()
        mainClock.advanceTimeBy(500)
        waitForIdle()
        assertFalse(shows("Personal owner"))
        press("School")
        assertFalse(shows("Work owner") || shows("Work settings"))
        waitFor("School owner")
    }

    @Test
    fun theTabsAreOnlyThereWithSeveralSpaces() {
        home.hasSpaces("Personal")
        home.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Personal bot") { assertFalse(shows("Spaces")) }
        home.hasSpaces("Personal", "Work")
        open {
            onNodeWithContentDescription("Personal").assertIsSelected()
            press("Work")
            onNodeWithContentDescription("Work").assertIsSelected()
            waitFor("Work bot")
            assertFalse(shows("Personal bot"))
        }
    }

    @Test
    fun aPhoneHasTheNameAndItsMenuOnlyWithSeveralSpaces() {
        home.hasSpaces("Personal")
        home.open(Nadi2FormFactor.TOUCH, chat = null, shown = "Personal bot") { onNode(spaceSwitcher).assertDoesNotExist() }
        home.hasSpaces("Personal", "Work")
        home.open(Nadi2FormFactor.TOUCH, chat = null, shown = "Personal bot") {
            assertEquals("Personal, opens the Spaces menu", saidOfSpaces())
            chooseSpace("Work")
            assertEquals("Work, opens the Spaces menu", saidOfSpaces())
            waitFor("Work bot")
            assertFalse(shows("Personal bot"))
        }
    }

    @Test
    fun aSearchFindsTheChatsOfEverySpaceAndOpensThem() {
        for (form in Nadi2FormFactor.entries) home.open(form, chat = null, shown = "Personal bot") {
            val phone = form == Nadi2FormFactor.TOUCH
            if (phone) chooseSpace("Work") else press("Work")
            if (phone) openSearch("Search all Spaces")
            onNode(hasSetTextAction()).performTextInput("school")
            waitFor("School bot")
            assertFalse(shows("Personal bot"))
            if (phone) onNode(spaceSwitcher).assertDoesNotExist()
            onNodeWithText("School bot").performClick()
            waitForIdle()
            if (!phone) onNodeWithContentDescription("School").assertIsSelected()
        }
    }
}
