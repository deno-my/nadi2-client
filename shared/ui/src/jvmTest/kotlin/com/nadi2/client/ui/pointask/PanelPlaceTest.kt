package com.nadi2.client.ui.pointask

import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where the answer panel opens. */
class PanelPlaceTest {
    private val laptop = ScreenBox(0, 25, 1280, 700)
    private val desk = ScreenBox(1280, 0, 1920, 1080)
    private val row = ScreenBox(142, 128, 720, 48)

    private fun InMemoryLocalPreferences.place(about: ScreenBox, vararg screens: ScreenBox) = PanelPlace.first(this, about, screens.map { PanelScreen(it) })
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
    fun itOpensWhereThePersonPutItOnTheScreenOfWhatWasAskedAbout() {
        val kept = InMemoryLocalPreferences()
        PanelPlace.save(kept, at(1500, 200))
        val onDesk = ScreenBox(2400, 600, 200, 40)
        assertEquals(at(1500, 200), kept.place(onDesk, laptop, desk))
        assertEquals(at(622, 188), kept.place(row, laptop, desk), "not on the other screen")
        assertEquals(at(622, 188), kept.place(row, laptop), "that screen is gone")
        assertEquals(at(1394, 104), kept.place(ScreenBox(1400, 500, 400, 40), laptop, desk.copy(width = 600, height = 800)), "or shows only a part of it")
        assertEquals(at(622, 188), InMemoryLocalPreferences(mapOf("pointask.panel" to "x")).place(row, laptop))
    }

    /** A second screen of another size on each side of the laptop, with what is taken by a menu bar and a Dock. */
    private val seconds = listOf(
        PanelScreen(ScreenBox(1280, -200, 1920, 1080), ScreenBox(1280, -175, 1920, 1055)),
        PanelScreen(ScreenBox(-2560, -400, 2560, 1440), ScreenBox(-2560, -375, 2560, 1345)),
        PanelScreen(ScreenBox(-300, -1080, 1920, 1080), ScreenBox(-300, -1055, 1920, 985)),
        PanelScreen(ScreenBox(200, 800, 1024, 768), ScreenBox(200, 825, 1024, 743)),
    )
    private val first = PanelScreen(ScreenBox(0, 0, 1280, 800), ScreenBox(0, 25, 1280, 700))

    private infix fun ScreenBox.isIn(room: ScreenBox) = assertEquals(this, within(room), "$this in $room")

    @Test
    fun itOpensOnTheScreenOfTheAreaWhereverThatIs() {
        for (second in seconds) for (screens in listOf(listOf(first, second), listOf(second, first))) for ((here, other) in listOf(first to second, second to first)) {
            val room = other.room
            val kept = InMemoryLocalPreferences().also { PanelPlace.save(it, at(room.x + 40, room.y + 40)) }
            // In the middle, in each corner, and all of it.
            val areas = here.all.run {
                listOf(ScreenBox(x + width / 2, y + height / 2, 60, 40), ScreenBox(x, y, 30, 20), ScreenBox(x + width - 30, y, 30, 20), ScreenBox(x, y + height - 20, 30, 20), ScreenBox(x + width - 30, y + height - 20, 30, 20), this)
            }
            for (area in areas) PanelPlace.first(kept, area, screens) isIn here.room
        }
    }

    @Test
    fun letGoItStaysOnTheScreenUnderThePointer() {
        for (second in seconds) for (screens in listOf(listOf(first, second), listOf(second, first))) for (here in screens) {
            val (x, y) = here.room.run { x + width / 2 to y + height / 2 }
            // Held at either end of its bar or in the middle, also where most of it is still on the other screen.
            for (hold in listOf(20, 240, 460)) for ((px, py) in listOf(x to y, here.all.x + 1 to y, here.all.x + here.all.width - 1 to y, x to here.all.y + 1, x to here.all.y + here.all.height - 1)) {
                PanelPlace.dropped(at(px - hold, py - 20), ScreenPlace(px.toDouble(), py.toDouble()), screens) isIn here.room
            }
            val fits = at(here.room.x + 30, here.room.y + 30)
            assertEquals(fits, PanelPlace.dropped(fits, ScreenPlace(fits.x + 20.0, fits.y + 20.0), screens), "not moved without a need")
        }
    }

    @Test
    fun letGoItMovesOnlyAsFarAsItTakes() {
        val screens = listOf(PanelScreen(laptop), PanelScreen(desk))
        fun drop(x: Int, y: Int, holdX: Int) = PanelPlace.dropped(at(x, y), ScreenPlace(x + holdX + 0.0, y + 20.0), screens)
        assertEquals(at(0, 341), drop(-100, 600, 240))
        assertEquals(at(1280, 50), drop(900, 50, 460), "most of it is on the laptop, but the pointer is on the desk")
        assertEquals(at(800, 50), drop(1240, 50, 20), "and the other way")
        assertEquals(at(1280, 50), PanelPlace.dropped(at(1200, 50), ScreenPlace(9000.0, 9000.0), screens), "the one with most of it, when the pointer is on none")
    }

    @Test
    fun itIsBackInSightOnceItsScreenIsGone() {
        val screens = listOf(PanelScreen(laptop), PanelScreen(desk))
        assertEquals(at(3000, 900), PanelPlace.inSight(at(3000, 900), screens), "some of it shows")
        assertEquals(at(800, 25), PanelPlace.inSight(at(3000, -900), listOf(PanelScreen(laptop))))
        for (second in seconds) PanelPlace.inSight(at(second.room.x + second.room.width / 2, second.room.y + second.room.height / 2), listOf(first)).let { if (second.all.y < 800) it isIn first.room }
    }
}
