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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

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

    /** Takes pictures of the desk, which are of Safari. */
    private class Camera {
        val asked = mutableListOf<ScreenBox>()
        var takes = 200L
        var refuse: PointRefusal? = null
        var stops = true

        suspend fun take(area: ScreenBox): PointTaken {
            asked += area
            if (stops) delay(takes) else withContext(NonCancellable) { delay(takes) }
            return refuse?.let(PointTaken::Refused) ?: PointTaken.Picture(PointPicture(ByteArray(3), area.width, area.height), "Safari", 9, "Shop", null, "https://example.com")
        }
    }

    private companion object {
        /** A row without words. */
        const val EMPTY = 40
    }

    private val desk = Desk()
    private val camera = Camera()
    private val questions = mutableListOf<PointQuestion>()

    private fun test(check: TestScope.(Pointing) -> Unit) = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        try {
            check(Pointing(scope, bots, desk::at, camera::take, ask = questions::add))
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
    fun whatHasNoTextIsPickedAsAPicture() = test { pointing ->
        pointing.move(row(EMPTY)).also { advanceUntilIdle() }
        assertNull((pointing.state.value.hover as PointHover.Thing).pick.source.text)
        assertTrue(camera.asked.isEmpty(), "nothing is taken before the click")
        pointing.click(row(EMPTY), more = false).also { advanceUntilIdle() }
        assertEquals(ScreenBox(0, 4_000, 1_000, 100), questions.single().about)
        val pick = pointing.state.value.picks.single()
        assertEquals(listOf(ScreenBox(0, 4_000, 1_000, 100)), camera.asked)
        assertEquals(listOf("Safari", "Shop", "https://example.com"), pick.source.run { listOf(app, windowTitle, pageUrl) })
        assertTrue(pick.source.picture != null && !pick.marked)
    }

    private fun at(x: Int, y: Int) = ScreenPlace(x.toDouble(), y.toDouble())

    private fun TestScope.mark(pointing: Pointing, from: ScreenPlace = at(300, 250), to: ScreenPlace = at(100, 120), more: Boolean = false) {
        pointing.drag(from, at(200, 200))
        pointing.drag(from, to)
        pointing.drop(to, more)
        runCurrent()
    }

    @Test
    fun anAreaIsAskedAboutAtOnceAndItsPictureComesLater() = test { pointing ->
        pointing.move(row(2)).also { advanceUntilIdle() }
        pointing.drag(at(300, 250), at(200, 200))
        pointing.move(row(1)).also { advanceUntilIdle() }
        val marked = pointing.state.value
        assertEquals("Numbers" to ScreenBox(200, 200, 100, 50), marked.taking!!.source.app to marked.taking.box)
        assertNull(marked.hover, "nothing else is outlined")
        assertEquals(1 to 0, desk.asked.size to camera.asked.size)
        pointing.drag(at(300, 250), at(100, 120))
        pointing.drop(at(100, 120), more = false).also { runCurrent() }
        assertEquals(listOf(ScreenBox(100, 120, 200, 130)), camera.asked, "whichever way it was marked")
        assertEquals(PointQuestion(bots[0], emptyList(), about = ScreenBox(100, 120, 200, 130)), questions.single(), "nobody waits for the picture")
        pointing.drag(at(0, 0), at(900, 900))
        assertEquals(200, pointing.state.value.taking!!.box.width, "it stays as it was asked for")
        advanceUntilIdle()
        assertEquals(1, questions.size)
        val pick = pointing.state.value.picks.single()
        assertEquals(listOf("Safari", "Area", "Shop"), pick.source.run { listOf(app, label, windowTitle) })
        assertEquals(1, camera.asked.size)
        assertNull(pointing.state.value.taking)
    }

    @Test
    fun aTinyAreaDoesNothing() = test { pointing ->
        mark(pointing, at(10, 10), at(300, 21))
        advanceUntilIdle()
        assertTrue(camera.asked.isEmpty() && questions.isEmpty())
        assertNull(pointing.state.value.taking)
        assertEquals("Row 0", pointing.over, "and pointing goes on")
        mark(pointing, at(10, 10), at(22, 22))
        assertEquals(1, camera.asked.size)
    }

    @Test
    fun areasAndThingsMixUpToEight() = test { pointing ->
        for (number in 1..6) pointing.click(row(number), more = true).also { advanceUntilIdle() }
        for (x in listOf(100, 200)) mark(pointing, to = at(x, 120), more = true).also { advanceUntilIdle() }
        assertEquals(8, pointing.picked.size)
        assertTrue(questions.isEmpty())
        mark(pointing, to = at(50, 50), more = true)
        advanceUntilIdle()
        assertEquals(PointHover.TooMany, pointing.state.value.hover)
        assertEquals(8 to 2, pointing.picked.size to camera.asked.size)
        pointing.remove(pointing.state.value.picks.last())
        assertEquals(7, pointing.picked.size)
    }

    @Test
    fun whyThereIsNoPictureIsSaidForAWhile() = test { pointing ->
        camera.refuse = PointRefusal.PRIVATE
        mark(pointing, more = true)
        advanceTimeBy(201)
        val note = PointNote(PointRefusal.PRIVATE, ScreenBox(100, 120, 200, 130), at(100, 120))
        assertEquals(note, pointing.state.value.note)
        pointing.move(row(7))
        advanceTimeBy(3_900)
        assertEquals(note, pointing.state.value.note)
        advanceTimeBy(200)
        assertNull(pointing.state.value.note)
        advanceUntilIdle()
        assertEquals("Row 7", pointing.over)
        assertTrue(questions.isEmpty() && pointing.picked.isEmpty())
        mark(pointing, more = true).also { advanceTimeBy(201) }
        pointing.drag(at(0, 0), at(5, 5))
        assertNull(pointing.state.value.note, "the next drag takes it away")
    }

    @Test
    fun whatToAllowStaysUntilThePersonDidSomething() = test { pointing ->
        camera.refuse = PointRefusal.NO_RECORDING
        for (ask in listOf({ mark(pointing, more = true) }, { pointing.click(row(EMPTY), more = true) })) for (leave in listOf({ pointing.leaveNote() }, { pointing.click(row(3), more = true) })) {
            ask()
            advanceTimeBy(60_000)
            assertEquals(PointRefusal.NO_RECORDING, pointing.state.value.note?.why)
            leave()
            assertNull(pointing.state.value.note)
            advanceUntilIdle()
        }
        assertTrue(questions.isEmpty())
        pointing.click(row(4), more = false)
        advanceUntilIdle()
        assertEquals("Row 4", questions.single().picks.last().source.label, "text can still be asked about")
    }

    @Test
    fun inTheQuestionWhyThereIsNoPictureStays() = test { pointing ->
        for (why in PointRefusal.entries) {
            questions.clear()
            camera.refuse = why
            val again = Pointing(this, bots, desk::at, camera::take, ask = questions::add)
            mark(again)
            assertEquals(ScreenBox(100, 120, 200, 130), questions.single().about, "$why")
            advanceTimeBy(60_000)
            assertEquals(why, again.state.value.note?.why)
            assertTrue(again.picked.isEmpty())
            again.leaveNote()
            assertNull(again.state.value.note)
            assertEquals(1, questions.size)
            again.end()
        }
    }

    @Test
    fun aPictureThatTakesTooLongIsLeft() {
        for (stops in listOf(true, false)) test { pointing ->
            camera.takes = 60_000
            camera.stops = stops
            mark(pointing)
            advanceTimeBy(4_900)
            assertEquals(1, questions.size)
            assertEquals(ScreenBox(100, 120, 200, 130), pointing.state.value.taking?.box, "it is still on its way")
            advanceTimeBy(101)
            assertEquals(PointRefusal.UNREADABLE, pointing.state.value.note?.why, "also with a helper that hangs and cannot be stopped: ${!stops}")
            assertNull(pointing.state.value.taking)
            advanceTimeBy(60_000)
            assertTrue(pointing.picked.isEmpty())
            questions.clear()
        }
    }

    @Test
    fun aSlowLookBeforeItDoesNotHoldUpTheQuestion() = test { pointing ->
        desk.takes = -1
        pointing.move(row(1)).also { runCurrent() }
        mark(pointing)
        assertEquals(1, questions.size)
        assertTrue(camera.asked.isEmpty(), "one thing at a time")
        advanceUntilIdle()
        assertEquals(1 to 1, camera.asked.size to pointing.picked.size)
    }

    @Test
    fun aButtonThatIsLetGoUnseenEndsTheAreaWhereItWas() = test { pointing ->
        pointing.letGo()
        pointing.drag(at(300, 250), at(100, 120))
        assertTrue(pointing.marks)
        pointing.letGo()
        assertEquals(ScreenBox(100, 120, 200, 130), questions.single().about)
        assertTrue(!pointing.marks)
        pointing.letGo()
        pointing.drop(at(100, 120), more = false)
        advanceUntilIdle()
        assertEquals(1 to 1, questions.size to camera.asked.size, "a release that comes after all changes nothing")
        assertEquals(1, pointing.picked.size)
    }

    @Test
    fun whoeverTypesMeanwhileGetsTheQuestionWithThePicture() = test { pointing ->
        mark(pointing, more = true)
        assertTrue(questions.isEmpty())
        pointing.finish()
        assertEquals(ScreenBox(100, 120, 200, 130), questions.single().about)
        advanceUntilIdle()
        assertEquals(1, pointing.picked.size)
    }

    @Test
    fun whoeverTypesMeanwhileGetsTheQuestionAlsoWithoutAPicture() = test { pointing ->
        camera.refuse = PointRefusal.PRIVATE
        mark(pointing, more = true)
        advanceTimeBy(201)
        pointing.finish()
        assertEquals(PointQuestion(bots[0], emptyList(), about = ScreenBox(100, 120, 200, 130)), questions.single())
        advanceUntilIdle()
        assertEquals(PointRefusal.PRIVATE, pointing.state.value.note?.why, "typing does not take away what is not read yet")
    }

    @Test
    fun closedDuringADragOrAPictureNothingIsLeft() {
        test { pointing ->
            pointing.drag(at(0, 0), at(200, 200))
            pointing.end()
            pointing.drop(at(200, 200), more = false)
            advanceUntilIdle()
            assertTrue(camera.asked.isEmpty() && questions.isEmpty())
            assertNull(pointing.state.value.taking)
        }
        test { pointing ->
            mark(pointing)
            pointing.end()
            advanceUntilIdle()
            assertTrue(pointing.picked.isEmpty())
            assertNull(pointing.state.value.taking ?: pointing.state.value.note)
        }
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
