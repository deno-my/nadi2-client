package com.nadi2.client.ui.pointask

import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.ui.menu.pointAskLine
import com.nadi2.client.ui.onMac
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** macOS, as far as the shortcut knows it. It answers only when told to. */
internal class FakeKeys : MacKeys {
    var registered: KeyChord? = null
    var pressed: () -> Unit = {}
    var heard: ((KeyChord) -> Unit)? = null
    val answers = mutableListOf<(Boolean) -> Unit>()

    override fun register(chord: KeyChord, pressed: () -> Unit, taken: (Boolean) -> Unit) {
        registered = chord
        this.pressed = pressed
        answers += taken
    }

    override fun unregister() {
        registered = null
    }

    override fun listen(key: ((KeyChord) -> Unit)?) {
        heard = key
    }
}

class MacPointAskTest {
    private val keys = FakeKeys()
    private val preferences = InMemoryLocalPreferences()
    private var started = 0
    private val controlP = KeyChord(35, "P", control = true)

    private fun make() = MacPointAsk(preferences, keys) { started++ }

    @Test
    fun hiddenThereIsNothingEvenForSomeoneWhoHadItOn() {
        // Asked before it is turned on, as the real shortcut would be registered then.
        assertEquals(onMac, MacPointAsk.orNull(preferences) {} != null, "this test build shows it on a Mac")
        make().turn(true)
        assertNull(MacPointAsk.orNull(preferences, shown = false) {}, "it is shown where it is hidden")
    }

    @Test
    fun theShortcutIsRegisteredOnlyWhileItIsOn() {
        val pointAsk = make()
        assertFalse(pointAsk.state.value.on)
        assertNull(keys.registered)
        pointAsk.turn(true)
        assertEquals(KeyChord(49, "Space", option = true), keys.registered)
        pointAsk.turn(false)
        assertNull(keys.registered)
        pointAsk.begin()
        assertEquals(0, started)
    }

    @Test
    fun theChoicesAreKept() {
        make().run {
            turn(true)
            showInMenuBar(true)
            use(controlP)
        }
        val again = make().state.value
        assertTrue(again.on && again.inMenuBar)
        assertEquals(controlP, again.shortcut)
        assertEquals(controlP, keys.registered)

        make().use(null)
        assertNull(make().state.value.shortcut)
        assertNull(keys.registered, "a cleared shortcut came back")

        preferences.setString("pointask.shortcut", "damaged")
        assertEquals(KeyChord.DEFAULT, make().state.value.shortcut)
    }

    @Test
    fun everyKeyIsKeptAsItIs() {
        for (chord in listOf(KeyChord.DEFAULT, controlP, KeyChord(116, "Page Up", shift = true, command = true), KeyChord(96, "F5"))) assertEquals(chord, KeyChord.read(chord.save()))
        for (damaged in listOf("", "35", "35 1000", "x 1000 P", "35 10 P", "35 0000 P")) assertNull(KeyChord.read(damaged), damaged)
    }

    @Test
    fun theNextKeysBecomeTheShortcut() {
        val pointAsk = make().apply { turn(true) }
        pointAsk.listen()
        assertNull(keys.registered, "macOS would keep the old shortcut from the app")
        val heard = assertNotNull(keys.heard)
        heard(KeyChord(0, "A", shift = true))
        assertTrue(pointAsk.state.value.tooPlain && pointAsk.state.value.listening)
        heard(controlP)
        assertEquals(controlP, keys.registered)
        assertNull(keys.heard)
        assertFalse(pointAsk.state.value.listening || pointAsk.state.value.tooPlain)
    }

    @Test
    fun escapeAndTurningItOffEndTheChoice() {
        val pointAsk = make().apply { turn(true) }
        pointAsk.listen()
        keys.heard!!(KeyChord(53, "Esc"))
        assertNull(keys.heard)
        assertEquals(KeyChord.DEFAULT, keys.registered)
        pointAsk.listen()
        pointAsk.turn(false)
        assertNull(keys.heard)
        assertNull(keys.registered)
        pointAsk.listen()
        assertNull(keys.heard, "off, it listens to nothing")
    }

    @Test
    fun aRefusalIsSaidOnlyOfTheShortcutItIsAbout() {
        val pointAsk = make().apply { turn(true) }
        pointAsk.use(controlP)
        keys.answers[0](false)
        assertFalse(pointAsk.state.value.refused, "that was the one before")
        keys.answers[1](false)
        assertTrue(pointAsk.state.value.refused)
        pointAsk.use(KeyChord.DEFAULT)
        assertFalse(pointAsk.state.value.refused)
        keys.answers[2](true)
        assertFalse(pointAsk.state.value.refused)
    }

    @Test
    fun onItsPageTheShortcutOnlySaysThatItArrived() {
        val pointAsk = make().apply { turn(true) }
        pointAsk.check(true)
        keys.pressed()
        assertTrue(pointAsk.state.value.arrived)
        assertEquals(0, started)
        pointAsk.check(false)
        assertFalse(pointAsk.state.value.arrived)
        keys.pressed()
        assertEquals(1, started)
    }

    @Test
    fun knownClashesAreNamed() {
        assertEquals(KnownClash.OPTION_SPACE, KeyChord.DEFAULT.knownClash)
        for (chord in listOf(KeyChord(49, "Space", command = true), KeyChord(49, "Space", control = true), KeyChord(48, "Tab", command = true), KeyChord(21, "4", shift = true, command = true))) {
            assertEquals(KnownClash.MACOS, chord.knownClash, chord.names.toString())
        }
        assertEquals(KnownClash.MENUS, KeyChord(8, "C", command = true).knownClash)
        for (chord in listOf(controlP, KeyChord(8, "C", option = true, command = true), KeyChord(96, "F5"), KeyChord(49, "Space", option = true, shift = true))) assertNull(chord.knownClash, chord.names.toString())
    }

    @Test
    fun itIsInTheMenuOnlyWhenChosenAndOn() {
        val pointAsk = make()
        fun line() = pointAskLine(pointAsk, pointAsk.state.value, "Point and Ask")
        pointAsk.showInMenuBar(true)
        assertNull(line())
        pointAsk.turn(true)
        line()!!.run()
        assertEquals(1, started)
        pointAsk.showInMenuBar(false)
        assertNull(line())
    }
}
