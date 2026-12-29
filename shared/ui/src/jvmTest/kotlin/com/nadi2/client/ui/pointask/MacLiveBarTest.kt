package com.nadi2.client.ui.pointask

import com.nadi2.client.data.live.LiveAsk
import com.nadi2.client.data.live.LiveDoing
import com.nadi2.client.data.live.LiveNote
import com.nadi2.client.data.live.LiveNow
import com.nadi2.client.data.live.LiveOnce
import com.nadi2.client.data.live.LiveQuestion
import com.nadi2.client.data.live.LiveScreen
import com.nadi2.client.data.live.LiveSession
import com.nadi2.client.data.live.LiveStep
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.live.LiveYes
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** The bar, the question and the pointer of a running session, without a window. */
@OptIn(ExperimentalCoroutinesApi::class)
class MacLiveBarTest {
    private val did = mutableListOf<String>()
    private val yes = LiveYes(LiveTarget(11, 100, 5, "Notes", "Plan", ScreenBox(0, 0, 400, 300)), "a", "s", switching = false)
    private val working = LiveNow(yes, yes.target, LiveDoing.Working)
    private val question = LiveQuestion(7, LiveAsk.Buys, "Tea", "RM 5", null, LiveStep.Click("Pay"), "Notes", null)
    private val asking = working.copy(doing = LiveDoing.NeedsYou, question = question)
    private var person = true
    private var mouse = ScreenPlace(0.0, 0.0)
    private var reduced = false

    private val session = object : LiveSession {
        override val now = MutableStateFlow<LiveNow?>(null)
        override var screen: LiveScreen? = null
        val said = mutableListOf<Long>()
        override suspend fun letThrough(layers: List<Long>) {
            did += "through $layers"
        }

        override fun resume() {
            did += "resume"
        }

        override fun allow(yes: LiveOnce) {
            said += yes.question
        }

        override fun deny() {
            did += "deny"
        }

        override fun stop() {
            did += "stop"
        }
    }

    private val screens = object : LiveBarScreens {
        var view: LiveBarView? = null
        var other = false
        var ours: ScreenBox? = null
        override suspend fun open(view: LiveBarView): List<Long> {
            this.view = view
            other = false
            return listOf(41, 42)
        }

        override fun changed() = other
        override fun close() {
            view = null
        }

        override fun isOver(place: ScreenPlace) = ours?.contains(place) == true
    }

    private val guard = object : PressGuard {
        var on = false
        override fun guard(on: Boolean) {
            this.on = on
        }

        override fun isPerson() = on && person
    }

    private fun test(check: TestScope.(MacLiveBar) -> Unit) = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        try {
            check(MacLiveBar(scope, session, MutableStateFlow(listOf(PointBot("a", "Shop helper", "s"))), screens, guard, { mouse }, { reduced }, { null }).also { runCurrent() })
        } finally {
            scope.cancel()
        }
    }

    private fun TestScope.shows(now: LiveNow?): LiveBarView? {
        session.now.value = now
        runCurrent()
        return screens.view
    }

    @Test
    fun theBarIsThereForAsLongAsTheSession() = test { bar ->
        assertSame(bar, session.screen)
        assertNull(screens.view)
        val view = assertNotNull(shows(working))
        assertEquals("Shop helper" to working, view.bot.name to view.now)
        assertEquals(listOf("through [41, 42]"), did, "clicks go through the pointer's windows and no others")
        screens.other = true
        advanceTimeBy(600)
        assertEquals(2, did.size, "again after another screen came")
        assertFalse(guard.on)
        view.stop()
        assertEquals("stop", did.last())
        assertNull(shows(null))
    }

    @Test
    fun onlyThePersonsOwnPressAllowsAndOnlyOnceItCanBeRead() = test {
        shows(working)
        val view = assertNotNull(shows(asking))
        assertTrue(guard.on)
        view.allow()
        assertEquals(emptyList(), session.said, "a press meant for what was there before")
        advanceTimeBy(1_100)
        person = false
        view.allow()
        assertEquals(emptyList(), session.said, "a program's press")
        person = true
        view.allow()
        assertEquals(listOf(7L), session.said)
        // Another question at once is not the one that was read.
        shows(asking.copy(question = question.copy(number = 8)))
        view.allow()
        assertEquals(listOf(7L), session.said)
        shows(working)
        assertFalse(guard.on)
        view.allow()
        assertEquals(listOf(7L), session.said)
        shows(asking)
        shows(null)
        assertFalse(guard.on)
    }

    @Test
    fun onlyThePersonGoesOnAfterAPause() = test {
        val view = assertNotNull(shows(working.copy(doing = LiveDoing.Paused, note = LiveNote.TookOver(true))))
        assertTrue(view.canResume && view.wide)
        person = false
        view.resume()
        assertEquals(1, did.size)
        person = true
        view.resume()
        assertEquals("resume", did.last())
        // Stop stays where it is while the mouse is there.
        screens.ours = ScreenBox(0, 0, 10, 10)
        shows(working)
        assertTrue(!view.canResume && view.wide)
        view.resume()
        assertEquals(1, did.count { it == "resume" })
        mouse = ScreenPlace(500.0, 500.0)
        advanceTimeBy(600)
        assertFalse(view.wide)
        assertFalse(shows(asking)!!.canResume, "a question is no pause")
        assertTrue(shows(working.copy(doing = LiveDoing.NeedsYou, note = LiveNote.Password))!!.canResume)
    }

    @Test
    fun whatHappenedIsToldForAMomentAndHowToGoOnUntilItDoes() = test {
        val clicked = LiveNote.Clicked("Send", "Mail")
        val view = assertNotNull(shows(working.copy(note = clicked)))
        assertEquals(clicked, view.note)
        shows(working.copy(note = clicked, doing = LiveDoing.Listening))
        advanceTimeBy(5_100)
        assertNull(view.note)
        for (note in listOf(LiveNote.TookOver(true), LiveNote.Password)) {
            shows(working.copy(note = note, doing = LiveDoing.Paused))
            advanceTimeBy(60_000)
            assertEquals(note, view.note)
        }
    }

    // The pointer

    @Test
    fun thePointerGlidesThereBeforeItSaysSo() = test { bar ->
        val hand = assertNotNull(shows(working)).hand
        assertNull(hand.place)
        var isThere = false
        backgroundScope.launch {
            bar.pointTo(ScreenPlace(300.0, 400.0), ScreenBox(290, 390, 20, 20))
            isThere = true
        }
        advanceTimeBy(100)
        val between = assertNotNull(hand.place)
        assertTrue(between.x in 1.0..299.0 && between.y in 1.0..399.0 && !isThere, "it is on its way")
        advanceTimeBy(300)
        assertTrue(isThere)
        assertEquals(ScreenPlace(300.0, 400.0) to ScreenBox(290, 390, 20, 20), hand.place to hand.field)
        assertNull(hand.ring, "nothing was clicked yet")
        // The helper clicked a little beside it.
        bar.clicked(ScreenPlace(302.0, 401.0))
        runCurrent()
        assertEquals(ScreenPlace(302.0, 401.0), hand.ring)
        assertEquals(hand.ring to null, hand.place to hand.field)
        advanceTimeBy(200)
        assertTrue(hand.ringGrowth in 0.2f..0.8f)
        advanceTimeBy(400)
        assertNull(hand.ring, "one short ring")
        bar.used(ScreenPlace(9.0, 9.0), ScreenBox(1, 1, 20, 20))
        runCurrent()
        assertEquals(null to ScreenBox(1, 1, 20, 20), hand.ring to hand.field)
    }

    @Test
    fun withLessMotionItIsThereAtOnceWithAStillRing() = test { bar ->
        reduced = true
        val hand = assertNotNull(shows(working)).hand
        backgroundScope.launch { bar.pointTo(ScreenPlace(300.0, 400.0), null) }
        runCurrent()
        assertEquals(ScreenPlace(300.0, 400.0), hand.place)
        bar.clicked(ScreenPlace(300.0, 400.0))
        runCurrent()
        val size = hand.ringGrowth
        advanceTimeBy(200)
        assertEquals(size to ScreenPlace(300.0, 400.0), hand.ringGrowth to hand.ring)
        advanceTimeBy(400)
        assertNull(hand.ring)
    }

    @Test
    fun itHidesWithTheRingAndNeverMovesTheMouse() = test { bar ->
        val hand = assertNotNull(shows(working)).hand
        bar.clicked(ScreenPlace(30.0, 40.0))
        advanceTimeBy(50)
        bar.hidePointer()
        advanceTimeBy(100)
        assertEquals(listOf(null, null, null), listOf(hand.place, hand.ring, hand.field))
        assertEquals(ScreenPlace(0.0, 0.0), mouse)
        // Without a bar there is nothing to draw on.
        shows(null)
        bar.clicked(ScreenPlace(1.0, 1.0))
        backgroundScope.launch { bar.pointTo(ScreenPlace(1.0, 1.0), null) }
        runCurrent()
    }

    @Test
    fun theMouseOverTheBarIsTold() = test { bar ->
        shows(working)
        assertFalse(bar.isOverOurs())
        screens.ours = ScreenBox(0, 0, 10, 10)
        assertTrue(bar.isOverOurs())
    }
}
