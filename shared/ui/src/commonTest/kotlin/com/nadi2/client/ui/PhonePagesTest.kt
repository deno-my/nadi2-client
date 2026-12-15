package com.nadi2.client.ui

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhonePagesTest {
    @Test
    fun aSlowDragGoesBackPastHalfWay() {
        assertTrue(goesBackOnRelease(moved = 0.51f, velocity = 0.dp))
        assertFalse(goesBackOnRelease(moved = 0.5f, velocity = 0.dp))
        assertTrue(goesBackOnRelease(moved = 0.6f, velocity = (-400).dp))
        assertFalse(goesBackOnRelease(moved = 0.4f, velocity = 400.dp))
    }

    @Test
    fun aFlickDecidesByItsDirection() {
        assertTrue(goesBackOnRelease(moved = 0.1f, velocity = 401.dp))
        assertFalse(goesBackOnRelease(moved = 0.9f, velocity = (-401).dp))
    }
}
