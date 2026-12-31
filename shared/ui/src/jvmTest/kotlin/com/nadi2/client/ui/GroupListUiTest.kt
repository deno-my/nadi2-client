package com.nadi2.client.ui

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import com.nadi2.client.ui.FakeHome.Companion.bot
import com.nadi2.client.ui.FakeHome.Companion.group
import com.nadi2.client.ui.FakeHome.Companion.spaces
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.nadi2Colors
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Groups in the chat list, and an open one that goes away, in the whole app. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class GroupListUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val bots = listOf(bot("a", "Writer"), bot("b", "Researcher"), bot("c", "Coach"))
    private fun trip(extra: String = "") = group("g", "Penang trip", "a" to "Writer", "b" to "Researcher", "c" to "Coach", extra = extra)
    private fun home(extra: String = "") = FakeHome().apply { answer("/spaces", spaces(bots, groups = listOf(trip(extra)))) }

    private fun ComposeUiTest.openTrip() {
        waitFor("Penang trip")
        onAllNodes(hasText("Penang trip") and hasClickAction()).onFirst().performClick()
        waitFor("Message Penang trip")
        waitFor("Here is the plan")
    }

    @Test
    fun aGroupAtWorkSaysSoInTheList() {
        for (form in Nadi2FormFactor.entries) {
            home(""","threadStatus":"running"""").open(form, chat = null) {
                waitUntil { onAllNodes(hasText("Penang trip") and hasText("Working…")).fetchSemanticsNodes().size == 1 }
                assertFalse(shows("hi Penang trip"))
                assertTrue(hasGreenDot(form), "$form")
            }
            // A server that does not say: its last message, and no guess.
            home().open(form, chat = null) {
                waitFor("hi Penang trip")
                assertFalse(shows("Working…"))
                assertFalse(hasGreenDot(form), "$form")
            }
        }
    }

    /** The row of the group has the colour of the dot of a bot at work, which none of its bots has. */
    private fun ComposeUiTest.hasGreenDot(form: Nadi2FormFactor): Boolean {
        val dot = nadi2Colors(dark = false, form).workingDot.toArgb()
        val row = onAllNodes(hasText("Penang trip") and hasClickAction()).onFirst().captureToImage().toPixelMap()
        return (0 until row.width).any { x -> (0 until row.height).any { y -> row[x, y].toArgb() == dot } }
    }

    @Test
    fun aSnoozedGroupLeavesTheChats() = home(""","snoozedUntil":"2999-01-01T00:00:00Z"""").open(Nadi2FormFactor.DESKTOP, chat = null) {
        waitFor("Snoozed")
        assertFalse(shows("Penang trip"))
        onAllNodes(hasText("Snoozed")).onFirst().performClick()
        waitFor("Penang trip")
    }

    @Test
    fun anOpenGroupDeletedElsewhereClosesAndSaysSo() {
        for (form in Nadi2FormFactor.entries) home().run {
            open(form, chat = null) {
                openTrip()
                answer("/spaces", spaces(bots))
                tell("roster")
                waitFor("This group was deleted.")
                waitGone("Message Penang trip")
            }
        }
    }

    @Test
    fun anOpenGroupWithTooFewBotsLeftSaysThat() = home().run {
        open(Nadi2FormFactor.TOUCH, chat = null) {
            openTrip()
            answer("/spaces", spaces(bots.take(1)))
            tell("roster")
            waitFor("This group closed. It has fewer than 2 bots left.")
            waitGone("Message Penang trip")
        }
    }

    @Test
    fun aListThatCannotBeReadClosesNothing() = home().run {
        open(Nadi2FormFactor.DESKTOP, chat = null) {
            openTrip()
            val before = listAsked
            answer("/spaces", """{"code":"INTERNAL","status":500,"message":"Boom"}""", 500)
            tell("roster")
            waitUntil(timeoutMillis = 10_000) { listAsked > before }
            waitForIdle()
            assertFalse(shows("This group was deleted."))
            waitFor("Message Penang trip")
        }
    }
}
