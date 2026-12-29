package com.nadi2.client.ui.pointask

import com.nadi2.client.data.live.LiveAnswer
import com.nadi2.client.data.live.LiveEnd
import com.nadi2.client.data.live.LiveGrant
import com.nadi2.client.data.live.LiveLook
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveStart
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.live.LiveYes
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import java.awt.Canvas
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

private val PLAN = LiveTarget(11, 100, 5, "Notes", "Plan", ScreenBox(0, 0, 400, 300))

/** From the menu or the shortcut to Allow, without a window. */
@OptIn(ExperimentalCoroutinesApi::class)
class MacLiveAssistTest {
    private val did = mutableListOf<String>()
    private val bots = MutableStateFlow<List<PointBot>?>(listOf(PointBot("a", "Shop helper", "s"), PointBot("b", "Rexi", null)))
    private var place = ScreenPlace(10.0, 10.0)
    private var locked = false
    private var person = true
    private var provider: String? = "Google Gemini"
    private val given = mutableListOf<LiveGrant>()

    private val screens = object : LiveScreens {
        var view: LiveView? = null
        var other = false
        val told = mutableListOf<LiveRefusal>()

        override fun prepare() = Unit
        override suspend fun open(view: LiveView): List<Long> {
            did += "open"
            this.view = view
            return listOf(41, 42)
        }

        override fun keyboardAt(place: ScreenPlace) = Unit
        override fun changed() = other
        override fun close() {
            did += "close"
            view = null
        }

        override fun tell(why: LiveRefusal) {
            told += why
        }
    }

    private val device = object : LiveStart {
        var atBegin: LiveRefusal? = null
        var stuck = false
        var under: LiveLook = LiveLook.Seen(PLAN)
        var front: LiveLook = LiveLook.Seen(PLAN.copy(title = "In front"))
        var now: LiveLook? = null
        var answer: (LiveYes) -> LiveAnswer = { LiveAnswer.Given(LiveGrant("secret", "hash", "call")) }
        var wait: CompletableDeferred<Unit>? = null
        val yes = mutableListOf<LiveYes>()

        /** Holds back the answers of [again]. */
        var late: CompletableDeferred<Unit>? = null
        var layers = emptyList<Long>()
        override val ended = MutableSharedFlow<LiveEnd>(extraBufferCapacity = 8)

        override suspend fun begin(): LiveRefusal? {
            did += "begin"
            if (stuck) awaitCancellation()
            return atBegin
        }

        override suspend fun at(place: ScreenPlace, layers: List<Long>): LiveLook {
            this.layers = layers
            return under
        }

        override suspend fun inFront(): LiveLook = front.also { did += "front" }
        override suspend fun again(target: LiveTarget): LiveLook = (now ?: LiveLook.Seen(target)).also { late?.await() }
        override suspend fun allow(yes: LiveYes): LiveAnswer {
            this.yes += yes
            wait?.await()
            return answer(yes)
        }

        override fun leave() {
            did += "leave"
        }

        override fun end() {
            did += "end"
        }
    }

    private val guard = object : PressGuard {
        override fun guard(on: Boolean) {
            did += if (on) "guard" else "unguard"
        }

        override fun isPerson() = person
    }

    private fun test(check: TestScope.(MacLiveAssist) -> Unit) = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        try {
            check(
                MacLiveAssist(
                    scope, device, bots, screens, guard, hold = {
                        did += "hold"
                        AutoCloseable { did += "go on" }
                    },
                    { place }, { locked }, { provider }, { null }, openApp = { did += "app" }, onAllowed = given::add,
                ),
            )
        } finally {
            scope.cancel()
        }
    }

    /** Also gives the look at the lock, which is off the drawing thread, the time to end. */
    private fun TestScope.wait(millis: Long = 100) = repeat(2) {
        advanceTimeBy(millis)
        Thread.sleep(15)
        advanceTimeBy(1)
    }

    private fun TestScope.asked(live: MacLiveAssist, settled: Boolean = true): LiveAsking {
        live.start()
        wait()
        screens.view!!.click(place)
        wait(if (settled) 600 else 10)
        return assertNotNull(screens.view?.asking)
    }

    /** Everything it held is let go of. */
    private fun assertLeft(what: String = "") {
        assertNull(screens.view, what)
        assertEquals(listOf("close", "unguard", "go on", "leave"), did.filterNot { it == "end" }.takeLast(4), what)
        assertEquals(emptyList(), given, what)
    }

    private fun key(code: Int, id: Int = KeyEvent.KEY_PRESSED) = KeyEvent(Canvas(), id, 0, 0, code, KeyEvent.CHAR_UNDEFINED)

    @Test
    fun aClickChoosesAWindowAndNothingIsAllowedByIt() = test { live ->
        live.start()
        wait()
        assertEquals(listOf("hold", "guard", "begin", "open"), did, "bots stand still before anything is asked")
        val view = screens.view!!
        assertEquals(LiveLook.Seen(PLAN), view.hover)
        assertEquals(listOf(41L, 42L), device.layers, "it looks through its own layers")
        assertEquals("Shop helper" to "Google Gemini", view.bot.name to view.provider)
        device.under = LiveLook.Seen(PLAN.copy(window = 12, title = "Other"))
        place = ScreenPlace(500.0, 10.0)
        wait()
        assertEquals("Other", (view.hover as LiveLook.Seen).target.title, "another window of the same app")
        view.click(place)
        wait()
        assertEquals(12L, view.asking?.target?.window)
        assertEquals(false, view.asking?.switching)
        assertEquals(emptyList(), device.yes)
    }

    @Test
    fun aRefusedWindowKeepsThePointingOpen() = test { live ->
        live.start()
        for (why in listOf(LiveRefusal.OwnWindow, LiveRefusal.Private, LiveRefusal.Unclear)) {
            device.under = LiveLook.Refused(why)
            wait()
            screens.view!!.click(place)
            wait()
            assertEquals(LiveLook.Refused(why), screens.view?.hover)
            assertNull(screens.view?.asking)
        }
        device.under = LiveLook.Seen(PLAN)
        screens.view!!.click(place)
        wait()
        assertNotNull(screens.view?.asking)
    }

    @Test
    fun theShortcutTakesTheWindowInFrontOrElsePoints() = test { live ->
        live.start(byShortcut = true)
        wait()
        assertEquals(listOf("front", "open"), did.takeLast(2), "before the layers are over it")
        assertEquals("In front", screens.view?.asking?.target?.title)
        live.start(byShortcut = true)
        wait()
        assertLeft()
        for (why in listOf(LiveRefusal.Unclear, LiveRefusal.OwnWindow, LiveRefusal.Private)) {
            device.front = LiveLook.Refused(why)
            live.start(byShortcut = true)
            wait()
            assertNotNull(screens.view, "$why")
            assertNull(screens.view?.asking, "$why")
            live.start()
            wait()
        }
    }

    @Test
    fun onlyThePersonsOwnPressesCount() = test { live ->
        person = false
        live.start()
        wait()
        val view = screens.view!!
        view.click(place)
        wait()
        assertNull(view.asking)
        person = true
        view.click(place)
        wait(600)
        val asking = view.asking!!
        assertTrue(asking.canAllow)
        person = false
        view.switching(true)
        view.allow()
        view.change()
        wait()
        assertFalse(asking.switching)
        assertEquals(asking, view.asking)
        assertEquals(emptyList(), device.yes)
        view.close()
        wait()
        assertLeft("a program may close it")
    }

    @Test
    fun keysDoNothingUntilItSettledAndEscapeCloses() = test { live ->
        val asking = asked(live, settled = false)
        val view = screens.view!!
        assertFalse(asking.canAllow)
        view.allow()
        view.switching(true)
        for (code in listOf(KeyEvent.VK_ENTER, KeyEvent.VK_SPACE, KeyEvent.VK_TAB)) for (id in listOf(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED)) assertTrue(view.press(key(code, id)), "kept from the buttons")
        wait(600)
        assertEquals(emptyList(), device.yes)
        assertFalse(asking.switching)
        assertFalse(view.press(key(KeyEvent.VK_TAB)), "and now the buttons can be reached")
        assertTrue(view.press(key(KeyEvent.VK_ESCAPE)))
        wait()
        assertLeft()
    }

    @Test
    fun allowHandsOnWhatWasReadAndLetsBotsGoOn() = test { live ->
        asked(live)
        val view = screens.view!!
        view.switching(true)
        view.allow()
        view.allow()
        wait()
        assertEquals(listOf(LiveYes(PLAN, "a", "s", switching = true)), device.yes)
        assertEquals("secret", given.single().secret)
        assertNull(screens.view)
        assertEquals(listOf("close", "unguard", "go on", "leave"), did.takeLast(4), "and it is not ended")
        // The box is empty in the next one.
        assertEquals(false, asked(live).switching)
    }

    @Test
    fun anotherTitleIsShownAndHasToBeRead() = test { live ->
        val asking = asked(live)
        device.now = LiveLook.Seen(PLAN.copy(title = "Bank"))
        wait(300)
        assertEquals("Bank", asking.target.title)
        assertFalse(asking.canAllow)
        wait(600)
        assertTrue(asking.canAllow)
        // It changes at the moment of the click.
        device.answer = { LiveAnswer.Changed(PLAN.copy(title = "Mail")) }
        device.now = LiveLook.Seen(PLAN.copy(title = "Mail"))
        screens.view!!.allow()
        wait(10)
        assertEquals("Mail" to false, asking.target.title to asking.canAllow)
        assertEquals(emptyList(), given)
    }

    @Test
    fun movingHidingAndCoveringChangeNothing() = test { live ->
        val asking = asked(live)
        device.now = LiveLook.Seen(PLAN.copy(box = ScreenBox(500, 90, 200, 100), hidden = true))
        wait(300)
        assertTrue(asking.target.hidden && asking.canAllow)
    }

    @Test
    fun aClosedWindowStaysClosedAndChangeStartsAgain() = test { live ->
        for (why in listOf(LiveRefusal.Closed, LiveRefusal.Restarted)) {
            device.now = null
            val asking = asked(live)
            screens.view!!.switching(true)
            device.now = LiveLook.Refused(why)
            wait(300)
            assertEquals(why, asking.why)
            // One like it, even with the same number, does not take its place.
            device.now = LiveLook.Seen(PLAN)
            wait(1_000)
            assertFalse(asking.canAllow)
            val view = screens.view!!
            view.allow()
            view.change()
            wait()
            assertNull(view.asking)
            assertNotNull(view.hover, "it points again")
            view.click(place)
            wait(600)
            assertEquals(listOf(false, true), view.asking!!.run { listOf(switching, canAllow) }, "a new permission")
            assertEquals(emptyList(), device.yes)
            live.start()
            wait()
        }
    }

    @Test
    fun aWindowThatBecomesPrivateCannotBeAllowedWhileItIs() = test { live ->
        val asking = asked(live)
        device.now = LiveLook.Refused(LiveRefusal.Private)
        wait(300)
        assertEquals(LiveRefusal.Private to false, asking.why to asking.canAllow)
        device.now = LiveLook.Seen(PLAN)
        wait(300)
        assertFalse(asking.canAllow, "it has to be read again")
        wait(600)
        assertTrue(asking.canAllow)
    }

    @Test
    fun aWindowThatClosesWithTheClickAllowsNothing() = test { live ->
        val asking = asked(live)
        device.answer = { LiveAnswer.Refused(LiveRefusal.Closed) }
        screens.view!!.allow()
        wait()
        assertEquals(LiveRefusal.Closed, asking.why)
        assertEquals(emptyList(), given)
        assertNotNull(screens.view)
    }

    @Test
    fun aLookFromBeforeItClosedDoesNotBringItBack() = test { live ->
        val asking = asked(live)
        val late = CompletableDeferred<Unit>()
        device.late = late
        wait(300)
        device.answer = { LiveAnswer.Refused(LiveRefusal.Closed) }
        screens.view!!.allow()
        wait()
        assertEquals(LiveRefusal.Closed, asking.why)
        late.complete(Unit)
        wait(700)
        assertEquals(LiveRefusal.Closed to false, asking.why to asking.canAllow)
    }

    @Test
    fun theLockTheScreensSleepAndSigningOutCloseIt() {
        val ways = mapOf<String, (MacLiveAssist) -> Unit>(
            "lock" to { locked = true }, "seen as locked" to { device.now = LiveLook.Refused(LiveRefusal.Locked) }, "screens" to { screens.other = true },
            "sleep" to { it.close() }, "signed out" to { bots.value = null }, "bot gone" to { bots.value = bots.value!!.drop(1) }, "again" to { it.start() },
        )
        val all = bots.value
        for ((way, happens) in ways) for (settled in listOf(true, false)) test { live ->
            asked(live, settled)
            happens(live)
            wait(300)
            assertLeft(way)
            locked = false
            device.now = null
            screens.other = false
            bots.value = all
        }
    }

    @Test
    fun whatIsAllowedWhileItClosesIsEnded() = test { live ->
        asked(live)
        device.wait = CompletableDeferred()
        val view = screens.view!!
        view.allow()
        wait()
        view.close()
        wait()
        device.wait!!.complete(Unit)
        wait()
        assertLeft()
        assertEquals("end", did.last())
    }

    @Test
    fun whatKeepsItFromStartingIsSaidAndHoldsNothing() = test { live ->
        for (why in listOf(LiveRefusal.NotConnected, LiveRefusal.NoPermission, LiveRefusal.Failed)) {
            device.atBegin = why
            live.start()
            wait()
            assertEquals(why, screens.told.last())
        }
        device.atBegin = LiveRefusal.Locked
        live.start()
        wait()
        assertEquals(3, screens.told.size)
        device.stuck = true
        live.start()
        wait(5_001)
        assertEquals(4, screens.told.size)
        assertFalse("open" in did)
        assertEquals(did.count { it == "hold" }, did.count { it == "go on" })
        did.clear()
        provider = null
        live.start()
        wait()
        assertEquals(emptyList(), did, "without knowing who gets it, nothing opens")
        provider = "Google Gemini"
        live.start(botId = "gone")
        wait()
        bots.value = null
        live.start()
        wait()
        assertEquals(listOf("app", "app"), did, "never another bot than the one of the button")
    }

    @Test
    fun aSessionThatNeverBeganIsTold() = test { live ->
        wait()
        for (end in listOf(LiveEnd(LiveRefusal.Closed, began = false), LiveEnd(LiveRefusal.Locked, began = false), LiveEnd(LiveRefusal.Private, began = true))) assertTrue(device.ended.tryEmit(end))
        wait()
        assertEquals(listOf(LiveRefusal.Closed), screens.told)
        live.close()
        wait()
        assertEquals("end", did.last(), "sleep ends what was allowed")
    }

    @Test
    fun aSessionThatEndedInSilenceIsToldUntilThePersonIsBack() = test { live ->
        wait()
        assertTrue(device.ended.tryEmit(LiveEnd(LiveRefusal.Silent, began = true)))
        wait()
        assertEquals(listOf(LiveRefusal.Silent), screens.told)
        advanceTimeBy(60_000)
        assertEquals(16, screens.told.size, "again before it goes away by itself")
        place = ScreenPlace(50.0, 50.0)
        advanceTimeBy(60_000)
        assertEquals(16, screens.told.size)
        // Not over the next choice of a window.
        assertTrue(device.ended.tryEmit(LiveEnd(LiveRefusal.Silent, began = true)))
        wait()
        live.start()
        wait()
        advanceTimeBy(60_000)
        assertEquals(17, screens.told.size)
    }
}
