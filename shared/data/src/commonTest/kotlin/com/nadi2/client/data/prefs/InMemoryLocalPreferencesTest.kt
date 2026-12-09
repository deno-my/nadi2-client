package com.nadi2.client.data.prefs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InMemoryLocalPreferencesTest {
    @Test
    fun readsWhatWasWritten() {
        val prefs = InMemoryLocalPreferences()
        assertNull(prefs.boolean("a"))
        prefs.setBoolean("a", true)
        assertEquals(true, prefs.boolean("a"))
    }

    @Test
    fun startsFromInitialValues() {
        assertEquals(false, InMemoryLocalPreferences(mapOf("a" to false)).boolean("a"))
    }
}
