package com.nadi2.client.data.phone

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class WorkCardsTest {
    private val routes = setOf(ServerRoute.FOLLOW_WORK, ServerRoute.START_WORK_CARDS)
    private val server = PhoneServer().apply {
        answers["/notifications/work-activity"] = { """{"following":true}""" }
        answers["/notifications/work-activity/starts"] = { """{"ok":true}""" }
        answers["/notifications/work-activity/starts/remove"] = { """{"ok":true}""" }
    }
    private val list = MutableStateFlow(chats(bot("a"), bot("b", working = true)))
    private val front = MutableStateFlow(true)
    private val phone = object : LiveCards {
        val did = mutableListOf<String>()
        var card: WorkCard? = null

        override fun start(card: WorkCard) {
            this.card = card
            did += "start"
        }

        override fun refresh() {
            did += "refresh"
        }

        override fun end() {
            did += "end"
        }

        override fun endUnfollowed(request: Int) {
            did += "end $request"
        }
    }

    private suspend fun TestScope.cards(preferences: InMemoryLocalPreferences = InMemoryLocalPreferences(), routes: Set<ServerRoute> = this@WorkCardsTest.routes, signedIn: Boolean = true) =
        WorkCards(phone, preferences, backgroundScope) { server.transport.takeIf { signedIn } }.also { cards ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { cards.follow(routes, list, front) }
            settle()
        }

    private suspend fun TestScope.settle() = repeat(20) { advanceUntilIdle(); testScheduler.advanceTimeBy(1); realTurn() }

    /** The made-up server answers on another thread. */
    private suspend fun realTurn() = withContext(Dispatchers.Default) { delay(5) }

    private suspend fun TestScope.show(now: ChatList) {
        list.value = now
        settle()
    }

    @Test
    fun aBotThatGetsToWorkStartsTheCardOnceTheServerCanFollowIt() = runTest {
        cards()
        assertEquals(listOf("refresh"), phone.did, "What was at work before has its card already")
        show(chats(bot("a", working = true, day = 3), bot("b", working = true), bot("c", waiting = true, preview = "May I?")))
        assertEquals(listOf("refresh", "start"), phone.did)
        assertEquals(listOf("{}"), server.bodies("/notifications/work-activity"))
        val card = phone.card!!
        assertEquals(3 to 1, card.count to card.waiting)
        assertEquals(listOf("C" to "May I?", "A" to "", "B" to ""), card.rows.map { it.title to it.line })
        assertEquals(
            """{"status":"waiting","title":"C","line":"May I?","spaceId":"s","botId":"c"}""",
            Nadi2Json.encodeToString(WorkRow.serializer(), card.rows.first()).replace(""","groupId":null""", ""),
        )
    }

    @Test
    fun noCardStartsWhereNothingWouldEndIt() = runTest {
        server.answers["/notifications/work-activity"] = { """{"following":false}""" }
        cards()
        show(chats(bot("a", working = true)))
        assertFalse("start" in phone.did)
    }

    @Test
    fun aServerWithoutTheRouteIsAskedNothing() = runTest {
        val cards = cards(routes = emptySet())
        show(chats(bot("a", working = true)))
        assertFalse(cards.available.value)
        assertEquals(emptyList(), phone.did)
        assertEquals(emptyList(), server.asked)
    }

    @Test
    fun iosAllowsACardOnlyWhileTheAppIsInFront() = runTest {
        front.value = false
        cards()
        show(chats(bot("a", working = true)))
        assertEquals(emptyList(), phone.did)
        front.value = true
        settle()
        assertEquals(listOf("refresh"), phone.did)
    }

    @Test
    fun aCardTheServerDoesNotFollowEndsAndALostAnswerProvesNothing() = runTest {
        val cards = cards()
        phone.did.clear()
        cards.cardToken("ab", 1)
        settle()
        assertEquals("""{"token":"ab"}""", server.bodies("/notifications/work-activity").last())
        assertEquals(emptyList(), phone.did)
        server.down = 1
        cards.cardToken("ab", 2)
        settle()
        assertEquals(emptyList(), phone.did)
        server.answers["/notifications/work-activity"] = { """{"following":false}""" }
        cards.cardToken("ab", 3)
        settle()
        assertEquals(listOf("end 3"), phone.did)
    }

    @Test
    fun aCardThatIosWokeTheAppForEndsWhenNobodyIsSignedIn() = runTest {
        val cards = WorkCards(phone, InMemoryLocalPreferences(), backgroundScope) { null }
        cards.cardToken("ab", 1)
        settle()
        assertEquals(listOf("end 1"), phone.did)
    }

    @Test
    fun turnedOffTheCardEndsAndTheServerStartsNoMore() = runTest {
        val preferences = InMemoryLocalPreferences()
        val cards = cards(preferences)
        cards.startToken("cd")
        settle()
        assertEquals(listOf("""{"token":"cd"}"""), server.bodies("/notifications/work-activity/starts"))
        phone.did.clear()
        cards.setOn(false)
        settle()
        assertEquals(listOf("end"), phone.did)
        assertEquals(1, server.bodies(WorkCards.STOP_STARTS).size)
        cards.startToken("ef")
        show(chats(bot("a", working = true)))
        assertEquals(1, server.bodies("/notifications/work-activity/starts").size)
        assertEquals(listOf("end"), phone.did)
        cards.cardToken("ab", 4)
        assertEquals(listOf("end", "end"), phone.did)
        assertFalse(WorkCards(phone, preferences, backgroundScope) { null }.on.value)
    }

    @Test
    fun aCardHasFourRowsAndCountsTheRest() {
        assertNull(WorkCard.of(chats(bot("a"), bot("b", unread = true))))
        val card = WorkCard.of(chats(*(1..6).map { bot("b$it", working = true, day = it) }.toTypedArray()))!!
        assertEquals(6, card.count)
        assertEquals(listOf("B6", "B5", "B4", "B3"), card.rows.map { it.title })
        assertTrue(card.rows.all { it.status == WorkRow.Status.WORKING })
    }
}
