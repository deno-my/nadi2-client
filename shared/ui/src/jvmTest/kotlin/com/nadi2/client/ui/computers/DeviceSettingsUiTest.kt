package com.nadi2.client.ui.computers

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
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

/** Settings, Computers: the person's devices, which bots may use each, and the hosted computers. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class DeviceSettingsUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val modes = linkedMapOf("a" to "allow", "b" to "never")

    private fun server(without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        var devices = listOf("d1", "d2")
        answers["/devices"] = {
            val all = mapOf(
                "d1" to """{"deviceId":"d1","name":"Studio MacBook Pro","platform":"darwin","connected":true,"preferred":true}""",
                "d2" to """{"deviceId":"d2","name":"Old Mac mini","platform":"darwin","connected":false}""",
            )
            200 to """{"devices":[${devices.joinToString(",") { all.getValue(it) }}],"phones":[],"browsers":[]}"""
        }
        answers["/devices/d2/remove"] = {
            devices = listOf("d1")
            200 to """{"ok":true}"""
        }
        for (id in listOf("d1", "d2")) answers["/devices/$id/bots"] = { body ->
            val chosen = Regex("\"(botId|mode)\":\"(\\w+)\"").findAll(body).associate { it.groupValues[1] to it.groupValues[2] }
            if (chosen.isEmpty()) 200 to modes.entries.joinToString(",", """{"bots":[""", "]}") { (bot, mode) -> """{"botId":"$bot","name":"${if (bot == "a") "Writer" else "Researcher"}","color":"#2A92FE","spaceId":"home","spaceName":"Home","mode":"$mode"}""" }
            else {
                modes[chosen.getValue("botId")] = chosen.getValue("mode")
                200 to """{"mode":"${chosen["mode"]}"}"""
            }
        }
        answer(
            "/spaces/home/computers",
            """[{"computerId":"t1","scope":"team","unused":false,"kind":"k","name":null,"state":"running","configuredSize":"s","startedSize":"s","hasMachine":true,"savedBytes":19327352832,"savedAt":null,"lastActiveAt":null,"bots":[{"id":"a","name":"Writer"}],"busyBotName":null,"canManage":true,"pricing":{},"enabledSizes":["s","m","l"]}]""",
        )
        for (action in listOf("resize", "reset", "delete-data")) answer("/spaces/home/computers/t1/$action", """{"ok":true}""")
    }

    private fun FakeHome.openSettings(form: Nadi2FormFactor, test: ComposeUiTest.() -> Unit) = open(form, chat = null, shown = "Computers", destination = Destination.SETTINGS) {
        onAllNodesWithText("Computers").onFirst().performClick()
        test()
    }

    private fun ComposeUiTest.choose(from: String, to: String) {
        onAllNodesWithText(from).onFirst().performScrollTo().performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText(to).fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithText(to).onLast().performClick()
        waitForIdle()
    }

    @Test
    fun theListsShowWhatThereIs() = server().openSettings(Nadi2FormFactor.DESKTOP) {
        waitFor("Studio MacBook Pro")
        waitFor("Online, default for bots. 1 bot allowed, 1 never")
        assertTrue(shows("Old Mac mini") && shows("Cloud computers") && shows("Team Computer"))
        assertTrue(shows("Running, 18 GB saved. Used by 1 bot"))
    }

    @Test
    fun accessChangesOnlyOnSave() {
        val server = server()
        server.openSettings(Nadi2FormFactor.DESKTOP) {
            waitFor("Studio MacBook Pro")
            onAllNodesWithText("Bot access").onFirst().performScrollTo().performClick()
            waitFor("Researcher")
            onNodeWithText("Save").assertIsNotEnabled()
            choose("Always allow", "Always ask")
            waitFor("Not saved yet")
            assertEquals(emptyList(), server.sentTo("/devices/d1/bots").filter { it.isNotEmpty() })
            onNodeWithText("Save").assertIsEnabled().performClick()
            waitGone("Not saved yet")
            val sent = server.sentTo("/devices/d1/bots").filter { it.isNotEmpty() }.single()
            assertContains(sent, "\"botId\":\"a\"")
            assertContains(sent, "\"mode\":\"ask\"")
        }
    }

    @Test
    fun leavingWithoutSavingAsksFirst() {
        val server = server()
        server.openSettings(Nadi2FormFactor.DESKTOP) {
            waitFor("Studio MacBook Pro")
            onAllNodesWithText("Bot access").onFirst().performScrollTo().performClick()
            waitFor("Researcher")
            choose("Always allow", "Never allow")
            waitFor("Not saved yet")
            onNodeWithContentDescription("Back").performClick()
            waitFor("Leave without saving?")
            onNodeWithText("Leave").performClick()
            waitFor("Your computers")
            assertEquals("allow", modes["a"])
        }
    }

    @Test
    fun aDeviceIsRemovedAfterAQuestion() {
        val server = server()
        server.openSettings(Nadi2FormFactor.DESKTOP) {
            waitFor("Old Mac mini")
            onNodeWithContentDescription("More for Old Mac mini").performScrollTo().performClick()
            waitFor("Remove…")
            onNodeWithText("Remove…").performClick()
            waitFor("Remove Old Mac mini?")
            assertEquals(emptyList(), server.sentTo("/devices/d2/remove"))
            onNodeWithText("Remove").performClick()
            waitGone("Old Mac mini")
            assertEquals(1, server.sentTo("/devices/d2/remove").size)
        }
    }

    @Test
    fun aPhoneHasAPageForEach() = server().openSettings(Nadi2FormFactor.TOUCH) {
        waitFor("Studio MacBook Pro")
        onNodeWithText("Studio MacBook Pro").performScrollTo().performClick()
        waitFor("Default for bots")
        waitFor("Researcher")
        assertTrue(shows("Remove this computer"))
        onAllNodes(hasContentDescription("Back") and hasClickAction()).onLast().performClick()
        waitFor("Cloud computers")
        onNodeWithText("Team Computer").performScrollTo().performClick()
        waitFor("2 CPU, 4 GB")
        assertTrue(shows("Delete all data…"))
    }

    @Test
    fun aHostedComputerChangesAfterAQuestion() {
        val server = server()
        server.openSettings(Nadi2FormFactor.DESKTOP) {
            for ((choice, title, confirm, path) in listOf(
                listOf("Reset computer…", "Reset Team Computer?", "Reset", "reset"),
                listOf("Delete all data…", "Delete all data of Team Computer?", "Delete all data", "delete-data"),
            )) {
                waitFor("More for Team Computer")
                onNodeWithContentDescription("More for Team Computer").performScrollTo().performClick()
                waitFor(choice)
                onNodeWithText(choice).performClick()
                waitFor(title)
                assertEquals(emptyList(), server.sentTo("/spaces/home/computers/t1/$path"))
                onNode(hasText(confirm) and hasClickAction()).performClick()
                waitUntil(timeoutMillis = 10_000) { server.sentTo("/spaces/home/computers/t1/$path").size == 1 }
            }
            waitFor("More for Team Computer")
            onNodeWithContentDescription("More for Team Computer").performScrollTo().performClick()
            waitFor("Change size…")
            onNodeWithText("Change size…").performClick()
            waitFor("Save for next start")
            onNodeWithText("Save for next start").assertIsNotEnabled()
            assertTrue(shows("Shut down and resize now"))
        }
    }

    @Test
    fun whatTheServerLacksIsHidden() {
        server(setOf(ServerRoute.DEVICE_BOT_ACCESS, ServerRoute.CLOUD_COMPUTERS)).openSettings(Nadi2FormFactor.DESKTOP) {
            waitFor("Studio MacBook Pro")
            assertFalse(shows("Bot access") || shows("Cloud computers"))
        }
        server(setOf(ServerRoute.PAIRED_DEVICES)).openSettings(Nadi2FormFactor.DESKTOP) {
            waitFor("Cloud computers")
            assertFalse(shows("Your computers"))
        }
        server(setOf(ServerRoute.PAIRED_DEVICES, ServerRoute.CLOUD_COMPUTERS)).open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Appearance", destination = Destination.SETTINGS) {
            waitForIdle()
            assertFalse(shows("Computers"))
        }
    }
}
