package com.nadi2.client.ui

import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import java.awt.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowPlaceTest {
    private val screen = Rectangle(0, 30, 1920, 960)
    private val preferences = InMemoryLocalPreferences()

    @Test
    fun theWindowOpensWhereItWas() {
        assertNull(WindowPlace.saved(preferences, listOf(screen)))
        for (place in listOf(WindowPlace(Rectangle(320, 102, 1000, 700)), WindowPlace(Rectangle(0, 30, 800, 600), maximized = true), WindowPlace(Rectangle(-1500, 30, 800, 600), fullScreen = true))) {
            place.save(preferences)
            assertEquals(place, WindowPlace.saved(preferences, listOf(screen, Rectangle(-1600, 0, 1600, 900))))
        }
    }

    @Test
    fun aWindowOfAScreenThatIsGoneOpensAsTheFirstTime() {
        WindowPlace(Rectangle(-1500, 30, 800, 600)).save(preferences)
        assertNull(WindowPlace.saved(preferences, listOf(screen)))
        // Half of it is enough, and may be on two screens.
        WindowPlace(Rectangle(-400, 100, 800, 600)).save(preferences)
        assertEquals(-400, WindowPlace.saved(preferences, listOf(screen))?.bounds?.x)
        WindowPlace(Rectangle(-401, 100, 800, 600)).save(preferences)
        assertNull(WindowPlace.saved(preferences, listOf(screen)))
    }

    @Test
    fun aBrokenPlaceIsNone() {
        for (text in listOf("", "1 2 3", "a b c d", "0 30 0 600", "0 30 800 -1")) {
            preferences.setString("window.place", text)
            assertNull(WindowPlace.saved(preferences, listOf(screen)), text)
        }
    }

    @Test
    fun theFirstWindowLeavesSomeOfTheScreen() {
        assertEquals(Rectangle(320, 102, 1280, 816), WindowPlace.first(screen).bounds)
        assertEquals(Rectangle(100, 80, 800, 840), WindowPlace.first(Rectangle(0, 0, 1000, 1000)).bounds)
    }

    @Test
    fun theZoomIsKeptAndHasItsEnds() {
        val zoom = WindowZoom(preferences)
        assertEquals(1f, zoom.scale)
        zoom.change(1)
        zoom.change(1)
        assertEquals(1.2f, zoom.scale, 0.001f)
        assertEquals(1.2f, WindowZoom(preferences).scale, 0.001f)
        repeat(50) { zoom.change(1) }
        assertTrue(zoom.scale < 2.5f)
        repeat(50) { zoom.change(-1) }
        assertTrue(zoom.scale > 0.5f)
        zoom.change(0)
        assertEquals(1f, WindowZoom(preferences).scale)
    }
}
