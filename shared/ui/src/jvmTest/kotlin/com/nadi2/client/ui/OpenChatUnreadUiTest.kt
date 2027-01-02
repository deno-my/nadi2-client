package com.nadi2.client.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.notify.ChatAlert
import com.nadi2.client.data.notify.SystemNotifier
import com.nadi2.client.ui.spaces.saidOfEachSpace
import com.nadi2.client.ui.spaces.spaceSwitcher
import com.nadi2.client.ui.theme.Nadi2FormFactor
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The unread counts while a chat is open: the list loads again after a reply, before the chat is marked read. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
internal class OpenChatUnreadUiTest {
    @BeforeTest
    fun main() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun noMain() = Dispatchers.resetMain()

    /** The bots with something new, as the server has it. */
    private val unread = ConcurrentHashMap.newKeySet<String>()

    /** Holds back the server's work on a chat marked read, which leaves it unread until then. */
    @Volatile
    private var reading = CountDownLatch(0)

    private val front = MutableStateFlow(true)

    /** Every number the app's icon had. */
    private val badges = CopyOnWriteArrayList<Int>()
    private val notifications = AppNotifications(front, object : SystemNotifier {
        override fun show(alert: ChatAlert, sound: Boolean) = Unit
        override fun badge(unread: Int) { badges += unread }
    })

    private val server = FakeHome().apply {
        fun bots(vararg bots: Pair<String, String>) = bots.joinToString(",") { (id, name) -> FakeHome.bot(id, name).replace("\"unread\":false", "\"unread\":${id in unread}") }
        fun space(id: String, name: String, bots: String) =
            """{"id":"$id","name":"$name","isDefault":${id == "home"},"hasContent":true,"hasGuests":false,"groups":[],"externalConversations":[],"botSections":[],"bots":[$bots]}"""
        answers["/spaces"] = {
            200 to """{"current":{"id":"home","name":"Home","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[${space("home", "Home", bots("a" to "Writer", "b" to "Researcher"))},${space("work", "Work", bots("c" to "Planner"))}]}"""
        }
        fun named(body: String) = body.substringAfter("\"botId\":\"").substringBefore('"')
        answers["/thread/read"] = {
            reading.await(10, TimeUnit.SECONDS)
            unread -= named(it)
            200 to """{"ok":true,"unreadAfterSeq":null}"""
        }
        answers["/thread/unread"] = {
            unread += named(it)
            200 to """{"ok":true}"""
        }
    }

    private val reads get() = server.sentTo("/thread/read").count { "\"a\"" in it }

    private fun home(form: Nadi2FormFactor, test: ComposeUiTest.() -> Unit) {
        unread.clear()
        badges.clear()
        front.value = true
        server.open(form, notifications = notifications) {
            waitUntil("the chat is followed", 10_000) { server.followed && reads > 0 }
            waitForIdle()
            test()
        }
    }

    /** The bot of the open chat replies and the list loads again, all before the chat is marked read. [other] gets news as well, which tells when the list has loaded. */
    private fun ComposeUiTest.reply(count: Int, other: String = "c") {
        reading = CountDownLatch(1)
        unread += listOf("a", other)
        server.reply("m2", 6, "It is ready")
        waitFor("It is ready")
        server.tell("roster")
        val before = badges.last()
        waitUntil("the list has loaded", 10_000) { badges.last() != before }
        assertEquals(count, badges.last(), "the icon's numbers were $badges")
        waitForIdle()
    }

    private fun ComposeUiTest.wasRead() {
        reading.countDown()
        waitUntil("the chat is marked read", 10_000) { "a" !in unread }
        server.tell("roster")
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
    }

    @Test
    fun aReplyInTheOpenChatDoesNotCount() {
        for (form in Nadi2FormFactor.entries) home(form) {
            reply(count = 1)
            if (form == Nadi2FormFactor.DESKTOP) {
                assertEquals(listOf("Home", "Work, 1 unread"), saidOfEachSpace())
            } else {
                waitFor("Back, 1 unread in other Spaces")
            }
            wasRead()
            assertEquals(listOf(0, 1), badges.distinct(), "$form")
        }
    }

    @Test
    fun aReplyCountsWhileTheAppIsNotInFront() = home(Nadi2FormFactor.DESKTOP) {
        front.value = false
        waitForIdle()
        reply(count = 2)
        waitUntil("Home has one unread", 10_000) { "Home, 1 unread" in saidOfEachSpace() }
        front.value = true
        waitUntil("only the other chat counts", 10_000) { badges.last() == 1 }
        waitForIdle()
        assertEquals(listOf("Home", "Work, 1 unread"), saidOfEachSpace())
    }

    @Test
    fun aReplyStaysUnreadUntilTheAppIsInFrontAgain() {
        for (form in Nadi2FormFactor.entries) home(form) {
            val before = reads
            front.value = false
            waitForIdle()
            reply(count = 2)
            reading.countDown()
            mainClock.advanceTimeBy(5_000)
            waitForIdle()
            assertEquals(before, reads, "$form: marked read with nobody there")
            assertEquals(2, badges.last())
            front.value = true
            waitForIdle()
            mainClock.advanceTimeBy(1_000)
            waitUntil("it is read", 10_000) { "a" !in unread && badges.last() == 1 }
            assertEquals(before + 1, reads)
        }
    }

    @Test
    fun aChatOpenedWhileTheAppIsNotInFrontIsReadOnceItIs() {
        unread += "a"
        front.value = false
        server.open(Nadi2FormFactor.DESKTOP, notifications = notifications) {
            waitUntil("the chat is followed", 10_000) { server.followed }
            mainClock.advanceTimeBy(5_000)
            waitForIdle()
            assertEquals(0, reads)
            waitUntil("Home has one unread", 10_000) { "Home, 1 unread" in saidOfEachSpace() }
            front.value = true
            waitForIdle()
            mainClock.advanceTimeBy(1_000)
            waitUntil("it is read", 10_000) { "a" !in unread && badges.last() == 0 }
            assertEquals(1, reads)
        }
    }

    @Test
    fun theOpenChatMarkedAsUnreadStaysUnreadUntilItIsOpenedAgain() = home(Nadi2FormFactor.DESKTOP) {
        val before = reads
        onAllNodesWithText("hi Writer").onFirst().performMouseInput { rightClick() }
        onNodeWithText("Mark as unread").performClick()
        waitUntil("Home has one unread", 10_000) { "Home, 1 unread" in saidOfEachSpace() }
        waitUntil("the server has it", 10_000) { "a" in unread }
        reply(count = 2)
        mainClock.advanceTimeBy(2_000)
        waitForIdle()
        assertEquals(before, reads, "the reply marked it read")
        assertEquals(2, badges.last())
        reading.countDown()
        onAllNodesWithText("hi Writer").onFirst().performClick()
        waitUntil("it is read", 10_000) { "a" !in unread && badges.last() == 1 }
        assertEquals(before + 1, reads)
    }

    @Test
    fun goingToAnotherChatRightAfterAReplyShowsNothingUnread() = home(Nadi2FormFactor.DESKTOP) {
        reply(count = 1)
        onAllNodesWithText("hi Researcher").onFirst().performClick()
        waitForIdle()
        wasRead()
        assertEquals(listOf(0, 1), badges.distinct())
        assertEquals(listOf("Home", "Work, 1 unread"), saidOfEachSpace())
    }

    @Test
    fun closingTheChatRightAfterAReplyShowsNothingUnread() = home(Nadi2FormFactor.TOUCH) {
        reply(count = 1)
        onNodeWithContentDescription("Back, 1 unread in other Spaces").performClick()
        waitFor("Home, opens the Spaces menu, 1 unread in other Spaces")
        onNode(spaceSwitcher).performClick()
        waitFor("Work, 1 unread")
        assertFalse(shows("Home, 1 unread"))
        wasRead()
        assertEquals(listOf(0, 1), badges.distinct())
        assertFalse(shows("Home, 1 unread"))
    }
}
