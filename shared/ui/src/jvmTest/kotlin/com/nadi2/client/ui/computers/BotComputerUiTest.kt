package com.nadi2.client.ui.computers

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val ERASABLE = ""","canErase":true"""

/** A bot's computer beside its chat, over the whole window, and as a page on a phone. */
@OptIn(ExperimentalTestApi::class)
internal class BotComputerUiTest : BotComputerTest() {
    @Test
    fun itsButtonOpensItBesideTheChatAndClosesIt() = server().openHome(Nadi2FormFactor.DESKTOP) {
        openPanel()
        waitFor("screen to see")
        assertTrue(shows("Here is the plan"), "the chat stays")
        assertTrue(shows("Save screenshot") && shows("Take control"))
        onNodeWithContentDescription("Bot’s computer").performClick()
        waitGone("Writer’s computer")
    }

    @Test
    fun theFullWindowGoesBackBesideTheChat() = server().openHome(Nadi2FormFactor.DESKTOP) {
        openPanel()
        waitFor("Full window")
        onNodeWithContentDescription("Full window").performClick()
        waitFor("Beside the chat")
        waitFor("screen to see")
        assertFalse(shows("Stop"), "Stop is in the menu there too")
        onNodeWithContentDescription("Beside the chat").performClick()
        waitFor("Full window")
        waitFor("screen to see")
        onNodeWithContentDescription("Close the computer").performClick()
        waitGone("Writer’s computer")
    }

    @Test
    fun aStoppedComputerStartsOnlyWhenAsked() {
        state = "stopped"
        val server = server()
        server.openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("Computer is stopped")
            assertEquals(emptyList(), server.sentTo("$base/start"))
            assertFalse(shows("Save screenshot") || shows("Take control"))
            onNodeWithText("Start").performClick()
            waitFor("screen to see")
            assertEquals(1, server.sentTo("$base/start").size)
        }
    }

    @Test
    fun aStartingComputerSaysSo() {
        state = "booting"
        server().openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("Starting the computer…")
        }
    }

    @Test
    fun controlIsTakenAndHandedBack() {
        val server = server()
        server.openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("Take control")
            onNodeWithText("Take control").performClick()
            waitFor("screen to use")
            assertTrue(shows("You are in control"))
            assertFalse(shows("Skip"))
            onNodeWithText("Hand back control").performClick()
            waitFor("Take control")
            waitFor("screen to see")
            assertContains(server.sentTo("$base/release").single(), "l1")
        }
    }

    @Test
    fun aBotThatAskedGetsAnAnswer() {
        asks = true
        val server = server()
        server.openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("Writer needs you")
            onNodeWithText("Take control").performClick()
            waitFor("I’m done")
            assertTrue(shows("Skip"))
            onNodeWithText("I’m done").performClick()
            waitFor("Take control")
            assertContains(server.sentTo("$base/release").single(), "done")
        }
    }

    @Test
    fun closingItHandsControlBack() {
        val server = server()
        server.openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("Take control")
            onNodeWithText("Take control").performClick()
            waitFor("screen to use")
            onNodeWithContentDescription("Close the computer").performClick()
            waitUntil(timeoutMillis = 10_000) { server.sentTo("$base/release").isNotEmpty() }
        }
    }

    @Test
    fun aNearlyFullDiskCanBeCleanedUpByTheBot() {
        more = ""","diskFullPercent":92"""
        val server = server()
        server.answer("/thread/send", """{"messageId":"m9","runId":"r9"}""")
        server.openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("Computer is 92% full")
            onNodeWithText("Clean up").performClick()
            waitGone("Computer is 92% full")
            assertEquals(1, server.sentTo("$base/disk-warning/dismiss").size)
            assertTrue(server.posted.any { "disk is nearly full" in it.second })
        }
    }

    @Test
    fun restartAndRestoreAskFirst() {
        val server = server()
        server.openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("screen to see")
            for ((choice, title, confirm, path) in listOf(
                listOf("Force restart…", "Force restart the computer?", "Force restart", "$base/restart"),
                listOf("Restore last save…", "Restore the last save?", "Restore", "$base/reset"),
            )) {
                onNodeWithContentDescription("More for this computer").performClick()
                waitFor(choice)
                onNodeWithText(choice).performClick()
                waitFor(title)
                assertEquals(emptyList(), server.sentTo(path))
                onNodeWithText("Cancel").performClick()
                waitGone(title)
                assertEquals(emptyList(), server.sentTo(path))
                onNodeWithContentDescription("More for this computer").performClick()
                waitFor(choice)
                onNodeWithText(choice).performClick()
                waitFor(title)
                onAllNodesWithText(confirm).onLast().performClick()
                waitUntil(timeoutMillis = 10_000) { server.sentTo(path).isNotEmpty() }
                assertContains(server.sentTo(path).single(), "c1")
                waitFor("screen to see")
            }
        }
    }

    private fun ComposeUiTest.askToErase() {
        onNodeWithContentDescription("More for this computer").performClick()
        waitFor("Erase computer…")
        onNodeWithText("Erase computer…").performClick()
        waitFor("Erase the computer?")
    }

    @Test
    fun erasingAsksFirstAndNamesTheComputer() {
        more = ERASABLE
        val server = server()
        server.openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("screen to see")
            askToErase()
            assertTrue(shows("This deletes everything on it for good: files, installed tools and website sign-ins, for every bot that uses it. Its saves are deleted too, so nothing can be restored. Chats, memory and files already sent to you stay."))
            onNodeWithText("Cancel").performClick()
            waitGone("Erase the computer?")
            assertEquals(emptyList(), server.sentTo("$base/erase"))

            val answered = CountDownLatch(1)
            server.answers["$base/erase"] = {
                answered.await(10, TimeUnit.SECONDS)
                200 to status()
            }
            askToErase()
            onNodeWithText("Erase").performClick()
            waitFor("Erasing the computer…")
            assertFalse(shows("More for this computer") || shows("Take control") || shows("Full window"), "nothing can be done with it until that is over")
            answered.countDown()
            waitFor("screen to see")
            assertEquals(listOf("""{"expectedComputerId":"c1"}"""), server.sentTo("$base/erase"))
        }
    }

    @Test
    fun aQuestionAboutAComputerTheBotNoLongerHasGoesAway() {
        more = ERASABLE
        val server = server()
        server.openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("screen to see")
            askToErase()
            server.answers[base] = { 200 to status().replace("\"c1\"", "\"c2\"") }
            waitUntil(timeoutMillis = 20_000) { !shows("Erase the computer?") }
            assertEquals(emptyList(), server.sentTo("$base/erase"))
        }
    }

    @Test
    fun aComputerInUseSaysThatItWasNotErased() {
        more = ERASABLE
        val server = server()
        server.answers["$base/erase"] = { 409 to """{"defined":false,"code":"COMPUTER_BUSY","status":409,"message":"Computer is busy"}""" }
        server.openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("screen to see")
            askToErase()
            onNodeWithText("Erase").performClick()
            waitFor("The computer is in use, so it was not erased.")
            waitFor("screen to see")
        }
    }

    @Test
    fun oneThatStoppedPartWayOffersToEraseAgain() {
        more = ERASABLE
        val server = server()
        server.answers["$base/erase"] = {
            state = "error"
            500 to """{"defined":false,"code":"INTERNAL_SERVER_ERROR","status":500,"message":"Internal server error"}"""
        }
        server.openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("screen to see")
            askToErase()
            onNodeWithText("Erase").performClick()
            waitFor("Could not finish erasing the computer")
            assertFalse(shows("Try again"))
            onNodeWithText("Erase again…").performClick()
            waitFor("Erase the computer?")
            onNodeWithText("Cancel").performClick()
            waitGone("Erase the computer?")
            assertEquals(1, server.sentTo("$base/erase").size, "it asks each time")
            onNodeWithContentDescription("More for this computer").performClick()
            waitFor("Force restart…")
            assertFalse(shows("Restore last save…"), "the saves may be gone")
        }
    }

    @Test
    fun aPhoneErasesFromARowOfItsOwn() {
        more = ERASABLE
        val server = server()
        server.answers["$base/erase"] = { 200 to status() }
        server.openHome(Nadi2FormFactor.TOUCH) {
            onNodeWithText("Bot’s computer").performScrollTo().performClick()
            waitFor("screen to see")
            onNodeWithText("Erase computer").performScrollTo().performClick()
            waitFor("Erase the computer?")
            assertEquals(emptyList(), server.sentTo("$base/erase"))
            onNodeWithText("Erase").performClick()
            waitUntil(timeoutMillis = 10_000) { server.sentTo("$base/erase").size == 1 }
        }
    }

    @Test
    fun eraseShowsOnlyWhereTheServerCanAndLetsThePerson() {
        for ((without, may) in listOf(setOf(ServerRoute.ERASE_COMPUTER) to ERASABLE, emptySet<ServerRoute>() to "", emptySet<ServerRoute>() to ""","canErase":false""")) {
            more = may
            server(without).openHome(Nadi2FormFactor.DESKTOP) {
                openPanel()
                waitFor("screen to see")
                onNodeWithContentDescription("More for this computer").performClick()
                waitFor("Restore last save…")
                assertFalse(shows("Erase computer…"), "$without $may")
            }
        }
    }

    @Test
    fun itsMenuKeepsItAwakeAndStopsIt() {
        val server = server()
        server.openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("screen to see")
            onNodeWithContentDescription("More for this computer").performClick()
            waitFor("Keep awake")
            onNodeWithText("Keep awake").performClick()
            waitFor("4 hours")
            onNodeWithText("4 hours").performClick()
            waitUntil(timeoutMillis = 10_000) { server.sentTo("$base/keep-awake").isNotEmpty() }
            assertContains(server.sentTo("$base/keep-awake").single(), "\"hours\":4")
            waitFor("More for this computer")
            onNodeWithContentDescription("More for this computer").performClick()
            waitFor("Stop")
            onNodeWithText("Stop").performClick()
            waitFor("Computer is stopped")
        }
    }

    @Test
    fun whatTheServerLacksIsHidden() {
        server(setOf(ServerRoute.COMPUTER_STATUS)).openHome(Nadi2FormFactor.DESKTOP) {
            waitForIdle()
            assertFalse(shows("Bot’s computer"))
        }
        server(setOf(ServerRoute.COMPUTER_CONTROL, ServerRoute.COMPUTER_KEEP_AWAKE, ServerRoute.COMPUTER_RESTART, ServerRoute.COMPUTER_RESTORE)).openHome(Nadi2FormFactor.DESKTOP) {
            openPanel()
            waitFor("screen to see")
            assertFalse(shows("Take control"))
            onNodeWithContentDescription("More for this computer").performClick()
            waitFor("Stop")
            assertFalse(shows("Keep awake") || shows("Force restart…") || shows("Restore last save…"))
        }
    }

    @Test
    fun withoutALiveScreenItsPictureShowsAndControlIsNotOffered() {
        // Only the Mac app has a web view; this is any other computer.
        if (screenWebAvailable) return
        val server = server()
        server.answer("$base/preview", """{"image":null}""")
        server.openHome(Nadi2FormFactor.DESKTOP, live = false) {
            openPanel()
            waitFor("Not working now")
            waitUntil(timeoutMillis = 10_000) { "$base/preview" in server.asked }
            assertFalse(shows("Take control"))
            assertTrue("$base/screen" !in server.asked)
        }
    }

    @Test
    fun aPhoneOpensItFromTheProfile() {
        val server = server()
        server.openHome(Nadi2FormFactor.TOUCH) {
            onNodeWithText("Bot’s computer").performScrollTo().performClick()
            waitFor("screen to see")
            onNodeWithText("Force restart").performScrollTo().assertIsEnabled()
            assertTrue(shows("Keep awake") && shows("Stop") && shows("Restore last save"))
            onAllNodesWithText("Take control").onFirst().performScrollTo().performClick()
            waitFor("screen to use")
            for (key in listOf("esc", "tab", "ctrl", "Keyboard", "Left arrow")) assertTrue(shows(key), key)
            onNodeWithText("Hand back control").performClick()
            waitFor("screen to see")
            onNodeWithContentDescription("Back").performClick()
            waitGone("screen to see")
            waitFor("Bot’s computer")
        }
    }

    @Test
    fun theCardOfABotThatNeedsThePersonOpensItsComputer() {
        val server = server()
        server.asksInChat()
        server.openHome(Nadi2FormFactor.DESKTOP) {
            waitFor("Take control")
            onNodeWithText("Take control").performClick()
            waitFor("screen to use")
            assertEquals(1, server.sentTo("$base/takeover").size)
        }
    }
}
