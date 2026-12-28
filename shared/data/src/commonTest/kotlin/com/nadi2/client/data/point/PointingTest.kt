package com.nadi2.client.data.point

import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PointingTest {
    private val bots = listOf(PointBot("a", "Shop helper", "s"), PointBot("b", "Rexi", "s"), PointBot("c", "Nadi", "s"))

    /** A desktop of rows 100 high, one below the other, that takes [takes] to answer. */
    private class Desk(var takes: Long = 20) {
        val asked = mutableListOf<ScreenPlace>()
        var atOnce = 0
        var most = 0
        var refuse: PointRefusal? = null

        suspend fun at(place: ScreenPlace): PointAnswer {
            asked += place
            most = maxOf(most, ++atOnce)
            try {
                if (takes < 0) awaitCancellation() else delay(takes)
            } finally {
                atOnce--
            }
            refuse?.let { return PointAnswer.Refused(it) }
            if (place.y >= 5_000) return PointAnswer.Nothing
            val row = (place.y / 100).toInt()
            return PointAnswer.Seen(PointedAt(1, "Numbers", "Costs", ScreenBox(0, 0, 1_000, 5_000), listOf(PointedElement("AXRow", if (row == EMPTY) "" else "Row $row", box = ScreenBox(0, row * 100, 1_000, 100)))))
        }
    }

    private companion object {
        /** A row without words. */
        const val EMPTY = 40
    }

    private val desk = Desk()
    private val questions = mutableListOf<PointQuestion>()

    private fun test(check: TestScope.(Pointing) -> Unit) = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        try {
            check(Pointing(scope, bots, desk::at, questions::add))
        } finally {
            scope.cancel()
        }
    }

    private fun row(number: Int) = ScreenPlace(50.0, number * 100.0 + 50)
    private val Pointing.over: String? get() = (state.value.hover as? PointHover.Thing)?.pick?.source?.label
    private val Pointing.picked: List<String> get() = state.value.picks.map { it.source.label }

    @Test
    fun onlyTheNewestPlaceIsAskedAbout() = test { pointing ->
        for (step in 0..9) pointing.move(ScreenPlace(50.0, step * 100.0 + 50)).also { runCurrent() }
        advanceUntilIdle()
        assertEquals(listOf(row(0), row(9)), desk.asked)
        assertEquals(1, desk.most)
        assertEquals("Row 9", pointing.over)
    }

    @Test
    fun anAnswerForAPlaceThePointerLeftIsNotShown() = test { pointing ->
        pointing.move(row(1)).also { runCurrent() }
        pointing.move(row(2))
        advanceTimeBy(30)
        assertNull(pointing.over, "row 1 is behind the pointer already")
        advanceUntilIdle()
        assertEquals("Row 2", pointing.over)
        pointing.move(row(3)).also { runCurrent() }
        pointing.move(row(3).copy(x = 60.0))
        advanceTimeBy(30)
        assertEquals("Row 3", pointing.over, "still over the same thing")
    }

    @Test
    fun aSlowAppIsLeftAfterHalfASecond() = test { pointing ->
        desk.takes = -1
        pointing.move(row(1))
        advanceTimeBy(499)
        assertNull(pointing.state.value.hover)
        advanceTimeBy(2)
        assertEquals(PointHover.Refused(PointRefusal.UNREADABLE), pointing.state.value.hover)
        desk.takes = 20
        pointing.move(row(2))
        advanceUntilIdle()
        assertEquals("Row 2", pointing.over)
    }

    @Test
    fun aClickPicksOneThingAndGoesOnToTheQuestion() = test { pointing ->
        pointing.click(row(4), more = false).also { runCurrent() }
        pointing.move(row(6))
        advanceUntilIdle()
        val question = questions.single()
        assertEquals("Row 4", question.picks.single().source.label, "what was clicked, wherever the pointer went")
        assertEquals("a", question.bot.id)
        pointing.click(row(5), more = false)
        pointing.finish()
        advanceUntilIdle()
        assertEquals(1, questions.size)
    }

    @Test
    fun withShiftMoreAreAddedAndPickingGoesOn() = test { pointing ->
        for (number in listOf(1, 2, 1)) pointing.click(row(number), more = true).also { advanceUntilIdle() }
        assertEquals(listOf("Row 2", "Row 1"), pointing.picked, "the same thing is not there twice")
        assertTrue(questions.isEmpty())
        pointing.click(row(3), more = false)
        advanceUntilIdle()
        assertEquals(listOf("Row 2", "Row 1", "Row 3"), questions.single().picks.map { it.source.label })
    }

    @Test
    fun moreThanEightAreNotTaken() = test { pointing ->
        for (number in 1..9) pointing.click(row(number), more = true).also { advanceUntilIdle() }
        assertEquals(8, pointing.picked.size)
        assertEquals(PointHover.TooMany, pointing.state.value.hover)
        pointing.click(row(10), more = false)
        advanceUntilIdle()
        assertEquals((1..8).map { "Row $it" }, questions.single().picks.map { it.source.label })
    }

    @Test
    fun whatIsRefusedIsNotPickedAndPickingGoesOn() = test { pointing ->
        desk.refuse = PointRefusal.PASSWORD
        pointing.click(row(1), more = false)
        advanceUntilIdle()
        assertEquals(PointHover.Refused(PointRefusal.PASSWORD), pointing.state.value.hover)
        desk.refuse = null
        pointing.move(row(2))
        advanceUntilIdle()
        assertEquals("Row 2", pointing.over)
        pointing.click(ScreenPlace(5.0, 6_000.0), more = false)
        advanceUntilIdle()
        assertNull(pointing.state.value.hover, "there is nothing")
        assertTrue(questions.isEmpty())
    }

    @Test
    fun whatHasNoTextIsNotPicked() = test { pointing ->
        for (more in listOf(true, false)) {
            pointing.click(row(EMPTY), more).also { advanceUntilIdle() }
            assertEquals(PointHover.Refused(PointRefusal.NOTHING_TO_READ), pointing.state.value.hover)
        }
        assertTrue(questions.isEmpty() && pointing.picked.isEmpty(), "the server takes no pick without a text or a picture")
    }

    @Test
    fun afterAClickThePointerIsFollowedAgain() = test { pointing ->
        pointing.click(row(1), more = true).also { runCurrent() }
        pointing.move(row(5))
        advanceUntilIdle()
        assertEquals("Row 5", pointing.over)
    }

    @Test
    fun theBotChangesBothWays() = test { pointing ->
        fun after(step: Int) = pointing.changeBot(step).let { pointing.state.value.bot.id }
        assertEquals(listOf("b", "c", "a", "c"), listOf(after(1), after(1), after(1), after(-1)))
    }

    @Test
    fun typingGoesOnWithoutAPick() = test { pointing ->
        pointing.changeBot(1)
        pointing.finish()
        assertEquals(PointQuestion(bots[1], emptyList()), questions.single())
    }

    @Test
    fun nothingComesAfterTheEnd() = test { pointing ->
        pointing.click(row(1), more = false).also { runCurrent() }
        pointing.end()
        pointing.finish()
        advanceUntilIdle()
        assertTrue(questions.isEmpty() && pointing.picked.isEmpty())
        assertEquals(0, desk.atOnce, "nobody waits for the answer any more")
    }

    @Test
    fun onlyBotsWithoutOtherReadersCanBeAsked() {
        fun row(id: String, day: Int, privateChat: Boolean = false, kind: ChatRow.Kind = ChatRow.Kind.BOT) =
            ChatRow(id, kind, id, "", Instant.parse("2026-12-0${day}T08:00:00Z"), null, emptyList(), pinned = false, unread = false, spaceId = "x", privateChat = privateChat)
        val list = ChatList(
            listOf(
                ChatSpace("x", "Team", isCurrent = true, rows = listOf(row("shared", 9), row("private", 2, privateChat = true)), shared = true),
                ChatSpace("y", "Mine", isCurrent = false, rows = listOf(row("own", 3), row("newest", 5), row("group", 8, kind = ChatRow.Kind.GROUP)), shared = false),
                ChatSpace("z", "Unknown", isCurrent = false, rows = listOf(row("unsure", 7))),
            ),
        )
        assertEquals(listOf("newest", "own", "private"), pointBots(list, lastChat = null).map { it.id })
        assertEquals(listOf("private", "newest", "own"), pointBots(list, lastChat = "private").map { it.id })
        assertEquals("newest", pointBots(list, lastChat = "shared").first().id)
    }
}
