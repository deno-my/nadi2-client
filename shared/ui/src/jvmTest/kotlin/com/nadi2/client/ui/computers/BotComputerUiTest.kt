package com.nadi2.client.ui.computers

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import com.nadi2.client.data.computers.ScreenPageState
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** A bot's computer beside its chat, over the whole window, and as a page on a phone. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class BotComputerUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val base = "/bots/a/computer"

    /** How the made-up computer stands. */
    private var state = "running"
    private var held = false
    private var asks = false
    private var more = ""

    private fun status() =
        """{"botId":"a","computerId":"c1","mode":"dedicated","kind":"k","state":"$state","controlHolder":"${if (held) "user" else "bot"}","controlBotId":null,"takeoverRequested":$asks,"screenAvailable":${state == "running"},"screenWidth":1280,"screenHeight":800,"homeRevision":null,"busyBotName":null,"canUpdate":false,"terminalAvailable":true,"awakeUntil":null$more}"""

    private fun server(without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        fun on(action: String, change: (String) -> Unit = {}) {
            answers["$base$action"] = { body ->
                change(body)
                200 to status()
            }
        }
        // The bot's profile, which has the way in on a phone.
        answer(
            "/bots/a",
            """{"id":"a","spaceId":"home","name":"Writer","title":"","description":"","instructions":"","color":"#2A92FE","pinned":false,"sectionId":null,"archivedAt":null,"unread":false,
                "parentBotId":null,"memoryScope":null,"threadId":"t","preview":"","status":"idle","updatedAt":"2026-12-10T08:15:00Z","createdAt":"2026-12-01T08:15:00Z","voiceId":null,"computerMode":"dedicated","canEdit":true,"autoSpeak":false,"notifyOnFinish":true,
                "modelProvider":null,"modelId":null,"thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false}""",
        )
        on("")
        on("/start") { state = "running" }
        on("/stop") { state = "stopped" }
        on("/keep-awake")
        on("/restart")
        on("/reset")
        answer("$base/heartbeat", OK)
        answers["$base/screen"] = { body -> 200 to """{"url":"https://example.test/novnc/session/${if ("\"viewOnly\":false" in body) "control" else "view"}/1.sealed/vnc.html"}""" }
        answers["$base/takeover"] = {
            held = true
            200 to """{"leaseId":"l1","expiresAt":"2099-01-01T00:00:00.000Z"}"""
        }
        answers["$base/release"] = {
            held = false
            asks = false
            200 to OK
        }
        answers["$base/disk-warning/dismiss"] = {
            more = ""
            200 to OK
        }
    }

    private fun FakeHome.openHome(form: Nadi2FormFactor, live: Boolean = true, test: ComposeUiTest.() -> Unit) = open(
        form,
        start = HomeStart(chatWithBot = "a", profileOfBot = if (form == Nadi2FormFactor.TOUCH) "a" else null),
        shown = if (form == Nadi2FormFactor.TOUCH) "Bot’s computer" else "Here is the plan",
        around = { content ->
            if (!live) content() else CompositionLocalProvider(
                LocalScreenDrawing provides { frame, modifier ->
                    LaunchedEffect(frame) { frame.onSay(ScreenPageState.CONNECTED) }
                    Box(modifier) { Text(if (frame.control) "screen to use" else "screen to see") }
                },
                content = content,
            )
        },
        test = test,
    )

    private fun ComposeUiTest.openPanel() {
        waitFor("Bot’s computer")
        onNodeWithContentDescription("Bot’s computer").performClick()
        waitFor("Writer’s computer")
    }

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
        assertTrue(shows("Stop"), "Stop has its own button there")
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
        asks = true
        val server = server()
        server.answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"},{"kind":"computer","text":"Sign in, please.","state":"Needs you"}""").replace("\"activeRuns\":[]", """"activeRuns":[{"id":"r","botId":"a","userId":"me","threadId":"t","taskId":"k","status":"waiting_takeover","trigger":"user","createdAt":"2026-12-24T01:10:00.000Z"}]"""))
        server.openHome(Nadi2FormFactor.DESKTOP) {
            waitFor("Take control")
            onNodeWithText("Take control").performClick()
            waitFor("screen to use")
            assertEquals(1, server.sentTo("$base/takeover").size)
        }
    }

    private companion object {
        const val OK = """{"ok":true}"""
    }
}
