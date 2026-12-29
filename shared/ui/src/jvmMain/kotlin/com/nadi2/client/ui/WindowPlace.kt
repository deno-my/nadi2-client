package com.nadi2.client.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.awt.ComposeWindow
import com.nadi2.client.data.prefs.LocalPreferences
import java.awt.Rectangle
import java.awt.Window
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Where the desktop window is, kept for the next start: its rectangle when neither maximized nor full screen, in points. */
data class WindowPlace(val bounds: Rectangle, val maximized: Boolean = false, val fullScreen: Boolean = false) {
    fun save(preferences: LocalPreferences) =
        preferences.setString(KEY, listOf(bounds.x, bounds.y, bounds.width, bounds.height, if (fullScreen) FULL else if (maximized) MAX else "").joinToString(" ").trim())

    companion object {
        /**
         * The place kept, while at least half of it is still on the [screens] there are now; null when
         * there is none. [screens] are the parts of each screen that windows may use.
         */
        fun saved(preferences: LocalPreferences, screens: List<Rectangle>): WindowPlace? {
            val words = preferences.string(KEY)?.split(' ') ?: return null
            val numbers = words.take(4).mapNotNull { it.toIntOrNull() }
            if (numbers.size < 4 || numbers[2] <= 0 || numbers[3] <= 0) return null
            val bounds = Rectangle(numbers[0], numbers[1], numbers[2], numbers[3])
            val seen = screens.sumOf { screen -> bounds.intersection(screen).let { if (it.isEmpty) 0L else it.width.toLong() * it.height } }
            if (seen * 2 < bounds.width.toLong() * bounds.height) return null
            return WindowPlace(bounds, maximized = words.getOrNull(4) == MAX, fullScreen = words.getOrNull(4) == FULL)
        }

        /** The first window, in the middle of [screen] and not filling it. */
        fun first(screen: Rectangle): WindowPlace {
            val width = min(1280, (screen.width * 0.8).roundToInt())
            val height = min(840, (screen.height * 0.85).roundToInt())
            return WindowPlace(Rectangle(screen.x + (screen.width - width) / 2, screen.y + (screen.height - height) / 2, width, height))
        }

        private const val KEY = "window.place"
        private const val MAX = "max"
        private const val FULL = "full"
    }
}

/** How large the app is drawn, in steps from its actual size, kept for the next start. */
class WindowZoom(private val preferences: LocalPreferences) {
    var step: Int = (preferences.string(KEY)?.toIntOrNull() ?: 0).coerceIn(STEPS)
        private set

    val scale: Float get() = STEP.pow(step)

    /** One step larger or smaller, or 0 for the actual size. */
    fun change(by: Int) {
        step = if (by == 0) 0 else (step + by).coerceIn(STEPS)
        preferences.setString(KEY, step.toString())
    }

    private companion object {
        const val KEY = "window.zoom"

        /** Two steps are a fifth more, as in a browser. */
        val STEP = 1.2f.pow(0.5f)
        val STEPS = -6..8
    }
}

/** What the window's zoom multiplies the density by. Native views laid over the window need it to find their place in points. */
val LocalWindowZoom = staticCompositionLocalOf { 1f }

/** The app's window while it is shown. The clear layers of Point and Ask are windows too, and are never it. */
internal fun appWindow(): ComposeWindow? = Window.getWindows().filterIsInstance<ComposeWindow>().firstOrNull { it.isShowing && it.type != Window.Type.POPUP }
