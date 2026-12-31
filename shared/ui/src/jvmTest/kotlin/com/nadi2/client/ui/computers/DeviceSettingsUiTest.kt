package com.nadi2.client.ui.computers

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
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
import com.nadi2.client.ui.spaces.openSection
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

    private fun FakeHome.openSettings(form: Nadi2FormFactor, test: ComposeUiTest.() -> Unit) = open(form, chat = null, shown = "Your computers", destination = Destination.SETTINGS) {
        openSection("Your computers")
        test()
    }

    /** The hosted ones are the Space's. */
    private fun FakeHome.openCloud(form: Nadi2FormFactor, test: ComposeUiTest.() -> Unit) = open(form, chat = null, shown = "Space settings", destination = Destination.SPACE_SETTINGS) {
        openSection("Computers")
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
        assertTrue(shows("Old Mac mini"))
        assertFalse(shows("Cloud computers") || shows("Team Computer"))
    }

    @Test
    fun theHostedComputersAreTheSpaces() {
        server().openCloud(Nadi2FormFactor.DESKTOP) {
            waitFor("Team Computer")
            assertTrue(shows("Cloud computers") && shows("Running, 18 GB saved. Used by 1 bot"))
            assertFalse(shows("Studio MacBook Pro"))
        }
        server().apply { answer("/spaces/home/computers", "[]") }.openCloud(Nadi2FormFactor.TOUCH) { waitFor("No cloud computers yet") }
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
    fun aPhoneHasAPageForEach() {
        server().openSettings(Nadi2FormFactor.TOUCH) {
            waitFor("Studio MacBook Pro")
            onNodeWithText("Studio MacBook Pro").performScrollTo().performClick()
            waitFor("Default for bots")
            waitFor("Researcher")
            assertTrue(shows("Remove this computer"))
        }
        server().openCloud(Nadi2FormFactor.TOUCH) {
            waitFor("Team Computer")
            onNodeWithText("Team Computer").performScrollTo().performClick()
            waitFor("2 CPU, 4 GB")
            assertTrue(shows("Delete all data…"))
            onAllNodes(hasContentDescription("Back") and hasClickAction()).onLast().performClick()
            waitFor("Cloud computers")
        }
    }

    @Test
    fun aHostedComputerChangesAfterAQuestion() {
        val server = server()
        server.openCloud(Nadi2FormFactor.DESKTOP) {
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

    private fun pricing(promo: Boolean, end: String = "2027-02-01T16:00:00.000Z", sizes: String = """"s":{"listMicros":200000,"effectiveMicros":100000},"m":{"listMicros":400000,"effectiveMicros":200000}""") =
        """{"serverNow":"2026-12-27T00:00:00.000Z","promoEndsAt":"$end","promoActive":$promo,"lastPromoDay":"2027-02-01","sizes":{$sizes}}"""

    private fun FakeHome.price(pricing: String) {
        val now = answers.getValue("/spaces/home/computers")("").second
        answer("/spaces/home/computers", now.replace(Regex(""""pricing":.*,"enabledSizes""""), """"pricing":$pricing,"enabledSizes""""))
    }

    private fun ComposeUiTest.openSizes(form: Nadi2FormFactor) {
        if (form == Nadi2FormFactor.DESKTOP) {
            waitFor("More for Team Computer")
            onNodeWithContentDescription("More for Team Computer").performScrollTo().performClick()
        } else {
            waitFor("Team Computer")
            onNodeWithText("Team Computer").performScrollTo().performClick()
        }
        waitFor("Change size…")
        onNodeWithText("Change size…").performClick()
        waitFor("Save for next start")
    }

    /** What a screen reader says of each size. */
    private fun ComposeUiTest.sizes(): List<List<String>> =
        onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).fetchSemanticsNodes().map { node -> node.config[SemanticsProperties.Text].map { it.text } }

    @Test
    fun eachSizeSaysItsPriceAndWhichOneIsOld() {
        for (form in listOf(Nadi2FormFactor.DESKTOP, Nadi2FormFactor.TOUCH)) server().apply { price(pricing(promo = true)) }.openCloud(form) {
            openSizes(form)
            assertEquals(
                listOf(
                    listOf("2 CPU, 4 GB", "Was $0.20 an hour, now $0.10 an hour"),
                    listOf("4 CPU, 8 GB", "Was $0.40 an hour, now $0.20 an hour"),
                    // The server gave no price for it.
                    listOf("8 CPU, 16 GB"),
                ),
                sizes(),
            )
            onNode(hasText("Limited time promo, 50% off until", substring = true)).assertExists()
            onNodeWithText("8 CPU, 16 GB").performClick()
            onNodeWithText("Save for next start").assertIsEnabled()
        }
    }

    @Test
    fun withoutAPromotionOnlyTheUsualPriceShows() = server().apply { price(pricing(promo = false)) }.openCloud(Nadi2FormFactor.DESKTOP) {
        openSizes(Nadi2FormFactor.DESKTOP)
        assertEquals(listOf(listOf("2 CPU, 4 GB", "$0.20 an hour"), listOf("4 CPU, 8 GB", "$0.40 an hour"), listOf("8 CPU, 16 GB")), sizes())
        onAllNodes(hasText("promo", substring = true)).assertCountEquals(0)
    }

    @Test
    fun withoutPricesTheSizesStillChange() {
        val server = server()
        server.openCloud(Nadi2FormFactor.DESKTOP) {
            openSizes(Nadi2FormFactor.DESKTOP)
            assertEquals(listOf(listOf("2 CPU, 4 GB"), listOf("4 CPU, 8 GB"), listOf("8 CPU, 16 GB")), sizes())
            onAllNodes(hasText("$", substring = true)).assertCountEquals(0)
            onNodeWithText("4 CPU, 8 GB").performClick()
            onNodeWithText("Shut down and resize now").performClick()
            waitUntil(timeoutMillis = 10_000) { server.sentTo("/spaces/home/computers/t1/resize") == listOf("""{"size":"m"}""") }
        }
    }

    @Test
    fun thePricesAreReadAgainWhenTheSizesOpen() {
        val server = server().apply { price(pricing(promo = true)) }
        server.openCloud(Nadi2FormFactor.DESKTOP) {
            waitFor("More for Team Computer")
            server.price(pricing(promo = false))
            openSizes(Nadi2FormFactor.DESKTOP)
            waitUntil(timeoutMillis = 10_000) { sizes().first().last() == "$0.20 an hour" }
        }
    }

    @Test
    fun thePromotionEndsWhileTheSizesAreOpen() {
        // It has just ended by the server's clock.
        val server = server().apply { price(pricing(promo = true, end = "2026-12-27T00:00:00.000Z")) }
        server.openCloud(Nadi2FormFactor.DESKTOP) {
            openSizes(Nadi2FormFactor.DESKTOP)
            val read = server.asked.count { it == "/spaces/home/computers" }
            server.price(pricing(promo = false))
            waitUntil(timeoutMillis = 10_000) { sizes().first().last() == "$0.20 an hour" }
            assertTrue(server.asked.count { it == "/spaces/home/computers" } > read)
        }
    }

    @Test
    fun whatTheServerLacksIsHidden() {
        server(setOf(ServerRoute.DEVICE_BOT_ACCESS, ServerRoute.CLOUD_COMPUTERS)).openSettings(Nadi2FormFactor.DESKTOP) {
            waitFor("Studio MacBook Pro")
            assertFalse(shows("Bot access") || shows("Cloud computers"))
        }
        server(setOf(ServerRoute.PAIRED_DEVICES)).open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Appearance and language", destination = Destination.SETTINGS) {
            waitForIdle()
            assertFalse(shows("Your computers"))
        }
        server(setOf(ServerRoute.CLOUD_COMPUTERS, ServerRoute.COMPUTER_SIZE)).open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Space settings", destination = Destination.SPACE_SETTINGS) {
            waitForIdle()
            assertFalse(shows("Computers"))
        }
    }
}
