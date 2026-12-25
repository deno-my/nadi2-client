package com.nadi2.client.ui.apps

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class QrCodeTest {
    @Test
    fun theVersionGrowsWithTheText() {
        assertEquals(21, qrCode("nadi")?.size)
        assertEquals(33, qrCode("https://t.me/example_bot?start=K7QM-4XPD-1234567")?.size)
        assertNotNull(qrCode("x".repeat(213)))
        assertNull(qrCode("x".repeat(214)))
    }
}
