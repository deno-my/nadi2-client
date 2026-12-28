package com.nadi2.client.ui.offline

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.data.offline.MemoryOfflineDisk
import com.nadi2.client.data.phone.Arrival
import com.nadi2.client.data.phone.Arrivals
import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.phone.LocalPhoneSystem
import com.nadi2.client.ui.phone.PhoneSystem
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
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The whole app with what the device keeps: read without the server, and the switch and Clear in Settings. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class OfflineCacheUiTest {
    private val yesterday = (Clock.System.now() - 1.days).toString()
    private val disk = MemoryOfflineDisk { Clock.System.now().toEpochMilliseconds() }
    private val home = FakeHome().apply {
        answer("/spaces", FakeHome.spaces(bots = listOf(FakeHome.bot("a", "Writer").replace("2026-12-24T01:00:00Z", yesterday))))
        answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"}""").replace(Regex("2026-12-24T[0-9:.]+Z"), yesterday))
        answer("/me", """{"ticketBoardEnabled":false,"userId":"u","email":"aina@example.com","name":"Aina Rahman","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"","avatarStyle":"robot","billingEnabled":false}""")
    }

    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun keptChat() = "Here is the plan" in disk.text()

    private fun fill() = home.open(Nadi2FormFactor.DESKTOP, offlineDisk = disk) { waitUntil(timeoutMillis = 10_000) { keptChat() && "Writer" in disk.text() } }

    @Test
    fun withoutTheServerTheListAndTheChatShowAndSayIt() {
        fill()
        home.up = false
        for (form in Nadi2FormFactor.entries) home.open(form, chat = null, offlineDisk = disk) {
            onNodeWithText("Writer").performClick()
            waitFor("Here is the plan")
            waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Can’t reach Nadi Bot.", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(shows("Here is the plan"))
            assertTrue(onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty(), "one can still write")
        }
    }

    @Test
    fun settingsClearsAndSwitchesOff() {
        fill()
        home.answer("/spaces", FakeHome.spaces(bots = emptyList()))
        home.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Offline cache", destination = Destination.SETTINGS, offlineDisk = disk) {
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("on this device", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Clear kept chats and files").performScrollTo().performClick()
            waitFor("Clear kept chats and files?")
            onNodeWithText("Clear").performClick()
            waitGone("Clear kept chats and files?")
            waitUntil(timeoutMillis = 5_000) { !keptChat() }
            assertTrue(disk.paths.any { it.endsWith("account.json") }, "it goes on keeping")

            val row = onNodeWithText("Keep chats on this device").performScrollTo().fetchSemanticsNode().boundsInRoot.center.y
            onNode(isToggleable() and SemanticsMatcher("beside the words") { row in it.boundsInRoot.top..it.boundsInRoot.bottom }).performClick()
            waitUntil(timeoutMillis = 5_000) { disk.paths.isEmpty() }
            waitGone("Clear kept chats and files")
        }
    }

    @Test
    fun signingOutDeletesIt() {
        fill()
        home.open(Nadi2FormFactor.TOUCH, chat = null, offlineDisk = disk) {
            runBlocking { home.session.signOut() }
            waitForIdle()
            assertEquals(listOf("store.json"), disk.paths)
        }
    }

    /** The list the device keeps may be older than the bot that something was shared to. */
    @Test
    fun whatIsSharedToANewBotWaitsForTheServersList() {
        fill()
        home.answer("/spaces", FakeHome.spaces(bots = listOf(FakeHome.bot("a", "Writer"), FakeHome.bot("n", "Newest"))))
        home.up = false
        val arrivals = Arrivals()
        var discarded = false
        arrivals.add(Arrival("n", "home", "Look at these", listOf(AttachmentFile("a.png", "image/png", BytesUploadBody(byteArrayOf(1)), discard = { discarded = true }))))
        home.open(Nadi2FormFactor.TOUCH, chat = null, offlineDisk = disk, around = { CompositionLocalProvider(LocalPhoneSystem provides PhoneSystem(arrivals = arrivals), it) }) {
            waitUntil(timeoutMillis = 15_000) { onAllNodes(hasText("Can’t reach Nadi Bot.", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(1, arrivals.waiting.value.size)
            assertFalse(discarded)
            home.up = true
            waitUntil(timeoutMillis = 30_000) { onAllNodes(hasText("Look at these", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(emptyList(), arrivals.waiting.value)
        }
    }

    @Test
    fun whereNothingIsKeptSettingsSaysNothingOfIt() = home.open(Nadi2FormFactor.DESKTOP, chat = null, shown = "Preferences", destination = Destination.SETTINGS) {
        assertFalse(shows("Offline cache"))
    }
}
