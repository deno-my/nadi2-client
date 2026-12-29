package com.nadi2.client.ui.pointask

import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.prefs.LocalPreferences

/** Where the answer panel is, in points on the screens. [screens] are the parts of each that windows may use. */
internal object PanelPlace {
    const val WIDTH = 480
    const val HEIGHT = 384
    private const val KEY = "pointask.panel"

    /** Between the panel and what was asked about, and to the edge of the screen. */
    private const val GAP = 12
    private const val EDGE = 6

    /** Where the person put it, while all of it is still in sight there; otherwise beside what was asked [about]. */
    fun first(preferences: LocalPreferences, about: ScreenBox, screens: List<ScreenBox>): ScreenBox =
        saved(preferences)?.takeIf { kept -> screens.any { kept.within(it) == kept } } ?: beside(about, screens)

    private fun saved(preferences: LocalPreferences): ScreenBox? {
        val (x, y) = preferences.string(KEY)?.split(' ')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 } ?: return null
        return ScreenBox(x, y, WIDTH, HEIGHT)
    }

    fun save(preferences: LocalPreferences, place: ScreenBox) = preferences.setString(KEY, "${place.x} ${place.y}")

    /** Under its right end, or above it where there is no room. Beside a thing as high as the screen it lies over the lower end. */
    private fun beside(about: ScreenBox, screens: List<ScreenBox>): ScreenBox {
        val screen = nearest(about, screens)
        val under = about.y + about.height + GAP
        val above = about.y - GAP - HEIGHT
        val top = if (under + HEIGHT + EDGE > screen.y + screen.height && above >= screen.y + EDGE) above else under
        return inSight(ScreenBox(maxOf(about.x, about.x + about.width - WIDTH / 2), top, WIDTH, HEIGHT), listOf(screen), EDGE)
    }

    /** [place], moved only as far as it takes to be all on one screen. */
    fun inSight(place: ScreenBox, screens: List<ScreenBox>, edge: Int = 0): ScreenBox {
        val screen = nearest(place, screens)
        fun fit(at: Int, size: Int, from: Int, room: Int) = at.coerceIn(from + edge, maxOf(from + edge, from + room - size - edge))
        return place.copy(x = fit(place.x, place.width, screen.x, screen.width), y = fit(place.y, place.height, screen.y, screen.height))
    }

    /** The screen with the most of [box], or else the one nearest to its middle. */
    private fun nearest(box: ScreenBox, screens: List<ScreenBox>): ScreenBox {
        val x = box.x + box.width / 2
        val y = box.y + box.height / 2
        fun away(screen: ScreenBox): Long {
            val across = (x - x.coerceIn(screen.x, screen.x + screen.width)).toLong()
            val down = (y - y.coerceIn(screen.y, screen.y + screen.height)).toLong()
            return across * across + down * down
        }
        return screens.maxWith(compareBy<ScreenBox> { box.within(it)?.area ?: 0L }.thenByDescending(::away))
    }
}
