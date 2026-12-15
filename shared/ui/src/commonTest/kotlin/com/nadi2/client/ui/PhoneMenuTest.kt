package com.nadi2.client.ui

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhoneMenuTest {
    @Test
    fun usageAndArtifactsOnTopAppConnectAndSettingsAtTheBottom() {
        assertEquals(listOf(Destination.USAGE, Destination.ARTIFACTS), PhoneMenuTopItems.map { it.destination })
        assertEquals(listOf(Destination.CONNECT, Destination.SETTINGS), PhoneMenuBottomItems.map { it.destination })
    }

    @Test
    fun aSlowDragOpensPastHalfWay() {
        assertTrue(opensOnRelease(0.51f, 0.dp))
        assertFalse(opensOnRelease(0.5f, 0.dp))
        assertTrue(opensOnRelease(0.6f, (-400).dp))
        assertFalse(opensOnRelease(0.4f, 400.dp))
    }

    @Test
    fun aFlickDecidesByItsDirection() {
        assertTrue(opensOnRelease(0.1f, 401.dp))
        assertFalse(opensOnRelease(0.9f, (-401).dp))
    }
}
