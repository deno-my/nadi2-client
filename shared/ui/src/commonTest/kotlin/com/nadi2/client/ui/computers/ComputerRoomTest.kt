package com.nadi2.client.ui.computers

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComputerRoomTest {
    private fun computer(room: Dp): Dp = room - 1.dp - chatWidthBesideComputer(room)

    @Test
    fun theListStaysWhereItTakesNothingFromTheChatAndTheComputer() {
        assertTrue(listFitsBesideOpenChat(1782.dp, 320.dp))
        assertFalse(listFitsBesideOpenChat(1781.dp, 320.dp))
        assertFalse(listFitsBesideOpenChat(1470.dp, 320.dp))
        assertFalse(listFitsBesideOpenChat(1728.dp, 320.dp))
        assertTrue(listFitsBesideOpenChat(1920.dp, 320.dp))
    }

    @Test
    fun aWiderListNeedsAWiderWindow() {
        assertFalse(listFitsBesideOpenChat(1782.dp, 420.dp))
        assertTrue(listFitsBesideOpenChat(1882.dp, 420.dp))
        assertTrue(listFitsBesideOpenChat(1682.dp, 220.dp))
        // Never counted wider than it can be.
        assertTrue(listFitsBesideOpenChat(1882.dp, 900.dp))
    }

    @Test
    fun theComputerGetsItsRoomFirstAndTheChatTheRestUpTo560() {
        assertEquals(560.dp to 849.dp, chatWidthBesideComputer(1410.dp) to computer(1410.dp))
        assertEquals(380.dp to 728.dp, chatWidthBesideComputer(1109.dp) to computer(1109.dp))
        assertEquals(460.dp to 840.dp, chatWidthBesideComputer(1301.dp) to computer(1301.dp))
        assertEquals(560.dp to 998.dp, chatWidthBesideComputer(1559.dp) to computer(1559.dp))
    }

    @Test
    fun besideTheChatItIsNeverNarrowerThan420() {
        assertTrue(computerFitsBesideChat(801.dp))
        assertEquals(420.dp, computer(801.dp))
        assertFalse(computerFitsBesideChat(800.dp))
    }

    @Test
    fun theFullWindowHasRoomForTheChatFromItsNarrowestAndTheComputersOn() {
        assertTrue(chatFitsFullWindow(817.dp))
        assertFalse(chatFitsFullWindow(816.dp))
    }
}
