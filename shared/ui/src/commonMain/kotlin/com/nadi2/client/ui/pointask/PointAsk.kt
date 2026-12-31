package com.nadi2.client.ui.pointask

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.StateFlow

/** Shows Point and Ask in the app. On in this test build only. While it is off, there is no page, no menu item and no shortcut. */
const val POINT_AND_ASK: Boolean = true

/** Point and Ask on this computer; null where there is none, which is everywhere but in the Mac's app. */
val LocalPointAsk = staticCompositionLocalOf<PointAsk?> { null }

/** Keys pressed together. [code] is the Mac's number of the key, which is the same key in every keyboard layout, and [name] what is printed on it. */
data class KeyChord(val code: Int, val name: String, val control: Boolean = false, val option: Boolean = false, val shift: Boolean = false, val command: Boolean = false) {
    /** In the order of Apple's own menus. */
    val names: List<String> get() = listOfNotNull("Control".takeIf { control }, "Option".takeIf { option }, "Shift".takeIf { shift }, "Command".takeIf { command }, name)

    /** Whether it can be told from typing. */
    val usable: Boolean get() = control || option || command || code in FUNCTION_KEYS

    fun save(): String = listOf(code, listOf(control, option, shift, command).joinToString("") { if (it) "1" else "0" }, name).joinToString(" ")

    companion object {
        const val SPACE = 49

        val DEFAULT = KeyChord(SPACE, "Space", option = true)

        /** F1 to F20. */
        private val FUNCTION_KEYS = setOf(122, 120, 99, 118, 96, 97, 98, 100, 101, 109, 103, 111, 105, 107, 113, 106, 64, 79, 80, 90)

        /** What [save] wrote; null for anything else. */
        fun read(saved: String): KeyChord? {
            val (code, held, name) = saved.split(' ', limit = 3).takeIf { it.size == 3 } ?: return null
            if (held.length != 4 || name.isEmpty()) return null
            return KeyChord(code.toIntOrNull() ?: return null, name, held[0] == '1', held[1] == '1', held[2] == '1', held[3] == '1').takeIf { it.usable }
        }
    }
}

/** Who else is known to use a shortcut. macOS does not say when another app has the same one. */
enum class KnownClash {
    /** Other apps have it, the earlier Nadi Bot app among them. */
    OPTION_SPACE,

    /** macOS does something of its own with it, unless the person changed that. */
    MACOS,

    /** It is of the kind apps use for their own menus, such as Command C. */
    MENUS,
}

private const val TAB = 48

/** 3, 4 and 5, which take pictures of the screen with Shift Command. */
private val SCREENSHOT_KEYS = setOf(20, 21, 23)

val KeyChord.knownClash: KnownClash?
    get() = when {
        this == KeyChord.DEFAULT -> KnownClash.OPTION_SPACE
        // Spotlight, Finder's search, the emoji, and the next or previous input source.
        code == KeyChord.SPACE && !shift -> KnownClash.MACOS
        code == TAB && command -> KnownClash.MACOS
        code in SCREENSHOT_KEYS && shift && command -> KnownClash.MACOS
        command && !control && !option -> KnownClash.MENUS
        else -> null
    }

/** Why pointing did not start. The page says it, as there is no layer to say it on. */
enum class PointAskNeed {
    /** The system does not let this app read the screen. */
    ACCESSIBILITY,

    /** Every bot's chat is also read by others. */
    BOT,

    /** The server takes nothing that was picked on a screen. */
    SERVER,
}

data class PointAskState(
    val on: Boolean = false,
    /** Null when the person cleared it. */
    val shortcut: KeyChord? = KeyChord.DEFAULT,
    val inMenuBar: Boolean = false,
    /** macOS did not take the shortcut, so it does nothing. */
    val refused: Boolean = false,
    /** The shortcut was pressed while its page was open, and arrived. */
    val arrived: Boolean = false,
    /** The next keys pressed in the app become the shortcut. */
    val listening: Boolean = false,
    /** Keys were pressed that cannot be a shortcut, as they would take a letter from every app. */
    val tooPlain: Boolean = false,
    /** What was missing when the person last began to point. */
    val needs: PointAskNeed? = null,
    /** Nobody has turned it on or off here, or put its setup off. */
    val offered: Boolean = false,
)

/** The person's choices about Point and Ask, kept on this computer, and its shortcut. */
interface PointAsk {
    val state: StateFlow<PointAskState>

    fun turn(on: Boolean)

    /** The person does not want to set it up now, and is not asked again. */
    fun putOff()

    fun showInMenuBar(shown: Boolean)

    /** Null clears it. */
    fun use(shortcut: KeyChord?)

    /** Takes the next keys pressed in the app as the shortcut, and gives them to nothing else. Escape ends it. */
    fun listen()

    fun stopListening()

    /** While its page is in front, the shortcut only says that it arrived. */
    fun check(on: Boolean)

    /** Starts pointing, as the shortcut does. */
    fun begin()
}
