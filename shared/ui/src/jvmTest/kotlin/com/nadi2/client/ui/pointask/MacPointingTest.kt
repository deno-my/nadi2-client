package com.nadi2.client.ui.pointask

import com.nadi2.client.data.point.PointAnswer
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointHover
import com.nadi2.client.data.point.PointReader
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointedAt
import com.nadi2.client.data.point.PointedElement
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/** From the shortcut to the end of pointing, without a window. */
@OptIn(ExperimentalCoroutinesApi::class)
class MacPointingTest {
    private val did = mutableListOf<String>()
    private val bots = MutableStateFlow<List<PointBot>?>(listOf(PointBot("a", "Shop helper", "s"), PointBot("b", "Rexi", "s")))
    private val needs = mutableListOf<PointAskNeed?>()
    private var place = ScreenPlace(10.0, 10.0)
    private var locked = false

    private val screens = object : PointScreens {
        var view: PointView? = null
        var other = false

        override fun prepare() {
            did += "prepare"
        }

        override suspend fun open(view: PointView): List<Long> {
            did += "open"
            this.view = view
            return listOf(41, 42)
        }

        override fun pointerAt(place: ScreenPlace) = Unit
        override fun changed() = other
        override fun close() {
            did += "close"
            view = null
        }
    }

    private val reader = object : PointReader {
        var atBegin: PointRefusal? = null
        var refusal: PointRefusal? = null
        var stuck = false
        var layers = emptyList<Long>()

        override suspend fun begin(): PointRefusal? {
            did += "front"
            if (stuck) awaitCancellation()
            return atBegin
        }

        override suspend fun at(place: ScreenPlace, layers: List<Long>): PointAnswer {
            this.layers = layers
            return refusal?.let(PointAnswer::Refused)
                ?: PointAnswer.Seen(PointedAt(1, "Notes", "Plan", ScreenBox(0, 0, 100, 100), listOf(PointedElement("AXStaticText", "Milk", box = ScreenBox(0, 0, 50, 20)))))
        }

        override suspend fun restore() {
            did += "restore"
        }
    }

    private fun test(check: TestScope.(MacPointing) -> Unit) = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        try {
            check(MacPointing(scope, reader, bots, screens, { place }, { locked }, openApp = { did += "app" }, missing = needs::add))
        } finally {
            // Following the pointer never ends by itself, and a failed test would wait for it.
            scope.cancel()
        }
    }

    /** Also gives the look at the lock, which is off the drawing thread, the time to end. */
    private fun TestScope.wait(millis: Long = 100) = repeat(2) {
        advanceTimeBy(millis)
        Thread.sleep(30)
        advanceTimeBy(1)
    }

    @Test
    fun theShortcutOpensTheLayerAndClosesItAgain() = test { pointing ->
        pointing.toggle()
        wait()
        assertEquals(listOf("front", "open"), did, "the app in front is remembered before anything is over it")
        assertEquals(listOf<PointAskNeed?>(null), needs)
        val view = assertNotNull(screens.view)
        assertIs<PointHover.Thing>(view.pointing.state.value.hover)
        assertEquals(listOf(41L, 42L), reader.layers, "the layers are looked through")
        place = ScreenPlace(12.0, 10.0)
        wait()
        assertEquals(place, view.pointer)
        pointing.toggle()
        wait()
        assertEquals(listOf("front", "open", "close", "restore"), did)
        pointing.toggle()
        wait()
        assertNotNull(screens.view, "and it opens again")
    }

    @Test
    fun escapeClosesAndTabChangesTheBot() = test { pointing ->
        pointing.toggle()
        wait()
        val view = screens.view!!
        view.press(PointKey.ChangeBot(1))
        assertEquals("b", view.pointing.state.value.bot.id)
        view.press(PointKey.Close)
        wait()
        assertEquals(listOf("close", "restore"), did.takeLast(2))
    }

    @Test
    fun aPickOrTypingEndsPointing() = test { pointing ->
        for (end in listOf<(PointView) -> Unit>({ it.pointing.click(place, more = false) }, { it.press(PointKey.Finish("h")) })) {
            pointing.toggle()
            wait()
            end(screens.view!!)
            wait()
            assertNull(screens.view)
        }
    }

    @Test
    fun signedOutItOpensTheAppInstead() = test { pointing ->
        bots.value = null
        pointing.toggle()
        wait()
        assertEquals(listOf("app"), did)
        bots.value = emptyList()
        pointing.toggle()
        wait()
        assertEquals(listOf("app"), did)
        assertEquals(listOf<PointAskNeed?>(PointAskNeed.BOT), needs)
    }

    @Test
    fun withoutThePermissionItSaysSoInsteadOfOpening() = test { pointing ->
        reader.atBegin = PointRefusal.NO_PERMISSION
        pointing.toggle()
        wait()
        assertEquals(listOf("front"), did)
        assertEquals(listOf<PointAskNeed?>(PointAskNeed.ACCESSIBILITY), needs)
    }

    @Test
    fun aPermissionTakenAwayClosesItAndSaysSo() = test { pointing ->
        pointing.toggle()
        wait()
        reader.refusal = PointRefusal.NO_PERMISSION
        place = ScreenPlace(30.0, 10.0)
        wait()
        assertEquals("close", did.last())
        assertEquals(PointAskNeed.ACCESSIBILITY, needs.last())
    }

    @Test
    fun aHelperThatDoesNotAnswerDoesNotKeepItClosed() = test { pointing ->
        reader.stuck = true
        pointing.toggle()
        wait(300)
        assertNotNull(screens.view)
    }

    @Test
    fun itClosesWhenTheScreenGoesAway() = test { pointing ->
        val gone = mapOf<String, () -> Unit>(
            "locked" to { locked = true }, "another screen" to { screens.other = true }, "sleep" to pointing::close, "signed out" to { bots.value = null },
        )
        val signedIn = bots.value
        for ((what, happen) in gone) {
            locked = false
            screens.other = false
            bots.value = signedIn
            did.clear()
            pointing.toggle()
            wait()
            assertNotNull(screens.view, what)
            happen()
            wait(600)
            assertNull(screens.view, what)
            assertFalse("restore" in did, "$what: no app is brought to the front")
        }
    }

    @Test
    fun theLayersAreMadeAheadOnceTheyCanBeUsed() = test { pointing ->
        val on = MutableStateFlow(false)
        val signedIn = bots.value
        bots.value = null
        pointing.prepare(on)
        wait()
        on.value = true
        wait()
        assertTrue(did.isEmpty(), "nobody is signed in")
        bots.value = signedIn
        wait()
        assertEquals(listOf("prepare"), did)
    }

    @Test
    fun aLockedScreenIsLeftAlone() = test { pointing ->
        reader.atBegin = PointRefusal.LOCKED
        pointing.toggle()
        wait()
        assertEquals(listOf("front"), did)
        assertTrue(needs.isEmpty())
    }
}
