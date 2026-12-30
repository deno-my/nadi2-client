package com.nadi2.client.ui

import androidx.compose.runtime.snapshots.Snapshot
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.LiveCall
import com.nadi2.client.data.thread.LiveCalls
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.ModelWait
import com.nadi2.client.ui.bots.BotMood
import com.nadi2.client.ui.bots.BotState
import com.nadi2.client.ui.bots.BotStates
import com.nadi2.client.ui.bots.stateOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class BotStatesTest {
    private fun row(id: String, working: Boolean = false, waiting: Boolean = false) =
        ChatRow(id, ChatRow.Kind.BOT, id, "", null, "#8457FF", emptyList(), pinned = false, unread = false, working = working, waiting = waiting)

    private fun TestScope.states() = BotStates(this, testTimeSource)

    private fun mood(state: BotState, news: Boolean) = BotMood(state, news)

    @Test
    fun theListSaysOnlyThatABotWorksOrWaits() = runTest {
        val states = states()
        states.list(listOf(row("a", working = true), row("b", waiting = true), row("c")), news = false)
        assertEquals(mood(BotState.THINKING, false), states.of("a"))
        assertEquals(mood(BotState.WAITING, false), states.of("b"), "it waited before the app looked, so it does not hop")
        assertEquals(mood(BotState.REST, false), states.of("c"))
        states.list(listOf(row("a", waiting = true), row("b"), row("c")), news = true)
        assertEquals(mood(BotState.WAITING, true), states.of("a"), "this one the app saw begin")
        assertEquals(BotState.REST, states.of("b").state)
    }

    @Test
    fun anOpenChatKnowsMoreThanTheListUntilItIsClosed() = runTest {
        val states = states()
        states.list(listOf(row("a", working = true)), news = false)
        states.heard("chat", mapOf("a" to BotState.SEARCHING), news = false)
        assertEquals(BotState.SEARCHING, states.of("a").state)
        states.left("chat")
        assertEquals(BotState.THINKING, states.of("a").state)
    }

    @Test
    fun anEndShowsOnceAndThenTheBotRests() = runTest {
        val states = states()
        states.heard("chat", mapOf("a" to BotState.WRITING), news = true)
        states.ended("a", failed = false)
        states.heard("chat", emptyMap(), news = true)
        assertEquals(mood(BotState.SUCCESS, true), states.of("a"))
        states.ended("a", failed = false, byAlert = true)
        advanceTimeBy(3_000)
        assertEquals(BotState.REST, states.of("a").state)
        states.ended("a", failed = false, byAlert = true)
        assertEquals(BotState.REST, states.of("a").state, "the alert tells of the same end")
        advanceTimeBy(10_000)
        states.ended("a", failed = true, byAlert = true)
        assertEquals(mood(BotState.ERROR, true), states.of("a"))
        advanceTimeBy(3_000)
        assertEquals(BotState.REST, states.of("a").state)
    }

    @Test
    fun aBotThatGoesStraightOnShowsItsNextWork() = runTest {
        val states = states()
        states.heard("chat", mapOf("a" to BotState.WRITING), news = true)
        states.ended("a", failed = false)
        states.heard("chat", mapOf("a" to BotState.WAITING), news = true)
        assertEquals(mood(BotState.WAITING, true), states.of("a"))
        advanceTimeBy(3_000)
        assertEquals(BotState.WAITING, states.of("a").state)
    }

    @Test
    fun aBotThatIsNewWhileAScreenIsDrawnCanBeReadThere() = runTest {
        val states = states()
        val drawing = Snapshot.takeSnapshot()
        try {
            states.list(listOf(row("a", working = true)), news = false)
            assertEquals(BotState.THINKING, drawing.enter { states.of("a") }.state)
        } finally {
            drawing.dispose()
        }
    }

    @Test
    fun inACallTheCallSaysWhatTheBotDoes() = runTest {
        val states = states()
        assertEquals(BotState.REST, states.of("a").state)
        states.inCall("a", BotState.LISTENING)
        assertEquals(mood(BotState.LISTENING, true), states.of("a"))
        states.inCall("a", BotState.THINKING)
        states.heard("chat", mapOf("a" to BotState.SEARCHING), news = true)
        assertEquals(BotState.SEARCHING, states.of("a").state, "what it does to answer")
        states.inCall("a", BotState.SPEAKING)
        states.heard("chat", emptyMap(), news = true)
        states.ended("a", failed = false)
        assertEquals(BotState.SPEAKING, states.of("a").state, "it does not cheer while it speaks")
        states.inCall("a", BotState.REST)
        assertEquals(BotState.REST, states.of("a").state)
        states.heard("chat", mapOf("a" to BotState.WORKING), news = true)
        assertEquals(BotState.WORKING, states.of("a").state)
        states.heard("chat", emptyMap(), news = true)
        advanceTimeBy(3_000)
        states.inCall("a", BotState.LISTENING)
        states.inCall("a", null)
        assertEquals(BotState.REST, states.of("a").state)
    }

    @Test
    fun whatARunSaysIsTheState() {
        fun after(label: String) = stateOf(listOf(LiveRun("r", "a", heardSeq = 1, calls = LiveCalls(listOf(LiveCall(label))))))
        assertNull(stateOf(emptyList()))
        assertEquals(BotState.THINKING, stateOf(listOf(LiveRun("r", "a", queued = true))))
        assertEquals(BotState.THINKING, stateOf(listOf(LiveRun("r", "a", activity = "Looking around", heardSeq = 1))), "its own words name no step")
        assertEquals(BotState.SEARCHING, after("Web search"))
        assertEquals(BotState.READING, after("Web fetch"))
        assertEquals(BotState.READING, after("Read file"))
        assertEquals(BotState.READING, after("List files"))
        assertEquals(BotState.WRITING, after("Write file"))
        assertEquals(BotState.WORKING, after("Shell"))
        assertEquals(BotState.WORKING, after("Browser navigate"))
        assertEquals(BotState.WORKING, after("Gmail send email"))
        assertEquals(BotState.WRITING, stateOf(listOf(LiveRun("r", "a", text = "Here is", heardSeq = 2))))
        assertEquals(BotState.WAITING, stateOf(listOf(LiveRun("r", "a", waiting = true))))
        assertEquals(BotState.THINKING, stateOf(listOf(LiveRun("r", "a", waiting = true), LiveRun("s", "a"))), "it goes on with something else")
        assertEquals(BotState.CONFUSED, stateOf(listOf(LiveRun("r", "a", wait = ModelWait.Retry, heardSeq = 1))))
        assertEquals(BotState.SLEEPING, stateOf(listOf(LiveRun("r", "a", wait = ModelWait.Quota(Instant.DISTANT_FUTURE), heardSeq = 1))))
    }
}
