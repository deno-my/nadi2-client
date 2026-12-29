package com.nadi2.client.ui.pointask

import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.onMac
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Point and Ask on a Mac. The shortcut is registered only while it is on, and let go of while the person
 * chooses another, or macOS would keep those keys from the app.
 */
class MacPointAsk internal constructor(private val preferences: LocalPreferences, private val keys: MacKeys, private val start: () -> Unit) : PointAsk {
    private val mutableState = MutableStateFlow(
        PointAskState(
            on = preferences.boolean(ON) == true,
            shortcut = when (val saved = preferences.string(SHORTCUT)) {
                null -> KeyChord.DEFAULT
                "" -> null
                else -> KeyChord.read(saved) ?: KeyChord.DEFAULT
            },
            inMenuBar = preferences.boolean(MENU_BAR) == true,
            offered = preferences.boolean(ON) == null && preferences.boolean(PUT_OFF) != true,
        ),
    )
    override val state: StateFlow<PointAskState> = mutableState.asStateFlow()

    @Volatile
    private var checking = false

    init {
        register()
    }

    override fun turn(on: Boolean) {
        stopListening()
        preferences.setBoolean(ON, on)
        mutableState.update { it.copy(on = on, needs = null, offered = false) }
        register()
    }

    override fun putOff() {
        preferences.setBoolean(PUT_OFF, true)
        mutableState.update { it.copy(offered = false) }
    }

    override fun showInMenuBar(shown: Boolean) {
        preferences.setBoolean(MENU_BAR, shown)
        mutableState.update { it.copy(inMenuBar = shown) }
    }

    override fun use(shortcut: KeyChord?) {
        keys.listen(null)
        preferences.setString(SHORTCUT, shortcut?.save().orEmpty())
        mutableState.update { it.copy(shortcut = shortcut, listening = false, tooPlain = false) }
        register()
    }

    override fun listen() {
        if (!state.value.on) return
        mutableState.update { it.copy(listening = true, tooPlain = false) }
        register()
        keys.listen { chord ->
            when {
                !state.value.listening -> Unit
                chord == ESCAPE -> stopListening()
                chord.usable -> use(chord)
                else -> mutableState.update { it.copy(tooPlain = true) }
            }
        }
    }

    override fun stopListening() {
        if (!state.value.listening) return
        keys.listen(null)
        mutableState.update { it.copy(listening = false, tooPlain = false) }
        register()
    }

    override fun check(on: Boolean) {
        checking = on
        if (!on) mutableState.update { it.copy(arrived = false) }
    }

    override fun begin() {
        if (state.value.on) start()
    }

    /** Has the page say what is missing to point; null when nothing is. */
    fun needs(what: PointAskNeed?) = mutableState.update { it.copy(needs = what) }

    private val PointAskState.wanted: KeyChord? get() = shortcut.takeIf { on && !listening }

    private fun register() {
        mutableState.update { it.copy(refused = false, arrived = false) }
        val chord = state.value.wanted ?: return keys.unregister()
        keys.register(chord, pressed = { if (checking) mutableState.update { it.copy(arrived = true) } else begin() }) { taken ->
            // Another may have been chosen before macOS answered.
            mutableState.update { if (it.wanted == chord) it.copy(refused = !taken) else it }
        }
    }

    companion object {
        /** Null while Point and Ask is hidden, and on other systems. [start] is what the shortcut does. */
        fun orNull(preferences: LocalPreferences, shown: Boolean = POINT_AND_ASK, start: () -> Unit): MacPointAsk? = if (shown && onMac) MacPointAsk(preferences, CarbonKeys, start) else null

        private const val ON = "pointask.on"
        private const val SHORTCUT = "pointask.shortcut"
        private const val MENU_BAR = "pointask.menubar"
        private const val PUT_OFF = "pointask.putoff"
        private val ESCAPE = KeyChord(53, "Esc")
    }
}
