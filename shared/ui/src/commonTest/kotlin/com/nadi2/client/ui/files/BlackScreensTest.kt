package com.nadi2.client.ui.files

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BlackScreensTest {
    private val heard = mutableListOf<Boolean>()
    private val screens = BlackScreens { heard += it }

    @Test
    fun theBarsAreWhiteWhileABlackScreenIsOpen() {
        val close = screens.opened()
        assertTrue(screens.open)
        assertEquals(listOf(true), heard)
        close()
        assertFalse(screens.open)
        assertEquals(listOf(true, false), heard)
    }

    @Test
    fun closingTheTopOneKeepsThemWhiteOverTheOneUnderIt() {
        val closeViewer = screens.opened()
        val closeMarking = screens.opened()
        closeMarking()
        assertTrue(screens.open)
        assertEquals(listOf(true), heard)
        closeViewer()
        assertEquals(listOf(true, false), heard)
    }

    @Test
    fun theOneUnderItMayCloseFirst() {
        val closeViewer = screens.opened()
        val closeMarking = screens.opened()
        closeViewer()
        assertTrue(screens.open)
        assertEquals(listOf(true), heard)
        closeMarking()
        assertFalse(screens.open)
        assertEquals(listOf(true, false), heard)
    }

    @Test
    fun closingOneTwiceDoesNotCloseTheOther() {
        val closeViewer = screens.opened()
        val closeMarking = screens.opened()
        closeMarking()
        closeMarking()
        assertTrue(screens.open)
        assertEquals(listOf(true), heard)
        closeViewer()
        assertEquals(listOf(true, false), heard)
    }

    @Test
    fun theyTurnWhiteAgainTheNextTime() {
        screens.opened()()
        screens.opened()()
        assertEquals(listOf(true, false, true, false), heard)
    }
}
