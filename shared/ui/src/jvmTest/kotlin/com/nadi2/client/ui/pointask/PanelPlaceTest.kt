package com.nadi2.client.ui.pointask

import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where the answer panel opens. */
class PanelPlaceTest {
    private val laptop = ScreenBox(0, 25, 1280, 700)
    private val desk = ScreenBox(1280, 0, 1920, 1080)
    private val row = ScreenBox(142, 128, 720, 48)

    private fun InMemoryLocalPreferences.place(about: ScreenBox, vararg screens: ScreenBox) = PanelPlace.first(this, about, screens.toList())
    private fun at(x: Int, y: Int) = ScreenBox(x, y, 480, 384)

    @Test
    fun itOpensBesideWhatWasAskedAbout() {
        val nowhere = InMemoryLocalPreferences()
        assertEquals(at(622, 188), nowhere.place(row, laptop), "under the right end of a row, as drawn")
        assertEquals(at(300, 188), nowhere.place(row.copy(x = 300, width = 60), laptop), "under a small thing")
        assertEquals(at(622, 104), nowhere.place(row.copy(y = 500), laptop), "above it where there is no room")
        assertEquals(at(794, 188), nowhere.place(row.copy(x = 1200, width = 60), laptop), "all of it on the screen")
        assertEquals(at(794, 335), nowhere.place(ScreenBox(0, 25, 1280, 700), laptop), "over the lower end of a thing as large as the screen")
        assertEquals(at(2000, 212), nowhere.place(ScreenBox(2000, 100, 100, 100), laptop, desk), "on the screen the thing is on")
    }

    @Test
    fun itOpensWhereThePersonPutItWhileThatScreenIsThere() {
        val kept = InMemoryLocalPreferences()
        PanelPlace.save(kept, at(1500, 200))
        assertEquals(at(1500, 200), kept.place(row, laptop, desk))
        assertEquals(at(622, 188), kept.place(row, laptop), "that screen is gone")
        assertEquals(at(622, 188), kept.place(row, laptop, desk.copy(width = 600)), "or shows only a part of it")
        assertEquals(at(622, 188), InMemoryLocalPreferences(mapOf("pointask.panel" to "x")).place(row, laptop))
    }

    @Test
    fun movedHalfOffTheScreenItComesBackIntoSight() {
        assertEquals(at(0, 341), PanelPlace.inSight(at(-100, 600), listOf(laptop, desk)))
        assertEquals(at(1280, 50), PanelPlace.inSight(at(1200, 50), listOf(laptop, desk)), "on the screen that has most of it")
        assertEquals(at(800, 25), PanelPlace.inSight(at(3000, -900), listOf(laptop)), "from a screen that is gone")
    }
}
