package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.FakeHome.Companion.bot
import com.nadi2.client.ui.FakeHome.Companion.group
import com.nadi2.client.ui.FakeHome.Companion.spaces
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

/** The settings of a group, in the whole app: beside the chat on a computer and a page on a phone. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class GroupSettingsUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val names = mapOf("a" to "Writer", "b" to "Researcher", "c" to "Coach", "d" to "Planner")
    private val bots = names.map { (id, name) -> bot(id, name) }
    private fun trip(vararg ids: String, name: String = "Penang trip", extra: String = ""","canDelete":true""") = group("g", name, *ids.map { it to names.getValue(it) }.toTypedArray(), extra = extra)

    private fun FakeHome.has(group: String?) = answer("/spaces", spaces(bots, groups = listOfNotNull(group)))

    private fun home(group: String = trip("a", "b", "c"), without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply { has(group) }

    private fun FakeHome.openSettings(form: Nadi2FormFactor, test: ComposeUiTest.() -> Unit) = open(form, chat = null) {
        waitFor("Penang trip")
        onAllNodes(hasText("Penang trip") and hasClickAction()).onFirst().performClick()
        waitFor("Message Penang trip")
        // The button at the right of the window, or the chat's name on a phone.
        if (form == Nadi2FormFactor.DESKTOP) onNode(hasContentDescription("Group settings")).performClick()
        else onAllNodes(hasText("Penang trip") and hasClickAction()).onLast().performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("Group settings")).fetchSemanticsNodes().isNotEmpty() }
        test()
    }

    private val name get() = hasSetTextAction() and hasContentDescription("Name")
    private fun ComposeUiTest.press(words: String) = onAllNodes((hasText(words) or hasContentDescription(words)) and hasClickAction()).onLast().run {
        // A dialog's buttons do not scroll.
        try { performScrollTo() } catch (_: AssertionError) { }
        performClick()
    }

    @Test
    fun aRenameSendsOnlyTheNameAndARefusalKeepsIt() {
        for (form in Nadi2FormFactor.entries) home().run {
            openSettings(form) {
                assertFalse(shows("Save"))
                onNode(name).performTextReplacement("Langkawi trip")
                answer("/groups/g", """{"code":"INTERNAL","status":500,"message":"Boom"}""", 500)
                waitFor("Save")
                press("Save")
                waitUntil(timeoutMillis = 10_000) { sentTo("/groups/g").size == 1 }
                waitFor("Save")
                onNode(name and hasText("Langkawi trip")).assertExists()
                answer("/groups/g", trip("a", "b", "c", name = "Langkawi trip"))
                has(trip("a", "b", "c", name = "Langkawi trip"))
                press("Save")
                waitGone("Save")
                assertEquals(List(2) { """{"name":"Langkawi trip"}""" }, sentTo("/groups/g"))
                // On a phone the chat is under this page.
                if (form == Nadi2FormFactor.DESKTOP) waitFor("Message Langkawi trip")
            }
        }
    }

    @Test
    fun aBotIsTakenOutUntilTwoAreLeft() {
        for (form in Nadi2FormFactor.entries) home().run {
            openSettings(form) {
                waitFor("3 of 10")
                answer("/groups/g", trip("a", "c"))
                has(trip("a", "c"))
                press("Remove Researcher")
                waitFor("2 of 10")
                assertEquals(listOf("""{"botIds":["a","c"],"expectedBotIds":["a","b","c"]}"""), sentTo("/groups/g"))
                assertFalse(shows("Remove Writer"))
                assertFalse(shows("Remove Coach"))
                waitFor("A group needs at least 2 bots.")
            }
        }
    }

    @Test
    fun aBotIsAddedAndTheOpenChatReadsItsBotsAgain() {
        for (form in Nadi2FormFactor.entries) home().run {
            openSettings(form) {
                press("Add bots")
                onNode(hasText("Planner") and isToggleable()).performClick()
                waitFor("4 of 10")
                answer("/groups/g", trip("a", "b", "c", "d"))
                has(trip("a", "b", "c", "d"))
                val before = asked.count { it == "/thread" }
                press("Add")
                waitFor("Remove Planner")
                assertEquals(listOf("""{"botIds":["a","b","c","d"],"expectedBotIds":["a","b","c"]}"""), sentTo("/groups/g"))
                waitUntil(timeoutMillis = 10_000) { asked.count { it == "/thread" } > before }
            }
        }
    }

    @Test
    fun twoChangesAtOnceLoadTheNewBotsAndKeepThePick() = home().run {
        openSettings(Nadi2FormFactor.TOUCH) {
            press("Add bots")
            onNode(hasText("Planner") and isToggleable()).performClick()
            // Somebody took Coach out meanwhile.
            answers["/groups/g"] = { sent -> if (sent.isEmpty()) 200 to trip("a", "b") else 404 to """{"code":"NOT_FOUND","status":404,"message":"Not found"}""" }
            has(trip("a", "b"))
            press("Add")
            waitFor("The bots in this group changed. Try again.")
            onNode(hasText("Planner") and isToggleable()).assertIsOn()
            waitFor("3 of 10")
            answer("/groups/g", trip("a", "b", "d"))
            press("Add")
            waitFor("Remove Planner")
            assertEquals("""{"botIds":["a","b","d"],"expectedBotIds":["a","b"]}""", sentTo("/groups/g").last())
        }
    }

    @Test
    fun aGroupIsDeletedAfterAQuestionAndWithoutANote() {
        for (form in Nadi2FormFactor.entries) home().run {
            openSettings(form) {
                press("Delete group")
                waitFor("Delete Penang trip?")
                assertEquals(emptyList(), sentTo("/groups/g/remove"))
                answer("/groups/g/remove", """{"code":"FORBIDDEN","status":403,"message":"No"}""", 403)
                press("Delete")
                waitUntil(timeoutMillis = 10_000) { sentTo("/groups/g/remove").size == 1 }
                waitFor("Delete Penang trip?")
                answer("/groups/g/remove", """{"ok":true}""")
                has(null)
                press("Delete")
                waitGone("Message Penang trip")
                waitGone("Delete Penang trip?")
                assertFalse(shows("This group was deleted."))
                assertFalse(shows("Group settings"))
                assertTrue(asked.none { it.startsWith("/bots/g") })
            }
        }
    }

    @Test
    fun onlyWhoMayDeleteItCan() {
        home(trip("a", "b", "c", extra = ""","canDelete":false""")).openSettings(Nadi2FormFactor.TOUCH) { assertFalse(shows("Delete group")) }
        home(without = setOf(ServerRoute.REMOVE_GROUP)).openSettings(Nadi2FormFactor.TOUCH) { assertFalse(shows("Delete group")) }
    }

    @Test
    fun aServerThatCannotChangeAGroupShowsItsSettingsToRead() {
        for (form in Nadi2FormFactor.entries) home(without = setOf(ServerRoute.CHANGE_GROUP)).openSettings(form) {
            waitFor("3 of 10")
            waitFor("Researcher")
            onNode(name).assertDoesNotExist()
            assertFalse(shows("Add bots"))
            assertFalse(shows("Remove Writer"))
        }
    }

    @Test
    fun anotherChatShowsItsOwnPanel() = home().openSettings(Nadi2FormFactor.DESKTOP) {
        onAllNodes(hasText("Writer") and hasText("hi Writer") and hasClickAction()).onFirst().performClick()
        waitFor("Message Writer")
        waitGone("Group settings")
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasContentDescription("Bot profile")).fetchSemanticsNodes().isNotEmpty() }
    }
}
