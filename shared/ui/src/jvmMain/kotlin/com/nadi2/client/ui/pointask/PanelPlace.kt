package com.nadi2.client.ui.pointask

import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.prefs.LocalPreferences

/** [all] of a screen, and the [room] on it that windows may use, without the menu bar and the Dock. */
internal data class PanelScreen(val all: ScreenBox, val room: ScreenBox = all)

/** Where the answer panel is, in points on the screens. */
internal object PanelPlace {
    const val WIDTH = 480
    const val HEIGHT = 384
    private const val KEY = "pointask.panel"

    /** Between the panel and what was asked about, and to the edge of the screen. */
    private const val GAP = 12
    private const val EDGE = 6

    /** On the screen of what was asked [about]: where the person put it, if all of it is in sight on that one, and otherwise beside the thing. */
    fun first(preferences: LocalPreferences, about: ScreenBox, screens: List<PanelScreen>): ScreenBox {
        val room = nearest(about, screens).room
        return saved(preferences)?.takeIf { it.within(room) == it } ?: beside(about, room)
    }

    private fun saved(preferences: LocalPreferences): ScreenBox? {
        val (x, y) = preferences.string(KEY)?.split(' ')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 } ?: return null
        return ScreenBox(x, y, WIDTH, HEIGHT)
    }

    fun save(preferences: LocalPreferences, place: ScreenBox) = preferences.setString(KEY, "${place.x} ${place.y}")

    /** Under its right end, or above it where there is no room. Beside a thing as high as the screen it lies over the lower end. */
    private fun beside(about: ScreenBox, room: ScreenBox): ScreenBox {
        val under = about.y + about.height + GAP
        val above = about.y - GAP - HEIGHT
        val top = if (under + HEIGHT + EDGE > room.y + room.height && above >= room.y + EDGE) above else under
        return fitted(ScreenBox(maxOf(about.x, about.x + about.width - WIDTH / 2), top, WIDTH, HEIGHT), room, EDGE)
    }

    /** [place], where it was let go with the pointer [at], all in sight on the screen of the pointer. */
    fun dropped(place: ScreenBox, at: ScreenPlace, screens: List<PanelScreen>): ScreenBox = fitted(place, (screens.firstOrNull { at in it.all } ?: nearest(place, screens)).room)

    /** [place] while some of it is in sight, or else all of it on the nearest screen, as when its own is gone. */
    fun inSight(place: ScreenBox, screens: List<PanelScreen>): ScreenBox = if (screens.any { place.within(it.room) != null }) place else fitted(place, nearest(place, screens).room)

    /** [place], moved only as far as it takes to be all in [room]. */
    private fun fitted(place: ScreenBox, room: ScreenBox, edge: Int = 0): ScreenBox {
        fun fit(at: Int, size: Int, from: Int, room: Int) = at.coerceIn(from + edge, maxOf(from + edge, from + room - size - edge))
        return place.copy(x = fit(place.x, place.width, room.x, room.width), y = fit(place.y, place.height, room.y, room.height))
    }

    /** The screen with the most of [box], or else the one nearest to its middle. */
    private fun nearest(box: ScreenBox, screens: List<PanelScreen>): PanelScreen {
        val x = box.x + box.width / 2
        val y = box.y + box.height / 2
        fun away(screen: ScreenBox): Long {
            val across = (x - x.coerceIn(screen.x, screen.x + screen.width)).toLong()
            val down = (y - y.coerceIn(screen.y, screen.y + screen.height)).toLong()
            return across * across + down * down
        }
        return screens.maxWith(compareBy<PanelScreen> { box.within(it.all)?.area ?: 0L }.thenByDescending { away(it.all) })
    }
}
