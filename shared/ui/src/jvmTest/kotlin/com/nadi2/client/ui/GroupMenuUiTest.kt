package com.nadi2.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.swipeLeft
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.FakeHome.Companion.bot
import com.nadi2.client.ui.FakeHome.Companion.group
import com.nadi2.client.ui.FakeHome.Companion.spaces
import com.nadi2.client.ui.components.OFFLINE_ICON_TAG
import com.nadi2.client.ui.files.FakeFileActions
import com.nadi2.client.ui.files.LocalFileActions
import com.nadi2.client.ui.files.SaveOutcome
import com.nadi2.client.ui.theme.Nadi2FormFactor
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

/** The menu of a group in the chat list, in the whole app. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class GroupMenuUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val trips = """{"id":"trips","name":"Trips","position":0,"createdAt":"2026-12-10T01:00:00Z","updatedAt":"2026-12-10T01:00:00Z"}"""

    private fun home(extra: String = ""","canDelete":true""", without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        answer("/spaces", spaces(listOf(bot("a", "Writer"), bot("b", "Researcher")), sections = trips, groups = listOf(group("g", "Penang trip", "a" to "Writer", "b" to "Researcher", extra = extra))))
        for (path in listOf("/groups/g", "/thread/snooze", "/thread/read", "/thread/unread", "/thread/clear", "/bot-sections/trips/members")) answers[path] = { 200 to if (path == "/groups/g") group("g", "Penang trip", "a" to "Writer", "b" to "Researcher") else """{"ok":true}""" }
    }

    private fun ComposeUiTest.menuOf(form: Nadi2FormFactor, name: String = "Penang trip") {
        waitFor(name)
        val row = onAllNodes(hasText(name) and hasClickAction()).onFirst()
        if (form == Nadi2FormFactor.DESKTOP) row.performMouseInput { rightClick() } else row.performTouchInput { longClick() }
        waitFor("Snooze")
    }

    private fun ComposeUiTest.press(words: String) {
        waitFor(words)
        onAllNodes((hasText(words) or hasContentDescription(words)) and hasClickAction()).onLast().performClick()
    }

    private fun FakeHome.sent(path: String) = sentTo(path).single()

    @Test
    fun theMenuHasWhatAGroupCanDo() {
        for (form in Nadi2FormFactor.entries) home().open(form, chat = null) {
            menuOf(form)
            for (item in listOf("Pin", "Move to", "Snooze", "Clear conversation", "Delete")) assertTrue(shows(item), "$form $item")
            for (item in listOf("Edit profile", "Duplicate", "Archive")) assertFalse(shows(item), "$form $item")
        }
    }

    @Test
    fun aBotKeepsItsWholeMenu() = home().open(Nadi2FormFactor.DESKTOP, chat = null) {
        menuOf(Nadi2FormFactor.DESKTOP, "Writer")
        for (item in listOf("Pin", "Move to", "Snooze", "Edit profile", "Duplicate", "Clear conversation", "Archive", "Delete")) assertTrue(shows(item), item)
    }

    @Test
    fun eachChoiceCallsTheRouteOfTheGroup() {
        val choices = listOf<Triple<List<String>, String, String>>(
            Triple(listOf("Pin"), "/groups/g", """{"pinned":true}"""),
            Triple(listOf("Move to", "Trips"), "/bot-sections/trips/members", """{"groupId":"g"}"""),
            Triple(listOf("Clear conversation", "Clear"), "/thread/clear", """{"groupId":"g"}"""),
        )
        for (form in Nadi2FormFactor.entries) for ((presses, path, body) in choices) home().run {
            open(form, chat = null) {
                menuOf(form)
                presses.forEach { press(it) }
                waitUntil(timeoutMillis = 10_000) { sentTo(path).isNotEmpty() }
                assertEquals(body, sent(path))
                assertTrue(posted.none { it.first.startsWith("/bots/") })
            }
        }
    }

    /** The line is not about the connection, so it has no icon of a lost one. */
    @Test
    fun aGroupIsExportedAndALineSaysSo() {
        for (form in Nadi2FormFactor.entries) home().run {
            answer("/thread/export", """{"fileName":"penang-trip-chat.md","markdown":"# Penang trip"}""")
            val saves = FakeFileActions(SaveOutcome.SAVED)
            open(form, chat = null, around = { app -> CompositionLocalProvider(LocalFileActions provides saves) { app() } }) {
                menuOf(form)
                press("Export chat")
                waitFor("Saved penang-trip-chat.md")
                assertEquals(listOf("penang-trip-chat.md"), saves.saved)
                onNodeWithTag(OFFLINE_ICON_TAG, useUnmergedTree = true).assertDoesNotExist()
            }
        }
    }

    @Test
    fun aGroupIsSnoozedAndLeavesTheChats() = home().run {
        open(Nadi2FormFactor.DESKTOP, chat = null) {
            menuOf(Nadi2FormFactor.DESKTOP)
            press("Snooze")
            press("1 hour")
            waitUntil(timeoutMillis = 10_000) { sentTo("/thread/snooze").isNotEmpty() }
            assertTrue(sent("/thread/snooze").startsWith("""{"groupId":"g","until":"20"""))
            waitFor("Snoozed")
            waitGone("Penang trip")
        }
    }

    @Test
    fun deleteAsksAboutTheGroupAndNeverABot() = home().run {
        open(Nadi2FormFactor.DESKTOP, chat = null) {
            menuOf(Nadi2FormFactor.DESKTOP)
            press("Delete")
            waitFor("Delete Penang trip?")
            assertFalse(shows("Also delete its memories"))
            answer("/groups/g/remove", """{"ok":true}""")
            press("Delete")
            waitGone("Penang trip")
            assertTrue(asked.none { it.startsWith("/bots/g") })
        }
    }

    @Test
    fun whoMayNotDeleteItMayNotClearItEither() = home(extra = ""","canDelete":false""").open(Nadi2FormFactor.DESKTOP, chat = null) {
        menuOf(Nadi2FormFactor.DESKTOP)
        assertTrue(shows("Pin"))
        assertFalse(shows("Clear conversation"))
        assertFalse(shows("Delete"))
    }

    @Test
    fun aServerWithoutTheRoutesOffersNeitherPinNorDelete() = home(without = setOf(ServerRoute.CHANGE_GROUP, ServerRoute.REMOVE_GROUP)).open(Nadi2FormFactor.DESKTOP, chat = null) {
        menuOf(Nadi2FormFactor.DESKTOP)
        assertTrue(shows("Move to"))
        assertFalse(shows("Pin"))
        assertFalse(shows("Delete"))
    }

    @Test
    fun aSwipePinsAGroupButHasNoArchive() = home().open(Nadi2FormFactor.TOUCH, chat = null) {
        waitFor("Penang trip")
        onAllNodes(hasText("Penang trip") and hasClickAction()).onFirst().performTouchInput { swipeLeft(startX = right - 20f, endX = right - 180f) }
        waitFor("Pin")
        assertTrue(shows("Snooze"))
        assertFalse(shows("Archive"))
    }
}
